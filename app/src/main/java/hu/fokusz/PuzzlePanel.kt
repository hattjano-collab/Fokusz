package hu.fokusz

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class PuzzleState { IDLE, LOADING, PLAYING, SOLVED, FAILED_DONE }

private val levels = listOf(800 to "Kezdő", 1100 to "Alap", 1400 to "Közép", 1700 to "Haladó", 2000 to "Erős")

@Composable internal fun PuzzlePanel() {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    val scope = rememberCoroutineScope()
    var puzzle by remember { mutableStateOf<ChessPuzzle?>(null) }
    var position by remember { mutableStateOf<PuzzlePosition?>(null) }
    var step by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var lastMove by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var hint by remember { mutableStateOf<Int?>(null) }
    var hintUsed by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var state by remember { mutableStateOf(PuzzleState.IDLE) }
    var message by remember { mutableStateOf("") }
    var syncMessage by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    val rating = remember(refresh) { PuzzleStore.rating(ctx) }
    val solvedToday = remember(refresh) { PuzzleStore.solvedToday(ctx) }
    val rewardToday = remember(refresh) { PuzzleStore.rewardToday(ctx) }
    val lichessUser = remember { PuzzleStore.lichessUsername(ctx) }
    val chessComLinked = remember { ChessVerifier.accounts(ctx).any { it.platform == ChessPlatform.CHESS_COM } }

    fun load() {
        state = PuzzleState.LOADING
        message = ""
        scope.launch {
            try {
                val next = PuzzleStore.next(ctx)
                val start = PuzzlePosition.fromFen(next.fen)
                puzzle = next
                position = start
                step = 0
                selected = null
                hint = null
                hintUsed = false
                failed = false
                lastMove = next.lastMove?.let { PuzzlePosition.index(it.substring(0, 2)) to PuzzlePosition.index(it.substring(2, 4)) }
                state = PuzzleState.PLAYING
                message = if (start.whiteToMove) "Világos lép. Találd meg a legjobb lépést!" else "Sötét lép. Találd meg a legjobb lépést!"
            } catch (e: Exception) {
                state = PuzzleState.IDLE
                message = "Nem sikerült feladványt letölteni: ${e.message ?: "hálózati hiba"}. Van internet?"
            }
        }
    }

    fun complete(solved: Boolean) {
        val current = puzzle ?: return
        if (failed) {
            // A hibát már az első rossz lépésnél rögzítettük.
            state = PuzzleState.FAILED_DONE
            message = "Végigjátszottad, de hibával, így jutalom nem jár. Szint: ${PuzzleStore.rating(ctx)}"
            return
        }
        val outcome = PuzzleStore.finish(ctx, current, solved && !failed, hintUsed)
        refresh++
        state = if (solved && !failed) PuzzleState.SOLVED else PuzzleState.FAILED_DONE
        message = when {
            outcome.repeated -> "Ezt a feladványt már láttad, ezért most nem jár érte jutalom."
            solved && !failed -> "✓ Megoldva! " + (if (outcome.credited > 0) "+${duration(outcome.credited)} képernyőidő. " else "A mai feladványkeret betelt. ") +
                "Szint: ${outcome.newRating} (${if (outcome.ratingChange >= 0) "+" else ""}${outcome.ratingChange})"
            else -> "A megoldás megvan. Szint: ${outcome.newRating} (${outcome.ratingChange})"
        }
    }

    /** A megoldás hátralévő lépéseit lejátssza (a gép lépéseivel együtt). */
    fun playOpponentThen(nextStep: Int, solvedIfDone: Boolean) {
        val current = puzzle ?: return
        if (nextStep >= current.solution.size) { complete(solvedIfDone); return }
        scope.launch {
            delay(450L)
            val move = current.solution[nextStep]
            position = position?.play(move)
            lastMove = PuzzlePosition.index(move.substring(0, 2)) to PuzzlePosition.index(move.substring(2, 4))
            step = nextStep + 1
            if (step >= current.solution.size) complete(solvedIfDone)
        }
    }

    fun tap(index: Int) {
        val current = puzzle ?: return
        val board = position ?: return
        if (state != PuzzleState.PLAYING || step % 2 == 1) return
        val playerWhite = PuzzlePosition.fromFen(current.fen).whiteToMove
        val piece = board.at(index)
        val mine = piece != ' ' && piece.isUpperCase() == playerWhite
        val from = selected
        if (from == null || mine) {
            selected = if (mine && from != index) index else null
            return
        }
        val expected = current.solution[step]
        val attempt = PuzzlePosition.name(from) + PuzzlePosition.name(index)
        selected = null
        if (expected.startsWith(attempt)) {
            position = board.play(expected)
            lastMove = from to index
            hint = null
            message = "Jó lépés!"
            playOpponentThen(step + 1, solvedIfDone = true)
            step += 1
        } else {
            if (!failed) {
                failed = true
                PuzzleStore.finish(ctx, current, solved = false, hintUsed = hintUsed)
                refresh++
            }
            message = "Nem ez a legjobb lépés. Próbáld újra – jutalom már nem jár, de a gyakorlás számít."
        }
    }

    fun showSolution() {
        val current = puzzle ?: return
        if (state != PuzzleState.PLAYING) return
        if (!failed) {
            failed = true
            PuzzleStore.finish(ctx, current, solved = false, hintUsed = hintUsed)
            refresh++
        }
        state = PuzzleState.FAILED_DONE
        scope.launch {
            var index = step
            while (index < current.solution.size) {
                delay(600L)
                val move = current.solution[index]
                position = position?.play(move)
                lastMove = PuzzlePosition.index(move.substring(0, 2)) to PuzzlePosition.index(move.substring(2, 4))
                index++
            }
            step = index
            message = "Ez volt a megoldás. Jöhet a következő!"
        }
    }

    FokuszHeading("Sakkfeladványok")
    FokuszCard(color = look.hero) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Feladványszinted", color = look.muted, fontSize = 12.sp)
                Text("$rating", color = look.foreground, fontSize = 30.sp, fontWeight = FontWeight.Black)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Ma megoldva: $solvedToday", color = look.link, fontWeight = FontWeight.Bold)
                Text("Jutalom: ${duration(rewardToday)} / ${duration(PuzzleStore.DAILY_CAP)}", color = look.muted, fontSize = 12.sp)
            }
        }
        LinearProgressIndicator(progress = { (rewardToday.toFloat() / PuzzleStore.DAILY_CAP).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(), color = look.link, trackColor = look.track)
        Text("Hibátlan megoldás +${PuzzleStore.PER_PUZZLE} mp (tippel a fele), naponta legfeljebb ${PuzzleStore.DAILY_CAP / 60} perc. A szinted minden feladvány után igazodik.",
            color = look.muted, fontSize = 12.sp)
    }

    if (!PuzzleStore.ratingChosen(ctx) && state == PuzzleState.IDLE) {
        FokuszCard {
            Text("Milyen szinten sakkozol?", color = look.foreground, fontWeight = FontWeight.Bold)
            Text("Ebből indulunk; utána a megoldásaid alapján magától igazodik.", color = look.muted, fontSize = 12.sp)
            for (row in levels.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((value, label) in row) {
                        FilterChip(selected = rating == value, onClick = { PuzzleStore.setRating(ctx, value); refresh++ },
                            label = { Text("$label ($value)") }, modifier = Modifier.weight(1f))
                    }
                }
            }
            if (lichessUser != null) {
                FokuszAction("Lichess-szintem átvétele", Modifier.fillMaxWidth(), primary = false) {
                    scope.launch {
                        val found = PuzzleStore.lichessRating(lichessUser)
                        if (found != null) { PuzzleStore.setRating(ctx, found); refresh++; message = "Átvéve: $found" }
                        else message = "A Lichess-szintet most nem sikerült lekérni."
                    }
                }
            }
        }
    }

    val board = position
    val current = puzzle
    if (current != null && board != null) {
        val playerWhite = PuzzlePosition.fromFen(current.fen).whiteToMove
        FokuszCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (playerWhite) "♔ Világossal játszol" else "♚ Sötéttel játszol", color = look.foreground,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("Nehézség: ${current.rating}", color = look.muted, fontSize = 12.sp)
            }
            val themes = PuzzleStore.themeLabels(current.themes)
            if (themes.isNotBlank()) Text(themes, color = look.muted, fontSize = 12.sp)
            ChessBoard(board, playerWhite, selected, lastMove, hint, ::tap)
            if (message.isNotBlank()) Text(message, color = if (state == PuzzleState.SOLVED) look.success else look.foreground)
            if (state == PuzzleState.PLAYING) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FokuszAction("Tipp", Modifier.weight(1f), primary = false) {
                        if (step % 2 != 0) return@FokuszAction
                        hint = PuzzlePosition.index(current.solution[step].substring(0, 2))
                        hintUsed = true
                        message = "Ezzel a bábuval lépj. (Tippel fele jutalom jár.)"
                    }
                    FokuszAction("Megoldás", Modifier.weight(1f), primary = false) { showSolution() }
                }
            } else {
                FokuszAction("Következő feladvány", Modifier.fillMaxWidth(), enabled = state != PuzzleState.LOADING) { load() }
            }
        }
    } else {
        FokuszAction(if (state == PuzzleState.LOADING) "Betöltés…" else "Feladvány indítása", Modifier.fillMaxWidth(),
            enabled = state != PuzzleState.LOADING) { load() }
        if (message.isNotBlank()) Text(message, color = look.muted)
    }

    FokuszCard {
        Text("Máshol megoldott feladványok", color = look.link, fontWeight = FontWeight.Bold)
        if (lichessUser != null) {
            Text("Lichess-fiók: $lichessUser. A Lichesen megoldott feladványaidat is jóváírjuk (ugyanebből a napi keretből).",
                color = look.muted, fontSize = 13.sp)
            FokuszAction("Lichess-feladványok ellenőrzése", Modifier.fillMaxWidth(), primary = false) {
                syncMessage = "Ellenőrzés…"
                scope.launch {
                    syncMessage = PuzzleStore.syncLichess(ctx)
                    refresh++
                }
            }
        } else {
            Text("Köss össze egy Lichess-fiókot (Beállítások → Questek és edzés → Sakkfiókok), és a Lichesen megoldott feladványaidat is jóváírjuk.",
                color = look.muted, fontSize = 13.sp)
        }
        if (chessComLinked) {
            Text("A Chess.com nem teszi nyilvánossá a megoldott feladványokat, ezért azokat nem tudjuk ellenőrizni. Itt a szintednek megfelelő feladványokat kapsz helyettük.",
                color = look.muted, fontSize = 12.sp)
        }
        if (syncMessage.isNotBlank()) Text(syncMessage, color = look.foreground, fontSize = 13.sp)
        Text("Összesen megoldva: ${PuzzleStore.solvedTotal(ctx)} · hibázva: ${PuzzleStore.failedTotal(ctx)}",
            color = look.muted, fontSize = 12.sp)
        Text("Feladványok: Lichess.org (nyílt adatbázis).", color = look.muted, fontSize = 11.sp)
    }
    LaunchedEffect(Unit) { if (lichessUser != null) { syncMessage = PuzzleStore.syncLichess(ctx); refresh++ } }
}

