package com.expressive.keyboard

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.text.BreakIterator
import java.util.concurrent.ConcurrentHashMap

data class UsageCountItem(val value: String, val count: Int)

/**
 * On-device persistent usage counters for Most Used Words & Most Used Emojis, plus
 * pure-Kotlin word/line selection boundary helpers for spacebar gestures.
 * Strictly paused in Incognito mode and password/sensitive fields.
 */
object ZaswixUsageStats {
    private const val FILE_NAME = "zaswix_usage_stats.json"
    private const val MAX_ITEMS = 600
    private val wordCounts = ConcurrentHashMap<String, Int>()
    private val emojiCounts = ConcurrentHashMap<String, Int>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + BackgroundErrors)
    @Volatile private var loaded = false
    private var saveJob: Job? = null

    var revision by mutableIntStateOf(0)
        private set

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            loaded = true
            runCatching {
                val f = File(context.applicationContext.filesDir, FILE_NAME)
                if (!f.exists()) return@runCatching
                val obj = JSONObject(f.readText())
                obj.optJSONObject("words")?.let { w ->
                    for (k in w.keys()) {
                        val c = w.optInt(k, 0)
                        if (k.isNotBlank() && c > 0) wordCounts[k] = c
                    }
                }
                obj.optJSONObject("emojis")?.let { e ->
                    for (k in e.keys()) {
                        val c = e.optInt(k, 0)
                        if (k.isNotBlank() && c > 0) emojiCounts[k] = c
                    }
                }
                revision++
            }
        }
    }

    fun recordWord(context: Context, word: String, blocked: Boolean) {
        if (blocked) return
        val clean = word.trim()
        if (clean.length < 2 || clean.length > 48 || clean.all { it.isDigit() }) return
        ensureLoaded(context)
        val key = clean.lowercase()
        wordCounts.merge(key, 1, Int::plus)
        if (wordCounts.size > MAX_ITEMS) trimLowest(wordCounts, MAX_ITEMS - 50)
        revision++
        scheduleSave(context)
    }

    fun recordEmoji(context: Context, emoji: String, blocked: Boolean) {
        if (blocked) return
        val clean = emoji.trim()
        if (clean.isEmpty()) return
        ensureLoaded(context)
        emojiCounts.merge(clean, 1, Int::plus)
        if (emojiCounts.size > MAX_ITEMS) trimLowest(emojiCounts, MAX_ITEMS - 50)
        revision++
        scheduleSave(context)
    }

    fun topWords(context: Context, limit: Int = 50): List<UsageCountItem> {
        ensureLoaded(context)
        return wordCounts.entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { UsageCountItem(it.key, it.value) }
    }

    fun topEmojis(context: Context, limit: Int = 50): List<UsageCountItem> {
        ensureLoaded(context)
        return emojiCounts.entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { UsageCountItem(it.key, it.value) }
    }

    fun clearWords(context: Context) {
        wordCounts.clear()
        revision++
        scheduleSave(context, immediate = true)
    }

    fun clearEmojis(context: Context) {
        emojiCounts.clear()
        revision++
        scheduleSave(context, immediate = true)
    }

    fun clearAll(context: Context) {
        wordCounts.clear()
        emojiCounts.clear()
        revision++
        runCatching { File(context.applicationContext.filesDir, FILE_NAME).delete() }
    }

    private fun trimLowest(map: ConcurrentHashMap<String, Int>, keep: Int) {
        map.entries.sortedBy { it.value }.take((map.size - keep).coerceAtLeast(0)).forEach { map.remove(it.key) }
    }

    private fun scheduleSave(context: Context, immediate: Boolean = false) {
        val app = context.applicationContext
        synchronized(this) {
            saveJob?.cancel()
            saveJob = scope.launch {
                if (!immediate) delay(600L)
                val wObj = JSONObject()
                for ((k, v) in wordCounts) wObj.put(k, v)
                val eObj = JSONObject()
                for ((k, v) in emojiCounts) eObj.put(k, v)
                val root = JSONObject().put("words", wObj).put("emojis", eObj)
                val f = File(app.filesDir, FILE_NAME)
                val tmp = File(f.parentFile, "$FILE_NAME.tmp")
                tmp.writeText(root.toString())
                if (!tmp.renameTo(f)) {
                    f.delete()
                    tmp.renameTo(f)
                }
            }
        }
    }
}

