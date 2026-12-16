package com.nuvio.tv.core.tools

import com.nuvio.tv.core.calendar.CalendarEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class PendingAnnounce666Test {
    private val raw = CalendarEpisode(
        seriesId = "tt0185103", seriesName = "WWE Monday Night RAW", poster = "https://img/raw.jpg",
        season = 34, episode = 50, title = null, airInstant = Instant.ofEpochMilli(1_765_760_400_000L),
        addonBaseUrl = null, videoId = "tt0185103:34:50"
    )

    @Test fun `une annonce en attente survit au redemarrage`() {
        val now = 1_765_800_000_000L
        val back = PendingAnnounce666.decode(PendingAnnounce666.encode(listOf(raw), now), now + 4 * 3600_000L)
        assertEquals(1, back.size)
        assertEquals(raw.key, back[0].key)
        assertEquals(raw.seriesName, back[0].seriesName)
        assertEquals(raw.airInstant, back[0].airInstant)
        assertEquals(raw.videoId, back[0].videoId)
    }

    @Test fun `trop vieille ou illisible, elle est jetee`() {
        val now = 1_765_800_000_000L
        assertTrue(PendingAnnounce666.decode(PendingAnnounce666.encode(listOf(raw), now), now + 4L * 24 * 3600_000L).isEmpty())
        assertTrue(PendingAnnounce666.decode("pas du json", now).isEmpty())
        assertTrue(PendingAnnounce666.decode(null, now).isEmpty())
    }
}
