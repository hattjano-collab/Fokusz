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
            Text(when {
                ProgressStore.streakShieldActive(ctx) -> "🛡️ Tegnap kimaradtál, de a heti sorozatvédő megtartja a sorozatot – ma teljesíts egy feladatot!"
                ProgressStore.streakShieldLeftThisWeek(ctx) -> "🛡️ Sorozatvédő: ezen a héten egy kihagyott nap nem szakítja meg a sorozatot."
                else -> "🛡️ A heti sorozatvédőt már felhasználtad."
            }, color = M, fontSize = 12.sp)
        }
        WeeklyReviewCard()
        CompletionHistoryCard()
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
                    if (!ready) {
                        Text("A tanuló módhoz aktív háttérvédelem kell.", color = M)
                        SmallSecondary("Védelem és engedélyek", onClick = openTimeTab)
                    } else {
                        FeatureButton("Tanulás indítása") {
                            if (FocusPrefs.startFocus(ctx, selectedMinutes * 60, selectedSubject)) {
                                startError = ""
                                if (PhoneVaultStore.autoPark(ctx) && PhoneVaultStore.place(ctx) != null) PhoneVaultUi.requestParking = true
                                refresh++
                            } else startError = "A tanulási blokk előtt fejezd be a futó időzített questet."
                        }
                        SmallSecondary("Csak 5 perc – halogatás ellen") {
                            if (FocusPrefs.startFocus(ctx, FocusPrefs.STARTER_SECONDS, selectedSubject)) {
                                startError = ""
                                refresh++
                            } else startError = "A tanulási blokk előtt fejezd be a futó időzített questet."
                        }
                        Text("Nincs kedved belekezdeni? 5 perc után eldöntheted, folytatod-e. A kezdés a legnehezebb rész.",
                            color = M, fontSize = 12.sp)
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
                    if (FocusPrefs.focusTarget(ctx) == FocusPrefs.STARTER_SECONDS && ready) {
                        FeatureButton("Belelendültem: folytatom 25 percig") {
                            FocusPrefs.clearFocus(ctx)
                            if (FocusPrefs.startFocus(ctx, 1500, selectedSubject) && PhoneVaultStore.autoPark(ctx) &&
                                PhoneVaultStore.place(ctx) != null) PhoneVaultUi.requestParking = true
                            refresh++
                        }
                    }
                    SmallSecondary("Új tanulási blokk") {
                        FocusPrefs.clearFocus(ctx)
                        refresh++
                    }
                }
            }
        }
        PhoneVaultCard(phase)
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
    var restored by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        FokuszHeading("Beállítások")
        Text("Koppints egy csoportra a kinyitásához. Minden változás azonnal mentődik és érvénybe lép. Keresni a fejléc 🔍 gombjával tudsz.",
            color = M, fontSize = 13.sp)
        SettingsOverview()

        SettingsGroup("Alapok")
        SettingsSection("Védelem és engedélyek", "Háttérfigyelés, lebegő ablakok, újraindítás", icon = "🛡️") {
            ProtectionCard()
            FokuszCard {
                var floating by remember(restored) { mutableStateOf(FocusPrefs.watchFloatingWindows(ctx)) }
                var restart by remember(restored) { mutableStateOf(FocusPrefs.autoRestart(ctx)) }
                SettingSwitch("Lebegő és osztott ablakok figyelése",
                    "Ha egy korlátozott app kis ablakban fut a kezdőképernyő vagy egy másik app fölött, akkor is fogy az idő.",
                    floating) {
                    FocusPrefs.setWatchFloatingWindows(ctx, it)
                    floating = it
                    FocusService.refreshUnlocks()
                }
                SettingSwitch("Automatikus indítás újraindítás után",
                    "A tanulás, a quest és az időbank újraindítás után is megmarad; ez a háttérvédelmet is újraindítja.",
                    restart) {
                    FocusPrefs.setAutoRestart(ctx, it)
                    restart = it
                }
                Text("Xiaomi / HyperOS: a Fókusz alkalmazásinformációs oldalán állíts be korlátozás nélküli akkumulátorhasználatot és automatikus indítást, különben a rendszer leállíthatja a figyelést.",
                    color = M, fontSize = 12.sp)
                ForegroundDiagnosticsPanel()
            }
        }

        SettingsSection("Korlátozott appok", "Appnként: feloldás, saját keret, napi plafon", icon = "📵") {
            FokuszCard { key(restored) { AlwaysUsablePanel() } }
            FokuszCard { key(restored) { AppLimitsPanel(focus = false) } }
            FokuszCard {
                Text("Közösségi szünet", color = A, fontWeight = FontWeight.Bold)
                Text("10 perc közösségi használat után 20 másodperc kötelező szünet jön.", color = M, fontSize = 12.sp)
            }
        }

        SettingsSection("Feloldás", "Gondolkodási idő, aktív feloldások, pihenőnap, vészkeret", icon = "🔓") {
            FokuszCard {
                var pause by remember(restored) { mutableIntStateOf(FocusPrefs.unlockPauseSeconds(ctx)) }
                Text("Gondolkodási idő feloldás előtt", color = A, fontWeight = FontWeight.Bold)
                Text("Ennyi ideig nem lehet feloldani: egy rövid szünet, hogy átgondold, tényleg most kell-e.",
                    color = M, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (seconds in listOf(0, 5, 10, 20)) {
                        androidx.compose.material3.FilterChip(selected = pause == seconds,
                            onClick = {
                                FocusPrefs.setUnlockPauseSeconds(ctx, seconds)
                                pause = FocusPrefs.unlockPauseSeconds(ctx)
                            },
                            label = { Text(if (seconds == 0) "Nincs" else "$seconds mp") })
                    }
                }
            }
            key(restored) { SocialUnlockSettings() }
            FokuszCard {
                var refresh by remember { mutableIntStateOf(0) }
                Text("Vészfeloldás", color = A, fontWeight = FontWeight.Bold)
                Text("Naponta egyszer legfeljebb 3 perc. Kijelölt appnál a feloldóképernyőn a „Napi vészkeret” lehetőséget válaszd.",
                    color = M, fontSize = 13.sp)
                Text("Szigorú fókuszidő vagy egyéni quest közben a tiltás érvényben marad.", color = M, fontSize = 12.sp)
                key(refresh) {
                    if (FocusPrefs.emergencyActive(ctx)) {
                        Text("Aktív: még " + clock(FocusPrefs.emergencyLeft(ctx)), color = A)
                    } else if (FocusPrefs.emergencyAvailable(ctx)) {
                        SmallSecondary(if (SocialUnlockStore.hasSelectedApps(ctx)) "Vészfeloldás a többi apphoz" else "3 perces vészfeloldás") {
                            FocusPrefs.activateEmergency(ctx)
                            refresh++
                        }
                    } else Text("A mai vészfeloldást már elhasználtad.", color = M)
                }
            }
        }

        SettingsGroup("Feladatok és jutalmak")
        SettingsSection("Questek és edzés", "Napi alapquestek, sakkfiókok, kamera nélküli edzés", icon = "🎯") {
            FeatureCard("Napi alapquestek") { key(restored) { BaseQuestSettings() } }
            FeatureCard("Sakkfiókok") { key(restored) { ChessAccountPanel() } }
            FokuszCard {
                var manual by remember(restored) { mutableStateOf(FocusPrefs.manualWorkouts(ctx)) }
                SettingSwitch("Edzés kamera nélkül is",
                    "Az edzős questeknél a kamerás számláló mellett kézi számlálás is választható. Az AI-edző külön jutalma továbbra is csak kamerával jár.",
                    manual) {
                    FocusPrefs.setManualWorkouts(ctx, it)
                    manual = it
                }
            }
        }

        SettingsSection("Időkeret és jutalmak", "Jutalomplafon, figyelmeztetés, bankkamat, közös idő", icon = "⏳") {
            FokuszCard {
                var maxTime by remember(restored) { mutableIntStateOf(FocusPrefs.maxBalance(ctx)) }
                Text("Normál jutalmak plafonja", color = A, fontWeight = FontWeight.Bold)
                Text("A quest-, tanulási és edzésjutalmak eddig növelhetik az egyenleget. A játékok nyereményére és az időbankból kivett percekre nem vonatkozik.",
                    color = M, fontSize = 12.sp)
                for (row in listOf(1, 2, 3, 4, 6).chunked(3)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (hours in row) {
                            androidx.compose.material3.FilterChip(selected = maxTime == hours * 3600,
                                onClick = {
                                    FocusPrefs.setMaxBalance(ctx, hours * 3600)
                                    maxTime = FocusPrefs.maxBalance(ctx)
                                },
                                label = { Text("$hours óra") })
                        }
                    }
                }
                if (maxTime !in listOf(1, 2, 3, 4, 6).map { it * 3600 }) {
                    Text("Jelenlegi egyéni érték: ${duration(maxTime)}", color = M, fontSize = 12.sp)
                }
            }
            FokuszCard {
                var savedWarning by remember(restored) { mutableIntStateOf(ScreenTimeAlerts.warningSeconds(ctx)) }
                Text("Figyelmeztetés fogyó időnél", color = A, fontWeight = FontWeight.Bold)
                Text("Rezgés, amikor ennyi idő marad a saját keretedből.", color = M, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (seconds in listOf(0, 60, 120, 300)) {
                        androidx.compose.material3.FilterChip(selected = savedWarning == seconds,
                            onClick = {
                                ScreenTimeAlerts.setWarningSeconds(ctx, seconds)
                                savedWarning = ScreenTimeAlerts.warningSeconds(ctx)
                            },
                            label = { Text(if (seconds == 0) "Ki" else "${seconds / 60} perc") })
                    }
                }
                if (savedWarning !in listOf(0, 60, 120, 300)) {
                    Text("Jelenlegi egyéni érték: ${duration(savedWarning)}", color = M, fontSize = 12.sp)
                }
            }
            FokuszCard {
                Text("Időbank kamata", color = A, fontWeight = FontWeight.Bold)
                Text("A bank naponta legfeljebb 10%-ot kamatozik, de legfeljebb az aznap feladatokkal szerzett idő felét és legfeljebb 30 percet. Feladat nélküli napon nincs kamat, a megtakarítás viszont megmarad.",
                    color = M, fontSize = 12.sp)
            }
            FokuszCard {
                var automaticTeamTime by remember(restored) { mutableStateOf(ScreenTimeAlerts.automaticTeamTime(ctx)) }
                SettingSwitch("Közös idő automatikus használata",
                    "Kikapcsolva a Fókusz alkalmanként legfeljebb 5 perc közös időt ajánl fel, és rákérdez.",
                    automaticTeamTime) {
                    ScreenTimeAlerts.setAutomaticTeamTime(ctx, it)
                    automaticTeamTime = it
                }
            }
        }

        SettingsGroup("Testreszabás")
        SettingsSection("Megjelenés", "Hat dizájn, köztük a teljesen saját", icon = "🎨") {
            ThemePicker()
        }

        SettingsSection("Értesítések és visszajelzések", "Rezgés, esti összegzés, vicces üzenetek, csempe", icon = "🔔") {
            FokuszCard {
                var vibrations by remember(restored) { mutableStateOf(FocusPrefs.vibrations(ctx)) }
                var jokes by remember(restored) { mutableStateOf(SocialUnlockStore.jokes(ctx)) }
                SettingSwitch("Rezgés", "Fogyó időnél és egy perccel a feloldás lejárta előtt.", vibrations) {
                    FocusPrefs.setVibrations(ctx, it)
                    vibrations = it
                }
                var summary by remember(restored) { mutableStateOf(DailySummary.enabled(ctx)) }
                SettingSwitch("Esti összegzés 21:00-kor", "Értesítés a napról: feladatok, szerzett idő, közösségi használat.", summary) {
                    DailySummary.setEnabled(ctx, it)
                    summary = it
                }
                Text("Gyorsindítás: húzd le az értesítési sávot, szerkeszd a csempéket, és add hozzá a „Fókusz 25 perc” csempét.",
                    color = M, fontSize = 12.sp)
                SettingSwitch("Vicces üzenetek", "A feloldóképernyőn; kikapcsolva visszafogottabb a hangnem.", jokes) {
                    SocialUnlockStore.setJokes(ctx, it)
                    jokes = it
                }
                Text("Az animációkat a telefon „Animációk eltávolítása” kisegítő beállítása kikapcsolja.",
                    color = M, fontSize = 12.sp)
            }
        }

        SettingsSection("Menü", "Sorrend, elrejtés, alsó sáv", icon = "☰") {
            FokuszCard {
                MenuEditor(AppNav.menuRevision) { AppNav.menuRevision++ }
            }
        }

        SettingsGroup("Adatok és biztonság")
        SettingsSection("Privát széf", "Opcionális: PIN-es jegyzetek, fotók, appzár", icon = "🔐") {
            FokuszCard {
                var vault by remember(restored) { mutableStateOf(FocusPrefs.vaultFeature(ctx)) }
                SettingSwitch("Privát széf", "A telefon leparkolása (Telefonszéf) a Fókuszmódban van. Ez külön, opcionális funkció: bekapcsolva megjelenik a Privát széf menüpont: titkosított jegyzetek és fotók, valamint PIN-nel zárolható appok.", vault) {
                    FocusPrefs.setVaultFeature(ctx, it)
                    vault = it
                    AppNav.menuRevision++
                }
                if (vault) {
                    FokuszAction("Privát széf megnyitása", Modifier.fillMaxWidth()) {
                        AppNav.openTab = MenuStore.VAULT
                    }
                }
                Text("A Széf tartalma nem kerül a biztonsági mentésbe, és az app törlésekor elvész. Kikapcsoláskor a tartalma megmarad, amíg a Széfen belül nem törlöd.",
                    color = M, fontSize = 12.sp)
            }
        }

        SettingsSection("Mentés és adatvédelem", "Biztonsági mentés, visszaállítás, adatkezelés", icon = "💾") {
            FeatureCard("Biztonsági mentés") {
                BackupPanel {
                    FokuszAppearance.load(ctx)
                    FocusPrefs.reloadAlwaysUsable()
                    AppNav.menuRevision++
                    FocusService.refreshUnlocks()
                    restored++
                }
            }
            FeatureCard("Adatvédelem") {
                Text("A questek, XP, statisztikák, naptári események és beállítások a telefonon maradnak. A telefon naptárát csak külön engedéllyel olvassuk.",
                    color = M)
                Text("Az online sakkellenőrzés a megadott nyilvános felhasználónevet használja. A kameraelemzés helyben fut.",
                    color = M)
                Text("A Fókusz saját fejlesztésű app, nem rendszerkomponens. A tiltás nem megkerülhetetlen.",
                    color = M)
            }
        }
    }
}
