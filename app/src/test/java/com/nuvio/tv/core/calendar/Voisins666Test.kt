package com.nuvio.tv.core.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** 01/01/2027 : le cri d'un épisode n'empêche jamais celui de la veille ou du lendemain. */
class Voisins666Test {
    private val lundi = LocalDate.parse("2026-12-07")
    private fun ep(n: Int, d: LocalDate, id: String = "tt1", name: String = "Quotidienne", s: Int = 1, h: Int = 19) =
        CalendarEpisode(id, name, null, s, n, null, d.atTime(h, 0).toInstant(java.time.ZoneOffset.UTC), null)
    private fun suite(n: Int, pas: Long = 1, id: String = "tt1", name: String = "Quotidienne") = (1..n).map { ep(it, lundi.plusDays((it - 1) * pas), id, name) }

    /** Rejoue la cloche : à chaque tour, les épisodes dont la VF est là. Renvoie les numéros criés, dans l'ordre. */
    private fun cloche(all: List<CalendarEpisode>, vararg tours: Set<Int>, noted: MutableSet<String> = HashSet()): List<Int> {
        val cris = ArrayList<Int>()
        for (vf in tours) {
            val deja = Voisins666.already(all, noted)
            all.filter { it.key !in deja && it.episode in vf }.forEach { cris += it.episode; noted += it.key; noted += it.dayKey666 }
        }
        return cris
    }
    /** Rejoue la mise de côté pour l'enregistrement : un par un, comme AutoRecord666.offer. */
    private fun file(all: List<CalendarEpisode>, lots: List<List<Int>>): List<Int> {
        val seen = HashSet<String>(); val out = ArrayList<Int>()
        for (lot in lots) { val real = all.filter { it.episode in lot }
            real.forEach { e -> if (e.key !in Voisins666.already(all + real, seen)) { seen += e.key; seen += e.dayKey666; out += e.episode } } }
        return out
    }

    @Test fun `quotidienne - un cri et un enregistrement par episode, jour apres jour`() {
        val all = suite(10)
        assertEquals((1..10).toList(), cloche(all, *(1..10).map { (1..it).toSet() }.toTypedArray()))
        assertEquals((1..10).toList(), file(all, (1..10).map { listOf(it) }))
    }

    @Test fun `quotidienne - plusieurs VF au meme tour, toutes enregistrees`() {
        val all = suite(7)
        assertEquals((1..7).toList(), cloche(all, (1..7).toSet())); assertEquals((1..7).toList(), file(all, listOf((1..7).toList())))
        assertEquals(listOf(2, 4, 1, 3, 5), cloche(all, setOf(2, 4), setOf(1, 2, 3, 4, 5)))
    }

    @Test fun `quotidienne - VF en retard, dans tous les ordres`() {
        val all = suite(5)
        fun perms(l: List<Int>): List<List<Int>> = if (l.size <= 1) listOf(l) else l.flatMap { x -> perms(l - x).map { listOf(x) + it } }
        for (o in perms((1..5).toList())) {
            val tours = o.indices.map { o.take(it + 1).toSet() }.toTypedArray()
            assertEquals("$o", o, cloche(all, *tours)); assertEquals("$o", o, file(all, o.map { listOf(it) }))
        }
    }

    @Test fun `memoire d'avant la mise a jour - les episodes bloques sont retrouves`() {
        // l'ancienne règle n'avait crié qu'un jour sur deux
        val all = suite(8); val noted = all.filter { it.episode % 2 == 1 }.flatMap { listOf(it.key, it.dayKey666) }.toHashSet()
        assertEquals(listOf(2, 4, 6, 8), cloche(all, (1..8).toSet(), noted = noted))
        assertTrue("rien ne recrie", cloche(all, (1..8).toSet(), noted = noted).isEmpty())
    }

    @Test fun `quotidienne - les dates glissent d'un jour quand la source change, rien n'est perdu`() {
        for (pas in listOf(-1L, 1L)) {
            val avant = suite(8); val noted = HashSet<String>(); cloche(avant, (1..5).toSet(), noted = noted)
            val apres = avant.map { ep(it.episode, lundi.plusDays(it.episode - 1 + pas)) }
            assertEquals("décalage $pas", listOf(6, 7, 8), cloche(apres, (1..8).toSet(), noted = noted))
        }
    }

