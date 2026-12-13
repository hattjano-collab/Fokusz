package hu.fokusz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessPuzzleTest {
    // A Lichess API dokumentációjának példája (puzzles-getNewPuzzle).
    private val sample = """{"game":{"id":"Mn1kCgRs","pgn":"d4 Nf6"},"puzzle":{"id":"BTkoS","rating":1716,"plays":4628,
        "solution":["h3d7","g8f7","h1h7","g7h7","d7f7"],"themes":["deflection","endgame","pin"],
        "fen":"1r4q1/pb4k1/1p1p2p1/2pP2P1/2Pb1P2/1P5Q/P5K1/7R w - - 1 1","lastMove":"d8g8","initialPly":61}}"""

    @Test fun parsesLichessPuzzle() {
        val puzzle = PuzzleStore.parsePuzzle(sample)
        assertEquals("BTkoS", puzzle.id)
        assertEquals(1716, puzzle.rating)
        assertEquals(5, puzzle.solution.size)
        assertEquals("d8g8", puzzle.lastMove)
        val position = PuzzlePosition.fromFen(puzzle.fen)
        assertTrue(position.whiteToMove)
        assertEquals('Q', position.at(PuzzlePosition.index("h3")))
        assertEquals('q', position.at(PuzzlePosition.index("g8")))
    }

    @Test fun playsWholeSolution() {
        val puzzle = PuzzleStore.parsePuzzle(sample)
        var position = PuzzlePosition.fromFen(puzzle.fen)
        for (move in puzzle.solution) position = position.play(move)
        assertEquals('Q', position.at(PuzzlePosition.index("f7")))
        assertEquals('k', position.at(PuzzlePosition.index("h7")))
        assertFalse(position.whiteToMove)
    }

    @Test fun castlingMovesRook() {
        val start = PuzzlePosition.fromFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1")
        val short = start.play("e1g1")
        assertEquals('K', short.at(PuzzlePosition.index("g1")))
        assertEquals('R', short.at(PuzzlePosition.index("f1")))
        assertEquals(' ', short.at(PuzzlePosition.index("h1")))
        val long = short.play("e8c8")
        assertEquals('k', long.at(PuzzlePosition.index("c8")))
        assertEquals('r', long.at(PuzzlePosition.index("d8")))
        assertEquals(' ', long.at(PuzzlePosition.index("a8")))
    }

    @Test fun enPassantRemovesPawn() {
        val start = PuzzlePosition.fromFen("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1")
        val after = start.play("e5d6")
        assertEquals('P', after.at(PuzzlePosition.index("d6")))
        assertEquals(' ', after.at(PuzzlePosition.index("d5")))
    }

    @Test fun promotionUsesCorrectColor() {
        val white = PuzzlePosition.fromFen("4k3/P7/8/8/8/8/8/4K3 w - - 0 1").play("a7a8q")
        assertEquals('Q', white.at(PuzzlePosition.index("a8")))
        val black = PuzzlePosition.fromFen("4k3/8/8/8/8/8/p7/4K3 b - - 0 1").play("a2a1n")
        assertEquals('n', black.at(PuzzlePosition.index("a1")))
    }

    @Test fun difficultyFollowsRating() {
        assertEquals("easiest", PuzzleStore.difficulty(800))
        assertEquals("easier", PuzzleStore.difficulty(1200))
        assertEquals("normal", PuzzleStore.difficulty(1500))
        assertEquals("harder", PuzzleStore.difficulty(1800))
        assertEquals("hardest", PuzzleStore.difficulty(2400))
    }

    @Test fun eloMovesTowardResult() {
        assertTrue(PuzzleStore.elo(1200, 1200, 1.0) > 1200)
        assertTrue(PuzzleStore.elo(1200, 1200, 0.0) < 1200)
        assertEquals(1200, PuzzleStore.elo(1200, 1200, 0.5))
        assertTrue(PuzzleStore.elo(1200, 1800, 1.0) - 1200 > PuzzleStore.elo(1200, 800, 1.0) - 1200)
    }

    @Test fun parsesActivityPuzzleWins() {
        val json = """[{"interval":{"start":1700000000000,"end":1700086400000},"puzzles":{"score":{"win":3,"loss":1,"draw":0,"rp":{"before":1500,"after":1520}}}},
            {"interval":{"start":1699913600000,"end":1700000000000},"games":{}}]"""
        val days = PuzzleStore.parseActivity(json)
        assertEquals(2, days.size)
        assertEquals(3, days[0].wins)
        assertEquals(0, days[1].wins)
    }

    @Test fun squareNamesRoundTrip() {
        for (index in 0 until 64) assertEquals(index, PuzzlePosition.index(PuzzlePosition.name(index)))
    }
}
