package com.expressive.keyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.BreakIterator
import java.util.UUID

/**
 * Pure offline Unicode text-style transformer so users can type directly in Small Caps, Bold,
 * Sans Bold, Italic, Script/Cursive, Monospace, Outline, Bubble, Wide, Squid Geometric, Squared,
 * Boxed, Gothic, Tiny, Strike, Underline, or user-created custom Unicode styles.
 */
enum class UnicodeTextStyle(
    val id: String,
    val label: String,
    val sample: String
) {
    NORMAL("normal", "Normal", "Abc"),
    SMALL_CAPS("small_caps", "Small Caps", "ᴀʙᴄ"),
    GEOMETRIC_SQUID("geometric_squid", "Squid Mix", "Տǫᴜɪ▷"),
    BOLD_SERIF("bold_serif", "Bold", "𝐀𝐛𝐜"),
    BOLD_SANS("bold_sans", "Sans Bold", "𝗔𝗯𝗰"),
    ITALIC("italic", "Italic", "𝐴𝑏𝑐"),
    BOLD_ITALIC("bold_italic", "Bold Italic", "𝑨𝒃𝒄"),
    SCRIPT("script", "Script", "𝒶𝒷𝒸"),
    BOLD_SCRIPT("bold_script", "Cursive", "𝓐𝓫𝓬"),
    FRAKTUR("fraktur", "Gothic", "𝔐𝔟𝔠"),
    MONOSPACE("monospace", "Mono", "𝙰𝚋𝚌"),
    DOUBLE_STRUCK("double_struck", "Outline", "𝔸𝕓𝕔"),
    SQUARED("squared", "Squared", "🄰🄱🄲"),
    BOXED("boxed", "Boxed", "🅰🅱🅲"),
    CIRCLED("circled", "Bubble", "Ⓐⓑⓒ"),
    SUPERSCRIPT("superscript", "Tiny", "ᵃᵇᶜ"),
    STRIKE("strike", "Strike", "a̶b̶c̶"),
    UNDERLINE("underline", "Underline", "a̲b̲c̲"),
    FULLWIDTH("fullwidth", "Wide", "Ａｂｃ");

    companion object {
        fun fromId(id: String?): UnicodeTextStyle =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: NORMAL
    }
}

data class CustomTextStyleDef(
    val id: String = "cstyle_${UUID.randomUUID().toString().take(8)}",
    val name: String,
    val baseStyleId: String = UnicodeTextStyle.SMALL_CAPS.id,
    val prefix: String = "",
    val suffix: String = "",
    val lowerTokens: List<String> = emptyList(),
    val upperTokens: List<String> = emptyList()
) {
    fun transform(input: String, wrapEdges: Boolean = false): String {
        if (input.isEmpty()) return input
        val base = UnicodeTextStyle.fromId(baseStyleId)
        val hasCustomMap = lowerTokens.isNotEmpty() || upperTokens.isNotEmpty()
        val body = if (!hasCustomMap) {
            TextStyleTransformer.transform(input, base)
        } else {
            val sb = StringBuilder(input.length * 2)
            for (ch in input) {
                val mapped = when {
                    ch in 'a'..'z' && (ch - 'a') < lowerTokens.size -> lowerTokens[ch - 'a'].ifEmpty { null }
                    ch in 'A'..'Z' && (ch - 'A') < upperTokens.size -> upperTokens[ch - 'A'].ifEmpty { null }
                    ch in 'A'..'Z' && (ch - 'A') < lowerTokens.size -> lowerTokens[ch - 'A'].ifEmpty { null }
                    else -> null
                }
                if (mapped != null) sb.append(mapped)
                else sb.append(TextStyleTransformer.transform(ch.toString(), base))
            }
            sb.toString()
        }
        return if (wrapEdges && (prefix.isNotEmpty() || suffix.isNotEmpty())) "$prefix$body$suffix" else body
    }

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name.take(28))
        put("baseStyleId", baseStyleId)
        put("prefix", prefix.take(12))
        put("suffix", suffix.take(12))
        put("lowerTokens", JSONArray(lowerTokens.take(26)))
        put("upperTokens", JSONArray(upperTokens.take(26)))
    }

    companion object {
        fun parseTokenList(raw: String): List<String> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return emptyList()
            val explicitParts = if (trimmed.contains(',') || trimmed.contains(' ') || trimmed.contains('\n')) {
                trimmed.split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
            } else {
                val it = BreakIterator.getCharacterInstance()
                it.setText(trimmed)
                val clusters = mutableListOf<String>()
                var start = it.first()
                var end = it.next()
                while (end != BreakIterator.DONE) {
                    val part = trimmed.substring(start, end)
                    if (part.isNotBlank()) clusters.add(part)
                    start = end
                    end = it.next()
                }
                clusters
            }
            return explicitParts.take(26)
        }

        fun fromJsonObject(obj: JSONObject?): CustomTextStyleDef? {
            if (obj == null) return null
            val name = obj.optString("name", "").trim()
            if (name.isEmpty()) return null
            val lower = buildList {
                val arr = obj.optJSONArray("lowerTokens")
                if (arr != null) for (i in 0 until arr.length().coerceAtMost(26)) add(arr.optString(i, ""))
            }
            val upper = buildList {
                val arr = obj.optJSONArray("upperTokens")
                if (arr != null) for (i in 0 until arr.length().coerceAtMost(26)) add(arr.optString(i, ""))
            }
            return CustomTextStyleDef(
                id = obj.optString("id", "").ifBlank { "cstyle_${UUID.randomUUID().toString().take(8)}" },
                name = name.take(28),
                baseStyleId = obj.optString("baseStyleId", UnicodeTextStyle.SMALL_CAPS.id),
                prefix = obj.optString("prefix", "").take(12),
                suffix = obj.optString("suffix", "").take(12),
                lowerTokens = lower,
                upperTokens = upper
            )
        }

        fun decodeList(json: String): List<CustomTextStyleDef> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length().coerceAtMost(40)) {
                        fromJsonObject(arr.optJSONObject(i))?.let { add(it) }
                    }
                }
            }.getOrDefault(emptyList())
        }

        fun encodeList(styles: List<CustomTextStyleDef>): String =
            JSONArray().apply { styles.take(40).forEach { put(it.toJsonObject()) } }.toString()
    }
}

