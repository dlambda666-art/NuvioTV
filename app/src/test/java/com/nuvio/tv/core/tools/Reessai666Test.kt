package com.nuvio.tv.core.tools

import com.nuvio.tv.core.tools.Reessai666.Resultat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 02/01/2027 : films en échec retentés 2 fois par jour pendant 14 jours. */
class Reessai666Test {
    private val h = 3_600_000L; private val day = 24 * h; private val t0 = 1_800_000_000_000L
    private fun rec(id: String = "tt1", status: Record666.Status = Record666.Status.FAILED, auto: Boolean = true, season: Int? = null, at: Long = t0, doubt: String? = null, error: String? = "Lien mort", origin: String? = "A.mkv · Comet666") =
        Record666.Rec(id, "Film $id", "Film $id", id.substringBefore('_'), "movie", id, season, season, null, "2026", "1080p", "", emptyMap(), "/x/$id.mkv", null, null, null, -1, status, error, at, true, auto = auto, doubt = doubt, origin = origin)

    /** Une petite Shield : sa liste, son suivi, et le temps qui passe. */
    private inner class Shield(vararg r: Record666.Rec) {
        var recs = r.toList(); var suivis = emptyList<Reessai666.Suivi>(); val asked = ArrayList<Pair<String, Long>>()
        var now = t0; var busy = false; var waiting = emptySet<String>(); var answer: (Record666.Rec) -> Resultat = { Resultat.Rien("aucun lien trouvé") }
        fun tour(at: Long = now) { now = at; suivis = runBlocking { Reessai666.tour(Reessai666.fromJson(Reessai666.toJson(suivis)), { recs }, waiting, now, { busy }, {}) { r, _ -> asked += r.id to now; answer(r) } } }
        fun one(id: String = "tt1") = suivis.first { it.id == id }
        fun run(from: Long, to: Long) { var t = from; while (t <= to) { tour(t); t += 20 * 60_000L } }
    }

    @Test fun `deux fois par jour, 28 essais en 14 jours, puis arret - la fiche n'est jamais touchee`() {
        val s = Shield(rec()); val before = s.recs
        s.run(t0, t0 + 20 * day)
        assertEquals(28, s.asked.size); assertEquals(t0 + 12 * h, s.asked.first().second)
        assertTrue(s.asked.zipWithNext().all { (a, b) -> b.second - a.second in 12 * h..12 * h + h })
        assertTrue(s.asked.last().second <= t0 + 15 * day); assertTrue(s.one().ended!!.contains("28")); assertEquals(before, s.recs)
    }

    @Test fun `lien mort qui revit - recupere tout seul, puis plus rien`() {
        val s = Shield(rec()); s.tour(); s.tour(t0 + 12 * h); assertEquals(1, s.one().tries)
        // un lien est trouvé, mais il casse
        s.answer = { r -> s.recs = listOf(rec(status = Record666.Status.QUEUED, at = s.now)); Resultat.Lance(r.origin) }
        s.tour(t0 + 24 * h); assertEquals(2, s.one().tries); assertTrue(s.one().launched)
        s.tour(t0 + 25 * h); assertEquals("en cours : on ne note rien", 2, s.one().tries)
        s.recs = listOf(rec(error = "Ce lien ne donne pas une vidéo", at = s.now)); s.tour(t0 + 26 * h)
        assertEquals("échec : Ce lien ne donne pas une vidéo", s.one().log.last().what); assertEquals(listOf("A.mkv · Comet666"), s.one().bad)
        // le même lien remarche
        s.tour(t0 + 36 * h); assertEquals(3, s.one().tries); s.recs = listOf(rec(status = Record666.Status.DONE, error = null)); s.tour(t0 + 37 * h)
        assertEquals("enregistré en entier", s.one().log.last().what); val n = s.asked.size
        s.run(t0 + 38 * h, t0 + 10 * day); assertEquals("plus jamais relancé", n, s.asked.size)
        assertEquals(listOf("échec", "essai 1/28", "essai 2/28", "échec", "essai 3/28", "enregistré en entier"), s.one().log.map { it.what.substringBefore(" :") })
    }

    @Test fun `panne - ne compte pas, revient vite, et le film garde tous ses essais`() {
        val s = Shield(rec()); s.tour(); s.answer = { Resultat.Panne("Comet666 en panne") }
        s.run(t0 + 12 * h, t0 + 4 * day)
        assertEquals(0, s.one().tries); assertNull(s.one().ended); assertTrue(s.asked[1].second - s.asked[0].second in 30 * 60_000L..40 * 60_000L)
        assertTrue("au plus 8 fois par jour", s.asked.size <= 30); assertEquals("une seule ligne au journal", 2, s.one().log.size)
        s.answer = { Resultat.Rien("rien") }; s.run(t0 + 4 * day, t0 + 30 * day); assertEquals(28, s.one().tries)
        // une erreur imprévue est une panne, pas un échec
        val x = Shield(rec()); x.tour(); x.answer = { throw java.io.IOException("réseau") }; x.tour(t0 + 12 * h); assertEquals(0, x.one().tries); assertNull(x.one().ended)
    }

