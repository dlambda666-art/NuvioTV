package com.nuvio.tv.core.tools

import com.nuvio.tv.core.tools.Perime666.Avis
import com.nuvio.tv.core.tools.Perime666.Suite
import com.nuvio.tv.core.tools.Perime666.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 01/01/2027 (lot 3, problème 17) : revérifier les VF confirmées sans jamais en perdre une vraie. */
class Perime666Test {
    private val d = 86_400_000L
    private val t = 1_800_000_000_000L
    private val rien = Avis(vf = false, maybe = false, complete = true)
    private val vf = Avis(vf = true, maybe = false, complete = true)
    private val panne = Avis(vf = false, maybe = false, complete = false)

    @Test fun `quand reverifier`() {
        assertFalse(Perime666.due("DUB|$t", null, t + 29 * d))
        assertTrue(Perime666.due("DUB|$t", null, t + 30 * d))
        assertTrue("ancienne VF sans origine", Perime666.due("DUB|$t|r", null, t + 31 * d))
        assertFalse("entendue : jamais", Perime666.due("DUB|$t|h", null, t + 900 * d))
        assertFalse(Perime666.due("NONE|$t", null, t + 90 * d)); assertFalse(Perime666.due(null, null, t))
        assertFalse(Perime666.due("DUB|$t", t + 30 * d, t + 36 * d)); assertTrue(Perime666.due("DUB|$t", t + 30 * d, t + 37 * d))
    }

    @Test fun `tous les cavaliers doivent avoir repondu`() {
        assertEquals(Verdict.RIEN, Perime666.verdict(listOf(rien, rien, rien), 3))
        assertEquals(Verdict.INCOMPLET, Perime666.verdict(listOf(rien, rien), 3))
        assertEquals(Verdict.INCOMPLET, Perime666.verdict(listOf(rien, panne, rien), 3))
        assertEquals(Verdict.INCOMPLET, Perime666.verdict(emptyList(), 0))
        assertEquals(Verdict.VF, Perime666.verdict(listOf(panne, vf), 3))
        assertEquals(Verdict.DOUTEUX, Perime666.verdict(listOf(rien, rien.copy(maybe = true)), 2))
    }

    /** Rejoue des vérifications (jour, verdict). Renvoie le jour du retrait, ou null. */
    private fun joue(vararg v: Pair<Long, Verdict>): Long? {
        var doubt: Long? = null
        for ((j, r) in v) when (Perime666.suite(r, doubt, t + j * d)) {
            Suite.RETIRER -> return j
            Suite.DOUTE -> doubt = t + j * d
            Suite.GARDER -> doubt = null
            Suite.ATTENDRE -> Unit
        }
        return null
    }

    @Test fun `retrait - deux fois sans VF a 7 jours d'ecart, jamais sur une panne`() {
        assertEquals(37L, joue(30L to Verdict.RIEN, 37L to Verdict.RIEN))
        assertNull(joue(30L to Verdict.RIEN))
        assertNull(joue(30L to Verdict.RIEN, 36L to Verdict.RIEN))
        assertNull(joue(*(30L..400L).map { it to Verdict.INCOMPLET }.toTypedArray()))
        assertNull(joue(30L to Verdict.RIEN, *(37L..400L).map { it to Verdict.INCOMPLET }.toTypedArray()))
        assertNull(joue(*(30L..400L).map { it to Verdict.DOUTEUX }.toTypedArray()))
        assertNull("une VF entre les deux efface tout", joue(30L to Verdict.RIEN, 37L to Verdict.VF, 67L to Verdict.RIEN))
        assertEquals(45L, joue(30L to Verdict.RIEN, 38L to Verdict.INCOMPLET, 45L to Verdict.RIEN))
    }

    @Test fun `entre les deux Shield - la derniere information gagne`() {
        val old = "DUB|$t"; val neuf = "DUB|${t + 9 * d}"; val entendue = "DUB|$t|h"
        assertEquals("retirée ici : l'ancienne VF de l'autre ne revient plus", "NONE|${t + 5 * d}|r", Perime666.mergeVf("NONE|${t + 5 * d}|r", t + 5 * d, old))
        assertEquals("nouvelle preuve là-bas", neuf, Perime666.mergeVf("NONE|${t + 5 * d}|r", t + 5 * d, neuf))
        assertEquals("entendue là-bas", entendue, Perime666.mergeVf("NONE|${t + 5 * d}|r", t + 5 * d, entendue))
        assertEquals("jamais retirée : comme avant", old, Perime666.mergeVf(null, null, old))
        assertEquals(entendue, Perime666.mergeVf(entendue, null, neuf)); assertEquals(neuf, Perime666.mergeVf(old, null, neuf)); assertEquals(neuf, Perime666.mergeVf(neuf, null, old))
        assertTrue(Perime666.acceptsRetire(old, t + 5 * d)); assertFalse(Perime666.acceptsRetire(neuf, t + 5 * d))
        assertFalse(Perime666.acceptsRetire(entendue, t + 5 * d)); assertFalse(Perime666.acceptsRetire(null, t))
    }
}