data class CustomSymbolTab(
    val id: String = "cstab_${UUID.randomUUID().toString().take(8)}",
    val name: String,
    val symbols: List<String> = emptyList()
)

object CustomSymbolsHelper {
    val DEFAULT_SYMBOLS: List<String> = listOf(
        "△", "◯", "□", "▷", "▽", "☆", "★", "♡", "♥", "♦",
        "♠", "♣", "✓", "✕", "꧁", "꧂", "『", "』", "【", "】",
        "➤", "⚡", "♛", "•", "∞", "→", "←", "↑", "↓", "₹", "°", "™"
    )

    val DEFAULT_TABS: List<CustomSymbolTab> = listOf(
        CustomSymbolTab(
            id = "tab_stars",
            name = "Stars ★",
            symbols = listOf("★", "☆", "✦", "✧", "✩", "✪", "✫", "✬", "✭", "✮", "✯", "✰", "✴", "✵", "✶", "✷", "✸", "✹", "❂")
        ),
        CustomSymbolTab(
            id = "tab_hearts",
            name = "Hearts ♡",
            symbols = listOf("♡", "♥", "❤", "❥", "❣", "❦", "❧", "ღ", "۵", "დ")
        ),
        CustomSymbolTab(
            id = "tab_frames",
            name = "Frames ꧁",
            symbols = listOf("꧁", "꧂", "『", "』", "【", "】", "〔", "〕", "《", "》", "〈", "〉", "「", "」", "༺", "༻")
        ),
        CustomSymbolTab(
            id = "tab_shapes",
            name = "Shapes",
            symbols = listOf("△", "◯", "□", "▷", "▽", "◊", "◆", "◇", "✓", "✕", "➤", "⚡", "♛", "•", "∞", "→", "←", "↑", "↓", "₹", "°", "™")
        )
    )

