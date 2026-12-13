package hu.fokusz

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Összecsukható beállításcsoport: a fejlécre koppintva nyílik és záródik. */
@Composable internal fun SettingsSection(
    title: String,
    summary: String,
    icon: String = "",
    startOpen: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable(title) { mutableStateOf(startOpen) }
    val look = FokuszAppearance.look
    val scroll = LocalPageScroll.current
    var top by remember { mutableStateOf(0f) }
    val requested = AppNav.pendingSection
    LaunchedEffect(requested) {
        if (requested == title) {
            expanded = true
            AppNav.pendingSection = null
            delay(150L)
            scroll?.let { it.animateScrollTo((it.value + top - 120f).toInt().coerceAtLeast(0)) }
        }
    }
    Column(Modifier.onGloballyPositioned { top = it.positionInRoot().y },
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val header = Modifier.clickable(onClickLabel = if (expanded) "Összecsukás" else "Kinyitás",
            role = Role.Button, onClick = { expanded = !expanded })
        FokuszCard(header, color = if (expanded) look.hero else look.surface) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon.isNotEmpty()) Text(icon, fontSize = 24.sp, modifier = Modifier.padding(end = 12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, color = look.foreground, style = MaterialTheme.typography.titleLarge)
                    Text(summary, color = look.muted, fontSize = 13.sp)
                }
                Text(if (expanded) "−" else "+", color = look.link, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (expanded) content()
    }
}