    @Test fun `panne sans fin - arret apres 30 jours`() {
        val s = Shield(rec()); s.tour(); s.answer = { Resultat.Panne("x") }; s.run(t0 + 12 * h, t0 + 31 * day); assertEquals(0, s.one().tries); assertTrue(s.one().ended!!.contains("30 jours"))
    }

    @Test fun `cinema - attend sans compter, puis reprend a la sortie`() {
        val s = Shield(rec()); s.tour(); s.answer = { Resultat.Cinema }; s.run(t0 + 12 * h, t0 + 60 * day)
        assertEquals(0, s.one().tries); assertNull("jamais abandonné pour ça", s.one().ended); assertEquals("noté une fois", 2, s.one().log.size)
        s.answer = { Resultat.Rien("rien") }; s.tour(t0 + 61 * day); assertEquals(1, s.one().tries)
        val x = Shield(rec()); x.tour(); x.answer = { Resultat.Exclu("film sorti avant 2025") }; x.run(t0 + 12 * h, t0 + 5 * day); assertEquals(1, x.asked.size); assertEquals("film sorti avant 2025", x.one().ended)
    }

    @Test fun `jamais pendant un enregistrement, un film regarde, ni deux films a la fois`() {
        val s = Shield(rec("tt1"), rec("tt2")); s.tour()
        for (st in listOf(Record666.Status.RUNNING, Record666.Status.QUEUED)) { s.recs = listOf(rec("tt1"), rec("tt2"), rec("tt9", st)); s.tour(t0 + 13 * h); assertTrue("$st", s.asked.isEmpty()) }
        s.recs = s.recs.take(2); s.busy = true; s.tour(t0 + 13 * h); assertTrue(s.asked.isEmpty())
        s.busy = false; s.tour(t0 + 13 * h); assertEquals(1, s.asked.size); s.tour(t0 + 13 * h + 1); assertEquals(listOf("tt1", "tt2"), s.asked.map { it.first }.sorted())
        // un enregistrement commence entre les deux : le second attend
        assertEquals(0, s.one("tt1").pannes)
    }

    @Test fun `jamais un fichier a verifier, un episode, un lien choisi a la main, ni une ancienne fiche mise de cote`() {
        val s = Shield(rec("tt1", Record666.Status.DONE, doubt = "0 Mo au lieu de 8,7 Go"), rec("tt2", season = 1), rec("tt3", auto = false), rec("tt4_averifier_5"), rec("tt5", at = t0 - 20 * day))
        s.run(t0, t0 + 3 * day); assertTrue(s.asked.toString(), s.asked.isEmpty()); assertTrue(s.suivis.isEmpty())
    }

    @Test fun `doublons - deja en file, deja enregistre, supprime`() {
        val s = Shield(rec()); s.tour(); s.waiting = setOf("tt1"); s.tour(t0 + 12 * h); assertTrue("déjà guetté ailleurs", s.asked.isEmpty())
        s.waiting = emptySet(); s.answer = { Resultat.Deja }; s.run(t0 + 13 * h, t0 + 3 * day); assertEquals(1, s.asked.size); assertEquals("déjà enregistré", s.one().ended)
        val x = Shield(rec()); x.tour(); x.recs = emptyList(); x.run(t0 + 12 * h, t0 + 3 * day); assertTrue(x.asked.isEmpty()); assertEquals("retiré de la liste", x.one().ended)
        // supprimé, puis un nouvel enregistrement auto échoue : on le suit
        x.recs = listOf(rec(at = t0 + 4 * day)); x.run(t0 + 4 * day, t0 + 5 * day); assertEquals(2, x.asked.size)
    }

    @Test fun `echec d'avant la mise a jour repris, suivi garde apres redemarrage, texte a l'ecran`() {
        val s = Shield(rec(at = t0 - 3 * day)); s.tour(); assertEquals("tout de suite", 1, s.asked.size)
        assertEquals(s.suivis, Reessai666.fromJson(Reessai666.toJson(s.suivis))); assertEquals(emptyList<Any>(), Reessai666.fromJson("{cassé"))
        assertTrue(Reessai666.line(s.one(), s.now)!!.contains("1/28")); assertNull(Reessai666.line(null, 0)); assertEquals(2, Reessai666.traces(s.one()).size)
        assertFalse(Reessai666.traces(s.one()).any { "://" in it })
    }
}
