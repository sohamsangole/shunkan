package com.shunkan.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JlptLevelTest {

    @Test
    fun previousReturnsExpectedLevel() {
        assertNull(JlptLevel.N5.previous())
        assertEquals(JlptLevel.N5, JlptLevel.N4.previous())
        assertEquals(JlptLevel.N4, JlptLevel.N3.previous())
        assertEquals(JlptLevel.N3, JlptLevel.N2.previous())
        assertEquals(JlptLevel.N2, JlptLevel.N1.previous())
    }

    @Test
    fun allBelowReturnsAllLowerLevels() {
        assertEquals(emptyList<JlptLevel>(), JlptLevel.N5.allBelow())
        assertEquals(listOf(JlptLevel.N5), JlptLevel.N4.allBelow())
        assertEquals(listOf(JlptLevel.N5, JlptLevel.N4), JlptLevel.N3.allBelow())
        assertEquals(listOf(JlptLevel.N5, JlptLevel.N4, JlptLevel.N3), JlptLevel.N2.allBelow())
        assertEquals(
            listOf(JlptLevel.N5, JlptLevel.N4, JlptLevel.N3, JlptLevel.N2),
            JlptLevel.N1.allBelow()
        )
    }

    @Test
    fun fromStringParsesCaseInsensitivelyAndFallsBackToN5() {
        assertEquals(JlptLevel.N5, JlptLevel.fromString("n5"))
        assertEquals(JlptLevel.N4, JlptLevel.fromString("N4"))
        assertEquals(JlptLevel.N3, JlptLevel.fromString(" n3 "))
        assertEquals(JlptLevel.N2, JlptLevel.fromString("N2"))
        assertEquals(JlptLevel.N1, JlptLevel.fromString("n1"))
        assertEquals(JlptLevel.N5, JlptLevel.fromString("unknown"))
    }
}
