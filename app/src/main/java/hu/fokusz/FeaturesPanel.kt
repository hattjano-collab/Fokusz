package hu.fokusz

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter

private val A get() = FokuszAppearance.look.link
private val B get() = FokuszAppearance.look.success
private val W get() = FokuszAppearance.look.foreground
private val M get() = FokuszAppearance.look.muted
private val C get() = FokuszAppearance.look.track

@Composable private fun FeatureCard(
    title: String, color: Color = FokuszAppearance.look.surface,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    FokuszCard(color = color) {
        Text(title, color = A, style = MaterialTheme.typography.titleLarge)
        content()
    }
}

@Composable private fun FeatureButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    FokuszAction(text, Modifier.fillMaxWidth(), enabled, onClick = onClick)

@Composable private fun SmallSecondary(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    FokuszAction(text, Modifier.fillMaxWidth(), enabled, primary = false, onClick = onClick)

@Composable fun StatsPanel() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while(true) {delay(2000);tick++} }
    val recent = remember(tick) { ProgressStore.recent(ctx) }
    val xp = ProgressStore.xp(ctx)
    val level = ProgressStore.level(ctx)
    val goals = ProgressStore.milestones(ctx)
    val usageMax = (recent.maxOfOrNull { it.usage } ?: 0).coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        FokuszHeading("Haladás és statisztikák")
        FeatureCard("⭐ SZINTEK ÉS SOROZAT") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("LVL " + level, color = W, fontSize = 36.sp, fontWeight = FontWeight.Black)
                    Text(xp.toString() + " XP összesen", color = M)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("🔥 " + ProgressStore.streak(ctx) + " nap", color = A, fontSize = 20.sp,
                        fontWeight = FontWeight.Bold)
                    Text("Napi sorozat", color = M, fontSize = 12.sp)
                }
            }
            LinearProgressIndicator(
                progress = { ((xp % 250).toFloat() / 250f).coerceIn(0f,1f) },
                modifier = Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(9.dp)),
                color = A, trackColor = C)
            Text("Minden 250 XP után új szintet érsz el.", color = M, fontSize = 12.sp)
        }
        FeatureCard("📊 KÉPERNYŐIDŐ – 7 NAP") {
            Text("A Fókusz által figyelt social appok ténylegesen mért ideje.",
                color = M, fontSize = 12.sp)
            for (d in recent) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(d.date.format(DateTimeFormatter.ofPattern("EE", java.util.Locale("hu"))),
                        color = M, fontSize = 12.sp, modifier = Modifier.width(35.dp))
                    LinearProgressIndicator(
                        progress = { (d.usage.toFloat()/usageMax).coerceIn(0f,1f) },
                        modifier = Modifier.weight(1f).height(11.dp).clip(RoundedCornerShape(8.dp)),
                        color = B, trackColor = C
                    )
                    Text(duration(d.usage), color = W, fontSize = 11.sp,
                        textAlign = TextAlign.End, modifier = Modifier.width(70.dp))
                }
            }
            Text("A mérés csak bekapcsolt háttérvédelem mellett történik. Nem a teljes Android-használat.",
                color = M, fontSize = 11.sp)
        }
        FeatureCard("🎯 HETI TEVÉKENYSÉG") {
            Text("Teljesített questek: " + ProgressStore.weekTasks(ctx), color = W)
            Text("Kamerás ismétlések: " + ProgressStore.weekReps(ctx), color = W)
            Text("Időzített tevékenységek: " + duration(ProgressStore.weekStudy(ctx)), color = W)
            Text("Heti kihívás: legalább 8 teljesített quest → +10 perc",
                color = M)
            LinearProgressIndicator(
                progress = { (ProgressStore.weekTasks(ctx) / 8f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp)),
                color = A, trackColor = C)
            FeatureButton("HETI BÓNUSZ FELVÉTELE (+10 PERC)",
                enabled = ProgressStore.weeklyBonusAvailable(ctx)) {
                ProgressStore.claimWeekly(ctx);tick++
            }
        }
        FeatureCard("🏅 ACHIEVEMENTEK") {
            for (item in goals) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (item.second) "✓" else "○",
                        color = if (item.second) A else M)
                    Spacer(Modifier.width(12.dp))
                    Text(item.first, color = if (item.second) W else M)
                }
            }
        }
        ExtraStatsPanel()
    }
}

