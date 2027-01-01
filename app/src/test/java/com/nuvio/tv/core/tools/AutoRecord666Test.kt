package com.nuvio.tv.core.tools

import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import com.nuvio.tv.domain.model.StreamDebridCacheState
import com.nuvio.tv.domain.model.StreamDebridCacheStatus
import com.nuvio.tv.ui.components.HeldOk666
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 666TVF : cas pièges de l'enregistrement auto, du « Vu » et de l'appui long (30/10). */
class AutoRecord666Test {
    private val GB = 1024L * 1024 * 1024

    private fun s(name: String, size: Long?, addon: String = "Comet666", url: String? = "https://x/f.mkv", cache: StreamDebridCacheState? = null) = Stream(
        name = name, title = null, description = null, url = url, ytId = null, infoHash = null, fileIdx = null,
        externalUrl = null,
        behaviorHints = StreamBehaviorHints(notWebReady = null, bingeGroup = null, countryWhitelist = null, proxyHeaders = null, videoSize = size, filename = name),
        addonName = addon, addonLogo = null,
        debridCacheStatus = cache?.let { StreamDebridCacheStatus(providerId = "torbox", providerName = "TorBox", state = it) }
    )

    @Test fun `auto - 1080p VF qui tient, ni 4K ni 720p ni trop gros`() {
        val list = listOf(
            s("Monstre.S04E05.MULTi.2160p.WEB 🇫🇷", 9 * GB),
            s("Monstre.S04E05.MULTi.720p.WEB 🇫🇷", 1 * GB),
            s("Monstre.S04E05.MULTi.1080p.BluRay 🇫🇷", 6 * GB),
            s("Monstre.S04E05.MULTi.1080p.WEB.x265 🇫🇷", 2 * GB)
        )
        val picked = AutoRecord666.pickAll(list, 4, 5, Record666.FAT_MAX_BYTES)
        assertEquals(listOf("Monstre.S04E05.MULTi.1080p.WEB.x265 🇫🇷"), picked.map { it.name })
    }

    @Test fun `auto - jamais un autre episode ni un VF incertain ni pas en cache`() {
        val list = listOf(
            s("Monstre.S04E04.MULTi.1080p 🇫🇷", 2 * GB),
            s("Monstre.S04E05.1080p VF ?", 2 * GB),
            s("Monstre.S04E05.MULTi.1080p.WEB 🇫🇷", 2 * GB, cache = StreamDebridCacheState.NOT_CACHED)
        )
        assertTrue(AutoRecord666.pickAll(list, 4, 5, 20 * GB).isEmpty())
    }

    @Test fun `auto - l'ordre des cavaliers est garde, l'episode ecrit passe devant`() {
        val list = listOf(
            s("Monstre MULTi 1080p (pack saison) 🇫🇷 MULTi VF", 2 * GB, addon = "Lumio666"),
            s("Monstre.S04E05.MULTi.1080p 🇫🇷", 3 * GB, addon = "Comet666"),
            s("Monstre.S04E05.MULTi.1080p.x265 🇫🇷", 2 * GB, addon = "StreamFusion666")
        )
        assertEquals(listOf("Comet666", "StreamFusion666", "Lumio666"), AutoRecord666.pickAll(list, 4, 5, 20 * GB).map { it.addonName })
    }

    @Test fun `vu - efface 1 jour apres, sauf garde, jamais avant d'etre vu`() {
        val day = 24L * 3600 * 1000
        val base = Record666.Rec(
            id = "tt1", title = "t", contentName = "t", contentId = "tt1", contentType = "movie", videoId = null,
            season = null, episode = null, episodeTitle = null, year = null, quality = "", url = "https://x",
            headers = emptyMap(), path = "/x.mkv", posterUrl = null, backdropUrl = null, logoUrl = null,
            total = 1, status = Record666.Status.DONE, error = null, addedAt = 0, usb = true
        )
        val now = 10 * day
        assertFalse(Record666.shouldAutoDelete(base, now))
        assertFalse(Record666.shouldAutoDelete(base.copy(watchedAt = now - day + 1), now))
        assertTrue(Record666.shouldAutoDelete(base.copy(watchedAt = now - day), now))
        assertFalse(Record666.shouldAutoDelete(base.copy(watchedAt = now - 9 * day, keep = true), now))
        assertFalse(Record666.shouldAutoDelete(base.copy(watchedAt = now - 9 * day, status = Record666.Status.RUNNING), now))
    }

