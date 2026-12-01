package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Test

class Buffer666Test {
    @Test fun `01-12 reserve du lecteur jamais plus de 60 pour cent de la memoire de Frank`() {
        val h = NuvioExoPlayerPerformanceHelper
        assertEquals(250, h.heapSafeMb666(250, 512))   // tube : la réserve tient
        assertEquals(300, h.heapSafeMb666(500, 512))   // Pro : 500 Mo ne tiendraient pas dans 512 Mo
        assertEquals(500, h.heapSafeMb666(500, 1024))
        assertEquals(100, h.heapSafeMb666(250, 128))
        assertEquals(250, h.heapSafeMb666(250, 0))
    }
}
