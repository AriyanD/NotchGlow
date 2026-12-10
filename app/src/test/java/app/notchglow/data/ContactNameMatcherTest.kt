package app.notchglow.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ContactNameMatcherTest {
    @Test
    fun ignoresCaseAndRepeatedWhitespace() {
        assertEquals(
            ContactNameMatcher.normalize("  Alex   Morgan "),
            ContactNameMatcher.normalize("alex morgan")
        )
    }

    @Test
    fun ignoresPunctuationAndInvisibleFormattingMarks() {
        assertEquals(
            ContactNameMatcher.normalize("Alex-Morgan"),
            ContactNameMatcher.normalize("Alex\u200B Morgan")
        )
    }

    @Test
    fun normalizesCompatibilityCharacters() {
        assertEquals(
            ContactNameMatcher.normalize("Ａｌｅｘ"),
            ContactNameMatcher.normalize("Alex")
        )
    }

    @Test
    fun keepsDistinctWordsDistinct() {
        assertNotEquals(
            ContactNameMatcher.normalize("Ann"),
            ContactNameMatcher.normalize("Annual")
        )
    }
}
