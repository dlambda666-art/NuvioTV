package com.nuvio.tv.core.tools

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

/** 31/12 (lot 1) : jamais « terminé » pour un fichier incomplet. */
class Entier666Test {
    private fun file(b: ByteArray) = File.createTempFile("entier", ".mkv").apply { writeBytes(b); deleteOnExit() }
    private fun content(b: ByteArray) = Entier666.content(file(b))
    private fun h(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    /** En-tête EBML (5 octets de contenu), puis un segment de [body] octets annoncé sur 8 octets. */
    private fun mkv(body: Int, announced: Long = body.toLong()) = h(0x1A, 0x45, 0xDF, 0xA3, 0x85, 1, 2, 3, 4, 5) + h(0xEC, 0x82, 0, 0) /* vide */ +
        h(0x18, 0x53, 0x80, 0x67, 0x01) + ByteArray(7) { (announced shr (8 * (6 - it))).toByte() } + ByteArray(body)
    private fun mp4(vararg boxes: Pair<String, Int>) = ByteArrayOutputStream().also { o ->
        DataOutputStream(o).run { boxes.forEach { (t, n) -> writeInt(n + 8); writeBytes(t); write(ByteArray(n)) } }
    }.toByteArray()

    @Test fun `mkv - entier, coupe n'importe ou, longueur inconnue`() {
        val m = mkv(5000)
        assertEquals(Entier666.Content.COMPLETE, content(m))
        for (n in 64 until m.size step 97) assertEquals("coupé à $n", Entier666.Content.CUT, content(m.copyOf(n)))
        assertEquals(Entier666.Content.CUT, content(mkv(5000, 60_000_000_000L)))
        val live = h(0x1A, 0x45, 0xDF, 0xA3, 0x85, 1, 2, 3, 4, 5, 0x18, 0x53, 0x80, 0x67, 0x01, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF) + ByteArray(500)
        assertEquals(Entier666.Content.UNKNOWN, content(live))
    }

    @Test fun `mp4 - index au debut ou a la fin, coupe avant la fin`() {
        val end = mp4("ftyp" to 16, "mdat" to 4000, "moov" to 300)
        assertEquals(Entier666.Content.COMPLETE, content(end))
        assertEquals(Entier666.Content.COMPLETE, content(mp4("ftyp" to 16, "moov" to 300, "mdat" to 4000)))
        for (n in 64 until end.size step 53) assertEquals("coupé à $n", Entier666.Content.CUT, content(end.copyOf(n)))
        // coupé pile entre deux blocs : l'index manque
        assertEquals(Entier666.Content.CUT, content(mp4("ftyp" to 16, "mdat" to 4000)))
    }

    @Test fun `page d'erreur a la place du film`() {
        assertEquals(Entier666.Content.NOT_VIDEO, content("<!DOCTYPE html><html><body>Connectez-vous au WiFi</body></html>".toByteArray()))
        assertEquals(Entier666.Content.NOT_VIDEO, content("""{"error":"lien expiré, réessaie plus tard"}""".toByteArray()))
        assertEquals(Entier666.Content.UNKNOWN, content(ByteArray(300) { (it * 7).toByte() }))
    }

    @Test fun `termine seulement avec une preuve`() {
        val u = Entier666.Content.UNKNOWN
        assertEquals(Entier666.Verdict.DONE, Entier666.verdict(1000, 1000, false, u))
        assertEquals(Entier666.Verdict.INCOMPLETE, Entier666.verdict(999, 1000, false, u))
        assertEquals(Entier666.Verdict.INCOMPLETE, Entier666.verdict(999, 1000, true, Entier666.Content.COMPLETE))
        assertEquals(Entier666.Verdict.INCOMPLETE, Entier666.verdict(0, 0, true, u))
        // taille jamais annoncée : il faut que le serveur ou la vidéo le confirme
        assertEquals(Entier666.Verdict.CONFIRM, Entier666.verdict(1000, 0, false, u))
        assertEquals(Entier666.Verdict.DONE, Entier666.verdict(1000, 0, true, u))
        assertEquals(Entier666.Verdict.DONE, Entier666.verdict(1000, 0, false, Entier666.Content.COMPLETE))
        // la vidéo se dit plus longue : refusée, même si le serveur dit que c'est tout
        assertEquals(Entier666.Verdict.CUT, Entier666.verdict(1000, 1000, true, Entier666.Content.CUT))
        assertEquals(Entier666.Verdict.NOT_VIDEO, Entier666.verdict(1000, 1000, true, Entier666.Content.NOT_VIDEO))
    }

    // ---------- 01/01 (lot 2, problème 7) ----------

    private val mo = 1024L * 1024
    private val go = 1024 * mo
    private val ok = Entier666.Content.COMPLETE

    @Test fun `archive a la place du film - jamais terminee`() {
        for (sig in listOf(h(0x52, 0x61, 0x72, 0x21, 0x1A, 7, 0), h(0x50, 0x4B, 3, 4), h(0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C), h(0x1F, 0x8B, 8))) {
            val c = content(sig + ByteArray(5000) { (it * 7).toByte() })
            assertEquals(Entier666.Content.NOT_VIDEO, c)
            assertEquals(Entier666.Verdict.NOT_VIDEO, Entier666.verdict(5000, 5000, true, c))
        }
    }

    @Test fun `petit clip a la place du film - a verifier`() {
        assertEquals("3 Mo au lieu de 4,0 Go", Entier666.doubt(3 * mo, 4 * go, false, ok))
        assertEquals("3 Mo au lieu de 1,5 Go", Entier666.doubt(3 * mo, 3 * go / 2, true, ok))
        assertEquals("tout petit fichier (3 Mo)", Entier666.doubt(3 * mo, 0, false, ok))
        assertEquals("tout petit fichier (3 Mo)", Entier666.doubt(3 * mo, 0, true, ok))
    }

    @Test fun `bons fichiers - aucune alerte`() {
        assertEquals(null, Entier666.doubt(4 * go, 4 * go, false, ok))
        assertEquals(null, Entier666.doubt(3 * go, 4 * go, false, Entier666.Content.UNKNOWN))
        assertEquals(null, Entier666.doubt(2 * go, 0, false, ok))
        // le lien annonce la saison entière, le fichier est un seul épisode
        assertEquals(null, Entier666.doubt(1 * go, 30 * go, true, ok))
        // court-métrage annoncé petit et reçu petit
        assertEquals(null, Entier666.doubt(40 * mo, 41 * mo, false, ok))
        // pile à la moitié : on ne signale pas
        assertEquals(null, Entier666.doubt(2 * go, 4 * go, false, ok))
    }

    @Test fun `ancien enregistrement coupe ou pas une video - a verifier`() {
        assertEquals("il manque un morceau", Entier666.doubt(2 * go, 2 * go, false, Entier666.Content.CUT))
        assertEquals("ce n'est pas une vidéo", Entier666.doubt(2 * go, 2 * go, false, Entier666.Content.NOT_VIDEO))
    }

    @Test fun `vrai film sur le disque ou simple adresse - lu dans le fichier, sans le toucher`() {
        val d = java.nio.file.Files.createTempDirectory("lieu").toFile()
        fun f(n: String, b: ByteArray) = java.io.File(d, n).apply { writeBytes(b) }
        val mkv = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()) + ByteArray(2_000_000)
        val cas = listOf(
            f("film.mkv", mkv) to Entier666.Lieu.DISQUE,
            f("gros.mkv", ByteArray(2_000_000) { 7 }) to Entier666.Lieu.DISQUE,          // format inconnu mais un vrai contenu
            f("liste.mkv", "#EXTM3U\n#EXTINF:6,\nhttps://exemple.invalid/1.ts\n".repeat(3000).toByteArray()) to Entier666.Lieu.DISTANT,
            f("adresse.mkv", "https://exemple.invalid/film.mkv".toByteArray()) to Entier666.Lieu.DISTANT,
            f("court.mkv", "http://a.b".toByteArray()) to Entier666.Lieu.DISTANT,
            f("page.mkv", "<html><body>expiré</body></html>".toByteArray()) to Entier666.Lieu.PAS_UN_FILM,
            f("vide.mkv", ByteArray(0)) to Entier666.Lieu.PAS_UN_FILM,
            java.io.File(d, "absent.mkv") to Entier666.Lieu.INCONNU
        )
        for ((x, attendu) in cas) {
            val avant = if (x.exists()) x.readBytes() to x.lastModified() else null
            assertEquals(x.name, attendu, Entier666.lieu(x))
            if (avant != null) { assertArrayEquals(avant.first, x.readBytes()); assertEquals(avant.second, x.lastModified()) }
        }
        d.deleteRecursively()
    }
}
