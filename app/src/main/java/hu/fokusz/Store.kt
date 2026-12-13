package hu.fokusz

import android.content.Context
import java.time.LocalDate
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

object Store {
    const val DAILY = 1800 // 30 perc másodpercben
    // Gyakorlati, egész számokkal biztonságosan kezelhető műszaki plafon (~63 év),
    // nincs napi vagy játékalkalmakra vonatkozó korlátozás.
    const val MAX_SAFE_SECONDS = 2_000_000_000
    val BLOCKED = setOf(
        "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.instagram.android",
        "com.google.android.youtube", "com.snapchat.android", "com.twitter.android",
        "com.facebook.katana", "com.reddit.frontpage"
    )
    // További közösségi appok, melyek az aktív quest alatt blokkoltak.
    val QUEST_SOCIAL = setOf(
        "com.discord", "com.whatsapp", "org.telegram.messenger",
        "com.facebook.orca", "com.instagram.barcelona", "com.pinterest",
        "com.linkedin.android", "com.bereal.ft", "com.tumblr",
        "xyz.blueskyweb.app", "com.viber.voip", "com.skype.raider"
    )
    // Webes közösségi oldalak miatt az egyéni quest alatt böngészők sem használhatók.
    val BROWSERS = setOf(
        "com.android.chrome", "org.mozilla.firefox", "com.brave.browser",
        "com.microsoft.emmx", "com.opera.browser", "com.opera.mini.native",
        "com.sec.android.app.sbrowser", "com.duckduckgo.mobile.android",
        "com.mi.globalbrowser", "com.UCMobile.intl", "com.kiwibrowser.browser"
    )
    private fun sp(c: Context) = c.getSharedPreferences("f", 0)
    private const val WALLET_DEBITS = "backup_wallet_debits"
    private const val INSTALLATION = "backup_installation"
    /** Időbankból és célperselyekből összesen kivett idő (a mentés-visszaállítás egyeztetéséhez). */
    private const val BANK_OUT = "bank_out_total"
    private const val LAST_RESTORE = "backup_last_restore"
    private const val LAST_BACKUP_ID = "backup_last_id"
    private const val QUIZ_ATTEMPTS = "quiz_attempts_v1"
    private const val CHESS_REWARD = "chess_reward_"
    private const val STUDY_CLAIM = "study_claim_"
    private const val QUEST_RECEIPT = "user_quest_reward_"

    internal data class BackupWallet(
        val day: LocalDate,
        val balance: Int,
        val debits: Long,
        val installation: String
    )

    internal data class BackupWalletData(
        val wallet: BackupWallet,
        val chessReceipts: Set<String>,
        val studyReceipts: Set<String>,
        val quizAttempts: JSONArray,
        val bossReceipts: Set<String> = emptySet()
    )

    @Synchronized internal fun walletBackup(c: Context): BackupWalletData {
        bal(c)
        val preferences = sp(c)
        val day = LocalDate.now()
        val dayKey = day.toString()
        val isCurrentDay = preferences.getString("d", null) == dayKey
        val installation = preferences.getString(INSTALLATION, null) ?: UUID.randomUUID().toString().also {
            check(preferences.edit().putString(INSTALLATION, it).commit())
        }
        val saved = preferences.all
        val wallet = BackupWallet(
            day,
            if (isCurrentDay) preferences.getInt("b", DAILY) else DAILY,
            if (isCurrentDay) preferences.getLong(WALLET_DEBITS, 0L) else 0L,
            installation
        )
        return BackupWalletData(
            wallet,
            saved.keys.filterTo(mutableSetOf()) { it.startsWith(CHESS_REWARD) },
            saved.keys.filterTo(mutableSetOf()) { it.startsWith(STUDY_CLAIM) && saved[it] == dayKey },
            JSONArray(preferences.getString(QUIZ_ATTEMPTS, "[]") ?: "[]"),
            saved.keys.filterTo(mutableSetOf()) { it.startsWith(QUEST_RECEIPT + "personal_boss_") }
        )
    }

