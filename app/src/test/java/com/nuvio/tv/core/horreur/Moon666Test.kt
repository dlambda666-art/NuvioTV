package com.nuvio.tv.core.horreur

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 5/12 : la vraie lune (phases réelles connues) et l'épitaphe. */
class Moon666Test {
    private fun utc(s: String) = java.time.Instant.parse(s).toEpochMilli()

    @Test fun `nouvelle lune de l'eclipse du 8 avril 2024`() {
        val p = Moon666.phase(utc("2024-04-08T18:21:00Z"))
        assertTrue("$p", p < 0.02f || p > 0.98f)
    }

    @Test fun `pleine lune du 18 septembre 2024 - le loup hurle`() {
        assertEquals(0.5f, Moon666.phase(utc("2024-09-18T02:34:00Z")), 0.02f)
        assertTrue(Moon666.isFull(utc("2024-09-18T02:34:00Z")))
    }

    @Test fun `pleine lune de Noel 2026 et pas le 5 decembre`() {
        assertTrue(Moon666.isFull(utc("2026-12-24T01:00:00Z")))
        assertFalse(Moon666.isFull(utc("2026-12-05T06:00:00Z")))
        assertEquals("dernier croissant", Moon666.name(Moon666.phase(utc("2026-12-05T06:00:00Z"))))
    }

    @Test fun `eclairage - nouvelle lune 0, pleine lune 1`() {
        assertEquals(0f, Moon666.illumination(0f), 0.001f)
        assertEquals(1f, Moon666.illumination(0.5f), 0.001f)
        assertEquals(0.5f, Moon666.illumination(0.25f), 0.001f)
    }

    @Test fun `epitaphe - film, episode, rien`() {
        val day = utc("2026-12-04T21:00:00Z")
        val film = Epitaphe666.lines("Fallout||$day")!!
        assertEquals("R.I.P.", film[0]); assertEquals("Fallout", film[1]); assertTrue(film[2].startsWith("† 4 décembre 2026"))
        val ep = Epitaphe666.lines("La Quatrième Dimension|S05E01|$day")!!
        assertEquals("S05E01", ep[2])
        assertNull(Epitaphe666.lines(null))
        assertNull(Epitaphe666.lines("|S01E01|$day"))
    }
}