    @Test fun `NXT - renumerote par l'autre source, il ne crie toujours pas deux fois`() {
        val cinemeta = (45..47).map { ep(it, lundi.plusDays((it - 45) * 7L), "tt1601141", "WWE NXT", 2026, 0) }
        val noted = HashSet<String>(); cloche(cinemeta, setOf(45, 46), noted = noted)
        for (glisse in listOf(-1L, 0L, 1L)) {
            val tmdb = (40..42).map { ep(it, lundi.plusDays((it - 40) * 7L + glisse), "tt1601141", "WWE NXT", 20, 1) }
            assertEquals("glisse $glisse", listOf(42), cloche(tmdb, setOf(40, 41, 42), noted = HashSet(noted)))
        }
    }

    @Test fun `WWE hebdomadaire - exactement comme avant`() {
        val r = java.util.Random(7)
        repeat(3000) {
            val all = (1..8).map { ep(it, lundi.plusDays(it * 7L + r.nextInt(2)), "tt0185103", "WWE Raw", 34, 1) }
            // mémoire : certains sous ce numéro, d'autres sous un autre numéro (autre source), au même jour ou à ±1
            val noted = all.filter { r.nextInt(3) == 0 }.flatMap { e -> val autre = r.nextBoolean(); val d = e.airInstant.atZone(java.time.ZoneOffset.UTC).toLocalDate()
                listOf(if (autre) "tt0185103:2026:${e.episode}" else e.key, if (autre) "tt0185103@${d.plusDays(r.nextInt(3) - 1L)}" else e.dayKey666) }.toSet()
            val ancien = all.filter { it.key in noted || it.dayKeys666.any { d -> d in noted } }.map { it.key }.toSet()
            assertEquals(ancien, Voisins666.already(all, noted))
        }
        assertFalse(Voisins666.daily(ep(2, lundi.plusDays(1), name = "WWE SmackDown"), suite(3, name = "WWE SmackDown")))
    }

    @Test fun `deux episodes le meme jour (jumeaux) et series melangees`() {
        val jumeaux = markTwins666(listOf(ep(1, lundi), ep(2, lundi), ep(3, lundi.plusDays(1))))
        assertEquals(listOf(1, 2, 3), cloche(jumeaux, setOf(1), setOf(1, 2), setOf(1, 2, 3)))
        val a = suite(4); val b = suite(4, id = "tt11")
        val noted = a.flatMap { listOf(it.key, it.dayKey666) }.toSet()
        assertEquals(a.map { it.key }.toSet(), Voisins666.already(a + b, noted))
    }

    @Test fun `fichier date - quotidienne au jour exact, hebdomadaire comme avant`() {
        val mardi = setOf(LocalDate.parse("2026-12-08"))
        fun why(t: String, daily: Boolean) = CalendarVfRule666.rejectReason(t, "1080p", 1, 2, mardi, listOf("Quotidienne"), daily)
        assertNotNull("le fichier de lundi n'est pas mardi", why("Quotidienne.2026.12.07.VFF.1080p.WEB", true))
        assertNotNull(why("Quotidienne.2026.12.09.VFF.1080p.WEB", true))
        for (l in listOf("VF", "VFF", "VFQ", "MULTi.VF", "FRENCH")) { assertNull(l, why("Quotidienne.2026.12.08.$l.1080p.WEB", true)); assertNull(l, why("Quotidienne.S01E02.$l.1080p.WEB", true)) }
        assertNull("numéro exact : ±1 jour toléré", why("Quotidienne.S01E02.2026.12.07.VFF.1080p.WEB", true))
        assertFalse(CalendarVfRule666.namesEpisode("Quotidienne.2026.12.07.VFF.1080p", 1, 2, mardi, daily = true))
        assertTrue(CalendarVfRule666.namesEpisode("Quotidienne.2026.12.08.VFF.1080p", 1, 2, mardi, daily = true))
        assertNull("WWE : ±1 jour comme avant", CalendarVfRule666.rejectReason("WWE.RAW.2026.12.07.VFF.1080p", null, 34, 50, mardi))
        // la diffusion du soir aux États-Unis est le lendemain chez nous : le fichier porte le jour américain
        assertEquals(LocalDate.parse("2026-12-07"), Voisins666.nameDay(Instant.parse("2026-12-08T01:00:00Z")))
        assertEquals(LocalDate.parse("2026-12-07"), Voisins666.nameDay(Instant.parse("2026-12-07T19:00:00Z")))
    }
}
