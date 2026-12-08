package com.nuvio.tv.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay

/**
 * 8/12 (David : « le sas ») : on descend du cimetière dans le vaisseau. En entrant dans les Paramètres ou le
 * Nécronomicon, la porte de sas biomécanique (dessinée avec Gemini) couvre l'écran puis ses deux battants
 * coulissent vers les côtés (~1,4 s, 8/12 : « un poil rapide »), une fente verte fluo au milieu. Pas de son.
 */
object Sas666 {
    internal var startedAt by androidx.compose.runtime.mutableLongStateOf(0L)

    /** À appeler juste AVANT de naviguer, pour que le sas couvre l'écran dès la première image. */
    fun start() { startedAt = android.os.SystemClock.uptimeMillis() }

    const val HOLD_MS = 320L
    const val OPEN_MS = 1400

    /** Règle pure (testée) : ouverture 0 → 1 selon le temps depuis le départ (tenue fermée, puis glisse). */
    fun openAt(sinceMs: Long): Float = when {
        sinceMs < HOLD_MS -> 0f
        sinceMs >= HOLD_MS + OPEN_MS -> 1f
        else -> {
            val k = (sinceMs - HOLD_MS).toFloat() / OPEN_MS
            1f - (1f - k) * (1f - k) * (1f - k)
        }
    }
}

@Composable
fun Sas666Overlay(modifier: Modifier = Modifier) {
    val started = Sas666.startedAt
    if (started == 0L) return
    val door: ImageBitmap = ImageBitmap.imageResource(com.nuvio.tv.R.drawable.sas_666)
    var now by remember(started) { mutableLongStateOf(android.os.SystemClock.uptimeMillis()) }
    LaunchedEffect(started) {
        while (android.os.SystemClock.uptimeMillis() - started < Sas666.HOLD_MS + Sas666.OPEN_MS) {
            androidx.compose.runtime.withFrameMillis { now = android.os.SystemClock.uptimeMillis() }
        }
        Sas666.startedAt = 0L
    }
    val p = Sas666.openAt(now - started)
    if (p >= 1f) return
    Canvas(modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        val half = (w / 2).toInt()
        val off = (half * p).toInt()
        val sw = door.width / 2
        // battant gauche (part à gauche), battant droit (part à droite)
        drawImage(door, IntOffset(0, 0), IntSize(sw, door.height), dstOffset = IntOffset(-off, 0), dstSize = IntSize(half, h.toInt()))
        drawImage(door, IntOffset(sw, 0), IntSize(door.width - sw, door.height), dstOffset = IntOffset(half + off, 0), dstSize = IntSize(w.toInt() - half, h.toInt()))
        // la fente verte fluo au bord des battants qui s'écartent
        val glow = androidx.compose.ui.graphics.Color(0xFF5CFF7A)
        val a = (1f - p).coerceIn(0f, 1f)
        for (x in listOf(half - off, half + off)) {
            drawLine(glow.copy(alpha = 0.25f * a), Offset(x.toFloat(), 0f), Offset(x.toFloat(), h), strokeWidth = 18f)
            drawLine(glow.copy(alpha = 0.9f * a), Offset(x.toFloat(), 0f), Offset(x.toFloat(), h), strokeWidth = 3f)
        }
    }
}
