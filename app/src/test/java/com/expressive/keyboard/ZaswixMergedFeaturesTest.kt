package com.expressive.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ZaswixMergedFeaturesTest {

    @Test
    fun textStyleTransformsAndCustomStylesWork() {
        val smallCaps = TextStyleTransformer.transform("Zaswix", UnicodeTextStyle.SMALL_CAPS)
        assertEquals("Zᴀꜱᴡɪx", smallCaps)

        val squid = TextStyleTransformer.transform("SQUID", UnicodeTextStyle.GEOMETRIC_SQUID)
        assertEquals("ՏǪᴜɪ▷", squid)
        assertEquals("Տǫᴜɪ▷", TextStyleTransformer.transform("SqUiD", UnicodeTextStyle.GEOMETRIC_SQUID))

        val bold = TextStyleTransformer.transform("Ab1", UnicodeTextStyle.BOLD_SERIF)
        assertEquals("𝐀𝐛𝟏", bold)

        val custom = CustomTextStyleDef(
            id = "custom_test",
            name = "MyMix",
            baseStyleId = UnicodeTextStyle.SMALL_CAPS.id,
            lowerTokens = listOf("α", "β")
        )
        assertEquals("αβᴄ", custom.transform("abc"))
    }

    @Test
    fun customSymbolsTabsAndBatchImportRoundTrip() {
        val defaults = CustomSymbolsHelper.DEFAULT_TABS
        assertTrue(defaults.size >= 4)

        val (withNewTab, created) = CustomSymbolsHelper.createTab(defaults, "Custom Stars")
        assertEquals(defaults.size + 1, withNewTab.size)

        val withSyms = CustomSymbolsHelper.addSymbolsFromBatch(withNewTab, created.id, "★ ☆ ✦ ☆")
        val updatedTab = withSyms.first { it.id == created.id }
        assertEquals(listOf("★", "☆", "✦"), updatedTab.symbols)

        val afterRemove = CustomSymbolsHelper.removeSymbol(withSyms, created.id, "☆")
        assertEquals(listOf("★", "✦"), afterRemove.first { it.id == created.id }.symbols)

        val json = CustomSymbolsHelper.encodeTabsJson(afterRemove)
        val decoded = CustomSymbolsHelper.decodeTabsJson(json)
        assertEquals(afterRemove.size, decoded.size)
        assertEquals(listOf("★", "✦"), decoded.first { it.id == created.id }.symbols)

        val afterDelete = CustomSymbolsHelper.deleteTab(decoded, created.id)
        assertEquals(defaults.size, afterDelete.size)
    }

    @Test
    fun colorWheelMathCoversPureRedAndRoundTrips() {
        val pureRed = ZaswixColorWheelMath.hsvToArgb(0f, 1f, 1f, 1f)
        assertEquals(0xFFFF0000L, pureRed)

        val green = ZaswixColorWheelMath.hsvToArgb(120f, 1f, 1f, 1f)
        assertEquals(0xFF00FF00L, green)

        val roundTrip = ZaswixColorWheelMath.argbToHsv(pureRed)
        assertEquals(0f, roundTrip[0], 0.5f)
        assertEquals(1f, roundTrip[1], 0.01f)
        assertEquals(1f, roundTrip[2], 0.01f)
    }

    @Test
    fun selectionBoundariesHandleEnglishHindiOdiaEmojiNewlines() {
        // English word around cursor
        val r1 = SelectionBoundaryHelper.findWordRange("Hello wor", "ld!")
        assertEquals(6..11, r1)

        // Hindi word around cursor
        val hindi = "नमस्ते "
        val r2 = SelectionBoundaryHelper.findWordRange(hindi + "भार", "त देश")
        assertNotNull(r2)
        assertEquals("भारत", (hindi + "भारत देश").substring(r2!!.first, r2.last))

        // Odia word
        val r3 = SelectionBoundaryHelper.findWordRange("ଶୁଭ ", "ସକାଳ")
        assertNotNull(r3)
        assertEquals("ସକାଳ", "ଶୁଭ ସକାଳ".substring(r3!!.first, r3.last))

        // Line boundary across newline
        val r4 = SelectionBoundaryHelper.findLineRange("line one\nsec", "ond line\nthird")
        assertEquals(9..20, r4)

        // Emoji single word selection
        val r5 = SelectionBoundaryHelper.findWordRange("Hi 🚀", " ok")
        assertNotNull(r5)
        assertEquals("🚀", "Hi 🚀 ok".substring(r5!!.first, r5.last))

        assertNull(SelectionBoundaryHelper.findWordRange("", ""))
    }

    @Test
    fun customSoundSlotMappingsAndEditHistoryWork() {
        assertEquals(ZaswixSoundSlot.SPACE, ZaswixSoundSlot.forKey(KeyType.SPACE))
        assertEquals(ZaswixSoundSlot.DELETE, ZaswixSoundSlot.forKey(KeyType.BACKSPACE))
        assertEquals(ZaswixSoundSlot.ENTER, ZaswixSoundSlot.forKey(KeyType.ENTER))
        assertEquals(ZaswixSoundSlot.SHIFT, ZaswixSoundSlot.forKey(KeyType.SHIFT))
        assertEquals(ZaswixSoundSlot.MODIFIER, ZaswixSoundSlot.forKey(KeyType.GLOBE))
        assertEquals(ZaswixSoundSlot.PRESS, ZaswixSoundSlot.forKey(KeyType.CHARACTER))
        assertEquals("space", ZaswixCustomSounds.normalizeKeyLabel("  SPACE "))

        val hist = EditHistoryManager()
        hist.recordInsert("hi", 0)
        hist.recordReplace("hi", "hello", 0)
        assertEquals(2, hist.undoSize)

        val op1 = hist.popUndo()
        assertEquals(EditOpType.REPLACE, op1?.type)
        assertEquals("hi", op1?.previousText)
        assertEquals(1, hist.redoSize)

        val op2 = hist.popRedo()
        assertEquals("hello", op2?.text)

        hist.clear()
        assertEquals(0, hist.undoSize)
        assertEquals(0, hist.redoSize)
    }

    @Test
    fun phase3RussianRemovedHinglishAndCleanedDictionaries() {
        assertNull(Languages.byId("ru"))
        assertEquals("en,en-in", KeyboardSettings().languages)
        val hinglishLang = Languages.byId("en-in")
        assertNotNull(hinglishLang)
        assertEquals("hinglish", hinglishLang?.dict)
        assertEquals("HING", hinglishLang?.label)

        val enFile = File("src/main/assets/dict/en.txt")
        if (enFile.exists()) {
            val enWords = enFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }
            assertTrue(enWords.size >= 40_000)
            val enSet = enWords.toHashSet()
            assertFalse("cg" in enSet)
            assertFalse("ck" in enSet)
            assertFalse("xx" in enSet)
            assertFalse("eitan" in enSet)
            assertTrue("the" in enSet)
            assertTrue("receive" in enSet)

            val enMore = File("src/main/assets/dict/en_more.txt")
            if (enMore.exists()) {
                val rare = enMore.readLines().mapNotNull { l -> l.substringBefore(' ').trim().takeIf { it.isNotEmpty() } }.toHashSet()
                assertFalse("eitan" in rare)
            }
        }

        val hingFile = File("src/main/assets/dict/hinglish.txt")
        if (hingFile.exists()) {
            val hWords = hingFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }
            assertTrue(hWords.size >= 10_000)
            assertTrue("lekin" in hWords)
            assertTrue("nahi" in hWords)
        }

        val biFile = File("src/main/assets/dict/hinglish_bi.txt")
        if (biFile.exists()) {
            val bi = BigramModel(biFile.readLines().filter { it.isNotBlank() })
            assertTrue(bi.known("aaj"))
        }

        val hiPack = File("src/main/assets/langpacks/hi.zblang")
        if (hiPack.exists()) {
            val parsed = hiPack.inputStream().use { Dictionaries.parseZblangArchive(it) }
            assertEquals("hi", parsed.code)
            assertTrue(parsed.words.size > 10_000)
        }
    }

    @Test
    fun phase3CleanedEnglishAutocorrectAndBilingualHinglish() {
        val enFile = File("src/main/assets/dict/en.txt")
        val hingFile = File("src/main/assets/dict/hinglish.txt")
        if (!enFile.exists() || !hingFile.exists()) return
        val enWords = enFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }
        val hWords = hingFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }
        val en = Languages.EN
        val hing = Languages.byId("en-in")!!
        WordPredictorEngine.installDictionary(en, enWords)
        WordPredictorEngine.installDictionary(hing, hWords)

        assertEquals("the", WordPredictorEngine.autoCorrectionFor("teh", en, "NORMAL"))
        val snap = WordPredictorEngine.predict("eit", "", null, en, false)
        val chips = snap?.chips?.map { it.displayText.lowercase() }.orEmpty()
        assertFalse("eitan" in chips)
        assertTrue("either" in chips)
    }
}
