package hu.fokusz

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.util.concurrent.Executors

/** A Fókuszmódból indítható parkolás kérése (pl. tanulás indításakor). */
internal object PhoneVaultUi {
    var requestParking by mutableStateOf(false)
}

/** Élő kamera-lenyomat és dőlésszög a Telefonszéfhez. */
private class PlaceProbe {
    @Volatile var signature: IntArray? = null
    @Volatile var gravity: FloatArray = floatArrayOf(0f, 0f, 9.81f)
    @Volatile var lastFrameAt = 0L
}

@Composable private fun rememberPlaceProbe(withCamera: Boolean, previewView: PreviewView? = null): PlaceProbe {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val probe = remember { PlaceProbe() }
    DisposableEffect(Unit) {
        val sensors = context.getSystemService(SensorManager::class.java)
        val gravitySensor = sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val filtered = floatArrayOf(0f, 0f, 9.81f)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                for (i in 0..2) filtered[i] = filtered[i] * .8f + event.values[i] * .2f
                probe.gravity = filtered.copyOf()
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        gravitySensor?.let { sensors.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        onDispose { sensors?.unregisterListener(listener) }
    }
    if (withCamera) {
        DisposableEffect(owner) {
            val executor = Executors.newSingleThreadExecutor()
            val providerFuture = ProcessCameraProvider.getInstance(context)
            val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            var provider: ProcessCameraProvider? = null
            var disposed = false
            analysis.setAnalyzer(executor) { frame ->
                try {
                    val now = SystemClock.elapsedRealtime()
                    if (now - probe.lastFrameAt >= 400L) {
                        val plane = frame.planes[0]
                        probe.signature = PhoneVaultStore.signature(plane.buffer, frame.width, frame.height,
                            plane.rowStride, plane.pixelStride)
                        probe.lastFrameAt = now
                    }
                } catch (_: Exception) {
                } finally {
                    frame.close()
                }
            }
            providerFuture.addListener({
                if (!disposed) runCatching {
                    val cameraProvider = providerFuture.get()
                    provider = cameraProvider
                    val selector = if (cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA))
                        CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                    if (previewView != null) {
                        val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                        cameraProvider.bindToLifecycle(owner, selector, preview, analysis)
                    } else cameraProvider.bindToLifecycle(owner, selector, analysis)
                }
            }, ContextCompat.getMainExecutor(context))
            onDispose {
                disposed = true
                runCatching { provider?.unbind(analysis) }
                runCatching { provider?.unbindAll() }
                executor.shutdown()
            }
        }
    }
    return probe
}

