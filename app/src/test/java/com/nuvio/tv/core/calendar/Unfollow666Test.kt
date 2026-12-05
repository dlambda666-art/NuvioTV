package com.nuvio.tv.core.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 5/12 : une série retirée de la bibliothèque n'est plus suivie (NXT). */
class Unfollow666Test {
    @Test fun `retiree de la bibliotheque - abandonnee`() {
        val d = mutableMapOf<String, Long>()
        Unfollow666.nextDropped(setOf("tt1", "tt2"), setOf("tt1"), d, 1000L)
        assertEquals(mapOf("tt2" to 1000L), d)
    }

    @Test fun `abandonnee sauf si regardee apres`() {
        val d = mapOf("tt2" to 1000L)
        assertTrue(Unfollow666.isDropped(d, "tt2:20:48", 900L))
        assertFalse(Unfollow666.isDropped(d, "tt2", 1500L))
        assertFalse(Unfollow666.isDropped(d, "tt9", 900L))
    }

    @Test fun `NXT reconnu`() {
        assertTrue(Unfollow666.isNxt("WWE NXT"))
        assertFalse(Unfollow666.isDropped(emptyMap(), "x", 0))
        assertFalse(Unfollow666.isNxt("Next"))
    }
}
