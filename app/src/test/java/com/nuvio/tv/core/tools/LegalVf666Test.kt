package com.nuvio.tv.core.tools

import com.nuvio.tv.core.tools.LegalVf666.Mode
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 30/12 (Cat Cam) : une VF légale n'est signalée que si elle est vérifiée pour la Belgique. */
class LegalVf666Test {
    private val catCam = LegalVf666.proofsFor("tt37070274")
    private fun labelOf(json: String) = LegalVf666.label(LegalVf666.offers(catCam, JSONObject(json)))

    @Test fun `Cat Cam reconnu par ses identifiants, un autre film non`() {
        assertEquals(1, catCam.size)
        assertEquals(catCam, LegalVf666.proofsFor("tmdb:1546530"))
        assertTrue(LegalVf666.proofsFor("tt0000001").isEmpty())
        assertTrue(LegalVf666.proofsFor("Cat Cam").isEmpty())
        assertTrue(LegalVf666.proofsFor(null).isEmpty())
    }

    @Test fun `achat et location distingues`() {
        assertEquals(
            "VF en Belgique · Location : Apple TV · Achat : Apple TV (source JustWatch)",
            labelOf("""{"BE":{"rent":[{"provider_id":2}],"buy":[{"provider_id":2}]}}""")
        )
        assertEquals(
            "VF en Belgique · Achat : Apple TV (source JustWatch)",
            labelOf("""{"BE":{"buy":[{"provider_id":2}]}}""")
        )
    }

    @Test fun `une offre francaise ne vaut pas pour la Belgique`() {
        assertNull(labelOf("""{"FR":{"rent":[{"provider_id":2}],"buy":[{"provider_id":2}]}}"""))
        assertNull(LegalVf666.label(LegalVf666.offers(catCam, null)))
    }

    @Test fun `offre belge sans VF verifiee - rien`() {
        assertNull(labelOf("""{"BE":{"rent":[{"provider_id":10}]}}"""))                      // autre plateforme
        assertNull(labelOf("""{"BE":{"flatrate":[{"provider_id":2}]}}"""))                    // mode non vérifié
        assertTrue(LegalVf666.offers(emptyList(), JSONObject("""{"BE":{"buy":[{"provider_id":2}]}}""")).isEmpty())
    }

    @Test fun `streaming separe de l'achat`() {
        val proof = catCam.single().copy(providerId = 99, providerName = "Test", modes = setOf(Mode.STREAMING))
        val offers = LegalVf666.offers(listOf(proof), JSONObject("""{"BE":{"flatrate":[{"provider_id":99}],"buy":[{"provider_id":99}]}}"""))
        assertEquals(listOf(LegalVf666.Offer(Mode.STREAMING, "Test")), offers)
    }

    @Test fun `le filtre des copies cinema reste aussi strict`() {
        listOf("Film.2026.HDCAM.FRENCH", "Film 2026 CAM FRENCH", "Film.2026.CAMRip.FRENCH", "Film.2026.HDTS.FRENCH")
            .forEach { assertTrue(it, VfCheck666.CAM_RELEASE.containsMatchIn(it)) }
    }
}
