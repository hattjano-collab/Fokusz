package hu.fokusz

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Az elmúlt 7 nap összegzése: mire jutott idő, mire ment el, és miért nyíltak meg az appok. */
internal data class WeeklyReview(
    val earned: Int,
    val used: Int,
    val tasks: Int,
    val studying: Int,
    val exercises: Int,
    val bestDay: LocalDate?,
    val unlocks: Int,
    val unlockSeconds: Int,
    val topReason: SocialUnlockReason?,
    val cancelled: Int,
    val activeDays: Int,
    val answered: Int = 0,
    val achieved: Int = 0,
)

internal object WeeklyReviewStore {
    fun build(c: Context): WeeklyReview {
        val days = ProgressStore.recent(c, 7)
        val today = LocalDate.now()
        val since = today.minusDays(6)
        val zone = ZoneId.systemDefault()
        val unlocks = runCatching { SocialUnlockStore.history(c) }.getOrDefault(emptyList()).filter {
            !Instant.ofEpochMilli(it.grant.startedAt).atZone(zone).toLocalDate().isBefore(since)
        }
        val topReason = unlocks.groupingBy { it.grant.reason }.eachCount().maxByOrNull { it.value }?.key
        val cancelled = (0L..6L).sumOf { SocialUnlockStore.cancelled(c, today.minusDays(it)) }
        val outcomes = unlocks.mapNotNull { SocialUnlockStore.outcome(c, it.grant.id) }
        return WeeklyReview(
            earned = days.sumOf { it.earned },
            used = days.sumOf { it.usage },
            tasks = days.sumOf { it.tasks },
            studying = days.sumOf { it.studying },
            exercises = days.sumOf { it.exercises },
            bestDay = days.filter { it.tasks > 0 }.maxByOrNull { it.earned }?.date,
            unlocks = unlocks.size,
            unlockSeconds = unlocks.sumOf { it.usedSeconds },
            topReason = topReason,
            cancelled = cancelled,
            activeDays = days.count { it.tasks > 0 },
            answered = outcomes.size,
            achieved = outcomes.count { it },
        )
    }

    /** Rövid, ítélkezésmentes megfigyelések a számokból. */
    fun observations(review: WeeklyReview): List<String> = buildList {
        if (review.activeDays == 0) {
            add("Ezen a héten még nem volt teljesített feladat. Egy rövid, 10 perces quest is jó kezdés.")
        } else {
            add("${review.activeDays} napon teljesítettél legalább egy feladatot.")
        }
        if (review.used > 0 && review.earned > 0) {
            if (review.used > review.earned) add("A közösségi appokra több idő ment el, mint amennyit feladatokkal szereztél – a különbséget az alapkeret és a bank fedezte.")
            else add("Több időt szereztél feladatokkal, mint amennyit a figyelt appokra fordítottál.")
        }
        if (review.cancelled > 0) add("${review.cancelled} alkalommal végül nem nyitottad meg az appot a feloldóképernyőn.")
        review.topReason?.let { add("A leggyakoribb feloldási indok: ${it.icon} ${it.label}.") }
        if (review.answered > 0) {
            add("A megválaszolt feloldások közül ${review.achieved}/${review.answered} esetben sikerült elintézni, amiért megnyitottad.")
        }
        if (review.unlocks > 0) {
            val average = review.unlockSeconds / review.unlocks
            add("Egy feloldás átlagosan ${duration(average)} használatot jelentett.")
        }
    }
}

@Composable internal fun WeeklyReviewCard() {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    val review by produceState<WeeklyReview?>(null, ctx) {
        value = withContext(Dispatchers.IO) { runCatching { WeeklyReviewStore.build(ctx) }.getOrNull() }
    }
    FokuszCard {
        Text("🗓️ HETI VISSZATEKINTÉS", color = look.link, style = MaterialTheme.typography.titleLarge)
        Text("Az elmúlt 7 nap, mai nappal együtt.", color = look.muted, fontSize = 12.sp)
        val data = review
        if (data == null) {
            Text("Összesítés készül…", color = look.muted)
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ReviewNumber("Szerzett idő", duration(data.earned), Modifier.weight(1f))
                ReviewNumber("Figyelt appok", duration(data.used), Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ReviewNumber("Feladat", data.tasks.toString(), Modifier.weight(1f))
                ReviewNumber("Feloldás", data.unlocks.toString(), Modifier.weight(1f))
            }
            Text("Tanulás: ${duration(data.studying)} · Ismétlések: ${data.exercises}", color = look.foreground, fontSize = 13.sp)
            data.bestDay?.let {
                val name = it.format(DateTimeFormatter.ofPattern("EEEE", Locale.forLanguageTag("hu")))
                Text("Legjobb nap: $name", color = look.foreground, fontSize = 13.sp)
            }
            for (line in WeeklyReviewStore.observations(data)) {
                Text("• $line", color = look.muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable private fun ReviewNumber(label: String, value: String, modifier: Modifier) {
    val look = FokuszAppearance.look
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = look.muted, fontSize = 12.sp)
        Text(value, color = look.foreground, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

/** Teljesített feladatok naponként (a korábbi naptárfülből átköltözve), lapozható napokkal. */
@Composable internal fun CompletionHistoryCard() {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    var offset by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    val day = LocalDate.now().minusDays(offset.toLong())
    val history = androidx.compose.runtime.remember(offset) { ProgressStore.completions(ctx, day) }
    val label = when (offset) {
        0 -> "Ma"
        1 -> "Tegnap"
        else -> day.format(DateTimeFormatter.ofPattern("MMM d., EEEE", Locale.forLanguageTag("hu")))
    }
    FokuszCard {
        Text("✓ TELJESÍTETT FELADATOK", color = look.link, style = MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            FokuszAction("‹", Modifier.weight(1f), enabled = offset < 89, primary = false) { offset++ }
            Text(label, Modifier.weight(2f), color = look.foreground, fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            FokuszAction("›", Modifier.weight(1f), enabled = offset > 0, primary = false) { offset-- }
        }
        if (history.activities.isEmpty() && history.earlierCount == 0) {
            Text("Nincs teljesített feladat ezen a napon.", color = look.muted)
        }
        val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
        for (activity in history.activities) {
            Column {
                Text("✓ ${activity.title}", color = look.foreground, fontWeight = FontWeight.SemiBold)
                val time = activity.time.format(timeFormat)
                Text(if (activity.reward > 0) "$time · +${duration(activity.reward)}" else time,
                    color = look.muted, fontSize = 11.sp)
            }
        }
        if (history.earlierCount > 0) {
            Text("${history.earlierCount} korábbi teljesítés név nélkül.", color = look.muted, fontSize = 12.sp)
        }
    }
}
