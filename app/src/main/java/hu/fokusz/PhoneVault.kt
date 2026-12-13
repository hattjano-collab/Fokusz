package hu.fokusz

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Base64
import java.nio.ByteBuffer
import kotlin.math.acos
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Telefonszéf: tanulás közben a telefon egy kijelölt helyen pihen. A helyet a kamera
 * (amit onnan lát, pl. a plafont) és a dőlésszög jegyzi meg. Ha a telefont kiveszik,
 * hang és rezgés jelez; ha egyszer sem vették ki, bónusz jár.
 */
internal object PhoneVaultStore {
    private const val PREFS = "fokusz_phone_vault_v1"
    const val COLS = 32
    const val ROWS = 24

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    data class Place(val signature: IntArray, val gravity: FloatArray, val cameraUsed: Boolean)

    enum class Sensitivity(val label: String, val camera: Double, val angle: Double) {
        LOW("Enyhe", .50, 35.0), MEDIUM("Közepes", .35, 25.0), HIGH("Szigorú", .22, 15.0)
    }

    fun place(c: Context): Place? {
        val p = prefs(c)
        val gravity = p.getString("gravity", null)?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 3 }
            ?: return null
        val raw = p.getString("signature", null)?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() }
        val signature = raw?.takeIf { it.size == COLS * ROWS }?.map { it.toInt() and 0xff }?.toIntArray() ?: IntArray(0)
        return Place(signature, gravity.toFloatArray(), signature.isNotEmpty())
    }

    fun savePlace(c: Context, signature: IntArray?, gravity: FloatArray) {
        val editor = prefs(c).edit().putString("gravity", gravity.joinToString(","))
        if (signature != null && signature.size == COLS * ROWS) {
            editor.putString("signature", Base64.encodeToString(ByteArray(signature.size) { signature[it].toByte() }, Base64.NO_WRAP))
        } else editor.remove("signature")
        editor.apply()
    }

    fun autoPark(c: Context): Boolean = prefs(c).getBoolean("auto_park", true)
    fun setAutoPark(c: Context, value: Boolean) { prefs(c).edit().putBoolean("auto_park", value).apply() }
    fun sound(c: Context): Boolean = prefs(c).getBoolean("sound", true)
    fun setSound(c: Context, value: Boolean) { prefs(c).edit().putBoolean("sound", value).apply() }
    fun sensitivity(c: Context): Sensitivity =
        Sensitivity.entries.firstOrNull { it.name == prefs(c).getString("sensitivity", null) } ?: Sensitivity.MEDIUM
    fun setSensitivity(c: Context, value: Sensitivity) { prefs(c).edit().putString("sensitivity", value.name).apply() }

    fun sessions(c: Context): Int = prefs(c).getInt("sessions", 0)
    fun totalPickups(c: Context): Int = prefs(c).getInt("pickups_total", 0)
    fun perfectSessions(c: Context): Int = prefs(c).getInt("perfect", 0)

    // ---- Az aktuális tanulási blokk parkolása (a blokk vége az azonosító) ----

    @Synchronized private fun session(c: Context, id: String) {
        val p = prefs(c)
        if (p.getString("session", "") != id) {
            p.edit().putString("session", id).putLong("parked_ms", 0L).putInt("pickups", 0).commit()
        }
    }

    @Synchronized fun addParked(c: Context, id: String, millis: Long) {
        session(c, id)
        val p = prefs(c)
        p.edit().putLong("parked_ms", p.getLong("parked_ms", 0L) + millis).apply()
    }

    @Synchronized fun addPickup(c: Context, id: String) {
        session(c, id)
        val p = prefs(c)
        p.edit().putInt("pickups", p.getInt("pickups", 0) + 1).putInt("pickups_total", totalPickups(c) + 1).apply()
    }

    fun pickups(c: Context, id: String): Int = prefs(c).let { if (it.getString("session", "") == id) it.getInt("pickups", 0) else 0 }
    fun parkedSeconds(c: Context, id: String): Int =
        prefs(c).let { if (it.getString("session", "") == id) (it.getLong("parked_ms", 0L) / 1000L).toInt() else 0 }

    /**
     * A tanulási jutalom igénylésekor: ha a blokk legalább 80%-ában le volt parkolva, és egyszer
     * sem vették ki, a tanulási jutalom negyede bónuszként jár (blokkonként egyszer).
     */
    @Synchronized fun claimBonus(c: Context, id: String, targetSeconds: Int): Int {
        val p = prefs(c)
        if (p.getString("session", "") != id || p.getString("bonus_for", "") == id) return 0
        val parked = parkedSeconds(c, id)
        if (id.isEmpty() || parked <= 0) return 0
        p.edit().putString("bonus_for", id).putInt("sessions", sessions(c) + 1).commit()
        if (parked < targetSeconds * 8 / 10 || pickups(c, id) > 0) return 0
        p.edit().putInt("perfect", perfectSessions(c) + 1).apply()
        return Store.addStudyReward(c, targetSeconds / 8, "Telefonszéf bónusz")
    }

    /** Riasztó rezgés: a rezgés-beállítástól függetlenül szól, hiszen ezt kérted. */
    @Suppress("DEPRECATION")
    fun alarmVibrate(c: Context) {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else c.getSystemService(Vibrator::class.java)
        runCatching {
            if (vibrator?.hasVibrator() == true) vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1))
        }
    }

    // ---- Képlenyomat és összehasonlítás (tiszta függvények, egységtesztelve) ----

    /** A kamera fényerőképének (Y sík) 32×24-es átlagolt lenyomata. */
    fun signature(y: ByteBuffer, width: Int, height: Int, rowStride: Int, pixelStride: Int): IntArray {
        val out = IntArray(COLS * ROWS)
        for (row in 0 until ROWS) for (col in 0 until COLS) {
            val x0 = col * width / COLS
            val x1 = (col + 1) * width / COLS
            val y0 = row * height / ROWS
            val y1 = (row + 1) * height / ROWS
            var sum = 0
            for (sy in 0 until 3) for (sx in 0 until 3) {
                val px = x0 + (x1 - x0) * (2 * sx + 1) / 6
                val py = y0 + (y1 - y0) * (2 * sy + 1) / 6
                sum += y.get(py * rowStride + px * pixelStride).toInt() and 0xff
            }
            out[row * COLS + col] = sum / 9
        }
        return out
    }

    /**
     * 0 = ugyanaz a kép, 1 körül = teljesen más. Mintázatos képnél a korreláció számít (így a
     * fényerő kis változása nem riaszt), egyszínű (pl. sötét fiók) képnél az átlagos fényerő.
     */
    fun difference(a: IntArray, b: IntArray): Double {
        if (a.isEmpty() || a.size != b.size) return 0.0
        val meanA = a.average()
        val meanB = b.average()
        var varA = 0.0
        var varB = 0.0
        var cov = 0.0
        for (i in a.indices) {
            val da = a[i] - meanA
            val db = b[i] - meanB
            varA += da * da
            varB += db * db
            cov += da * db
        }
        val sdA = sqrt(varA / a.size)
        val sdB = sqrt(varB / b.size)
        val brightness = abs(meanA - meanB) / 100.0
        if (sdA < 6.0 || sdB < 6.0) return maxOf(brightness, if (sdA < 6.0 && sdB < 6.0) 0.0 else .6)
        val correlation = cov / sqrt(varA * varB)
        return maxOf(1.0 - correlation, brightness)
    }

    /** A két gravitációs irány közötti szög fokban. */
    fun angle(a: FloatArray, b: FloatArray): Double {
        val na = sqrt((a[0] * a[0] + a[1] * a[1] + a[2] * a[2]).toDouble())
        val nb = sqrt((b[0] * b[0] + b[1] * b[1] + b[2] * b[2]).toDouble())
        if (na < 1e-3 || nb < 1e-3) return 0.0
        val dot = (a[0] * b[0] + a[1] * b[1] + a[2] * b[2]) / (na * nb)
        return Math.toDegrees(acos(dot.coerceIn(-1.0, 1.0)))
    }
}
