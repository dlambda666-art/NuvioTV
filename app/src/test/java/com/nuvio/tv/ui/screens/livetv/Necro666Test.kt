package com.nuvio.tv.ui.screens.livetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 01/12 : le Necronomicon, un vrai livre (chapitres, journal de bord page par page). */
class Necro666Test {
    @Test fun `le journal de bord ouvre le livre, MacReady juste apres`() {
        val c = Necro666.chapters(recordHere = false)
        assertEquals("journal", c[0].id)
        assertEquals("etat", c[1].id)
        assertTrue(c.any { it.id == "docteur" })
        assertFalse(c.any { it.id == "enregistrements" })
        assertTrue(Necro666.chapters(recordHere = true).any { it.id == "enregistrements" })
        assertEquals(c.size, c.map { it.id }.toSet().size)
    }

    @Test fun `pages du journal`() {
        assertEquals(1, Necro666.pageCount(0))
        assertEquals(1, Necro666.pageCount(8))
        assertEquals(2, Necro666.pageCount(9))
        val l = (1..20).toList()
        assertEquals((9..16).toList(), Necro666.page(l, 1))
        assertEquals((17..20).toList(), Necro666.page(l, 2))
    }

    @Test fun `chiffres romains du sommaire`() {
        assertEquals("I", Necro666.roman(1)); assertEquals("IV", Necro666.roman(4))
        assertEquals("IX", Necro666.roman(9)); assertEquals("XIII", Necro666.roman(13))
    }
}