    fun parseImportedSymbols(raw: String, splitClustersWhenNoSeparator: Boolean = false): List<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("[")) {
            runCatching {
                val arr = JSONArray(trimmed)
                return buildList {
                    for (i in 0 until arr.length().coerceAtMost(400)) {
                        val s = arr.optString(i, "").trim()
                        if (s.isNotEmpty() && s.length <= 32) add(s)
                    }
                }.distinct()
            }
        }
        if (trimmed.startsWith("{")) {
            runCatching {
                val obj = JSONObject(trimmed)
                val arr = obj.optJSONArray("symbols")
                if (arr != null) {
                    return buildList {
                        for (i in 0 until arr.length().coerceAtMost(400)) {
                            val s = arr.optString(i, "").trim()
                            if (s.isNotEmpty() && s.length <= 32) add(s)
                        }
                    }.distinct()
                }
                val tabsArr = obj.optJSONArray("tabs")
                if (tabsArr != null) {
                    return parseTabArray(tabsArr).flatMap { it.symbols }.distinct().take(400)
                }
            }
        }
        val hasWhitespaceOrComma = trimmed.any { it.isWhitespace() || it == ',' || it == ';' }
        val items = if (hasWhitespaceOrComma) {
            trimmed.split(Regex("[\\s,;]+")).map { it.trim() }.filter { it.isNotEmpty() }
        } else if (splitClustersWhenNoSeparator) {
            val it = BreakIterator.getCharacterInstance()
            it.setText(trimmed)
            buildList {
                var start = it.first()
                var end = it.next()
                while (end != BreakIterator.DONE) {
                    val cluster = trimmed.substring(start, end).trim()
                    if (cluster.isNotEmpty()) add(cluster)
                    start = end
                    end = it.next()
                }
            }
        } else {
            listOf(trimmed)
        }
        return items.filter { it.length <= 32 }.distinct().take(400)
    }

    fun parseImportedTabsIfStructured(raw: String): List<CustomSymbolTab>? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return null
        return runCatching {
            if (trimmed.startsWith("{")) {
                val obj = JSONObject(trimmed)
                val arr = obj.optJSONArray("tabs") ?: return null
                parseTabArray(arr).takeIf { it.isNotEmpty() }
            } else {
                val arr = JSONArray(trimmed)
                if (arr.length() > 0 && arr.optJSONObject(0) != null) parseTabArray(arr).takeIf { it.isNotEmpty() } else null
            }
        }.getOrNull()
    }

    private fun parseTabArray(arr: JSONArray): List<CustomSymbolTab> = buildList {
        for (i in 0 until arr.length().coerceAtMost(30)) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("name", "").trim().take(24)
            if (name.isEmpty()) continue
            val id = obj.optString("id", "").trim().ifEmpty { "cstab_${UUID.randomUUID().toString().take(8)}" }
            val symArr = obj.optJSONArray("symbols")
            val syms = if (symArr != null) {
                buildList {
                    for (j in 0 until symArr.length().coerceAtMost(400)) {
                        val s = symArr.optString(j, "").trim()
                        if (s.isNotEmpty() && s.length <= 32) add(s)
                    }
                }.distinct()
            } else emptyList()
            add(CustomSymbolTab(id = id, name = name, symbols = syms))
        }
    }

    fun decodeTabsJson(json: String): List<CustomSymbolTab> {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) return DEFAULT_TABS
        return runCatching {
            if (trimmed.startsWith("{")) {
                val obj = JSONObject(trimmed)
                val arr = obj.optJSONArray("tabs") ?: return DEFAULT_TABS
                parseTabArray(arr).ifEmpty { DEFAULT_TABS }
            } else if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                if (arr.length() == 0) return DEFAULT_TABS
                if (arr.optJSONObject(0) != null) {
                    parseTabArray(arr).ifEmpty { DEFAULT_TABS }
                } else {
                    val flat = buildList {
                        for (i in 0 until arr.length().coerceAtMost(400)) {
                            val s = arr.optString(i, "").trim()
                            if (s.isNotEmpty()) add(s)
                        }
                    }.distinct()
                    if (flat.isEmpty()) DEFAULT_TABS else listOf(CustomSymbolTab("tab_my", "My Symbols", flat)) + DEFAULT_TABS
                }
            } else DEFAULT_TABS
        }.getOrDefault(DEFAULT_TABS)
    }

    private fun escapeJsonString(s: String): String = buildString(s.length + 2) {
        append('"')
        for (ch in s) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
        append('"')
    }

    fun encodeTabsJson(tabs: List<CustomSymbolTab>): String = buildString {
        append("{\"tabs\":[")
        tabs.take(30).forEachIndexed { idx, tab ->
            if (idx > 0) append(',')
            append("{\"id\":")
            append(escapeJsonString(tab.id))
            append(",\"name\":")
            append(escapeJsonString(tab.name.trim().ifEmpty { "Tab ${idx + 1}" }.take(24)))
            append(",\"symbols\":")
            append(encodeJson(tab.symbols))
            append('}')
        }
        append("]}")
    }

    fun encodeJson(symbols: List<String>): String =
        symbols.distinct().take(400).joinToString(prefix = "[", postfix = "]", separator = ",") { escapeJsonString(it) }

    fun createTab(tabs: List<CustomSymbolTab>, rawName: String): Pair<List<CustomSymbolTab>, CustomSymbolTab> {
        val clean = rawName.trim().ifEmpty { "Tab ${tabs.size + 1}" }.take(24)
        val created = CustomSymbolTab(name = clean, symbols = emptyList())
        return (tabs + created) to created
    }

    fun deleteTab(tabs: List<CustomSymbolTab>, tabId: String): List<CustomSymbolTab> {
        if (tabs.size <= 1) return tabs
        return tabs.filterNot { it.id == tabId }.ifEmpty { DEFAULT_TABS }
    }

    fun addSymbolsFromBatch(tabs: List<CustomSymbolTab>, tabId: String, rawBatch: String): List<CustomSymbolTab> {
        val parsed = parseImportedSymbols(rawBatch, splitClustersWhenNoSeparator = true)
        if (parsed.isEmpty()) return tabs
        return tabs.map { t ->
            if (t.id == tabId) t.copy(symbols = (t.symbols + parsed).distinct().take(400)) else t
        }
    }

    fun removeSymbol(tabs: List<CustomSymbolTab>, tabId: String, symbol: String): List<CustomSymbolTab> =
        tabs.map { t ->
            if (t.id == tabId) t.copy(symbols = t.symbols.filterNot { it == symbol }) else t
        }
}

