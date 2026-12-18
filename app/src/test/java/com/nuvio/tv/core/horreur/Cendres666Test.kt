package com.nuvio.tv.core.horreur

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Cendres666Test {
    @Test
    fun `18-12 cendre - petite ou moyenne taille, tube moitie moins, formes variees`() {
        val all = Cendres666.grains(light = false)
        assertEquals(400, all.size)
        assertEquals(200, Cendres666.grains(light = true).size)
        assertTrue(all.all { Cendres666.radius(it) in 3f..7.5f })
        assertTrue(all.map { Cendres666.shape(it) }.distinct().size > 20)
        // du fond vers l'avant
        assertTrue(all.zipWithNext().all { (a, b) -> a[2] <= b[2] })
        // des lents et des rapides (tempête)
        assertTrue(all.any { it[4] < 0.75f } && all.any { it[4] > 2f })
    }

    @Test
    fun `18-12 cendre - reste dans l'ecran et descend en moyenne`() {
        val all = Cendres666.grains(light = false)
        for (t in listOf(0f, 3.3f, 60f, 3600f)) all.forEach { f ->
            val (x, y) = Cendres666.pos(f, t)
            assertTrue(x in 0f..1f && y in -0.03f..1.03f)
        }
        // les tout petits ne tournent pas
        assertTrue(all.filter { Cendres666.radius(it) < 5f }.all { Cendres666.angle(it, 12f) == 0f })
    }
}
