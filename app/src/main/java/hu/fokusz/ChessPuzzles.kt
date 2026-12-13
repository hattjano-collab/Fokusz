package hu.fokusz

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** Egy Lichess-feladvány: a [fen] állásban a soron lévő fél a játékos, a [solution] UCI-lépések sora. */
internal data class ChessPuzzle(
    val id: String,
    val rating: Int,
    val fen: String,
    val solution: List<String>,
    val themes: List<String>,
    val lastMove: String?,
)

/**
 * Egyszerű állás a feladványokhoz: csak a megoldás lépéseit kell végrehajtani (szabályosság-
 * ellenőrzés nem kell, mert csak a pontos megoldó lépést fogadjuk el). Kezeli a sáncolást,
 * az en passant ütést és a gyalogátváltozást.
 */
internal class PuzzlePosition(val squares: CharArray, val whiteToMove: Boolean) {
    fun at(index: Int): Char = squares[index]

    fun play(uci: String): PuzzlePosition {
        require(uci.length >= 4)
        val from = index(uci.substring(0, 2))
        val to = index(uci.substring(2, 4))
        val next = squares.copyOf()
        val piece = next[from]
        val white = piece.isUpperCase()
        // En passant: gyalog átlósan üres mezőre lép.
        if (piece.lowercaseChar() == 'p' && from % 8 != to % 8 && next[to] == ' ') {
            next[(from / 8) * 8 + to % 8] = ' '
        }
        // Sáncolás: a király két mezőt lép, a bástya átugorja.
        if (piece.lowercaseChar() == 'k' && abs(from % 8 - to % 8) == 2) {
            val rank = from / 8
            if (to % 8 == 6) { next[rank * 8 + 5] = next[rank * 8 + 7]; next[rank * 8 + 7] = ' ' }
            else { next[rank * 8 + 3] = next[rank * 8]; next[rank * 8] = ' ' }
        }
        next[to] = if (uci.length >= 5) (if (white) uci[4].uppercaseChar() else uci[4].lowercaseChar()) else piece
        next[from] = ' '
        return PuzzlePosition(next, !whiteToMove)
    }

    companion object {
        /** Mező indexe: a1 = 0, h1 = 7, a8 = 56. */
        fun index(square: String): Int = (square[1] - '1') * 8 + (square[0] - 'a')
        fun name(index: Int): String = "${'a' + index % 8}${'1' + index / 8}"

        fun fromFen(fen: String): PuzzlePosition {
            val parts = fen.trim().split(" ")
            val rows = parts[0].split("/")
            require(rows.size == 8)
            val squares = CharArray(64) { ' ' }
            for ((row, text) in rows.withIndex()) {
                val rank = 7 - row
                var file = 0
                for (ch in text) {
                    if (ch.isDigit()) file += ch - '0'
                    else {
                        require(file < 8 && ch.lowercaseChar() in "kqrbnp")
                        squares[rank * 8 + file] = ch
                        file++
                    }
                }
                require(file == 8)
            }
            return PuzzlePosition(squares, parts.getOrElse(1) { "w" } == "w")
        }
    }
}

internal data class PuzzleOutcome(val credited: Int, val newRating: Int, val ratingChange: Int, val repeated: Boolean)

/** A feladványok állapota, szintje és jutalmai. */
internal object PuzzleStore {
    const val PER_PUZZLE = 30
    const val DAILY_CAP = 600
    const val DEFAULT_RATING = 1200
    private const val ANONYMOUS_BASE = 1500
    private val buckets = listOf(-600 to "easiest", -300 to "easier", 0 to "normal", 300 to "harder", 600 to "hardest")

    private fun prefs(c: Context) = c.getSharedPreferences("fokusz_puzzles_v1", Context.MODE_PRIVATE)

    fun rating(c: Context): Int = prefs(c).getInt("rating", 0).takeIf { it > 0 } ?: DEFAULT_RATING
    fun ratingChosen(c: Context): Boolean = prefs(c).getInt("rating", 0) > 0
    fun setRating(c: Context, rating: Int) { prefs(c).edit().putInt("rating", rating.coerceIn(400, 3000)).apply() }
    fun solvedTotal(c: Context): Int = prefs(c).getInt("solved_total", 0)
    fun failedTotal(c: Context): Int = prefs(c).getInt("failed_total", 0)

    @Synchronized private fun rollDay(c: Context) {
        val p = prefs(c)
        val today = LocalDate.now().toString()
        if (p.getString("day", null) != today) {
            p.edit().putString("day", today).putInt("solved_today", 0).putInt("reward_today", 0).commit()
        }
    }

    fun solvedToday(c: Context): Int { rollDay(c); return prefs(c).getInt("solved_today", 0) }
    fun rewardToday(c: Context): Int { rollDay(c); return prefs(c).getInt("reward_today", 0) }
    fun rewardLeft(c: Context): Int = (DAILY_CAP - rewardToday(c)).coerceAtLeast(0)