/** Egy kapcsoló magyarázó szöveggel; a változás azonnal mentődik. */
@Composable internal fun SettingSwitch(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val look = FokuszAppearance.look
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = look.foreground, fontWeight = FontWeight.SemiBold)
            if (detail.isNotBlank()) Text(detail, color = look.muted, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** A háttérvédelem állapota és engedélyei: egyetlen közös kártya a Képernyőidő fülön és a Beállításokban. */
@Composable internal fun ProtectionCard() {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    var running by remember { mutableStateOf(FocusService.isRunning) }
    var usageOk by remember { mutableStateOf(UsageGuard.allowed(ctx)) }
    var overlayOk by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(ctx) {
        while (true) {
            running = FocusService.isRunning
            usageOk = UsageGuard.allowed(ctx)
            overlayOk = Settings.canDrawOverlays(ctx)
            delay(1000L)
        }
    }
    val active = running && usageOk && overlayOk
    FokuszCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("VÉDELEM ÁLLAPOTA", color = look.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(if (active) "● AKTÍV" else "● NEM AKTÍV", color = if (active) look.link else look.warning,
                fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text("A Fókusz az előtérben – lebegő vagy osztott ablakban is – látható appok idejét figyeli, és szükség esetén takaróképernyővel korlátozza őket.",
            color = look.muted, fontSize = 13.sp)
        if (!usageOk) {
            Text("1. Hiányzik a használati adatokhoz való hozzáférés.", color = look.warning, fontSize = 12.sp)
            FokuszAction("Használati adatok engedélyezése", Modifier.fillMaxWidth()) {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            }
        }
        if (!usageOk || !overlayOk) {
            Text("Ha a kapcsoló szürke és „Korlátozott beállítás” felirat van alatta: koppints rá egyszer, majd itt nyisd meg az alkalmazásinfót → jobb felső ⋮ → „Korlátozott beállítások engedélyezése”. Utána a kapcsoló bekapcsolható.",
                color = look.muted, fontSize = 12.sp)
            FokuszAction("Alkalmazásinfó megnyitása", Modifier.fillMaxWidth(), primary = false) {
                runCatching {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
        if (!overlayOk) {
            Text("2. Hiányzik a megjelenítés más alkalmazások felett.", color = look.warning, fontSize = 12.sp)
            FokuszAction("Megjelenítés engedélyezése", Modifier.fillMaxWidth()) {
                runCatching {
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName)))
                }
            }
        }
        if (usageOk && overlayOk) {
            if (running) {
                FokuszAction("Védelem leállítása", Modifier.fillMaxWidth(), primary = false) {
                    ctx.stopService(Intent(ctx, FocusService::class.java))
                    running = false
                }
            } else {
                FokuszAction("Védelem elindítása", Modifier.fillMaxWidth()) {
                    error = try {
                        ctx.startForegroundService(Intent(ctx, FocusService::class.java))
                        running = true
                        ""
                    } catch (e: Exception) {
                        "Nem sikerült elindítani a védelmet: " + (e.message ?: "ismeretlen hiba")
                    }
                }
            }
        }
        if (error.isNotBlank()) Text(error, color = look.warning, fontSize = 12.sp)
    }
}

/** Az előtérfigyelés belső állapota: segít kideríteni, ha egy telefonon nem számol jól. */
@Composable internal fun ForegroundDiagnosticsPanel() {
    val look = FokuszAppearance.look
    var shown by rememberSaveable { mutableStateOf(false) }
    var snapshot by remember { mutableStateOf(FocusService.diagnostics) }
    LaunchedEffect(shown) {
        while (shown) {
            snapshot = FocusService.diagnostics
            delay(1000L)
        }
    }
    FokuszAction(if (shown) "Diagnosztika elrejtése" else "Előtérfigyelés diagnosztikája", Modifier.fillMaxWidth(),
        primary = false) { shown = !shown }
    if (!shown) return
    val current = snapshot
    if (current == null) {
        Text("A háttérvédelem most nem fut, ezért nincs mit megjeleníteni.", color = look.muted, fontSize = 13.sp)
        return
    }
    Text("Legfelső app: " + current.top.ifBlank { "–" }, color = look.foreground, fontSize = 13.sp)
    Text("Figyelt app: " + current.monitored.ifBlank { "–" } + if (current.floating) " (lebegő/osztott ablak)" else "",
        color = look.foreground, fontSize = 13.sp)
    Text("Látható appok: " + current.visible.joinToString(", ").ifBlank { "–" }, color = look.muted, fontSize = 12.sp)
    Text("Legutóbbi események", color = look.link, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    for (line in current.events.take(15)) Text(line, color = look.muted, fontSize = 11.sp)
    Text("Ha egy app látszik, de itt nem szerepel, készíts képernyőképet erről a listáról a hibajelentéshez.",
        color = look.muted, fontSize = 11.sp)
}

/** Címmel ellátott kártya (korábban a naptárpanelben volt definiálva). */
@Composable fun FeatureBox(title: String, content: @Composable ColumnScope.() -> Unit) {
    FokuszCard {
        Text(title, color = FokuszAppearance.look.link, style = MaterialTheme.typography.titleLarge)
        content()
    }
}

/** Beállításcsoportok közötti fejléc. */
@Composable internal fun SettingsGroup(title: String) {
    val look = FokuszAppearance.look
    Text(title.uppercase(java.util.Locale.forLanguageTag("hu")), color = look.link, fontSize = 12.sp,
        fontWeight = FontWeight.Black, letterSpacing = 1.2.sp, modifier = Modifier.padding(top = 10.dp))
}

/** Gyors áttekintés a Beállítások tetején: mi a helyzet, és egy koppintással odaugrik. */
@Composable internal fun SettingsOverview() {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    val protectedNow = FocusService.isRunning && UsageGuard.allowed(ctx) && Settings.canDrawOverlays(ctx)
    val backupDay = AutoBackup.lastDay(ctx)
    FokuszCard(color = look.hero) {
        Text("Áttekintés", color = look.foreground, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        OverviewRow(if (protectedNow) "🛡️ Védelem aktív" else "⚠️ Védelem kikapcsolva", "Védelem és engedélyek",
            if (protectedNow) look.foreground else look.warning)
        OverviewRow("💾 Utolsó automatikus mentés: " + (backupDay ?: "még nincs"), "Mentés és adatvédelem", look.foreground)
        OverviewRow("🎨 Dizájn: " + FokuszAppearance.look.label, "Megjelenés", look.foreground)
        OverviewRow("🔐 Privát széf: " + if (FocusPrefs.vaultFeature(ctx)) "bekapcsolva" else "kikapcsolva", "Privát széf", look.foreground)
    }
}

@Composable private fun OverviewRow(text: String, section: String, color: androidx.compose.ui.graphics.Color) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { AppNav.pendingSection = section }
        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), color = color, fontSize = 14.sp)
        Text("›", color = FokuszAppearance.look.link, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}
