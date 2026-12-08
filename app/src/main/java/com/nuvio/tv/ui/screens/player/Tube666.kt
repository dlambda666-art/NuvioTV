package com.nuvio.tv.ui.screens.player

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import kotlin.math.PI
import kotlin.math.sin

/**
 * 8/12 (David, barre dessinée avec Gemini) : la barre de progression du lecteur devient un tube de verre
 * cerclé de métal, rempli de liquide vert avec des bulles ; la position est un noyau vert lumineux à pointes.
 */
object Tube666 {
    private val Glass = Color(0xFF1C2420)
    private val Steel = Color(0xFF8A8F8B)
    private val SteelDark = Color(0xFF3A3D3B)
    private val Liquid = Color(0xFF52E06C)
    private val LiquidLight = Color(0xFFA8FFB4)

    /** Règle pure (testée) : position des anneaux de métal (fractions), un tous les 12,5 %. */
    fun rings(): List<Float> = (1..7).map { it / 8f }

    fun DrawScope.drawTube666(progress: Float, buffered: Float, clock: Float, focused: Boolean, chapterFractions: List<Float>) {
        val w = size.width; val h = size.height
        val cap = h * 0.9f                       // embouts de métal
        val x0 = cap; val x1 = w - cap
        val tubeH = h * 0.62f
        val top = (h - tubeH) / 2
        val r = CornerRadius(tubeH / 2, tubeH / 2)
        val len = (x1 - x0).coerceAtLeast(1f)
        // verre
        drawRoundRect(Glass.copy(alpha = 0.85f), Offset(x0, top), Size(len, tubeH), r)
        // tampon (préchargé) : liquide très pâle
        if (buffered > 0f) drawRoundRect(Liquid.copy(alpha = 0.18f), Offset(x0, top), Size(len * buffered, tubeH), r)
        // liquide
        val fill = len * progress.coerceIn(0f, 1f)
        if (fill > 1f) {
            // halo
            drawRoundRect(Liquid.copy(alpha = if (focused) 0.30f else 0.18f), Offset(x0 - 3f, top - tubeH * 0.35f), Size(fill + 6f, tubeH * 1.7f), CornerRadius(tubeH, tubeH))
            drawRoundRect(
                Brush.verticalGradient(listOf(LiquidLight, Liquid, Color(0xFF2A9A40)), startY = top, endY = top + tubeH),
                Offset(x0, top), Size(fill, tubeH), r
            )
            clipRect(x0, top, x0 + fill, top + tubeH) {
                // vague à la surface
                val wave = androidx.compose.ui.graphics.Path()
                val steps = 40
                for (i in 0..steps) {
                    val x = x0 + fill * i / steps
                    val y = top + tubeH * 0.28f + sin((i / 4f) + clock * 2 * PI.toFloat()) * tubeH * 0.06f
                    if (i == 0) wave.moveTo(x, y) else wave.lineTo(x, y)
                }
                drawPath(wave, Color.White.copy(alpha = 0.35f), style = Stroke(width = tubeH * 0.06f))
                // bulles qui montent
                val n = (fill / (tubeH * 1.6f)).toInt().coerceIn(0, 60)
                for (i in 0 until n) {
                    val bx = x0 + (i + 0.5f) * fill / n.coerceAtLeast(1) + sin(i * 2.3f) * tubeH * 0.3f
                    val phase = (clock + i * 0.137f) % 1f
                    val by = top + tubeH * (0.85f - 0.7f * phase)
                    drawCircle(Color.White.copy(alpha = 0.45f * (1f - phase)), radius = tubeH * (0.06f + 0.05f * ((i * 7) % 3)), center = Offset(bx, by))
                }
            }
        }
        // reflet du verre
        drawLine(Color.White.copy(alpha = 0.22f), Offset(x0 + tubeH / 2, top + tubeH * 0.18f), Offset(x1 - tubeH / 2, top + tubeH * 0.18f), strokeWidth = tubeH * 0.09f)
        drawRoundRect(Steel.copy(alpha = 0.55f), Offset(x0, top), Size(len, tubeH), r, style = Stroke(width = tubeH * 0.08f))
        // anneaux de métal
        rings().forEach { f ->
            val x = x0 + len * f
            drawRoundRect(SteelDark, Offset(x - tubeH * 0.16f, top - tubeH * 0.16f), Size(tubeH * 0.32f, tubeH * 1.32f), CornerRadius(3f, 3f))
            drawRoundRect(Steel, Offset(x - tubeH * 0.16f, top - tubeH * 0.16f), Size(tubeH * 0.32f, tubeH * 1.32f), CornerRadius(3f, 3f), style = Stroke(width = 1.5f))
        }
        // chapitres : petites marques sombres
        chapterFractions.forEach { f ->
            if (f <= 0f || f >= 1f) return@forEach
            drawRect(Color.Black.copy(alpha = 0.7f), Offset(x0 + len * f - 1.5f, top), Size(3f, tubeH))
        }
        // embouts
        for (ex in listOf(0f, w - cap)) {
            drawRoundRect(SteelDark, Offset(ex, top - tubeH * 0.3f), Size(cap, tubeH * 1.6f), CornerRadius(4f, 4f))
            drawRoundRect(Steel, Offset(ex, top - tubeH * 0.3f), Size(cap, tubeH * 1.6f), CornerRadius(4f, 4f), style = Stroke(width = 2f))
            drawCircle(Steel, radius = cap * 0.16f, center = Offset(ex + cap / 2, h / 2))
        }
        // noyau à pointes (la position)
        val cx = x0 + fill
        val core = h * (if (focused) 0.5f else 0.42f)
        drawCircle(Liquid.copy(alpha = 0.35f), radius = core * 1.5f, center = Offset(cx, h / 2))
        for (k in 0 until 8) {
            val a = k * PI.toFloat() / 4
            val c = Offset(cx, h / 2)
            val tip = Offset(cx + kotlin.math.cos(a) * core * 1.25f, h / 2 + sin(a) * core * 1.25f)
            drawLine(Steel, c, tip, strokeWidth = core * 0.22f)
        }
        drawCircle(SteelDark, radius = core, center = Offset(cx, h / 2))
        drawCircle(Brush.radialGradient(listOf(LiquidLight, Liquid, Color(0xFF1E6A2C)), center = Offset(cx, h / 2), radius = core * 0.8f), radius = core * 0.8f, center = Offset(cx, h / 2))
    }
}
