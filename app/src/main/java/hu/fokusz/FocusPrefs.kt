package hu.fokusz

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONArray
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal enum class FocusAppRule(val label: String) {
    DEFAULT("Alapértelmezett"), ALLOW("Engedélyezve"), BLOCK("Tiltva")
}

object FocusPrefs {
    const val CLASSROOM_PACKAGE = "com.google.android.apps.classroom"
    const val MAX_FOCUS_NOTE = 2000
    /** Halogatásgátló rövid blokk: 5 perc. */
    const val STARTER_SECONDS = 300
    private fun sp(c: Context) = c.getSharedPreferences("fokusz_options_v1", Context.MODE_PRIVATE)
    val socialChoices = listOf(
        "TikTok" to "com.zhiliaoapp.musically",
        "Instagram" to "com.instagram.android",
        "YouTube" to "com.google.android.youtube",
        "Snapchat" to "com.snapchat.android",
        "X" to "com.twitter.android",
        "Facebook" to "com.facebook.katana",
        "Reddit" to "com.reddit.frontpage",
        "Discord" to "com.discord",
        "WhatsApp" to "com.whatsapp",
        "Telegram" to "org.telegram.messenger",
        "Messenger" to "com.facebook.orca",
        "Threads" to "com.instagram.barcelona",
        "Pinterest" to "com.pinterest",
        "BeReal" to "com.bereal.ft"
    )
    // A fókuszmód engedélyezett appjai: Google kereső, ChatGPT, az alkalmazás
    // és az alapvető telefonos/biztonsági szolgáltatások.
    private val focusAllowed = setOf(
        "com.google.android.googlequicksearchbox", "com.openai.chatgpt",
        CLASSROOM_PACKAGE,
        "com.duolingo", "com.application.xeropan",
        "com.android.settings", "com.android.systemui",
        "com.google.android.gms", "com.android.phone", "com.google.android.dialer",
        "com.android.dialer", "com.google.android.contacts",
        "com.google.android.apps.messaging", "com.android.mms",
        "com.google.android.deskclock", "com.android.deskclock",
        "com.miui.home", "com.android.launcher3", "com.google.android.apps.nexuslauncher",
        "com.miui.securitycenter", "com.android.permissioncontroller",
        "com.google.android.permissioncontroller", "com.android.packageinstaller",
        "com.google.android.packageinstaller", "com.google.android.inputmethod.latin",
        "com.android.inputmethod.latin", "com.miui.guardprovider"
    )
    private val essentialPackages = setOf(
        "android", "com.android.intentresolver", "com.android.systemui", "com.android.phone", "com.android.permissioncontroller",
        "com.google.android.permissioncontroller", "com.miui.home", "com.android.launcher3",
        "com.google.android.apps.nexuslauncher"
    )

    /**
     * Kérésre mindig használható appok: Classroom, e-mail, ChatGPT, Chrome, Google és Beállítások.
     * Ezeket sem a feloldási rendszer, sem a fókuszmód, sem a questek nem zárolják
     * (a korábbi böngészőtiltást ez felülírja).
     */
    val alwaysUsable: List<Pair<String, Set<String>>> = listOf(
        "Classroom" to setOf(CLASSROOM_PACKAGE),
        "E-mail" to setOf("com.google.android.gm", "com.google.android.gm.lite", "com.microsoft.office.outlook",
            "com.android.email", "com.samsung.android.email.provider"),
        "ChatGPT" to setOf("com.openai.chatgpt"),
        "Chrome" to setOf("com.android.chrome"),
        "Google" to setOf("com.google.android.googlequicksearchbox"),
        "Beállítások" to setOf("com.android.settings", "com.miui.securitycenter")
    )
    /** A Beállítások mindig elérhető marad, hogy a védelmet bármikor le lehessen állítani. */
    const val FIXED_USABLE = "Beállítások"
    private val defaultUsablePackages: Set<String> = alwaysUsable.flatMap { it.second }.toSet()
    @Volatile private var usableCache: Set<String>? = null

    /** A mindig használható appok csomagnevei: alapértelmezettek − eltávolítottak + hozzáadottak. */
    fun alwaysUsablePackages(c: Context): Set<String> = usableCache ?: run {
        val p = sp(c)
        val removed = p.getStringSet("always_usable_removed", emptySet()).orEmpty()
        val added = p.getStringSet("always_usable_added", emptySet()).orEmpty()
        val fixed = alwaysUsable.first { it.first == FIXED_USABLE }.second
        ((defaultUsablePackages - removed) + added + fixed).also { usableCache = it }
    }

    fun removedDefaultGroups(c: Context): List<String> {
        val removed = sp(c).getStringSet("always_usable_removed", emptySet()).orEmpty()
        return alwaysUsable.filter { (name, packages) -> name != FIXED_USABLE && packages.all { it in removed } }.map { it.first }
    }