@Composable fun FocusPanel(serviceOn: Boolean, usageOk: Boolean, overlayOk: Boolean, openTimeTab: () -> Unit) {
    val ctx = LocalContext.current
    var selectedMinutes by rememberSaveable { mutableIntStateOf(25) }
    var selectedSubjectId by rememberSaveable { mutableStateOf(FocusSubjects.selected(ctx)) }
    var subjectRevision by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var startError by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            refresh++
        }
    }
    val ready = serviceOn && usageOk && overlayOk
    val phase = remember(ctx, refresh) { FocusPrefs.focusPhase(ctx) }
    val timer = remember(ctx, refresh) { FocusPrefs.focusTimer(ctx) }
    val left = timer?.secondsLeft ?: 0
    val subjects = remember(ctx, subjectRevision) { FocusSubjects.all(ctx) }
    val selectedSubject = subjects.firstOrNull { it.id == selectedSubjectId } ?: FocusSubjects.general
    val subjectId = if (phase == 0) selectedSubject.id else FocusPrefs.focusSubjectId(ctx)
    val subjectName = if (phase == 0) selectedSubject.name else FocusPrefs.focusSubjectName(ctx)
    val session = FocusPrefs.focusSessionId(ctx)
    val calendarWindow = remember(ctx, refresh / 30) { CalendarStore.nextEventMinutes(ctx) }
    val notes = remember(ctx, phase, session) { FocusPrefs.focusNotes(ctx) }
    var note by rememberSaveable(session) { mutableStateOf(FocusPrefs.focusNote(ctx)) }
    var nextStep by rememberSaveable(subjectId, phase) { mutableStateOf(FocusSubjects.nextStep(ctx, subjectId)) }

    fun selectSubject(id: String) {
        selectedSubjectId = id
        FocusSubjects.select(ctx, id)
        startError = ""
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val look = FokuszAppearance.look
        FokuszHeading("Mélyfókusz")
        FeatureCard("Tanulási blokk", color = if (phase == 2) look.successSurface else look.surface) {
            if (phase == 0) {
                FocusSubjectChooser(subjects, selectedSubject, ::selectSubject) { id ->
                    subjectRevision++
                    selectSubject(id)
                }
            } else {
                Text(subjectName, color = W, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            if (phase in 0..1 && nextStep.isNotBlank()) {
                Text("ITT FOLYTASD", color = A, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text(nextStep, color = W)
            }
            when (phase) {
                0 -> {
                    Text("$selectedMinutes perc tanulás", color = A, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    Slider(value = selectedMinutes.toFloat(), onValueChange = {
                        selectedMinutes = (kotlin.math.round(it / 5).toInt() * 5).coerceIn(15, 120)
                    }, valueRange = 15f..120f, steps = 20)
                    FocusDurationChoices(listOf(25, 50, 90), selectedMinutes) { selectedMinutes = it }
                    Text("Jutalom: +${duration(selectedMinutes * 30)} képernyőidő + XP",
                        color = A, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    if (calendarWindow != null && calendarWindow < selectedMinutes.toLong()) {
                        Text("A következő naptári eseményed $calendarWindow perc múlva kezdődik.",
                            color = FokuszAppearance.look.warning, fontSize = 12.sp)
                    }
                    if (!ready) {
                        Text("A tanuló módhoz aktív háttérvédelem kell.", color = M)
                        SmallSecondary("Védelem és engedélyek", onClick = openTimeTab)
                    } else {
                        FeatureButton("Tanulás indítása") {
                            if (FocusPrefs.startFocus(ctx, selectedMinutes * 60, selectedSubject)) {
                                startError = ""
                                refresh++
                            } else startError = "A tanulási blokk előtt fejezd be a futó időzített questet."
                        }
                    }
                    if (startError.isNotEmpty()) Text(startError, color = FokuszAppearance.look.warning)
                }
                1 -> {
                    val paused = timer?.paused == true
                    TimeGraphic(left, totalSeconds = FocusPrefs.focusTarget(ctx),
                        label = if (left == 0) "Az idő letelt" else if (paused) "Szünet" else "Hátralévő idő",
                        countdown = true)
                    if (left > 0) {
                        timer?.let {
                            val end = java.time.Instant.ofEpochMilli(it.endsAtMillis).atZone(java.time.ZoneId.systemDefault())
                            val time = end.format(DateTimeFormatter.ofPattern("HH:mm"))
                            Text(if (paused) "Vége automatikus folytatással: $time" else "Vége: $time", color = A)
                        }
                        val pauseUsed = timer?.pauseSecondsUsed ?: 0
                        Text("Szünetből felhasznált: $pauseUsed/300 mp", color = M, fontSize = 12.sp)
                        SmallSecondary(if (paused) "Tanulás folytatása" else "5 perces szünetkeret",
                            enabled = paused || pauseUsed < 300) {
                            FocusPrefs.togglePause(ctx)
                            refresh++
                        }
                        if (!ready) {
                            Text("Az időzítő tovább fut. Az appkorlátozásokhoz indítsd újra a háttérvédelmet.",
                                color = FokuszAppearance.look.warning, fontSize = 12.sp)
                            SmallSecondary("Védelem és engedélyek", onClick = openTimeTab)
                        }
                    }
                    OutlinedTextField(value = note, onValueChange = {
                        note = it.take(FocusPrefs.MAX_FOCUS_NOTE)
                        FocusPrefs.saveFocusNote(ctx, note)
                    }, modifier = Modifier.fillMaxWidth(), label = { Text("Jegyzet a tanuláshoz") },
                        minLines = 2, maxLines = 5)
                    if (left == 0) FeatureButton("Jutalom átvétele") {
                        if (FocusPrefs.claimFocus(ctx)) refresh++
                    }
                }
                else -> {
                    Text("✓ A blokk kész, a jutalmat jóváírtuk.", color = look.success, fontWeight = FontWeight.Bold)
                    if (note.isNotBlank()) {
                        Text("Jegyzet ebből a blokkból", color = W, fontWeight = FontWeight.Bold)
                        Text(note, color = W)
                    }
                    OutlinedTextField(value = nextStep, onValueChange = {
                        nextStep = it.replace('\n', ' ').replace('\r', ' ').take(200)
                        FocusSubjects.saveNextStep(ctx, subjectId, nextStep)
                    }, modifier = Modifier.fillMaxWidth(), label = { Text("Hol folytatod legközelebb?") },
                        singleLine = true, supportingText = { Text("Egy mondatban. Következő indításkor ezt látod először.") })
                    FeatureButton("Új tanulási blokk") {
                        FocusPrefs.clearFocus(ctx)
                        refresh++
                    }
                }
            }
        }
        if (phase != 1) {
            FeatureCard("Mennyi időd van?") { QuickTaskSuggestions() }
            if (notes.isNotEmpty()) FeatureCard("Jegyzetek") { FocusNoteHistory(notes) }
        }
        FeatureCard("Fókusz alatti appengedélyek") {
            AppLimitsPanel(focus = true)
        }
    }
}

@Composable fun OptionsPanel() {
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var restored by remember { mutableIntStateOf(0) }
    val maxTime = remember(refresh) { FocusPrefs.maxBalance(ctx) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        FokuszHeading("Beállítások")
        ThemePicker()
        FeatureCard("⭐ NAPI ALAPQUESTEK BEÁLLÍTÁSA") {
            key(restored) { BaseQuestSettings() }
        }
        FeatureCard("♟️ SAKKFÓKUSZ (HA KIVÁLASZTOD)") {
            key(restored) { ChessAccountPanel() }
        }
        FeatureCard("NAPI ALKALMAZÁSKERETEK") {
            key(restored) { AppLimitsPanel(focus = false) }
        }
        FeatureCard("KÉPERNYŐIDŐ FIGYELMEZTETÉSEK") {
            var savedWarning by remember { mutableIntStateOf(ScreenTimeAlerts.warningSeconds(ctx)) }
            var warning by remember { mutableStateOf(savedWarning.toString()) }
            var automaticTeamTime by remember { mutableStateOf(ScreenTimeAlerts.automaticTeamTime(ctx)) }
            val threshold = warning.toIntOrNull()
            OutlinedTextField(value = warning,
                onValueChange = { warning = it.filter(Char::isDigit).take(9) },
                label = { Text("Hány másodperccel előbb rezegjen?") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("A 0 kikapcsolja a jelzést. A 120 két percet jelent.", color = M, fontSize = 12.sp)
            SmallSecondary("Jelzés mentése", enabled = threshold != null && threshold != savedWarning) {
                threshold?.let {
                    ScreenTimeAlerts.setWarningSeconds(ctx, it)
                    savedWarning = it
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Közös idő automatikus használata", color = W, modifier = Modifier.weight(1f))
                Switch(checked = automaticTeamTime, onCheckedChange = {
                    ScreenTimeAlerts.setAutomaticTeamTime(ctx, it)
                    automaticTeamTime = it
                })
            }
            Text("Ha kikapcsolod, a Fókusz alkalmanként legfeljebb 5 perc közös időt ajánl fel.",
                color = M, fontSize = 12.sp)
        }
        FeatureCard("⌛ NORMÁL JUTALMAK PLAFONJA") {
            Text("A szokásos questjutalmak összegét korlátozhatod. A játékok nyereményére és az időbankból kivett percekre ez a 4–6 órás plafon már nem vonatkozik.",
                color = M, fontSize = 12.sp)
            for (hours in listOf(1,2,3,4,6)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(hours.toString() + " óra", color = W, modifier = Modifier.weight(1f))
                    Checkbox(checked = maxTime == hours*3600,
                        onCheckedChange = { if (it) {FocusPrefs.setMaxBalance(ctx,hours*3600);refresh++} })
                }
            }
        }
        FeatureCard("🚨 VÉSZFELOLDÁS") {
            Text("Naponta egyszer legfeljebb 3 perc. Kijelölt közösségi appnál a feloldóképernyőn válaszd a „Napi vészkeret” lehetőséget.",
                color = M)
            Text("Szigorú fókuszidő vagy egyéni quest közben a tiltás érvényben marad.", color = M)
            if (FocusPrefs.emergencyActive(ctx)) {
                Text("Aktív: még " + clock(FocusPrefs.emergencyLeft(ctx)),color = A)
            } else if (FocusPrefs.emergencyAvailable(ctx)) {
                FeatureButton(if (SocialUnlockStore.hasSelectedApps(ctx)) "VÉSZFELOLDÁS A TÖBBI APPHOZ" else "3 PERCES VÉSZFELOLDÁS") {
                    FocusPrefs.activateEmergency(ctx);refresh++
                }
            } else Text("A mai vészfeloldást már elhasználtad.", color = M)
        }
        FeatureCard("🔄 MEGSZAKÍTÁSVÉDELEM") {
            Text("A folyamatban lévő tanulás, quest és időbank az újraindítás után is megmarad. A rendszer engedélyével a Fókusz a háttérvédelmet is újraindíthatja.",
                color=M,fontSize=12.sp)
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("Automatikus indítás újraindítás után",
                    modifier=Modifier.weight(1f),color=W,fontSize=13.sp)
                Switch(checked=FocusPrefs.autoRestart(ctx),
                    onCheckedChange={FocusPrefs.setAutoRestart(ctx,it);refresh++})
            }
            Text("Egyes Android/HyperOS verziók blokkolhatják az automatikus indulást. Ilyenkor az alkalmazás értesítéssel kéri a kézi újraindítást.",
                color=M,fontSize=11.sp)
        }
        FeatureCard("BIZTONSÁGI MENTÉS") {
            BackupPanel {
                FokuszAppearance.load(ctx)
                refresh++
                restored++
            }
        }
        FeatureCard("🛡️ ADATVÉDELEM") {
            Text("A questek, XP, statisztikák, naptári események és beállítások a telefonon maradnak. A telefon naptárát csak külön engedéllyel olvassuk.",
                color = M)
            Text("Az online sakkellenőrzés a megadott nyilvános felhasználónevet használja. A kameraelemzés helyben fut.",
                color = M)
            Text("A Fókusz saját fejlesztésű app, nem rendszerkomponens. A tiltás nem megkerülhetetlen.",
                color = M)
        }
    }
}
