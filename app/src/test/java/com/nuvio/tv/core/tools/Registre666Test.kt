package com.nuvio.tv.core.tools

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 31/12 (lot 1, problème 8) : la liste des enregistrements ne se retrouve jamais vide. */
class Registre666Test {
    private fun temp() = kotlin.io.path.createTempDirectory("registre666").toFile()
    private val dir = File("/disque/666TVF")
    private val MB = 1024L * 1024

    private fun rec(id: String, name: String, status: Record666.Status = Record666.Status.DONE, keep: Boolean = false, watched: Long = 0) = Record666.Rec(
        id = id, title = id, contentName = id, contentId = id, contentType = "movie", videoId = null, season = null, episode = null,
        episodeTitle = null, year = null, quality = "1080p", url = "https://debrid/jeton-secret", headers = mapOf("Authorization" to "secret"),
        path = File(dir, name).path, posterUrl = "https://image/x.jpg", backdropUrl = null, logoUrl = null, total = 10 * MB, status = status,
        error = null, addedAt = 1, usb = true, keep = keep, watchedAt = watched
    )

    private val a = """[{"id":"a"}]"""
    private val b = """[{"id":"a"},{"id":"b"}]"""
    private val c = """[{"id":"a"},{"id":"b"},{"id":"c"}]"""

    @Test fun `ecrire puis relire`() {
        val f = File(temp(), "l.json")
        Registre666.write(f, a); Registre666.write(f, b)
        assertEquals(Registre666.Read(b, Registre666.Origin.MAIN, null), Registre666.read(f))
        assertEquals(setOf("l.json", "l.json.avant"), f.parentFile!!.list()!!.toSet())
    }

    @Test fun `coupure a chaque etape de l'ecriture - l'ancienne liste ou la nouvelle, jamais vide`() {
        // l'état du dossier après chaque étape de write(c), la liste étant b et la version d'avant a
        val steps = mutableListOf<Map<String, String>>()
        for (n in 0..b.length step 5) steps += mapOf("l" to b, "l.avant" to a, "l.avant.tmp" to b.take(n))
        steps += mapOf("l" to b, "l.avant" to b)
        for (n in 0..c.length step 5) steps += mapOf("l" to b, "l.avant" to b, "l.tmp" to c.take(n))
        steps += mapOf("l" to c, "l.avant" to b)
        steps.forEach { s ->
            val d = temp()
            s.forEach { (n, t) -> File(d, n).writeText(t) }
            val r = Registre666.read(File(d, "l"))
            assertTrue("$s", r.text == b || r.text == c)
            // et l'écriture suivante remarche
            Registre666.write(File(d, "l"), c)
            assertEquals(c, Registre666.read(File(d, "l")).text)
            d.deleteRecursively()
        }
    }

    @Test fun `liste coupee par l'ancienne version - la version d'avant revient, l'illisible est garde`() {
        val f = File(temp(), "l")
        Registre666.write(f, a); Registre666.write(f, b)
        f.writeText(c.take(20))
        val r = Registre666.read(f)
        assertEquals(a, r.text); assertEquals(Registre666.Origin.PREVIOUS, r.origin)
        assertEquals(c.take(20), r.aside!!.readText())
    }

    @Test fun `rien de lisible - rien n'est ecrase, l'original est mis de cote`() {
        val f = File(temp(), "l").apply { writeText("") }
        val r = Registre666.read(f)
        assertNull(r.text); assertEquals(Registre666.Origin.NONE, r.origin); assertTrue(r.aside!!.exists())
        // écriture par-dessus une liste devenue illisible entre-temps
        f.writeText("[{cassé"); Registre666.write(f, a)
        assertEquals(a, f.readText())
        assertTrue(f.parentFile!!.listFiles()!!.any { it.name.startsWith("l.illisible-") && it.readText() == "[{cassé" })
    }

    @Test fun `ecriture impossible - la liste d'avant reste entiere`() {
        val d = temp(); val f = File(d, "l")
        Registre666.write(f, a); Registre666.write(f, b)
        File(d, "l.tmp").mkdirs() // l'écriture à côté échoue (comme un stockage plein)
        assertTrue(runCatching { Registre666.write(f, c) }.isFailure)
        assertEquals(b, Registre666.read(f).text)
    }

    @Test fun `l'ancienne liste actuelle est lue sans perte`() {
        val f = File(temp(), "l")
        val list = listOf(rec("tt1", "a.mkv", watched = 5), rec("tt2", "b.mkv", keep = true), rec("tt3", "c.mkv", Record666.Status.RUNNING))
        f.writeText(Record666.toJson(list).toString())
        assertEquals(list, Record666.fromJson(JSONArray(Registre666.read(f).text!!)))
    }

