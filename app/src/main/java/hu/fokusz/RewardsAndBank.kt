package hu.fokusz

import android.content.Context
import java.time.LocalDate

internal data class TimeBankState(val day: LocalDate, val ready: Int, val pending: Int, val interest: Int) {
    fun addRemainder(seconds: Int): TimeBankState = copy(
        pending = minOf((Store.MAX_SAFE_SECONDS - ready).toLong(), pending + seconds.toLong()).toInt()
    )

    /**
     * Napváltások a céldátumig. A [cap] egy nap aktivitásából adja az aznap éjjel jóváírható
     * kamat felső határát (null = nincs korlát, a régi napi 10%).
     */
    fun advance(target: LocalDate, cap: (LocalDate) -> Int? = { null }): TimeBankState {
        var state = this
        while (state.day < target) {
            val stock = minOf(Store.MAX_SAFE_SECONDS.toLong(), state.ready.toLong() + state.pending).toInt()
            val full = minOf(stock / 10, Store.MAX_SAFE_SECONDS - stock)
            val limit = if (full > 0) cap(state.day) else null
            val interest = if (limit == null) full else minOf(full, limit.coerceAtLeast(0))
            // Ha semmi nem kamatozhat, a hátralévő napok átugorhatók. Korlátozott kamatnál nem:
            // egy későbbi aktív nap még hozhat kamatot.
            if (full == 0 && state.pending == 0) return TimeBankState(target, stock, 0, 0)
            state = TimeBankState(state.day.plusDays(1), stock + interest, 0, interest)
        }
        return state
    }
}

object TimeBank {
    private const val DAY = "timebank_day"
    private const val READY = "timebank_ready"
    private const val PENDING = "timebank_pending"
    private const val INTEREST = "timebank_interest"

    private fun parseDate(value: String?): LocalDate? = value?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    internal fun read(c: Context, wallet: android.content.SharedPreferences, fallback: LocalDate): TimeBankState {
        parseDate(wallet.getString(DAY, null))?.let {
            return TimeBankState(it, wallet.getInt(READY, 0), wallet.getInt(PENDING, 0), wallet.getInt(INTEREST, 0))
        }
        val old = c.getSharedPreferences("fokusz_timebank_v1", Context.MODE_PRIVATE)
        val day = parseDate(old.getString("lastSettledDate", null))
            ?: parseDate(old.getString("pendingDay", null)) ?: fallback
        val ready = old.getInt("ready", 0).coerceIn(0, Store.MAX_SAFE_SECONDS)
        val pending = old.getInt("pending", 0).coerceIn(0, Store.MAX_SAFE_SECONDS - ready)
        return TimeBankState(day, ready, pending, old.getInt("lastInterestAwarded", 0).coerceAtLeast(0))
    }

    internal fun write(editor: android.content.SharedPreferences.Editor, state: TimeBankState) {
        editor.putString(DAY, state.day.toString()).putInt(READY, state.ready)
            .putInt(PENDING, state.pending).putInt(INTEREST, state.interest)
    }

    internal fun migrated(wallet: android.content.SharedPreferences): Boolean = wallet.contains(DAY)
    fun ready(c: Context): Int = Store.bank(c).ready
    fun waiting(c: Context): Int = Store.bank(c).pending
    fun earnedToday(c: Context): Int = Store.bank(c).interest
    private fun projection(c: Context): TimeBankState {
        val state = Store.bank(c)
        return state.addRemainder(Store.bal(c)).advance(state.day.plusDays(1), interestCap(c))
    }

    /** Aktivitáshoz kötött kamat felső határa naponként: az aznap szerzett idő fele, legfeljebb 30 perc. */
    const val ACTIVITY_INTEREST_DAILY_MAX = 1800
    fun activityCap(earnedThatDay: Int): Int = minOf(earnedThatDay.coerceAtLeast(0) / 2, ACTIVITY_INTEREST_DAILY_MAX)

    /** A kamatkorlát függvénye: kikapcsolt beállításnál nincs korlát (napi 10%). */
    internal fun interestCap(c: Context): (LocalDate) -> Int? {
        if (!FocusPrefs.activityInterest(c)) return { null }
        val app = c.applicationContext
        return { day -> activityCap(ProgressStore.earnedOn(app, day)) }
    }
    fun projectedTomorrow(c: Context): Int = projection(c).ready
    fun projectedInterest(c: Context): Int = projection(c).interest
    fun deposit(c: Context, seconds: Int): Boolean = Store.transferBank(c, seconds, deposit = true)
    fun withdraw(c: Context, seconds: Int): Boolean = Store.transferBank(c, seconds, deposit = false)
}
