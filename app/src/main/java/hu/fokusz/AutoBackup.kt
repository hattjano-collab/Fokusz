package hu.fokusz

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.time.LocalDate

/**
 * Napi automatikus biztonsági mentés a Letöltések/Fokusz mappába (Android 10+).
 * A fájlok az app törlése után is megmaradnak, így újratelepítés után visszaállíthatók.
 */
internal object AutoBackup {
    const val FOLDER = "Download/Fokusz"
    private const val PREFIX = "Fokusz-automentes-"
    private const val KEEP = 7

    data class Entry(val uri: Uri, val name: String, val modified: Long, val size: Long)

    private fun prefs(c: Context) = c.getSharedPreferences("fokusz_options_v1", Context.MODE_PRIVATE)

    fun enabled(c: Context): Boolean = prefs(c).getBoolean("auto_backup", true)
    fun setEnabled(c: Context, value: Boolean) { prefs(c).edit().putBoolean("auto_backup", value).apply() }
    fun supported(): Boolean = Build.VERSION.SDK_INT >= 29
    fun lastDay(c: Context): String? = prefs(c).getString("auto_backup_day", null)

    /** Van-e már menteni való adat (friss telepítésnél ne írjunk felül semmit üres állapottal). */
    private fun hasData(c: Context): Boolean = ProgressStore.totalTasks(c) > 0 || ProgressStore.xp(c) > 0 ||
        SocialUnlockStore.hasSelectedApps(c) || Store.goals(c).isNotEmpty()

    /** A háttérfigyelés hívja; naponta egyszer, háttérszálon. */
    fun due(c: Context): Boolean = supported() && enabled(c) && lastDay(c) != LocalDate.now().toString() && hasData(c)

    fun run(c: Context): Boolean {
        if (!supported()) return false
        val today = LocalDate.now()
        val name = "$PREFIX$today.json"
        val ok = runCatching {
            val resolver = c.contentResolver
            val existing = list(c).firstOrNull { it.name == name }?.uri
            val uri = existing ?: resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                put(MediaStore.MediaColumns.RELATIVE_PATH, FOLDER)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }) ?: error("A mentést nem sikerült létrehozni.")
            BackupStore.write(c, uri)
            if (existing == null) {
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            }
            // Csak a saját, legutóbbi néhány automatikus mentést tartjuk meg.
            list(c).filter { it.name.startsWith(PREFIX) }.drop(KEEP).forEach { old -> runCatching { resolver.delete(old.uri, null, null) } }
        }.isSuccess
        if (ok) prefs(c).edit().putString("auto_backup_day", today.toString()).apply()
        return ok
    }

    /** Az app által látható automatikus és kézi mentések, a legújabb elöl. */
    fun list(c: Context): List<Entry> {
        if (!supported()) return emptyList()
        return runCatching {
            val projection = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.SIZE)
            val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?"
            val out = mutableListOf<Entry>()
            c.contentResolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection, selection,
                arrayOf("Fokusz%", "%.json"), "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    out += Entry(Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id.toString()),
                        cursor.getString(1).orEmpty(), cursor.getLong(2) * 1000L, cursor.getLong(3))
                }
            }
            out
        }.getOrDefault(emptyList())
    }
}
