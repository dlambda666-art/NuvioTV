package com.nuvio.tv.core.horreur

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/**
 * 18/12 (David : « les animations me manquent… la poussière / neige grise qui tombe, vraiment à la Silent Hill ») :
 * cendre grise sur le cimetière. Les vitesses de la tempête d'avant (lents, normaux, rapides qui filent, chacun son
 * vent), les formes aléatoires du 10/12 (atlas poussiere_666 : 8 × 4 cases de 64 px, gris cendre clair cerné d'un
 * léger halo sombre), mais une seule petite / moyenne taille (plus aucun gros flocon) ; la profondeur (avant /
 * arrière) par la taille, la pâleur et la vitesse. Règles pures (testées), le dessin est dans Cendres666Layer.
 */
object Cendres666 {
    const val ATLAS_COLS = 8
    const val ATLAS_CELLS = 32
    const val ATLAS_CELL = 64
    /** Rayon de la forme dans sa case (px de l'atlas). */
    private const val CELL_R = 11f

    /** Nombre de grains : la Shield du haut (tube, mode léger) en a moitié moins. */
    fun count(light: Boolean) = if (light) 200 else 400

    /** Un grain : x0, y0, profondeur q (0 au loin → 1 tout près), phase, vitesse propre. */
    fun newGrain(rng: java.util.Random): FloatArray {
        val q = Math.pow(rng.nextFloat().toDouble(), 1.4).toFloat()   // plus de grains au loin
        val r = rng.nextFloat()
        val vmul = if (r < 0.25f) 0.45f + 0.3f * rng.nextFloat()
            else if (r < 0.8f) 0.8f + 0.6f * rng.nextFloat() else 2.0f + 1.4f * rng.nextFloat()   // les rapides filent
        return floatArrayOf(rng.nextFloat(), rng.nextFloat(), q, rng.nextFloat() * 6.2832f, vmul)
    }

    /** Toute la cendre, du fond vers l'avant. */
    fun grains(light: Boolean, seed: Long = 666L): List<FloatArray> {
        val rng = java.util.Random(seed)
        return List(count(light)) { newGrain(rng) }.sortedBy { it[2] }
    }

    private fun frac(v: Float) = v - floor(v)

    /** Position (fractions de l'écran) au temps t (s) : chacun sa direction, tourbillons, rafales ; tout descend. */
    fun pos(f: FloatArray, t: Float): Pair<Float, Float> {
        val q = f[2]; val ph = f[3]
        val sp = 0.4f + 0.6f * q
        val dir = frac(ph * 7.13f) * 6.2832f
        val dx = cos(dir); val dy = sin(dir) * 0.6f + 0.5f
        val k = 0.32f * (0.35f + 0.65f * min(sp, 1f)) * f[4]   // loin = lent (parallaxe) × vitesse propre
        val gust = 0.5f * k * sin(ph * 3.7f) * (-cos(t * 0.9f + ph * 0.3f) / 0.9f) * 1.4f
        val sw = 0.4f + 0.6f * sp
        val x = f[0] + k * 0.6f * dx * t + sw * (0.06f * sin(t * 1.3f + ph) + 0.035f * sin(t * 0.7f + 2 * ph)) + gust
        val y = f[1] + k * (0.6f * dy + 0.35f) * t + sw * (0.05f * cos(t * 1.1f + ph) + 0.03f * cos(t * 0.9f + ph * 1.7f))
        return frac(x) to (frac((y + 0.03f) / 1.06f) * 1.06f - 0.03f)
    }

    /** Rayon de la forme (px pour un écran de 1920 de large) : 3 → 7,5, petite à moyenne. */
    fun radius(f: FloatArray): Float = 3f + 4.5f * f[2]
    /** Opacité : le lointain plus pâle. */
    fun alpha(f: FloatArray): Float = 0.5f + 0.45f * f[2]
    /** Case de l'atlas (forme tirée au hasard). */
    fun shape(f: FloatArray): Int = (frac(f[3] * 13.37f) * ATLAS_CELLS).toInt().coerceIn(0, ATLAS_CELLS - 1)
    /** Il tourne sur lui-même (degrés) ; les tout petits ne tournent pas (invisible, et plus léger). */
    fun angle(f: FloatArray, t: Float): Float = if (radius(f) < 5f) 0f else (f[3] * 57f + t * 60f * sin(f[3] * 5.1f)) % 360f
    /** Taille de la case à l'écran (px à 1920). */
    fun cellPx(f: FloatArray): Float = ATLAS_CELL * radius(f) / CELL_R
}
