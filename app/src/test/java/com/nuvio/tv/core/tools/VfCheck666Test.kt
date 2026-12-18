package com.nuvio.tv.core.tools

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le cerveau VF de Frank sur la Shield (09/11) : mêmes règles que Frank. */
class VfCheck666Test {

    @Test fun `grande plateforme FR ou BE qui double oui, chaine de niche ou location non`() {
        val netflix = JSONObject("""{"FR":{"flatrate":[{"provider_name":"Netflix"}]}}""")
        assertTrue(VfCheck666.onDubbingPlatform(netflix))
        val auvio = JSONObject("""{"BE":{"free":[{"provider_name":"RTBF Auvio"}]}}""")
        assertTrue(VfCheck666.onDubbingPlatform(auvio))
        val shadowz = JSONObject("""{"FR":{"flatrate":[{"provider_name":"Shadowz Amazon Channel"}]}}""")
        assertFalse(VfCheck666.onDubbingPlatform(shadowz))
        val rent = JSONObject("""{"FR":{"rent":[{"provider_name":"Apple TV"}]}}""")
        assertFalse(VfCheck666.onDubbingPlatform(rent))
        assertFalse(VfCheck666.onDubbingPlatform(JSONObject("""{"US":{"flatrate":[{"provider_name":"Netflix"}]}}""")))
    }

    @Test fun `VOSTFR seul n'est pas une VF, version cinema reperee`() {
        assertEquals(VfCheck666.Tag.SUB, VfCheck666.languageTag("Film VOSTFR"))
        assertFalse(VfCheck666.isVf(VfCheck666.merge(listOf(VfCheck666.Tag.SUB, VfCheck666.Tag.NONE))))
        assertTrue(VfCheck666.isVf(VfCheck666.merge(listOf(VfCheck666.Tag.SUB, VfCheck666.Tag.DUB))))
        assertTrue(VfCheck666.CAM_RELEASE.containsMatchIn("HDCAM"))
        assertTrue(VfCheck666.CAM_RELEASE.containsMatchIn("MD"))
        assertFalse(VfCheck666.CAM_RELEASE.containsMatchIn("HDLight 1080p"))
    }

    // 11/11 piège : la liste Shudder (fournisseur 99, région US) mettait *Cycle* (CAM, sans VF) → triée elle aussi
    @Test fun `liste Shudder triee VF, seules les listes a venir y echappent`() {
        val shudder = com.nuvio.tv.domain.model.TmdbCollectionFilters(watchRegion = "US", withWatchProviders = "99")
        assertTrue(VfCheck666.filtersList(shudder, "2026-11-11"))
        assertTrue(VfCheck666.filtersList(com.nuvio.tv.domain.model.TmdbCollectionFilters(withGenres = "27"), "2026-11-11"))
        assertTrue(VfCheck666.filtersList(com.nuvio.tv.domain.model.TmdbCollectionFilters(releaseDateGte = "1930-01-01"), "2026-11-11"))
        assertFalse(VfCheck666.filtersList(com.nuvio.tv.domain.model.TmdbCollectionFilters(releaseDateGte = "2026-11-12"), "2026-11-11"))
    }

    @Test fun `nouveaute des trackers - le bon titre TMDB, pas un vieux film du meme nom`() {
        val res = org.json.JSONArray("""[
            {"id":1,"title":"Resident Evil","original_title":"Resident Evil","release_date":"2002-03-15"},
            {"id":2,"title":"Resident Evil","original_title":"Resident Evil","release_date":"2026-09-18"},
            {"id":3,"title":"Resident Evil 2","release_date":"2027-01-01"}]""")
        assertEquals(2, VfCheck666.pickTmdb(res, "Resident Evil", false, 2025, "2026-11-11"))
        assertEquals(null, VfCheck666.pickTmdb(res, "Inconnu", false, 2025, "2026-11-11"))
        val tv = org.json.JSONArray("""[{"id":9,"name":"Where's Wanda?","original_name":"Wo ist Wanda?","first_air_date":"2024-10-02"}]""")
        assertEquals(9, VfCheck666.pickTmdb(tv, "Where's Wanda?", true, 2025, "2026-11-11"))
    }

}
