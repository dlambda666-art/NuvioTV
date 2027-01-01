package com.nuvio.tv.core.player

import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamAutoPlaySource
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import com.nuvio.tv.domain.model.StreamDebridCacheState
import com.nuvio.tv.domain.model.StreamDebridCacheStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamAutoPlaySelectorTest {

    @Test
    fun `orderAddonStreams follows installed addon order and leaves plugins last`() {
        val plugin = addonStreams("Plugin")
        val addonB = addonStreams("AddonB")
        val addonA = addonStreams("AddonA")
        val unknown = addonStreams("UnknownPlugin")

        val ordered = StreamAutoPlaySelector.orderAddonStreams(
            streams = listOf(plugin, addonB, addonA, unknown),
            installedOrder = listOf("AddonA", "AddonB")
        )

        assertEquals(listOf(addonA, addonB, plugin, unknown), ordered)
    }

    @Test
    fun `bingeGroup-first selects matching stream before first stream mode`() {
        val first = stream(
            addonName = "AddonA",
            url = "https://example.com/first.m3u8",
            name = "1080p",
            bingeGroup = "other-group"
        )
        val preferred = stream(
            addonName = "AddonB",
            url = "https://example.com/preferred.m3u8",
            name = "720p",
            bingeGroup = "same-group"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(first, preferred),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "same-group",
            preferBingeGroupInSelection = true
        )

        assertEquals(preferred, selected)
    }

    @Test
    fun `falls back to normal mode when no bingeGroup match exists`() {
        val first = stream(
            addonName = "AddonA",
            url = "https://example.com/first.m3u8",
            name = "First",
            bingeGroup = "group-a"
        )
        val second = stream(
            addonName = "AddonB",
            url = "https://example.com/second.m3u8",
            name = "Second",
            bingeGroup = "group-b"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(first, second),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "missing-group",
            preferBingeGroupInSelection = true
        )

        assertEquals(first, selected)
    }

    @Test
    fun `bingeGroup-first respects source and addon plugin filters`() {
        val filteredOutAddonMatch = stream(
            addonName = "AddonFilteredOut",
            url = "https://example.com/addon-match.m3u8",
            bingeGroup = "same-group"
        )
        val allowedPluginMatch = stream(
            addonName = "PluginAllowed",
            url = "https://example.com/plugin-match.m3u8",
            bingeGroup = "same-group"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(filteredOutAddonMatch, allowedPluginMatch),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ENABLED_PLUGINS_ONLY,
            installedAddonNames = setOf("AddonFilteredOut"),
            selectedAddons = emptySet(),
            selectedPlugins = setOf("PluginAllowed"),
            preferredBingeGroup = "same-group",
            preferBingeGroupInSelection = true
        )

        if (AppFeaturePolicy.pluginsEnabled) {
            assertEquals(allowedPluginMatch, selected)
        } else {
            assertEquals(filteredOutAddonMatch, selected)
        }
    }

    @Test
    fun `regex mode still works when bingeGroup missing or no match`() {
        val nonMatch = stream(
            addonName = "AddonA",
            url = "https://example.com/a.m3u8",
            name = "720p"
        )
        val regexMatch = stream(
            addonName = "AddonB",
            url = "https://example.com/b.m3u8",
            name = "2160p WEB"   // depuis le 01/12 un REMUX ne se lance jamais tout seul
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(nonMatch, regexMatch),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "2160p|WEB",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "unmatched-group",
            preferBingeGroupInSelection = true
        )

        assertEquals(regexMatch, selected)
    }

    @Test
    fun `blank preferredBingeGroup behaves as disabled`() {
        val first = stream(
            addonName = "AddonA",
            url = "https://example.com/first.m3u8",
            bingeGroup = "group-a"
        )
        val second = stream(
            addonName = "AddonB",
            url = "https://example.com/second.m3u8",
            bingeGroup = "group-b"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(first, second),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "   ",
            preferBingeGroupInSelection = true
        )

        assertEquals(first, selected)
    }

    @Test
    fun `manual mode auto-selects matching bingeGroup when prefer enabled`() {
        // Binge-group continuity is intentionally allowed in MANUAL mode so
        // next-episode / resume can skip the picker when a group was locked in.
        val matched = stream(
            addonName = "AddonA",
            url = "https://example.com/match.m3u8",
            bingeGroup = "same-group"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(matched),
            mode = StreamAutoPlayMode.MANUAL,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "same-group",
            preferBingeGroupInSelection = true
        )

        assertEquals(matched, selected)
    }

    @Test
    fun `first stream skips checking and not cached local debrid streams`() {
        val checking = stream(
            addonName = "AddonA",
            name = "Checking",
            infoHash = "abc123",
            cacheState = StreamDebridCacheState.CHECKING
        )
        val notCached = stream(
            addonName = "AddonA",
            name = "Not cached",
            infoHash = "def456",
            cacheState = StreamDebridCacheState.NOT_CACHED
        )
        val unknown = stream(
            addonName = "AddonA",
            name = "Unknown",
            infoHash = "unknown",
            cacheState = StreamDebridCacheState.UNKNOWN
        )
        val cached = stream(
            addonName = "AddonA",
            name = "Cached",
            infoHash = "ghi789",
            cacheState = StreamDebridCacheState.CACHED
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(checking, notCached, unknown, cached),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )

        assertEquals(cached, selected)
    }

    @Test
    fun `orderAddonStreams keeps cached local torrent groups in installed addon order`() {
        val regular = addonStreams(
            "AddonA",
            stream(
                addonName = "AddonA",
                url = "https://example.com/regular.m3u8"
            )
        )
        val cachedDebrid = addonStreams(
            "AddonB",
            stream(
                addonName = "AddonB",
                infoHash = "abc123",
                cacheState = StreamDebridCacheState.CACHED
            )
        )

        val ordered = StreamAutoPlaySelector.orderAddonStreams(
            streams = listOf(regular, cachedDebrid),
            installedOrder = listOf("AddonA", "AddonB")
        )

        assertEquals(listOf(regular, cachedDebrid), ordered)
    }

    // Cas pièges 28/10
    @Test
    fun `autoplay never launches Dolby Vision without HDR when HDR10 exists`() {
        val dv = stream("Comet666", url = "https://a.test/dv", name = "Film.2160p.WEB.DV.H265")
        val hdr = stream("Comet666", url = "https://a.test/hdr", name = "Film.2160p.WEB.HDR10.H265")
        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(dv, hdr), mode = StreamAutoPlayMode.FIRST_STREAM, regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES, installedAddonNames = emptySet(),
            selectedAddons = emptySet(), selectedPlugins = emptySet()
        )
        assertEquals(hdr, selected)
        org.junit.Assert.assertFalse(StreamAutoPlaySelector.isDvOnly(stream("X", name = "Film.2160p.DV.HDR10.H265")))
        org.junit.Assert.assertTrue(StreamAutoPlaySelector.isDvOnly(stream("X", name = "Film 2160p Dolby Vision")))
    }

    @Test
    fun `Dolby Vision without HDR goes last in its source`() {
        val dv = stream("Comet666", url = "https://a.test/dv", name = "Film.2160p.DV")
        val hdr = stream("Comet666", url = "https://a.test/hdr", name = "Film.2160p.HDR")
        val ordered = StreamAutoPlaySelector.orderAddonStreams(
            listOf(AddonStreams("Comet666", null, listOf(dv, hdr))), emptyList()
        )
        assertEquals(listOf(hdr, dv), ordered.first().streams)
    }

    @Test
    fun `autoplay never launches a WWE Raw dated another day`() {
        StreamAutoPlaySelector.airDateHint666 = Triple(2026, 43, "2026-10-26")
        try {
            val old = stream("Comet666", url = "https://a.test/old", name = "WWE.Raw.2026.10.19.FRENCH.2160p")
            val good = stream("Comet666", url = "https://a.test/good", name = "WWE.Raw.2026.10.26.FRENCH.1080p")
            val selected = StreamAutoPlaySelector.selectAutoPlayStream(
                streams = listOf(old, good), mode = StreamAutoPlayMode.FIRST_STREAM, regexPattern = "",
                source = StreamAutoPlaySource.ALL_SOURCES, installedAddonNames = emptySet(),
                selectedAddons = emptySet(), selectedPlugins = emptySet(), season = 2026, episode = 43
            )
            assertEquals(good, selected)
            org.junit.Assert.assertTrue(StreamAutoPlaySelector.dateMismatch("Raw.2026.10.19", "2026-10-26"))
            org.junit.Assert.assertFalse(StreamAutoPlaySelector.dateMismatch("Raw.2026.10.27", "2026-10-26"))
            org.junit.Assert.assertFalse(StreamAutoPlaySelector.dateMismatch("Show.S01E05", "2026-10-26"))
        } finally {
            StreamAutoPlaySelector.airDateHint666 = null
        }
    }

    @Test
    fun `piege Raw 18-11 - seul un vieux Raw dispo, rien n'est lance`() {
        StreamAutoPlaySelector.airDateHint666 = Triple(2026, 46, "2026-11-16")
        try {
            val old1 = stream("Comet666", url = "https://a.test/old1", name = "WWE.Raw.2026.11.09.FRENCH.1080p")
            val old2 = stream("Lumio666", url = "https://a.test/old2", name = "WWE Raw 02.11.2026 FRENCH 1080p")
            val selected = StreamAutoPlaySelector.selectAutoPlayStream(
                streams = listOf(old1, old2), mode = StreamAutoPlayMode.FIRST_STREAM, regexPattern = "",
                source = StreamAutoPlaySource.ALL_SOURCES, installedAddonNames = emptySet(),
                selectedAddons = emptySet(), selectedPlugins = emptySet(), season = 2026, episode = 46
            )
            org.junit.Assert.assertNull(selected)
            assertEquals("WWE Raw du 16/11 : pas encore de fichier VF daté de ce jour (aucun ancien épisode lancé, choisis dans la liste si tu le reconnais)",
                StreamAutoPlaySelector.notYetMessage666("2026-11-16", "WWE Raw"))
            org.junit.Assert.assertNull(StreamAutoPlaySelector.notYetMessage666(null, "Dexter"))
        } finally {
            StreamAutoPlaySelector.airDateHint666 = null
        }
    }

    @Test
    fun `piege Raw 18-11 - date a la francaise reconnue, fichier sans date ecarte`() {
        StreamAutoPlaySelector.airDateHint666 = Triple(2026, 46, "2026-11-16")
        try {
            val noDate = stream("Comet666", url = "https://a.test/nodate", name = "WWE Raw FRENCH 1080p")
            val good = stream("Lumio666", url = "https://a.test/good", name = "WWE.RAW.17.11.2026.FRENCH.1080p")
            val selected = StreamAutoPlaySelector.selectAutoPlayStream(
                streams = listOf(noDate, good), mode = StreamAutoPlayMode.FIRST_STREAM, regexPattern = "",
                source = StreamAutoPlaySource.ALL_SOURCES, installedAddonNames = emptySet(),
                selectedAddons = emptySet(), selectedPlugins = emptySet(), season = 2026, episode = 46
            )
            assertEquals(good, selected)
            org.junit.Assert.assertTrue(StreamAutoPlaySelector.dateMismatch("Raw 09.11.2026", "2026-11-16"))
            org.junit.Assert.assertFalse(StreamAutoPlaySelector.dateMismatch("Raw 16-11-2026", "2026-11-16"))
            org.junit.Assert.assertFalse(StreamAutoPlaySelector.dateMismatch("Matrix 1999 1080p", "2026-11-16"))
        } finally {
            StreamAutoPlaySelector.airDateHint666 = null
        }
    }

    @Test
    fun `piege Reprendre Raw 18-11 - fichiers sans date ou date en lettres`() {
        StreamAutoPlaySelector.airDateHint666 = Triple(2026, 46, "2026-11-16")
        try {
            val noDate = stream("Lumio666", url = "https://a.test/nodate", name = "WWE Raw FRENCH 1080p WEB")
            fun pick(vararg s: com.nuvio.tv.domain.model.Stream) = StreamAutoPlaySelector.selectAutoPlayStream(
                streams = s.toList(), mode = StreamAutoPlayMode.FIRST_STREAM, regexPattern = "",
                source = StreamAutoPlaySource.ALL_SOURCES, installedAddonNames = emptySet(),
                selectedAddons = emptySet(), selectedPlugins = emptySet(), season = 2026, episode = 46
            )
            // 25/11 (piège Raw 3) : un fichier sans date n'est plus lancé tout seul (c'était un vieux Raw) ;
            // pas de chargement sans fin pour autant : rien n'est choisi → message « pas encore » + liste
            org.junit.Assert.assertNull(pick(noDate))
            // date en toutes lettres
            val oldFr = stream("Wascustom666", url = "https://a.test/oldfr", name = "WWE Raw du 9 Novembre 2026 VF")
            val goodFr = stream("Wascustom666", url = "https://a.test/goodfr", name = "WWE Raw du 17 novembre 2026 VF")
            org.junit.Assert.assertNull(pick(oldFr, noDate))
            assertEquals(goodFr, pick(noDate, oldFr, goodFr))
            org.junit.Assert.assertTrue(StreamAutoPlaySelector.dateMismatch("Raw Nov 9, 2026", "2026-11-16"))
            org.junit.Assert.assertTrue(StreamAutoPlaySelector.hasDate("Raw 16 Nov 2026"))
            org.junit.Assert.assertFalse(StreamAutoPlaySelector.dateMismatch("Raw 16 Nov 2026", "2026-11-16"))
            org.junit.Assert.assertTrue(StreamAutoPlaySelector.hasDate("Raw du 1er décembre 2026"))
            // fiche datée du 18 (heure d'Europe / mise en ligne), fichier daté du lundi 16 aux USA : c'est le bon
            org.junit.Assert.assertFalse(StreamAutoPlaySelector.dateMismatch("WWE.RAW.2026.11.16.FRENCH", "2026-11-18"))
            org.junit.Assert.assertTrue(StreamAutoPlaySelector.dateMismatch("WWE.RAW.2026.11.09.FRENCH", "2026-11-16"))
        } finally {
            StreamAutoPlaySelector.airDateHint666 = null
        }
    }

    @Test
    fun `piege NXT 19-11 - la ligne d'info d'un plugin n'est jamais lancee`() {
        val diag = stream("Comet666", url = "https://diagnostic.invalid/x", name = "Comet666").copy(title = "Thepiratebay : 1 trouvé · 1 pas de VF")
        org.junit.Assert.assertTrue(StreamAutoPlaySelector.isDiag666(diag))
        org.junit.Assert.assertNull(StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(diag), mode = StreamAutoPlayMode.FIRST_STREAM, regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES, installedAddonNames = emptySet(),
            selectedAddons = emptySet(), selectedPlugins = emptySet(), season = 2026, episode = 47
        ))
        assertEquals("Ce n'est pas un lien : Thepiratebay : 1 trouvé · 1 pas de VF", StreamAutoPlaySelector.diagClickMessage666(diag))
    }

    @Test
    fun `serie normale - un autre episode n'est jamais lance en repli`() {
        val other = stream("Comet666", url = "https://a.test/e4", name = "Dexter.S01E04.FRENCH.1080p")
        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(other), mode = StreamAutoPlayMode.FIRST_STREAM, regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES, installedAddonNames = emptySet(),
            selectedAddons = emptySet(), selectedPlugins = emptySet(), season = 1, episode = 5
        )
        org.junit.Assert.assertNull(selected)
    }

    @Test
    fun `ligne d'enquete Comet666 jamais lancee en auto`() {
        val diag = stream(addonName = "Comet666", url = "https://diagnostic.invalid/comet", name = "Comet666 enquête")
        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(diag),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = emptySet(),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )
        org.junit.Assert.assertNull(selected)
    }

    // 666TVF (10/11) : 4e dimension S03E08 — le pack S03 prouvé sans VF n'est plus lancé en auto
    @Test
    fun `fichier deja prouve sans VF jamais lance en auto`() {
        val liar = "a".repeat(40)
        com.nuvio.tv.core.tools.NoFrench666.setCacheForTest(setOf(liar))
        try {
            val pack = stream("Comet666", url = "https://x/1", infoHash = liar)
            val sf = stream("StreamFusion666", url = "https://x/2", infoHash = "b".repeat(40))
            val picked = StreamAutoPlaySelector.selectAutoPlayStream(
                streams = listOf(pack, sf), mode = StreamAutoPlayMode.FIRST_STREAM, regexPattern = "",
                source = StreamAutoPlaySource.ALL_SOURCES, installedAddonNames = emptySet(),
                selectedAddons = emptySet(), selectedPlugins = emptySet()
            )
            assertEquals(sf, picked)
        } finally {
            com.nuvio.tv.core.tools.NoFrench666.setCacheForTest(null)
        }
    }

    // 11/11 piège : Malfaisante en VFQ — un lien prêt chez le debrid passe avant un lien à télécharger
    @Test
    fun `lien deja en cache reconnu, a telecharger reconnu`() {
        assertEquals(0, StreamAutoPlaySelector.cacheRank(stream(addonName = "Comet666", name = "Comet666 1080p ⚡")))
        assertEquals(0, StreamAutoPlaySelector.cacheRank(stream(addonName = "StreamFusion666", name = "[TB+] 1080p")))
        assertEquals(2, StreamAutoPlaySelector.cacheRank(stream(addonName = "Lumio666", name = "[TB download] 2160p")))
        assertEquals(1, StreamAutoPlaySelector.cacheRank(stream(addonName = "Wastream666", name = "1080p")))
    }

    // 26/11 (piège Raw de David) : « Wwe Raw Saison 34 (2026) » sans date = le vieux Raw d'avant Money in the Bank
    @Test
    fun `raw sans date ni numero est signale comme ancien episode`() {
        StreamAutoPlaySelector.airDateHint666 = Triple(34, 47, "2026-11-24")
        try {
            val old = stream("Lumio", url = "https://x", name = "Lumio Salon666").copy(description = "Wwe Raw Saison 34 (2026)")
            val marked = StreamAutoPlaySelector.markUndated666(old, 34, 47)
            assertTrue(marked.description!!.startsWith(StreamAutoPlaySelector.UNDATED_666))
            assertTrue(marked.description!!.contains("Wwe Raw Saison 34"))
            // jamais lancé tout seul
            assertTrue(StreamAutoPlaySelector.playableForEpisode(listOf(marked), 34, 47).isEmpty())
            // le bon fichier, daté, n'est pas touché
            val good = stream("Lumio", url = "https://y", name = "WWE.RAW.2026.11.24.FRENCH.1080p")
            assertEquals(good, StreamAutoPlaySelector.markUndated666(good, 34, 47))
            // une seule fois
            assertEquals(marked, StreamAutoPlaySelector.markUndated666(marked, 34, 47))
        } finally {
            StreamAutoPlaySelector.airDateHint666 = null
        }
        // pas d'émission datée : rien
        val any = stream("Lumio", url = "https://z", name = "Lumio").copy(description = "Wwe Raw Saison 34 (2026)")
        assertEquals(any, StreamAutoPlaySelector.markUndated666(any, 34, 47))
    }

    @Test
    fun `26-11 les REMUX passent en bas de la liste et ne sont lances qu'en dernier recours`() {
        val remux = stream("Les 4 cavaliers", url = "https://r", name = "Film.2024.1080p.BluRay.REMUX.MULTi.VFF-GRP")
        val bluray = stream("Les 4 cavaliers", url = "https://b", name = "Film.2024.2160p.BluRay.x265.MULTi.VFF-GRP")
        val web = stream("Les 4 cavaliers", url = "https://w", name = "Film.2024.1080p.WEB-DL.MULTi.VFF-GRP")
        val dv = stream("Les 4 cavaliers", url = "https://d", name = "Film.2024.2160p.DV.WEB-DL.MULTi.VFF-GRP")
        assertTrue(StreamAutoPlaySelector.isRemux(remux))
        assertTrue(!StreamAutoPlaySelector.isRemux(bluray))
        assertTrue(!StreamAutoPlaySelector.isRemux(stream("x", name = "Remuxed.Show.S01E01.1080p")))
        // 01/12 (2) : collé (BDRemux) et disques complets
        assertTrue(StreamAutoPlaySelector.isRemuxText("Film.2023.MULTi.1080p.BDRemux.AVC-GRP"))
        assertTrue(StreamAutoPlaySelector.isRemuxText("Film.2023.COMPLETE.UHD.BLURAY-GRP"))
        assertTrue(StreamAutoPlaySelector.isRemuxText("Film.2023.BDMV.MULTi"))
        assertTrue(!StreamAutoPlaySelector.isRemuxText("Film.2023.MULTi.1080p.BluRay.x264-GRP"))
        assertTrue(!StreamAutoPlaySelector.isRemuxText("Film.2023.MULTi.2160p.UHD.BluRay.x265-GRP"))
        val ordered = StreamAutoPlaySelector.orderAddonStreams(listOf(addonStreams("Les 4 cavaliers", remux, dv, bluray, web)), emptyList())
        assertEquals(listOf(bluray, web, remux, dv), ordered.single().streams)
        val auto = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(remux, web),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = emptySet(),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )
        assertEquals(web, auto)
    }

    @Test
    fun `01-12 reprise - jamais un lien a telecharger repris d'office, meme du meme groupe`() {
        val g = "comet666|SkY"
        val notReady = stream("Les 4 cavaliers", url = "https://a", name = "Film.2024.2160p.WEB.MULTi-SkY ⬇️", bingeGroup = g)
        val ready = stream("Les 4 cavaliers", url = "https://b", name = "Film.2024.1080p.WEB.MULTi-SkY ⚡", bingeGroup = g)
        val other = stream("Les 4 cavaliers", url = "https://c", name = "Film.2024.1080p.WEB.MULTi-GRP ⚡", bingeGroup = "lumio666|x")
        fun pick(list: List<Stream>, onlyGroup: Boolean = false) = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = list, mode = StreamAutoPlayMode.FIRST_STREAM, regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES, installedAddonNames = emptySet(),
            selectedAddons = emptySet(), selectedPlugins = emptySet(),
            preferredBingeGroup = g, preferBingeGroupInSelection = true, bingeGroupOnly = onlyGroup
        )
        assertEquals(ready, pick(listOf(notReady, ready, other)))
        // seul le lien à télécharger dans le groupe → pas repris d'office ; la sélection normale prend un lien prêt
        assertEquals(other, pick(listOf(notReady, other)))
        assertNull(pick(listOf(notReady, other), onlyGroup = true))
        // lecture auto normale : un lien prêt passe avant un lien à télécharger
        assertEquals(other, StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(notReady, other), mode = StreamAutoPlayMode.FIRST_STREAM, regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES, installedAddonNames = emptySet(),
            selectedAddons = emptySet(), selectedPlugins = emptySet()
        ))
    }

    @Test
    fun `01-12 que du Blu-ray - jamais de REMUX tout seul, Blu-ray avant WEB`() {
        val remux = stream("Les 4 cavaliers", url = "https://r", name = "Film.2023.2160p.BluRay.REMUX.MULTi ⚡")
        val web = stream("Les 4 cavaliers", url = "https://w", name = "Film.2023.2160p.WEB-DL.MULTi ⚡")
        val bd = stream("Les 4 cavaliers", url = "https://b", name = "Film.2023.1080p.BluRay.x264.MULTi ⚡")
        fun pick(list: List<Stream>) = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = list, mode = StreamAutoPlayMode.FIRST_STREAM, regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES, installedAddonNames = emptySet(),
            selectedAddons = emptySet(), selectedPlugins = emptySet()
        )
        assertEquals(bd, pick(listOf(remux, web, bd)))
        assertEquals(web, pick(listOf(remux, web)))
        assertNull(pick(listOf(remux)))
        assertEquals(0, StreamAutoPlaySelector.blurayRank(bd))
        assertEquals(1, StreamAutoPlaySelector.blurayRank(web))
        assertTrue(StreamAutoPlaySelector.neverAuto666(remux))
    }

    private fun stream(
        addonName: String,
        url: String? = null,
        name: String? = null,
        bingeGroup: String? = null,
        infoHash: String? = null,
        cacheState: StreamDebridCacheState? = null
    ): Stream = Stream(
        name = name,
        title = null,
        description = null,
        url = url,
        ytId = null,
        infoHash = infoHash,
        fileIdx = null,
        externalUrl = null,
        behaviorHints = StreamBehaviorHints(
            notWebReady = null,
            bingeGroup = bingeGroup,
            countryWhitelist = null,
            proxyHeaders = null
        ),
        addonName = addonName,
        addonLogo = null,
        debridCacheStatus = cacheState?.let {
            StreamDebridCacheStatus(
                providerId = "torbox",
                providerName = "Torbox",
                state = it
            )
        }
    )

    private fun addonStreams(
        addonName: String,
        vararg streams: Stream
    ): AddonStreams = AddonStreams(
        addonName = addonName,
        addonLogo = null,
        streams = streams.toList()
    )

    @Test
    fun `666TVF plugins follow the chosen order, Comet666 first by default`() {
        val ordered = StreamAutoPlaySelector.orderAddonStreams(
            streams = listOf(
                addonStreams("Lumio666"),
                addonStreams("Comet666"),
                addonStreams("Wastream666"),
                addonStreams("StreamFusion666")
            ),
            installedOrder = listOf("aiometadata")
        )
        assertEquals(
            listOf("Comet666", "StreamFusion666", "Lumio666", "Wastream666"),
            ordered.map { it.addonName }
        )
    }
}
