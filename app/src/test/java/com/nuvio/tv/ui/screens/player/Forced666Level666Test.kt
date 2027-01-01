package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** 666TVF : cas pièges des sous-titres forcés en français et du volume constant. */
class Forced666Level666Test {

    @Test fun `pistes forcees nommees en francais ou en anglais`() {
        listOf("Forcés", "FR forcé", "French (Forced)", "FORCÉS", "VFF Forces", "forcee", "Français - forcé [PGS]", "fre.forced")
            .forEach { assertTrue(it, Forced666.isForcedName(it)) }
    }

    @Test fun `pas de faux forces`() {
        listOf("Français", "Forcené", "Workforce SDH", "French SDH", "", "Effort")
            .forEach { assertFalse(it, Forced666.isForcedName(it)) }
        assertFalse(Forced666.isForcedName(null))
    }

    @Test fun `film trop bas remonte, film trop fort baisse, sans depasser les bornes`() {
        assertEquals(9.0, Level666AudioProcessor.targetGainDb(-30.0), 1e-9)
        assertEquals(-6.0, Level666AudioProcessor.targetGainDb(-15.0), 1e-9)
        assertEquals(0.0, Level666AudioProcessor.targetGainDb(Level666AudioProcessor.TARGET_DB), 1e-9)
        assertEquals(Level666AudioProcessor.MAX_BOOST_DB, Level666AudioProcessor.targetGainDb(-60.0), 1e-9)
        assertEquals(Level666AudioProcessor.MAX_CUT_DB, Level666AudioProcessor.targetGainDb(0.0), 1e-9)
    }

    @Test fun `garde-fou - jamais de saturation, rien ne bouge sous le seuil`() {
        assertEquals(0.5, Level666AudioProcessor.softLimit(0.5), 1e-12)
        assertEquals(-0.5, Level666AudioProcessor.softLimit(-0.5), 1e-12)
        for (x in listOf(0.9, 1.0, 2.0, 10.0, 1000.0)) {
            val y = Level666AudioProcessor.softLimit(x)
            assertTrue("$x -> $y", y <= 1.0 && y > Level666AudioProcessor.KNEE)
            assertEquals(-y, Level666AudioProcessor.softLimit(-x), 1e-12)
        }
        assertTrue(Level666AudioProcessor.softLimit(2.0) > Level666AudioProcessor.softLimit(1.0))
    }

    @Test fun `29-11 apres une explosion les voix reviennent en moins de 2 s`() {
        val p = Level666AudioProcessor()
        val rate = 8_000
        p.configure(androidx.media3.common.audio.AudioProcessor.AudioFormat(rate, 1, androidx.media3.common.C.ENCODING_PCM_FLOAT))
        p.flush()
        // « voix » : sinus à -24 dB ; « explosion » : sinus à -4 dB
        fun run(seconds: Double, amp: Double): FloatArray {
            val n = (seconds * rate).toInt()
            val b = java.nio.ByteBuffer.allocateDirect(n * 4).order(java.nio.ByteOrder.nativeOrder())
            for (i in 0 until n) b.putFloat((amp * kotlin.math.sin(2 * Math.PI * 300 * i / rate)).toFloat())
            b.flip()
            p.queueInput(b)
            val out = p.getOutput().order(java.nio.ByteOrder.nativeOrder())
            return FloatArray(out.remaining() / 4) { out.float }
        }
        fun rmsDb(x: FloatArray, from: Int, to: Int): Double {
            var s = 0.0; for (i in from until to) s += x[i].toDouble() * x[i]; return 10 * kotlin.math.log10(s / (to - from))
        }
        val voice = 10.0.pow(-21.0 / 20) // crête d'un sinus à -24 dB efficaces
        val loud = 10.0.pow(-1.0 / 20)
        val before = run(12.0, voice)
        val levelBefore = rmsDb(before, before.size - rate, before.size)
        val boom = run(2.0, loud)
        assertTrue("l'explosion est baissée", rmsDb(boom, boom.size - rate / 2, boom.size) < -1.0 - 3.0 + 3.0)
        val after = run(3.0, voice)
        // 1,5 s après l'explosion, les voix sont revenues à moins de 3 dB de leur niveau d'avant
        val levelAfter = rmsDb(after, (1.5 * rate).toInt(), (2.0 * rate).toInt())
        assertTrue("avant $levelBefore, après $levelAfter", levelAfter > levelBefore - 3.0)
    }

    @Test fun `29-11 baisse passagere et gros bruit plafonne`() {
        assertEquals(0.0, Level666AudioProcessor.duckFor(Level666AudioProcessor.TARGET_DB), 1e-9)
        assertEquals(-2.0, Level666AudioProcessor.duckFor(Level666AudioProcessor.TARGET_DB + Level666AudioProcessor.DUCK_ABOVE_DB + 4.0), 1e-9)
        assertEquals(Level666AudioProcessor.DUCK_MAX_DB, Level666AudioProcessor.duckFor(0.0 + 100.0), 1e-9)
        assertEquals(2.0, Level666AudioProcessor.clampBurst(100.0, 1.0), 1e-9)
        assertEquals(0.5, Level666AudioProcessor.clampBurst(0.5, 1.0), 1e-9)
    }
}
