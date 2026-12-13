package hu.fokusz

import android.content.Context

data class CoachAward(val count: Int, val awarded: Int, val dailyCapReached: Boolean = false)

object CoachRewards {
    private fun sp(c: Context) =
        c.getSharedPreferences("fokusz_coach_v1",Context.MODE_PRIVATE)

    private fun baseSeconds(mode: String): Int = when (mode) {
        "pushups" -> 12
        "squats", "lunges" -> 6
        "plank" -> 2
        else -> 0
    }

    /** Az AI-edző napi jutalomkerete (a napi questektől független). */
    const val DAILY_CAP_SECONDS = 30 * 60

    fun secondsPerRep(c: Context, mode: String): Int {
        // Fókuszblokk közben minden gyakorlat (3.8-tól a kitörés is) dupla jutalmat ad.
        val multiplier = if (FocusPrefs.focusLocked(c)) 2 else 1
        return baseSeconds(mode) * multiplier
    }

    private fun todayKey() = "earned_" + java.time.LocalDate.now()

    @Synchronized fun earnedToday(c: Context): Int = sp(c).getInt(todayKey(), 0)

    fun leftToday(c: Context): Int = (DAILY_CAP_SECONDS - earnedToday(c)).coerceAtLeast(0)

    @Synchronized fun count(c: Context, mode: String): Int =
        sp(c).getInt("total_$mode",0)

    /** Minden elfogadott ismétlés vagy plank-másodperc azonnal jóváírható. */
    @Synchronized fun recognized(c: Context, mode: String): CoachAward {
        val seconds = secondsPerRep(c, mode)
        if (seconds == 0) return CoachAward(0, 0)
        val s = sp(c)
        val next = (s.getInt("total_$mode", 0).toLong() + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        s.edit().putInt("total_$mode", next).commit()
        ProgressStore.coachReps(c, if (mode == "plank") 0 else 1, mode)
        val allowed = minOf(seconds, leftToday(c))
        if (allowed <= 0) return CoachAward(next, 0, dailyCapReached = true)
        val actual = Store.credit(c, allowed, "Kamerás edzés")
        if (actual > 0) s.edit().putInt(todayKey(), earnedToday(c) + actual).commit()
        ProgressStore.earned(c, actual)
        return CoachAward(next, actual)
    }
}
