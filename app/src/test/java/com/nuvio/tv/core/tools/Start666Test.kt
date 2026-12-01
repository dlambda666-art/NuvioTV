package com.nuvio.tv.core.tools

import org.junit.Assert.assertEquals
import org.junit.Test

/** 01/12 : chronomètre du démarrage. */
class Start666Test {
    @Test fun `ligne du rapport, dans l'ordre des etapes`() {
        val m = linkedMapOf("appli" to 120L, "écran" to 950L, "accueil prêt" to 6_240L, "portes ouvertes" to 11_100L)
        assertEquals("appli 0,1 s · écran 1,0 s · accueil prêt 6,2 s · portes ouvertes 11,1 s", Start666.line(m))
    }
}