    @Synchronized internal fun restoreWalletBackup(
        c: Context,
        backup: BackupWalletData,
        backupId: String,
        issuedAt: Long
    ): Boolean {
        val preferences = sp(c)
        require(backupId != preferences.getString(LAST_BACKUP_ID, null) &&
            issuedAt > preferences.getLong(LAST_RESTORE, 0L)) {
            "Ezt a mentést vagy egy frissebb változatát már visszaállítottad."
        }
        bal(c)
        val editor = preferences.edit().putString(LAST_BACKUP_ID, backupId).putLong(LAST_RESTORE, issuedAt)
        val localAttempts = JSONArray(preferences.getString(QUIZ_ATTEMPTS, "[]") ?: "[]")
        editor.putString(QUIZ_ATTEMPTS, mergeQuizAttempts(localAttempts, backup.quizAttempts).toString())
        // A már jutalmazott eredmény az import után sem adhat jóvá újra időt.
        for (key in backup.chessReceipts) {
            if (!preferences.contains(key)) editor.putInt(key, 0)
        }
        for (key in backup.bossReceipts) {
            if (!preferences.contains(key)) editor.putInt(key, 0)
        }
        val today = LocalDate.now()
        val todayKey = today.toString()
        val restoreBalance = backup.wallet.day == today
        var delta = 0
        if (restoreBalance) {
            val sameDay = preferences.getString("d", null) == todayKey
            val localDebits = if (sameDay) preferences.getLong(WALLET_DEBITS, 0L) else 0L
            val sameInstallation = preferences.getString(INSTALLATION, null) == backup.wallet.installation
            val unrepresentedDebits = if (sameInstallation) {
                (localDebits - backup.wallet.debits).coerceAtLeast(0L)
            } else {
                localDebits
            }
            val newBalance = (backup.wallet.balance.toLong() - unrepresentedDebits).coerceAtLeast(0L).toInt()
            val oldBalance = if (sameDay) preferences.getInt("b", DAILY) else DAILY
            delta = newBalance - oldBalance
            editor.putString("d", todayKey).putInt("b", newBalance).putLong(WALLET_DEBITS, localDebits)
            for (key in backup.studyReceipts) editor.putString(key, todayKey)
        }
        check(editor.commit()) { "Az időkeretet és a jutalmak előzményeit nem sikerült menteni." }
        if (delta != 0) ScreenTimeLedger.record(c, "Időkeret visszaállítása mentésből", delta)
        return restoreBalance
    }

    private fun mergeQuizAttempts(local: JSONArray, imported: JSONArray): JSONArray {
        val entries = linkedMapOf<String, JSONObject>()
        for (array in listOf(local, imported)) {
            for (index in 0 until array.length()) {
                val row = array.getJSONObject(index)
                val id = row.getString("id")
                val existing = entries[id]
                if (existing == null) {
                    entries[id] = row
                } else {
                    val fingerprints = linkedSetOf<String>()
                    for (aliases in listOf(existing.optJSONArray("fingerprints"), row.optJSONArray("fingerprints"))) {
                        if (aliases == null) continue
                        for (alias in 0 until aliases.length()) fingerprints.add(aliases.getString(alias))
                    }
                    existing.put("fingerprints", JSONArray(fingerprints))
                }
            }
        }
        return JSONArray(entries.values)
    }

    @Synchronized fun creditChessGame(c: Context, gameId: String, seconds: Int): Int {
        val prefs = sp(c)
        val rewardKey = CHESS_REWARD + gameId
        if (prefs.contains(rewardKey)) return prefs.getInt(rewardKey, 0)
        val old = bal(c)
        val updated = (old + seconds).coerceAtMost(rewardCeiling(c, old))
        val credited = updated - old
        check(prefs.edit().putInt("b", updated).putInt(rewardKey, credited).commit()) {
            "A sakkjutalmat nem sikerült menteni."
        }
        ScreenTimeLedger.record(c, "Sakkjutalom", credited)
        return credited
    }