object TextStyleTransformer {
    private const val SMALL_CAPS_MAP = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ"
    private val SQUID_GEOMETRIC_MAP = mapOf(
        'A' to "△", 'a' to "ᴀ", 'B' to "Ƀ", 'b' to "ʙ", 'C' to "ᑕ", 'c' to "ᴄ",
        'D' to "▷", 'd' to "ᴅ", 'E' to "☰", 'e' to "ᴇ", 'F' to "ꜰ", 'f' to "ꜰ",
        'G' to "ɢ", 'g' to "ɢ", 'H' to "ʜ", 'h' to "ʜ", 'I' to "ɪ", 'i' to "ɪ",
        'J' to "ᴊ", 'j' to "ᴊ", 'K' to "ᴋ", 'k' to "ᴋ", 'L' to "ʟ", 'l' to "ʟ",
        'M' to "ϻ", 'm' to "ϻ", 'N' to "ɴ", 'n' to "ɴ", 'O' to "◯", 'o' to "◯",
        'P' to "ᴘ", 'p' to "ᴘ", 'Q' to "Ǫ", 'q' to "ǫ", 'R' to "ʀ", 'r' to "ʀ",
        'S' to "Տ", 's' to "ꜱ", 'T' to "ᴛ", 't' to "ᴛ", 'U' to "ᴜ", 'u' to "ᴜ",
        'V' to "▽", 'v' to "ᴠ", 'W' to "ᴡ", 'w' to "ᴡ", 'X' to "✕", 'x' to "✕",
        'Y' to "ʏ", 'y' to "ʏ", 'Z' to "ᴢ", 'z' to "ᴢ",
        '0' to "◯", '1' to "Ⅰ", '2' to "Ⅱ", '3' to "Ⅲ", '4' to "Ⅳ"
    )
    private const val SUPERSCRIPT_LOWER_MAP = "ᵃᵇᶜᵈᵉᶠᵍʰⁱʲᵏˡᵐⁿᵒᵖqʳˢᵗᵘᵛʷˣʸᶻ"
    private const val SUPERSCRIPT_UPPER_MAP = "ᴬᴮᶜᴰᴱᶠᴳᴴᴵᴶᴷᴸᴹᴺᴼᴾQᴿˢᵀᵁⱽᵂˣʸᶻ"
    private const val SUPERSCRIPT_DIGIT_MAP = "⁰¹²³⁴⁵⁶⁷⁸⁹"
    private val DOUBLE_STRUCK_UPPER_EXCEPTIONS = mapOf('C' to 0x2102, 'H' to 0x210D, 'N' to 0x2115, 'P' to 0x2119, 'Q' to 0x211A, 'R' to 0x211D, 'Z' to 0x2124)
    private val FRAKTUR_UPPER_EXCEPTIONS = mapOf('C' to 0x212D, 'H' to 0x210C, 'I' to 0x2111, 'R' to 0x211C, 'Z' to 0x2128)
    private val SCRIPT_UPPER_EXCEPTIONS = mapOf('B' to 0x212C, 'E' to 0x2130, 'F' to 0x2131, 'H' to 0x210B, 'I' to 0x2110, 'L' to 0x2112, 'M' to 0x2133, 'R' to 0x211B)
    private val SCRIPT_LOWER_EXCEPTIONS = mapOf('e' to 0x212F, 'g' to 0x210A, 'o' to 0x2134)

