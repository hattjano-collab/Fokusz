package hu.fokusz

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A mindig használható (soha nem zárolt) appok szerkesztése. */
@Composable internal fun AlwaysUsablePanel() {
    val context = LocalContext.current
    val look = FokuszAppearance.look
    var revision by remember { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val removedGroups = remember(revision) { FocusPrefs.removedDefaultGroups(context) }
    val added = remember(revision) { FocusPrefs.addedUsable(context).map { SocialUnlockStore.app(context, it) }.sortedBy { it.name.lowercase() } }

    fun changed() {
        revision++
        FocusService.refreshUnlocks()
    }

    Text("Mindig használható appok", color = look.link, fontWeight = FontWeight.Bold)
    Text("Ezeket semmilyen szabály (feloldás, fókuszmód, quest) nem zárolja. A kezdőképernyő és maga a Fókusz is mindig elérhető.",
        color = look.muted, fontSize = 12.sp)
    for ((name, _) in FocusPrefs.alwaysUsable) {
        val fixed = name == FocusPrefs.FIXED_USABLE
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, color = look.foreground)
                if (fixed) Text("Mindig elérhető, hogy a védelmet le lehessen állítani.", color = look.muted, fontSize = 11.sp)
            }
            Switch(checked = name !in removedGroups, enabled = !fixed, onCheckedChange = {
                FocusPrefs.setDefaultGroup(context, name, it)
                changed()
            })
        }
    }
    for (app in added) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(app.name, Modifier.weight(1f), color = look.foreground)
            TextButton(onClick = {
                FocusPrefs.setAddedUsable(context, app.packageName, false)
                changed()
            }) { Text("Eltávolítás") }
        }
    }
    FokuszAction("App hozzáadása", Modifier.fillMaxWidth(), primary = false) { adding = true; note = "" }
    TextButton(onClick = { FocusPrefs.resetAlwaysUsable(context); changed() }) { Text("Alapértelmezett lista") }
    if (note.isNotBlank()) Text(note, color = look.warning, fontSize = 12.sp)

    if (adding) {
        var query by remember { mutableStateOf("") }
        val apps by produceState(emptyList<InstalledApp>(), context) {
            value = withContext(Dispatchers.IO) { installedScreenApps(context) }
        }
        AlertDialog(onDismissRequest = { adding = false }, title = { Text("Mindig használható app") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Keresés") })
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    val filtered = apps.filter { it.label.contains(query.trim(), true) || it.pkg.contains(query.trim(), true) }
                    if (apps.isEmpty()) Text("Alkalmazások betöltése…", color = look.muted)
                    for (app in filtered.take(80)) {
                        TextButton(onClick = {
                            if (SocialTeamRequests.guarded(context) && SocialUnlockStore.selected(context, app.pkg)) {
                                note = "${app.label} a csapatvédelem alatt feloldáshoz kötött. Előbb a feloldási kijelölést kell megszüntetni (csapatjóváhagyással)."
                            } else {
                                FocusPrefs.setAddedUsable(context, app.pkg, true)
                                changed()
                            }
                            adding = false
                        }, modifier = Modifier.fillMaxWidth()) { Text(app.label, Modifier.fillMaxWidth()) }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { adding = false }) { Text("Bezárás") } })
    }
}
