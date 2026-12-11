package com.nuvio.tv.core.horreur

import com.nuvio.tv.ui.screens.livetv.BloodTest666
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cas pièges (23/11) : les clins d'œil aux films d'horreur. */
class Horreur666Test {
    @Test fun `02-12 la neige souffle a droite puis a gauche puis a droite`() {
        val g = (0..400).map { Horreur666.gust(it * 0.25f) }
        assertTrue(g.any { it > 0.1f }); assertTrue(g.any { it < -0.1f })
        // le chemin parcouru suit bien le vent (dérivée ≈ rafale)
        for (i in 1..200) {
            val t = i * 0.37f; val d = (Horreur666.windDrift(t + 0.001f) - Horreur666.windDrift(t)) / 0.001f
            assertEquals(Horreur666.gust(t), d, 0.01f)
        }
    }

    @Test fun `01-12 tempete - numero du voile`() {
        val minT = (Math.PI / 0.21).toFloat()
        assertEquals(0L, Horreur666.veilPass(minT - 1f))
        assertEquals(1L, Horreur666.veilPass(minT + 1f))
    }

    @Test fun `ki-ki-ki ma-ma-ma seulement sur Slasher, jamais pendant un film, pas en rafale`() {
        assertTrue(Horreur666.shouldWhisper("Slasher", inPlayer = false, sinceLastMs = -1))
        assertTrue(Horreur666.shouldWhisper("slasher", inPlayer = false, sinceLastMs = 120_000))
        assertFalse(Horreur666.shouldWhisper("Classiques", inPlayer = false, sinceLastMs = -1))
        assertFalse(Horreur666.shouldWhisper(null, inPlayer = false, sinceLastMs = -1))
        assertFalse(Horreur666.shouldWhisper("Slasher", inPlayer = true, sinceLastMs = -1))
        assertFalse(Horreur666.shouldWhisper("Slasher", inPlayer = false, sinceLastMs = 3_000))
        assertTrue(Horreur666.shouldWhisper("Slasher", inPlayer = false, sinceLastMs = 30_000))   // à chaque fois (23-11)
    }

    @Test fun `titre a l'envers puis droit (L'Exorciste)`() {
        assertEquals(180f, Horreur666.titleRotation(0), 0.01f)
        assertEquals(180f, Horreur666.titleRotation(Horreur666.UPSIDE_MS - 1), 0.01f)
        val mid = Horreur666.titleRotation(Horreur666.UPSIDE_MS + Horreur666.UPSIDE_TURN_MS / 2)
        assertTrue(mid in 0f..180f)
        assertEquals(0f, Horreur666.titleRotation(Horreur666.UPSIDE_MS + Horreur666.UPSIDE_TURN_MS), 0.01f)
        assertEquals(0f, Horreur666.titleRotation(60_000), 0.01f)
    }

    @Test fun `tempete de neige toutes les nuits (23-11, choix de David)`() {
        assertTrue((0L until 1000L).all { Horreur666.snowNight(20_000L + it) })
    }

    @Test fun `silhouette un passage de nuage sur trois, partie au suivant`() {
        assertTrue(Horreur666.figureVisible(1))
        assertFalse(Horreur666.figureVisible(2))
        assertTrue(Horreur666.figureVisible(4))
        assertFalse(Horreur666.figureVisible(0))
    }

    @Test fun `test sanguin - verdicts et noms courts`() {
        assertEquals("INFECTÉ", BloodTest666.verdict(false))
        assertEquals("humain", BloodTest666.verdict(true))
        assertEquals("Wastream", BloodTest666.shortName("Plugin · Wastream666"))
        assertTrue(BloodTest666.shortName("Plugin · StreamFusionReborn").length <= 12)
    }

    // 24/11 : un seul rire (la carte par-dessus l'autre appli, ou Frank devant après le cinéma et Machine Head)
    @Test fun `son d'annonce seulement Frank devant, hors film, apres le cinema et Machine Head`() {
        val A = com.nuvio.tv.core.tools.Announce666
        assertTrue(A.soundAllowed(frankInFront = true, inPlayer = false, cinemaShowing = false, abattoirSoundPlaying = false))
        assertFalse(A.soundAllowed(frankInFront = false, inPlayer = false, cinemaShowing = false, abattoirSoundPlaying = false))
        assertFalse(A.soundAllowed(frankInFront = true, inPlayer = true, cinemaShowing = false, abattoirSoundPlaying = false))
        assertFalse(A.soundAllowed(frankInFront = true, inPlayer = false, cinemaShowing = true, abattoirSoundPlaying = false))
        assertFalse(A.soundAllowed(frankInFront = true, inPlayer = false, cinemaShowing = false, abattoirSoundPlaying = true))
        assertTrue(A.OVERLAY_MS in 10_000L..30_000L)
    }

