package hu.fokusz

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Egy naptári számonkérés és a hozzá javasolt napi tanulási adag. */
internal data class ExamPlanItem(
    val title: String,
    val date: LocalDate,
    val daysLeft: Int,
    val dailyMinutes: Int,
    val totalMinutes: Int,
)

/**
 * Dolgozatra készülési terv a naptárból: a "dolgozat", "témazáró", "vizsga", "beadandó" stb.
 * szavakat tartalmazó eseményekhez a hátralévő napokra osztott, rövid napi adagot javasol.
 */
internal object ExamPlanner {
    private val kinds = listOf(
        listOf("témazáró", "vizsga", "érettségi") to 180,
        listOf("dolgozat", "zh", "röpdolgozat") to 120,
        listOf("beadandó", "projekt", "prezentáció", "kiselőadás") to 120,
        listOf("felelés", "teszt", "szódolgozat") to 60,
    )

    /** Hány perc felkészülés illik az adott eseményhez (null = nem számonkérés). */
    fun totalMinutes(title: String): Int? {
        val lower = title.lowercase(Locale.forLanguageTag("hu"))
        val words = lower.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }
        return kinds.firstOrNull { (keys, _) ->
            keys.any { key -> words.any { word -> word == key || (key.length >= 5 && word.startsWith(key)) } }
        }?.second
    }

    fun plan(events: List<Pair<String, LocalDate>>, today: LocalDate, horizonDays: Int = 14): List<ExamPlanItem> =
        events.mapNotNull { (title, date) ->
            val total = totalMinutes(title) ?: return@mapNotNull null
            val days = ChronoUnit.DAYS.between(today, date).toInt()
            if (days < 0 || days > horizonDays) return@mapNotNull null
            val daily = if (days == 0) 15 else {
                val raw = (total + days - 1) / days
                (((raw + 4) / 5) * 5).coerceIn(15, 90)
            }
            ExamPlanItem(title, date, days, daily, total)
        }.distinctBy { it.title to it.date }.sortedBy { it.date }
}

@Composable internal fun ExamPlanCard(onPick: (Int) -> Unit) {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    val items by produceState(emptyList<ExamPlanItem>(), ctx) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val today = LocalDate.now()
                val events = CalendarStore.events(ctx, today, today.plusDays(14)).map { it.title to it.time.toLocalDate() }
                ExamPlanner.plan(events, today)
            }.getOrDefault(emptyList())
        }
    }
    if (items.isEmpty()) return
    val format = DateTimeFormatter.ofPattern("MMM d., EEEE", Locale.forLanguageTag("hu"))
    FokuszCard {
        Text("📅 Közelgő számonkérések", color = look.link, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text("A naptárad alapján: rövid napi adagok a határidőig.", color = look.muted, fontSize = 12.sp)
        for (item in items.take(4)) {
            Text(item.title, color = look.foreground, fontWeight = FontWeight.SemiBold)
            Text(
                if (item.daysLeft == 0) "Ma · 15 perc átismétlés"
                else "${item.date.format(format)} · még ${item.daysLeft} nap · napi ${item.dailyMinutes} perc",
                color = look.muted, fontSize = 13.sp
            )
            FokuszAction("${item.dailyMinutes} perces blokk beállítása", Modifier.fillMaxWidth(), primary = false) {
                onPick(item.dailyMinutes)
            }
        }
    }
}
