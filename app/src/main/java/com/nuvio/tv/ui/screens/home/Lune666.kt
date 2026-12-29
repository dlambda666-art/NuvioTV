package com.nuvio.tv.ui.screens.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Region
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidPath

/**
 * 23/12 (David : « la lune hors des nuages du vampire, en haut à droite, dans le vrai ciel… une vraie phase
 * dont une partie se fond dans le ciel noir, étoilé ») : la lune n'est plus peinte dans bg_cimetiere_666
 * (ciel assombri en vraie nuit + étoiles). On la dessine ici, derrière les branches de l'arbre :
 * seule la partie éclairée selon la vraie phase du jour est visible ; la partie dans l'ombre se fond dans
 * le ciel (juste un soupçon de lumière cendrée). Utilisé par l'accueil (Entree666) et l'écran de veille.
 * Coordonnées dans l'image du cimetière (1920 × 1072).
 */
object Lune666 {
    const val CX = 1395f
    const val CY = 128f
    private const val TEX_HALF = 55f      // lune_666 : le disque (rayon ≈ 48) au centre de sa texture
    private const val SHADOW_R = 50f
    private const val HALO_R = 173f
    private val BRANCHES = floatArrayOf(1285f, 0f, 1505f, 238f)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }

    /** Écran = ox + x × sx, oy + y × sy (x, y dans l'image 1920 × 1072). */
    fun draw(
        canvas: Canvas, moon: Bitmap?, branches: Bitmap?, phase: Float,
        sx: Float, sy: Float, ox: Float = 0f, oy: Float = 0f, alpha: Float = 1f
    ) {
        if (alpha <= 0f) return
        val cx = ox + CX * sx; val cy = oy + CY * sy
        val illum = com.nuvio.tv.core.horreur.Moon666.illumination(phase)
        // le halo, plus faible quand la lune décroît
        val k = (alpha * (0.1f + 0.9f * illum)).coerceIn(0f, 1f)
        fun c(f: Float) = android.graphics.Color.argb((255 * k * f).coerceAtMost(255f).toInt(), 165, 95, 80)   // 27/12 : halo plus vif (nouveau décor GPT)
        halo.shader = RadialGradient(
            cx, cy, HALO_R * sx,
            // 29/12 (nuit noire) : halo plus serré, pour que le bord du côté ombre ne se dessine plus dans le noir
            intArrayOf(c(0.9f), c(0.55f), c(0.18f), c(0.05f), c(0f)),
            floatArrayOf(0f, 0.29f, 0.42f, 0.6f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, HALO_R * sx, halo)
        val shadow = moonShadowPath666(Offset(cx, cy), SHADOW_R * sx, phase).asAndroidPath()
        val dst = android.graphics.RectF(cx - TEX_HALF * sx, cy - TEX_HALF * sy, cx + TEX_HALF * sx, cy + TEX_HALF * sy)
        if (moon != null) {
            // côté ombre : le ciel un peu plus noir et un soupçon de lumière cendrée
            canvas.save(); canvas.clipPath(shadow)
            dark.alpha = (255 * 0.94f * alpha).toInt()   // 29/12 : l'ombre se fond dans la nuit noire
            canvas.drawCircle(cx, cy, 48f * sx, dark)
            paint.alpha = (255 * 0.025f * alpha).toInt()
            canvas.drawBitmap(moon, null, dst, paint)
            canvas.restore()
            // côté éclairé : la lune telle quelle
            canvas.save(); canvas.clipPath(shadow, Region.Op.DIFFERENCE)
            paint.alpha = (255 * alpha).toInt()
            canvas.drawBitmap(moon, null, dst, paint)
            canvas.restore()
        }
        // les branches de l'arbre passent devant la lune
        branches?.let {
            paint.alpha = (255 * alpha).toInt()
            canvas.drawBitmap(
                it, null,
                android.graphics.RectF(ox + BRANCHES[0] * sx, oy + BRANCHES[1] * sy, ox + BRANCHES[2] * sx, oy + BRANCHES[3] * sy),
                paint
            )
        }
        paint.alpha = 255
    }
}
