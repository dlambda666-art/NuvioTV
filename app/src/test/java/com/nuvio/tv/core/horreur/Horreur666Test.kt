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
    @Test fun `ki-ki-ki ma-ma-ma seulement sur Slasher, jamais pendant un film, pas en rafale`() {
        assertTrue(Horreur666.shouldWhisper("Slasher", inPlayer = false, sinceLastMs = -1))
        assertTrue(Horreur666.shouldWhisper("slasher", inPlayer = false, sinceLastMs = 120_000))
        assertFalse(Horreur666.shouldWhisper("Classiques", inPlayer = false, sinceLastMs = -1))
        assertFalse(Horreur666.shouldWhisper(null, inPlayer = false, sinceLastMs = -1))
        assertFalse(Horreur666.shouldWhisper("Slasher", inPlayer = true, sinceLastMs = -1))
        assertFalse(Horreur666.shouldWhisper("Slasher", inPlayer = false, sinceLastMs = 3_000))
        assertTrue(Horreur666.shouldWhisper("Slasher", inPlayer = false, sinceLastMs = 30_000))   // à chaque fois (23-11)
    }

    @Test fun `test sanguin - verdicts et noms courts`() {
        assertEquals("INFECTÉ", BloodTest666.verdict(false))
        assertEquals("humain", BloodTest666.verdict(true))
        assertEquals("Wastream", BloodTest666.shortName("Plugin · Wastream666"))
        assertTrue(BloodTest666.shortName("Plugin · StreamFusionReborn").length <= 12)
    }

    @Test fun `son d'annonce seulement Frank devant, hors film, apres le cinema et Machine Head`() {
        val A = com.nuvio.tv.core.tools.Announce666
        assertTrue(A.soundAllowed(frankInFront = true, inPlayer = false, cinemaShowing = false, abattoirSoundPlaying = false))
        assertFalse(A.soundAllowed(frankInFront = false, inPlayer = false, cinemaShowing = false, abattoirSoundPlaying = false))
        assertFalse(A.soundAllowed(frankInFront = true, inPlayer = true, cinemaShowing = false, abattoirSoundPlaying = false))
        assertFalse(A.soundAllowed(frankInFront = true, inPlayer = false, cinemaShowing = true, abattoirSoundPlaying = false))
        assertFalse(A.soundAllowed(frankInFront = true, inPlayer = false, cinemaShowing = false, abattoirSoundPlaying = true))
        assertTrue(A.OVERLAY_MS in 10_000L..120_000L)
    }

    @Test fun `ki-ki-ki - encore plus bas`() {
        assertTrue(Horreur666.KIKI_VOLUME <= 0.35f)
    }
}
