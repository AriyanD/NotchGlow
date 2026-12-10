package app.notchglow.data

import java.text.Normalizer
import java.util.Locale

/**
 * Normalizes display names without using notification message content.
 * Compatibility forms, punctuation, invisible formatting marks and spacing
 * differences are normalized while the actual words remain intact.
 */
internal object ContactNameMatcher {
    private val separators = Regex("[\\p{P}\\p{S}\\p{Cf}]+")
    private val whitespace = Regex("\\s+")

    fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT)
        .replace(separators, " ")
        .replace(whitespace, " ")
        .trim()
}
