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

    @Test
    fun `14-12 noms connus du film (francais, Quebec)`() {
        val runner = listOf("Runner", "Le Transport")
        assertTrue(StreamAutoPlaySelector.knownTitle666("Le.Transport.2026.FRENCH.1080p.WEB.mkv", runner))
        assertFalse(StreamAutoPlaySelector.otherFilm666("Le.Transport.2026.FRENCH.1080p.WEB.mkv", runner))
        assertTrue(StreamAutoPlaySelector.otherFilm666("The.Runner.2026.MULTi.1080p.mkv", runner))
        assertFalse(StreamAutoPlaySelector.knownTitle666("The.Runner.2026.MULTi.1080p.mkv", runner))
        // pour la page de Gal Gadot, « The Runner » est le bon
        assertFalse(StreamAutoPlaySelector.otherFilm666("The.Runner.2026.MULTi.1080p.mkv", listOf("The Runner")))
    }
}

class AutreEpisode666Test {
    private fun st(name: String) = com.nuvio.tv.domain.model.Stream(
        name = name, title = null, description = null, url = "https://x/$name", ytId = null, infoHash = null,
        fileIdx = null, externalUrl = null, behaviorHints = null, addonName = "Les 4 cavaliers", addonLogo = null
    )

    @Test
    fun `16-12 vieux Raw sans date en bas, jamais lance tout seul`() {
        val vieux = st("WWE.Raw.Saison.34.2026.MULTi.1080p.WEB.AAC.H265-HEEL.mkv")
        val bon = st("WWE Monday Night Raw 2026 12 14 1080p WEB MULTi H265-SkY")
        val avant = st("WWE Monday Night Raw 2026 12 07 1080p WEB MULTi H265-SkY")
        // date de diffusion inconnue (fiche pas en cache)
        assertTrue(StreamAutoPlaySelector.otherEpisode666(vieux, 34, 50, dated = true, airDate = null))
        assertFalse(StreamAutoPlaySelector.otherEpisode666(bon, 34, 50, dated = true, airDate = null))
        // date connue : un fichier d'une autre semaine aussi
        assertTrue(StreamAutoPlaySelector.otherEpisode666(avant, 34, 50, dated = true, airDate = "2026-12-14"))
        assertFalse(StreamAutoPlaySelector.otherEpisode666(bon, 34, 50, dated = true, airDate = "2026-12-14"))
        // une série normale n'est pas jugée
        assertFalse(StreamAutoPlaySelector.otherEpisode666(vieux, 34, 50, dated = false, airDate = null))
        // sans date de diffusion : le plus récent d'abord, le vieux sans date écarté
        assertTrue(StreamAutoPlaySelector.newestDatedFirst666(listOf(vieux, avant, bon)) == listOf(bon, avant))
    }
}
