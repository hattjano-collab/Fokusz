package hu.fokusz

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalTime

/** "Mai nap" áttekintő: köszöntés, haladásgyűrűk és egy következő lépés. */
@Composable internal fun TodayCard(onQuests: () -> Unit, onFocus: () -> Unit) {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(15_000L); tick++ } }
    val day = remember(tick) { ProgressStore.recent(ctx, 1).lastOrNull() }
    val starters = remember(tick) { listOf(QuestStore.chessDone(ctx), QuestStore.pushDone(ctx)).count { it } }
    val puzzles = remember(tick) { PuzzleStore.solvedToday(ctx) }
    val streak = remember(tick) { ProgressStore.streak(ctx) }
    val studyMinutes = (day?.studying ?: 0) / 60
    val hour = LocalTime.now().hour
    val greeting = when (hour) {
        in 5..9 -> "Jó reggelt!"
        in 10..17 -> "Szia!"
        in 18..21 -> "Jó estét!"
        else -> "Későre jár…"
    }
    val next = when {
        starters < 2 -> "Következő lépés: a napi alapquestek (${2 - starters} van hátra)." to onQuests
        studyMinutes < 25 -> "Következő lépés: egy 25 perces tanulási blokk." to onFocus
        else -> "Szép nap! Egy extra quest még belefér." to onQuests
    }
    FokuszCard(color = look.hero) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(greeting, color = look.foreground, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    fontFamily = look.heading)
                Text(if (streak > 0) "🔥 $streak napos sorozat" else "Kezdj ma egy új sorozatot!", color = look.muted, fontSize = 13.sp)
            }
            Text(DailyEnergy.today(ctx).icon, fontSize = 26.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            ProgressRing(starters / 2f, "$starters/2", "Alapquest")
            ProgressRing(studyMinutes / 60f, "$studyMinutes p", "Tanulás")
            ProgressRing(puzzles / 5f, "$puzzles", "Feladvány")
            ProgressRing((day?.tasks ?: 0) / 5f, "${day?.tasks ?: 0}", "Feladat")
        }
        FokuszAction(next.first, Modifier.fillMaxWidth(), primary = false, onClick = next.second)
    }
}

@Composable private fun ProgressRing(progress: Float, value: String, label: String) {
    val look = FokuszAppearance.look
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), tween(700), label = "ring")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(64.dp)) {
                val stroke = Stroke(7.dp.toPx(), cap = StrokeCap.Round)
                drawArc(look.track, -90f, 360f, false, style = stroke)
                if (animated > 0f) drawArc(if (look.dark) look.accent else look.link, -90f, 360f * animated, false, style = stroke)
            }
            Text(value, color = look.foreground, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
        Text(label, color = look.muted, fontSize = 11.sp)
    }
}
