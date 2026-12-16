package com.nuvio.tv.core.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 6/12 : le cerveau de Frank (règles pures). */
class Apprend666Test {
    @Test
    fun `cavalier a eviter seulement apres assez d'essais`() {
        assertFalse(Cerveau666.isBad(0, 3))          // trop tôt pour juger
        assertTrue(Cerveau666.isBad(1, 4))
        assertFalse(Cerveau666.isBad(5, 3))
        assertEquals(0.5f, Cerveau666.reliability(0, 0), 0.001f)
        assertEquals(Triple(21, 10, 2), Cerveau666.aged(42, 20, 5))
        assertEquals(Triple(10, 5, 1), Cerveau666.aged(10, 5, 1))
    }

    @Test
    fun `reserve du lecteur baisse puis remonte`() {
        assertEquals(150, Cerveau666.learnedCapMb(150, 0))
        assertEquals(125, Cerveau666.learnedCapMb(150, 1))
        assertEquals(105, Cerveau666.learnedCapMb(150, 2))
        assertEquals(80, Cerveau666.learnedCapMb(150, 9))   // jamais sous 80 Mo
        assertEquals(75, Cerveau666.learnedCapMb(75, 3))    // déjà petit : inchangé
        assertEquals(2, Cerveau666.activeStrikes(2, 4))
        assertEquals(1, Cerveau666.activeStrikes(2, 5))
        assertEquals(0, Cerveau666.activeStrikes(2, 30))
    }

    @Test
    fun `heures habituelles`() {
        val day = 86_400_000L
        val now = 40 * day
        val starts = listOf(now - day to 21, now - 2 * day to 21, now - 3 * day to 20)
        assertTrue(Cerveau666.usualHour(starts, now, 21))
        assertFalse(Cerveau666.usualHour(starts, now, 15))
        val old = listOf(now - 30 * day to 21, now - 31 * day to 21, now - 32 * day to 21)
        assertFalse(Cerveau666.usualHour(old, now, 21))
    }

    @Test
    fun `generique appris quand deux episodes sont d'accord`() {
        assertTrue(Cerveau666.looksLikeIntroSkip(62.0, 152.0))
        assertFalse(Cerveau666.looksLikeIntroSkip(62.0, 70.0))        // simple petit saut
        assertFalse(Cerveau666.looksLikeIntroSkip(30 * 60.0, 30 * 60.0 + 90))  // milieu d'épisode
        assertNull(Cerveau666.learnedIntro(listOf(60.0 to 150.0)))
        assertNull(Cerveau666.learnedIntro(listOf(60.0 to 150.0, 300.0 to 400.0)))
        val l = Cerveau666.learnedIntro(listOf(60.0 to 150.0, 300.0 to 400.0, 70.0 to 160.0))
        assertNotNull(l)
        assertEquals(65.0, l!!.first, 0.01)
        assertEquals(155.0, l.second, 0.01)
    }

    @Test
    fun `14-12 generique appris par sa duree quand le depart change`() {
        val seen = listOf(95.0 to 215.0, 40.0 to 165.0)   // départs différents, ~2 min sautées
        assertNull(Cerveau666.learnedIntro(seen))
        val d = Cerveau666.learnedIntroByDuration(seen)
        assertNotNull(d)
        assertEquals(10.0, d!!.first, 0.01)
        assertEquals(155.0, d.second, 0.01)
        assertEquals(122.5, d.third, 0.01)
        assertNull(Cerveau666.learnedIntroByDuration(listOf(30.0 to 60.0, 30.0 to 150.0)))
    }

    @org.junit.Test
    fun `16-12 un seul cerveau - les sauts des deux Shields s'additionnent sans doublon`() {
        val haut = listOf(4.0 to 32.0, 4.0 to 32.0)
        val bas = listOf(5.0 to 33.0, 11.0 to 38.0)
        val m = Cerveau666.mergeIntros(haut, bas)
        org.junit.Assert.assertEquals(listOf(4.0 to 32.0, 4.0 to 32.0, 11.0 to 38.0), m)
        org.junit.Assert.assertEquals(haut, Cerveau666.mergeIntros(haut, emptyList()))
        val now = 100L * 86_400_000L
        val s = Cerveau666.mergeStarts(listOf(now - 3_600_000L to 21), listOf(now - 3_500_000L to 21, now - 2 * 3_600_000L to 20, now - 40L * 86_400_000L to 9), now)
        org.junit.Assert.assertEquals(2, s.size)
    }
}
