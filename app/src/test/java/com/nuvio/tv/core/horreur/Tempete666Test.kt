package com.nuvio.tv.core.horreur

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 6/12 : tempête de neige rouge, nuages, éclairs, et la giclée du chestburster. */
class Tempete666Test {
    @Test fun `flocons toujours dans l'ecran (ou juste au bord)`() {
        val r = java.util.Random(1)
        repeat(200) {
            val f = floatArrayOf(r.nextFloat(), r.nextFloat(), 0.4f + r.nextFloat() * 0.6f, r.nextFloat() * 6.28f)
            val (x, y) = Tempete666.flake(f, r.nextFloat() * 500f)
            assertTrue(x in 0f..1f && y in -0.05f..1.05f)
        }
    }

    @Test fun `tempete - plus de flocons qu'avant`() {
        assertTrue(Tempete666.flakeCount(false) > 170 && Tempete666.flakeCount(true) > 90)
    }

    @Test fun `eclair a deux coups puis s'eteint`() {
        assertEquals(1f, Tempete666.flash(30), 0.001f)
        assertTrue(Tempete666.flash(120) < Tempete666.flash(200))
        assertEquals(0f, Tempete666.flash(1_000), 0.001f)
        assertEquals(0f, Tempete666.flash(-5), 0.001f)
    }

    @Test fun `zebrure ramifiee qui descend jusqu'aux arbres`() {
        val b = Tempete666.bolt(kotlin.random.Random(3))
        assertTrue(b.size >= 3)
        assertTrue(b[0].last().second >= 0.5f)
    }

    @Test fun `chestburster - giclee qui jaillit puis reste en taches`() {
        assertTrue(Horreur666.burstSplash(-1).isEmpty())
        val early = Horreur666.burstSplash(100); val late = Horreur666.burstSplash(5_000)
        assertEquals(28, early.size)
        assertTrue(late.all { it[3] < 1f && it[3] > 0f })
        assertTrue(Horreur666.BURST_DELAY_MS >= 3_000L)
    }
}
