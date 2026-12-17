package com.shunkan.app.domain

object ReadingEvaluator {

    /**
     * Checks whether [userInput] matches any accepted kunyomi or onyomi reading.
     * Normalizes whitespace, separator dots/hyphens, and converts Katakana to Hiragana.
     */
    fun isCorrect(
        userInput: String,
        kunyomi: List<String>,
        onyomi: List<String>
    ): Boolean {
        val normalizedInput = normalizeReading(userInput)
        if (normalizedInput.isBlank()) return false

        val accepted = (kunyomi + onyomi)
            .map { normalizeReading(it) }
            .filter { it.isNotBlank() }

        return accepted.any { it == normalizedInput }
    }

    fun normalizeReading(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw.trim()) {
            when {
                ch.isWhitespace() || ch == '\u3000' || ch == '.' || ch == '-' || ch == '・' -> {}
                ch in '\u30A1'..'\u30F6' -> sb.append((ch.code - 0x60).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
