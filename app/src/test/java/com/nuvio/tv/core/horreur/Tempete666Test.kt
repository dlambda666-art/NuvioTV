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

    @Test fun `neige du 10-12 - formes variees, gros flous devant, toujours dans l'ecran`() {
        val all = Tempete666.storm(false, 666L)
        assertEquals(Tempete666.flakeCount(false) + Tempete666.frontCount(false), all.size)
        assertTrue(Tempete666.isFront(all.last()))                    // les gros flous dessinés en dernier
        assertTrue(all.map { Tempete666.stormShape(it) }.toSet().size > 20)
        for (f in all) for (t in listOf(0f, 3.3f, 60f, 3600f)) {
            val (x, y) = Tempete666.flakeStorm(f, t)
            assertTrue(x in 0f..1f && y in -0.06f..1.06f)
        }
        assertTrue(all.filter { Tempete666.isFront(it) }.all { Tempete666.stormRadius(it) >= 44f })
        // 10/12 (David : « des rapides, des lents, à tous les niveaux ») : vitesses mélangées, indépendantes de la taille
        val v = all.filter { !Tempete666.isFront(it) }.map { it[4] }
        assertTrue(v.any { it < 0.75f } && v.any { it > 1.6f })
        assertTrue(all.count { !Tempete666.isFront(it) && it[2] < 0.7f } > 150)   // une vraie couche lointaine
        val white = all.count { Tempete666.isWhite(it) }   // 10/12 : des blancs mêlés au rouge
        assertTrue(white > all.size / 5 && white < all.size / 2)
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