private fun cameraAllowed(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

/** A Fókuszmód Telefonszéf-kártyája. */
@Composable internal fun PhoneVaultCard(phase: Int) {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    var revision by remember { mutableIntStateOf(0) }
    var setup by remember { mutableStateOf(false) }
    var parking by remember { mutableStateOf(false) }
    val place = remember(revision) { PhoneVaultStore.place(ctx) }
    var auto by remember { mutableStateOf(PhoneVaultStore.autoPark(ctx)) }
    var sound by remember { mutableStateOf(PhoneVaultStore.sound(ctx)) }
    var sensitivity by remember { mutableStateOf(PhoneVaultStore.sensitivity(ctx)) }
    val requested = PhoneVaultUi.requestParking
    LaunchedEffect(requested, place) {
        if (requested) {
            PhoneVaultUi.requestParking = false
            if (place != null && FocusPrefs.focusLocked(ctx)) parking = true
        }
    }

    FokuszCard {
        Text("📵 Telefonszéf", color = look.link, style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
        Text("Tanulás alatt tedd le a telefont a kijelölt helyére. Ha kiveszed, jelez; ha végig a helyén marad, +25% bónusz jár.",
            color = look.muted, fontSize = 13.sp)
        if (place == null) {
            Text("Még nincs kijelölt hely.", color = look.warning, fontSize = 13.sp)
            FokuszAction("Hely kijelölése kamerával", Modifier.fillMaxWidth()) { setup = true }
        } else {
            Text("✓ Hely kijelölve" + if (place.cameraUsed) " (kamera + dőlésszög)" else " (csak dőlésszög)",
                color = look.success, fontSize = 13.sp)
            if (phase == 1) FokuszAction("Telefon leparkolása", Modifier.fillMaxWidth()) { parking = true }
            FokuszAction("Hely újrakijelölése", Modifier.fillMaxWidth(), primary = false) { setup = true }
            SettingSwitch("Parkolás a tanulás indításakor", "A tanulási blokk indításakor rögtön megnyílik a parkolás.", auto) {
                PhoneVaultStore.setAutoPark(ctx, it); auto = it
            }
            SettingSwitch("Riasztó hang", "Kivételkor hangjelzés is (különben csak rezgés).", sound) {
                PhoneVaultStore.setSound(ctx, it); sound = it
            }
            Text("Érzékenység", color = look.link, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (option in PhoneVaultStore.Sensitivity.entries) {
                    FilterChip(selected = sensitivity == option, onClick = { PhoneVaultStore.setSensitivity(ctx, option); sensitivity = option },
                        label = { Text(option.label) }, modifier = Modifier.weight(1f))
                }
            }
            Text("Leparkolt tanulások: ${PhoneVaultStore.sessions(ctx)} · hibátlan: ${PhoneVaultStore.perfectSessions(ctx)} · kivételek: ${PhoneVaultStore.totalPickups(ctx)}",
                color = look.muted, fontSize = 12.sp)
        }
    }
    if (setup) PlaceSetupDialog { setup = false; revision++ }
    if (parking && place != null) ParkingDialog(place) { parking = false; revision++ }
}

@Composable private fun PlaceSetupDialog(onDone: () -> Unit) {
    val ctx = LocalContext.current
    var allowed by remember { mutableStateOf(cameraAllowed(ctx)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }
    var countdown by remember { mutableIntStateOf(-1) }
    var message by remember { mutableStateOf("") }
    val previewView = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val probe = rememberPlaceProbe(withCamera = allowed, previewView = if (allowed) previewView else null)
    LaunchedEffect(countdown) {
        if (countdown > 0) { delay(1000L); countdown-- }
        else if (countdown == 0) {
            val signature = if (allowed) probe.signature else null
            PhoneVaultStore.savePlace(ctx, signature, probe.gravity)
            PhoneVaultStore.alarmVibrate(ctx)
            countdown = -1
            message = if (signature != null) "Rögzítve: a kamera képe és a dőlésszög." else "Rögzítve (csak dőlésszög, kamera nélkül)."
            delay(1500L)
            onDone()
        }
    }
    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color(0xff101214)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Hely kijelölése", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("1. Nyomd meg a gombot.\n2. 8 másodperced van letenni a telefont oda, ahol a tanulás alatt lesz (pl. képernyővel felfelé az asztal sarkára vagy egy polcra).\n3. A rezgés jelzi, hogy a hely rögzítve: a kamera azt jegyzi meg, amit onnan lát.",
                color = Color(0xffc8ccd0), fontSize = 14.sp)
            if (allowed) {
                AndroidView({ previewView }, Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)))
            } else {
                Text("Kamera-engedély nélkül csak a dőlésszöget jegyezzük meg (kevésbé pontos).", color = Color(0xffffcf91), fontSize = 13.sp)
            }
            if (countdown > 0) Text("Tedd le most! $countdown", color = Color(0xffd4f56a), fontSize = 40.sp,
                fontWeight = FontWeight.Black, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            if (message.isNotBlank()) Text(message, color = Color(0xffb4e3aa), fontSize = 16.sp)
            if (countdown < 0 && message.isBlank()) {
                FokuszAction("Hely rögzítése (8 mp múlva)", Modifier.fillMaxWidth()) { countdown = 8 }
            }
            FokuszAction("Mégse", Modifier.fillMaxWidth(), primary = false, onClick = onDone)
        }
    }
}

private enum class ParkState { PLACING, PARKED, ALARM, DONE }

