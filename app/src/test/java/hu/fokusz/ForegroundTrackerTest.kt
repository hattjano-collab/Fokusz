package hu.fokusz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundTrackerTest {
    private val insta = "com.instagram.android"
    private val home = "com.miui.home"

    @Test fun normalAppSwitchLeavesOnlyNewApp() {
        val t = ForegroundTracker()
        t.apply(ForegroundTracker.Kind.RESUMED, insta, "Main", 1_000)
        t.apply(ForegroundTracker.Kind.PAUSED, insta, "Main", 2_000)
        t.apply(ForegroundTracker.Kind.RESUMED, home, "Launcher", 2_001)
        t.apply(ForegroundTracker.Kind.STOPPED, insta, "Main", 2_300)
        assertEquals(home, t.top())
        assertEquals(listOf(home), t.visiblePackages(3_000))
    }

    @Test fun floatingWindowStaysVisibleBehindHome() {
        val t = ForegroundTracker()
        t.apply(ForegroundTracker.Kind.RESUMED, insta, "Main", 1_000)
        // HyperOS lebegő ablak: az Instagram nem kap PAUSED eseményt, a kezdőképernyő is RESUMED lesz.
        t.apply(ForegroundTracker.Kind.RESUMED, home, "Launcher", 2_000)
        assertEquals(home, t.top())
        assertEquals(listOf(home, insta), t.visiblePackages(3_000))
        assertTrue(t.isVisible(insta))
    }

    @Test fun closingFloatingWindowRemovesIt() {
        val t = ForegroundTracker()
        t.apply(ForegroundTracker.Kind.RESUMED, insta, "Main", 1_000)
        t.apply(ForegroundTracker.Kind.RESUMED, home, "Launcher", 2_000)
        t.apply(ForegroundTracker.Kind.PAUSED, insta, "Main", 5_000)
        assertFalse(t.isVisible(insta))
        assertEquals(listOf(home), t.visiblePackages(6_000))
    }

    @Test fun activityChangeInsideSameAppKeepsItVisible() {
        val t = ForegroundTracker()
        t.apply(ForegroundTracker.Kind.RESUMED, insta, "Main", 1_000)
        t.apply(ForegroundTracker.Kind.PAUSED, insta, "Main", 1_500)
        t.apply(ForegroundTracker.Kind.RESUMED, insta, "Reels", 1_510)
        t.apply(ForegroundTracker.Kind.STOPPED, insta, "Main", 1_800)
        assertEquals(insta, t.top())
    }

    @Test fun staleSecondaryEntryExpiresButTopNeverDoes() {
        val t = ForegroundTracker(secondaryMaxAgeMillis = 10_000)
        t.apply(ForegroundTracker.Kind.RESUMED, insta, "Main", 1_000)
        t.apply(ForegroundTracker.Kind.RESUMED, home, "Launcher", 2_000)
        assertEquals(listOf(home), t.visiblePackages(50_000))
    }

    @Test fun shutdownClearsEverything() {
        val t = ForegroundTracker()
        t.apply(ForegroundTracker.Kind.RESUMED, insta, "Main", 1_000)
        t.apply(ForegroundTracker.Kind.RESET, "android", null, 2_000)
        assertEquals("", t.top())
    }
}