@Composable private fun ChessBoard(position: PuzzlePosition, whiteBottom: Boolean, selected: Int?,
                                  lastMove: Pair<Int, Int>?, hint: Int?, onTap: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val square = maxWidth / 8
        val glyphSize = with(LocalDensity.current) { (square * 0.78f).toSp() }
        Column {
            for (row in 0 until 8) {
                Row {
                    for (col in 0 until 8) {
                        val index = if (whiteBottom) (7 - row) * 8 + col else row * 8 + (7 - col)
                        val dark = (index / 8 + index % 8) % 2 == 0
                        val base = if (dark) Color(0xFF769656) else Color(0xFFEEEED2)
                        val color = when {
                            index == selected -> Color(0xFF7FB3F5)
                            index == hint -> Color(0xFF9BE58F)
                            lastMove != null && (index == lastMove.first || index == lastMove.second) ->
                                if (dark) Color(0xFFBACA2B) else Color(0xFFF6F669)
                            else -> base
                        }
                        val piece = position.at(index)
                        Box(Modifier.size(square).background(color).clickable { onTap(index) }
                            .semantics { contentDescription = PuzzlePosition.name(index) + if (piece != ' ') " $piece" else "" },
                            contentAlignment = Alignment.Center) {
                            if (piece != ' ') {
                                val white = piece.isUpperCase()
                                Text(glyph(piece), fontSize = glyphSize,
                                    style = TextStyle(color = if (white) Color.White else Color(0xFF151515),
                                        shadow = Shadow(if (white) Color.Black else Color(0x88FFFFFF), Offset(0f, 1f), 4f)))
                            }
                            if (row == 7) Text(('a' + index % 8).toString(), color = Color(0x99000000), fontSize = 9.sp,
                                modifier = Modifier.align(Alignment.BottomEnd))
                            if (col == 0) Text(('1' + index / 8).toString(), color = Color(0x99000000), fontSize = 9.sp,
                                modifier = Modifier.align(Alignment.TopStart))
                        }
                    }
                }
            }
        }
    }
}

/** Kitöltött sakkbábu-jelek szöveges megjelenítéssel (nem emojiként). */
private fun glyph(piece: Char): String = when (piece.lowercaseChar()) {
    'k' -> "♚"
    'q' -> "♛"
    'r' -> "♜"
    'b' -> "♝"
    'n' -> "♞"
    else -> "♟"
} + "︎"