    @Synchronized internal fun creditUserQuest(c: Context, runId: String, seconds: Int,
                                              reason: String = "Saját quest jutalma"): Int? {
        val p = sp(c)
        val receipt = QUEST_RECEIPT + runId
        if (p.contains(receipt)) return p.getInt(receipt, 0)
        val old = bal(c)
        if (seconds !in 0..(MAX_SAFE_SECONDS - old)) return null
        // 3.7: a saját questek is a Beállításokban megadott jutalomplafonig növelik az egyenleget,
        // ahogy a többi questjutalom. A nyugta a ténylegesen jóváírt összeget őrzi.
        val credited = minOf(seconds, (rewardCeiling(c, old) - old).coerceAtLeast(0))
        if (!p.edit().putInt("b", old + credited).putInt(receipt, credited).commit()) return null
        ScreenTimeLedger.record(c, reason, credited)
        return credited
    }

    internal fun hasPersonalBossReceipt(c: Context, week: String): Boolean =
        sp(c).contains(QUEST_RECEIPT + "personal_boss_" + week)

    @Synchronized fun bal(c: Context): Int {
        val settings = sp(c)
        val today = WeeklyWalletClock.today()
        val previous = settings.getString("d", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (previous != null && previous >= today) return settings.getInt("b", DAILY)
        val oldBalance = settings.getInt("b", 0)
        var bank = TimeBank.read(c, settings, previous ?: today)
        val cap = TimeBank.interestCap(c)
        val closingWeek = previous?.let(WeeklyWalletClock::monday)
        val cutoff = closingWeek?.plusWeeks(1)
        val shouldHold = closingWeek != null && cutoff != null && today >= cutoff &&
            settings.getString("weekly_active", null) == closingWeek.toString()
        val held = if (shouldHold) {
            val closedDay = checkNotNull(previous)
            val sunday = checkNotNull(cutoff).minusDays(1)
            val oldBank = bank.advance(closedDay, cap)
            if (closedDay < sunday) {
                val closed = oldBank.addRemainder(oldBalance).advance(sunday, cap)
                closed.ready.toLong() + closed.pending
            } else oldBank.ready.toLong() + oldBank.pending + oldBalance
        } else null
        if (held != null) {
            bank = TimeBankState(today, 0, 0, 0)
        } else if (previous != null) {
            bank = bank.advance(previous, cap)
            if (bank.day < today) {
                bank = bank.addRemainder(oldBalance)
            } else {
                // A korábbi bankverzió már elszámolhatta ezt a napot a napi egyenleg előtt.
                val added = minOf(oldBalance.toLong() * 11 / 10, (MAX_SAFE_SECONDS - bank.ready - bank.pending).toLong()).toInt()
                bank = bank.copy(ready = bank.ready + added)
            }
        }
        bank = bank.advance(today, cap)
        val editor = settings.edit().putString("d", today.toString()).putInt("b", DAILY).remove(WALLET_DEBITS)
        TimeBank.write(editor, bank)
        if (held != null) editor.putLong("weekly_hold_$closingWeek", held)
        if (!editor.commit()) return settings.getInt("b", DAILY)
        if (held == null && previous != null && oldBalance > 0) ScreenTimeLedger.record(c, "Napi maradék átvezetése a bankba", -oldBalance)
        ScreenTimeLedger.record(c, "Napi alapkeret", DAILY)
        return DAILY
    }

    @Synchronized internal fun bank(c: Context): TimeBankState {
        bal(c)
        val settings = sp(c)
        val state = TimeBank.read(c, settings, WeeklyWalletClock.today())
        val rolled = state.advance(WeeklyWalletClock.today(), TimeBank.interestCap(c))
        if (rolled != state || !TimeBank.migrated(settings)) {
            val edit = settings.edit()
            TimeBank.write(edit, rolled)
            edit.commit()
        }
        return rolled
    }

    @Synchronized internal fun weeklySnapshot(c: Context): Pair<Int, Int> {
        val wallet = bal(c)
        val savings = bank(c)
        return wallet to (savings.ready.toLong() + savings.pending).coerceAtMost(MAX_SAFE_SECONDS.toLong()).toInt()
    }

    @Synchronized internal fun registerWeeklyPeriod(c: Context, week: String) {
        val day = runCatching { LocalDate.parse(week) }.getOrNull() ?: return
        if (day != WeeklyWalletClock.monday(day)) return
        val p = sp(c)
        if (p.getString("weekly_active", null) != week) p.edit().putString("weekly_active", week).commit()
    }

    @Synchronized internal fun applyWeeklyReceipt(c: Context, result: WeeklyReceipt): Boolean {
        val week = runCatching { LocalDate.parse(result.week) }.getOrNull() ?: return false
        if (week.plusWeeks(1) > WeeklyWalletClock.today()) return false
        if (result.closing !in 0L..MAX_SAFE_SECONDS.toLong() * 2 ||
            result.retainedTenths !in 0L..result.closing * 10L) return false
        val wallet = bal(c)
        val savings = bank(c)
        val p = sp(c)
        val holdKey = "weekly_hold_${result.week}"
        if (!p.contains(holdKey)) return false
        val frozen = p.getLong(holdKey, 0L)
        val assessedLoss = result.closing * 10L - result.retainedTenths
        val afterLoss = (frozen * 10L - assessedLoss).coerceAtLeast(0L)
        val interestBase = (afterLoss / 10L).coerceAtMost(MAX_SAFE_SECONDS.toLong()).toInt()
        val matured = TimeBankState(week.plusDays(6), interestBase, 0, 0)
            .advance(WeeklyWalletClock.today(), TimeBank.interestCap(c))
        val weeklyInterest = matured.ready.toLong() - interestBase
        val pending = afterLoss + weeklyInterest * 10L + p.getLong("weekly_remainder_tenths", 0L)
        val bankCapacity = MAX_SAFE_SECONDS - savings.ready - savings.pending
        val addedBank = minOf(bankCapacity.toLong(), pending / 10L).toInt()
        val addedWallet = minOf((MAX_SAFE_SECONDS - wallet).toLong(), pending / 10L - addedBank).toInt()
        val editor = p.edit().remove(holdKey).putInt("b", wallet + addedWallet)
            .putLong("weekly_applied_${result.week}", afterLoss)
            .putLong("weekly_remainder_tenths", pending - (addedBank.toLong() + addedWallet) * 10L)
        val creditedInterest = minOf(weeklyInterest, addedBank.toLong()).toInt()
        val todayInterest = minOf(matured.interest, creditedInterest)
        TimeBank.write(editor, savings.copy(ready = savings.ready + addedBank,
            interest = (savings.interest.toLong() + todayInterest).coerceAtMost(MAX_SAFE_SECONDS.toLong()).toInt()))
        if (!editor.commit()) return false
        ScreenTimeLedger.record(c, "Heti megtartás", addedBank - creditedInterest)
        ScreenTimeLedger.record(c, "Heti megtartás bankkamata", creditedInterest)
        ProgressStore.updateWidget(c)
        return true
    }

    internal fun weeklyAppliedTenths(c: Context, week: String): Long? =
        sp(c).getLong("weekly_applied_$week", -1L).takeIf { it >= 0L }

    internal fun transferBank(c: Context, seconds: Int, deposit: Boolean): Boolean {
        synchronized(this) {
            if (seconds <= 0) return false
            val balance = bal(c)
            val existing = bank(c)
            if (deposit && (seconds > balance || seconds > MAX_SAFE_SECONDS - existing.ready - existing.pending)) return false
            if (!deposit && (seconds > existing.ready || seconds > MAX_SAFE_SECONDS - balance)) return false
            val delta = if (deposit) -seconds else seconds
            val settings = sp(c)
            val editor = settings.edit().putInt("b", balance + delta)
            if (deposit) editor.putLong(WALLET_DEBITS, settings.getLong(WALLET_DEBITS, 0L) + seconds)
            else editor.putLong(BANK_OUT, settings.getLong(BANK_OUT, 0L) + seconds)
            TimeBank.write(editor, existing.copy(ready = existing.ready - delta))
            if (!editor.commit()) return false
            ScreenTimeLedger.record(c, if (deposit) "Befizetés az időbankba" else "Kivét az időbankból", delta)
        }
        ProgressStore.updateWidget(c)
        return true
    }

    fun add(c: Context, sec: Int, reason: String = "Egyenlegváltozás"): Int {
        val (balance) = updateBalance(c, sec.toLong(), reason, capReward = true)
        if (sec > 0 || balance % 15 == 0) ProgressStore.updateWidget(c)
        return balance
    }

    fun credit(c: Context, seconds: Int, reason: String): Int {
        if (seconds <= 0) return 0
        val (_, credited) = updateBalance(c, seconds.toLong(), reason, capReward = true)
        if (credited > 0) ProgressStore.updateWidget(c)
        return credited
    }

    /** A játéknyeremény és banki kivét a felhasználó által beállított plafon fölé is kerülhet. */
    fun addUncapped(c: Context, seconds: Long, reason: String = "Egyenlegváltozás"): Int {
        val (balance) = updateBalance(c, seconds, reason, capReward = false)
        ProgressStore.updateWidget(c)
        return balance
    }

    @Synchronized private fun updateBalance(c: Context, seconds: Long, reason: String, capReward: Boolean): Pair<Int, Int> {
        val old = bal(c)
        val ceiling = if (capReward && seconds > 0) rewardCeiling(c, old) else MAX_SAFE_SECONDS
        val delta = seconds.coerceIn(-old.toLong(), (ceiling - old).toLong()).toInt()
        val balance = old + delta
        if (!saveBalance(c, balance, delta, reason)) return old to 0
        return balance to delta
    }

    private fun saveBalance(c: Context, balance: Int, delta: Int, reason: String): Boolean {
        if (delta == 0) return true
        val preferences = sp(c)
        val editor = preferences.edit().putInt("b", balance)
        if (delta < 0) {
            editor.putLong(WALLET_DEBITS, preferences.getLong(WALLET_DEBITS, 0L) - delta)
        }
        if (!editor.commit()) return false
        ScreenTimeLedger.record(c, reason, delta)
        return true
    }

    fun spend(c: Context, seconds: Int, reason: String): Boolean {
        val balance = synchronized(this) {
            val old = bal(c)
            if (seconds <= 0 || seconds > old || !saveBalance(c, old - seconds, -seconds, reason)) return false
            old - seconds
        }
        if (seconds > 1 || balance % 15 == 0) ProgressStore.updateWidget(c)
        return true
    }

    fun creditUncappedExact(c: Context, seconds: Int, reason: String): Boolean {
        synchronized(this) {
            val old = bal(c)
            if (seconds <= 0 || seconds > MAX_SAFE_SECONDS - old ||
                !saveBalance(c, old + seconds, seconds, reason)) return false
        }
        ProgressStore.updateWidget(c)
        return true
    }

    internal enum class QuizWrite { SAVED, HISTORY_CHANGED, LIMIT_REACHED, STORAGE_ERROR }

    internal fun quizAttempts(c: Context): String = sp(c).getString(QUIZ_ATTEMPTS, "[]") ?: "[]"

    internal fun commitQuizAttempt(c: Context, previous: String, history: String, seconds: Int): QuizWrite {
        synchronized(this) {
            val prefs = sp(c)
            if (quizAttempts(c) != previous) return QuizWrite.HISTORY_CHANGED
            val balance = bal(c)
            if (seconds < 0 || seconds > MAX_SAFE_SECONDS - balance) return QuizWrite.LIMIT_REACHED
            // 3.8: a kvízjutalom is a beállított jutalomplafonig növeli az egyenleget.
            val credited = minOf(seconds, (rewardCeiling(c, balance) - balance).coerceAtLeast(0))
            val edit = prefs.edit().putString(QUIZ_ATTEMPTS, history)
            if (credited > 0) edit.putInt("b", balance + credited)
            if (!edit.commit()) return QuizWrite.STORAGE_ERROR
            ScreenTimeLedger.record(c, "Javított kvíz", credited)
            // A kvízjutalom is aktivitásnak számít a bankkamatnál és a statisztikában.
            ProgressStore.earned(c, credited)
        }
        if (seconds > 0) ProgressStore.updateWidget(c)
        return QuizWrite.SAVED
    }

    private fun rewardCeiling(c: Context, balance: Int): Int =
        maxOf(balance, FocusPrefs.maxBalance(c)).coerceAtMost(MAX_SAFE_SECONDS)

    data class Goal(val id: String, val title: String, val target: Int, val perReward: Int, val saved: Int)

    /** A telepítés azonosítója (mentésnél és visszaállításnál az egyeztetéshez). */
    internal fun installation(c: Context): String = sp(c).getString(INSTALLATION, null).orEmpty()

    /** Az időbank és a célperselyek mentése. */
    @Synchronized internal fun bankBackup(c: Context): JSONObject {
        walletBackup(c)
        val state = bank(c)
        val p = sp(c)
        return JSONObject().put("day", state.day.toString()).put("ready", state.ready).put("pending", state.pending)
            .put("out", p.getLong(BANK_OUT, 0L)).put("installation", p.getString(INSTALLATION, ""))
            .put("goals", p.getString("savings_goals", "[]"))
    }

    /**
     * Időbank visszaállítása. Ugyanazon a telepítésen a mentés óta kivett időt levonjuk, így
     * egy régebbi mentés nem adhatja vissza a már felhasznált perceket. A mentés napja óta
     * eltelt napokra a szokásos (aktivitáshoz kötött) kamat jár. Visszaadja az új bankösszeget.
     */
    @Synchronized internal fun restoreBank(c: Context, json: JSONObject): Long {
        val today = WeeklyWalletClock.today()
        val current = bank(c)
        val p = sp(c)
        val day = LocalDate.parse(json.getString("day")).let { if (it > today) today else it }
        var ready = json.getLong("ready").coerceIn(0L, MAX_SAFE_SECONDS.toLong())
        var pending = json.getLong("pending").coerceIn(0L, MAX_SAFE_SECONDS - ready)
        val sameInstallation = json.optString("installation") == p.getString(INSTALLATION, null)
        if (sameInstallation) {
            var spent = (p.getLong(BANK_OUT, 0L) - json.optLong("out", 0L)).coerceAtLeast(0L)
            val fromReady = minOf(spent, ready)
            ready -= fromReady
            spent -= fromReady
            pending = (pending - spent).coerceAtLeast(0L)
        }
        val restored = TimeBankState(day, ready.toInt(), pending.toInt(), 0).advance(today, TimeBank.interestCap(c))
        val editor = p.edit()
        TimeBank.write(editor, restored)
        // A célperselyeket csak üres helyi állapotba (pl. újratelepítés után) töltjük vissza.
        val goalsText = json.optString("goals", "[]")
        if (goals(c).isEmpty() && validGoals(goalsText)) editor.putString("savings_goals", goalsText)
        if (!editor.commit()) error("Az időbankot nem sikerült menteni.")
        val before = current.ready.toLong() + current.pending
        val after = restored.ready.toLong() + restored.pending
        val delta = (after - before).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
        if (delta != 0) ScreenTimeLedger.record(c, "Időbank visszaállítása mentésből", delta)
        return after
    }

    private fun validGoals(text: String): Boolean = runCatching {
        val array = JSONArray(text)
        require(array.length() <= 100)
        for (index in 0 until array.length()) {
            val item = array.getJSONArray(index)
            require(item.getString(1).isNotBlank() && item.getString(1).length <= 80)
            val target = item.getInt(2)
            require(target in 1..MAX_SAFE_SECONDS && item.getInt(3) in 0..target && item.getInt(4) in 0..target)
        }
    }.isSuccess

    @Synchronized fun goals(c: Context): List<Goal> {
        val raw = sp(c).getString("savings_goals", "[]") ?: "[]"
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONArray(index) ?: return@mapNotNull null
            Goal(item.optString(0), item.optString(1), item.optInt(2), item.optInt(3), item.optInt(4))
        }
    }

