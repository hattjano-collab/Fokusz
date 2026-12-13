package hu.fokusz

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.Locale

private val QEDGE get() = FokuszAppearance.look.outline
private val QGREEN get() = FokuszAppearance.look.link
private val QWHITE get() = FokuszAppearance.look.foreground
private val QSOFT get() = FokuszAppearance.look.muted
private val QYELLOW get() = FokuszAppearance.look.warning
private val QLILAC get() = FokuszAppearance.look.success
@Composable private fun QCard(
    color: Color = FokuszAppearance.look.surface,
    content: @Composable ColumnScope.() -> Unit,
) = FokuszCard(Modifier.animateContentSize(), color = color, content = content)

@Composable private fun QPrimary(label: String, enabled: Boolean = true, onClick: () -> Unit) =
    FokuszAction(label, Modifier.fillMaxWidth(), enabled, onClick = onClick)

@Composable private fun QSecondary(label: String, enabled: Boolean = true, onClick: () -> Unit) =
    FokuszAction(label, Modifier.fillMaxWidth(), enabled, primary = false, onClick = onClick)

@Composable private fun StarterStatus(title: String, done: Boolean, reward: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (done) FokuszAppearance.look.successSurface else FokuszAppearance.look.surface)
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (done) "✓" else "○",
            color = if (done) QGREEN else QYELLOW, fontWeight = FontWeight.Bold)
        Spacer(Modifier.size(10.dp))
        Text(title, color = QWHITE, fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f))
        Text(reward, color = if (done) QGREEN else QSOFT)
    }
}

/** Napi energiaszint: az extra questek kiválasztását és célját igazítja. */
@Composable private fun EnergyPicker(onChange: () -> Unit) {
    val ctx = LocalContext.current
    var level by remember { mutableStateOf(DailyEnergy.today(ctx)) }
    var chosen by remember { mutableStateOf(DailyEnergy.chosenToday(ctx)) }
    QCard() {
        Text("HOGY VAGY MA?", color = QGREEN, fontWeight = FontWeight.ExtraBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (option in EnergyLevel.entries) {
                androidx.compose.material3.FilterChip(selected = chosen && option == level,
                    onClick = {
                        DailyEnergy.set(ctx, option)
                        level = option
                        chosen = true
                        onChange()
                    },
                    label = { Text(option.icon + " " + option.label) },
                    modifier = Modifier.weight(1f))
            }
        }
        Text(if (chosen) level.detail + ". A következő extra questtől érvényes." else "Válassz, és az extra questek ehhez igazodnak.",
            color = QSOFT, fontSize = 12.sp)
    }
}

private const val MIN_MANUAL_REP_MS = 1200L

/** Kamera nélküli számlálás: ismétlésenként egy koppintás, planknél stopper. */
@Composable private fun ManualWorkoutCounter(quest: Quest, onChange: () -> Unit) {
    val ctx = LocalContext.current
    var shown by rememberSaveable(quest.id) { mutableStateOf(false) }
    var lastTap by remember(quest.id) { mutableStateOf(0L) }
    var plankRunning by remember(quest.id) { mutableStateOf(false) }
    var note by remember(quest.id) { mutableStateOf("") }
    LaunchedEffect(plankRunning, quest.id) {
        while (plankRunning) {
            delay(1000L)
            if (!QuestStore.manualRep(ctx, quest.id)) plankRunning = false
            onChange()
        }
    }
    if (!shown) {
        QSecondary("Kamera nélkül számolom") { shown = true }
        return
    }
    Text("KÉZI SZÁMLÁLÁS", color = QSOFT, fontWeight = FontWeight.Bold)
    if (quest.mode == "plank") {
        QPrimary(if (plankRunning) "Plank vége" else "Plank indítása") { plankRunning = !plankRunning }
        Text("Indítsd el, amikor felvetted a plank tartást, és állítsd le, amikor kiengedsz. Másodpercenként számol.",
            color = QSOFT, fontSize = 12.sp)
    } else {
        QPrimary("+1 ismétlés") {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastTap < MIN_MANUAL_REP_MS) {
                note = "Lassabban: egy szabályos ismétlés legalább 1,2 másodperc."
            } else {
                lastTap = now
                note = if (QuestStore.manualRep(ctx, quest.id)) "" else "Ezt az ismétlést most nem lehetett rögzíteni."
                onChange()
            }
        }
        Text("Minden szabályos ismétlés után egyszer koppints. A kézi számlálás becsületalapú.",
            color = QSOFT, fontSize = 12.sp)
    }
    if (note.isNotBlank()) Text(note, color = QYELLOW, fontSize = 12.sp)
    QSecondary("Kézi számlálás elrejtése") {
        plankRunning = false
        shown = false
    }
}

