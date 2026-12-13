package hu.fokusz

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Fájlválasztó, amely a Letöltések/Fokusz mappában nyílik meg, és bármilyen fájlt enged választani. */
private class OpenBackupDocument : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent {
        val intent = super.createIntent(context, input)
        if (Build.VERSION.SDK_INT >= 26) {
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload%2FFokusz"))
        }
        return intent
    }
}

@Composable
internal fun BackupPanel(onRestored: () -> Unit) {
    val context = LocalContext.current
    val look = FokuszAppearance.look
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<BackupStore.Snapshot?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var autoBackups by remember { mutableStateOf(emptyList<AutoBackup.Entry>()) }
    var autoEnabled by remember { mutableStateOf(AutoBackup.enabled(context)) }
    LaunchedEffect(revision) { autoBackups = withContext(Dispatchers.IO) { AutoBackup.list(context) } }

    fun load(uri: Uri) {
        busy = true
        scope.launch {
            try {
                pending = withContext(Dispatchers.IO) { BackupStore.read(context, uri) }
                message = ""
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IllegalArgumentException) {
                message = error.message.orEmpty().ifBlank { "A fájlt nem sikerült megnyitni." }
            } catch (error: SecurityException) {
                message = "Ehhez a fájlhoz a Fókusz nem fér hozzá. Válaszd ki a „Visszaállítás fájlból” gombbal."
            } catch (_: Exception) {
                message = "A fájlt nem sikerült megnyitni."
            } finally {
                busy = false
            }
        }
    }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { BackupStore.write(context, uri) }
                message = "A mentés elkészült."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IllegalArgumentException) {
                message = error.message.orEmpty().ifBlank { "A fájlt nem sikerült menteni." }
            } catch (_: Exception) {
                message = "A fájlt nem sikerült menteni."
            } finally {
                busy = false
            }
        }
    }
    val openDocument = rememberLauncherForActivityResult(OpenBackupDocument()) { uri -> if (uri != null) load(uri) }

    Text("A mentés minden Fókusz-adatot tartalmaz: beállítások, questek, XP, sorozat, statisztika, kivonat, feloldási előzmények, fókuszsávok, sakk, Duolingo, Xeropan, kvízek, feladványok, időbank és célperselyek. A csapattagság nem menthető (azt újra kell csatlakozni).",
        color = look.muted, fontSize = 13.sp)

    if (AutoBackup.supported()) {
        SettingSwitch("Napi automatikus mentés",
            "Naponta egyszer a Letöltések/Fokusz mappába (az utolsó 7 marad meg). Az app törlése után is megmarad.",
            autoEnabled) {
            AutoBackup.setEnabled(context, it)
            autoEnabled = it
        }
        FokuszAction("Mentés most a Letöltések/Fokusz mappába", Modifier.fillMaxWidth(), enabled = !busy) {
            busy = true
            scope.launch {
                val ok = withContext(Dispatchers.IO) { AutoBackup.run(context) }
                message = if (ok) "Mentve: Letöltések/Fokusz/Fokusz-automentes-${LocalDate.now()}.json" else "A mentés nem sikerült."
                busy = false
                revision++
            }
        }
    }
    FokuszAction("Mentés máshová (fájlválasztó)", Modifier.fillMaxWidth(), enabled = !busy, primary = false) {
        try {
            create.launch("Fokusz-mentes-${LocalDate.now()}.json")
        } catch (_: ActivityNotFoundException) {
            message = "A telefonon nem érhető el a rendszer fájlválasztója."
        }
    }
    FokuszAction("Visszaállítás fájlból", Modifier.fillMaxWidth(), enabled = !busy) {
        try {
            openDocument.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            message = "A telefonon nem érhető el a rendszer fájlválasztója."
        }
    }
    Text("Újratelepítés után: „Visszaállítás fájlból” → Letöltések → Fokusz → a legújabb fájl.",
        color = look.muted, fontSize = 12.sp)

    if (autoBackups.isNotEmpty()) {
        val format = remember { DateTimeFormatter.ofPattern("yyyy.MM.dd. HH:mm").withZone(ZoneId.systemDefault()) }
        Text("Talált mentések", color = look.link, fontWeight = FontWeight.Bold)
        for (entry in autoBackups.take(7)) {
            FokuszAction("${format.format(Instant.ofEpochMilli(entry.modified))} · ${entry.size / 1024} kB",
                Modifier.fillMaxWidth(), enabled = !busy, primary = false) { load(entry.uri) }
        }
    }
    if (busy) Text("Feldolgozás…", color = look.muted, fontSize = 12.sp)
    if (message.isNotBlank()) Text(message, color = look.foreground, fontSize = 13.sp)

    pending?.let { snapshot ->
        val fromToday = snapshot.wallet.wallet.day == LocalDate.now()
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Visszaállítod a mentést?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Beállítások: ${snapshot.settingsCount} elem")
                    val progress = snapshot.progress
                    if (progress != null) {
                        Text("Adatok: ${progress.fileCount} adatcsoport, ${progress.xp} XP, ${progress.dayCount} nap statisztikája")
                        Text("Új telepítésre minden visszaáll; ugyanerre a telepítésre csak a haladás és a statisztika.",
                            color = look.muted, fontSize = 12.sp)
                        Text("Időbank: ${duration(progress.bankSeconds.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())} (a mentés óta kivett idő levonódik)")
                    } else {
                        Text("Haladás és időbank: nincs a mentésben (régebbi verzióval készült).")
                    }
                    Text(if (fromToday && snapshot.walletValid) "Mai egyenleg: visszaáll, az azóta elköltött idő figyelembevételével."
                        else "Mai egyenleg: a mostani megmarad.")
                    if (snapshot.skipped.isNotEmpty()) {
                        Text("Nem visszaállítható részek (ezek helyben változatlanok maradnak): " +
                            snapshot.skipped.take(8).joinToString(", ") +
                            if (snapshot.skipped.size > 8) " és még ${snapshot.skipped.size - 8}" else "",
                            color = look.warning)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    busy = true
                    scope.launch {
                        try {
                            val result = withContext(Dispatchers.IO) { BackupStore.restore(context, snapshot) }
                            message = buildString {
                                append("A mentést visszaállítottuk.")
                                if (result.walletRestored) append(" A mai egyenleg is visszaállt.")
                                if (result.progressRestored) append(" Az XP, a sorozat és a statisztika is visszaállt.")
                                result.bankSeconds?.let {
                                    append(" Időbank: ${duration(it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())}.")
                                }
                                result.problems.forEach { append(" ").append(it) }
                            }
                            onRestored()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: IllegalArgumentException) {
                            message = error.message.orEmpty().ifBlank { "A mentést nem sikerült visszaállítani." }
                        } catch (_: Exception) {
                            message = "A mentést nem sikerült visszaállítani."
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("Visszaállítás") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Mégse") } }
        )
    }
}

/** Friss telepítés: a kezdőképernyőn felajánljuk a mentés visszaállítását. */
@Composable internal fun RestoreOfferCard(onOpenBackup: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("fokusz_options_v1", Context.MODE_PRIVATE) }
    var dismissed by remember { mutableStateOf(prefs.getBoolean("restore_offer_dismissed", false)) }
    val fresh = remember { ProgressStore.totalTasks(context) == 0 && ProgressStore.xp(context) == 0 }
    if (dismissed || !fresh) return
    FokuszCard(color = FokuszAppearance.look.hero) {
        Text("Újratelepítetted a Fókuszt?", color = FokuszAppearance.look.foreground, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text("Ha van mentésed (például a Letöltések/Fokusz mappában), most visszaállíthatod az XP-t, a sorozatot, az időbankot és a beállításokat.",
            color = FokuszAppearance.look.muted, fontSize = 13.sp)
        FokuszAction("Mentés visszaállítása", Modifier.fillMaxWidth(), onClick = onOpenBackup)
        FokuszAction("Nem, új kezdés", Modifier.fillMaxWidth(), primary = false) {
            prefs.edit().putBoolean("restore_offer_dismissed", true).apply()
            dismissed = true
        }
    }
}
