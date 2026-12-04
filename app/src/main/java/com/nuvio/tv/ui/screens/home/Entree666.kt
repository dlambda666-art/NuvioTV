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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * 04/12 (David : « on vire le cinéma et l'Abattoir ; on arrive sur le cimetière comme celui de veille, avec la
 * neige qui tombe et change de sens ; la morgue, et en dessous la pierre qui se lève ») : l'entrée de Frank.
 * Par-dessus le fond du cimetière (le même que l'écran de veille) : l'éclat de la lune (fixe, hyper brillante)
 * et la neige par rafales de l'écran de veille. Derrière les tuiles (morgue, pierre), jamais par-dessus.
 * Léger : un seul Canvas, ~25 images/s, 110 flocons (70 sur la Shield du haut).
 */
@Composable
fun Entree666Layer(modifier: Modifier = Modifier) {
    val light = com.nuvio.tv.core.tools.Light666.active
    val flakes = remember {
        val rng = java.util.Random(666)
        List(if (light) 70 else 110) { floatArrayOf(rng.nextFloat(), rng.nextFloat(), 0.4f + rng.nextFloat() * 0.6f, rng.nextFloat() * 6.28f) }
    }
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                // ~25 images/s : assez pour la neige, deux fois moins de travail
                if (now - last >= 40_000_000L) { last = now; t = (now - start) / 1_000_000_000f }
            }
        }
    }
    Canvas(modifier) {
        val w = size.width; val h = size.height
        // la lune (même éclat que dans le cimetière derrière la pierre)
        val mx = w * (1144f / 1920f); val my = h * (161f / 1072f); val r = w * (50f / 1920f)
        drawCircle(
            Brush.radialGradient(0f to Color(0x78FF6E50), 0.82f to Color(0x64F02819), 1f to Color.Transparent,
                center = Offset(mx, my), radius = r * 1.1f),
            radius = r * 1.1f, center = Offset(mx, my), blendMode = BlendMode.Plus
        )
        drawCircle(
            Brush.radialGradient(0.3f to Color(0xA0FF3C28), 0.6f to Color(0x3CD21414), 1f to Color.Transparent,
                center = Offset(mx, my), radius = r * 3.6f),
            radius = r * 3.6f, center = Offset(mx, my), blendMode = BlendMode.Plus
        )
        // la neige : le vent tourne par rafales (droite, gauche, droite), comme dans l'écran de veille
        for (f in flakes) {
            val sp = f[2]
            val y = ((f[1] + t * 0.12f * sp) % 1.05f) * h
            val x = ((f[0] + com.nuvio.tv.core.horreur.Horreur666.windDrift(t + f[3] * 0.4f) * sp +
                kotlin.math.sin(t * 1.3f + f[3]) * 0.018f) % 1f + 1f) % 1f * w
            drawCircle(Color.White.copy(alpha = (110 + 120 * sp) / 255f), radius = 1.8f + 3.6f * sp, center = Offset(x, y))
        }
    }
}
