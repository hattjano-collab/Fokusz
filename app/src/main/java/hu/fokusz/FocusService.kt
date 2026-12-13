package hu.fokusz

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate

object UsageGuard {
    fun allowed(c: Context): Boolean {
        val ops = c.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
    }
}

class FocusService : Service() {
    private enum class CoverReason { QUEST, BALANCE, BREAK, APP_LIMIT, TEAM_OFFER, TEAM_WAIT, TEAM_PENDING, TEAM_AUDIO, RECHECK }

    companion object {
        @Volatile var isRunning = false
        private const val CHANNEL = "fokusz-monitor"
        private const val METER_INTERVAL_MS = 1000L
        private const val FOREGROUND_POLL_INTERVAL_MS = 250L
        private const val FLOATING_GRACE_MS = 15_000L
        private const val EXPIRY_WARNING_MS = 60_000L
        /** UsageEvents.Event.ACTIVITY_DESTROYED (rejtett API-konstans, értéke 24). */
        private const val ACTIVITY_DESTROYED_EVENT = 24
        private var running: FocusService? = null

        /** Az előtérfigyelés legutóbbi állapota a Beállítások diagnosztikai részéhez. */
        @Volatile internal var diagnostics: ForegroundDiagnostics? = null

        internal fun refreshUnlocks() { running?.refreshCover() }
    }
    private val handler = Handler(Looper.getMainLooper())
    private val balanceWarning = BalanceWarning()
    private val teamSession = TeamTimeSession()
    private var lastEventTime = 0L
    private var eventsAtLastTime = 0
    private val tracker = ForegroundTracker()
    private var currentPackage = ""
    private var resumedPackage = ""
    private var previousPackage = ""
    private var monitoredPackage = ""
    private val floatingGrace = HashMap<String, Long>()
    private var banner: View? = null
    private var bannerText: TextView? = null
    private var bannerPackage = ""
    private var warnedGrant = ""
    /** Széf appzár: a PIN-nel feloldott, még látható appok; képernyő-kikapcsoláskor törlődik. */
    private val vaultUnlocked = mutableSetOf<String>()
    private var vaultCoverPkg: String? = null
    private var bannerName = ""
    private var cover: View? = null
    private var coverReason: CoverReason? = null
    private var coverDescription: TextView? = null
    private var coverPreludeId: String? = null
    private var unlockOverlay: SocialUnlockOverlay? = null
    private var unlockPackage = ""
    private var unlockExpiredMinutes: Int? = null
    private var unlockDraft = SocialUnlockDraft()
    private var unlockFinishing = false
    private var unlockLeaving = false
    private var visibleGrant: SocialUnlockGrant? = null
    private var heardPrelude = ""
    private var playingPrelude = ""
    private var voicePlayer: TeamVoicePlayer? = null
    private val expiryPulse = Runnable { refreshCover() }
    private var windowManager: WindowManager? = null
    private val background=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private var lastNotification=0L
    private var lastChessSync=0L
    private var lastDuolingoSync=0L
    private var lastAutoBackupCheck=0L
    private var lastObservedDay: LocalDate? = null

    private val pulse = object : Runnable {
        private var nextMeterAt = 0L

        override fun run() {
            val now = SystemClock.uptimeMillis()
            val fastChecks = runCatching {
                (SocialUnlockStore.hasSelectedApps(this@FocusService) || VaultStore.hasLockedApps(this@FocusService)) && screenAvailable()
            }
                .getOrDefault(false)
            try {
                if (now >= nextMeterAt) {
                    nextMeterAt = now + METER_INTERVAL_MS
                    monitor()
                } else if (fastChecks) {
                    pollForeground()
                }
            } catch (_: Exception) { coverAfterFailure() }
            val next = if (fastChecks) minOf(nextMeterAt, now + FOREGROUND_POLL_INTERVAL_MS) else nextMeterAt
            handler.postAtTime(this, next)
        }
    }

