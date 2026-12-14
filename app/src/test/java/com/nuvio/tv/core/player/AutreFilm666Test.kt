package com.nuvio.tv.core.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutreFilm666Test {
    @Test
    fun `14-12 The Runner n'est pas Runner`() {
        assertTrue(StreamAutoPlaySelector.otherFilm666("The.Runner.2026.MULTi.1080p.WEB.H265-XXX.mkv", "Runner"))
        assertFalse(StreamAutoPlaySelector.otherFilm666("Runner.2026.MULTi.1080p.WEB.H265-XXX.mkv", "Runner"))
        assertFalse(StreamAutoPlaySelector.otherFilm666("Runner.2026.MULTi.1080p.WEB.H265-XXX.mkv", "Runner (2026)"))
        // titre traduit ou différent : on ne juge pas
        assertFalse(StreamAutoPlaySelector.otherFilm666("Le.Coureur.2026.FRENCH.1080p.mkv", "Runner"))
        // numéro de suite au milieu : pas jugé
        assertFalse(StreamAutoPlaySelector.otherFilm666("Mission.Impossible.8.The.Final.Reckoning.2025.MULTi.mkv", "Mission: Impossible - The Final Reckoning"))
        assertFalse(StreamAutoPlaySelector.otherFilm666("Sans année MULTi 1080p", "Runner"))
    }
}