    private fun encodeGoals(goals: List<Goal>): String {
        val array = JSONArray()
        for (goal in goals) {
            array.put(JSONArray().put(goal.id).put(goal.title).put(goal.target).put(goal.perReward).put(goal.saved))
        }
        return array.toString()
    }

    @Synchronized fun createGoal(c: Context, title: String, target: Int, perReward: Int): Boolean {
        val name = title.trim()
        if (name.isBlank() || target !in 1..MAX_SAFE_SECONDS || perReward !in 0..target) return false
        val goal = Goal(UUID.randomUUID().toString(), name, target, perReward, 0)
        return sp(c).edit().putString("savings_goals", encodeGoals(goals(c) + goal)).commit()
    }

    @Synchronized fun setGoalAllocation(c: Context, id: String, perReward: Int): Boolean {
        val all = goals(c)
        val goal = all.firstOrNull { it.id == id } ?: return false
        if (perReward !in 0..goal.target) return false
        val next = all.map { if (it.id == id) it.copy(perReward = perReward) else it }
        return sp(c).edit().putString("savings_goals", encodeGoals(next)).commit()
    }

    fun closeGoal(c: Context, id: String): Boolean {
        synchronized(this) {
            val all = goals(c)
            val goal = all.firstOrNull { it.id == id } ?: return false
            val balance = bal(c)
            if (balance.toLong() + goal.saved > MAX_SAFE_SECONDS) return false
            val prefs = sp(c)
            if (!prefs.edit().putInt("b", balance + goal.saved)
                    .putLong(BANK_OUT, prefs.getLong(BANK_OUT, 0L) + goal.saved)
                    .putString("savings_goals", encodeGoals(all.filter { it.id != id })).commit()) return false
            ScreenTimeLedger.record(c, "Célpersely kivétele: ${goal.title}", goal.saved)
        }
        ProgressStore.updateWidget(c)
        return true
    }

