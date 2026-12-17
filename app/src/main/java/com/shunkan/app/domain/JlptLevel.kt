package com.shunkan.app.domain

/**
 * JLPT proficiency levels ordered from easiest (N5) to hardest (N1).
 */
enum class JlptLevel(val dbValue: String, val displayName: String) {
    N5("n5", "N5"),
    N4("n4", "N4"),
    N3("n3", "N3"),
    N2("n2", "N2"),
    N1("n1", "N1");

    /**
     * Returns the immediately easier level, or null for [N5].
     */
    fun previous(): JlptLevel? = when (this) {
        N5 -> null
        N4 -> N5
        N3 -> N4
        N2 -> N3
        N1 -> N2
    }

    /**
     * Returns all levels easier than this one (empty for [N5]).
     */
    fun allBelow(): List<JlptLevel> = when (this) {
        N5 -> emptyList()
        N4 -> listOf(N5)
        N3 -> listOf(N5, N4)
        N2 -> listOf(N5, N4, N3)
        N1 -> listOf(N5, N4, N3, N2)
    }

    companion object {
        fun fromString(value: String): JlptLevel =
            entries.firstOrNull { it.dbValue.equals(value.trim(), ignoreCase = true) } ?: N5
    }
}
