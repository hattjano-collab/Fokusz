package hu.fokusz

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * A biztonsági mentés "haladás" része (3.8.1-től): XP, szint, sorozat, napi statisztikák,
 * AI-edző és játékstatisztika, Boss-haladás, energiaszint, valamint az időbank és a célperselyek.
 *
 * A rész egy aláírt szövegként kerül a fájlba. Az aláírás csak az alkalmi kézi szerkesztést
 * szűri ki (a kulcs az appban van), nem valódi titkosítás.
 */
internal object ProgressBackup {
    private val KEY = "fokusz-progress-backup-v1:7f3c9a1e5b2d4c86a0e1f2d3c4b5a697".toByteArray()
    private val FILES = listOf("fokusz_progress_v1", "fokusz_coach_v1", "fokusz_gambling_v3",
        "fokusz_boss_progress_v1", "fokusz_energy_v1")
    private const val DAY_PREFIX = "fokusz_day_"
    private const val DAYS = 180
    private const val MAX_KEYS = 20_000
    private const val MAX_TEXT = 200_000

    data class Parsed(val files: Map<String, Map<String, Any>>, val bank: JSONObject?) {
        val dayCount: Int get() = files.keys.count { it.startsWith(DAY_PREFIX) }
        val xp: Int get() = (files["fokusz_progress_v1"]?.get("xp") as? Int) ?: 0
        val bankSeconds: Long get() = bank?.let { it.optLong("ready") + it.optLong("pending") } ?: 0L
    }

    sealed class ParseResult {
        data class Ok(val parsed: Parsed) : ParseResult()
        data object Missing : ParseResult()
        data class Rejected(val reason: String) : ParseResult()
    }

    fun export(c: Context): JSONObject {
        val files = JSONObject()
        for (name in FILES + dayFiles(c)) {
            val all = c.getSharedPreferences(name, Context.MODE_PRIVATE).all
            if (all.isNotEmpty()) files.put(name, encode(all))
        }
        val data = JSONObject().put("files", files).put("bank", Store.bankBackup(c)).toString()
        return JSONObject().put("data", data).put("sig", sign(data))
    }

    /** Az elmúlt [DAYS] nap statisztikai fájljai, csak a ténylegesen létezők. */
    private fun dayFiles(c: Context): List<String> {
        val oldest = LocalDate.now().minusDays(DAYS.toLong())
        val folder = File(c.applicationInfo.dataDir, "shared_prefs")
        return folder.listFiles().orEmpty().mapNotNull { file ->
            val name = file.name.removeSuffix(".xml")
            if (!name.startsWith(DAY_PREFIX)) return@mapNotNull null
            val day = runCatching { LocalDate.parse(name.removePrefix(DAY_PREFIX)) }.getOrNull() ?: return@mapNotNull null
            name.takeIf { !day.isBefore(oldest) }
        }.sorted()
    }

    fun parse(json: JSONObject?): ParseResult {
        if (json == null) return ParseResult.Missing
        val data = json.optString("data", "")
        if (data.isEmpty()) return ParseResult.Missing
        if (!java.security.MessageDigest.isEqual(sign(data).toByteArray(), json.optString("sig").toByteArray())) {
            return ParseResult.Rejected("haladás és időbank (a fájlban módosították ezt a részt)")
        }
        return runCatching {
            val root = JSONObject(data)
            val filesJson = root.getJSONObject("files")
            val files = linkedMapOf<String, Map<String, Any>>()
            var keys = 0
            for (name in filesJson.keys()) {
                require(name in FILES || (name.startsWith(DAY_PREFIX) &&
                    runCatching { LocalDate.parse(name.removePrefix(DAY_PREFIX)) }.isSuccess))
                val values = decode(filesJson.getJSONObject(name))
                keys += values.size
                require(keys <= MAX_KEYS)
                files[name] = values
            }
            ParseResult.Ok(Parsed(files, root.optJSONObject("bank")))
        }.getOrElse { ParseResult.Rejected("haladás és időbank (sérült adat)") }
    }

    /** Visszaállítja a haladást, és ha van, az időbankot. Visszaadja az új bankösszeget. */
    fun restore(c: Context, parsed: Parsed): Long? {
        for ((name, values) in parsed.files) {
            val editor = c.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            for ((key, value) in values) {
                when (value) {
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Float -> editor.putFloat(key, value)
                    is String -> editor.putString(key, value)
                    is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
            check(editor.commit()) { "A haladást nem sikerült menteni." }
        }
        val bank = parsed.bank?.let { Store.restoreBank(c, it) }
        ProgressStore.updateWidget(c)
        return bank
    }

    private fun encode(values: Map<String, *>): JSONObject {
        val out = JSONObject()
        for ((key, value) in values) {
            val pair = when (value) {
                is Int -> JSONArray().put("i").put(value)
                is Long -> JSONArray().put("l").put(value)
                is Boolean -> JSONArray().put("b").put(value)
                is Float -> JSONArray().put("f").put(value.toDouble())
                is String -> JSONArray().put("s").put(value)
                is Set<*> -> JSONArray().put("S").put(JSONArray(value.filterIsInstance<String>()))
                else -> null
            } ?: continue
            out.put(key, pair)
        }
        return out
    }

    private fun decode(json: JSONObject): Map<String, Any> {
        val out = linkedMapOf<String, Any>()
        for (key in json.keys()) {
            require(key.length <= 300)
            val pair = json.getJSONArray(key)
            val value: Any = when (pair.getString(0)) {
                "i" -> pair.getInt(1)
                "l" -> pair.getLong(1)
                "b" -> pair.getBoolean(1)
                "f" -> pair.getDouble(1).toFloat()
                "s" -> pair.getString(1).also { require(it.length <= MAX_TEXT) }
                "S" -> pair.getJSONArray(1).let { array ->
                    require(array.length() <= MAX_KEYS)
                    (0 until array.length()).map { array.getString(it) }.toSet()
                }
                else -> error("ismeretlen típus")
            }
            out[key] = value
        }
        return out
    }

    private fun sign(text: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(KEY, "HmacSHA256"))
        return mac.doFinal(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}