    @Test fun `appui long - la fenetre ignore le OK encore enfonce puis son relachement`() {
        val ok = android.view.KeyEvent.KEYCODE_DPAD_CENTER
        val st = BooleanArray(1)
        assertTrue(HeldOk666.swallow(st, ok, isDown = true, repeatCount = 5, sinceOpenMs = 50))    // toujours enfoncé
        assertTrue(HeldOk666.swallow(st, ok, isDown = true, repeatCount = 9, sinceOpenMs = 900))   // très long appui
        assertTrue(HeldOk666.swallow(st, ok, isDown = false, repeatCount = 0, sinceOpenMs = 1000)) // relâché : avalé
        assertFalse(HeldOk666.swallow(st, ok, isDown = true, repeatCount = 0, sinceOpenMs = 1500)) // nouvel appui : OK
        assertFalse(HeldOk666.swallow(st, ok, isDown = false, repeatCount = 0, sinceOpenMs = 1600))
    }

    @Test fun `appui long - un nouvel appui franc est accepte meme sans relachement vu`() {
        val st = BooleanArray(1)
        assertFalse(HeldOk666.swallow(st, android.view.KeyEvent.KEYCODE_ENTER, isDown = true, repeatCount = 0, sinceOpenMs = 800))
        // les flèches ne sont jamais avalées
        assertFalse(HeldOk666.swallow(BooleanArray(1), android.view.KeyEvent.KEYCODE_DPAD_DOWN, true, 3, 10))
    }

    @Test fun `film du guetteur - 1080p en VF sure seulement, jamais VOSTFR ni MULTi seul`() {
        val list = listOf(
            s("Resident.Evil.2026.MULTi.1080p.WEB", 5 * GB),
            s("Resident.Evil.2026.VOSTFR.1080p.WEB", 5 * GB),
            s("Resident.Evil.2026.FRENCH.2160p.WEB", 20 * GB),
            s("Resident.Evil.2026.FRENCH.720p.WEB", 2 * GB),
            s("Resident.Evil.2026.FRENCH.1080p.HDLight", 4 * GB)
        )
        assertEquals(listOf("Resident.Evil.2026.FRENCH.1080p.HDLight"), AutoRecord666.pickFilm(list, 3000 * GB).map { it.name })
        assertTrue(AutoRecord666.pickFilm(list, 2 * GB).isEmpty())
    }

    // 01/01 (lot 3, problème 3) : « French » dans le titre
    @Test fun `film au titre piege - la VO attend, VFQ et FRENCH s'enregistrent`() {
        val list = listOf(
            s("The.French.Dispatch.2021.1080p.BluRay.x264-SPARKS", 5 * GB),
            s("The.French.Dispatch.2021.MULTi.VFQ.1080p.BluRay-FW", 5 * GB),
            s("The.French.Dispatch.2021.FRENCH.1080p.WEB-FW", 5 * GB)
        )
        val titles = setOf("The French Dispatch")
        assertEquals(list.drop(1).map { it.name }, AutoRecord666.pickFilm(list, 3000 * GB, 2021, titles).map { it.name })
        assertTrue(AutoRecord666.whyNone(list.take(1), 3000 * GB, true, 2021, titles).contains("sans VF sûre"))
    }

    // 01/01 (lot 3, problème 4) : un épisode aussi doit prouver sa VF
    @Test fun `episode - la VO attend, VF VFF VFQ et MULTi VF s'enregistrent`() {
        val vo = listOf(s("Lost.S01E02.1080p.WEB-NTb", 2 * GB), s("Lost.S01E02.ENGLISH.1080p.WEB-NTb", 2 * GB), s("Lost.S01E02.VOSTFR.1080p.WEB", 2 * GB))
        assertTrue(AutoRecord666.pickAll(vo, 1, 2, 3000 * GB, vfTitles = listOf("Lost")).isEmpty())
        assertEquals("3 lien(s) : 3 sans VF sûre", AutoRecord666.whyNone(vo, 3000 * GB, false, season = 1, episode = 2, vfTitles = listOf("Lost")))
        for (l in listOf("VF", "VFF", "VFQ", "FRENCH", "MULTi.VF")) {
            val vf = s("Lost.S01E02.$l.1080p.WEB-FW", 2 * GB)
            assertEquals(l, listOf(vf), AutoRecord666.pickAll(vo + vf, 1, 2, 3000 * GB, vfTitles = listOf("Lost")))
        }
    }