object SelectionBoundaryHelper {
    private fun isWordBoundarySeparator(codePoint: Int): Boolean {
        if (Character.isWhitespace(codePoint)) return true
        return when (Character.getType(codePoint)) {
            Character.DASH_PUNCTUATION.toInt(),
            Character.START_PUNCTUATION.toInt(),
            Character.END_PUNCTUATION.toInt(),
            Character.CONNECTOR_PUNCTUATION.toInt(),
            Character.OTHER_PUNCTUATION.toInt(),
            Character.INITIAL_QUOTE_PUNCTUATION.toInt(),
            Character.FINAL_QUOTE_PUNCTUATION.toInt(),
            Character.MATH_SYMBOL.toInt(),
            Character.CURRENCY_SYMBOL.toInt() -> true
            else -> false
        }
    }

    /** Returns local start..end offsets inside `before + after` for the word around cursor (`before.length`). */
    fun findWordRange(before: String, after: String): IntRange? {
        val full = before + after
        if (full.isEmpty()) return null
        val cursor = before.length.coerceIn(0, full.length)
        var pos = cursor
        if (pos == full.length || (pos > 0 && isWordBoundarySeparator(full.codePointAt(pos)))) {
            // Try word immediately before cursor
            val prevCpIdx = if (pos > 0) full.offsetByCodePoints(pos, -1) else 0
            if (pos > 0 && !isWordBoundarySeparator(full.codePointAt(prevCpIdx))) {
                pos = prevCpIdx
            } else if (pos < full.length && !isWordBoundarySeparator(full.codePointAt(pos))) {
                // Keep pos
            } else {
                // Walk left past spaces to select previous word if available
                var scan = pos
                while (scan > 0) {
                    val prev = full.offsetByCodePoints(scan, -1)
                    if (!isWordBoundarySeparator(full.codePointAt(prev))) {
                        pos = prev
                        break
                    }
                    scan = prev
                }
                if (isWordBoundarySeparator(full.codePointAt(pos.coerceAtMost(full.length - 1)))) return null
            }
        }
        var start = pos
        while (start > 0) {
            val prev = full.offsetByCodePoints(start, -1)
            if (isWordBoundarySeparator(full.codePointAt(prev))) break
            start = prev
        }
        var end = full.offsetByCodePoints(pos, 1).coerceAtMost(full.length)
        while (end < full.length) {
            val cp = full.codePointAt(end)
            if (isWordBoundarySeparator(cp)) break
            end = full.offsetByCodePoints(end, 1).coerceAtMost(full.length)
        }
        return if (end > start) start..end else null
    }

    /** Returns local start..end offsets inside `before + after` for the current newline-delimited line. */
    fun findLineRange(before: String, after: String): IntRange? {
        val full = before + after
        if (full.isEmpty()) return null
        val cursor = before.length.coerceIn(0, full.length)
        val nlBefore = full.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0))
        val start = if (cursor == 0 || nlBefore < 0) 0 else nlBefore + 1
        val nlAfter = full.indexOf('\n', cursor)
        val end = if (nlAfter < 0) full.length else nlAfter
        return if (end > start) start..end else null
    }

    fun stepWordBoundaryLeft(before: String): Int {
        if (before.isEmpty()) return 0
        val it = BreakIterator.getWordInstance()
        it.setText(before)
        val end = it.last()
        var prev = it.previous()
        while (prev > 0 && before.substring(prev, end).isBlank()) {
            prev = it.previous()
        }
        return if (prev == BreakIterator.DONE) 0 else (before.length - prev).coerceAtLeast(1)
    }

    fun stepWordBoundaryRight(after: String): Int {
        if (after.isEmpty()) return 0
        val it = BreakIterator.getWordInstance()
        it.setText(after)
        var next = it.next()
        while (next != BreakIterator.DONE && after.substring(0, next).isBlank()) {
            next = it.next()
        }
        return if (next == BreakIterator.DONE) after.length else next.coerceAtLeast(1)
    }
}