    fun addStudyReward(c: Context, seconds: Int, reason: String = "Tanulási jutalom"): Int =
        creditStudy(c, seconds, reason, null) ?: 0

    fun claimStudyReward(c: Context, seconds: Int, claimKey: String): Int? =
        creditStudy(c, seconds, "Tanulási jutalom", STUDY_CLAIM + claimKey)

    private fun creditStudy(c: Context, seconds: Int, reason: String, claimKey: String?): Int? {
        if (seconds <= 0) return 0
        val credited = synchronized(this) {
            val old = bal(c)
            val prefs = sp(c)
            val date = prefs.getString("d", null)
            if (claimKey != null && prefs.getString(claimKey, null) == date) return null
            var unallocated = seconds
            val all = goals(c)
            val next = all.map { goal ->
                val amount = minOf(unallocated, goal.perReward, (goal.target - goal.saved).coerceAtLeast(0))
                unallocated -= amount
                goal.copy(saved = goal.saved + amount)
            }
            val available = minOf(unallocated, rewardCeiling(c, old) - old)
            val editor = prefs.edit().putInt("b", old + available)
            if (next != all) editor.putString("savings_goals", encodeGoals(next))
            if (claimKey != null) editor.putString(claimKey, date)
            if (!editor.commit()) return 0
            val total = seconds - unallocated + available
            ScreenTimeLedger.record(c, reason, total)
            for ((previous, goal) in all.zip(next)) {
                ScreenTimeLedger.record(c, "Célpersely befizetése: ${goal.title}", previous.saved - goal.saved)
            }
            total
        }
        if (credited > 0) ProgressStore.updateWidget(c)
        return credited
    }
}
