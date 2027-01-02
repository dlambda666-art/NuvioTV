package com.nuvio.tv.core.tools

import com.nuvio.tv.domain.model.Stream
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 02/01/2027 : le bon film sous la bonne fiche, et jamais une adresse à la place du film. */
class Identite666Test {
    private fun s(n: String, from: String = "Les 4 cavaliers") = Stream(
        name = n, title = null, description = null, url = "https://x/$n", ytId = null, infoHash = null,
        fileIdx = null, externalUrl = null, behaviorHints = null, addonName = from, addonLogo = null
    )
    private val depp = Identite666.Fiche(1567605, listOf("Scrooge", "Ebenezer"), 2026)
    private val horreur = Identite666.Fiche(1749825, listOf("Ebenezer Scrooge: A Christmas Carol Horror"), 2026)
    private val quatre = Identite666.Fiche(617126, listOf("Les 4 Fantastiques : Premiers pas", "The Fantastic 4: First Steps"), 2025)
    private fun run(self: Int, titles: Set<String>, vararg files: String, tmdb: List<Identite666.Fiche>? = listOf(depp, horreur, quatre)) =
        runBlocking { Identite666.sort(files.map { s(it) }, "tt1", titles) { tmdb?.let { self to it } } }.map { it.stream.name to it.doubt }

    @Test fun `Scrooge - le film de Depp ne va plus sous la fiche du film d'horreur, ni l'inverse`() {
        val h = horreur.names.toSet(); val d = depp.names.toSet()
        for (f in listOf("Scrooge.2026.FRENCH.1080p.WEB-FW", "Ebenezer.2026.MULTi.VFQ.1080p.WEB-FW")) {
            assertEquals(f, emptyList<Any>(), run(horreur.id, h, f)); assertEquals(f, listOf(f to null), run(depp.id, d, f))
        }
        val f = "Ebenezer.Scrooge.A.Christmas.Carol.Horror.2026.FRENCH.1080p.WEB"
        assertEquals(emptyList<Any>(), run(depp.id, d, f)); assertEquals(listOf(f to null), run(horreur.id, h, f))
    }

    @Test fun `un autre film de l'annee d'a cote ne passe plus`() =
        assertEquals(emptyList<Any>(), run(1, setOf("Film Essai"), "Les.4.Fantastiques.Premiers.Pas.2025.TRUEFRENCH.1080p.WEB", "The.Fantastic.4.First.Steps.2025.MULTi.VFF.1080p.WEB"))

    @Test fun `vraies VF, VFQ et MULTi VF - jamais refusees`() {
        val t = setOf("Runner", "Le Transport", "L'Été & la mer", "Mission: Impossible - The Final Reckoning", "1984", "The Cut", "The Lieutenant's Woman")
        for (f in listOf("Runner.2026.VFQ.1080p.WEB", "Le.Transport.2026.FRENCH.1080p.WEB.mkv", "Le Transport (2026) MULTi VF 1080p", "L.Ete.et.la.mer.2026.VFF.1080p",
            "Mission.Impossible.The.Final.Reckoning.2025.MULTi.VFQ.1080p", "Runner.EXTENDED.2026.VFF.1080p", "Runner.FRENCH.1080p.WEB.2026", "Runner.TRUEFRENCH.1080p.WEB",
            "1984.1984.FRENCH.1080p", "Runner.FRENCH.HDR.2026.1080p.WEB", "Runner.Fr.VFQ.2026.1080p.WEB", "Runner.CANADIAN.FRENCH.2026.1080p.WEB", "The.Lieutenants.Woman.2026.VFQ.1080p", "The.Lieutenant.s.Woman.2026.VFQ.1080p", "Runner.MULTi.VFQ.AMZN.2026.1080p.WEB", "The.Cut.2026.VFQ.1080p", "[ www.site.com ] Runner.2026.FRENCH.1080p"))
            assertEquals(f, listOf(f to null), run(9, t, f, tmdb = emptyList()))
    }