    /** A Lichess névtelen lekérésnél 1500-hoz viszonyít: a szinthez legközelebbi nehézségi fokozat. */
    fun difficulty(rating: Int): String =
        buckets.minByOrNull { (offset, _) -> abs(ANONYMOUS_BASE + offset - rating) }!!.second

    /** Elo-szerű szintváltozás: score 1 = hibátlan, 0,5 = tippel, 0 = hibás. */
    fun elo(rating: Int, puzzleRating: Int, score: Double, k: Int = 24): Int {
        val expected = 1.0 / (1.0 + 10.0.pow((puzzleRating - rating) / 400.0))
        return (rating + k * (score - expected)).roundToInt().coerceIn(400, 3000)
    }

    fun parsePuzzle(json: String): ChessPuzzle {
        val puzzle = JSONObject(json).getJSONObject("puzzle")
        val solution = puzzle.getJSONArray("solution").let { array -> (0 until array.length()).map { array.getString(it) } }
        require(solution.isNotEmpty() && solution.all { Regex("[a-h][1-8][a-h][1-8][qrbn]?").matches(it) })
        val themes = puzzle.optJSONArray("themes")?.let { array -> (0 until array.length()).map { array.getString(it) } }.orEmpty()
        val fen = puzzle.getString("fen")
        PuzzlePosition.fromFen(fen)
        return ChessPuzzle(puzzle.getString("id"), puzzle.optInt("rating", ANONYMOUS_BASE), fen, solution, themes,
            puzzle.optString("lastMove").takeIf { it.length >= 4 })
    }

