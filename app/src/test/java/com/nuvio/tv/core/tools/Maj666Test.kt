package com.nuvio.tv.core.tools

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 12/11 : la Shield à jour installe la nouvelle version sur l'autre, jamais pendant un film. */
class Maj666Test {
    private val h = 3600_000L

    @Test fun `plus recente ici, rien en cours la-haut - on envoie`() {
        assertTrue(Maj666.shouldPush(140, 139, false, 0, 0, 10 * h))
    }

    @Test fun `film en cours la-haut, meme version ou plus recente - on n'envoie pas`() {
        assertFalse(Maj666.shouldPush(140, 139, true, 0, 0, 10 * h))
        assertFalse(Maj666.shouldPush(140, 140, false, 0, 0, 10 * h))
        assertFalse(Maj666.shouldPush(139, 140, false, 0, 0, 10 * h))
    }

    @Test fun `deja essaye il y a moins de 3 h - on attend`() {
        assertFalse(Maj666.shouldPush(140, 139, false, 140, 9 * h, 10 * h))
        assertTrue(Maj666.shouldPush(140, 139, false, 140, 6 * h, 10 * h))
    }

    @org.junit.Test fun `piege tube 32 bits - on envoie l'APK qui lui va`() {
        // Shield du haut (tube) : refusait l'APK 64 bits (INSTALL_FAILED_NO_MATCHING_ABIS)
        org.junit.Assert.assertEquals("armeabi-v7a", Maj666.pickAbi(listOf("armeabi-v7a", "armeabi")))
        org.junit.Assert.assertEquals("arm64-v8a", Maj666.pickAbi(listOf("arm64-v8a", "armeabi-v7a", "armeabi")))
        org.junit.Assert.assertNull(Maj666.pickAbi(emptyList()))
    }

    // 02/01/2027 (lot 4) : réponses de GitHub pour la publication de cette version
    private fun rel(draft: Boolean, pre: Boolean) = """{"tag_name":"v2.0.187","draft":$draft,"prerelease":$pre}"""

    @Test fun `version d'essai, brouillon, introuvable ou GitHub muet - jamais envoyee`() {
        assertTrue(Maj666.official(200, rel(false, false)) == true)
        assertTrue(Maj666.official(200, rel(false, true)) == false)
        assertTrue(Maj666.official(200, rel(true, false)) == false)
        assertTrue(Maj666.official(404, null) == false)
        for (c in listOf(403, 429, 500, 0)) org.junit.Assert.assertNull(Maj666.official(c, null))
        for (b in listOf(null, "", "<html>", "{}", """{"draft":false}""")) org.junit.Assert.assertNull(Maj666.official(200, b))
    }

    @Test fun `question a GitHub - 10 min pour la meme version, tout de suite pour une nouvelle`() {
        assertTrue(Maj666.askAgain(140, 0, 0, 10 * h)); assertTrue(Maj666.askAgain(141, 140, 10 * h, 10 * h))
        assertFalse(Maj666.askAgain(140, 140, 10 * h - 60_000, 10 * h)); assertTrue(Maj666.askAgain(140, 140, 10 * h - 600_000, 10 * h))
        assertTrue(Maj666.askAgain(140, 140, 11 * h, 10 * h))   // horloge reculée : jamais bloqué
    }

    @Test fun `enregistrement en cours la-bas - vu, et seulement lui`() {
        assertTrue(Maj666.recording("ACTIVITY MANAGER SERVICES (dumpsys activity services)\n  * ServiceRecord{9c1 u0 com.nuvio.tv/.core.tools.Record666Service}\n    isForeground=true"))
        assertFalse(Maj666.recording("ACTIVITY MANAGER SERVICES (dumpsys activity services)\n  (nothing)"))
        assertFalse(Maj666.recording("  * ServiceRecord{9c1 u0 com.nuvio.tv/.core.wake.GardeService}\n No services match: com.nuvio.tv/com.nuvio.tv.core.tools.Record666Service"))
        assertFalse(Maj666.recording(""))
    }

    @Test
    fun `13-12 numero de version lu dans dumpsys`() {
        org.junit.Assert.assertEquals(1291L, Maj666.parseVersionCode("    versionCode=1291 minSdk=24 targetSdk=35"))
        org.junit.Assert.assertEquals(0L, Maj666.parseVersionCode(""))
    }
}
