package com.expressive.keyboard

import android.content.Context
import android.media.SoundPool
import android.net.Uri
import android.os.SystemClock
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream

enum class ZaswixSoundSlot(val id: String, val label: String) {
    PRESS("PRESS", "Letter Press"),
    DELETE("DELETE", "Backspace"),
    SPACE("SPACE", "Spacebar"),
    ENTER("ENTER", "Enter"),
    SHIFT("SHIFT", "Shift"),
    MODIFIER("MODIFIER", "Symbols / Globe");

    companion object {
        fun forKey(type: KeyType): ZaswixSoundSlot = when (type) {
            KeyType.BACKSPACE -> DELETE
            KeyType.SPACE -> SPACE
            KeyType.ENTER -> ENTER
            KeyType.SHIFT -> SHIFT
            KeyType.MODE_SYMBOLS, KeyType.SYMBOLS_PAGE, KeyType.GLOBE, KeyType.STICKERS -> MODIFIER
            else -> PRESS
        }
    }
}

/**
 * 6-slot + per-key custom audio sound manager backed by SoundPool, working seamlessly
 * alongside N-Keyboard's synthesized KeySoundStyle engine.
 */
object ZaswixCustomSounds {
    private const val DIR_NAME = "zaswix_sounds"
    private const val PREF_SLOTS = "zaswix_sound_slots_json"
    private const val PREF_PER_KEY = "zaswix_sound_perkey_json"
    private const val MAX_AUDIO_BYTES = 2 * 1024 * 1024L

    @Volatile private var pool: SoundPool? = null
    private val slotSounds = ConcurrentHashMap<String, Int>()
    private val perKeySounds = ConcurrentHashMap<String, Int>()
    private val loadedIds = ConcurrentHashMap.newKeySet<Int>()
    @Volatile private var loadedVersion = -1L

    fun normalizeKeyLabel(raw: String): String =
        raw.trim().lowercase().take(24)

    fun slotMap(context: Context): Map<String, String> = runCatching {
        val raw = KeyboardPrefs.prefs(context).getString(PREF_SLOTS, "") ?: ""
        if (raw.isBlank()) emptyMap() else JSONObject(raw).let { o ->
            buildMap { for (k in o.keys()) put(k, o.optString(k, "")) }
        }
    }.getOrDefault(emptyMap())

    fun perKeyMap(context: Context): Map<String, String> = runCatching {
        val raw = KeyboardPrefs.prefs(context).getString(PREF_PER_KEY, "") ?: ""
        if (raw.isBlank()) emptyMap() else JSONObject(raw).let { o ->
            buildMap { for (k in o.keys()) put(k, o.optString(k, "")) }
        }
    }.getOrDefault(emptyMap())

    fun importSlotAudio(context: Context, slot: ZaswixSoundSlot, uri: Uri): Boolean {
        val fileName = copyAudioFile(context, "slot_${slot.id.lowercase()}", uri) ?: return false
        val updated = slotMap(context).toMutableMap().apply { put(slot.id, fileName) }
        saveMap(context, PREF_SLOTS, updated)
        return true
    }

    fun clearSlotAudio(context: Context, slot: ZaswixSoundSlot) {
        val updated = slotMap(context).toMutableMap()
        updated.remove(slot.id)?.let { File(soundDir(context), it).delete() }
        saveMap(context, PREF_SLOTS, updated)
    }

    fun importPerKeyAudio(context: Context, keyLabel: String, uri: Uri): Boolean {
        val norm = normalizeKeyLabel(keyLabel)
        if (norm.isEmpty()) return false
        val safeName = norm.replace(Regex("[^a-z0-9]"), "_")
        val fileName = copyAudioFile(context, "key_${safeName}_${System.currentTimeMillis() % 10000}", uri) ?: return false
        val updated = perKeyMap(context).toMutableMap().apply { put(norm, fileName) }
        saveMap(context, PREF_PER_KEY, updated)
        return true
    }

    fun clearPerKeyAudio(context: Context, keyLabel: String) {
        val norm = normalizeKeyLabel(keyLabel)
        val updated = perKeyMap(context).toMutableMap()
        updated.remove(norm)?.let { File(soundDir(context), it).delete() }
        saveMap(context, PREF_PER_KEY, updated)
    }

    private fun soundDir(context: Context) = File(context.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }

    private fun copyAudioFile(context: Context, prefix: String, uri: Uri): String? = runCatching {
        val fileName = "$prefix.snd"
        val dest = File(soundDir(context), fileName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { out ->
                val buf = ByteArray(8192)
                var total = 0L
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_AUDIO_BYTES) error("Audio file exceeds 2 MB limit")
                    out.write(buf, 0, read)
                }
            }
        } ?: return null
        if (dest.length() < 64) {
            dest.delete()
            return null
        }
        fileName
    }.getOrNull()

    private fun saveMap(context: Context, prefKey: String, map: Map<String, String>) {
        val obj = JSONObject()
        for ((k, v) in map) obj.put(k, v)
        KeyboardPrefs.edit(context) {
            putString(prefKey, obj.toString())
            putLong("zaswix_custom_sounds_ver", System.currentTimeMillis())
        }
    }

    /** Attempts to play per-key or slot custom sound. Returns true if a custom sound matched and played. */
    fun tryPlay(context: Context, volume: Float, slot: ZaswixSoundSlot, keyLabel: String?): Boolean {
        val ver = KeyboardPrefs.prefs(context).getLong("zaswix_custom_sounds_ver", 0L)
        if (ver == 0L) return false
        ensureLoaded(context, ver)
        val sp = pool ?: return false
        val norm = keyLabel?.let(::normalizeKeyLabel).orEmpty()
        val id = (if (norm.isNotEmpty()) perKeySounds[norm] else null) ?: slotSounds[slot.id] ?: return false
        if (id == 0 || id !in loadedIds) return false
        val v = volume.coerceIn(0.05f, 1f)
        runCatching { sp.play(id, v, v, 1, 0, 1f) }
        return true
    }

    private fun ensureLoaded(context: Context, ver: Long) {
        if (loadedVersion == ver && pool != null) return
        synchronized(this) {
            if (loadedVersion == ver && pool != null) return
            loadedVersion = ver
            loadedIds.clear()
            slotSounds.clear()
            perKeySounds.clear()
            runCatching { pool?.release() }
            val sp = runCatching {
                SoundPool.Builder()
                    .setMaxStreams(8)
                    .setAudioAttributes(
                        android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .build().also { s ->
                        s.setOnLoadCompleteListener { _, id, status -> if (status == 0) loadedIds += id }
                    }
            }.getOrNull() ?: return
            pool = sp
            val dir = soundDir(context)
            for ((slotId, file) in slotMap(context)) {
                val f = File(dir, file)
                if (f.exists()) slotSounds[slotId] = sp.load(f.absolutePath, 1)
            }
            for ((kLabel, file) in perKeyMap(context)) {
                val f = File(dir, file)
                if (f.exists()) perKeySounds[kLabel] = sp.load(f.absolutePath, 1)
            }
        }
    }
}

/**
 * Extracts first valid .ttf/.otf font inside a DaFont-style .zip archive or copies raw .ttf/.otf directly.
 */
object ZaswixZipFontImporter {
    fun importFontOrZip(context: Context, uri: Uri, rawDisplayName: String?): String? = runCatching {
        val dest = File(context.filesDir, KeyboardPrefs.CUSTOM_FONT_FILENAME)
        val tmp = File(context.filesDir, "${KeyboardPrefs.CUSTOM_FONT_FILENAME}.tmp")
        val lowerName = rawDisplayName?.lowercase().orEmpty()
        val mime = runCatching { context.contentResolver.getType(uri)?.lowercase() }.getOrNull().orEmpty()
        val looksLikeZip = lowerName.endsWith(".zip") || "zip" in mime
        var extractedName: String? = null
        if (looksLikeZip) {
            context.contentResolver.openInputStream(uri)?.use { rawIn ->
                ZipInputStream(rawIn).use { zin ->
                    var entry = zin.nextEntry
                    while (entry != null) {
                        val n = entry.name.substringAfterLast('/').trim()
                        if (!entry.isDirectory && (n.endsWith(".ttf", ignoreCase = true) || n.endsWith(".otf", ignoreCase = true)) && !n.startsWith(".")) {
                            tmp.outputStream().use { out -> zin.copyTo(out) }
                            extractedName = n
                            break
                        }
                        entry = zin.nextEntry
                    }
                }
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { rawIn ->
                tmp.outputStream().use { out -> rawIn.copyTo(out) }
            }
            extractedName = rawDisplayName?.ifBlank { "Custom font" } ?: "Custom font"
        }
        val finalName = extractedName ?: run {
            tmp.delete()
            return@runCatching null
        }
        // Verify Android Typeface parses cleanly before swapping
        val valid = runCatching { android.graphics.Typeface.createFromFile(tmp) }.isSuccess
        if (!valid) {
            tmp.delete()
            return@runCatching null
        }
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
        KeyboardPrefs.saveCustomFont(context, finalName)
        finalName
    }.getOrNull()
}
