package hu.fokusz

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

internal data class VaultNote(val id: String, val title: String, val body: String, val updated: Long)
internal data class VaultPhoto(val id: String, val name: String, val mime: String, val added: Long, val size: Long)

internal sealed class PinCheck {
    data object Ok : PinCheck()
    data class Wrong(val attemptsLeft: Int) : PinCheck()
    data class LockedOut(val seconds: Int) : PinCheck()
}

/**
 * Opcionális Széf: PIN-kód, titkosított jegyzetek és fotók, valamint appzár.
 * A tartalom az Android Keystore AES-GCM kulcsával titkosítva, a "noBackup" mappában van:
 * nem kerül a biztonsági mentésbe, és az app törlésekor végleg elvész.
 */
internal object VaultStore {
    private const val PREFS = "fokusz_vault_v1"
    private const val KEY_ALIAS = "fokusz_vault_key"
    private const val ITERATIONS = 60_000
    private const val MAX_ATTEMPTS = 5
    private const val LOCKOUT_MS = 30_000L
    const val MAX_PHOTO_BYTES = 40L * 1024 * 1024

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun dir(c: Context) = File(c.noBackupFilesDir, "vault").apply { mkdirs() }
    private fun photoDir(c: Context) = File(dir(c), "photos").apply { mkdirs() }

    // ---- PIN ----

    fun enabled(c: Context): Boolean = prefs(c).contains("pin")

    fun validPin(pin: String) = pin.length in 4..8 && pin.all { it in '0'..'9' }

