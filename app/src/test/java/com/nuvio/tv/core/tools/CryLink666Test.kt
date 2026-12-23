package com.nuvio.tv.core.tools

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 23/12 : le lien du cri (Raw HEEL chez Lumio) s'enregistre tout de suite, jamais en 4K ni en 720p. */
class CryLink666Test {
    @Test fun `raw heel 1080p de lumio enregistrable`() {
        assertTrue(CryLink666.recordable("Lumio666 1080p WWE.RAW.2026.12.21.MULTI.VFF.1080p.WEB.AAC.h265-HEEL.mkv 🇫🇷 VFF 11.9 Go"))
    }
    @Test fun `ni 4K ni 720p`() {
        assertFalse(CryLink666.recordable("WWE.RAW.2026.12.21.2160p.WEB.MULTI"))
        assertFalse(CryLink666.recordable("WWE.Monday.Night.Raw.2025.12.22.720p.WEB.h264-KYR"))
    }
}
