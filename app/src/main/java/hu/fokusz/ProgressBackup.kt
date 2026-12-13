package hu.fokusz

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * A biztonsági mentés teljes adatrésze (3.8.2-től): minden "fokusz_" kezdetű adatfájl
 * (XP, sorozat, statisztika, kivonat, feloldási előzmények, ismétlődő fókuszsávok, Duolingo,
 * Xeropan, sakk, kvíz, feladványok, beállítások…), valamint az időbank és a célperselyek.
 *
 * Visszaállítás:
 * - új telepítésre (újratelepítés, új telefon) minden visszaáll;
 * - ugyanarra a telepítésre csak a biztonságos részek (statisztika, haladás), hogy egy régebbi
 *   mentéssel ne lehessen az egyszer már megkapott jutalmakat újra felvenni.
 *
 * Kimarad: a csapattagság (a Firebase-azonosító telepítésenként új), az ideiglenes kameraképek,
 * a pénztárca (azt a Store külön, egyeztetve állítja vissza).
 *
 * A rész egy aláírt szövegként kerül a fájlba. Az aláírás csak az alkalmi kézi szerkesztést
 * szűri ki (a kulcs az appban van), nem valódi titkosítás.
 */
internal object ProgressBackup {
    private val KEY = "fokusz-progress-backup-v1:7f3c9a1e5b2d4c86a0e1f2d3c4b5a697".toByteArray()
    /** Ugyanarra a telepítésre is visszaállítható (nem ad vissza elköltött jutalmat). */
    private val SAFE_SAME_INSTALL = setOf("fokusz_progress_v1", "fokusz_coach_v1", "fokusz_gambling_v3",
        "fokusz_boss_progress_v1", "fokusz_energy_v1", "fokusz_puzzles_v1")
    /** Soha nem kerül a mentésbe. */
    private val EXCLUDED = setOf("fokusz_cloud_team_v1", "fokusz_team_social_requests", "fokusz_team_social_events",
        "fokusz_community", "fokusz_quiz_draft", "fokusz_camera", "fokusz_vault_v1")
    private const val PREFIX = "fokusz_"
    private const val DAY_PREFIX = "fokusz_day_"
    private const val LEDGER_PREFIX = "fokusz_time_statement_"
    private val namePattern = Regex("fokusz_[a-z0-9_.-]{1,80}")
    private const val DAYS = 180
    private const val MAX_KEYS = 200_000
    private const val MAX_TEXT = 200_000

    data class Parsed(val files: Map<String, Map<String, Any>>, val bank: JSONObject?, val installation: String = "") {
        val dayCount: Int get() = files.keys.count { it.startsWith(DAY_PREFIX) }
        val fileCount: Int get() = files.size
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
        for (name in dataFiles(c)) {
            val all = c.getSharedPreferences(name, Context.MODE_PRIVATE).all
            if (all.isNotEmpty()) files.put(name, encode(all))
        }
        val bank = Store.bankBackup(c)
        val data = JSONObject().put("files", files).put("bank", bank)
            .put("installation", bank.optString("installation")).toString()
        return JSONObject().put("data", data).put("sig", sign(data))
    }

    /** Minden Fókusz-adatfájl; a napi fájlok közül csak az elmúlt [DAYS] nap. */
    private fun dataFiles(c: Context): List<String> {
        val oldest = LocalDate.now().minusDays(DAYS.toLong())
        val folder = File(c.applicationInfo.dataDir, "shared_prefs")
        return folder.listFiles().orEmpty().mapNotNull { file ->
            val name = file.name.removeSuffix(".xml")
            if (!name.startsWith(PREFIX) || name in EXCLUDED || !namePattern.matches(name)) return@mapNotNull null
            val dayPart = when {
                name.startsWith(DAY_PREFIX) -> name.removePrefix(DAY_PREFIX)
                name.startsWith(LEDGER_PREFIX) -> name.removePrefix(LEDGER_PREFIX)
                else -> return@mapNotNull name
            }
            val day = runCatching { LocalDate.parse(dayPart) }.getOrNull() ?: return@mapNotNull null
            name.takeIf { !day.isBefore(oldest) }
        }.sorted()
    }

    private fun isDaily(name: String) = name.startsWith(DAY_PREFIX) || name.startsWith(LEDGER_PREFIX)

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
                require(namePattern.matches(name) && name !in EXCLUDED)
                val values = decode(filesJson.getJSONObject(name))
                keys += values.size
                require(keys <= MAX_KEYS)
                files[name] = values
            }
            ParseResult.Ok(Parsed(files, root.optJSONObject("bank"), root.optString("installation")))
        }.getOrElse { ParseResult.Rejected("haladás és időbank (sérült adat)") }
    }

    /** Visszaállítja a haladást, és ha van, az időbankot. Visszaadja az új bankösszeget. */
    fun restore(c: Context, parsed: Parsed): Long? {
        val sameInstallation = parsed.installation.isNotEmpty() && parsed.installation == Store.installation(c)
        for ((name, values) in parsed.files) {
            if (sameInstallation && name !in SAFE_SAME_INSTALL && !isDaily(name)) continue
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
