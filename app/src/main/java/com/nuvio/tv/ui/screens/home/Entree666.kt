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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * 04/12 (David : « on vire le cinéma et l'Abattoir ; on arrive sur le cimetière comme celui de veille, avec la
 * neige qui tombe et change de sens ; la morgue, et en dessous la pierre qui se lève ») : l'entrée de Frank.
 * Par-dessus le fond du cimetière (le même que l'écran de veille) : l'éclat de la lune (fixe, hyper brillante)
 * et la neige par rafales de l'écran de veille. Derrière les tuiles (morgue, pierre), jamais par-dessus.
 * Léger : un seul Canvas, ~25 images/s, 110 flocons (70 sur la Shield du haut).
 * 04/12 (2) (David : « garde les spectres, sans leur son ; on le garde pour l'écran de veille ») : les
 * (4/12, 3) : pas de calque transparent (graphicsLayer alpha) pendant l'ouverture de la morgue / de la pierre :
 * les spectres (JPG sur fond noir, lumière additive) y faisaient un carré noir. Le fondu passe par [alpha].
 * spectres de l'écran de veille passent aussi, en silence ; un passage sur trois, le grand qui fonce vers nous.
 */
private class EntreeGhost(
    val sprite: Int, val near: Boolean, val start: Float, val duration: Float,
    val fromLeft: Boolean, val y: Float, val size: Float, val phase: Float
)
private val GHOST_FACES_LEFT = booleanArrayOf(false, true, false, true)

@Composable
fun Entree666Layer(modifier: Modifier = Modifier, alpha: Float = 1f) {
    val light = com.nuvio.tv.core.tools.Light666.active
    val flakes = remember {
        val rng = java.util.Random(666)
        List(if (light) 70 else 110) { floatArrayOf(rng.nextFloat(), rng.nextFloat(), 0.4f + rng.nextFloat() * 0.6f, rng.nextFloat() * 6.28f) }
    }
    val sprites: List<ImageBitmap> = listOf(
        com.nuvio.tv.R.drawable.ghost_entree_666_0, com.nuvio.tv.R.drawable.ghost_entree_666_1,
        com.nuvio.tv.R.drawable.ghost_entree_666_2, com.nuvio.tv.R.drawable.ghost_entree_666_3
    ).map { ImageBitmap.imageResource(it) }
    val ghosts = remember { mutableListOf<EntreeGhost>() }
    val ghostRng = remember { java.util.Random() }
    val ghostClock = remember { floatArrayOf(1.5f, 0f) }   // prochain passage (s), nombre de passages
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
            radius = r * 1.1f, center = Offset(mx, my), alpha = alpha, blendMode = BlendMode.Plus
        )
        drawCircle(
            Brush.radialGradient(0.3f to Color(0xA0FF3C28), 0.6f to Color(0x3CD21414), 1f to Color.Transparent,
                center = Offset(mx, my), radius = r * 3.6f),
            radius = r * 3.6f, center = Offset(mx, my), alpha = alpha, blendMode = BlendMode.Plus
        )
        // les spectres (en silence), lumière additive comme dans l'écran de veille
        ghosts.removeAll { t - it.start > it.duration }
        // 5/12 (David) : à l'ouverture de la morgue ou de la pierre, les spectres du cimetière disparaissent net
        // (avant, ils traversaient la morgue à moitié effacés)
        if (alpha < 0.99f) { ghosts.clear(); ghostClock[0] = t + 2f }
        if (alpha >= 0.99f && t >= ghostClock[0] && ghosts.size < 2) {
            ghostClock[1] += 1f
            val near = ghostClock[1].toInt() % 3 == 0 && ghosts.none { it.near }
            ghosts += if (near) EntreeGhost(0, true, t, 4.2f + ghostRng.nextFloat() * 1.2f, true, 0.32f, 0f, ghostRng.nextFloat() * 6f)
            else EntreeGhost(1 + ghostRng.nextInt(3), false, t, 5f + ghostRng.nextFloat() * 2.5f, ghostRng.nextBoolean(),
                0.22f + ghostRng.nextFloat() * 0.25f, h * (0.14f + ghostRng.nextFloat() * 0.14f), ghostRng.nextFloat() * 6f)
            ghostClock[0] = t + 2f + ghostRng.nextFloat() * 3f
        }
        for (g in ghosts) {
            val bmp = sprites[g.sprite]
            val p = ((t - g.start) / g.duration).coerceIn(0f, 1f)
            val wave = kotlin.math.sin(p * 18f + g.phase)
            val height: Float; val cx: Float; val cy: Float; val a: Float
            if (g.near) {
                val e = p * p
                height = h * (0.18f + e * 1.5f)
                cx = w * (0.42f - e * 0.62f)
                cy = h * (0.36f + e * 0.18f) + wave * h * 0.012f
                a = (if (p < 0.15f) p / 0.15f else if (p > 0.85f) (1f - p) / 0.15f else 1f) * 0.95f
            } else {
                height = g.size
                val x0 = if (g.fromLeft) -0.15f else 1.15f
                val x1 = if (g.fromLeft) 1.15f else -0.15f
                cx = w * (x0 + (x1 - x0) * p)
                cy = h * g.y + wave * h * 0.02f
                a = (if (p < 0.2f) p / 0.2f else if (p > 0.8f) (1f - p) / 0.2f else 1f) * 0.8f
            }
            val width = height * bmp.width / bmp.height
            val movingLeft = if (g.near) true else !g.fromLeft
            val flip = movingLeft != GHOST_FACES_LEFT[g.sprite]
            translate(cx, cy) {
                rotate(wave * 3f, pivot = Offset.Zero) {
                    scale(if (flip) -1f else 1f, 1f, pivot = Offset.Zero) {
                        drawImage(
                            bmp, srcOffset = IntOffset.Zero, srcSize = IntSize(bmp.width, bmp.height),
                            dstOffset = IntOffset((-width / 2).toInt(), (-height / 2).toInt()),
                            dstSize = IntSize(width.toInt(), height.toInt()),
                            // 04/12 (David : carré noir derrière le spectre quand la morgue ou la pierre s'ouvre) :
                            // sprites détourés (fond transparent), dessinés normalement → plus de carré pendant le fondu
                            alpha = a.coerceIn(0f, 1f)
                        )
                    }
                }
            }
        }
        // la neige : le vent tourne par rafales (droite, gauche, droite), comme dans l'écran de veille
        for (f in flakes) {
            val sp = f[2]
            val y = ((f[1] + t * 0.12f * sp) % 1.05f) * h
            val x = ((f[0] + com.nuvio.tv.core.horreur.Horreur666.windDrift(t + f[3] * 0.4f) * sp +
                kotlin.math.sin(t * 1.3f + f[3]) * 0.018f) % 1f + 1f) % 1f * w
            drawCircle(Color.White.copy(alpha = (110 + 120 * sp) / 255f * alpha), radius = 1.8f + 3.6f * sp, center = Offset(x, y))
        }
    }
}

