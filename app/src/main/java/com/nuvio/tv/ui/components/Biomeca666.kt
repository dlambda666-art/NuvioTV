package com.nuvio.tv.ui.components

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 8/12 (David, menu biomécanique dessiné avec Gemini) : la veine verte qui pulse autour de l'élément
 * sélectionné du menu, avec des petits éclairs qui partent vers l'extérieur.
 */
object Biomeca666 {
    val Vein = Color(0xFF5CFF7A)
    val VeinCore = Color(0xFFD8FFE0)

    /** Règle pure (testée) : intensité du pouls (0,55 → 1) selon le temps, un battement par seconde. */
    fun pulse(tMs: Long): Float {
        val k = (tMs % 1000L) / 1000f
        // battement : montée rapide, descente lente
        val beat = if (k < 0.15f) k / 0.15f else 1f - (k - 0.15f) / 0.85f
        return 0.55f + 0.45f * beat
    }

    /** Point n° i (sur n) du contour d'un rectangle arrondi (approximé), avec une ondulation de veine. */
    private fun outline(size: Size, i: Int, n: Int, wobble: Float): Offset {
        val w = size.width; val h = size.height
        val per = 2 * (w + h)
        var s = per * i / n
        val wob = sin(i * 0.9f + wobble) * 1.6f + sin(i * 0.37f) * 1.2f
        return when {
            s < w -> Offset(s, -wob)
            s < w + h -> { s -= w; Offset(w + wob, s) }
            s < 2 * w + h -> { s -= w + h; Offset(w - s, h + wob) }
            else -> { s -= 2 * w + h; Offset(-wob, h - s) }
        }
    }

    /** Dessine la veine (à appeler dans drawWithContent, après le contenu). */
    fun DrawScope.drawVein666(tMs: Long, alpha: Float = 1f) {
        val p = pulse(tMs) * alpha
        val n = 96
        val wobble = tMs / 260f
        val path = Path()
        for (i in 0..n) {
            val o = outline(size, i % n, n, wobble)
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
        }
        path.close()
        val px = density
        // halo, puis veine, puis cœur lumineux
        drawPath(path, Vein.copy(alpha = 0.18f * p), style = Stroke(width = 14f * px))
        drawPath(path, Vein.copy(alpha = 0.35f * p), style = Stroke(width = 7f * px))
        drawPath(path, Vein.copy(alpha = 0.95f * p), style = Stroke(width = 2.6f * px))
        drawPath(path, VeinCore.copy(alpha = 0.7f * p), style = Stroke(width = 1f * px))
        // nodules le long de la veine
        for (i in 0 until n step 12) {
            val o = outline(size, i, n, wobble)
            drawCircle(VeinCore.copy(alpha = 0.85f * p), radius = 2.4f * px, center = o)
        }
        // petits éclairs vers l'extérieur, qui changent toutes les 140 ms
        val seed = tMs / 140L
        val rnd = java.util.Random(seed)
        repeat(6) {
            val i = rnd.nextInt(n)
            val start = outline(size, i, n, wobble)
            val c = Offset(size.width / 2, size.height / 2)
            var dir = (start - c).let { d -> val l = d.getDistance().coerceAtLeast(1f); Offset(d.x / l, d.y / l) }
            var pt = start
            val bolt = Path().apply { moveTo(pt.x, pt.y) }
            repeat(4) {
                val ang = (rnd.nextFloat() - 0.5f) * 1.4f
                val cs = cos(ang); val sn = sin(ang)
                dir = Offset(dir.x * cs - dir.y * sn, dir.x * sn + dir.y * cs)
                val len = (5f + rnd.nextFloat() * 9f) * px
                pt = Offset(pt.x + dir.x * len, pt.y + dir.y * len)
                bolt.lineTo(pt.x, pt.y)
            }
            drawPath(bolt, Vein.copy(alpha = 0.75f * p), style = Stroke(width = 1.4f * px, cap = StrokeCap.Round))
        }
    }

    @Suppress("unused") private const val TWO_PI = 2 * PI
}

/** 8/12 : horloge de la veine (~25 images/s), seulement quand [active]. */
@androidx.compose.runtime.Composable
fun rememberVeinClock666(active: Boolean): androidx.compose.runtime.State<Long> {
    val clock = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0L) }
    androidx.compose.runtime.LaunchedEffect(active) {
        if (active) {
            val start = androidx.compose.runtime.withFrameMillis { it }
            while (true) androidx.compose.runtime.withFrameMillis { if (it - start - clock.value >= 40L) clock.value = it - start }
        }
    }
    return clock
}

/** 8/12 : la veine verte autour d'un élément : pulse quand [focused], discrète quand [selected]. */
fun androidx.compose.ui.Modifier.vein666(focused: Boolean, selected: Boolean, clock: androidx.compose.runtime.State<Long>): androidx.compose.ui.Modifier =
    this.drawWithContent {
        drawContent()
        if (focused) with(Biomeca666) { drawVein666(clock.value) }
        else if (selected) with(Biomeca666) { drawVein666(0L, alpha = 0.35f) }
    }

/**
 * 8/12 (David : « le mur prend tout l'écran ») : fond en mur biomécanique, recadré (Crop) et COUPÉ net aux bords
 * de l'élément. Ne change jamais la taille de l'élément (contrairement à Modifier.paint).
 */
@androidx.compose.runtime.Composable
fun androidx.compose.ui.Modifier.wall666(res: Int, alpha: Float = 0.85f): androidx.compose.ui.Modifier {
    val bmp = androidx.compose.ui.graphics.ImageBitmap.imageResource(res)
    return this.drawBehind {
        val iw = bmp.width.toFloat(); val ih = bmp.height.toFloat()
        if (iw <= 0f || ih <= 0f || size.width <= 0f || size.height <= 0f) return@drawBehind
        val scale = maxOf(size.width / iw, size.height / ih)
        val sw = (size.width / scale).toInt().coerceIn(1, bmp.width)
        val sh = (size.height / scale).toInt().coerceIn(1, bmp.height)
        drawImage(
            bmp,
            srcOffset = androidx.compose.ui.unit.IntOffset((bmp.width - sw) / 2, (bmp.height - sh) / 2),
            srcSize = androidx.compose.ui.unit.IntSize(sw, sh),
            dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()),
            alpha = alpha
        )
    }
}