    fun isStyleActive(styleId: String?): Boolean =
        !styleId.isNullOrBlank() && !styleId.equals(UnicodeTextStyle.NORMAL.id, ignoreCase = true)

    fun resolveLabel(styleId: String?, customStyles: List<CustomTextStyleDef>): String {
        customStyles.firstOrNull { it.id == styleId }?.let { return it.name }
        return UnicodeTextStyle.fromId(styleId).label
    }

    fun transformById(
        input: String,
        styleId: String?,
        customStyles: List<CustomTextStyleDef>,
        wrapEdges: Boolean = false
    ): String {
        if (input.isEmpty()) return input
        val custom = customStyles.firstOrNull { it.id == styleId }
        if (custom != null) return custom.transform(input, wrapEdges = wrapEdges)
        return transform(input, UnicodeTextStyle.fromId(styleId))
    }

    fun transform(input: String, style: UnicodeTextStyle): String {
        if (input.isEmpty() || style == UnicodeTextStyle.NORMAL) return input
        val sb = StringBuilder(input.length * 2)
        for (ch in input) {
            when (style) {
                UnicodeTextStyle.NORMAL -> sb.append(ch)
                UnicodeTextStyle.SMALL_CAPS -> sb.append(if (ch in 'a'..'z') SMALL_CAPS_MAP[ch - 'a'] else ch)
                UnicodeTextStyle.GEOMETRIC_SQUID -> sb.append(SQUID_GEOMETRIC_MAP[ch] ?: ch)
                UnicodeTextStyle.BOLD_SERIF -> appendMapped(sb, ch, 0x1D400, 0x1D41A, 0x1D7CE)
                UnicodeTextStyle.BOLD_SANS -> appendMapped(sb, ch, 0x1D5D4, 0x1D5EE, 0x1D7EC)
                UnicodeTextStyle.ITALIC -> if (ch == 'h') sb.appendCodePoint(0x210E) else appendMapped(sb, ch, 0x1D434, 0x1D44E, null)
                UnicodeTextStyle.BOLD_ITALIC -> appendMapped(sb, ch, 0x1D468, 0x1D482, null)
                UnicodeTextStyle.SCRIPT -> when {
                    ch in SCRIPT_UPPER_EXCEPTIONS -> sb.appendCodePoint(SCRIPT_UPPER_EXCEPTIONS.getValue(ch))
                    ch in SCRIPT_LOWER_EXCEPTIONS -> sb.appendCodePoint(SCRIPT_LOWER_EXCEPTIONS.getValue(ch))
                    else -> appendMapped(sb, ch, 0x1D49C, 0x1D4B6, null)
                }
                UnicodeTextStyle.BOLD_SCRIPT -> appendMapped(sb, ch, 0x1D4D0, 0x1D4EA, null)
                UnicodeTextStyle.FRAKTUR -> if (ch in FRAKTUR_UPPER_EXCEPTIONS) sb.appendCodePoint(FRAKTUR_UPPER_EXCEPTIONS.getValue(ch)) else appendMapped(sb, ch, 0x1D504, 0x1D51E, null)
                UnicodeTextStyle.MONOSPACE -> appendMapped(sb, ch, 0x1D670, 0x1D68A, 0x1D7F6)
                UnicodeTextStyle.DOUBLE_STRUCK -> if (ch in DOUBLE_STRUCK_UPPER_EXCEPTIONS) sb.appendCodePoint(DOUBLE_STRUCK_UPPER_EXCEPTIONS.getValue(ch)) else appendMapped(sb, ch, 0x1D538, 0x1D552, 0x1D7D8)
                UnicodeTextStyle.SQUARED -> {
                    val up = ch.uppercaseChar()
                    if (up in 'A'..'Z') sb.appendCodePoint(0x1F130 + (up - 'A')) else sb.append(ch)
                }
                UnicodeTextStyle.BOXED -> {
                    val up = ch.uppercaseChar()
                    if (up in 'A'..'Z') sb.appendCodePoint(0x1F170 + (up - 'A')) else sb.append(ch)
                }
                UnicodeTextStyle.CIRCLED -> when (ch) {
                    in 'A'..'Z' -> sb.appendCodePoint(0x24B6 + (ch - 'A'))
                    in 'a'..'z' -> sb.appendCodePoint(0x24D0 + (ch - 'a'))
                    '0' -> sb.appendCodePoint(0x24EA)
                    in '1'..'9' -> sb.appendCodePoint(0x2460 + (ch - '1'))
                    else -> sb.append(ch)
                }
                UnicodeTextStyle.SUPERSCRIPT -> when (ch) {
                    in 'a'..'z' -> sb.append(SUPERSCRIPT_LOWER_MAP[ch - 'a'])
                    in 'A'..'Z' -> sb.append(SUPERSCRIPT_UPPER_MAP[ch - 'A'])
                    in '0'..'9' -> sb.append(SUPERSCRIPT_DIGIT_MAP[ch - '0'])
                    else -> sb.append(ch)
                }
                UnicodeTextStyle.STRIKE -> {
                    sb.append(ch)
                    if (!ch.isWhitespace()) sb.append('\u0336')
                }
                UnicodeTextStyle.UNDERLINE -> {
                    sb.append(ch)
                    if (!ch.isWhitespace()) sb.append('\u0332')
                }
                UnicodeTextStyle.FULLWIDTH -> when (ch) {
                    in '!'..'~' -> sb.appendCodePoint(0xFF01 + (ch - '!'))
                    ' ' -> sb.append('\u3000')
                    else -> sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    private fun appendMapped(sb: StringBuilder, ch: Char, upperBase: Int, lowerBase: Int, digitBase: Int?) {
        when {
            ch in 'A'..'Z' -> sb.appendCodePoint(upperBase + (ch - 'A'))
            ch in 'a'..'z' -> sb.appendCodePoint(lowerBase + (ch - 'a'))
            ch in '0'..'9' && digitBase != null -> sb.appendCodePoint(digitBase + (ch - '0'))
            else -> sb.append(ch)
        }
    }
}

object ZaswixExtrasStore {
    private const val PREF_STYLE_ID = "zaswix_active_text_style"
    private const val PREF_CUSTOM_STYLES = "zaswix_custom_text_styles"
    private const val PREF_SYMBOL_TABS = "zaswix_custom_symbol_tabs"
    private const val PREF_ACTIVE_SYMBOL_TAB = "zaswix_active_symbol_tab"
    private const val PREF_SELECTION_GESTURES = "zaswix_selection_gestures"
    private const val PREF_SELECTION_TIMEOUT_MS = "zaswix_selection_timeout_ms"
    private const val PREF_HINT_COLOR = "zaswix_hint_color"
    private const val PREF_HINT_SIZE_SP = "zaswix_hint_size_sp"
    private const val PREF_POPUP_BG_COLOR = "zaswix_popup_bg_color"
    private const val PREF_POPUP_TEXT_COLOR = "zaswix_popup_text_color"
    private const val PREF_COLOR_WHEEL_ALWAYS = "zaswix_color_wheel"
    private const val PREF_LANDSCAPE_BG_VER = "zaswix_bg_landscape_version"
    private const val PREF_LANDSCAPE_BG_VIDEO = "zaswix_bg_landscape_video"

    const val BG_IMAGE_LANDSCAPE_FILENAME = "keyboard_background_land.png"
    const val BG_VIDEO_LANDSCAPE_FILENAME = "keyboard_background_land.video"

    private fun p(context: Context) = KeyboardPrefs.prefs(context)

    fun activeStyleId(context: Context): String =
        p(context).getString(PREF_STYLE_ID, UnicodeTextStyle.NORMAL.id) ?: UnicodeTextStyle.NORMAL.id

    fun setActiveStyleId(context: Context, id: String) =
        KeyboardPrefs.edit(context) { putString(PREF_STYLE_ID, id) }

    fun customStyles(context: Context): List<CustomTextStyleDef> =
        CustomTextStyleDef.decodeList(p(context).getString(PREF_CUSTOM_STYLES, "") ?: "")

    fun saveCustomStyles(context: Context, styles: List<CustomTextStyleDef>) =
        KeyboardPrefs.edit(context) { putString(PREF_CUSTOM_STYLES, CustomTextStyleDef.encodeList(styles)) }

    fun symbolTabs(context: Context): List<CustomSymbolTab> =
        CustomSymbolsHelper.decodeTabsJson(p(context).getString(PREF_SYMBOL_TABS, "") ?: "")

    fun saveSymbolTabs(context: Context, tabs: List<CustomSymbolTab>) =
        KeyboardPrefs.edit(context) { putString(PREF_SYMBOL_TABS, CustomSymbolsHelper.encodeTabsJson(tabs)) }

    fun activeSymbolTabId(context: Context): String =
        p(context).getString(PREF_ACTIVE_SYMBOL_TAB, "tab_stars") ?: "tab_stars"

    fun setActiveSymbolTabId(context: Context, id: String) =
        KeyboardPrefs.edit(context) { putString(PREF_ACTIVE_SYMBOL_TAB, id) }

    fun selectionGesturesEnabled(context: Context): Boolean =
        p(context).getBoolean(PREF_SELECTION_GESTURES, false)

    fun setSelectionGesturesEnabled(context: Context, on: Boolean) =
        KeyboardPrefs.edit(context) { putBoolean(PREF_SELECTION_GESTURES, on) }

    fun selectionTapTimeoutMs(context: Context): Int =
        p(context).getInt(PREF_SELECTION_TIMEOUT_MS, 320).coerceIn(200, 500)

    fun setSelectionTapTimeoutMs(context: Context, ms: Int) =
        KeyboardPrefs.edit(context) { putInt(PREF_SELECTION_TIMEOUT_MS, ms.coerceIn(200, 500)) }

    fun hintColor(context: Context): Int = p(context).getInt(PREF_HINT_COLOR, 0)
    fun setHintColor(context: Context, argb: Int) = KeyboardPrefs.edit(context) { putInt(PREF_HINT_COLOR, argb) }

    fun hintSizeSp(context: Context): Float = p(context).getFloat(PREF_HINT_SIZE_SP, 9f).coerceIn(7f, 16f)
    fun setHintSizeSp(context: Context, sp: Float) = KeyboardPrefs.edit(context) { putFloat(PREF_HINT_SIZE_SP, sp.coerceIn(7f, 16f)) }

    fun popupBgColor(context: Context): Int = p(context).getInt(PREF_POPUP_BG_COLOR, 0)
    fun setPopupBgColor(context: Context, argb: Int) = KeyboardPrefs.edit(context) { putInt(PREF_POPUP_BG_COLOR, argb) }

    fun popupTextColor(context: Context): Int = p(context).getInt(PREF_POPUP_TEXT_COLOR, 0)
    fun setPopupTextColor(context: Context, argb: Int) = KeyboardPrefs.edit(context) { putInt(PREF_POPUP_TEXT_COLOR, argb) }

    fun landscapeBgVersion(context: Context): Long = p(context).getLong(PREF_LANDSCAPE_BG_VER, 0L)
    fun landscapeBgIsVideo(context: Context): Boolean = p(context).getBoolean(PREF_LANDSCAPE_BG_VIDEO, false)

    fun setLandscapeBg(context: Context, video: Boolean) = KeyboardPrefs.edit(context) {
        putBoolean(PREF_LANDSCAPE_BG_VIDEO, video)
        putLong(PREF_LANDSCAPE_BG_VER, System.currentTimeMillis())
        java.io.File(context.filesDir, if (video) BG_IMAGE_LANDSCAPE_FILENAME else BG_VIDEO_LANDSCAPE_FILENAME).delete()
    }

    fun clearLandscapeBg(context: Context) = KeyboardPrefs.edit(context) {
        java.io.File(context.filesDir, BG_IMAGE_LANDSCAPE_FILENAME).delete()
        java.io.File(context.filesDir, BG_VIDEO_LANDSCAPE_FILENAME).delete()
        remove(PREF_LANDSCAPE_BG_VER)
        remove(PREF_LANDSCAPE_BG_VIDEO)
    }
}