    private fun request(url: String): String {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 9000
        connection.readTimeout = 15000
        connection.setRequestProperty("User-Agent", "FokuszAndroid (chess puzzles)")
        connection.setRequestProperty("Accept", "application/json")
        try {
            val status = connection.responseCode
            check(status in 200..299) { "A Lichess HTTP $status hibát küldött." }
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    /** Következő feladvány a szinthez igazítva; a már látottakat és a nagyon eltérőket kerüli. */
    suspend fun next(c: Context): ChessPuzzle = withContext(Dispatchers.IO) {
        val rating = rating(c)
        val seen = prefs(c).getString("seen", "").orEmpty().split(",").toSet()
        var best: ChessPuzzle? = null
        repeat(3) {
            val puzzle = parsePuzzle(request("https://lichess.org/api/puzzle/next?difficulty=${difficulty(rating)}"))
            if (best == null || abs(puzzle.rating - rating) < abs(best!!.rating - rating)) best = puzzle
            if (puzzle.id !in seen && abs(puzzle.rating - rating) <= 350) return@withContext puzzle
        }
        best ?: error("Nem érkezett feladvány.")
    }

    /** A Lichess-fiók feladványszintje (nyilvános adat). */
    suspend fun lichessRating(username: String): Int? = withContext(Dispatchers.IO) {
        runCatching {
            val user = JSONObject(request("https://lichess.org/api/user/" + URLEncoder.encode(username, "UTF-8")))
            user.optJSONObject("perfs")?.optJSONObject("puzzle")?.optInt("rating", 0)?.takeIf { it > 0 }
        }.getOrNull()
    }

    /** Egy feladvány eredménye: szintváltozás, jutalom, statisztika, quest-haladás. */
    @Synchronized fun finish(c: Context, puzzle: ChessPuzzle, solved: Boolean, hintUsed: Boolean): PuzzleOutcome {
        rollDay(c)
        val p = prefs(c)
        val seen = p.getString("seen", "").orEmpty().split(",").filter { it.isNotBlank() }
        val repeated = puzzle.id in seen
        val old = rating(c)
        if (repeated) return PuzzleOutcome(0, old, 0, true)
        val score = if (!solved) 0.0 else if (hintUsed) 0.5 else 1.0
        val updated = elo(old, puzzle.rating, score)
        val editor = p.edit().putInt("rating", updated)
            .putString("seen", (seen + puzzle.id).takeLast(300).joinToString(","))
        if (solved) editor.putInt("solved_total", solvedTotal(c) + 1).putInt("solved_today", solvedToday(c) + 1)
        else editor.putInt("failed_total", failedTotal(c) + 1)
        editor.commit()
        var credited = 0
        if (solved) {
            val reward = minOf(if (hintUsed) PER_PUZZLE / 2 else PER_PUZZLE, rewardLeft(c))
            if (reward > 0) credited = Store.credit(c, reward, "Sakkfeladvány")
            p.edit().putInt("reward_today", rewardToday(c) + credited).commit()
            ProgressStore.earned(c, credited)
            ProgressStore.awardXp(c, if (hintUsed) 5 else 10, "puzzle_${puzzle.id}")
            countSolved(c, 1)
        }
        return PuzzleOutcome(credited, updated, updated - old, false)
    }

    /** Megoldott feladvány(ok) a questekhez és a napi statisztikához (minden 5 egy teljesítés). */
    private fun countSolved(c: Context, count: Int) {
        repeat(count) { QuestStore.puzzleSolved(c) }
        val today = solvedToday(c)
        val day = LocalDate.now()
        for (block in 1..today / 5) {
            ProgressStore.taskFinished(c, "PUZZLES", 5, 0, title = "5 megoldott sakkfeladvány",
                receipt = "puzzles_${day}_$block")
        }
    }

    data class ActivityDay(val start: Long, val end: Long, val wins: Int)

    fun parseActivity(json: String): List<ActivityDay> {
        val array = JSONArray(json)
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val interval = item.optJSONObject("interval") ?: return@mapNotNull null
            val wins = item.optJSONObject("puzzles")?.optJSONObject("score")?.optInt("win", 0) ?: 0
            ActivityDay(interval.optLong("start"), interval.optLong("end"), wins)
        }
    }

    fun lichessUsername(c: Context): String? =
        ChessVerifier.accounts(c).firstOrNull { it.platform == ChessPlatform.LICHESS }?.username

    /** A Lichesen (a weboldalon vagy az appban) megoldott feladványok ellenőrzése és jutalmazása. */
    suspend fun syncLichess(c: Context): String = withContext(Dispatchers.IO) {
        val user = lichessUsername(c) ?: return@withContext "Nincs összekötött Lichess-fiók (Beállítások → Questek és edzés → Sakkfiókok)."
        val days = try {
            parseActivity(request("https://lichess.org/api/user/" + URLEncoder.encode(user, "UTF-8") + "/activity"))
        } catch (e: Exception) {
            return@withContext "A Lichess most nem érhető el: ${e.message ?: "hálózati hiba"}"
        }
        val recent = days.filter { it.end >= System.currentTimeMillis() - 48 * 3_600_000L }
        var fresh = 0
        synchronized(this@PuzzleStore) {
            rollDay(c)
            val p = prefs(c)
            val editor = p.edit()
            for (day in recent) {
                val key = "lichess_${day.start}"
                val already = p.getInt(key, 0)
                if (day.wins > already) {
                    fresh += day.wins - already
                    editor.putInt(key, day.wins)
                }
            }
            if (fresh > 0) editor.putInt("solved_today", solvedToday(c) + fresh).putInt("solved_total", solvedTotal(c) + fresh)
            editor.commit()
        }
        if (fresh == 0) {
            val today = recent.maxByOrNull { it.start }?.wins ?: 0
            return@withContext "Lichess: ma $today megoldott feladvány, nincs új jóváírandó."
        }
        val reward = minOf(fresh * PER_PUZZLE, rewardLeft(c))
        val credited = if (reward > 0) Store.credit(c, reward, "Lichess-feladványok") else 0
        prefs(c).edit().putInt("reward_today", rewardToday(c) + credited).commit()
        ProgressStore.earned(c, credited)
        ProgressStore.awardXp(c, fresh * 10, "lichess_puzzles_${LocalDate.now()}_${solvedTotal(c)}")
        countSolved(c, fresh)
        "Lichess: $fresh új megoldott feladvány. +${duration(credited)} képernyőidő."
    }

    private val themeNames = mapOf(
        "mateIn1" to "Matt 1 lépésben", "mateIn2" to "Matt 2 lépésben", "mateIn3" to "Matt 3 lépésben",
        "mate" to "Matt", "fork" to "Villa", "pin" to "Kötés", "skewer" to "Nyárs", "hangingPiece" to "Védtelen bábu",
        "endgame" to "Végjáték", "middlegame" to "Középjáték", "opening" to "Megnyitás", "short" to "Rövid",
        "long" to "Hosszú", "crushing" to "Döntő előny", "advantage" to "Előny", "oneMove" to "Egylépéses",
        "discoveredAttack" to "Felfedett támadás", "sacrifice" to "Áldozat", "backRankMate" to "Alapsori matt",
        "deflection" to "Elterelés", "attraction" to "Odacsalás", "promotion" to "Átváltozás",
        "defensiveMove" to "Védekező lépés", "quietMove" to "Csendes lépés", "trappedPiece" to "Csapdába esett bábu",
        "doubleCheck" to "Kettős sakk", "kingsideAttack" to "Királyszárnyi támadás", "exposedKing" to "Fedetlen király",
        "capturingDefender" to "A védő leütése", "intermezzo" to "Közbeiktatott lépés", "zugzwang" to "Lépéskényszer",
    )

    fun themeLabels(themes: List<String>): String = themes.mapNotNull { themeNames[it] }.take(3).joinToString(" · ")
}
