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

    // 01/01/2027 : série quotidienne
    @Test fun `quotidienne - jamais le fichier de la veille ou du lendemain`() {
        fun f(t: String) = com.nuvio.tv.domain.model.Stream(name = t, title = null, description = null, url = "https://x/f.mkv", ytId = null, infoHash = null, fileIdx = null,
            externalUrl = null, behaviorHints = null, addonName = "Lumio666", addonLogo = null)
        fun ok(t: String, dated: Boolean = true) = StreamAutoPlaySelector.rightDaily666(f(t), t, 1, 2, "2026-12-08", dated)
        assertTrue(ok("Q.2026.12.08.VFF.1080p")); assertTrue(ok("Q.S01E02.VFQ.1080p")); assertTrue(ok("Q.S01.VFF.1080p", dated = false))
        assertFalse(ok("Q.2026.12.07.VFF.1080p")); assertFalse(ok("Q.2026.12.09.VFF.1080p")); assertFalse(ok("Q.S01.VFF.1080p"))
    }
}