/**
 * 5/12 (David : « des spectres dans une morgue, ce n'est pas forcément gênant ») : le spectre de la morgue.
 * De temps en temps (toutes les 12 à 22 s), un seul passe lentement d'un bout à l'autre du mur, en haut,
 * derrière les tiroirs, en silence. Jamais pendant les fondus d'entrée et de sortie.
 */
@Composable
fun MorgueGhost666Layer(open: () -> Boolean, modifier: Modifier = Modifier) {
    val sprites: List<ImageBitmap> = listOf(
        com.nuvio.tv.R.drawable.ghost_666_1, com.nuvio.tv.R.drawable.ghost_666_2, com.nuvio.tv.R.drawable.ghost_666_3
    ).map { ImageBitmap.imageResource(it) }
    val rng = remember { java.util.Random() }
    // passage en cours : [début (s), durée, sprite, depuis la gauche (1/0), hauteur (fraction), phase] ; début < 0 = aucun
    val pass = remember { floatArrayOf(-1f, 0f, 0f, 0f, 0f, 0f) }
    val next = remember { floatArrayOf(4f) }
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        var last = 0L
        while (true) {
            withFrameNanos { now -> if (now - last >= 40_000_000L) { last = now; t = (now - start) / 1_000_000_000f } }
        }
    }
    Canvas(modifier) {
        val w = size.width; val h = size.height
        if (!open()) { pass[0] = -1f; return@Canvas }
        if (pass[0] >= 0f && t - pass[0] > pass[1]) { pass[0] = -1f; next[0] = t + 12f + rng.nextFloat() * 10f }
        if (pass[0] < 0f && t >= next[0]) {
            pass[0] = t; pass[1] = 9f + rng.nextFloat() * 4f; pass[2] = rng.nextInt(sprites.size).toFloat()
            pass[3] = if (rng.nextBoolean()) 1f else 0f; pass[4] = 0.14f + rng.nextFloat() * 0.16f; pass[5] = rng.nextFloat() * 6f
        }
        if (pass[0] < 0f) return@Canvas
        val sprite = pass[2].toInt()
        val bmp = sprites[sprite]
        val p = ((t - pass[0]) / pass[1]).coerceIn(0f, 1f)
        val fromLeft = pass[3] > 0.5f
        val wave = kotlin.math.sin(p * 12f + pass[5])
        val height = h * 0.22f
        val width = height * bmp.width / bmp.height
        val x0 = if (fromLeft) -0.15f else 1.15f
        val x1 = if (fromLeft) 1.15f else -0.15f
        val cx = w * (x0 + (x1 - x0) * p)
        val cy = h * pass[4] + wave * h * 0.015f
        val a = (if (p < 0.2f) p / 0.2f else if (p > 0.8f) (1f - p) / 0.2f else 1f) * 0.6f
        // sprites 1 et 3 regardent vers la gauche (comme dans l'écran de veille)
        val facesLeft = GHOST_FACES_LEFT[sprite + 1]
        val flip = (!fromLeft) != facesLeft
        translate(cx, cy) {
            rotate(wave * 3f, pivot = Offset.Zero) {
                scale(if (flip) -1f else 1f, 1f, pivot = Offset.Zero) {
                    drawImage(
                        bmp, srcOffset = IntOffset.Zero, srcSize = IntSize(bmp.width, bmp.height),
                        dstOffset = IntOffset((-width / 2).toInt(), (-height / 2).toInt()),
                        dstSize = IntSize(width.toInt(), height.toInt()),
                        alpha = a, blendMode = BlendMode.Plus
                    )
                }
            }
        }
    }
}
