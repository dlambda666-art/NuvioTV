package com.nuvio.tv.core.tools

import com.nuvio.tv.core.tools.Oeuvre666.Same
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 31/12 (lot 1) : deux œuvres différentes du même nom sont gardées toutes les deux. */
class Oeuvre666Test {
    private val known: (String) -> String? = { if (it == "tmdb:9") "tt1" else null }

    @Test fun `le numero de fiche, pas le titre`() {
        assertEquals("tt123", Oeuvre666.key("tt123")); assertEquals("tt123", Oeuvre666.key("tt123:4:5")); assertEquals("tt123", Oeuvre666.key(null, "tt123:4:5"))
        assertEquals("tmdb:42", Oeuvre666.key("tmdb:42:1:2")); assertEquals("tmdb:42", Oeuvre666.key("tmdb:movie:42")); assertEquals("kitsu:7", Oeuvre666.key("kitsu:7:3"))
        assertNull(Oeuvre666.key(null, "")); assertNull(Oeuvre666.key(" "))
    }

    @Test fun `la meme oeuvre ou pas`() {
        assertEquals(Same.YES, Oeuvre666.same("tt1", "tt1", known))
        assertEquals(Same.NO, Oeuvre666.same("tt1", "tt2", known))
        assertEquals(Same.YES, Oeuvre666.same("tt1", "tmdb:9", known)); assertEquals(Same.YES, Oeuvre666.same("tmdb:9", "tt1", known))
        assertEquals(Same.NO, Oeuvre666.same("tmdb:9", "tt2", known))
        assertEquals(Same.UNKNOWN, Oeuvre666.same("tmdb:8", "tt1", known)); assertEquals(Same.UNKNOWN, Oeuvre666.same(null, "tt1", known)); assertEquals(Same.UNKNOWN, Oeuvre666.same("kitsu:1", "tt1", known))
    }

    @Test fun `dans le doute - meme film si l'annee est la meme, sinon les deux sont gardes`() {
        assertTrue(Oeuvre666.decide(Same.UNKNOWN, false, "2024"))
        assertFalse(Oeuvre666.decide(Same.UNKNOWN, false, null)); assertFalse(Oeuvre666.decide(Same.UNKNOWN, true, "1998"))
        assertFalse(Oeuvre666.decide(Same.NO, false, "2024")); assertTrue(Oeuvre666.decide(Same.YES, true, null))
    }

    @Test fun `noms de fichiers - le premier garde le nom normal, le second porte sa fiche`() {
        assertEquals(listOf("Charmed S01E01.mkv", "Charmed S01E01 [tt6394324].mkv", "Charmed S01E01 (2).mkv"), Record666.fileNames("Charmed S01E01.mkv", "tt6394324").take(3).toList())
        assertEquals(listOf("X.mkv", "X [tmdb42].mkv"), Record666.fileNames("X.mkv", "tmdb:42").take(2).toList())
        assertEquals(listOf("X.mkv", "X (2).mkv", "X (3).mkv"), Record666.fileNames("X.mkv", null).take(3).toList())
        assertEquals("Charmed S01E01" to "tt6394324", Oeuvre666.untag("Charmed S01E01 [tt6394324]")); assertEquals("X" to "tmdb:42", Oeuvre666.untag("X [tmdb42]"))
        assertEquals("[REC] (2007)" to null, Oeuvre666.untag("[REC] (2007)"))
    }

    @Test fun `la fiche est relue dans le nom si la liste est perdue`() {
        val out = Registre666.merge(emptyList(), emptyList(), java.io.File("/d"), true, listOf(Registre666.Disk("Charmed S01E01 [tt6394324].mkv", 9_000_000, 1)), true, emptySet()).single()
        assertEquals("tt6394324", out.contentId); assertEquals("Charmed", out.contentName); assertEquals(1, out.season)
    }

    @Test fun `journal - lance seulement si c'est lance`() {
        assertEquals("⬇ Enregistrement auto lancé : Raw S1E2", AutoRecord666.journal("⬇ Enregistrement lancé · menu Enregistrements", "Raw S1E2"))
        listOf("Déjà enregistré", "Déjà en cours d'enregistrement").forEach { r ->
            val j = AutoRecord666.journal(r, "Raw S1E2")
            assertFalse(j, "auto lancé" in j); assertTrue(j, r in j && "rien lancé" in j)
        }
    }
}