@Composable private fun ParkingDialog(place: PhoneVaultStore.Place, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val allowed = remember { cameraAllowed(ctx) }
    val useCamera = allowed && place.cameraUsed
    val probe = rememberPlaceProbe(withCamera = useCamera)
    val sensitivity = remember { PhoneVaultStore.sensitivity(ctx) }
    val withSound = remember { PhoneVaultStore.sound(ctx) }
    var state by remember { mutableStateOf(ParkState.PLACING) }
    var match by remember { mutableStateOf(0f) }
    var secondsLeft by remember { mutableIntStateOf(FocusPrefs.focusTimer(ctx)?.secondsLeft ?: 0) }
    val sessionId = remember { FocusPrefs.focusSessionId(ctx) }
    var pickups by remember { mutableIntStateOf(PhoneVaultStore.pickups(ctx, sessionId)) }

    val pendingParked = remember { longArrayOf(0L) }
    DisposableEffect(Unit) {
        onDispose {
            if (pendingParked[0] > 0L) PhoneVaultStore.addParked(ctx, sessionId, pendingParked[0])
            pendingParked[0] = 0L
        }
    }
    val tone = remember { if (withSound) runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 85) }.getOrNull() else null }
    DisposableEffect(Unit) { onDispose { tone?.release() } }

    LaunchedEffect(Unit) {
        var inPlaceFor = 0L
        var outFor = 0L
        var lastTick = SystemClock.elapsedRealtime()
        var lastAlarm = 0L
        while (true) {
            delay(250L)
            val now = SystemClock.elapsedRealtime()
            val step = now - lastTick
            lastTick = now
            val timer = FocusPrefs.focusTimer(ctx)
            secondsLeft = timer?.secondsLeft ?: 0
            if (secondsLeft <= 0) {
                if (state == ParkState.PARKED) pendingParked[0] += step
                PhoneVaultStore.addParked(ctx, sessionId, pendingParked[0])
                pendingParked[0] = 0L
                state = ParkState.DONE
                tone?.stopTone()
                break
            }
            val angleOk = PhoneVaultStore.angle(probe.gravity, place.gravity) <= sensitivity.angle
            val live = probe.signature
            val cameraScore = if (useCamera && live != null) PhoneVaultStore.difference(live, place.signature) else 0.0
            val cameraOk = cameraScore <= sensitivity.camera
            match = (1.0 - cameraScore).coerceIn(0.0, 1.0).toFloat() * if (angleOk) 1f else .4f
            val inPlace = angleOk && cameraOk
            if (inPlace) { inPlaceFor += step; outFor = 0L } else { outFor += step; inPlaceFor = 0L }
            when (state) {
                ParkState.PLACING -> if (inPlaceFor >= 3000L) state = ParkState.PARKED
                ParkState.PARKED -> {
                    pendingParked[0] += step
                    if (pendingParked[0] >= 10_000L) {
                        PhoneVaultStore.addParked(ctx, sessionId, pendingParked[0])
                        pendingParked[0] = 0L
                    }
                    if (outFor >= 1500L) {
                        PhoneVaultStore.addPickup(ctx, sessionId)
                        pickups = PhoneVaultStore.pickups(ctx, sessionId)
                        state = ParkState.ALARM
                    }
                }
                ParkState.ALARM -> {
                    if (inPlaceFor >= 2000L) {
                        tone?.stopTone()
                        state = ParkState.PARKED
                    } else if (now - lastAlarm >= 1500L) {
                        lastAlarm = now
                        PhoneVaultStore.alarmVibrate(ctx)
                        tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 700)
                    }
                }
                ParkState.DONE -> Unit
            }
        }
    }

    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false,
        dismissOnClickOutside = false)) {
        // Képernyő ébren tartása és elsötétítése parkolás közben (a dialógus és az app ablakán is).
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        val windows = remember(dialogWindow) { listOfNotNull(dialogWindow, (ctx as? Activity)?.window) }
        DisposableEffect(windows) {
            windows.forEach { it.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            onDispose {
                windows.forEach { w ->
                    w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    w.attributes = w.attributes.apply { screenBrightness = -1f }
                }
            }
        }
        LaunchedEffect(state, windows) {
            windows.forEach { w -> w.attributes = w.attributes.apply { screenBrightness = if (state == ParkState.PARKED) .02f else -1f } }
        }
        val background = when (state) {
            ParkState.ALARM -> Color(0xff8f1d22)
            ParkState.PARKED -> Color.Black
            else -> Color(0xff101214)
        }
        Box(Modifier.fillMaxSize().background(background).padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (state) {
                    ParkState.PLACING -> {
                        Text("Tedd a telefont a kijelölt helyére", color = Color.White, fontSize = 22.sp,
                            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text("Ugyanúgy fektesd le, mint a hely kijelölésekor. 3 másodperc nyugalom után indul a parkolás.",
                            color = Color(0xffc8ccd0), textAlign = TextAlign.Center)
                        LinearProgressIndicator(progress = { match }, modifier = Modifier.fillMaxWidth(),
                            color = Color(0xffd4f56a), trackColor = Color(0xff333a40))
                        Text("Egyezés: ${(match * 100).toInt()}%", color = Color(0xffc8ccd0), fontSize = 13.sp)
                    }
                    ParkState.PARKED -> {
                        Text("📵", fontSize = 48.sp)
                        Text(clock(secondsLeft), color = Color(0xff6b7177), fontSize = 64.sp, fontWeight = FontWeight.Black)
                        Text("A telefon a helyén van. Tanulj nyugodtan!", color = Color(0xff6b7177), textAlign = TextAlign.Center)
                        if (pickups > 0) Text("Kivételek: $pickups", color = Color(0xff8a5a5a), fontSize = 13.sp)
                    }
                    ParkState.ALARM -> {
                        Text("🚨", fontSize = 56.sp)
                        Text("Tedd vissza a telefont!", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black,
                            textAlign = TextAlign.Center)
                        Text("Még ${clock(secondsLeft)} van hátra a tanulásból. A riasztás akkor áll le, ha a telefon visszakerül a helyére.",
                            color = Color(0xffffd9da), textAlign = TextAlign.Center)
                    }
                    ParkState.DONE -> {
                        Text("✓ Kész a tanulási blokk!", color = Color(0xffb4e3aa), fontSize = 28.sp, fontWeight = FontWeight.Black,
                            textAlign = TextAlign.Center)
                        Text(if (pickups == 0) "Egyszer sem vetted ki a telefont: a jutalom igénylésekor bónusz jár."
                            else "Kivételek: $pickups. Legközelebb menni fog!", color = Color(0xffc8ccd0), textAlign = TextAlign.Center)
                    }
                }
                FokuszAction(if (state == ParkState.DONE) "Bezárás" else "Parkolás befejezése", Modifier.fillMaxWidth(),
                    primary = state == ParkState.DONE) {
                    tone?.stopTone()
                            // Idő előtti befejezés kivételnek számít (a bónusz így elvész).
                    if (state == ParkState.PARKED) PhoneVaultStore.addPickup(ctx, sessionId)
                    onClose()
                }
            }
        }
    }
}
