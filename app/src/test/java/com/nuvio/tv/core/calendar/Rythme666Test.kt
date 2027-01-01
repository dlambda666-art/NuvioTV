package com.nuvio.tv.core.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 01/01/2027 : 30 jours de guet, une fois par jour après le 10e, sans trou au passage. */
class Rythme666Test {
    private val h = 3_600_000L
    private val d = 24 * h
    private val air = 1_800_000_000_000L

    /** Rejoue la cloche toutes les 20 min, comme l'appli. Renvoie (heure du cri, nombre de questions après le 10e jour). */
    private fun joue(vfAt: Long, off: LongRange? = null, panne: LongRange? = null): Pair<Long?, Int> {
        var next: Long? = null; var asked = 0; var fast = 0L
        var t = air
        while (t - air <= Rythme666.MAX_DAYS * d) {
            t += 20 * 60_000L
            if (off != null && t - air in off) continue
            val state = when { panne != null && t - air in panne -> VfState.UNVERIFIED; t - air >= vfAt -> VfState.AVAILABLE; else -> VfState.NOT_YET }
            if (!Rythme666.slow(air, t)) { if (t - fast < 30 * 60_000L) continue; fast = t; if (state == VfState.AVAILABLE) return (t - air) to asked; continue }
            if (!Rythme666.due(next, t)) continue
            asked++
            if (state == VfState.AVAILABLE) return (t - air) to asked
            next = Rythme666.next(state, t)
        }
        return null to asked
    }

    @Test fun `aucun trou autour du 10e jour`() {
        for (m in -180L..180L step 5) {
            val vf = 10 * d + m * 60_000L
            val (cri, _) = joue(vf)
            assertTrue("VF à $m min du 10e jour", cri != null && cri - vf <= d + 20 * 60_000L)
            // arrivée avant le passage : vue dans l'heure, jamais repoussée d'un jour
            if (m <= 0) assertTrue("VF à $m min", cri!! - vf <= h)
        }
    }

    @Test fun `Shield eteinte ou cavalier en panne pendant le passage - la VF n'est pas perdue`() {
        val eteinte = joue(9 * d + 20 * h, off = (9 * d + 19 * h)..(12 * d)).first!!
        assertTrue(eteinte - 12 * d <= 20 * 60_000L)
        val panne = joue(9 * d + 20 * h, panne = (9 * d + 19 * h)..(11 * d)).first!!
        assertTrue(panne - 11 * d <= 2 * h + 20 * 60_000L)
    }

    @Test fun `une VF qui arrive entre 10 et 30 jours crie, en une question par jour`() {
        for (j in 11..29) { val (cri, n) = joue(j * d); assertTrue("jour $j", cri!! - j * d <= d + 20 * 60_000L); assertTrue("jour $j : $n", n <= j - 10 + 2) }
        assertEquals(null, joue(40 * d).first)
    }

    @Test fun `premier passage - vieux episodes sans avalanche de cris, 10e jour jamais muet`() {
        assertFalse(Rythme666.quiet(false, air, air + 10 * d + h))
        assertFalse(Rythme666.quiet(false, air, air + 12 * d))
        assertTrue(Rythme666.quiet(false, air, air + 20 * d))
        assertFalse(Rythme666.quiet(true, air, air + 20 * d))
        assertTrue(Rythme666.due(air + 90 * d, air))   // horloge déréglée
    }
}
