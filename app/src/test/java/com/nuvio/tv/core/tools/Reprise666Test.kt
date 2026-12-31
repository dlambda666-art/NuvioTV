package com.nuvio.tv.core.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 31/12 (lot 1, problème 2) : jamais deux fichiers collés, et la reprise du même lien intacte. */
class Reprise666Test {
    private fun rec(url: String, path: String = "/d/film.mkv", fromZero: Boolean = false) = Record666.Rec(
        id = "tt1", title = "t", contentName = "t", contentId = "tt1", contentType = "movie", videoId = null, season = null, episode = null,
        episodeTitle = null, year = null, quality = "", url = url, headers = emptyMap(), path = path, posterUrl = null, backdropUrl = null,
        logoUrl = null, total = 1000, status = Record666.Status.FAILED, error = null, addedAt = 0, usb = true, serverTotal = 1000, fromZero = fromZero
    )

    @Test fun `relancer - meme lien on reprend, autre lien on repart de zero`() {
        val old = rec("https://x/a")
        assertTrue(Reprise666.keepsPart(old, "https://x/a", old.path))
        assertFalse(Reprise666.keepsPart(old, "https://x/b", old.path))
        assertFalse(Reprise666.keepsPart(old, "https://x/a", "/d/film.mp4"))
        assertFalse(Reprise666.keepsPart(null, "https://x/a", old.path))                       // morceau d'origine inconnue
        assertFalse(Reprise666.keepsPart(rec(""), "", old.path))                               // fiche retrouvée sans lien
        assertFalse(Reprise666.keepsPart(rec("https://x/a", fromZero = true), "https://x/a", old.path)) // l'ancien n'a pas encore été jeté
    }

    @Test fun `en-tete Content-Range`() {
        assertEquals(Reprise666.Range(100, 200), Reprise666.contentRange("bytes 100-199/200"))
        assertEquals(Reprise666.Range(100, null), Reprise666.contentRange("bytes 100-199/*"))
        assertEquals(Reprise666.Range(null, 200), Reprise666.contentRange("bytes */200"))
        listOf(null, "", "n'importe quoi", "bytes a-b/c").forEach { assertEquals(Reprise666.Range(null, null), Reprise666.contentRange(it)) }
    }

    @Test fun `la suite recue est-elle la bonne`() {
        val r = Reprise666::contentRange
        assertTrue(Reprise666.continues(100, r("bytes 100-199/200"), 200))
        assertTrue(Reprise666.continues(100, r("bytes 100-199/200"), 0))      // premier essai depuis la mise à jour : taille pas encore notée
        assertTrue(Reprise666.continues(100, r(null), 200))                   // serveur qui n'annonce rien : comme avant
        assertTrue(Reprise666.continues(100, r("bytes 100-199/*"), 200))
        assertFalse(Reprise666.continues(100, r("bytes 100-299/300"), 200))   // autre fichier
        assertFalse(Reprise666.continues(100, r("bytes 0-199/200"), 200))     // il renvoie tout depuis le début
    }

    @Test fun `rien a ajouter - termine seulement si la taille est la bonne`() {
        val r = Reprise666::contentRange
        assertTrue(Reprise666.complete(200, r("bytes */200"), 200))
        assertTrue(Reprise666.complete(200, r(null), 200))
        assertTrue(Reprise666.complete(200, r(null), 0))                      // taille jamais annoncée : comme avant
        assertFalse(Reprise666.complete(500, r("bytes */200"), 0))            // second fichier plus petit que le morceau
        assertFalse(Reprise666.complete(500, r(null), 800))
        assertFalse(Reprise666.complete(200, r("bytes */200"), 800))          // le lien ne donne plus le même fichier
    }

    @Test fun `jeter un morceau - le nom est libre tout de suite, un nouveau du meme nom n'est pas touche`() {
        val d = kotlin.io.path.createTempDirectory("reprise666").toFile()
        val f = File(d, "film.mkv.part").apply { writeText("ancien") }
        assertTrue(Reprise666.discard(f)); assertFalse(f.exists()); assertEquals(0, d.list()!!.size)
        f.writeText("nouveau")
        assertTrue(Reprise666.discard(File(d, "absent")))
        assertEquals("nouveau", f.readText())
        d.deleteRecursively()
    }

    @Test fun `menage au demarrage - seulement ce que Frank a mis de cote`() {
        assertTrue(Reprise666.isTrash(".effacer-123456-film.mkv.part"))
        listOf("film.mkv", "film.mkv.part", ".effacer-film.mkv", "effacer-12-film.mkv", ".img").forEach { assertFalse(it, Reprise666.isTrash(it)) }
    }

    @Test fun `le lien et l'etat du morceau survivent a un redemarrage`() {
        val r = rec("https://x/a", fromZero = true)
        assertEquals(listOf(r), Record666.fromJson(Record666.toJson(listOf(r))))
        // fiche écrite par la 2.0.183 : reprise normale, rien n'est jeté
        val old = Record666.toJson(listOf(rec("https://x/a").copy(serverTotal = 0))).toString()
        assertFalse("fromZero" in old)
        assertFalse(Record666.fromJson(org.json.JSONArray(old)).single().fromZero)
    }

    @Test fun `coupure de courant - on ne repart que de ce que le disque a confirme`() {
        assertEquals(64L, Reprise666.resumeAt(100, 64)); assertEquals(100L, Reprise666.resumeAt(100, 100))
        assertEquals(0L, Reprise666.resumeAt(50, 64))    // plus court que confirmé : le disque a perdu des données
        assertEquals(0L, Reprise666.resumeAt(100, -1))   // morceau d'une version d'avant : jamais confirmé
        assertEquals(0L, Reprise666.resumeAt(100, 0))
    }

    @Test fun `couper la fin douteuse d'un morceau`() {
        val f = File.createTempFile("reprise", ".part").apply { writeBytes(ByteArray(100) { it.toByte() }) }
        assertTrue(Reprise666.cutTo(f, 64)); assertTrue(f.readBytes().contentEquals(ByteArray(64) { it.toByte() }))
        assertFalse(Reprise666.cutTo(File(f.path + "/absent"), 3)); f.delete()
    }

    @Test fun `au demarrage - un termine pas entier n'est plus termine`() {
        val h = Reprise666::health
        assertEquals(Reprise666.Health.OK, h(100, 100, 100, -1)); assertEquals(Reprise666.Health.OK, h(100, 100, -1, -1)) // disque débranché
        assertEquals(Reprise666.Health.OK, h(0, -1, 57, -1))        // enregistrement d'avant : taille inconnue, on n'y touche pas
        assertEquals(Reprise666.Health.INCOMPLETE, h(100, 100, 57, -1)); assertEquals(Reprise666.Health.INCOMPLETE, h(100, 100, 0, -1))
        assertEquals(Reprise666.Health.RENAME, h(100, 100, -1, 100)); assertEquals(Reprise666.Health.INCOMPLETE, h(100, 64, -1, 100)); assertEquals(Reprise666.Health.INCOMPLETE, h(100, 100, -1, 64))
    }
}