    fun addedUsable(c: Context): Set<String> = sp(c).getStringSet("always_usable_added", emptySet()).orEmpty()

    fun setDefaultGroup(c: Context, name: String, usable: Boolean) {
        if (name == FIXED_USABLE) return
        val packages = alwaysUsable.firstOrNull { it.first == name }?.second ?: return
        val p = sp(c)
        val removed = p.getStringSet("always_usable_removed", emptySet()).orEmpty()
        p.edit().putStringSet("always_usable_removed", if (usable) removed - packages else removed + packages).commit()
        usableCache = null
    }

    fun setAddedUsable(c: Context, pkg: String, usable: Boolean) {
        val p = sp(c)
        val added = p.getStringSet("always_usable_added", emptySet()).orEmpty()
        p.edit().putStringSet("always_usable_added", if (usable) added + pkg else added - pkg).commit()
        usableCache = null
    }

    fun resetAlwaysUsable(c: Context) {
        sp(c).edit().remove("always_usable_removed").remove("always_usable_added").commit()
        usableCache = null
    }

    /** Mentés visszaállítása után a gyorsítótárat újra kell olvasni. */
    fun reloadAlwaysUsable() { usableCache = null }

    @Volatile private var homePackage: String? = null
    /** Az alapértelmezett kezdőképernyő (pl. POCO- vagy Samsung-indító) sem zárolható. */
    private fun launcher(c: Context): String = homePackage ?: runCatching {
        val home = android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_HOME)
        c.packageManager.resolveActivity(home, 0)?.activityInfo?.packageName.orEmpty()
    }.getOrDefault("").also { homePackage = it }

    fun isAlwaysUsable(c: Context, pkg: String): Boolean = pkg in alwaysUsablePackages(c)

    fun isEssential(c: Context, pkg: String): Boolean = pkg == c.packageName || pkg in essentialPackages ||
        pkg in alwaysUsablePackages(c) || (pkg.isNotBlank() && pkg == launcher(c))

    /** Lebegő és osztott ablakban futó appok figyelése (alapból bekapcsolva). */
    fun watchFloatingWindows(c: Context): Boolean = sp(c).getBoolean("watch_floating_windows", true)
    fun setWatchFloatingWindows(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean("watch_floating_windows", enabled).apply()
    }

    /** Opcionális Széf menüpont (PIN-es jegyzetek, fotók, appzár). */
    fun vaultFeature(c: Context): Boolean = sp(c).getBoolean("vault_feature", false)
    fun setVaultFeature(c: Context, enabled: Boolean) { sp(c).edit().putBoolean("vault_feature", enabled).apply() }

    /** Feloldás előtti gondolkodási idő másodpercben (0 = nincs). */
    fun unlockPauseSeconds(c: Context): Int = sp(c).getInt("unlock_pause_seconds", 5).coerceIn(0, 60)
    fun setUnlockPauseSeconds(c: Context, seconds: Int) {
        sp(c).edit().putInt("unlock_pause_seconds", seconds.coerceIn(0, 60)).apply()
    }

    /** Rezgő visszajelzések (fogyó idő, lejáró feloldás). */
    fun vibrations(c: Context): Boolean = sp(c).getBoolean("vibrations", true)
    fun setVibrations(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean("vibrations", enabled).apply()
    }


    /** Kamera nélküli, kézi számlálás az edzős questeknél (alapból engedélyezett). */
    fun manualWorkouts(c: Context): Boolean = sp(c).getBoolean("manual_workouts", true)
    fun setManualWorkouts(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean("manual_workouts", enabled).apply()
    }

    fun alwaysAllowedInFocus(c: Context, pkg: String): Boolean = isEssential(c, pkg) || pkg in focusAllowed

    internal fun focusRule(c: Context, pkg: String): FocusAppRule {
        val saved = sp(c).getString("focus_rule_$pkg", null)
        return FocusAppRule.entries.firstOrNull { it.name == saved } ?: FocusAppRule.DEFAULT
    }

    internal fun setFocusRule(c: Context, pkg: String, rule: FocusAppRule) {
        val editor = sp(c).edit()
        if (rule == FocusAppRule.DEFAULT) editor.remove("focus_rule_$pkg") else editor.putString("focus_rule_$pkg", rule.name)
        editor.apply()
    }

    internal fun selectedSubject(c: Context): FocusSubject =
        FocusSubjects.all(c).firstOrNull { it.id == FocusSubjects.selected(c) } ?: FocusSubjects.general

    internal fun allowedDuringFocus(c: Context, pkg: String, subjectApps: Set<String>? = null): Boolean {
        if (pkg.isBlank() || isEssential(c, pkg)) return true
        return when (focusRule(c, pkg)) {
            FocusAppRule.ALLOW -> true
            FocusAppRule.BLOCK -> false
            FocusAppRule.DEFAULT -> pkg in focusAllowed ||
                pkg in (subjectApps ?: focus(c).getStringSet("subjectApps", emptySet()).orEmpty())
        }
    }

    private val standard = Store.BLOCKED + setOf("com.ss.android.ugc.trill")
    fun blocked(c: Context, pkg: String): Boolean {
        if (isEssential(c, pkg)) return false
        val p = sp(c)
        val canonical = SocialUsage.appKey(pkg)
        return p.getBoolean("blocked_$canonical", p.getBoolean("blocked_$pkg", pkg in standard))
    }
    fun setBlocked(c: Context, pkg: String, enabled: Boolean) {
        sp(c).edit().putBoolean("blocked_" + SocialUsage.appKey(pkg), enabled).apply()
    }
    fun maxBalance(c: Context) = sp(c).getInt("maximum_seconds", 14400)
    fun setMaxBalance(c: Context, sec: Int) {
        sp(c).edit().putInt("maximum_seconds", sec.coerceIn(1800, 21600)).apply()
    }
    fun autoRestart(c:Context)=sp(c).getBoolean("auto_restart",false)
    fun setAutoRestart(c:Context,enabled:Boolean) {
        sp(c).edit().putBoolean("auto_restart",enabled).apply()
    }
    internal fun appearance(c: Context) = sp(c).getString("appearance.theme_id", null)
    internal fun setAppearance(c: Context, id: String) {
        sp(c).edit().putString("appearance.theme_id", id).apply()
    }
    fun theme(c: Context) = sp(c).getString("theme", "menta") ?: "menta"
    fun setTheme(c: Context, value: String) { sp(c).edit().putString("theme", value).apply() }

    private fun today() = LocalDate.now().toString()
    @Synchronized fun emergencyAvailable(c: Context): Boolean =
        sp(c).getString("emergency_date", "") != today() && !SocialUnlockStore.emergencyUsedToday(c)
    @Synchronized fun activateEmergency(c: Context): Boolean {
        if (!emergencyAvailable(c)) return false
        // Ne lehessen az egyéni quest teljes lezárását feloldani.
        if (QuestStore.isCustomTimerLocked(c) || UserQuests.locked(c) || focusLocked(c)) return false
        sp(c).edit().putString("emergency_date", today())
            .putLong("emergency_until", SystemClock.elapsedRealtime() + 180000L).commit()
        return true
    }
    fun emergencyActive(c: Context): Boolean =
        sp(c).getString("emergency_date", "") == today() &&
            SystemClock.elapsedRealtime() < sp(c).getLong("emergency_until", 0L) &&
            !QuestStore.isCustomTimerLocked(c) && !UserQuests.locked(c) && !focusLocked(c)
    fun emergencyLeft(c: Context): Int {
        if (!emergencyActive(c)) return 0
        return ((sp(c).getLong("emergency_until", 0L) - SystemClock.elapsedRealtime()) / 1000L).toInt().coerceAtLeast(0)
    }

    private fun focus(c: Context) = c.getSharedPreferences("fokusz_focus_v1", Context.MODE_PRIVATE)
    fun focusPhase(c: Context): Int = focus(c).getInt("phase", 0) // 0 off,1 active,2 finished
    fun focusTarget(c: Context) = focus(c).getInt("target", 1500)
    internal fun startFocus(c: Context, seconds: Int, subject: FocusSubject = FocusSubjects.general): Boolean {
        if (QuestStore.isTimerLocked(c) || UserQuests.pending(c)) return false
        if (seconds != STARTER_SECONDS && seconds !in 900..7200) return false
        return synchronized(this) {
            if (focusPhase(c) == 1) return@synchronized false
            val deadline = FocusDeadline.start(sampleTime(c), seconds * 1000L)
            focus(c).edit().putInt("phase", 1).putInt("target", seconds).putDeadline(deadline)
                .putString("sessionId", java.util.UUID.randomUUID().toString())
                .putString("subjectId", subject.id).putString("subjectName", subject.name)
                .putStringSet("subjectApps", subject.packages).remove("note").commit()
        }
    }
    fun focusSessionId(c: Context): String = focus(c).getString("sessionId", "").orEmpty()
    fun focusSubjectId(c: Context): String = focus(c).getString("subjectId", "").orEmpty()
    fun focusSubjectName(c: Context): String = focus(c).getString("subjectName", FocusSubjects.general.name)
        ?: FocusSubjects.general.name
    fun focusNote(c: Context): String = focus(c).getString("note", "").orEmpty()

    @Synchronized fun saveFocusNote(c: Context, text: String) {
        if (focusPhase(c) != 1) return
        focus(c).edit().putString("note", text.take(MAX_FOCUS_NOTE)).apply()
    }

    private fun rawFocusNotes(c: Context): JSONArray =
        runCatching { JSONArray(focus(c).getString("pastNotes", "[]")) }.getOrElse { JSONArray() }

    internal fun focusNotes(c: Context): List<FocusNote> {
        val archived = rawFocusNotes(c)
        return (0 until archived.length()).mapNotNull { archived.optJSONObject(it)?.let(FocusNote::fromJson) }
            .sortedByDescending { it.finishedAt }
    }

    private val deadlineMigration = Any()
    @Volatile private var cachedBoot: Int? = null

    internal fun sampleTime(c: Context): FocusTime {
        val boot = cachedBoot ?: runCatching {
            Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, -1)
        }.getOrDefault(-1).also { cachedBoot = it }
        return FocusTime(System.currentTimeMillis(), SystemClock.elapsedRealtime(), boot)
    }

    private fun android.content.SharedPreferences.Editor.putDeadline(deadline: FocusDeadline) =
        putLong("deadlineMillis", deadline.deadlineMillis)
            .putLong("clockWall", deadline.origin.wallMillis).putLong("clockElapsed", deadline.origin.elapsedMillis)
            .putInt("clockBoot", deadline.origin.boot)
            .putLong("pausedAtMillis", deadline.pausedAtMillis).putLong("pauseSpent", deadline.pauseSpentMillis)
            .remove("elapsed").remove("paused").remove("last")

    private fun readDeadline(values: Map<String, *>): FocusDeadline? {
        val end = values["deadlineMillis"] as? Long ?: return null
        val start = FocusTime(
            values["clockWall"] as? Long ?: return null,
            values["clockElapsed"] as? Long ?: return null,
            values["clockBoot"] as? Int ?: -1
        )
        val pauseSpent = (values["pauseSpent"] as? Long ?: 0L)
            .coerceIn(0L, FocusDeadline.PAUSE_LIMIT_MILLIS)
        return FocusDeadline(start, end, values["pausedAtMillis"] as? Long ?: 0L, pauseSpent)
    }

    private fun activeDeadline(c: Context, time: FocusTime): FocusDeadline? {
        val p = focus(c)
        val values = p.all
        if (values["phase"] != 1) return null
        return readDeadline(values) ?: synchronized(deadlineMigration) {
            val latest = p.all
            if (latest["phase"] != 1) return@synchronized null
            readDeadline(latest)?.let { return@synchronized it }
            // A korábbi verzió csak az elhasznált időt mentette.
            val remaining = (latest["target"] as? Int ?: 1500) * 1000L - (latest["elapsed"] as? Long ?: 0L)
            val migrated = FocusDeadline.start(time, remaining, latest["pauseSpent"] as? Long ?: 0L,
                latest["paused"] == true)
            if (p.edit().putDeadline(migrated).commit()) migrated else null
        }
    }

    internal fun focusTimer(c: Context): FocusTimer? {
        val time = sampleTime(c)
        return activeDeadline(c, time)?.view(time)
    }

    @Synchronized fun togglePause(c: Context): Boolean {
        val time = sampleTime(c)
        val next = activeDeadline(c, time)?.togglePause(time) ?: return false
        return focus(c).edit().putDeadline(next).commit()
    }

    fun focusLocked(c: Context): Boolean = (focusTimer(c)?.secondsLeft ?: 0) > 0
    @Synchronized fun claimFocus(c: Context): Boolean {
        val timer = focusTimer(c) ?: return false
        if (timer.secondsLeft > 0) return false
        val target = focusTarget(c)
        val subjectId = focusSubjectId(c)
        val subjectName = focusSubjectName(c)
        val note = focusNote(c).trim()
        val editor = focus(c).edit().putInt("phase", 2)
        if (note.isNotBlank()) {
            val result = FocusNote(subjectId, subjectName, timer.endsAtMillis, target, note)
            editor.putString("pastNotes", rawFocusNotes(c).put(result.toJson()).toString())
        }
        if (!editor.commit()) return false
        val sessionId = focusSessionId(c)
        val credited = Store.addStudyReward(c, target / 2, "Fókuszidő jutalma") +
            PhoneVaultStore.claimBonus(c, sessionId, target)
        val completedDay = Instant.ofEpochMilli(timer.endsAtMillis).atZone(ZoneId.systemDefault()).toLocalDate()
        BossProgress.add(c, "quest_3", target, day = completedDay)
        val title = if (subjectId.isEmpty()) "Mélyfókusz" else "Mélyfókusz · $subjectName"
        ProgressStore.taskFinished(c, "STUDY", target, credited, title = title)
        return true
    }
    @Synchronized fun clearFocus(c: Context) {
        if (focusPhase(c) == 2) focus(c).edit().putInt("phase", 0).remove("note").commit()
    }

}
