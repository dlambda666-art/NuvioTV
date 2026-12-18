package com.nuvio.tv.core.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class Savoir666Test {
    @Test
    fun `18-12 un cavalier a plusieurs noms - meme cle`() {
        assertEquals(Savoir666.cavKey("Wastream MULTI666"), Savoir666.cavKey("wastream666"))
        assertEquals(Savoir666.cavKey("Lumio Salon666"), Savoir666.cavKey("lumio666"))
        assertEquals(Savoir666.cavKey("StreamFusionReborn666"), Savoir666.cavKey("streamfusion666"))
        assertTrue(Savoir666.cavKey("Comet666") != Savoir666.cavKey("Lumio Salon666"))
    }

    @Test
    fun `18-12 lien voisin et lien appris reconnus`() {
        assertEquals(50, Savoir666.neighborEpisode("↔ Ép. 50 ? · 🐎 Lumio Salon666"))
        assertEquals(50, Savoir666.neighborEpisode("↔ Appris · ép. 50 · 🐎 Lumio Salon666"))
        assertEquals(null, Savoir666.neighborEpisode("🐎 Lumio Salon666"))
        assertTrue(Savoir666.isWarned("⚠ Autre épisode ? · 🐎 StreamFusionReborn666"))
        assertFalse(Savoir666.isWarned("🐎 StreamFusionReborn666"))
    }

    @Test
    fun `18-12 cle de lien sans la marque de Frank`() {
        assertEquals(Savoir666.linkKey(null, "WWE.Raw.2026.12.15.FRENCH.1080p"), Savoir666.linkKey("lumio666", "WWE.Raw.2026.12.15.FRENCH.1080p\n🇫🇷 VF"))
        assertEquals("wwe raw 2026", Savoir666.linkKey(null, "↔ Ép. 50 ? · Wwe Raw 2026"))
    }

    @Test
    fun `18-12 heures de faiblesse - 3 ennuis sur 2 jours dans la tranche`() {
        val day = 86_400_000L
        val now = 20 * day + 20 * 3_600_000L          // jour 20, 20 h UTC
        val evening = listOf(now - day, now - day + 60_000L, now - 2 * day)   // soirs (20 h)
        val z = ZoneOffset.UTC
        assertTrue(Savoir666.weak(evening, Savoir666.band(20), now, z))
        assertFalse(Savoir666.weak(evening, Savoir666.band(9), now, z))      // pas le matin
        assertFalse(Savoir666.weak(evening.take(2), Savoir666.band(20), now, z))   // un seul jour
        assertFalse(Savoir666.weak(evening.map { it - 20 * day }, Savoir666.band(20), now, z))   // trop vieux
        assertEquals(3, Savoir666.mergeEvents(evening, evening, now).size)
    }
}
