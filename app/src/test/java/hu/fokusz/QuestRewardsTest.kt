package hu.fokusz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class QuestRewardsTest {
    @Test fun timedIsThreeQuartersRoundedToMinutes() {
        assertEquals(15 * 60, QuestRewards.timed(20 * 60))
        assertEquals(11 * 60, QuestRewards.timed(15 * 60))
        assertEquals(8 * 60, QuestRewards.timed(10 * 60))
        assertEquals(9 * 60, QuestRewards.timed(12 * 60))
        assertEquals(19 * 60, QuestRewards.timed(25 * 60))
        assertEquals(0, QuestRewards.timed(0))
    }

    @Test fun exerciseScalesWithGoal() {
        assertEquals(5 * 60, QuestRewards.exercise("pushups", 10))
        assertEquals(10 * 60, QuestRewards.exercise("pushups", 20))
        assertEquals(8 * 60, QuestRewards.exercise("squats", 20))
        assertEquals(8 * 60, QuestRewards.exercise("lunges", 12))
        assertEquals(7 * 60, QuestRewards.exercise("plank", 30))
    }

    @Test fun manualCountingGivesThreeQuarters() {
        assertEquals(450, QuestRewards.manual(600))
    }

    @Test fun userQuestRewardCapIsFloored() {
        assertEquals(0, UserQuests.maxReward(60))
        assertEquals(11 * 60, UserQuests.maxReward(15 * 60))
        assertEquals(45 * 60, UserQuests.maxReward(60 * 60))
    }

    @Test fun streakShieldOncePerIsoWeek() {
        val wednesday = LocalDate.of(2026, 12, 9)
        assertTrue(Streaks.shieldAvailable(null, wednesday))
        val used = Streaks.week(wednesday)
        assertFalse(Streaks.shieldAvailable(used, wednesday.plusDays(2)))
        assertTrue(Streaks.shieldAvailable(used, wednesday.plusDays(7)))
    }
}
