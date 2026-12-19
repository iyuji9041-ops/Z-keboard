package com.expressive.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** A typo of a frequent word stays corrected after a single rejection or a couple of types. */
class LearnedTypoTest {
    @Test
    fun typoOfFrequentWordStaysCorrected() {
        val en = Languages.EN
        val dict = File("src/main/assets/dict/en.txt").readLines().map { it.trim() }.filter { it.isNotEmpty() && it != "recieve" }
        WordPredictorEngine.installDictionary(en, dict, emptyList(), emptyMap())
        WordPredictorEngine.clearUserData()
        assertEquals("receive", WordPredictorEngine.autoCorrectionFor("recieve", en, "NORMAL"))
        repeat(3) { WordPredictorEngine.learn(en, "", "recieve") }
        WordPredictorEngine.rejectCorrection(en, "recieve")
        assertNull(WordPredictorEngine.autoCorrectionFor("recieve", en, "NORMAL"))
        WordPredictorEngine.clearRejections()
        assertEquals("receive", WordPredictorEngine.autoCorrectionFor("recieve", en, "NORMAL"))
        repeat(WordPredictorEngine.LEARNED_TYPO) { WordPredictorEngine.learn(en, "", "recieve") }
        assertNull(WordPredictorEngine.autoCorrectionFor("recieve", en, "NORMAL"))
        WordPredictorEngine.clearUserData()
    }
}
