package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nuvio.tv.core.horreur.Cendres666

/**
 * 18/12 : la cendre qui tombe sur le cimetière (voir Cendres666). Un seul Canvas, ~30 images/s ; l'horloge ne
 * tourne que quand Frank est au premier plan (RESUMED) et le calque n'existe que quand le cimetière est affiché
 * (Abattoir666Layer) : ouvrir la morgue, un menu ou un film l'arrête complètement.
 */
@Composable
fun Cendres666Layer(modifier: Modifier = Modifier, alpha: Float = 1f) {
    val light = com.nuvio.tv.core.tools.Light666.active
    val grains = remember(light) { Cendres666.grains(light) }
    val atlas: ImageBitmap = ImageBitmap.imageResource(com.nuvio.tv.R.drawable.poussiere_666)
    var t by remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            while (true) {
                withFrameNanos { now ->
                    // ~30 images/s (la tube : ~20) : assez pour de la cendre, moitié moins de travail
                    if (now - last >= (if (light) 50_000_000L else 33_000_000L)) {
                        if (last != 0L) t += ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
                        last = now
                    }
                }
            }
        }
    }
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val scale = w / 1920f
        val time = t
        for (f in grains) {
            val (fx, fy) = Cendres666.pos(f, time)
            val px = (Cendres666.cellPx(f) * scale).toInt().coerceAtLeast(3)
            val cell = Cendres666.shape(f)
            val src = IntOffset((cell % Cendres666.ATLAS_COLS) * Cendres666.ATLAS_CELL, (cell / Cendres666.ATLAS_COLS) * Cendres666.ATLAS_CELL)
            val cx = fx * w; val cy = fy * h
            val dst = IntOffset((cx - px / 2f).toInt(), (cy - px / 2f).toInt())
            val a = (Cendres666.alpha(f) * alpha).coerceIn(0f, 1f)
            val ang = Cendres666.angle(f, time)
            if (ang == 0f) {
                drawImage(atlas, src, IntSize(Cendres666.ATLAS_CELL, Cendres666.ATLAS_CELL), dst, IntSize(px, px), alpha = a, filterQuality = FilterQuality.Low)
            } else {
                rotate(ang, Offset(cx, cy)) {
                    drawImage(atlas, src, IntSize(Cendres666.ATLAS_CELL, Cendres666.ATLAS_CELL), dst, IntSize(px, px), alpha = a, filterQuality = FilterQuality.Low)
                }
            }
        }
    }
}
