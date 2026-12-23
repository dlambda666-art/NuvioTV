package com.nuvio.tv.core.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackerNews666Test {
    @Test
    fun `18-12 nouveautes des trackers - film en VF sure 1080p garde, le reste ecarte`() {
        val sucre = TrackerNews666.parse("Le.Sucre.De.La.Vie.2026.FRENCH.1080p.WEB.H264-XXX")!!
        assertEquals("Le Sucre De La Vie", sucre.title)
        assertEquals(2026, sucre.year)
        assertEquals("Soy", TrackerNews666.parse("Soy (2026) MULTi VFF 2160p WEB-DL")?.title)
        assertNull(TrackerNews666.parse("Film.2026.VOSTFR.1080p.WEB"))               // VOSTFR seul
        assertNull(TrackerNews666.parse("Film.2026.FRENCH.720p.WEB"))                // 720p
        assertNull(TrackerNews666.parse("Film.2026.FRENCH.HDCAM.1080p"))             // version cinéma
        assertNull(TrackerNews666.parse("Serie.S01E03.FRENCH.1080p.WEB"))            // série
        assertNull(TrackerNews666.parse("Film.2026.ENGLISH.1080p.WEB"))              // pas de VF
        assertTrue(TrackerNews666.isNew(sucre, 2026))
        assertFalse(TrackerNews666.isNew(TrackerNews666.parse("The.Game.1997.FRENCH.2160p.UHD")!!, 2026))
    }

    @Test
    fun `19-12 nouveautes des trackers - zero romance, ni documentaire, teléfilm ou animation`() {
        assertTrue(VfWatcher666.excludedGenres666(org.json.JSONArray("[18,10749]")))
        assertTrue(VfWatcher666.excludedGenres666(org.json.JSONArray("[16,35]")))
        assertFalse(VfWatcher666.excludedGenres666(org.json.JSONArray("[27,53]")))
        // 23/12 : drame pur (Le Sucre de la vie) écarté, drame d'horreur ou thriller gardé
        assertTrue(VfWatcher666.excludedGenres666(org.json.JSONArray("[18]")))
        assertTrue(VfWatcher666.excludedGenres666(org.json.JSONArray("[18,35]")))
        assertFalse(VfWatcher666.excludedGenres666(org.json.JSONArray("[18,27]")))
        assertFalse(VfWatcher666.excludedGenres666(org.json.JSONArray("[18,53,80]")))
        assertFalse(VfWatcher666.excludedGenres666(null))
    }
}
