package com.nuvio.tv.core.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 01/12 : le Docteur Frank (diagnostic par Claude + une action sûre). */
class Docteur666Test {
    @Test fun `reponse lue, meme dans un bloc json`() {
        val a = Docteur666.parseAnswer("```json\n{\"diagnostic\": \"C411 renvoie 502 : c'est chez eux.\", \"action\": \"retester\", \"cible\": null}\n```")!!
        assertEquals("retester", a.action); assertNull(a.target)
        assertTrue(a.diagnostic.startsWith("C411"))
    }

    @Test fun `action inconnue ou pause sans cible = rien`() {
        assertEquals("rien", Docteur666.parseAnswer("{\"diagnostic\":\"x\",\"action\":\"rm -rf\"}")!!.action)
        assertEquals("rien", Docteur666.parseAnswer("{\"diagnostic\":\"x\",\"action\":\"pause\",\"cible\":\"null\"}")!!.action)
        assertEquals("pause", Docteur666.parseAnswer("{\"diagnostic\":\"x\",\"action\":\"pause\",\"cible\":\"wastream666\"}")!!.action)
        // depuis le 02/12 : une réponse illisible devient le diagnostic, mais jamais une action
        val flou = Docteur666.parseAnswer("pas de json")!!
        assertEquals("rien", flou.action); assertNull(flou.target); assertEquals(false, flou.bug)
    }

    @Test fun `un diagnostic vide n est pas une reponse`() {
        assertNull(Docteur666.parseAnswer("{\"diagnostic\":\"\"}"))
        assertNull(Docteur666.parseAnswer("```json\n{\"diagnostic\": \"  \"}\n```"))
        assertNull(Docteur666.parseAnswer("{\"diagnostic\":null,\"action\":\"retester\"}"))
        assertNull(Docteur666.parseAnswer("{\"action\":\"rien\"}"))
        assertNull(Docteur666.parseAnswer("{\"diagnostic\":\"\""))
        // ce qui marchait continue : texte simple, et guillemets mal échappés
        assertEquals("Le diagnostic est bon", Docteur666.parseAnswer("Le diagnostic est bon")!!.diagnostic)
        assertEquals("Il dit \"stop\" et coupe", Docteur666.parseAnswer("{\"diagnostic\":\"Il dit \"stop\" et coupe\",\"action\":\"retester\"}")!!.diagnostic)
    }

    @Test fun `rien qui ressemble a une cle ne part`() {
        val t = Docteur666.scrub("clé sk-ant-api03-abcdefghijklmnopqrstuvwxyz lien https://x.org/manifest.json jeton ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789ab ok")
        assertFalse(t.contains("sk-ant-")); assertFalse(t.contains("manifest.json")); assertFalse(t.contains("ABCDEFGHIJ"))
        assertTrue(t.endsWith("ok"))
    }

    @Test fun `cout et cle`() {
        assertEquals(1_250L, Docteur666.costMicros(10_000, 500))   // 1 000 + 250 micro-dollars
        assertTrue(Docteur666.looksLikeKey("sk-ant-api03-" + "a".repeat(40)))
        assertFalse(Docteur666.looksLikeKey("bonjour"))
    }
}

/** 02/12 : étages 1 (toutes les pannes), 2 (réparateur) et 3 (Juge). */
class Cerveau666Test {
    @Test fun `reponse pas propre - diagnostic recupere, jamais d'action`() {
        val a = Docteur666.parseAnswer("{\"diagnostic\": \"Lumio666 renvoie \"502\" : c'est chez eux.\", \"action\": \"pause\", \"cible\": \"lumio666\", \"bug\": false}")!!
        assertTrue(a.diagnostic.contains("502")); assertEquals("rien", a.action)
        val b = Docteur666.parseAnswer("Le serveur de Lumio666 est en panne, rien à faire de ton côté.")!!
        assertTrue(b.diagnostic.startsWith("Le serveur")); assertEquals("rien", b.action)
        assertNull(Docteur666.parseAnswer("   "))
    }

