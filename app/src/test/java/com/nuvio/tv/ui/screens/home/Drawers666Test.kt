package com.nuvio.tv.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** La morgue (07/11) : murs de 8 tiroirs, étiquettes SxxEyy. */
class Drawers666Test {
    @Test fun `01-12 temps qui reste sous la ligne verte`() {
        val m = 60_000L
        assertEquals("encore 47 min", Drawers666.remainingLabel(73 * m, 120 * m))
        assertEquals("encore 1 h 12", Drawers666.remainingLabel(8 * m, 80 * m))
        assertEquals("encore 2 h", Drawers666.remainingLabel(10 * m, 130 * m))
        assertEquals("presque fini", Drawers666.remainingLabel(120 * m - 10_000, 120 * m))
        assertEquals(null, Drawers666.remainingLabel(0, 120 * m))
        assertEquals(null, Drawers666.remainingLabel(5 * m, 0))
    }

    @Test fun `8 tiroirs par mur`() {
        assertEquals(1, Drawers666.walls(0)); assertEquals(1, Drawers666.walls(8))
        assertEquals(2, Drawers666.walls(9)); assertEquals(3, Drawers666.walls(17))
    }

    @Test fun `etiquette SxxEyy, rien pour un film`() {
        assertEquals("S03E06", Drawers666.code(3, 6)); assertEquals("S28E45", Drawers666.code(28, 45))
        assertEquals("", Drawers666.code(null, null)); assertEquals("", Drawers666.code(0, 1))
    }

    @Test fun `les portes ne se chevauchent pas et restent dans l'ecran`() {
        val cols = Drawers666.COLS; val rows = Drawers666.ROWS
        assertEquals(4, cols.size); assertEquals(2, rows.size)
        (cols + rows).forEach { (a, b) -> assertTrue(a in 0f..1f && b in 0f..1f && a < b) }
        cols.zipWithNext().forEach { (l, r) -> assertTrue(l.second < r.first) }
        rows.zipWithNext().forEach { (t, b) -> assertTrue(t.second < b.first) }
    }
}