    private fun hash(pin: String, salt: ByteArray, iterations: Int): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, iterations, 256)).encoded

    fun setupPin(c: Context, pin: String): Boolean {
        if (!validPin(pin)) return false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val stored = listOf(Base64.encodeToString(salt, Base64.NO_WRAP),
            Base64.encodeToString(hash(pin, salt, ITERATIONS), Base64.NO_WRAP), ITERATIONS.toString()).joinToString(":")
        return prefs(c).edit().putString("pin", stored).putInt("fails", 0).remove("lock_until").commit()
    }

    fun lockoutSeconds(c: Context): Int {
        val left = prefs(c).getLong("lock_until", 0L) - System.currentTimeMillis()
        return if (left > 0) ((left + 999) / 1000).toInt() else 0
    }

    @Synchronized fun checkPin(c: Context, pin: String): PinCheck {
        val p = prefs(c)
        lockoutSeconds(c).takeIf { it > 0 }?.let { return PinCheck.LockedOut(it) }
        val parts = p.getString("pin", null)?.split(":") ?: return PinCheck.Wrong(0)
        val ok = runCatching {
            val salt = Base64.decode(parts[0], Base64.NO_WRAP)
            MessageDigest.isEqual(hash(pin, salt, parts[2].toInt()), Base64.decode(parts[1], Base64.NO_WRAP))
        }.getOrDefault(false)
        if (ok) {
            p.edit().putInt("fails", 0).remove("lock_until").apply()
            return PinCheck.Ok
        }
        val fails = p.getInt("fails", 0) + 1
        return if (fails >= MAX_ATTEMPTS) {
            p.edit().putInt("fails", 0).putLong("lock_until", System.currentTimeMillis() + LOCKOUT_MS).apply()
            PinCheck.LockedOut((LOCKOUT_MS / 1000).toInt())
        } else {
            p.edit().putInt("fails", fails).apply()
            PinCheck.Wrong(MAX_ATTEMPTS - fails)
        }
    }

    // ---- Beállítások ----

    fun lockFokusz(c: Context): Boolean = enabled(c) && prefs(c).getBoolean("lock_fokusz", false)
    fun setLockFokusz(c: Context, value: Boolean) { prefs(c).edit().putBoolean("lock_fokusz", value).apply() }

    fun lockedApps(c: Context): Set<String> = prefs(c).getStringSet("locked_apps", emptySet()).orEmpty()
    fun hasLockedApps(c: Context): Boolean = enabled(c) && lockedApps(c).isNotEmpty()
    fun appLockActive(c: Context, pkg: String): Boolean =
        pkg.isNotBlank() && enabled(c) && pkg in lockedApps(c) && lockable(c, pkg)

    /** A Fókusz, a kezdőképernyő, a rendszerfelület és a Beállítások nem zárolható (kizárás ellen). */
    fun lockable(c: Context, pkg: String): Boolean {
        if (pkg == c.packageName || pkg in setOf("android", "com.android.systemui", "com.android.permissioncontroller",
                "com.google.android.permissioncontroller", "com.miui.home", "com.android.launcher3",
                "com.google.android.apps.nexuslauncher")) return false
        val fixed = FocusPrefs.alwaysUsable.firstOrNull { it.first == FocusPrefs.FIXED_USABLE }?.second.orEmpty()
        return pkg !in fixed
    }

    fun setAppLocked(c: Context, pkg: String, locked: Boolean) {
        val current = lockedApps(c)
        prefs(c).edit().putStringSet("locked_apps", if (locked) current + pkg else current - pkg).apply()
    }

    /** A Széf kikapcsolása: minden tartalom és beállítás végleg törlődik. */
    fun wipe(c: Context) {
        dir(c).deleteRecursively()
        prefs(c).edit().clear().commit()
        synchronized(thumbCache) { thumbCache.clear() }
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(KEY_ALIAS) }
        VaultSession.lock()
    }

    // ---- Titkosítás ----

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return generator.generateKey()
    }

    fun encrypt(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        return byteArrayOf(iv.size.toByte()) + iv + cipher.doFinal(data)
    }

    fun decrypt(data: ByteArray): ByteArray {
        val ivSize = data[0].toInt()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 1, ivSize))
        return cipher.doFinal(data, 1 + ivSize, data.size - 1 - ivSize)
    }

    private fun readEncrypted(file: File): ByteArray? = if (file.exists()) runCatching { decrypt(file.readBytes()) }.getOrNull() else null
    private fun writeEncrypted(file: File, data: ByteArray) {
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeBytes(encrypt(data))
        check(temp.renameTo(file) || run { file.delete(); temp.renameTo(file) }) { "A széf fájlját nem sikerült menteni." }
    }

    // ---- Jegyzetek ----

    @Synchronized fun notes(c: Context): List<VaultNote> {
        val text = readEncrypted(File(dir(c), "notes.bin"))?.toString(Charsets.UTF_8) ?: return emptyList()
        val array = JSONArray(text)
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            VaultNote(o.getString("id"), o.optString("title"), o.optString("body"), o.optLong("updated"))
        }.sortedByDescending { it.updated }
    }

    @Synchronized private fun writeNotes(c: Context, notes: List<VaultNote>) {
        val array = JSONArray(notes.map { JSONObject().put("id", it.id).put("title", it.title).put("body", it.body).put("updated", it.updated) })
        writeEncrypted(File(dir(c), "notes.bin"), array.toString().toByteArray(Charsets.UTF_8))
    }

    @Synchronized fun saveNote(c: Context, id: String?, title: String, body: String) {
        val note = VaultNote(id ?: UUID.randomUUID().toString(), title.take(120), body.take(20_000), System.currentTimeMillis())
        writeNotes(c, notes(c).filter { it.id != note.id } + note)
    }

    @Synchronized fun deleteNote(c: Context, id: String) = writeNotes(c, notes(c).filter { it.id != id })

    // ---- Fotók ----

    private val thumbCache = object : LinkedHashMap<String, Bitmap>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) = size > 60
    }

    @Synchronized fun photos(c: Context): List<VaultPhoto> {
        val text = readEncrypted(File(photoDir(c), "index.bin"))?.toString(Charsets.UTF_8) ?: return emptyList()
        val array = JSONArray(text)
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            VaultPhoto(o.getString("id"), o.optString("name"), o.optString("mime", "image/jpeg"), o.optLong("added"), o.optLong("size"))
        }.sortedByDescending { it.added }
    }

    @Synchronized private fun writePhotos(c: Context, photos: List<VaultPhoto>) {
        val array = JSONArray(photos.map {
            JSONObject().put("id", it.id).put("name", it.name).put("mime", it.mime).put("added", it.added).put("size", it.size)
        })
        writeEncrypted(File(photoDir(c), "index.bin"), array.toString().toByteArray(Charsets.UTF_8))
    }

    /** Egy kép beolvasása a széfbe (titkosítva), előnézettel. Null, ha nem sikerült. */
    fun importPhoto(c: Context, uri: Uri): VaultPhoto? = runCatching {
        val resolver = c.contentResolver
        var name = "kep.jpg"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                name = cursor.getString(0) ?: name
                if (!cursor.isNull(1)) size = cursor.getLong(1)
            }
        }
        require(size <= MAX_PHOTO_BYTES) { "túl nagy" }
        val bytes = checkNotNull(resolver.openInputStream(uri)).use { it.readBytes() }
        require(bytes.size <= MAX_PHOTO_BYTES)
        val id = UUID.randomUUID().toString()
        val thumb = decode(bytes, 360) ?: error("nem kép")
        val thumbBytes = ByteArrayOutputStream().also { thumb.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
        writeEncrypted(File(photoDir(c), "$id.bin"), bytes)
        writeEncrypted(File(photoDir(c), "$id.thumb"), thumbBytes)
        val photo = VaultPhoto(id, name, resolver.getType(uri) ?: "image/jpeg", System.currentTimeMillis(), bytes.size.toLong())
        synchronized(this) { writePhotos(c, photos(c) + photo) }
        synchronized(thumbCache) { thumbCache[id] = thumb }
        photo
    }.getOrNull()

    fun thumbnail(c: Context, id: String): Bitmap? {
        synchronized(thumbCache) { thumbCache[id] }?.let { return it }
        val bytes = readEncrypted(File(photoDir(c), "$id.thumb")) ?: return null
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        synchronized(thumbCache) { thumbCache[id] = bitmap }
        return bitmap
    }

    fun image(c: Context, id: String, maxSide: Int): Bitmap? =
        readEncrypted(File(photoDir(c), "$id.bin"))?.let { decode(it, maxSide) }

    /** Kép visszaírása a Galériába (Képek/Fokusz). */
    fun exportPhoto(c: Context, photo: VaultPhoto): Boolean = runCatching {
        val bytes = readEncrypted(File(photoDir(c), "${photo.id}.bin")) ?: return false
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, photo.name)
            put(MediaStore.MediaColumns.MIME_TYPE, photo.mime)
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Fokusz")
        }
        val uri = checkNotNull(c.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        checkNotNull(c.contentResolver.openOutputStream(uri)).use { it.write(bytes) }
        true
    }.getOrDefault(false)

    @Synchronized fun deletePhoto(c: Context, id: String) {
        File(photoDir(c), "$id.bin").delete()
        File(photoDir(c), "$id.thumb").delete()
        synchronized(thumbCache) { thumbCache.remove(id) }
        writePhotos(c, photos(c).filter { it.id != id })
    }

    /** Az EXIF-forgatást is figyelembe vevő, kicsinyített dekódolás. */
    private fun decode(bytes: ByteArray, maxSide: Int): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val scale = maxSide.toFloat() / maxOf(w, h)
                if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }.getOrNull()
}

/** A feloldott állapot csak a memóriában él; az app újraindításakor a Széf mindig zárolt. */
internal object VaultSession {
    @Volatile private var vaultUntil = 0L
    @Volatile var fokuszUnlocked = false
    private const val IDLE_MS = 3 * 60_000L

    fun unlockVault() { vaultUntil = SystemClock.elapsedRealtime() + IDLE_MS }
    fun touch() { if (vaultOpen()) unlockVault() }
    fun vaultOpen(): Boolean = SystemClock.elapsedRealtime() < vaultUntil
    fun lock() {
        vaultUntil = 0L
    }
}
