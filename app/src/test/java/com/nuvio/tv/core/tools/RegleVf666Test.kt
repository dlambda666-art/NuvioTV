package com.nuvio.tv.core.tools

import com.nuvio.tv.core.calendar.CalendarVfRule666
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 01/01/2027 — les deux règles fondamentales de David : toute sortie en VF, VFF, VFQ ou MULTi VF s'enregistre
 * (films et épisodes, même quand la VF arrive plus tard) ; aucun film d'avant 2025.
 */
class RegleVf666Test {
    private fun cavalier(f: String, lang: String) = "Lumio666 1080p $f.mkv\n🇫🇷 $lang · HDR\n4.0 Go · Lumio"
    private val etiquettes = listOf("VF", "VFF", "VFQ", "VF2", "MULTi VF", "MULTI VF", "VF (groupe HEEL)")
    private val noms = listOf("FRENCH", "TRUEFRENCH", "VFF", "VFQ", "VF2", "VF", "MULTi.VF", "MULTi.VFF", "MULTi.VFQ", "MULTi.VFF.VOSTFR")

    @Test fun `film - toute VF annoncee crie et s'enregistre`() {
        for (n in noms) { val t = "Resident.Evil.2026.$n.1080p.WEB-FW"
            assertTrue(t, FrankVf666.announcesVf(t, listOf("Resident Evil"))); assertTrue(t, VfWatcher666.isCryRelease(t, listOf("Resident Evil"))) }
        for (e in etiquettes) { val t = cavalier("Resident.Evil.2026.MULTi.1080p.WEB-FW", e)
            assertTrue(e, FrankVf666.announcesVf(t, listOf("Resident Evil"))) }
    }

    @Test fun `episode - toute VF annoncee s'enregistre, lien du cri compris`() {
        for (n in noms) { val t = "Lost.S01E02.$n.1080p.WEB-FW"
            assertTrue(t, FrankVf666.episodeVf(t)); assertTrue(t, CryLink666.recordable(t, listOf("Lost")))
            assertNull(t, CalendarVfRule666.rejectReason(t, "1080p", 1, 2, emptySet(), listOf("Lost"))) }
        for (e in etiquettes) { val t = cavalier("WWE.RAW.2026.12.28.1080p.WEB.h265-HEEL", e)
            assertTrue(e, FrankVf666.episodeVf(t)); assertTrue(e, CryLink666.recordable(t, listOf("WWE Raw"))) }
        assertTrue(FrankVf666.episodeVf("Monstre.S04E05.MULTi.1080p.WEB 🇫🇷"))
    }

    @Test fun `episode sans VF prouvee - il attend`() {
        for (n in listOf("", "ENGLISH.", "VOSTFR.", "SUBFRENCH.", "MULTi.", "iTA.ENG.")) { val t = "Lost.S01E02.${n}1080p.WEB-NTb"
            assertFalse(t, FrankVf666.episodeVf(t)); assertFalse(t, CryLink666.recordable(t, listOf("Lost")))
            assertNotNull(t, CalendarVfRule666.rejectReason(t, "1080p", 1, 2, emptySet(), listOf("Lost"))) }
        assertFalse(FrankVf666.episodeVf(cavalier("Lost.S01E02.MULTi.1080p.WEB-ZZ", "MULTi (VF ?)")))
        assertFalse(FrankVf666.episodeVf(cavalier("Lost.S01E02.1080p.WEB-ZZ", "VF ? (titre FR)")))
        assertFalse(FrankVf666.episodeVf(cavalier("Friends.S02E05.The.French.Toast.1080p.WEB-NTb", "VF"), listOf("Friends")))
    }

    @Test fun `MULTi d'une equipe que la Shield connait`() {
        Groups666.resetForTest()
        assertFalse(FrankVf666.episodeVf("Lost.S01E02.MULTi.1080p.WEB-ZAB"))
        Groups666.observe(listOf("A.S01E01.FRENCH.1080p.WEB-ZAB", "B.S01E01.VFF.1080p.WEB-ZAB"))
        assertTrue(FrankVf666.episodeVf("Lost.S01E02.MULTi.1080p.WEB-ZAB"))
        // équipes françaises de la base des cavaliers, WWE compris
        Groups666.resetForTest()
        assertTrue(FrankVf666.episodeVf("WWE.RAW.2026.11.23.1080p.NF.WEB-DL.MULTi.AAC2.0.H.265-SkY"))
        Groups666.resetForTest()
    }

    @Test fun `la VF qui arrive des jours plus tard est encore attendue`() {
        val day = 24L * 3600 * 1000; val t0 = 1_800_000_000_000L
        assertFalse(AutoRecord666.expired(0L, t0))
        for (d in listOf(1, 3, 7, 13)) assertFalse("jour $d", AutoRecord666.expired(t0, t0 + d * day))
        assertTrue(AutoRecord666.expired(t0, t0 + 15 * day))
        assertEquals(2L, day / AutoRecord666.SLOW_MS)
    }

    @Test fun `aucun film d'avant 2025, tous ceux de 2025 et apres, quelle que soit la date du jour`() {
        for (y in listOf(1955, 1998, 2021, 2024)) { assertFalse("$y", Anciennete666.filmOk(y)); assertFalse("$y", VfWatcher666.isNewFilm666("$y"))
            assertFalse("$y", TrackerNews666.isNew(TrackerNews666.parse("Film.$y.VFQ.1080p.WEB-FW")!!)) }
        for (y in listOf(2025, 2026, 2027, 2030)) { assertTrue("$y", Anciennete666.filmOk(y)); assertTrue("$y", VfWatcher666.isNewFilm666("$y"))
            for (l in listOf("VF", "VFF", "VFQ", "MULTi.VF")) assertTrue("$y $l", TrackerNews666.isNew(TrackerNews666.parse("Film.$y.$l.1080p.WEB-FW")!!)) }
        // ressortie : la vraie date l'emporte sur l'année affichée ; année inconnue → gardé
        assertFalse(Anciennete666.filmOk("The Game (2026)", LocalDate.of(1997, 9, 12)))
        assertFalse(Anciennete666.filmOk("French Cancan (1955)", null))
        assertTrue(Anciennete666.filmOk("Resident Evil (2026)", LocalDate.of(2026, 9, 16)))
        assertTrue(Anciennete666.filmOk("WWE Survivor Series", null))
    }
}
