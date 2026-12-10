package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.domain.model.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class SourceFailoverRulesTest {
    private fun stream(addon: String, url: String?, infoHash: String? = null, title: String = "Film.2026.MULTi.VFF.2160p.mkv") = Stream(
        name = "🗣️ 🇫🇷",
        title = title,
        description = null,
        url = url,
        ytId = null,
        infoHash = infoHash,
        fileIdx = null,
        externalUrl = null,
        behaviorHints = null,
        addonName = addon,
        addonLogo = null
    )

    @Test
    fun `next ready link is the first untried one in list order`() {
        val sf = stream("StreamFusion666", "https://a.test/1")
        val fr = stream("Frenchio666", "https://b.test/2")
        val lu = stream("Lumio666", "https://c.test/3")
        val next = SourceFailoverRules.selectNext(listOf(sf, fr, lu), tried = setOf("https://a.test/1"))
        assertEquals("Frenchio666", next?.addonName)
    }

    @Test
    fun `torrents without a ready link are never picked`() {
        val torrent = stream("Comet666", null, infoHash = "abc")
        assertNull(SourceFailoverRules.selectNext(listOf(torrent), tried = emptySet()))
    }

    @Test
    fun `nothing left when every link was tried`() {
        val sf = stream("StreamFusion666", "https://a.test/1")
        assertNull(SourceFailoverRules.selectNext(listOf(sf), tried = setOf("https://a.test/1")))
    }

    // Cas piège (Below S1E2, 26/10) : les liens Frenchio refusés en HTTP 403 →
    // les autres liens Frenchio sont sautés, on passe directement à Lumio.
    @Test
    fun `a refused source is skipped entirely`() {
        val fr1 = stream("Frenchio666", "https://b.test/1")
        val fr2 = stream("Frenchio666", "https://b.test/2")
        val lu = stream("Lumio666", "https://c.test/3")
        val tried = setOf("https://b.test/1", SourceFailoverRules.sourceKey("Frenchio666")!!)
        assertEquals("Lumio666", SourceFailoverRules.selectNext(listOf(fr1, fr2, lu), tried)?.addonName)
    }

    @Test
    fun `server refusals are recognised`() {
        org.junit.Assert.assertTrue(SourceFailoverRules.isServerRefusal("HTTP 403 Forbidden (ERROR_CODE_IO_BAD_HTTP_STATUS)"))
        org.junit.Assert.assertFalse(SourceFailoverRules.isServerRefusal(NO_FRENCH_AUDIO_666))
        org.junit.Assert.assertFalse(SourceFailoverRules.isServerRefusal("Le lien ne démarre pas"))
    }

    @Test
    fun `plugin order keeps known plugins and fills the missing ones`() {
        assertEquals(
            listOf("Lumio666", "Comet666", "StreamFusion666", "Wastream666", "Case4666", "Case5666"),
            com.nuvio.tv.core.tools.PluginOrder666.normalize(listOf("lumio666", "Frenchio666", "Comet666"))
        )
    }

    // Cas piège 28/10 : image violette (Dolby Vision sans HDR) et vieux WWE Raw
    @Test
    fun `next link never picks Dolby Vision without HDR`() {
        val dv = stream("Comet666", "https://a.test/dv", title = "Film.2026.MULTi.VFF.2160p.WEB.DV.H265.mkv")
        val hdr = stream("Comet666", "https://a.test/hdr", title = "Film.2026.MULTi.VFF.2160p.WEB.HDR10.H265.mkv")
        assertEquals(hdr, SourceFailoverRules.selectNext(listOf(dv, hdr), emptySet()))
    }

    @Test
    fun `next link never picks a Raw dated another day`() {
        com.nuvio.tv.core.player.StreamAutoPlaySelector.airDateHint666 = Triple(2026, 43, "2026-10-26")
        try {
            val old = stream("Comet666", "https://a.test/old", title = "WWE.Monday.Night.Raw.2026.10.19.FRENCH.1080p.mkv")
            val good = stream("Comet666", "https://a.test/good", title = "WWE.Monday.Night.Raw.2026.10.26.FRENCH.1080p.mkv")
            assertEquals(good, SourceFailoverRules.selectNext(listOf(old, good), emptySet(), 2026, 43))
        } finally {
            com.nuvio.tv.core.player.StreamAutoPlaySelector.airDateHint666 = null
        }
    }

    @Test
    fun `no announcement while the player is open or just closed`() {
        val a = com.nuvio.tv.core.tools.Announce666
        org.junit.Assert.assertTrue(a.isBusy(1, 0L, 10_000L))
        org.junit.Assert.assertTrue(a.isBusy(0, 10_000L, 10_000L + a.PLAYER_GRACE_MS - 1))
        org.junit.Assert.assertFalse(a.isBusy(0, 10_000L, 10_000L + a.PLAYER_GRACE_MS + 1))
        org.junit.Assert.assertFalse(a.isBusy(0, 0L, 10_000L))
    }

    @Test
    fun `a plugin removed from the repo is pruned, others untouched`() {
        fun sc(id: String, repo: String) = com.nuvio.tv.domain.model.ScraperInfo(
            id = "$repo:$id", name = id, description = "", version = "1", filename = "$id.js",
            supportedTypes = listOf("movie"), enabled = true, manifestEnabled = true, logo = null,
            contentLanguage = emptyList(), repositoryId = repo, formats = null
        )
        val all = listOf(sc("comet666", "r1"), sc("frenchio666", "r1"), sc("frenchio666", "r2"))
        val gone = com.nuvio.tv.core.tools.PluginPrune666.obsolete(all, "r1", setOf("comet666", "lumio666"))
        assertEquals(listOf("r1:frenchio666"), gone.map { it.id })
        // manifest vide (dépôt en panne) : on ne supprime rien
        assertEquals(emptyList<String>(), com.nuvio.tv.core.tools.PluginPrune666.obsolete(all, "r1", emptySet()).map { it.id })
    }

    // Cas piège 28/10 : plugins regroupés par dépôt — un cavalier refusé ne fait pas sauter les autres
    @Test
    fun `grouped plugins keep their cavalier identity`() {
        fun grouped(cav: String, url: String) = Stream(
            name = "x", title = "Film.2026.VFF.1080p", description = null, url = url, ytId = null, infoHash = null,
            fileIdx = null, externalUrl = null,
            behaviorHints = com.nuvio.tv.domain.model.StreamBehaviorHints(
                notWebReady = null, bingeGroup = "666|$cav|1080p", countryWhitelist = null, proxyHeaders = null
            ),
            addonName = "Les 4 cavaliers de l'apocalypse", addonLogo = null
        )
        val comet = grouped("comet666", "https://a.test/c")
        val lumio = grouped("lumio666", "https://a.test/l")
        assertEquals("Comet666", com.nuvio.tv.core.player.StreamAutoPlaySelector.cavalier666(comet))
        val tried = setOf("https://a.test/c", SourceFailoverRules.sourceKey(comet))
        assertEquals(lumio, SourceFailoverRules.selectNext(listOf(comet, lumio), tried))
    }

    @org.junit.Test
    fun `piege longue pause - lien expire rafraichi une fois a la meme seconde`() {
        val r = SourceFailoverRules
        org.junit.Assert.assertTrue(r.shouldRefreshExpired("HTTP 403", true, 45 * 60_000L, "https://x/a", emptySet()))
        org.junit.Assert.assertFalse(r.shouldRefreshExpired("HTTP 403", true, 45 * 60_000L, "https://x/a", setOf("https://x/a")))
        // refusé dès le départ : un mauvais lien, on passe au suivant comme avant
        org.junit.Assert.assertFalse(r.shouldRefreshExpired("HTTP 403", false, 0L, "https://x/a", emptySet()))
        org.junit.Assert.assertFalse(r.shouldRefreshExpired("HTTP 403", true, 5_000L, "https://x/a", emptySet()))
        // pas un refus du serveur (pas de VF…) : rien à rafraîchir
        org.junit.Assert.assertFalse(r.shouldRefreshExpired("Pas de piste française", true, 45 * 60_000L, "https://x/a", emptySet()))
    }

    @org.junit.Test
    fun `piege Ethernet non connecte en plein episode - on attend le reseau, pas de lien suivant`() {
        val r = SourceFailoverRules
        val err = "Source error [ERROR_CODE_IO_NETWORK_CONNECTION_FAILED]"
        // câble débranché en ce moment (Shield du haut, 16/11)
        org.junit.Assert.assertTrue(r.shouldWaitForNetwork(err, hasPlayed = true, linkedNow = false, dropAgoMs = 0L))
        // le réseau vient de revenir (coupure il y a 40 s) : on reprend à la même seconde
        org.junit.Assert.assertTrue(r.shouldWaitForNetwork("Unable to resolve host", true, true, 40_000L))
        // réseau là depuis longtemps : c'est le lien, on passe au suivant comme avant
        org.junit.Assert.assertFalse(r.shouldWaitForNetwork(err, true, true, -1L))
        org.junit.Assert.assertFalse(r.shouldWaitForNetwork(err, true, true, 10 * 60_000L))
        // le film n'avait pas encore démarré : mauvais lien
        org.junit.Assert.assertFalse(r.shouldWaitForNetwork(err, false, false, 0L))
        // un refus du serveur n'est pas une coupure réseau
        org.junit.Assert.assertFalse(r.shouldWaitForNetwork("HTTP 403", true, false, 0L))
    }

    @Test fun `27-11 changement de source pres de la fin - on reprend au meme moment du film`() {
        val min = 60_000L
        // 1 h 58 d'un fichier de 2 h 00 → version 25 i/s de 1 h 55 : pas le générique, le même moment
        assertEquals((118 * min * 115.0 / 120.0).toLong(), SourceFailoverRules.mapResume666(118 * min, 120 * min, 115 * min))
        // durées presque égales ou inconnues : la même seconde
        assertEquals(118 * min, SourceFailoverRules.mapResume666(118 * min, 120 * min, 120 * min + 20_000L))
        assertEquals(118 * min, SourceFailoverRules.mapResume666(118 * min, 0L, 115 * min))
        assertEquals(118 * min, SourceFailoverRules.mapResume666(118 * min, 120 * min, -9_223_372_036_854_775_807L))
        // jamais au-delà de la fin du nouveau fichier
        assertTrue(SourceFailoverRules.mapResume666(119 * min, 100 * min, 130 * min) < 130 * min)
    }

    @Test fun `01-12 lien bloque au demarrage - pas d'image, ou image mais jamais avance`() {
        // 10/12 : reculer ou mettre en pause pendant la mesure → le chien de garde ne change pas de lien
        assertTrue(SourceFailoverRules.userActedDuring666(lastSeekAtMs = 10_500, measuredAtMs = 10_000, pausedSeen = false))
        assertTrue(SourceFailoverRules.userActedDuring666(lastSeekAtMs = 0, measuredAtMs = 10_000, pausedSeen = true))
        assertFalse(SourceFailoverRules.userActedDuring666(lastSeekAtMs = 9_000, measuredAtMs = 10_000, pausedSeen = false))
        assertTrue(SourceFailoverRules.stuckAtStart666(firstFrame = false, buffering = true, startPosMs = 0, nowPosMs = 0))
        assertTrue(SourceFailoverRules.stuckAtStart666(firstFrame = true, buffering = true, startPosMs = 3_600_000, nowPosMs = 3_600_200))
        assertFalse(SourceFailoverRules.stuckAtStart666(firstFrame = true, buffering = false, startPosMs = 3_600_000, nowPosMs = 3_600_000))
        // 6/12 : reprise — une image, plus de chargement affiché, mais la lecture n'avance pas → bloqué
        assertTrue(SourceFailoverRules.stuckAtStart666(firstFrame = true, buffering = false, startPosMs = 2_700_000, nowPosMs = 2_700_300, wantsToPlay = true))
        assertFalse(SourceFailoverRules.stuckAtStart666(firstFrame = true, buffering = false, startPosMs = 2_700_000, nowPosMs = 2_708_000, wantsToPlay = true))
        assertFalse(SourceFailoverRules.stuckAtStart666(firstFrame = true, buffering = true, startPosMs = 3_600_000, nowPosMs = 3_612_000))
    }

    @org.junit.Test fun `meme endroit qui recoince - passage abime du fichier`() {
        val stalls = listOf(3_600_000L to 100_000L)
        // revenu en arrière, il recoince 2 s plus loin, 3 min plus tard → autre lien
        org.junit.Assert.assertTrue(SourceFailoverRules.sameSpotAgain666(stalls, 3_602_000L, 280_000L))
        // ailleurs dans le film → simple attente réseau
        org.junit.Assert.assertFalse(SourceFailoverRules.sameSpotAgain666(stalls, 3_700_000L, 280_000L))
        // même attente qui clignote (moins de 10 s) → rien
        org.junit.Assert.assertFalse(SourceFailoverRules.sameSpotAgain666(stalls, 3_600_500L, 104_000L))
        // tout début du film → rien
        org.junit.Assert.assertFalse(SourceFailoverRules.sameSpotAgain666(listOf(1_000L to 0L), 2_000L, 60_000L))
    }
}
