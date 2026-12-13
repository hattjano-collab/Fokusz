package hu.fokusz

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color as ComposeColor
import kotlin.math.roundToInt

internal class NativeFokuszLook(context: Context) {
    private val look = FokuszLook.read(FocusPrefs.appearance(context)).also { CustomLook.ensure(context) }
    val background = look.background.toArgb()
    val surface = look.surface.toArgb()
    val foreground = look.foreground.toArgb()
    val muted = look.muted.toArgb()
    val accent = look.accent.toArgb()
    val onAccent = look.onAccent.toArgb()
    val outline = look.controlOutline.toArgb()
    val selected = look.selectedSurface.toArgb()
    val link = look.link.toArgb()
    private val progressShade = if (look.onAccent == ComposeColor.White) ComposeColor.Black else look.onAccent
    val progress = lerp(look.accent, progressShade, .18f).toArgb()
    val body = context.resources.getFont(R.font.manrope_medium)
    val heading: Typeface = when (look) {
        FokuszLook.NIGHT -> context.resources.getFont(R.font.barlow_condensed_bold)
        FokuszLook.SAGE -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
        FokuszLook.CUSTOM -> when (CustomLook.palette.font) {
            "condensed" -> context.resources.getFont(R.font.barlow_condensed_bold)
            "serif" -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
            "sans" -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            "mono" -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            else -> context.resources.getFont(R.font.bricolage_bold)
        }
        else -> context.resources.getFont(R.font.bricolage_bold)
    }

    fun rounded(view: View, base: Int, border: Int = outline) = GradientDrawable().apply {
        setColor(base)
        cornerRadius = view.dp(look.radius).toFloat()
        if (border != base) setStroke(view.dp(look.border), border)
    }

    fun ripple(view: View, base: Int, border: Int = outline, ink: Int = foreground) = RippleDrawable(
        ColorStateList.valueOf((ink and 0x00ffffff) or 0x24000000), rounded(view, base, border),
        rounded(view, Color.WHITE, Color.WHITE)
    )

    fun action(view: TextView, primary: Boolean = false) {
        val ink = if (primary) onAccent else foreground
        val fill = if (primary) accent else surface
        view.setTextColor(ink)
        view.setTypeface(body, Typeface.BOLD)
        view.textSize = 16f
        view.minHeight = view.dp(48)
        view.backgroundTintList = null
        view.background = ripple(view, fill, if (primary && !look.offset) fill else outline, ink)
        if (view is Button) {
            view.isAllCaps = false
            view.stateListAnimator = null
        }
    }
}

internal fun View.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
