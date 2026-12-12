package com.nuvio.tv.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cas pièges (22/11) : Abattoir dégagé, « Reprendre en VF » dans la morgue, corps pendu dans le coin. */
class Home666Test {
    @Test fun `abattoir degage - plus de description ni de bouton en haut a gauche`() {
        assertTrue(Home666.ABATTOIR_DEGAGE)
    }

    @Test fun `le bouton de la morgue dit Reprendre en VF ou Lecture VF`() {
        assertEquals("▶ Reprendre en VF", Home666.drawerPlayLabel(0.4f))
        assertEquals("▶ Lecture VF", Home666.drawerPlayLabel(0f))
    }

    // 23/11 : bouton du programme en cours sous le corps pendu
    @Test fun `bouton sous le corps, centre sur lui, jamais dans les rangees`() {
        val spot = Home666.bodyButtonSpot(960f, 540f, 540f * 0.52f)
        org.junit.Assert.assertEquals(165f, spot.centerX, 0.5f)          // 330 / 2
        assertTrue(spot.top >= 487f / 2f - 0.5f || spot.top <= 540f - 540f * 0.52f - 28f)
        assertTrue(spot.top + 28f <= 540f - 540f * 0.52f)                 // au-dessus de « Continuer à regarder »
        // écran plus étroit (Crop calé à droite) : le corps se décale, le bouton aussi
        val narrow = Home666.bodyButtonSpot(800f, 540f, 280f)
        assertTrue(narrow.centerX < 165f)
    }

    @Test fun `titre du programme dans le bouton`() {
        org.junit.Assert.assertEquals("Godzilla Minus One", Home666.bodyButtonLabel("Godzilla Minus One"))
        org.junit.Assert.assertEquals("Reprendre en VF", Home666.bodyButtonLabel(null))
        org.junit.Assert.assertEquals("Reprendre en VF", Home666.bodyButtonLabel("  "))
        assertTrue(Home666.bodyButtonLabel("x".repeat(60)).length <= 34)
    }
}