    @Test fun `film 2025 et apres - VF, VFF, VFQ et MULTi VF s'enregistrent`() {
        for (y in listOf(2025, 2026, 2027)) for (l in listOf("VF", "VFF", "VFQ", "FRENCH", "MULTi.VF")) {
            val vf = s("Film.Essai.$y.$l.1080p.WEB-FW", 4 * GB)
            assertEquals("$y $l", listOf(vf), AutoRecord666.pickFilm(listOf(s("Film.Essai.$y.1080p.WEB-NTb", 4 * GB), vf), 3000 * GB, y, listOf("Film Essai")))
        }
    }

    @Test fun `piege Street Fighter - le dessin anime ne passe pas pour le film de 2026`() {
        org.junit.Assert.assertFalse(AutoRecord666.yearOk("Street Fighter II The Animated Movie 1994 FRENCH 1080p BluRay x264", 2026))
        org.junit.Assert.assertFalse(AutoRecord666.yearOk("Street.Fighter.FRENCH.1080p.WEB.x264", 2026))
        org.junit.Assert.assertTrue(AutoRecord666.yearOk("Street.Fighter.2026.FRENCH.1080p.WEB.H264", 2026))
        // sortie fin décembre, fichier daté de l'année suivante
        org.junit.Assert.assertTrue(AutoRecord666.yearOk("Film.2027.TRUEFRENCH.1080p.WEB", 2026))
        // 1080 et 2160 ne sont pas des années
        org.junit.Assert.assertFalse(AutoRecord666.yearOk("Film FRENCH 1080p 2160p", 2026))
        // année inconnue : pas de filtre
        org.junit.Assert.assertTrue(AutoRecord666.yearOk("Film FRENCH 1080p", null))
    }

    @Test fun `30-12 - Cat Cam s'enregistre, son HDCAM non`() {
        val list = listOf(s("Cat.Cam.2026.FRENCH.CAM.1080p", 3 * GB), s("Cat.Cam.2025.TRUEFRENCH.HDLight.1080p", 4 * GB))
        assertEquals(listOf("Cat.Cam.2025.TRUEFRENCH.HDLight.1080p"), AutoRecord666.pickFilm(list, 3000 * GB, 2026, listOf("Cat Cam")).map { it.name })
    }

    @Test fun `30-12 - HDCAM, HDTS et etiquettes rares jamais enregistres`() {
        val list = listOf("HDCAM", "HDTS", "HDCAMRip", "HQCAM", "TSRip", "HDTSRip", "DVDSCR").map { s("Cat.Cam.2026.FRENCH.$it.1080p", 3 * GB, addon = "Autre") }
        assertTrue(AutoRecord666.pickFilm(list, 3000 * GB, 2026, listOf("Cat Cam")).isEmpty())
    }

    @Test fun `20-12 - taille inconnue acceptee mais en dernier`() {
        val list = listOf(
            s("Breeder.2026.FRENCH.1080p.WEB", null, addon = "Lumio666"),
            s("Breeder.2026.FRENCH.1080p.HDLight", 4 * GB, addon = "Comet666")
        )
        assertEquals(listOf("Comet666", "Lumio666"), AutoRecord666.pickFilm(list, 3000 * GB, 2026).map { it.addonName })
        assertEquals(listOf("Lumio666"), AutoRecord666.pickFilm(list.take(1), 3000 * GB, 2026).map { it.addonName })
    }

    @Test fun `20-12 - la raison en clair quand aucun lien ne passe`() {
        val list = listOf(
            s("Ray.Gunn.2026.MULTi.2160p.WEB", 20 * GB),
            s("Ray.Gunn.2026.MULTi.2160p.WEB.DV", 22 * GB),
            s("Ray.Gunn.2026.VOSTFR.1080p.WEB", 5 * GB),
            s("Ray.Gunn.FRENCH.1080p.WEB", 5 * GB)
        )
        assertEquals("4 lien(s) : 2 en 4K, 1 sans VF sûre, 1 sans la bonne année",
            AutoRecord666.whyNone(list, 3000 * GB, true, 2026, listOf("Ray Gunn")))
        assertEquals("aucun lien trouvé", AutoRecord666.whyNone(emptyList(), 3000 * GB, true, 2026))
    }

    @Test fun `20-12 - un episode derriere l'episode suivant est deja vu`() {
        assertTrue(AutoRecord666.isBehind(5, 26, 5, 30))
        assertTrue(AutoRecord666.isBehind(4, 36, 5, 1))
        assertFalse(AutoRecord666.isBehind(5, 30, 5, 30))
        assertFalse(AutoRecord666.isBehind(6, 1, 5, 30))
    }
}
