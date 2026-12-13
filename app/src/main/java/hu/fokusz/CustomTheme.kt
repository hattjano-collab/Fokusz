package hu.fokusz

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** A "Saját" dizájn beállításai; minden szín ebből számolódik. */
internal data class CustomPalette(
    val mode: Int = 0,             // 0 világos, 1 sötét, 2 AMOLED fekete
    val accentArgb: Int = 0xff8b5cf6.toInt(),
    val radius: Int = 18,
    val border: Int = 1,           // 0 nincs, 1 vékony, 2 vastag
    val offset: Boolean = false,   // retró eltolt árnyék
    val font: String = "bricolage",
    val meter: String = "ring",    // ring | bars
) {
    val dark: Boolean get() = mode != 0
    val accent: Color get() = Color(accentArgb)
    val foreground: Color get() = if (dark) Color(0xfff1f2ec) else Color(0xff1e2230)
    val background: Color get() = when (mode) {
        2 -> Color.Black
        1 -> lerp(Color(0xff14171a), accent, .05f)
        else -> lerp(Color(0xfffafaf7), accent, .04f)
    }
    val surface: Color get() = lerp(lerp(background, foreground, if (dark) .08f else .05f), accent, .04f)
    val muted: Color get() = lerp(foreground, background, .38f)
    val onAccent: Color get() = if (accent.luminance() > .42f) Color(0xff15171c) else Color.White
    val outline: Color get() = if (offset) foreground else lerp(background, foreground, if (dark) .28f else .18f)
    val hero: Color get() = lerp(surface, accent, if (dark) .20f else .26f)
    /** Szövegként is jól olvasható kiemelőszín (WCAG 3:1 kontraszt a háttéren). */
    val link: Color get() = if (contrast(accent, background) >= 3.0) accent else lerp(accent, foreground, .55f)
    val borderWidth: Int get() = if (offset) 2 else border

    fun encode(): String = listOf("v1", mode, Integer.toHexString(accentArgb), radius, border,
        if (offset) 1 else 0, font, meter).joinToString(";")

    companion object {
        val fonts = listOf("bricolage" to "Bricolage", "condensed" to "Keskeny", "serif" to "Talpas",
            "sans" to "Egyszerű", "mono" to "Írógép")
        val swatches = listOf(0xff8b5cf6, 0xff326fe8, 0xff38bdf8, 0xff14b8a6, 0xff52765c, 0xff6ee7b7,
            0xffd8f465, 0xfffdc86d, 0xfff59e0b, 0xfff2785c, 0xffef4444, 0xffe8559a).map { it.toInt() }
        val pattern = Regex("v1;[0-2];[0-9a-f]{1,8};[0-9]{1,2};[0-2];[01];[a-z]{3,12};[a-z]{3,8}")

        fun decode(text: String?): CustomPalette {
            if (text == null || !pattern.matches(text)) return CustomPalette()
            val p = text.split(";")
            return runCatching {
                CustomPalette(p[1].toInt(), java.lang.Long.parseLong(p[2], 16).toInt(), p[3].toInt().coerceIn(0, 32),
                    p[4].toInt(), p[5] == "1", p[6].takeIf { name -> fonts.any { it.first == name } } ?: "bricolage",
                    if (p[7] == "bars") "bars" else "ring")
            }.getOrDefault(CustomPalette())
        }

        fun contrast(a: Color, b: Color): Double {
            val la = a.luminance() + 0.05
            val lb = b.luminance() + 0.05
            return if (la > lb) la / lb else lb / la
        }
    }
}

internal object CustomLook {
    var palette by mutableStateOf(CustomPalette())
        private set
    @Volatile private var loaded = false

    private fun prefs(c: Context) = c.getSharedPreferences("fokusz_options_v1", Context.MODE_PRIVATE)

    fun ensure(c: Context) { if (!loaded) load(c) }

    fun load(c: Context) {
        palette = CustomPalette.decode(prefs(c).getString("custom_theme", null))
        loaded = true
    }