    // ---------- Retrouver ce qui est sur le disque ----------

    private fun disk(name: String, size: Long = 5 * MB) = Registre666.Disk(name, size, 777)

    @Test fun `tout est perdu sauf les films - ils reviennent, marques Garder`() {
        val out = Registre666.merge(emptyList(), emptyList(), dir, true, listOf(
            disk("Dune (2024).mkv"), disk("Monstre S04E05.mp4"), disk("100% Loup.avi"),
            disk("Coupé (2020).mkv.part"), disk(".effacer-1-x.mkv"), disk("666tv_memoire.json"), disk("petit.mkv", 1000)
        ), lost = true, busy = emptySet())
        assertEquals(listOf("Dune · 2024 · null", "Monstre · null · 5", "100% Loup · null · null"), out.map { "${it.contentName} · ${it.year} · ${it.episode}" })
        assertTrue(out.all { it.keep && it.status == Record666.Status.DONE && it.url.isEmpty() && !Record666.shouldAutoDelete(it, Long.MAX_VALUE) })
        assertEquals(3, out.map { it.id }.distinct().size)
        // au démarrage suivant : rien en double
        assertEquals(out, Registre666.merge(out, emptyList(), dir, true, listOf(disk("Dune (2024).mkv"), disk("Monstre S04E05.mp4"), disk("100% Loup.avi")), false, emptySet()))
    }

    @Test fun `avec la copie du disque - la vraie fiche revient, meme si le film etait marque Vu`() {
        val copy = listOf(rec("tt1", "Dune (2024).mkv", watched = 1), rec("tt2", "Effacé.mkv"), rec("tt3", "En cours.mkv", Record666.Status.QUEUED))
        val out = Registre666.merge(emptyList(), copy, File("/autre/666TVF"), true, listOf(disk("Dune (2024).mkv")), lost = true, busy = emptySet())
        assertEquals(listOf("tt1", "tt3"), out.map { it.id }) // le film effacé depuis ne réapparaît pas
        assertEquals("/autre/666TVF/Dune (2024).mkv", out[0].path)
        assertTrue(out[0].keep); assertFalse(Record666.shouldAutoDelete(out[0], Long.MAX_VALUE))
        assertEquals(Record666.Status.FAILED, out[1].status); assertEquals(Registre666.RELAUNCH, out[1].error)
    }

    @Test fun `disque vide ou absent - rien n'est retire de la liste, les marques ne changent pas`() {
        val list = listOf(rec("tt1", "a.mkv", watched = 9), rec("tt2", "b.mkv", Record666.Status.RUNNING))
        assertEquals(list, Registre666.merge(list, emptyList(), dir, true, emptyList(), false, emptySet()))
        assertEquals(list, Registre666.merge(list, list.map { it.copy(keep = true) }, dir, true, listOf(disk("a.mkv")), false, emptySet()))
    }

    @Test fun `liste en bon etat et copie du disque en retard - un enregistrement retire ne revient pas`() {
        val copy = listOf(rec("tt5", "x.mkv", Record666.Status.FAILED), rec("tt6", "y.mkv"))
        assertEquals(0, Registre666.merge(emptyList(), copy, dir, true, emptyList(), lost = false, busy = emptySet()).size)
        // en train d'être effacé : pas « retrouvé »
        assertEquals(0, Registre666.merge(emptyList(), copy, dir, true, listOf(disk("y.mkv")), false, setOf(File(dir, "y.mkv").path)).size)
    }

    @Test fun `copie du disque et sauvegarde - aucun lien, aucun en-tete`() {
        val r = rec("tt1", "a.mkv").copy(error = "échec https://debrid/jeton-secret")
        val text = Record666.toJson(listOf(Registre666.safe(r))).toString()
        assertFalse(text, "secret" in text); assertFalse(text, "debrid" in text)
        assertEquals("tt1", Record666.fromJson(JSONArray(text)).single().id)
    }

    @Test fun `film retrouve mais incomplet - jamais termine`() {
        val out = Registre666.merge(emptyList(), listOf(rec("tt1", "a.mkv").copy(serverTotal = 9 * MB)), dir, true, listOf(disk("a.mkv", 5 * MB)), true, emptySet()).single()
        assertEquals(Record666.Status.FAILED, out.status); assertEquals(Registre666.INCOMPLETE, out.error); assertTrue(out.fromZero)
    }
}
