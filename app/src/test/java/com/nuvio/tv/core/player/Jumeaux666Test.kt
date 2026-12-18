package com.nuvio.tv.core.player

import com.nuvio.tv.core.calendar.CalendarEpisode
import com.nuvio.tv.core.calendar.markTwins666
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class Jumeaux666Test {
    private fun ep(e: Int, at: String) = CalendarEpisode("tt0185103", "WWE Monday Night RAW", null, 34, e, "RAW ${1701 + e}", Instant.parse(at), null)

    @Test
    fun `17-12 RAW 1751 et 1752 le meme jour - deux episodes, chacun son fichier`() {
        val cal = markTwins666(listOf(ep(49, "2026-12-08T04:00:00Z"), ep(50, "2026-12-15T04:00:00Z"), ep(51, "2026-12-15T04:00:00Z")))
        assertEquals(-1, cal[0].twinRank666)
        assertEquals(0, cal[1].twinRank666)
        assertEquals(1, cal[2].twinRank666)
        // plus « le même épisode renuméroté » : 1752 n'est pas bloqué par le jour de 1751
        assertTrue(cal[2].dayKeys666.isEmpty())
        assertTrue(cal[1].dayKey666 != cal[2].dayKey666)

        assertEquals("2026-12-14", StreamAutoPlaySelector.twinDateFor666(34, 50))
        assertEquals("2026-12-15", StreamAutoPlaySelector.twinDateFor666(34, 51))
        val f1751 = "WWE.Monday.Night.RAW.2026.12.14.FRENCH.1080p.WEB.x264.mkv"
        val f1752 = "WWE.RAW.2026.12.15.FRENCH.1080p.WEB.x264.mkv"
        assertTrue(StreamAutoPlaySelector.twinMismatch666(f1751, 34, 51))
        assertFalse(StreamAutoPlaySelector.twinMismatch666(f1752, 34, 51))
        assertTrue(StreamAutoPlaySelector.twinMismatch666(f1752, 34, 50))
        assertFalse(StreamAutoPlaySelector.twinMismatch666(f1751, 34, 50))
    }

    @Test
    fun `17-12 jumeaux trouves dans la fiche`() {
        StreamAutoPlaySelector.noteTwinsFromMeta666(listOf(
            Triple(7, 1, "2027-01-05T04:00:00.000Z"), Triple(7, 2, "2027-01-05T04:00:00.000Z"), Triple(7, 3, "2027-01-12T04:00:00.000Z")
        ))
        assertEquals("2027-01-04", StreamAutoPlaySelector.twinDateFor666(7, 1))
        assertEquals("2027-01-05", StreamAutoPlaySelector.twinDateFor666(7, 2))
        assertEquals(null, StreamAutoPlaySelector.twinDateFor666(7, 3))
    }

    @Test
    fun `17-12 date de fiche dans le futur ignoree`() {
        val today = java.time.LocalDate.parse("2026-12-17")
        assertEquals(null, StreamAutoPlaySelector.usableAirDate666("2026-12-21T04:00:00.000Z", today))
        assertEquals("2026-12-15", StreamAutoPlaySelector.usableAirDate666("2026-12-15T04:00:00.000Z", today))
        assertEquals("2026-12-18", StreamAutoPlaySelector.usableAirDate666("2026-12-18", today))
        assertEquals(null, StreamAutoPlaySelector.usableAirDate666("bientôt", today))
    }

    @Test
    fun `18-12 lien sans date refuse pour un jumeau, vieux lien garde refuse`() {
        markTwins666(listOf(ep(50, "2026-12-15T04:00:00Z"), ep(51, "2026-12-15T04:00:00Z")))
        val lumio = "Lumio WWE.Raw.Saison.34.2026 S34E51 FRENCH 1080p"
        assertTrue(StreamAutoPlaySelector.twinMismatch666(lumio, 34, 51))
        StreamAutoPlaySelector.datedShow666 = true
        try {
            assertFalse(StreamAutoPlaySelector.cachedLinkOk666(lumio, 34, 51))
            assertFalse(StreamAutoPlaySelector.cachedLinkOk666("WWE.RAW.2026.12.14.FRENCH.1080p.mkv", 34, 51))
            assertTrue(StreamAutoPlaySelector.cachedLinkOk666("WWE.RAW.2026.12.15.FRENCH.1080p.mkv", 34, 51))
        } finally { StreamAutoPlaySelector.datedShow666 = false }
        assertTrue(StreamAutoPlaySelector.cachedLinkOk666(lumio, 34, 51))   // pas une émission datée : inchangé
    }

    @Test
    fun `18-12 lien appris (episode voisin) compte comme le bon episode`() {
        val st = com.nuvio.tv.domain.model.Stream(
            name = StreamAutoPlaySelector.LEARNED_666 + "ép. 50 · Lumio", title = "Wwe Raw S34E50", description = null,
            url = "https://x/l", ytId = null, infoHash = null, fileIdx = null, externalUrl = null, behaviorHints = null,
            addonName = "Les 4 cavaliers", addonLogo = null
        )
        assertEquals(0, StreamAutoPlaySelector.episodeRank(st, 34, 51))
        assertFalse(StreamAutoPlaySelector.otherEpisode666(st, 34, 51, true, "2026-12-14"))
    }
}
