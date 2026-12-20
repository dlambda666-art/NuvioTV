package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Test

/** 20/12 (r-20261220-1820) : la réserve de mpv suit la limite du lecteur (32 bits, cerveau). */
class MpvCache666Test {
    @Test fun `32 bits - mpv garde 60 Mo devant et 30 derriere au lieu de 128 Mo`() {
        assertEquals(60 to 30, NuvioExoPlayerPerformanceHelper.mpvCacheMb666(150))
    }

    @Test fun `apres une mort par manque de memoire - encore moins`() {
        assertEquals(42 to 21, NuvioExoPlayerPerformanceHelper.mpvCacheMb666(105))
    }

    @Test fun `grosse Shield - 64 Mo devant et derriere comme avant`() {
        assertEquals(64 to 64, NuvioExoPlayerPerformanceHelper.mpvCacheMb666(500))
    }

    @Test fun `jamais sous 16 Mo devant et 8 derriere`() {
        assertEquals(16 to 8, NuvioExoPlayerPerformanceHelper.mpvCacheMb666(10))
    }
}
