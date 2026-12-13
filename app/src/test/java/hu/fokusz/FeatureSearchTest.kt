package hu.fokusz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureSearchTest {
    @Test fun ignoresAccentsAndCase() {
        assertEquals("mentes es visszaallitas", FeatureSearch.normalize("Mentés és Visszaállítás"))
    }

    @Test fun findsBackupWithoutAccents() {
        val results = FeatureSearch.search("mentes")
        assertTrue(results.any { it.section == "Mentés és adatvédelem" })
    }

    @Test fun keywordsMatch() {
        assertTrue(FeatureSearch.search("classroom").any { it.title == "Mindig használható appok" })
        assertTrue(FeatureSearch.search("kamat").any { it.title == "Időbank kamata" })
    }

    @Test fun titleMatchesRankFirst() {
        assertEquals("Statisztika", FeatureSearch.search("statisztika").first().title)
    }

    @Test fun everyTargetPointsToAMenuTab() {
        for (target in FeatureSearch.targets) assertTrue(target.title, MenuStore.entry(target.tab) != null)
    }

    @Test fun emptyQueryGivesNothing() {
        assertTrue(FeatureSearch.search("   ").isEmpty())
    }
}
