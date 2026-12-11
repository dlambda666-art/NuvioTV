package com.nuvio.tv.core.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 04/12 : le gardien (Frank mort → réouverture) et les relevés de mémoire / fils. */
class Garde666Test {
    private val now = 2_000_000_000L

    @Test fun `Frank meurt a l'ecran ou en plein film - le gardien le rouvre`() {
        assertTrue(Garde666.shouldReviveOnDeath(wasFront = true, lastBeat = 0, now = now, screenOn = true, recentRevives = 0))
        assertTrue(Garde666.shouldReviveOnDeath(wasFront = false, lastBeat = now - 6_000, now = now, screenOn = true, recentRevives = 0))
    }

    @Test fun `Frank meurt en fond (YouTube devant) ou ecran eteint - on ne vole pas la place`() {
        assertFalse(Garde666.shouldReviveOnDeath(wasFront = false, lastBeat = 0, now = now, screenOn = true, recentRevives = 0))
        assertFalse(Garde666.shouldReviveOnDeath(wasFront = false, lastBeat = now - 120_000, now = now, screenOn = true, recentRevives = 0))
        assertFalse(Garde666.shouldReviveOnDeath(wasFront = true, lastBeat = now, now = now, screenOn = false, recentRevives = 0))
    }

    @Test fun `jamais en boucle - 3 reouvertures en 15 min au plus`() {
        assertFalse(Garde666.shouldReviveOnDeath(true, now, now, true, recentRevives = 3))
        assertFalse(Garde666.shouldLaunchOnScreenOn(mainAlive = false, recentRevives = 3))
    }

    @Test fun `au reveil - le gardien ne fait rien si Frank est vivant`() {
        assertFalse(Garde666.shouldLaunchOnScreenOn(mainAlive = true, recentRevives = 0))
        assertTrue(Garde666.shouldLaunchOnScreenOn(mainAlive = false, recentRevives = 0))
    }

    @Test fun `releve memoire lu dans proc status`() {
        val s = Mem666.parseStatus("Name:\tnuvio\nVmSize:\t 2097152 kB\nVmRSS:\t  409600 kB\nThreads:\t187\n")
        assertEquals(Mem666.Snap(187, 2048, 400), s)
    }

    @Test fun `familles de fils sans numeros`() {
        assertEquals("DefaultDispatcher-worker-#", Mem666.familyOf("DefaultDispatcher-worker-12"))
        assertEquals("OkHttp", Mem666.familyOf("OkHttp https://exemple.org/abc"))
        assertEquals("pool-#-thread-#", Mem666.familyOf("pool-3-thread-17"))
    }

    @Test fun `ligne de Rapport lisible`() {
        val l = Mem666.describe("1000|2000|190|3100|800|150|2900|700")!!
        assertTrue(l.contains("fils max 190") && l.contains("3100 Mo") && l.contains("150 fils"))
    }

    @Test fun `plantage natif - on garde les bibliotheques et le signal`() {
        val bytes = "\u0001\u0002libffmpegJNI.so\u0000\u0003SIGSEGV\u0000xx\u0000Abort message: oom\u0000".toByteArray(Charsets.ISO_8859_1)
        val h = ExitReason666.nativeHints(bytes)
        assertTrue(h, h.contains("libffmpegJNI.so") && h.contains("SIGSEGV") && h.contains("Abort message"))
    }

    @Test fun `petite Shield - on attend 20 s avant de rouvrir Frank apres une mise a jour`() {
        assertEquals(20_000L, WakeLaunch666.updateRelaunchDelayMs(is64Bit = false, totalRamMb = 3000))
        assertEquals(20_000L, WakeLaunch666.updateRelaunchDelayMs(is64Bit = true, totalRamMb = 2000))
        assertEquals(20_000L, WakeLaunch666.updateRelaunchDelayMs(is64Bit = true, totalRamMb = 3000))   // 11/12 : la Shield du bas aussi
    }

    @Test fun `32 bits - reserve du lecteur 150 Mo au plus`() {
        assertEquals(150, com.nuvio.tv.ui.screens.player.NuvioExoPlayerPerformanceHelper.bits32Cap666(250, false))
        assertEquals(250, com.nuvio.tv.ui.screens.player.NuvioExoPlayerPerformanceHelper.bits32Cap666(250, true))
    }
}