    @Test fun `titre inattendu ou TMDB en panne - garde, en dernier, et signale`() {
        val rare = "La.Course.Folle.2026.VFQ.1080p.WEB"; val bon = "Runner.2026.VFF.1080p.WEB"
        for (tmdb in listOf(emptyList<Identite666.Fiche>(), null)) {
            val r = run(9, setOf("Runner"), rare, bon, tmdb = tmdb)
            assertEquals(listOf(bon, rare), r.map { it.first }); assertNull(r[0].second); assertEquals("le fichier s'appelle « la course folle »", r[1].second)
        }
        // TMDB reconnaît le même film sous ce nom : rien à signaler
        assertEquals(listOf(rare to null), run(9, setOf("Runner"), rare, tmdb = listOf(Identite666.Fiche(9, listOf("La Course folle"), 2026))))
        // même nom, mais vingt ans plus tôt : ce n'est pas une preuve contre lui
        assertEquals(1, run(9, setOf("Runner"), rare, tmdb = listOf(Identite666.Fiche(3, listOf("La Course folle"), 2006))).size)
    }

    @Test fun `galas WWE et UFC - rien ne change`() {
        for ((t, f) in listOf("WWE Survivor Series: WarGames 2026" to "WWE.Survivor.Series.2026.FRENCH.1080p.WEB-HEEL", "UFC 300: Pereira vs Hill" to "UFC.300.2026.12.20.FRENCH.1080p.WEB"))
            assertEquals(listOf(f to null), run(9, setOf(t), f, tmdb = listOf(Identite666.Fiche(3, listOf("WWE Survivor Series"), 2025))))
    }

    @Test fun `origine - nom et cavalier, jamais de lien ni de cle`() {
        assertEquals("Film.2026.VFF.1080p.mkv · Comet666", Identite666.origin("Film.2026.VFF.1080p.mkv https://x.org/a?k=1 apikey=abc magnet:?xt=1", "Comet666"))
        val r = Record666.Rec("i", "t", "t", "tt1", "movie", "tt1", null, null, null, "2026", "1080p", "https://x", emptyMap(), "/x/t.mkv", null, null, null, 1, Record666.Status.DONE, null, 1, true,
            origin = "Film.2026.mkv · Comet666", nameDoubt = "le fichier s'appelle « x »")
        assertEquals(r, Record666.fromJson(JSONArray(Record666.toJson(listOf(r)).toString())).single())
        // une fiche d'une version d'avant se lit toujours
        assertNull(Record666.fromJson(JSONArray(Record666.toJson(listOf(r.copy(origin = null, nameDoubt = null))).toString())).single().origin)
    }

    private fun content(t: String) = File.createTempFile("faux", ".mkv").apply { writeText(t); deleteOnExit() }.let { Entier666.content(it) }

    @Test fun `liste de lecture ou simple adresse - jamais un film termine`() {
        for (t in listOf("#EXTM3U\n#EXT-X-VERSION:3\n" + "#EXTINF:6,\nhttps://x.invalid/1.ts\n".repeat(900), "\uFEFF#EXTM3U\n#EXTINF:1,\nhttps://x.invalid/1", "https://x.invalid/film.mkv?token=aaaaaaaaaaaaaaaaaaaa", "[playlist]\nFile1=https://x.invalid/1")) {
            val c = content(t); assertEquals(t.take(20), Entier666.Content.NOT_VIDEO, c); assertEquals(Entier666.Verdict.NOT_VIDEO, Entier666.verdict(t.length.toLong(), t.length.toLong(), true, c))
        }
        assertTrue(Entier666.nothing(500_000, Entier666.Content.UNKNOWN)); assertFalse(Entier666.nothing(700L * 1024 * 1024, Entier666.Content.UNKNOWN)); assertFalse(Entier666.nothing(500_000, Entier666.Content.COMPLETE))
    }
}
