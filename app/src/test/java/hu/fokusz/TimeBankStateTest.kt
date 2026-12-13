package hu.fokusz

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class TimeBankStateTest {
    private val monday = LocalDate.of(2026, 12, 7)

    @Test fun classicTenPercentWithoutCap() {
        val next = TimeBankState(monday, 1000, 0, 0).advance(monday.plusDays(1))
        assertEquals(1100, next.ready)
        assertEquals(100, next.interest)
    }

    @Test fun pendingBecomesReadyAndEarnsInterest() {
        val next = TimeBankState(monday, 0, 600, 0).advance(monday.plusDays(1))
        assertEquals(660, next.ready)
        assertEquals(0, next.pending)
    }

    @Test fun noActivityMeansNoInterestButSavingsStay() {
        val next = TimeBankState(monday, 36_000, 0, 0).advance(monday.plusDays(1)) { 0 }
        assertEquals(36_000, next.ready)
        assertEquals(0, next.interest)
    }

    @Test fun interestLimitedByActivity() {
        // 10 óra bank, aznap 40 perc szerzett idő -> 20 perc kamat (nem 60).
        val cap = TimeBank.activityCap(40 * 60)
        val next = TimeBankState(monday, 36_000, 0, 0).advance(monday.plusDays(1)) { cap }
        assertEquals(36_000 + 1200, next.ready)
    }

    @Test fun activityCapHasDailyMaximum() {
        assertEquals(1800, TimeBank.activityCap(5 * 3600))
        assertEquals(0, TimeBank.activityCap(-5))
    }

    @Test fun laterActiveDayStillEarnsAfterIdleDay() {
        val caps = mapOf(monday to 0, monday.plusDays(1) to 600)
        val next = TimeBankState(monday, 36_000, 0, 0).advance(monday.plusDays(2)) { caps[it] }
        assertEquals(36_600, next.ready)
        assertEquals(600, next.interest)
        assertEquals(monday.plusDays(2), next.day)
    }

    @Test fun smallBankSkipsAheadLikeBefore() {
        val next = TimeBankState(monday, 5, 0, 0).advance(monday.plusDays(30)) { 100 }
        assertEquals(monday.plusDays(30), next.day)
        assertEquals(5, next.ready)
    }
}
