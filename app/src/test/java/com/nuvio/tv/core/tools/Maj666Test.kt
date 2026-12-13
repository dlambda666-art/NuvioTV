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

    @Test
    fun `13-12 numero de version lu dans dumpsys`() {
        org.junit.Assert.assertEquals(1291L, Maj666.parseVersionCode("    versionCode=1291 minSdk=24 targetSdk=35"))
        org.junit.Assert.assertEquals(0L, Maj666.parseVersionCode(""))
    }
}
