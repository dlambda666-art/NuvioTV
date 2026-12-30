package com.nuvio.tv.core.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 30/12 : cas piège Cat Cam — le titre n'est pas une version cinéma. */
class TitreCam666Test {
    private fun cam(text: String, vararg titles: String) =
        VfCheck666.CAM_RELEASE.containsMatchIn(TitreCam666.without(text, titles.toList(), VfCheck666.CAM_RELEASE))

    @Test fun `Cat Cam garde, ses vrais CAM ecartes`() {
        assertFalse(cam("Lumio666 1080p Cat.Cam.2025.TRUEFRENCH.HDLight.1080p", "Cat Cam"))
        assertFalse(cam("Cat Cam (2026) VFF 1080p Cat.Cam.2026.VFF.1080p.mkv", "Cat Cam (2026)"))
        assertTrue(cam("Cat.Cam.2026.FRENCH.HDCAM.1080p", "Cat Cam"))
        assertTrue(cam("Cat.Cam.2026.FRENCH.CAM.1080p", "Cat Cam"))
        assertTrue(cam("Resident.Evil.2026.FRENCH.CAM.1080p", "Resident Evil"))
    }

    @Test fun `film Cam - un seul mot`() {
        assertFalse(cam("Cam.2018.FRENCH.1080p.WEB", "Cam"))
        assertTrue(cam("Cam.2018.FRENCH.CAM.1080p", "Cam"))
    }

    @Test fun `le cri et les nouveautes des trackers`() {
        assertTrue(VfWatcher666.isCryRelease("Cat.Cam.2025.TRUEFRENCH.HDLight.1080p", listOf("Cat Cam (2025)")))
        assertFalse(VfWatcher666.isCryRelease("Cat.Cam.2026.TRUEFRENCH.HDCAM.1080p", listOf("Cat Cam")))
        assertEquals("Cat Cam", TrackerNews666.parse("Cat.Cam.2025.TRUEFRENCH.HDLight.1080p")?.title)
        assertNull(TrackerNews666.parse("Cat.Cam.2026.FRENCH.HDCAM.1080p"))
        assertNull(TrackerNews666.parse("Film.FRENCH.CAM.2026.1080p"))
    }
}
