package com.nuvio.tv.core.tools

import com.nuvio.tv.core.tools.Reponse666.Appel
import com.nuvio.tv.core.tools.Reponse666.Etat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 01/01 (lot 2, problème 6) : une panne n'est jamais « pas de VF ». */
class Reponse666Test {
    private fun ok(h: String) = Appel(h, true, "")
    private fun ko(h: String, why: String = "HTTP 502") = Appel(h, false, why)
    private val cles = mapOf<String, Any>("c411" to "k", "yggreborn" to "k", "torbox_auto" to "k")
    private val tout = listOf(ok("api.themoviedb.org"), ok("yggreborn.org"), ok("yggreborn.org"), ok("c411.org"), ok("api.torbox.app"))
    private fun comet(calls: List<Appel>, broken: String? = null, ms: Long = 9_000, s: Map<String, Any> = cles) = Reponse666.judge("comet666", calls, s, broken, ms)
    private fun lumio(calls: List<Appel>, broken: String? = null, s: Map<String, Any> = mapOf("url" to "https://x")) = Reponse666.judge("lumio666", calls, s, broken, 3_000)

    @Test fun `Comet - tout repond, rien trouve - on peut croire rien`() = assertEquals(Etat.COMPLETE, comet(tout).first)

    @Test fun `Comet - YggReborn ou C411 en panne, meme une seule demande - jamais pas de VF`() {
        for (h in listOf("yggreborn.org", "c411.org")) {
            assertEquals(Etat.PARTIELLE, comet(tout.filter { it.host != h } + ko(h)).first)
            assertEquals(Etat.PARTIELLE, comet(tout + ko(h)).first)                      // une demande sur plusieurs
            assertEquals(Etat.PARTIELLE, comet(tout.filter { it.host != h }).first)      // pas interrogé
        }
        assertEquals("YggReborn HTTP 502", comet(tout + ko("yggreborn.org")).second)
        for (h in listOf("yggreborn.org", "c411.org")) assertTrue(Reponse666.blocks("comet666", comet(tout + ko(h)).first, 1L, 400L * 24 * 3600 * 1000))
    }

    @Test fun `Comet - autres cas`() {
        assertEquals(Etat.COMPLETE, comet(tout + ko("torrentio.strem.fun", "HTTP 403")).first)          // source secondaire
        assertEquals(Etat.PARTIELLE, comet(tout, ms = 56_000).first)                                     // à court de temps
        assertEquals(Etat.PARTIELLE, comet(tout, broken = "délai dépassé").first)
        assertEquals(Etat.PANNE, comet(tout.map { ko(it.host) }).first)
        assertEquals(Etat.PANNE, comet(emptyList()).first)
        // pas de clé C411 : on ne l'attend pas
        assertEquals(Etat.COMPLETE, comet(tout.filter { it.host != "c411.org" }, s = cles - "c411").first)
    }

    @Test fun `les autres cavaliers`() {
        assertEquals(Etat.COMPLETE, lumio(listOf(ok("api.themoviedb.org"), ok("lumio.fr"))).first)
        assertEquals(Etat.PANNE, lumio(listOf(ok("api.themoviedb.org"), ko("lumio.fr"))).first)
        assertEquals(Etat.PANNE, lumio(emptyList(), broken = "délai dépassé").first)
        assertEquals(Etat.PANNE, lumio(listOf(ko("api.themoviedb.org"))).first)
        assertEquals(Etat.COMPLETE, lumio(listOf(ok("api.themoviedb.org"))).first)                       // pas encore sorti : rien à demander
        assertEquals(Etat.ABSENT, lumio(emptyList(), s = emptyMap()).first)
    }

    @Test fun `une vraie reponse ou pas`() {
        fun a(code: Int, body: String) = Reponse666.appel("https://www.yggreborn.org/api?apikey=SECRET", code, body, "")
        assertTrue(a(200, "<?xml version=\"1.0\"?><rss><channel/></rss>").ok)
        assertTrue(a(200, "{\"streams\":[]}").ok)
        assertFalse(a(200, "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<error code=\"100\" description=\"Invalid API Key\"/>").ok)
        assertFalse(a(200, "<!DOCTYPE html><html>Maintenance</html>").ok)
        for (c in listOf(0, 401, 403, 429, 500, 502, 503)) assertFalse("$c", a(c, "").ok)
        assertEquals("yggreborn.org", a(200, "").host)
        assertFalse("SECRET" in a(502, "").toString())
    }

    @Test fun `nouvel essai 30 min, 1 h, 2 h, puis rythme normal`() {
        assertEquals(listOf(30L, 60L, 120L), (0..2).map { Reponse666.retryDelay(it)!! / 60_000 })
        assertNull(Reponse666.retryDelay(3))
    }

    @Test fun `un cavalier mort depuis plus d'un jour ne bloque plus les autres, sauf Comet`() {
        val h = 3_600_000L
        assertTrue(Reponse666.blocks("lumio666", Etat.PANNE, 1, 23 * h))
        assertFalse(Reponse666.blocks("lumio666", Etat.PANNE, 1, 25 * h))
        assertFalse(Reponse666.blocks("lumio666", Etat.ABSENT, 0, 0))
    }

    @Test fun `recherche de liens - la panne est retrouvee, et disparait quand ca remarche`() {
        val t = 1_000_000L
        Reponse666.note("depot:wastream666", "series", 2, 3, Etat.PANNE, "HTTP 502", t)
        assertEquals("Wastream en panne (HTTP 502)", Reponse666.trouble("series", t - 5))
        assertNull(Reponse666.trouble("movie", t - 5))
        assertNull(Reponse666.trouble("series", t + 5))
        Reponse666.note("depot:wastream666", "series", 2, 3, Etat.COMPLETE, null, t + 10)
        assertNull(Reponse666.trouble("series", t - 5))
    }
}