    @Test fun `viseur de Predator - triangle cale apres l'arrivee, fumee apres 5 s`() {
        assertEquals(1f, Horreur666.laserSpread(0f), 0.001f)
        assertEquals(0f, Horreur666.laserSpread(0.2f), 0.001f)           // calés après 1,5 s
        assertEquals(0f, Horreur666.laserSmoke(0.45f), 0.001f)           // pas de fumée avant 5 s
        assertTrue(Horreur666.laserSmoke(0.6f) > 0f)                     // puis la fumée monte
        assertEquals(1f, Horreur666.laserSmoke(0.95f), 0.001f)
    }

    @Test fun `laser sur le crane trophee - 10 s toutes les 30 s`() {
        assertNull(Horreur666.trophyLaser(5_000))
        assertEquals(0f, Horreur666.trophyLaser(12_000)!!, 0.001f)
        assertNotNull(Horreur666.trophyLaser(21_500))
        assertNull(Horreur666.trophyLaser(22_500))
        assertNull(Horreur666.trophyLaser(40_000))
        assertNotNull(Horreur666.trophyLaser(42_500))
    }

    @Test fun `vision thermique 7 s toutes les 5 min, froid bleu chaud rouge`() {
        assertNull(Horreur666.thermalVision(60_000))
        assertNotNull(Horreur666.thermalVision(90_000 + 1_000))
        assertNull(Horreur666.thermalVision(90_000 + 8_000))
        assertNotNull(Horreur666.thermalVision(90_000 + 5 * 60_000 + 3_000))
        assertEquals(1f, Horreur666.thermalAlpha(0.5f), 0.001f)
        val cold = Horreur666.thermalColor(0); val hot = Horreur666.thermalColor(220)
        assertTrue((cold and 0xFF) > (cold shr 16 and 0xFF))          // froid : plus bleu que rouge
        assertTrue((hot shr 16 and 0xFF) > (hot and 0xFF))            // chaud : plus rouge que bleu
    }

    @Test fun `vision thermique - la neige reste froide, les corps sont chauds`() {
        assertTrue(Horreur666.thermalLevel(250, 0) < 110)     // neige blanche = froide
        assertTrue(Horreur666.thermalLevel(40, 255) > 180)    // corps = chaud
        assertTrue(Horreur666.thermalLevel(220, 255) > Horreur666.thermalLevel(40, 255))   // visage plus chaud que le manteau
    }

    @Test fun `chestburster a chaque cri`() {
        val d = java.time.LocalDate.of(2026, 11, 24)
        assertTrue(Horreur666.releaseDay(d, d))
        assertTrue(Horreur666.releaseDay(d.minusDays(1), d))
        assertFalse(Horreur666.releaseDay(d.minusDays(5), d))
        assertFalse(Horreur666.releaseDay(null, d))
        // 01/12 : à chaque cri, jamais pour une alerte / un match / un retard
        assertTrue(Horreur666.chestburster(listOf("film:tt123")))
        assertTrue(Horreur666.chestburster(listOf("tt0944947")))
        assertTrue(Horreur666.chestburster(listOf("ple:tt1", "alerte:x")))
        assertFalse(Horreur666.chestburster(listOf("alerte:comet666")))
        assertFalse(Horreur666.chestburster(listOf("sport:ufc", "retard:tt1")))
        assertEquals(1f, Horreur666.burstScale(2_000), 0.001f)
        assertEquals(1f, Horreur666.burstAlpha(60_000), 0.001f)   // 5/12 : reste tant que l'annonce est là
        assertEquals(0f, Horreur666.burstAlpha(-1), 0.001f)
        assertEquals(1f, Horreur666.burstAlpha(1_000), 0.001f)
    }

    @Test fun `ki-ki-ki - encore plus bas`() {
        assertTrue(Horreur666.KIKI_VOLUME <= 0.35f)
    }
}
