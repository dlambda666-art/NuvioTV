package com.nuvio.tv.core.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 6/12 : la mémoire du lecteur qui marche, par film / épisode. */
class Moteur666Test {
    @Test fun `cle - l'episode d'abord, sinon le film`() {
        assertEquals("tt1:2:3", Moteur666.key("tt1", "tt1:2:3"))
        assertEquals("tt9", Moteur666.key("tt9", null))
        assertEquals("tt9", Moteur666.key("tt9", " "))
        assertNull(Moteur666.key(null, null))
    }
}