    fun save(c: Context, next: CustomPalette) {
        prefs(c).edit().putString("custom_theme", next.encode()).apply()
        palette = next
        loaded = true
    }
}

/** A "Saját" dizájn szerkesztője: minden változás azonnal látszik az egész appban. */
@Composable internal fun CustomThemeEditor() {
    val ctx = LocalContext.current
    val look = FokuszAppearance.look
    val p = CustomLook.palette
    fun update(next: CustomPalette) {
        CustomLook.save(ctx, next)
        if (FokuszAppearance.look != FokuszLook.CUSTOM) FokuszAppearance.choose(ctx, FokuszLook.CUSTOM)
    }
    FokuszCard {
        Text("Saját dizájn", color = look.foreground, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text("Bármelyik beállítás módosítása a „Saját” dizájnt kapcsolja be.", color = look.muted, fontSize = 12.sp)

        Text("Alap", color = look.link, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((value, label) in listOf(0 to "Világos", 1 to "Sötét", 2 to "AMOLED")) {
                FilterChip(selected = p.mode == value, onClick = { update(p.copy(mode = value)) },
                    label = { Text(label) }, modifier = Modifier.weight(1f))
            }
        }

        Text("Kiemelő szín", color = look.link, fontWeight = FontWeight.Bold)
        for (row in CustomPalette.swatches.chunked(6)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (argb in row) {
                    val selected = p.accentArgb == argb
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Color(argb))
                        .border(if (selected) 3.dp else 1.dp, if (selected) look.foreground else look.outline, CircleShape)
                        .clickable(role = Role.RadioButton) { update(p.copy(accentArgb = argb)) }
                        .semantics { contentDescription = "Szín #" + Integer.toHexString(argb).takeLast(6) },
                        contentAlignment = Alignment.Center) {
                        if (selected) Text("✓", color = if (Color(argb).luminance() > .42f) Color.Black else Color.White,
                            fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(p.accentArgb, it) }
        Text("Egyedi árnyalat", color = look.muted, fontSize = 12.sp)
        Slider(value = hsv[0], valueRange = 0f..359f, onValueChange = { hue ->
            update(p.copy(accentArgb = Color.hsv(hue, .62f, .92f).toArgb()))
        })

        Text("Lekerekítés: ${p.radius} dp", color = look.link, fontWeight = FontWeight.Bold)
        Slider(value = p.radius.toFloat(), valueRange = 0f..32f, steps = 15,
            onValueChange = { update(p.copy(radius = (it / 2).roundToInt() * 2)) })

        Text("Keret", color = look.link, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((value, label) in listOf(0 to "Nincs", 1 to "Vékony", 2 to "Vastag")) {
                FilterChip(selected = p.border == value && !p.offset, onClick = { update(p.copy(border = value, offset = false)) },
                    label = { Text(label) }, modifier = Modifier.weight(1f))
            }
        }
        SettingSwitch("Retró árnyék", "Eltolt, rajzolt hatású árnyék a kártyák alatt.", p.offset) { update(p.copy(offset = it)) }

        Text("Címbetű", color = look.link, fontWeight = FontWeight.Bold)
        for (row in CustomPalette.fonts.chunked(3)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((value, label) in row) {
                    FilterChip(selected = p.font == value, onClick = { update(p.copy(font = value)) },
                        label = { Text(label) }, modifier = Modifier.weight(1f))
                }
            }
        }

        Text("Időkijelző", color = look.link, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((value, label) in listOf("ring" to "Gyűrű", "bars" to "Sávok")) {
                FilterChip(selected = p.meter == value, onClick = { update(p.copy(meter = value)) },
                    label = { Text(label) }, modifier = Modifier.weight(1f))
            }
        }
        FokuszAction("Saját dizájn alaphelyzetbe", Modifier.fillMaxWidth(), primary = false) { update(CustomPalette()) }
    }
}
