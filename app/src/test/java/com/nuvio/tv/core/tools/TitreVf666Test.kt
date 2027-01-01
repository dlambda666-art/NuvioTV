package com.nuvio.tv.core.tools

import com.nuvio.tv.core.calendar.CalendarVfRule666
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 01/01 (lot 3, problème 3) : le mot « French » du titre n'est pas la langue du fichier. */
class TitreVf666Test {
    private fun sure(t: String, vararg titles: String) = FrankVf666.isSureVfRelease(t, titles.toList())
    private val langues = listOf("FRENCH", "TRUEFRENCH", "VFF", "VFQ", "VF2", "VFI", "MULTi.VFF", "MULTi.VFQ", "MULTi.VF2",
        "MULTi.TRUEFRENCH", "MULTi.FRENCH", "FRENCH.VFQ", "FRENCH.AD", "FRENCH.HDR", "FRENCH.REPACK", "French", "CANADIAN.FRENCH", "FRENCH.CANADIAN")

    @Test fun `films en VO avec French dans le titre`() {
        for ((t, n) in listOf(
            "The.French.Dispatch.2021.1080p.BluRay.x264-SPARKS" to "The French Dispatch",
            "French.Kiss.1995.1080p.WEB-DL.H264-NTB" to "French Kiss",
            "French Exit 2020 1080p BluRay" to "French Exit",
            "The.French.Lieutenants.Woman.1981.1080p.BluRay" to "The French Lieutenant's Woman",
            "THE.FRENCH.DISPATCH.2021.1080P.BLURAY" to "The French Dispatch (2021)",
            "Learning.French.2024.1080p.WEB" to "Learning French", "French.2024.1080p.WEB" to "French",
            "The.French.Dispatch.2021.MULTi.1080p.BluRay-FW" to "The French Dispatch"
        )) {
            assertFalse(t, sure(t, n))
            assertFalse(t, VfWatcher666.isCryRelease(t, listOf(n)))
            // avec l'étiquette que les cavaliers posent à cause du titre
            assertFalse(t, sure("Comet666 1080p $t\n🇫🇷 VF · HDR\n4 Go · Comet666", n))
        }
        assertFalse(sure("The.French.Dispatch.2021.1080p.BluRay.x264-SPARKS"))   // titre pas connu
    }

    @Test fun `les vraies VF de ces memes films restent acceptees, VFQ compris`() {
        for (l in langues) for ((nom, titre) in listOf("The.French.Dispatch.2021" to "The French Dispatch", "French.Kiss.1995" to "French Kiss",
            "Learning.French.2024" to "Learning French", "French.2024" to "French", "Resident.Evil.2026" to "Resident Evil", "Bon.Cop.Bad.Cop.2006" to "Bon Cop Bad Cop")) {
            val t = "$nom.$l.1080p.WEB.H264-FW"
            assertTrue(t, sure(t, titre)); assertTrue(t, sure(t)); assertTrue(t, VfWatcher666.isCryRelease(t, listOf(titre)))
            assertNull(t, CalendarVfRule666.rejectReason(t, "1080p", null, null, emptySet(), listOf(titre)))
        }
        for (l in listOf("VF", "VOF", "MULTi.VF")) assertTrue(l, sure("The.French.Dispatch.2021.$l.1080p.WEB", "The French Dispatch"))
        assertTrue(sure("Film.FRENCH.2026.1080p.WEB", "Film"))
    }

    @Test fun `episodes - titre piege ecarte, vraies VF gardees`() {
        fun why(t: String, vararg n: String) = CalendarVfRule666.rejectReason("Lumio666 1080p $t\n🇫🇷 VF · WEB", "1080p", null, null, emptySet(), n.toList())
        assertNotNull(why("Friends.S02E05.The.French.Toast.1080p.WEB-DL-NTb", "Friends"))
        assertNotNull(why("The.French.Chef.S01E02.1080p.WEB", "The French Chef"))
        for (l in langues + "MULTi.VF" + "VF") {
            assertNull(l, why("Friends.S02E05.The.French.Toast.$l.1080p.WEB-NTb", "Friends"))
            assertNull(l, why("Lost.S01E02.$l.1080p.AMZN.WEB-NTb", "Lost"))
        }
        // étiquettes VF et MULTi VF des cavaliers, sans titre piège : rien ne change
        assertNull(CalendarVfRule666.rejectReason("Lost.S01E02.MULTi.1080p.WEB-FW\n🇫🇷 MULTi VF", "1080p", 1, 2, emptySet(), listOf("Lost")))
        assertNull(why("Show.S01E05.French-GRP.1080p", "Show"))
        assertTrue(VfWatcher666.isSeriesCryRelease("The.French.Chef.S01E01.VFQ.1080p.WEB", 1, listOf("The French Chef")))
        assertFalse(VfWatcher666.isSeriesCryRelease("The.French.Chef.S01E01.1080p.WEB", 1, listOf("The French Chef")))
    }

    @Test fun `WWE - rien ne change`() {
        for (s in listOf("WWE.RAW.2026.12.28", "WWE.SmackDown.2026.12.26", "WWE.RAW.28.12.2026", "WWE Raw 28/12/2026", "WWE.Survivor.Series.War.Games.2026", "UFC.300.2026.12.20"))
            for (l in langues + "French.Commentary" + "FRENCH.PPV" + "French.Audio") {
                val t = "$s.$l.1080p.WEB.h264"
                assertFalse(t, TitreVf666.fooled(t, listOf("WWE Raw", "WWE SmackDown"))); assertTrue(t, sure(t, "WWE Raw"))
            }
        assertTrue(sure("WWE.French.Commentary.RAW.2026.12.28.1080p", "WWE Raw"))
    }

    @Test fun `nouveautes des trackers et groupes appris`() {
        assertNull(TrackerNews666.parse("The.French.Dispatch.2026.1080p.BluRay.x264-SPARKS"))
        assertEquals("The French Dispatch", TrackerNews666.parse("The.French.Dispatch.2026.MULTi.VFQ.1080p.BluRay")?.title)
        assertNotNull(TrackerNews666.parse("Film.FRENCH.2026.1080p.WEB-FW"))
        Groups666.resetForTest()
        Groups666.observe(listOf("The.French.Dispatch.2021.1080p.BluRay.x264-SPARKS", "French.Exit.2020.1080p.BluRay.x264-SPARKS",
            "The.French.Dispatch.2021.FRENCH.1080p.BluRay-FW", "Resident.Evil.2026.VFQ.1080p.WEB-FW"))
        assertEquals(listOf("FW"), Groups666.lists().first)
        Groups666.resetForTest()
    }

    @Test fun `les sous-titres ne deviennent jamais une VF`() {
        for (l in listOf("VOSTFR", "SUBFRENCH", "FRENCH.SUBS", "ENGLISH", "SUB.FR")) assertFalse(l, sure("The.French.Dispatch.2021.$l.1080p.WEB", "The French Dispatch"))
    }
}