    @Test fun `bug lu, faux par defaut`() {
        assertTrue(Docteur666.parseAnswer("{\"diagnostic\":\"x\",\"action\":\"rien\",\"bug\":true}")!!.bug)
        assertFalse(Docteur666.parseAnswer("{\"diagnostic\":\"x\",\"action\":\"rien\"}")!!.bug)
    }

    @Test fun `pas plus d'un appel par genre toutes les 30 min, 12 par jour`() {
        val now = 10_000_000_000L
        assertTrue(Docteur666.mayReport(0L, 0, now))
        assertFalse(Docteur666.mayReport(now - 10 * 60_000L, 0, now))
        assertFalse(Docteur666.mayReport(0L, 12, now))
    }

    @Test fun `cle github du reparateur, jamais envoyee`() {
        assertTrue(Docteur666.looksLikeGithubToken("github_pat_" + "A1b2_".repeat(12)))
        assertFalse(Docteur666.looksLikeGithubToken("sk-ant-api03-xxxxxxxxxxxxxxxxxxxxxxxx"))
        assertFalse(Docteur666.looksLikeGithubToken("bonjour"))
        assertFalse(Docteur666.scrub("clé github_pat_ABCDEFG_123 ok").contains("github_pat_"))
    }

    @Test fun `reparateur - reveils limites et etat lu`() {
        val now = 10_000_000_000L
        assertTrue(Reparation666.mayWake(0L, 0, now))
        assertFalse(Reparation666.mayWake(now - 3_600_000L, 0, now))
        assertFalse(Reparation666.mayWake(0L, 3, now))
        val p = Reparation666.parseState("{\"id\":\"r-20261202-1130\",\"etat\":\"prete\",\"titre\":\"Plantage du lecteur\",\"resume\":\"…\"}")!!
        assertEquals("r-20261202-1130", p.id)
        assertNull(Reparation666.parseState("{\"id\":\"r-20261202-1130\",\"etat\":\"en_cours\"}"))
        assertNull(Reparation666.parseState("{\"id\":\"rm -rf\",\"etat\":\"prete\"}"))
        assertNull(Reparation666.parseState("pas du json"))
    }

    @Test fun `juge - verdicts lus, seulement pour les noms demandes`() {
        val asked = listOf("Film.2024.1080p.WEB.H264-SUPPLY.mkv", "Autre.2023.2160p.BluRay-XYZ")
        val v = Juge666.parseVerdicts("```json\n{\"Film.2024.1080p.WEB.H264-SUPPLY.mkv\":\"VF\",\"Autre.2023.2160p.BluRay-XYZ\":\"vostfr\",\"Intrus\":\"VF\"}\n```", asked)
        assertEquals("VF", v[Juge666.key(asked[0])])
        assertEquals("VOSTFR", v[Juge666.key(asked[1])])
        assertEquals(2, v.size)
        assertEquals(Juge666.key("Film 2024 1080p WEB H264 SUPPLY"), Juge666.key("Film.2024.1080p.WEB.H264-SUPPLY.mkv"))
    }

    @Test fun `classement francais avec le juge`() {
        val s = com.nuvio.tv.core.player.StreamAutoPlaySelector
        assertEquals(0, s.frenchRank666(false, null))
        assertEquals(0, s.frenchRank666(true, "VF"))
        assertEquals(1, s.frenchRank666(true, null))
        assertEquals(1, s.frenchRank666(true, "?"))
        assertEquals(2, s.frenchRank666(true, "VO"))
    }

    @Test fun `juge - on cache les liens sans VF, jamais tous`() {
        val s = com.nuvio.tv.core.player.StreamAutoPlaySelector
        // éléments : "d" = ligne d'info, "x" = jugé sans VF, "ok" = bon lien
        val (a, ha) = s.hideJudged666(listOf("ok", "x", "d", "x"), { it == "d" }, { it == "x" })
        assertEquals(listOf("ok", "d"), a); assertEquals(2, ha)
        val (b, hb) = s.hideJudged666(listOf("x", "d", "x"), { it == "d" }, { it == "x" })
        assertEquals(listOf("x", "d", "x"), b); assertEquals(0, hb)   // tout aurait disparu : on garde
        val (c, hc) = s.hideJudged666(listOf("ok"), { false }, { false })
        assertEquals(listOf("ok"), c); assertEquals(0, hc)
    }
}