    private fun screenAvailable(): Boolean = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive &&
        getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != true

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Fókusz figyelés", NotificationManager.IMPORTANCE_LOW))
        startForeground(2,liveNotification())
        isRunning = true
        running = this
        CloudTeams.start(this)
        QuestStore.resetClock(this)
        UserQuests.resetClock(this)
        handler.post(pulse)
    }

    private fun liveNotification():Notification {
        val intent=Intent(this,MainActivity::class.java)
        val pi=PendingIntent.getActivity(this,0,intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val custom = UserQuests.active(this)
        val focus = FocusPrefs.focusTimer(this)
        val part=when {
            custom != null && custom.left > 0 -> "Saját quest: " + clock(custom.left)
            QuestStore.isTimerLocked(this) -> "Quest: "+clock(QuestStore.secondsLeft(this))
            focus != null && focus.secondsLeft > 0 -> "Fókusz: " + clock(focus.secondsLeft) +
                (if (focus.paused) " (szünet)" else "")
            else -> "Maradék képernyőidő: "+clock(Store.bal(this))
        }
        return Notification.Builder(this,CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("Fókusz aktív")
            .setContentText((custom?.quest?.title ?: QuestStore.current(this)?.title)?.take(38)?.let {
                part+" • "+it
            } ?: part)
            .setContentIntent(pi)
            .setOngoing(true).build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!UsageGuard.allowed(this) || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun refreshCover() {
        try { monitor(allowCharge = false) } catch (_: Exception) { coverAfterFailure() }
    }

    private fun coverAfterFailure() {
        runCatching {
            if (SocialUnlockStore.selected(this, monitoredPackage) && Settings.canDrawOverlays(this)) {
                showCover(CoverReason.RECHECK)
            } else hideCover()
        }
    }

    private fun monitor(allowCharge: Boolean = true) {
        handler.removeCallbacks(expiryPulse)
        if (!UsageGuard.allowed(this) || !Settings.canDrawOverlays(this)) { stopSelf(); return }
        if (allowCharge) updateBackgroundWork()
        if (!screenAvailable()) {
            teamSession.clear()
            visibleGrant = null
            heardPrelude = ""
            unlockDraft = SocialUnlockDraft()
            vaultUnlocked.clear()
            hideCover()
            hideBanner()
            return
        }
        if (allowCharge && SocialUnlockStore.hasSelectedApps(this)) {
            val day = LocalDate.now()
            if (lastObservedDay != day) {
                SocialUnlockStore.observeDay(this, day)
                lastObservedDay = day
            }
        }
        readForeground()
        if (VaultStore.hasLockedApps(this)) {
            val visibleNow = tracker.visiblePackages(System.currentTimeMillis())
            vaultUnlocked.retainAll(visibleNow.toSet())
            val locked = visibleNow.firstOrNull { VaultStore.appLockActive(this, it) && it !in vaultUnlocked }
            if (locked != null) {
                teamSession.clear()
                hideBanner()
                showVaultLock(locked)
                return
            }
        }
        if (vaultCoverPkg != null) hideCover()
        val restrictions = restrictions()
        val pkg = chooseMonitored(restrictions)
        if (pkg != monitoredPackage) {
            // Másik app került figyelés alá: a félbehagyott feloldási űrlap nem öröklődik.
            monitoredPackage = pkg
            visibleGrant = null
            heardPrelude = ""
            unlockDraft = SocialUnlockDraft()
            if (unlockOverlay != null) hideCover()
        }
        val floating = pkg.isNotBlank() && pkg != currentPackage
        publishDiagnostics(pkg, floating)
        if (pkg.isBlank()) {
            teamSession.clear()
            hideCover()
            hideBanner()
            return
        }
        val grace = if (floating) graceSecondsLeft(pkg) else 0
        if (grace > 0) {
            // A felhasználó kilépett a takaróképernyőről: rövid időt kap a lebegő ablak bezárására.
            teamSession.clear()
            hideCover()
            showBanner(pkg, grace)
            return
        }
        hideBanner()
        if (blockedByTimer(pkg, restrictions)) {
            teamSession.clear()
            showCover(CoverReason.QUEST, timerDescription(restrictions))
            return
        }
        if (SocialUnlockStore.limitReached(this, pkg)) {
            teamSession.clear()
            showCover(CoverReason.APP_LIMIT)
            return
        }
        val selected = SocialUnlockStore.selected(this, pkg)
        val chargeBalance = selected || (!restrictions.focusRulesActive && FocusPrefs.blocked(this, pkg))
        if (!chargeBalance) {
            if (allowCharge) SocialUsage.recordSecond(this, pkg, advanceBreak = false)
            teamSession.clear()
            visibleGrant = null
            hideCover()
            return
        }
        val socialApp = selected || pkg in SocialUnlockStore.standardPackages
        val breakLeft = if (socialApp) SocialUsage.breakSecondsLeft(this) else 0
        if (breakLeft > 0) {
            showBreak(breakLeft)
            return
        }
        if (selected && SocialTeamRequests.waitingForTime(this, pkg)) {
            teamSession.clear()
            showCover(CoverReason.TEAM_PENDING)
            return
        }
        val time = if (selected) FocusPrefs.sampleTime(this) else null
        val grant = time?.let { SocialUnlockStore.current(this, pkg, it) }
        if (time != null && grant != null) {
            visibleGrant = grant
            val left = grant.millisLeft(time)
            handler.postDelayed(expiryPulse, left)
            // Egy perccel a lejárat előtt rövid rezgés és üzenet, hogy ne váratlanul záruljon le.
            if (allowCharge && grant.minutes > 1 && left in 1L..EXPIRY_WARNING_MS && warnedGrant != grant.id) {
                warnedGrant = grant.id
                ScreenTimeAlerts.vibrate(this)
                runCatching {
                    android.widget.Toast.makeText(this, "${grant.appName}: még 1 perc, utána újra zárolódik.",
                        android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
        if (selected && grant == null) {
            val expiredMinutes = visibleGrant?.takeIf { it.packageName == pkg }?.minutes
            showUnlock(pkg, expiredMinutes)
            return
        }
        if (unlockFinishing) return
        if (unlockOverlay != null) hideCover()
        val emergency = if (selected) grant?.emergency == true else restrictions.emergency
        if (allowCharge) chargeSecond(pkg, grant, emergency, socialApp)
    }

    private fun updateBackgroundWork() {
        QuestStore.tick(this)
        TeamVoiceGate.watch(this)
        UserQuests.tick(this)
        CloudTeams.pulse(this)
        WeeklyWallet.pulse(this)
        DailySummary.maybePost(this)
        val elapsed=SystemClock.elapsedRealtime()
        if (elapsed - lastAutoBackupCheck >= 600_000L || lastAutoBackupCheck == 0L) {
            lastAutoBackupCheck = elapsed
            if (AutoBackup.due(this)) background.launch { AutoBackup.run(this@FocusService) }
        }
        if(elapsed-lastNotification>=20000L) {
            lastNotification=elapsed
            try {
                val nm=getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(2,liveNotification())
            } catch (_:Exception) {}
        }
        if(ChessVerifier.isLinked(this) && elapsed-lastChessSync>=600000L) {
            lastChessSync=elapsed
            background.launch {
                val result=ChessVerifier.dailyProgress(this@FocusService)
                if(result.success)
                    QuestStore.verifiedChess(this@FocusService,result)
            }
        }
        if(DuolingoStore.linked(this) && (lastDuolingoSync == 0L || elapsed-lastDuolingoSync >= 900_000L)) {
            lastDuolingoSync=elapsed
            background.launch { DuolingoStore.check(this@FocusService) }
        }
    }

    private fun readForeground() {
        val us = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        if (lastEventTime > now) {
            lastEventTime = 0L
            eventsAtLastTime = 0
            tracker.clear()
        }
        // Kikapcsolt kijelző után is minden kimaradt eseményt feldolgozunk (legfeljebb 12 órára
        // visszamenőleg). A korábbi 30 másodperces ablak miatt elveszhetett egy PAUSED esemény.
        val window = if (lastEventTime == 0L) 30 * 60_000L else 12 * 60 * 60_000L
        val windowStart = maxOf(lastEventTime, now - window)
        val events = us.queryEvents(windowStart, now) ?: return
        val ev = UsageEvents.Event()
        val previouslySeen = lastEventTime
        var skipSameTime = if (previouslySeen > 0L) eventsAtLastTime else 0
        while (events.hasNextEvent()) {
            events.getNextEvent(ev)
            if (ev.timeStamp < previouslySeen) continue
            val kind = when (ev.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> ForegroundTracker.Kind.RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED -> ForegroundTracker.Kind.PAUSED
                UsageEvents.Event.ACTIVITY_STOPPED -> ForegroundTracker.Kind.STOPPED
                ACTIVITY_DESTROYED_EVENT -> ForegroundTracker.Kind.DESTROYED
                UsageEvents.Event.DEVICE_SHUTDOWN, UsageEvents.Event.DEVICE_STARTUP -> ForegroundTracker.Kind.RESET
                else -> continue
            }
            // Az ugyanabban az ezredmásodpercben keletkezett, már feldolgozott eseményeket kihagyjuk,
            // az utánuk érkezőket viszont nem (a régi "<=" feltétel ezeket elvesztette).
            if (ev.timeStamp == previouslySeen && skipSameTime > 0) {
                skipSameTime--
                continue
            }
            tracker.apply(kind, ev.packageName.orEmpty(), ev.className, ev.timeStamp)
            if (ev.timeStamp == lastEventTime) eventsAtLastTime++ else {
                lastEventTime = ev.timeStamp
                eventsAtLastTime = 1
            }
        }
        setForeground(tracker.top())
    }

    private fun pollForeground() {
        if (!UsageGuard.allowed(this) || !Settings.canDrawOverlays(this)) return
        val before = tracker.visiblePackages(System.currentTimeMillis())
        readForeground()
        val after = tracker.visiblePackages(System.currentTimeMillis())
        if (before != after && (before + after).any { SocialUnlockStore.selected(this, it) || VaultStore.appLockActive(this, it) }) refreshCover()
    }

    private fun setForeground(pkg: String) {
        if (pkg.isNotBlank() && pkg != resumedPackage) {
            previousPackage = resumedPackage
            resumedPackage = pkg
        }
        currentPackage = pkg
    }

    /**
     * Melyik látható appra vonatkozzanak a szabályok. Lebegő vagy osztott ablaknál a háttérben
     * látszó korlátozott app is számít, nem csak a legutóbb megnyitott.
     */
    private fun chooseMonitored(rules: Restrictions): String {
        val candidates = if (FocusPrefs.watchFloatingWindows(this)) {
            tracker.visiblePackages(System.currentTimeMillis())
        } else listOf(currentPackage)
        val usable = candidates.filter {
            it.isNotBlank() && !FocusPrefs.isEssential(this, it) && !QuizDraft.isCameraActive(it)
        }
        return usable.firstOrNull { needsAttention(it, rules) } ?: usable.firstOrNull().orEmpty()
    }

    private fun needsAttention(pkg: String, rules: Restrictions): Boolean =
        blockedByTimer(pkg, rules) || SocialUnlockStore.limitReached(this, pkg) ||
            SocialUnlockStore.selected(this, pkg) || (!rules.focusRulesActive && FocusPrefs.blocked(this, pkg))

    private fun graceSecondsLeft(pkg: String): Int {
        val until = floatingGrace[pkg] ?: return 0
        val left = until - SystemClock.elapsedRealtime()
        if (left <= 0L) {
            floatingGrace.remove(pkg)
            return 0
        }
        return ((left + 999L) / 1000L).toInt()
    }

    /** Lebegő ablakban futó korlátozott app: kilépéskor 15 mp jár a lebegő ablak bezárására. */
    private fun allowFloatingExit(pkg: String): Boolean {
        if (pkg.isBlank() || pkg == currentPackage || !tracker.isVisible(pkg)) return false
        floatingGrace[pkg] = SystemClock.elapsedRealtime() + FLOATING_GRACE_MS
        return true
    }

    /** Széf appzár: PIN-billentyűzet a zárolt app fölött. */
    private fun showVaultLock(pkg: String) {
        if (vaultCoverPkg == pkg && cover != null) return
        hideCover()
        val skin = NativeFokuszLook(this)
        val app = SocialUnlockStore.app(this, pkg)
        val entered = StringBuilder()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
        }
        val page = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(skin.background)
            addView(panel)
        }
        fun label(value: String, size: Float, color: Int) = TextView(this).apply {
            text = value
            textSize = size
            gravity = Gravity.CENTER
            setTextColor(color)
            typeface = skin.body
        }
        panel.addView(label("🔒 ${app.name}", 28f, skin.foreground).apply { typeface = skin.heading })
        panel.addView(label("Add meg a Széf PIN-kódját.", 16f, skin.muted).apply { setPadding(0, dp(8), 0, dp(14)) })
        val dots = label("", 30f, skin.foreground).apply { letterSpacing = .3f }
        val status = label("", 14f, skin.muted).apply { setPadding(0, dp(6), 0, dp(10)) }
        fun refreshDots() { dots.text = if (entered.isEmpty()) "○ ○ ○ ○" else "● ".repeat(entered.length).trim() }
        refreshDots()
        panel.addView(dots)
        panel.addView(status)
        fun submit() {
            when (val result = VaultStore.checkPin(this, entered.toString())) {
                PinCheck.Ok -> {
                    vaultUnlocked.add(pkg)
                    hideCover()
                    refreshCover()
                    return
                }
                is PinCheck.Wrong -> status.text = "Hibás PIN. Még ${result.attemptsLeft} próbálkozás."
                is PinCheck.LockedOut -> status.text = "Túl sok hibás próbálkozás. Várj ${result.seconds} mp-et."
            }
            entered.clear()
            refreshDots()
        }
        for (row in listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "OK"))) {
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (key in row) {
                val button = Button(this).apply {
                    text = key
                    skin.action(this, primary = key == "OK")
                    textSize = 22f
                    setOnClickListener {
                        when (key) {
                            "⌫" -> if (entered.isNotEmpty()) entered.deleteCharAt(entered.lastIndex)
                            "OK" -> { if (entered.length >= 4) submit(); return@setOnClickListener }
                            else -> if (entered.length < 8) entered.append(key)
                        }
                        refreshDots()
                    }
                }
                line.addView(button, LinearLayout.LayoutParams(0, panel.dp(64), 1f).apply {
                    setMargins(panel.dp(5), panel.dp(5), panel.dp(5), panel.dp(5))
                })
            }
            panel.addView(line, LinearLayout.LayoutParams(-1, -2))
        }
        panel.addView(Button(this).apply {
            text = "Vissza a kezdőképernyőre"
            skin.action(this)
            setOnClickListener {
                hideCover()
                runCatching { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = panel.dp(16) })
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.OPAQUE
        )
        try {
            val wm = getSystemService(WindowManager::class.java)
            wm.addView(page, params)
            windowManager = wm
            cover = page
            coverReason = null
            vaultCoverPkg = pkg
        } catch (_: Exception) {
            cover = null
            vaultCoverPkg = null
        }
    }

    private fun showBanner(pkg: String, seconds: Int) {
        if (bannerPackage != pkg) {
            hideBanner()
            bannerPackage = pkg
            bannerName = SocialUnlockStore.app(this, pkg).name
        }
        val text = "$bannerName lebegő ablakban fut. Zárd be $seconds mp-en belül, különben a Fókusz újra lezárja."
        val existing = bannerText
        if (banner != null && existing != null) {
            existing.text = text
            return
        }
        val skin = NativeFokuszLook(this)
        val label = TextView(this).apply {
            this.text = text
            textSize = 15f
            typeface = skin.body
            setTextColor(skin.foreground)
            setBackgroundColor(skin.background)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP
        try {
            getSystemService(WindowManager::class.java).addView(label, params)
            banner = label
            bannerText = label
        } catch (_: Exception) {
            banner = null
            bannerText = null
        }
    }

    private fun hideBanner() {
        val view = banner ?: return
        banner = null
        bannerText = null
        bannerPackage = ""
        runCatching { getSystemService(WindowManager::class.java).removeView(view) }
    }

    private fun publishDiagnostics(pkg: String, floating: Boolean) {
        diagnostics = ForegroundDiagnostics(
            top = currentPackage,
            monitored = pkg,
            floating = floating,
            visible = tracker.visiblePackages(System.currentTimeMillis()),
            events = tracker.recentEvents(),
        )
    }

    private data class Restrictions(
        val questLocked: Boolean,
        val legacyCustom: Boolean,
        val userQuest: Boolean,
        val focusLocked: Boolean,
        val scheduleLeft: Int,
        val subjectApps: Set<String>?,
        val emergency: Boolean,
    ) {
        val focusRulesActive: Boolean get() = focusLocked || legacyCustom || userQuest || scheduleLeft > 0
    }

    private fun restrictions(): Restrictions {
        val questLocked = QuestStore.isTimerLocked(this)
        val legacyCustom = questLocked && QuestStore.isCustomTimerLocked(this)
        val userQuest = UserQuests.locked(this)
        val focusLocked = FocusPrefs.focusLocked(this)
        val scheduleLeft = FocusSchedules.secondsLeft(this)
        val subjectApps = when {
            userQuest -> UserQuests.subjectApps(this)
            legacyCustom -> FocusPrefs.selectedSubject(this).packages
            scheduleLeft > 0 && !focusLocked -> emptySet()
            else -> null
        }
        return Restrictions(questLocked, legacyCustom, userQuest, focusLocked, scheduleLeft, subjectApps,
            FocusPrefs.emergencyActive(this))
    }

    private fun blockedByTimer(pkg: String, rules: Restrictions): Boolean {
        val normalQuestBlock = rules.questLocked && !rules.legacyCustom && !rules.emergency &&
            (FocusPrefs.blocked(this, pkg) || pkg in Store.BLOCKED || pkg in Store.QUEST_SOCIAL ||
                SocialUnlockStore.selected(this, pkg))
        val activeRule = rules.focusLocked || rules.legacyCustom || rules.userQuest ||
            (rules.scheduleLeft > 0 && !FocusSchedules.allowsException(this, pkg))
        return normalQuestBlock || (activeRule && !FocusPrefs.allowedDuringFocus(this, pkg, rules.subjectApps))
    }

    private fun timerDescription(rules: Restrictions): String {
        val timers = buildList {
            if (rules.focusLocked) FocusPrefs.focusTimer(this@FocusService)?.let { timer ->
                add("Fókusz: ${clock(timer.secondsLeft)}${if (timer.paused) " (szünet)" else ""}")
            }
            if (rules.scheduleLeft > 0) add("Ismétlődő fókusz: ${clock(rules.scheduleLeft)}")
            if (rules.questLocked) add("Quest: ${clock(QuestStore.secondsLeft(this@FocusService))}")
            if (rules.userQuest) UserQuests.active(this@FocusService)?.let { add("Saját quest: ${clock(it.left)}") }
        }
        return "Az aktív fókusz vagy quest tiltja ezt az alkalmazást.\n${timers.joinToString("\n")}".trimEnd()
    }

    private fun chargeSecond(pkg: String, unlock: SocialUnlockGrant?, emergency: Boolean, socialApp: Boolean) {
        val spendReason = ScreenTimeLedger.socialReason(pkg)
        if (unlock?.approved == true) {
            if (SocialUnlockStore.recordSecond(this, unlock)) {
                ScreenTimeLedger.record(this, "$spendReason · jóváhagyott pluszidő", -1)
                recordUsage(pkg, socialApp)
            } else showCover(CoverReason.BALANCE)
            return
        }
        val threshold = ScreenTimeAlerts.warningSeconds(this)
        val today = LocalDate.now()
        val personalBefore = Store.bal(this)
        if (personalBefore > threshold) balanceWarning.shouldVibrate(today, personalBefore, threshold)
        val spentPersonal = unlock?.emergency != true && Store.spend(this, 1, spendReason)
        var spentTeam = false
        if (spentPersonal || emergency) {
            teamSession.clear()
            if (!emergency && balanceWarning.shouldVibrate(today, Store.bal(this), threshold)) {
                ScreenTimeAlerts.vibrate(this)
            }
        } else {
            val teamId = CloudTeams.teamId(this)
            val automatic = ScreenTimeAlerts.automaticTeamTime(this)
            val grant = teamSession.remaining(teamId, today)
            if (teamId.isBlank()) {
                showCover(CoverReason.BALANCE)
                return
            }
            val voiceMode = TeamVoiceGate.mode(this)
            val prelude = TeamVoiceGate.item(teamId)
            if (voiceMode == 2 && !TeamVoiceGate.loaded(teamId)) {
                showCover(CoverReason.TEAM_AUDIO, "A Fókusz ellenőrzi, van-e meghallgatandó hangüzenet.")
                return
            }
            if (prelude != null && prelude.id != heardPrelude && voiceMode > 0) {
                showCover(CoverReason.TEAM_AUDIO, prelude = prelude)
                return
            }
            if (!automatic && grant == 0) {
                showCover(CoverReason.TEAM_OFFER)
                return
            }
            spentTeam = CloudTeams.spendSecond(this, if (automatic) null else grant)
            if (!spentTeam) {
                showCover(CoverReason.TEAM_WAIT)
                return
            }
            if (!automatic) teamSession.spentSecond()
        }
        if (spentTeam) ScreenTimeLedger.record(this, "$spendReason · csapatkeret", -1)
        if (unlock != null) SocialUnlockStore.recordSecond(this, unlock)
        recordUsage(pkg, socialApp && (spentPersonal || spentTeam || unlock?.emergency == true))
    }

    private fun recordUsage(pkg: String, advanceBreak: Boolean) {
        ProgressStore.used(this, 1)
        val newBreak = SocialUsage.recordSecond(this, pkg, advanceBreak = advanceBreak)
        if (newBreak > 0) showBreak(newBreak) else hideCover()
    }

    private fun showUnlock(pkg: String, expiredMinutes: Int?) {
        val existing = unlockOverlay
        if (existing != null && unlockPackage == pkg && unlockExpiredMinutes == expiredMinutes) {
            if (expiredMinutes == null) updateUnlockAvailability(existing, pkg)
            return
        }
        hideCover()
        val app = SocialUnlockStore.app(this, pkg)
        val expiredGrant = visibleGrant?.takeIf { expiredMinutes != null && it.packageName == pkg }
        lateinit var overlay: SocialUnlockOverlay
        overlay = SocialUnlockOverlay(this, app, unlockDraft, expiredMinutes,
            onExit = { if (unlockOverlay === overlay) exitUnlock(pkg) },
            onRetry = {
                if (unlockOverlay === overlay) {
                    visibleGrant = null
                    unlockDraft = SocialUnlockDraft()
                    refreshCover()
                }
            },
            onConfirm = { minutes, reason, emergency, approved ->
                refreshCover()
                if (unlockOverlay !== overlay || monitoredPackage != pkg || unlockLeaving) false else {
                    val grant = SocialUnlockStore.grant(this, app, minutes, reason, emergency = emergency, approved = approved)
                    if (grant == null) false else {
                        runCatching { SocialTeamEvents.onGrant(this, grant) }
                        visibleGrant = grant
                        unlockFinishing = true
                        unlockDraft = SocialUnlockDraft()
                        true
                    }
                }
            },
            onAlternative = {
                if (unlockOverlay === overlay && !unlockLeaving) {
                    unlockLeaving = true
                    SocialUnlockStore.recordCancellation(this)
                    unlockDraft = SocialUnlockDraft()
                    allowFloatingExit(pkg)
                    runCatching {
                        startActivity(Intent(this, MainActivity::class.java).putExtra("focus_tab", 1)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                    }
                }
            },
            onFinished = {
                if (unlockOverlay === overlay) {
                    hideCover()
                    refreshCover()
                }
            },
            onOutcome = expiredGrant?.let { grant -> { done: Boolean -> SocialUnlockStore.recordOutcome(this, grant.id, done); Unit } })
        if (expiredMinutes == null) updateUnlockAvailability(overlay, pkg)
        val wm = getSystemService(WindowManager::class.java)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.OPAQUE
        ).apply {
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        }
        try {
            wm.addView(overlay.view, params)
            windowManager = wm
            cover = overlay.view
            unlockOverlay = overlay
            unlockPackage = pkg
            unlockExpiredMinutes = expiredMinutes
            overlay.enter()
        } catch (_: Exception) { hideCover() }
    }

    private fun updateUnlockAvailability(overlay: SocialUnlockOverlay, pkg: String) {
        overlay.updateAvailability(SocialUnlockStore.availableMinutes(this, pkg),
            SocialUnlockStore.emergencyMinutes(this, pkg), SocialUnlockStore.approvedMinutes(this, pkg))
    }

    private fun exitUnlock(pkg: String) {
        if (unlockLeaving) return
        unlockLeaving = true
        if (unlockExpiredMinutes == null) SocialUnlockStore.recordCancellation(this)
        unlockDraft = SocialUnlockDraft()
        teamSession.clear()
        if (allowFloatingExit(pkg)) {
            // Lebegő ablak: a kezdőképernyőre lépés nem zárná be, ezért időt adunk a bezárására.
            hideCover()
            refreshCover()
            return
        }
        val rules = restrictions()
        val previous = previousPackage.takeIf { it.isNotBlank() && it != pkg }
        if (previous != null && canReturnTo(previous, rules)) {
            val intent = packageManager.getLaunchIntentForPackage(previous)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent != null && runCatching { startActivity(intent) }.isSuccess) return
        }
        runCatching { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun canReturnTo(pkg: String, rules: Restrictions): Boolean {
        if (FocusPrefs.isEssential(this, pkg)) return true
        if (blockedByTimer(pkg, rules) || SocialUnlockStore.limitReached(this, pkg) ||
            SocialTeamRequests.waitingForTime(this, pkg)) return false
        val selected = SocialUnlockStore.selected(this, pkg)
        val grant = if (selected) SocialUnlockStore.current(this, pkg) ?: return false else null
        val chargesBalance = selected || (!rules.focusRulesActive && FocusPrefs.blocked(this, pkg))
        if (!chargesBalance) return true
        if ((selected || pkg in SocialUnlockStore.standardPackages) && SocialUsage.breakSecondsLeft(this) > 0) return false
        return grant?.emergency == true || grant?.approved == true || (!selected && rules.emergency) || Store.bal(this) > 0 || (ScreenTimeAlerts.automaticTeamTime(this) &&
            CloudTeams.leased(this) > 0)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (unlockOverlay != null && !unlockFinishing) {
            hideCover()
            refreshCover()
        }
    }

    private fun showBreak(seconds: Int) = showCover(
        CoverReason.BREAK,
        "10 perc közösségi média után tarts egy rövid szünetet.\nFolytathatod $seconds másodperc múlva."
    )

    private fun showCover(reason: CoverReason, countdown: String? = null, prelude: TeamChatItem? = null) {
        if (cover != null) {
            if (coverReason == reason && coverPreludeId == prelude?.id) {
                if (countdown != null) coverDescription?.text = countdown
                return
            }
            hideCover()
        }
        coverReason = reason
        coverPreludeId = prelude?.id
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val skin = NativeFokuszLook(this)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        val page = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(skin.background)
            addView(panel)
        }
        val title = TextView(this).apply {
            text = when (reason) {
                CoverReason.QUEST -> "🔒 Fókusz\nZárolt alkalmazás"
                CoverReason.BALANCE -> "🔒 Fókusz\nElfogyott a mai időkereted"
                CoverReason.RECHECK -> "Fókusz\nA feloldás ellenőrzése"
                CoverReason.BREAK -> "Fókusz\nKötelező szünet"
                CoverReason.APP_LIMIT -> "🔒 Fókusz\nElérted az app napi keretét"
                CoverReason.TEAM_AUDIO -> "Fókusz\nHangüzenet a közös idő előtt"
                CoverReason.TEAM_PENDING -> "Fókusz\nA csapat döntésére vársz"
                CoverReason.TEAM_OFFER, CoverReason.TEAM_WAIT -> "Fókusz\nElfogyott a saját időkereted"
            }
            textSize = 30f
            typeface = skin.heading
            gravity = Gravity.CENTER
            setTextColor(skin.foreground)
        }
        val desc = TextView(this).apply {
            text = when (reason) {
                CoverReason.QUEST -> countdown.orEmpty()
                CoverReason.BALANCE -> "A Fókusz alkalmazásban további perceket szerezhetsz."
                CoverReason.RECHECK -> "A Fókusz rövidesen újra ellenőrzi az engedélyt."
                CoverReason.BREAK -> countdown.orEmpty()
                CoverReason.APP_LIMIT -> "A többi kiválasztott apphoz továbbra is használhatod a maradék idődet."
                CoverReason.TEAM_OFFER -> "Felhasználsz 5 percet a közös keretből? Az idő csak használat közben fogy."
                CoverReason.TEAM_AUDIO -> countdown ?: if (TeamVoiceGate.mode(this@FocusService) == 2)
                    "A folytatáshoz hallgasd végig a csapat hangüzenetét." else "A csapat hagyott neked egy üzenetet."
                CoverReason.TEAM_PENDING -> "A kért pluszidő jóváhagyásáig ez az app zárolva van."
                CoverReason.TEAM_WAIT -> "A közös idő most nem érhető el. A Fókusz újra próbálkozik."
            }
            textSize = 17f
            typeface = skin.body
            setTextColor(skin.muted)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(12))
        }
        fun addAction(action: Button, primary: Boolean = false) {
            skin.action(action, primary)
            panel.addView(action, LinearLayout.LayoutParams(-1, -2).apply { topMargin = panel.dp(10) })
        }
        val button = Button(this).apply {
            text = "Fókusz megnyitása"
            setOnClickListener {
                allowFloatingExit(monitoredPackage)
                hideCover()
                val i = Intent(this@FocusService, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                startActivity(i)
            }
        }
        panel.addView(title)
        panel.addView(desc)
        if (reason == CoverReason.TEAM_AUDIO && prelude != null) {
            addAction(Button(this).apply {
                text = "Hangüzenet lejátszása"
                setOnClickListener {
                    if (playingPrelude == prelude.id) return@setOnClickListener
                    val attachment = prelude.attachment()
                    if (attachment == null) {
                        desc.text = "A hangüzenet sérült."
                        return@setOnClickListener
                    }
                    val player = TeamVoicePlayer(this@FocusService)
                    voicePlayer = player
                    playingPrelude = prelude.id
                    if (player.play(attachment) { completed ->
                        playingPrelude = ""
                        if (completed && coverReason == CoverReason.TEAM_AUDIO) {
                            heardPrelude = prelude.id
                            desc.text = "A közös idő ellenőrzése…"
                        } else desc.text = "A hangüzenetet most nem sikerült lejátszani."
                    }) {
                        desc.text = "Hangüzenet lejátszása folyamatban…"
                    } else {
                        playingPrelude = ""
                        desc.text = "A hangüzenetet most nem sikerült lejátszani."
                    }
                }
            }, primary = true)
            if (TeamVoiceGate.mode(this) == 1) {
                addAction(Button(this).apply {
                    text = "Tovább a közös időhöz"
                    setOnClickListener { heardPrelude = prelude.id; desc.text = "A közös idő ellenőrzése…" }
                })
            }
        }
        if (reason == CoverReason.TEAM_OFFER) {
            addAction(Button(this).apply {
                text = "Kérek 5 percet a csapattól"
                setOnClickListener {
                    teamSession.grant(CloudTeams.teamId(this@FocusService), LocalDate.now())
                    showCover(CoverReason.TEAM_WAIT)
                }
            }, primary = true)
        }
        addAction(button, primary = reason != CoverReason.TEAM_OFFER && reason != CoverReason.TEAM_AUDIO)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.CENTER
        try { wm.addView(page, params); cover = page; coverDescription = desc; windowManager = wm }
        catch (_: Exception) { cover = null }
    }

    private fun hideCover() {
        val view = cover ?: return
        cover = null
        vaultCoverPkg = null
        coverDescription = null
        coverReason = null
        coverPreludeId = null
        voicePlayer?.stop()
        voicePlayer = null
        playingPrelude = ""
        unlockOverlay = null
        unlockFinishing = false
        unlockLeaving = false
        try { windowManager?.removeView(view) } catch (_: Exception) { }
    }

    override fun onDestroy() {
        isRunning = false
        if (running === this) running = null
        handler.removeCallbacks(pulse)
        handler.removeCallbacks(expiryPulse)
        background.cancel()
        hideCover()
        hideBanner()
        diagnostics = null
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}

/** Az előtérfigyelés pillanatképe, amelyet a Beállítások diagnosztikai része mutat. */
internal data class ForegroundDiagnostics(
    val top: String,
    val monitored: String,
    val floating: Boolean,
    val visible: List<String>,
    val events: List<String>,
)