@Composable fun QuestPanel(
    serviceOn: Boolean,
    usageOk: Boolean,
    overlayOk: Boolean,
    openTimeTab: () -> Unit,
    openSettingsTab: () -> Unit,
    openPuzzles: () -> Unit = {}
) {
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var selectedTab by rememberSaveable {
        mutableStateOf(QuestStore.active(ctx).ifEmpty { "chess" })
    }
    var cameraOn by remember { mutableStateOf(false) }
    var cameraDay by remember { mutableStateOf<LocalDate?>(null) }
    var customEditing by remember { mutableStateOf(false) }
    var customTitle by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var chessChecking by remember { mutableStateOf(false) }
    var chessMessage by remember { mutableStateOf("") }
    val chessScope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            refresh++
        }
    }

    val quest = remember(refresh) { QuestStore.ensureQuest(ctx) }
    val workoutSpeech = rememberWorkoutSpeech()
    val p = QuestStore.phase(ctx)
    val doneChess = QuestStore.chessDone(ctx)
    val donePush = QuestStore.pushDone(ctx)
    val starter0 = QuestStore.starter(ctx,"chess")
    val starter1 = QuestStore.starter(ctx,"push")
    val pushTarget = QuestStore.pushTarget(ctx)
    val leftSkips = 3 - QuestStore.skips(ctx)
    val customUsed = QuestStore.customUsed(ctx)
    val completeCount = QuestStore.completed(ctx)
    val remaining = QuestStore.secondsLeft(ctx)
    val serviceReady = serviceOn && usageOk && overlayOk
    val active = QuestStore.active(ctx)

    LaunchedEffect(active) {
        if (active == "custom") selectedTab = "custom"
    }

    fun update() { refresh++ }

    // A mentett fiókokat a sakkquest megnyitásakor és utána percenként ellenőrzi.
    LaunchedEffect(active, p) {
        if (quest?.kind == QuestKind.CHESS && p == 1 && ChessVerifier.isLinked(ctx)) {
            while (true) {
                chessChecking = true
                val progress = try {
                    ChessVerifier.dailyProgress(ctx)
                } finally {
                    chessChecking = false
                }
                chessMessage = progress.message
                if (progress.success) {
                    if (QuestStore.verifiedChess(ctx, progress)) {
                        refresh++
                        break
                    }
                }
                delay(60_000)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(17.dp)) {
        UserQuestPanel(serviceReady)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("NAPI KÜLDETÉSEK", color = QWHITE,
                    fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                Text("Te választod a sorrendet. Az extra questek utána jönnek.",
                    color = QSOFT, fontSize = 12.sp)
            }
        }
        EnergyPicker { update() }
        QCard() {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("VÁLASSZ QUESTET",color=QGREEN,fontWeight=FontWeight.ExtraBold)
                Spacer(Modifier.weight(1f))
                Text("3 külön ablak",color=QSOFT,fontSize=11.sp)
            }
            Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                val tabs=listOf(
                    Triple("chess",starter0.icon+"\n"+starter0.title.take(12),doneChess),
                    Triple("push",starter1.icon+"\n"+starter1.title.take(12),donePush),
                    Triple("extra","✨\nEXTRA",!doneChess||!donePush)
                )
                tabs.forEach { (key,label,done) ->
                    val chosen=selectedTab==key
                    val ink by animateColorAsState(
                        targetValue=if(chosen)QGREEN else QWHITE,
                        label="Quest fül kiemelése"
                    )
                    OutlinedButton(
                        onClick={
                            selectedTab=key
                            cameraOn=false
                            when(key) {
                                "extra" -> if(QuestStore.startersFinished(ctx)) {
                                    if(active in listOf("chess","push","custom") && p==2)
                                        QuestStore.next(ctx)
                                    else if(active.isEmpty())QuestStore.ensureQuest(ctx)
                                }
                                "chess","push" -> if(!QuestStore.starterDone(ctx,key))
                                    QuestStore.switchStarter(ctx,key)
                            }
                            update()
                        },
                        modifier=Modifier.weight(1f).height(70.dp),
                        shape=RoundedCornerShape(17.dp),
                        border=BorderStroke(if(chosen)2.dp else 1.dp,
                            if(chosen)QGREEN else QEDGE),
                        colors=ButtonDefaults.outlinedButtonColors(
                            containerColor=if(chosen)FokuszAppearance.look.selectedSurface else FokuszAppearance.look.surface,
                            contentColor=ink)
                    ) {
                        Text((if(done && key!="extra")"✓ " else if(done)"🔒 " else "")+label,
                            fontSize=11.sp,fontWeight=if(chosen)FontWeight.Bold else FontWeight.Normal,
                            textAlign=TextAlign.Center,maxLines=3)
                    }
                }
            }
            if (active == "custom") {
                QSecondary("✦  EGYÉNI QUEST") { selectedTab = "custom" }
            }
            Text("Bármelyik fülre rányomhatsz. A két alapquest haladása megmarad, az Extra a teljesítésük után nyílik meg.",
                color=QSOFT,fontSize=12.sp)
        }

        QCard(FokuszAppearance.look.selectedSurface) {
            Row {
                Text("✦  MAI HALADÁS", color = QGREEN, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(completeCount.toString() + " kész", color = QGREEN, fontWeight = FontWeight.Bold)
            }
            StarterStatus(starter0.icon+"  "+starter0.title,doneChess,
                "+"+duration(starter0.reward))
            StarterStatus(starter1.icon+"  "+starter1.title,donePush,
                "+"+duration(starter1.reward))
            LinearProgressIndicator(
                progress = { (listOf(doneChess, donePush).count { it }.toFloat() / 2f) },
                modifier = Modifier.fillMaxWidth().height(9.dp).clip(CircleShape),
                color = QGREEN, trackColor = FokuszAppearance.look.track
            )
            Text(
                if (doneChess && donePush) "Mindkét kezdő quest kész! Az extra questek feloldva."
                else "Előbb a két kezdő questet teljesítsd (vagy helyettesítsd / skippeld).",
                color = QSOFT, fontSize = 12.sp
            )
        }

        if (selectedTab=="extra" && !QuestStore.startersFinished(ctx)) {
            QCard() {
                Text("🔒 EXTRA QUESTEK",fontSize=23.sp,color=QWHITE,
                    fontWeight=FontWeight.Bold)
                Text("Az extra questek a két választott kezdőfeladat után nyílnak. Válassz fent az 1. vagy 2. fülre, és haladj a saját tempódban.",
                    color=QSOFT)
                Text("Kész alapquestek: " + listOf(doneChess,donePush).count{it} + " / 2",
                    color=QGREEN,fontWeight=FontWeight.Bold)
                QSecondary("1. ALAPQUEST") {selectedTab="chess";update()}
                QSecondary("2. ALAPQUEST") {selectedTab="push";update()}
            }
        } else if ((selectedTab=="chess" && doneChess) ||
                    (selectedTab=="push" && donePush)) {
            val selectedQuest=if(selectedTab=="chess")starter0 else starter1
            QCard(FokuszAppearance.look.successSurface) {
                Text("✓ ALAPQUEST TELJESÍTVE",color=QGREEN,
                    fontWeight=FontWeight.ExtraBold,fontSize=18.sp)
                Text(selectedQuest.icon+" "+selectedQuest.title,color=QWHITE,
                    fontSize=21.sp,fontWeight=FontWeight.Bold)
                Text("A jutalom már jóváírva vagy a questet kihagytad. Ettől még bármikor visszanézheted ezt a fület.",
                    color=QSOFT,fontSize=12.sp)
                if(QuestStore.startersFinished(ctx)) {
                    QPrimary("✨ EXTRA QUESTEK MEGNYITÁSA") {
                        if(QuestStore.active(ctx) in listOf("chess","push","custom") &&
                            QuestStore.phase(ctx)==2)QuestStore.next(ctx)
                        else if(QuestStore.active(ctx).isEmpty())QuestStore.ensureQuest(ctx)
                        selectedTab="extra";update()
                    }
                } else {
                    QPrimary("MÁSODIK ALAPQUEST FOLYTATÁSA") {
                        val target=if(selectedTab=="chess")"push" else "chess"
                        selectedTab=target
                        QuestStore.switchStarter(ctx,target)
                        update()
                    }
                }
            }
        } else if(selectedTab!=active && quest!=null &&
                    selectedTab in listOf("chess","push")) {
            val item=QuestStore.starter(ctx,selectedTab)
            QCard {
                Text(item.icon+" "+item.title,color=QWHITE,fontSize=21.sp,
                    fontWeight=FontWeight.Bold)
                Text("Ezt a feladatot itt külön elindíthatod vagy folytathatod.",
                    color=QSOFT)
                if(item.kind==QuestKind.CHESS && !ChessVerifier.isLinked(ctx)) {
                    QPrimary("SAKKFIÓK BEÁLLÍTÁSA") {openSettingsTab()}
                } else QPrimary("FELADAT MEGNYITÁSA") {
                    QuestStore.switchStarter(ctx,selectedTab)
                    update()
                }
            }
        } else if (quest == null) {
            QCard {
                Text("MELYIKKEL KEZDESZ?", color = QLILAC,
                    fontWeight = FontWeight.ExtraBold, fontSize = 21.sp)
                Text("A két kezdő quest sorrendjét te választod. Mindkettőt meg kell oldani, mielőtt extra feladatot kapsz.",
                    color = QSOFT)
                listOf("chess" to starter0,"push" to starter1).forEach { (slot,item) ->
                    if (!QuestStore.starterDone(ctx,slot)) {
                        if(item.kind==QuestKind.CHESS && !ChessVerifier.isLinked(ctx)) {
                            Text("A sakkhoz először össze kell kötni a nyilvános sakkfiókodat a Beállításokban.",
                                color=QYELLOW,fontSize=12.sp)
                            QSecondary("♟ SAKKFIÓK ÖSSZEKÖTÉSE") { openSettingsTab() }
                        } else {
                            QPrimary(item.icon+" "+item.title+"  ·  +"+duration(item.reward)) {
                                QuestStore.chooseStarter(ctx,slot)
                                update()
                            }
                        }
                    }
                }
            }
        } else {
            QCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (active == "chess" || active == "push") "NAPI KEZDŐ QUEST"
                        else if (active == "custom") "EGYÉNI QUEST" else "EXTRA QUEST",
                        color = QLILAC,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    Text(if (p == 2) "✓ KÉSZ" else if (p == 1) "FOLYAMATBAN" else "AKTÍV",
                        color = if (p == 2) QGREEN else QYELLOW, fontWeight = FontWeight.Bold,
                        fontSize = 11.sp)
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(88.dp).clip(CircleShape)
                        .background(Brush.radialGradient(listOf(FokuszAppearance.look.hero, FokuszAppearance.look.surface))),
                        contentAlignment = Alignment.Center) {
                        Text(quest.icon, fontSize = 43.sp)
                    }
                }
                Text(quest.title, color = QWHITE,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth())
                Text(quest.description, color = QSOFT, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                        .background(FokuszAppearance.look.selectedSurface).padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("FELADAT", color = QSOFT,
                            fontSize = 11.sp)
                        Text(when (quest.kind) {
                            QuestKind.TIMED -> duration(quest.goal)
                            QuestKind.CHESS -> quest.goal.toString() + " játszma"
                            QuestKind.PUSHUPS -> quest.goal.toString() + " fekvő"
                            QuestKind.EXERCISE -> quest.goal.toString() + (if (quest.mode=="plank") " mp plank" else " ismétlés")
                            QuestKind.PUZZLES -> quest.goal.toString() + " feladvány"
                        }, color = QWHITE, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                        .background(FokuszAppearance.look.successSurface).padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("JUTALOM", color = QSOFT,
                            fontSize = 11.sp)
                        Text("+" + duration(quest.reward), color = QGREEN,
                            fontWeight = FontWeight.Bold)
                    }
                }

                if (p == 2) {
                    Text("✓ " + QuestStore.result(ctx), color = QGREEN,
                        textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
                        modifier = Modifier.fillMaxWidth())
                    QPrimary("KÖVETKEZŐ QUEST  ✦") {
                        QuestStore.next(ctx)
                        if (selectedTab == "custom") {
                            selectedTab = QuestStore.active(ctx).ifEmpty {
                                if (QuestStore.chessDone(ctx)) "push" else "chess"
                            }
                        }
                        cameraOn = false
                        customEditing = false
                        customTitle = ""
                        error = ""
                        update()
                    }
                } else if (quest.kind == QuestKind.CHESS) {
                    val chessCount = ChessVerifier.todayGames(ctx)
                    val accounts = ChessVerifier.accounts(ctx)
                    val accountLabels = accounts.joinToString(" · ") { it.label }
                    Text(accountLabels.ifEmpty { "Nincs összekötött sakkfiók." }, color = QSOFT)
                    Text(chessCount.toString() + " / " + quest.goal + " ellenőrzött mai parti",
                        color=QGREEN, fontSize=22.sp, fontWeight=FontWeight.Bold,
                        textAlign=TextAlign.Center, modifier=Modifier.fillMaxWidth())
                    LinearProgressIndicator(
                        progress={ (chessCount.toFloat() / quest.goal).coerceIn(0f,1f) },
                        color=QGREEN,trackColor=QEDGE,
                        modifier=Modifier.fillMaxWidth().height(9.dp).clip(CircleShape))
                    if (accounts.isEmpty()) {
                        QPrimary("SAKKFIÓK BEÁLLÍTÁSA") { openSettingsTab() }
                    } else if (p == 0) {
                        Text("A mai " + quest.goal + " meccshez automatikus online ellenőrzés szükséges. A győzelem nem feltétel.",
                            color=QSOFT)
                        QPrimary("♟  SAKKQUEST INDÍTÁSA") { QuestStore.startChess(ctx); update() }
                    } else {
                        Text(if(chessChecking) "Sakkmeccsek ellenőrzése..." else chessMessage.ifEmpty {
                            "A nyilvános partijait automatikusan figyeljük, amikor megnyitod a Fókuszt."
                        },color=QSOFT)
                        QSecondary("MOST ELLENŐRZÖM") {
                            if(!chessChecking) chessScope.launch {
                                chessChecking=true
                                val progress = try {
                                    ChessVerifier.dailyProgress(ctx)
                                } finally {
                                    chessChecking = false
                                }
                                chessMessage=progress.message
                                if(progress.success) {
                                    QuestStore.verifiedChess(ctx, progress)
                                }
                                update()
                            }
                        }
                        Text("A mentett fiókok mai befejezett online játszmái együtt számítanak.",
                            color=QSOFT,fontSize=12.sp)
                    }
                } else if (quest.kind == QuestKind.PUZZLES) {
                    val solved = QuestStore.reps(ctx)
                    Text("$solved / ${quest.goal} megoldott feladvány", color = QGREEN, fontSize = 22.sp,
                        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    LinearProgressIndicator(progress = { (solved.toFloat() / quest.goal).coerceIn(0f, 1f) },
                        color = QGREEN, trackColor = QEDGE, modifier = Modifier.fillMaxWidth().height(9.dp).clip(CircleShape))
                    QPrimary("🧩  FELADVÁNYOK MEGNYITÁSA") { openPuzzles() }
                    Text("A quest kiválasztása után megoldott feladványok számítanak: az appban (Lichess-feladványok a szintedhez igazítva) vagy a Lichesen, összekötött fiókkal.",
                        color = QSOFT, fontSize = 12.sp)
                } else if (quest.kind == QuestKind.PUSHUPS || quest.kind == QuestKind.EXERCISE) {
                    val workoutDay = LocalDate.now()
                    val reps = QuestStore.reps(ctx)
                    val remainingReps = (quest.goal - reps).coerceAtLeast(0)
                    Text(if (quest.mode == "plank") "SZÁMOLT MÁSODPERCEK" else "SZÁMOLT ISMÉTLÉSEK", color = QSOFT,
                        fontWeight = FontWeight.Bold)
                    Text("$reps / ${quest.goal}",
                        color = QWHITE, textAlign = TextAlign.Center,
                        fontSize = 48.sp,
                        fontWeight = FontWeight.ExtraBold, modifier = Modifier.fillMaxWidth())
                    Text(if (quest.mode == "plank") "Hátra: $remainingReps mp" else "Hátra: $remainingReps ismétlés",
                        color = QGREEN, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    LinearProgressIndicator(
                        progress = { (reps.toFloat() / quest.goal).coerceIn(0f, 1f) },
                        color = QGREEN, trackColor = QEDGE,
                        modifier = Modifier.fillMaxWidth().height(9.dp).clip(CircleShape)
                    )
                    if (!cameraOn || cameraDay != workoutDay) {
                        QPrimary(if (reps == 0) "KAMERÁS SZÁMLÁLÓ INDÍTÁSA" else "FOLYTATÁS KAMERÁVAL") {
                            cameraDay = workoutDay
                            cameraOn = true
                        }
                    } else {
                        QSecondary("Kamera kikapcsolása") {
                            workoutSpeech.stop()
                            cameraOn = false
                        }
                        WorkoutCamera(key = "quest_${quest.id}_${quest.mode}", session = "$workoutDay", mode = quest.mode,
                            speech = workoutSpeech) {
                            if (LocalDate.now() != workoutDay) null
                            else {
                                val before = QuestStore.reps(ctx)
                                QuestStore.rep(ctx, quest.id)
                                val after = QuestStore.reps(ctx)
                                update()
                                after.takeIf { it > before }
                            }
                        }
                    }
                    Text("A felismert ismétlések automatikusan mentődnek. A kamerás felismerést a fényviszonyok és a kamera szöge befolyásolja.",
                        color = QSOFT, fontSize = 12.sp)
                    if (FocusPrefs.manualWorkouts(ctx)) {
                        ManualWorkoutCounter(quest) { update() }
                    }
                } else {
                    if (p == 0) {
                        Text("A feladat ideje alatt a figyelt közösségi appok nem használhatók. A visszaszámlálást az aktív háttérvédelem futtatja.",
                            color = QSOFT)
                        if (!usageOk || !overlayOk) {
                            Text("Először engedélyezd a használati adatok és az átfedő ablakok hozzáférését!",
                                color = QYELLOW)
                            QSecondary("Engedélyek a Képernyőidő fülön") { openTimeTab() }
                        } else if (!serviceOn) {
                            Text("A háttérvédelem nincs bekapcsolva.", color = QYELLOW)
                            QPrimary("VÉDELEM INDÍTÁSA") {
                                try { ctx.startForegroundService(Intent(ctx, FocusService::class.java)) }
                                catch (e: Exception) { error = e.message ?: "Nem indult a védelem" }
                            }
                        } else {
                            QPrimary("START  ·  " + clock(quest.goal)) {
                                QuestStore.startTimed(ctx); update()
                            }
                        }
                    } else {
                        Text("HÁTRALÉVŐ IDŐ", color = if (remaining > 0) QYELLOW else QGREEN,
                            fontWeight = FontWeight.Bold)
                        Text(clock(remaining), color = QWHITE,
                            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                            fontSize = 50.sp,
                            fontWeight = FontWeight.ExtraBold)
                        LinearProgressIndicator(
                            progress = { ((quest.goal - remaining).toFloat() / quest.goal).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(9.dp).clip(CircleShape),
                            color = QGREEN, trackColor = QEDGE
                        )
                        if (remaining > 0) {
                            Text("🔒 A közösségi appok zárolva vannak a quest alatt.",
                                color = QSOFT)
                            if (!serviceOn) {
                                Text("A háttérvédelem nem fut. Az időzítő szünetel.", color = QYELLOW)
                                QSecondary("Védelem újraindítása") {
                                    try { ctx.startForegroundService(Intent(ctx, FocusService::class.java)) }
                                    catch (_: Exception) { openTimeTab() }
                                }
                            }
                        } else {
                            Text("Az idő letelt. Erősítsd meg, hogy valóban elvégezted a feladatot!",
                                color = QSOFT)
                            QPrimary("TELJESÍTETTEM  ·  +" + duration(quest.reward)) {
                                QuestStore.completeTimed(ctx); update()
                            }
                        }
                    }
                }
            }

            if (p == 0) {
                QCard() {
                    Text("ALTERNATÍVÁK", color = QWHITE,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp)
                    Text("A nap folyamán háromszor kihagyhatsz egy questet, darabonként 5 percért.",
                        color = QSOFT)
                    QSecondary(
                        "QUEST KIHAGYÁSA  ·  –5 perc  (" + leftSkips + "/3 maradt)",
                        enabled = leftSkips > 0 && Store.bal(ctx) >= 300
                    ) {
                        if (QuestStore.skip(ctx)) {
                            cameraOn = false
                            error = ""
                            update()
                        } else error = "A kihagyáshoz legalább 5 perc egyenleg kell."
                    }
                    if (leftSkips > 0 && Store.bal(ctx) < 300) {
                        Text("Nincs 5 perc az egyenlegeden a kihagyáshoz.", color = QYELLOW)
                    }
                    if (!customUsed) {
                        Text("Napi 1× lecserélheted az aktuális questet egy saját, 15 perces feladatra. Jutalom: +${duration(QuestRewards.timed(900))}. Közben social media tiltás.",
                            color = QSOFT)
                        if (!customEditing) {
                            QSecondary("✦  EGYÉNI QUEST HELYETTE") { customEditing = true }
                        } else {
                            OutlinedTextField(
                                value = customTitle,
                                onValueChange = { if (it.length <= 80) customTitle = it },
                                label = { Text("Mit fogsz csinálni 15 percig?") },
                                placeholder = { Text("Pl. rendet rakok a szobámban") },
                                maxLines = 2,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(15.dp)
                            )
                            QPrimary("CSERE  ·  15 PERC  →  +${duration(QuestRewards.timed(900)).uppercase()}",
                                enabled = customTitle.trim().length >= 3) {
                                if (QuestStore.useCustom(ctx, customTitle)) {
                                    cameraOn = false
                                    customEditing = false
                                    update()
                                }
                            }
                            QSecondary("Mégsem") { customEditing = false }
                        }
                    } else {
                        Text("✓ A napi egyszeri egyéni quest lehetőségét már felhasználtad.",
                            color = QSOFT)
                    }
                    if (error.isNotEmpty()) Text(error, color = QYELLOW)
                }
            }
        }

        QCard() {
            Row {
                Text("MAI SZABÁLYOK", color = QGREEN, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(java.time.LocalDate.now().format(
                    java.time.format.DateTimeFormatter.ofPattern("MM. dd.", Locale("hu"))),
                    color = QSOFT)
            }
            Text(starter0.icon+"  "+starter0.title+": +"+duration(starter0.reward),
                color=QWHITE)
            Text(starter1.icon+"  "+starter1.title+": +"+duration(starter1.reward),
                color=QWHITE)
            Text("↪  3 kihagyás naponta: –5 perc / alkalom", color = QWHITE)
            Text("✦  1 egyéni csere naponta: 15 perc → +${duration(QuestRewards.timed(900))}", color = QWHITE)
            Text("⏱  Időzített feladat: az idő 3/4-e jár · edzés: ismétlésenként · kézi számlálás: 3/4", color = QWHITE)
            Text("A napi lehetőségek éjfélkor megújulnak. Az extra questek a két kezdő feladat után véletlenszerűen következnek.",
                color = QSOFT, fontSize = 12.sp)
        }
    }
}
