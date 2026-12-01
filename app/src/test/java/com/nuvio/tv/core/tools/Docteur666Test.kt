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
        assertNull(Docteur666.parseAnswer("pas de json"))
        assertNull(Docteur666.parseAnswer("{\"diagnostic\":\"\"}"))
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
