package com.nuvio.tv.core.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 23/12 : Raw d'hier = E51 sur la fiche, E52 chez Lumio : le fichier du bon jour est repris, les vieux non. */
class RightDay666Test {
    @Test fun `fichier heel du 21-12 pour le raw du 21-12`() {
        assertTrue(StreamAutoPlaySelector.rightDay666("WWE.RAW.2026.12.21.MULTI.VFF.1080p.WEB.AAC.h265-HEEL.mkv", "2026-12-21"))
        assertTrue(StreamAutoPlaySelector.rightDay666("WWE.RAW.2026.12.21.MULTI.VFF.1080p.WEB.AAC.h265-HEEL.mkv", "2026-12-22"))
    }
    @Test fun `vieux raw et lien sans date ecartes`() {
        assertFalse(StreamAutoPlaySelector.rightDay666("WWE.RAW.2026.12.14.1080p.WEB.MULTi.H.265-SkY", "2026-12-21"))
        assertFalse(StreamAutoPlaySelector.rightDay666("Wwe Raw Saison 34 (2026) 1080p", "2026-12-21"))
        assertFalse(StreamAutoPlaySelector.rightDay666("WWE.RAW.2026.12.21.MULTI.VFF.1080p", null))
    }
}
