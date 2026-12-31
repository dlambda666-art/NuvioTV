package com.nuvio.tv.core.tools

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 31/12 (lot 1) : une mémoire vide ne remplace pas une mémoire pleine. */
class Memoire666Test {
    private val full = JSONObject("""{"v":1,"groups":{"A":{},"B":{}},"vf":{"tt1":"DUB"},"nofrench":["x|1"],"cerveau":{"intros":{"tt5":"1,2"}}}""")
    private val empty = JSONObject("""{"v":1,"groups":{},"vf":{},"nofrench":[],"cerveau":{"intros":{}}}""")

    @Test fun `ce que la nouvelle copie doit savoir`() {
        assertTrue(Memoire666.covers(full, full)); assertTrue(Memoire666.covers(full, empty)); assertFalse(Memoire666.covers(empty, full))
        assertFalse(Memoire666.covers(JSONObject(full.toString()).apply { getJSONObject("cerveau").put("intros", JSONObject()) }, full))
        assertEquals(5, Memoire666.knows(full)); assertEquals(0, Memoire666.knows(empty))
    }

    @Test fun `copie lisible ou pas`() {
        assertTrue(Memoire666.readable(full.toString()))
        listOf("", "{", full.toString().dropLast(5), "[]", "{}").forEach { assertFalse(it, Memoire666.readable(it)) }
    }
}
