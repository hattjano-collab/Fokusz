package hu.fokusz

import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** PIN bekérése (Széf és a Fókusz zárolása). */
@Composable internal fun PinGate(title: String, subtitle: String, onUnlocked: () -> Unit, onForgot: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var lockout by remember { mutableIntStateOf(VaultStore.lockoutSeconds(ctx)) }
    var confirmForgot by remember { mutableStateOf(false) }
    LaunchedEffect(lockout) {
        while (lockout > 0) { delay(1000L); lockout = VaultStore.lockoutSeconds(ctx) }
    }
    fun submit() {
        when (val result = VaultStore.checkPin(ctx, pin)) {
            PinCheck.Ok -> { pin = ""; message = ""; onUnlocked() }
            is PinCheck.Wrong -> { pin = ""; message = "Hibás PIN. Még ${result.attemptsLeft} próbálkozás." }
            is PinCheck.LockedOut -> { pin = ""; lockout = result.seconds; message = "" }
        }
    }
    FokuszCard(color = look.hero) {
        Text("🔒 $title", color = look.foreground, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text(subtitle, color = look.muted, fontSize = 13.sp)
        OutlinedTextField(pin, { if (it.length <= 8 && it.all(Char::isDigit)) pin = it }, Modifier.fillMaxWidth(),
            label = { Text("PIN-kód") }, singleLine = true, enabled = lockout == 0,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        FokuszAction(if (lockout > 0) "Várj még $lockout mp-et" else "Feloldás", Modifier.fillMaxWidth(),
            enabled = lockout == 0 && pin.length >= 4) { submit() }
        if (message.isNotBlank()) Text(message, color = look.warning)
        if (onForgot != null) TextButton(onClick = { confirmForgot = true }) { Text("Elfelejtettem a PIN-t") }
    }
    if (confirmForgot && onForgot != null) AlertDialog(onDismissRequest = { confirmForgot = false },
        title = { Text("Széf törlése?") },
        text = { Text("A PIN nem állítható vissza. A folytatáshoz a Széf teljes tartalma (jegyzetek, fotók) és a zárolások véglegesen törlődnek. A Fókusz többi adata megmarad.") },
        confirmButton = { TextButton(onClick = { VaultStore.wipe(ctx); confirmForgot = false; onForgot() }) { Text("Törlés és feloldás") } },
        dismissButton = { TextButton(onClick = { confirmForgot = false }) { Text("Mégse") } })
}

private enum class VaultTab(val label: String) { NOTES("Jegyzetek"), PHOTOS("Fotók"), APPS("Appzár"), SETTINGS("Beállítás") }

@Composable internal fun VaultPanel() {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    var revision by remember { mutableIntStateOf(0) }
    var unlocked by remember { mutableStateOf(VaultSession.vaultOpen()) }
    val enabled = remember(revision) { VaultStore.enabled(ctx) }
    DisposableEffect(Unit) { onDispose { VaultSession.lock() } }
    LaunchedEffect(unlocked) {
        while (unlocked) {
            delay(5_000L)
            if (!VaultSession.vaultOpen()) unlocked = false
        }
    }

    FokuszHeading("Privát széf", "Opcionális")
    if (!enabled) {
        VaultSetup { revision++; VaultSession.unlockVault(); unlocked = true }
        return
    }
    if (!unlocked) {
        PinGate("Széf zárolva", "Add meg a PIN-kódot a jegyzetekhez, fotókhoz és az appzár beállításaihoz.",
            onUnlocked = { VaultSession.unlockVault(); unlocked = true },
            onForgot = { revision++ })
        return
    }
    var tab by rememberSaveable { mutableStateOf(VaultTab.NOTES) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (option in VaultTab.entries) {
            FilterChip(selected = tab == option, onClick = { tab = option; VaultSession.touch() },
                label = { Text(option.label, fontSize = 12.sp) }, modifier = Modifier.weight(1f))
        }
    }
    when (tab) {
        VaultTab.NOTES -> VaultNotes()
        VaultTab.PHOTOS -> VaultPhotos()
        VaultTab.APPS -> VaultAppLock()
        VaultTab.SETTINGS -> VaultSettings(onLocked = { unlocked = false }, onWiped = { revision++; unlocked = false })
    }
    Text("Automatikusan zárolódik, ha elhagyod ezt az oldalt, vagy 3 percig nem használod.",
        color = look.muted, fontSize = 11.sp)
}

@Composable private fun VaultSetup(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    FokuszCard {
        Text("Mit tud a Széf?", color = look.link, fontWeight = FontWeight.Bold)
        Text("• Titkosított jegyzetek és fotók, PIN-kóddal védve\n• Appzár: a kiválasztott appok (pl. Galéria, Messenger) csak PIN-nel nyílnak meg\n• A Fókusz is zárolható PIN-nel",
            color = look.foreground, fontSize = 14.sp)
        Text("Fontos: a Széf tartalma biztonsági okból nem kerül a mentésbe. Ha törlöd az appot, vagy elfelejted a PIN-t, a tartalma végleg elvész. Az appzár csak bekapcsolt háttérvédelem mellett működik.",
            color = look.warning, fontSize = 12.sp)
        OutlinedTextField(pin, { if (it.length <= 8 && it.all(Char::isDigit)) pin = it }, Modifier.fillMaxWidth(),
            label = { Text("Új PIN (4–8 számjegy)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        OutlinedTextField(again, { if (it.length <= 8 && it.all(Char::isDigit)) again = it }, Modifier.fillMaxWidth(),
            label = { Text("PIN még egyszer") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        FokuszAction("Széf bekapcsolása", Modifier.fillMaxWidth(), enabled = VaultStore.validPin(pin) && pin == again) {
            message = if (VaultStore.setupPin(ctx, pin)) "" else "A PIN-t nem sikerült menteni."
            if (message.isEmpty()) onDone()
        }
        if (pin.isNotEmpty() && again.isNotEmpty() && pin != again) Text("A két PIN nem egyezik.", color = look.warning, fontSize = 12.sp)
        if (message.isNotBlank()) Text(message, color = look.warning)
    }
}

@Composable private fun VaultNotes() {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    var revision by remember { mutableIntStateOf(0) }
    val notes by produceState(emptyList<VaultNote>(), revision) { value = withContext(Dispatchers.IO) { VaultStore.notes(ctx) } }
    var editing by remember { mutableStateOf<VaultNote?>(null) }
    var creating by remember { mutableStateOf(false) }
    val format = remember { DateTimeFormatter.ofPattern("yyyy.MM.dd. HH:mm").withZone(ZoneId.systemDefault()) }
    FokuszAction("+ Új jegyzet", Modifier.fillMaxWidth()) { creating = true; VaultSession.touch() }
    if (notes.isEmpty()) Text("Még nincs jegyzet.", color = look.muted)
    for (note in notes) {
        FokuszCard(Modifier.clickable { editing = note; VaultSession.touch() }) {
            Text(note.title.ifBlank { "Névtelen jegyzet" }, color = look.foreground, fontWeight = FontWeight.Bold)
            Text(note.body.lineSequence().firstOrNull().orEmpty().take(80), color = look.muted, fontSize = 13.sp)
            Text(format.format(Instant.ofEpochMilli(note.updated)), color = look.muted, fontSize = 11.sp)
        }
    }
    if (creating || editing != null) {
        val original = editing
        var title by remember(original) { mutableStateOf(original?.title.orEmpty()) }
        var body by remember(original) { mutableStateOf(original?.body.orEmpty()) }
        AlertDialog(onDismissRequest = { creating = false; editing = null },
            title = { Text(if (original == null) "Új jegyzet" else "Jegyzet") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("Cím") }, singleLine = true)
                    OutlinedTextField(body, { body = it.take(20_000) }, Modifier.fillMaxWidth().heightIn(min = 160.dp),
                        label = { Text("Szöveg") })
                }
            },
            confirmButton = {
                TextButton(enabled = title.isNotBlank() || body.isNotBlank(), onClick = {
                    VaultStore.saveNote(ctx, original?.id, title, body)
                    creating = false; editing = null; revision++; VaultSession.touch()
                }) { Text("Mentés") }
            },
            dismissButton = {
                Row {
                    if (original != null) TextButton(onClick = {
                        VaultStore.deleteNote(ctx, original.id); editing = null; revision++
                    }) { Text("Törlés", color = look.danger) }
                    TextButton(onClick = { creating = false; editing = null }) { Text("Mégse") }
                }
            })
    }
}

@Composable private fun VaultPhotos() {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    val scope = rememberCoroutineScope()
    var revision by remember { mutableIntStateOf(0) }
    val photos by produceState(emptyList<VaultPhoto>(), revision) { value = withContext(Dispatchers.IO) { VaultStore.photos(ctx) } }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var originals by remember { mutableStateOf(emptyList<Uri>()) }
    var viewing by remember { mutableStateOf<VaultPhoto?>(null) }
    var shown by remember { mutableIntStateOf(30) }

    val deleteOriginals = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        message = if (result.resultCode == android.app.Activity.RESULT_OK) "Az eredeti képek törölve a Galériából." else "Az eredeti képek megmaradtak."
        originals = emptyList()
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy = true
        VaultSession.touch()
        scope.launch {
            val imported = withContext(Dispatchers.IO) {
                uris.filter { uri -> VaultSession.touch(); VaultStore.importPhoto(ctx, uri) != null }
            }
            val media = if (Build.VERSION.SDK_INT >= 30) imported.mapNotNull { uri ->
                runCatching { MediaStore.getMediaUri(ctx, uri) }.getOrNull()
            } else emptyList()
            originals = media
            message = "${imported.size}/${uris.size} kép a széfbe került." +
                if (imported.size < uris.size) " A többi túl nagy vagy nem kép." else ""
            busy = false
            revision++
        }
    }

    Text("A képek titkosítva kerülnek a széfbe. Az eredetit utána törölheted a Galériából.", color = look.muted, fontSize = 13.sp)
    FokuszAction(if (busy) "Feldolgozás…" else "+ Képek hozzáadása", Modifier.fillMaxWidth(), enabled = !busy) {
        runCatching { pick.launch(arrayOf("image/*")) }
    }
    if (originals.isNotEmpty() && Build.VERSION.SDK_INT >= 30) {
        FokuszAction("Eredetik törlése a Galériából (${originals.size})", Modifier.fillMaxWidth(), primary = false) {
            runCatching {
                val sender = MediaStore.createDeleteRequest(ctx.contentResolver, originals).intentSender
                deleteOriginals.launch(IntentSenderRequest.Builder(sender).build())
            }.onFailure { message = "Az eredetiket most nem sikerült törölni; töröld őket a Galériából." }
        }
    }
    if (message.isNotBlank()) Text(message, color = look.foreground, fontSize = 13.sp)
    if (photos.isEmpty()) Text("Még nincs kép a széfben.", color = look.muted)
    for (row in photos.take(shown).chunked(3)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (photo in row) {
                val thumb by produceState<android.graphics.Bitmap?>(null, photo.id) {
                    value = withContext(Dispatchers.IO) { VaultStore.thumbnail(ctx, photo.id) }
                }
                Box(Modifier.weight(1f).aspectRatio(1f).clip(look.shape).clickable { viewing = photo; VaultSession.touch() },
                    contentAlignment = Alignment.Center) {
                    val image = thumb
                    if (image != null) Image(image.asImageBitmap(), photo.name, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f))
                    else Text("…", color = look.muted)
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    if (photos.size > shown) TextButton(onClick = { shown += 30 }) { Text("További képek") }

    viewing?.let { photo ->
        val full by produceState<android.graphics.Bitmap?>(null, photo.id) {
            value = withContext(Dispatchers.IO) { VaultStore.image(ctx, photo.id, 1600) }
        }
        AlertDialog(onDismissRequest = { viewing = null }, title = { Text(photo.name, maxLines = 1) },
            text = {
                val image = full
                if (image != null) Image(image.asImageBitmap(), photo.name, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit)
                else Text("Betöltés…")
            },
            confirmButton = {
                TextButton(onClick = {
                    message = if (VaultStore.exportPhoto(ctx, photo)) "Visszaírva a Galériába (Képek/Fokusz)." else "Nem sikerült visszaírni."
                    viewing = null
                }) { Text("Galériába") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { VaultStore.deletePhoto(ctx, photo.id); viewing = null; revision++ }) {
                        Text("Törlés", color = look.danger)
                    }
                    TextButton(onClick = { viewing = null }) { Text("Bezárás") }
                }
            })
    }
}

@Composable private fun VaultAppLock() {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    var revision by remember { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var lockFokusz by remember { mutableStateOf(VaultStore.lockFokusz(ctx)) }
    val locked = remember(revision) { VaultStore.lockedApps(ctx).map { SocialUnlockStore.app(ctx, it) }.sortedBy { it.name.lowercase() } }
    FokuszCard {
        SettingSwitch("A Fókusz zárolása PIN-nel", "Megnyitáskor (és 1 perc háttérben töltött idő után) PIN-t kér.", lockFokusz) {
            VaultStore.setLockFokusz(ctx, it)
            lockFokusz = it
            VaultSession.fokuszUnlocked = true
        }
    }
    FokuszCard {
        Text("Zárolt appok", color = look.link, fontWeight = FontWeight.Bold)
        Text("Megnyitáskor a Fókusz PIN-t kér, amíg az app használatban van. Bekapcsolt háttérvédelem kell hozzá.",
            color = look.muted, fontSize = 12.sp)
        if (locked.isEmpty()) Text("Még nincs zárolt app.", color = look.muted)
        for (app in locked) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(app.name, Modifier.weight(1f), color = look.foreground)
                TextButton(onClick = { VaultStore.setAppLocked(ctx, app.packageName, false); revision++; FocusService.refreshUnlocks() }) {
                    Text("Feloldás")
                }
            }
        }
        FokuszAction("+ App zárolása", Modifier.fillMaxWidth(), primary = false) { adding = true; VaultSession.touch() }
    }
    if (adding) {
        var query by remember { mutableStateOf("") }
        val apps by produceState(emptyList<InstalledApp>(), ctx) {
            value = withContext(Dispatchers.IO) {
                val manager = ctx.packageManager
                val launcher = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER)
                manager.queryIntentActivities(launcher, 0).mapNotNull { resolved ->
                    val pkg = resolved.activityInfo?.packageName ?: return@mapNotNull null
                    InstalledApp(pkg, resolved.loadLabel(manager).toString())
                }.distinctBy { it.pkg }.filter { VaultStore.lockable(ctx, it.pkg) }.sortedBy { it.label.lowercase() }
            }
        }
        AlertDialog(onDismissRequest = { adding = false }, title = { Text("Melyik appot zárolod?") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Keresés") })
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    if (apps.isEmpty()) Text("Alkalmazások betöltése…", color = look.muted)
                    for (app in apps.filter { it.label.contains(query.trim(), true) }.take(80)) {
                        TextButton(onClick = {
                            VaultStore.setAppLocked(ctx, app.pkg, true); revision++; adding = false
                            FocusService.refreshUnlocks()
                        }, modifier = Modifier.fillMaxWidth()) { Text(app.label, Modifier.fillMaxWidth()) }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { adding = false }) { Text("Bezárás") } })
    }
}

@Composable private fun VaultSettings(onLocked: () -> Unit, onWiped: () -> Unit) {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    var old by remember { mutableStateOf("") }
    var fresh by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var confirmWipe by remember { mutableStateOf(false) }
    FokuszAction("🔒 Zárolás most", Modifier.fillMaxWidth()) { VaultSession.lock(); onLocked() }
    FokuszCard {
        Text("PIN módosítása", color = look.link, fontWeight = FontWeight.Bold)
        OutlinedTextField(old, { if (it.length <= 8 && it.all(Char::isDigit)) old = it }, Modifier.fillMaxWidth(),
            label = { Text("Jelenlegi PIN") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        OutlinedTextField(fresh, { if (it.length <= 8 && it.all(Char::isDigit)) fresh = it }, Modifier.fillMaxWidth(),
            label = { Text("Új PIN (4–8 számjegy)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        FokuszAction("PIN mentése", Modifier.fillMaxWidth(), primary = false, enabled = old.length >= 4 && VaultStore.validPin(fresh)) {
            message = when (val result = VaultStore.checkPin(ctx, old)) {
                PinCheck.Ok -> if (VaultStore.setupPin(ctx, fresh)) "Az új PIN mentve." else "Nem sikerült menteni."
                is PinCheck.Wrong -> "Hibás jelenlegi PIN (még ${result.attemptsLeft} próbálkozás)."
                is PinCheck.LockedOut -> "Túl sok hibás próbálkozás. Várj ${result.seconds} mp-et."
            }
            old = ""; fresh = ""
        }
        if (message.isNotBlank()) Text(message, color = look.foreground, fontSize = 13.sp)
    }
    FokuszAction("Széf kikapcsolása és törlése", Modifier.fillMaxWidth(), primary = false) { confirmWipe = true }
    if (confirmWipe) AlertDialog(onDismissRequest = { confirmWipe = false }, title = { Text("Biztosan törlöd a Széfet?") },
        text = { Text("Minden jegyzet, fotó és appzár véglegesen törlődik. Ez nem vonható vissza.") },
        confirmButton = { TextButton(onClick = { VaultStore.wipe(ctx); confirmWipe = false; onWiped() }) { Text("Törlés", color = look.danger) } },
        dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Mégse") } })
}
