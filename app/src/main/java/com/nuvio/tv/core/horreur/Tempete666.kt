package com.nuvio.tv.core.horreur

import kotlin.math.cos
import kotlin.math.sin

/**
 * 6/12 (David : « la neige rouge qui tombe, j'en veux plus, presque une tempête, dans tous les sens ; les nuages
 * trop pâles, on dirait qu'ils n'existent pas ; on accentue les éclairs ; tout ça sans son ») : le temps qu'il
 * fait sur le cimetière, commun à l'entrée et à l'écran de veille. Règles pures (testées), le dessin est ailleurs.
 */
object Tempete666 {
    /** Nombre de flocons : tempête (la Shield du haut, plus juste, en a moins). */
    fun flakeCount(light: Boolean) = if (light) 260 else 460   // 8/12 : la neige dense de la vidéo de David

    /**
     * Position (fractions de l'écran, 0..1) d'un flocon [x0, y0, vitesse 0.4..1, phase 0..2π] au temps t (s).
     * Il tombe vite, le vent forcit et tourne par rafales (gauche, droite), et chaque flocon tourbillonne
     * (de petites boucles, parfois il remonte un instant) : la neige va dans tous les sens.
     */
    fun flake(f: FloatArray, t: Float): Pair<Float, Float> {
        val sp = f[2]; val ph = f[3]
        val gust = Horreur666.windDrift(t * 1.7f + ph * 0.25f) * 2.4f * sp
        val swirlX = sin(t * (1.6f + sp) + ph) * 0.045f
        val swirlY = cos(t * (1.9f + sp * 0.7f) + ph * 1.3f) * 0.05f
        val x = ((f[0] + gust + swirlX) % 1f + 1f) % 1f
        val y = ((f[1] + t * (0.17f + 0.13f * sp) + swirlY) % 1.08f + 1.08f) % 1.08f - 0.04f
        return x to y
    }

    /**
     * 8/12 (David : « la neige de la vidéo de Gemini, les petits en arrière-plan ») : flocons doux, petits et pâles
     * au loin, plus nets devant, avec une courte traînée dans le sens du vent. Rayon (px à 1920 de large).
     */
    fun softRadius(sp: Float) = 2.8f + 5.6f * sp
    /** Longueur de la traînée, en rayons. */
    fun trail(sp: Float) = 1.6f + 1.4f * sp
    /** Rouge sang du flocon (0xRRGGBB) : du cramoisi au rouge rosé selon la phase. */
    fun snowRgb(ph: Float): Int { val p = (ph / 6.28f).coerceIn(0f, 1f); return (255 shl 16) or ((50 + 40 * p).toInt() shl 8) or (60 + 40 * p).toInt() }
    /** Opacité (0..255). */
    fun snowAlpha(sp: Float) = (120 + 135 * sp).toInt().coerceAtMost(255)

    /**
     * 8/12 (David : « un mélange de gros et de petits, les flocons vont dans tous les sens, gauche droite en même
     * temps, une joyeuse tempête ») : chaque flocon a son propre vent (gauche, droite ou presque rien) et
     * tourbillonne fort. Position (fractions de l'écran).
     */
    fun flakeChaos(f: FloatArray, t: Float): Pair<Float, Float> {
        val sp = f[2]; val ph = f[3]
        val d = sin(ph * 3.7f)
        val g = (Horreur666.windDrift(t * 1.7f + ph * 0.25f) * 1.2f * d + t * 0.05f * d) * sp
        val sx = sin(t * (2.2f + sp) + ph) * 0.07f
        val sy = cos(t * (2.6f + sp * 0.7f) + ph * 1.3f) * 0.07f
        val x = ((f[0] + g + sx) % 1f + 1f) % 1f
        val y = ((f[1] + t * (0.13f + 0.12f * sp) + sy) % 1.08f + 1.08f) % 1.08f - 0.04f
        return x to y
    }
    /** Rayon (px à 1920 de large) : autant de petits grains que de gros flocons flous. */
    fun chaosRadius(sp: Float): Float { val q = ((sp - 0.4f) / 0.6f).coerceIn(0f, 1f); return 3.4f + 12f * q * q }
    /** Un « gros » flocon (proche) : dessiné flou, avec un halo. */
    fun isBigFlake(sp: Float) = chaosRadius(sp) >= 7.2f
    /** Rouge sang (0xRRGGBB) selon la phase. */
    fun bloodRgb(ph: Float): Int { val p = (ph / 6.28f).coerceIn(0f, 1f); return ((200 + 40 * p).toInt() shl 16) or ((18 + 20 * p).toInt() shl 8) or (30 + 20 * p).toInt() }

    /** Taille d'un flocon (px à 1920 de large) : de fins grains aux gros paquets. */
    fun flakeRadius(sp: Float) = 1.6f + 4.2f * sp

    /**
     * Nuages : 7 masses sombres éclairées par la lune rouge, qui filent en haut du ciel et passent devant la lune.
     * [x0, hauteur, taille, vitesse] → centre x (fraction, peut sortir de l'écran pour entrer/sortir en douceur).
     */
    fun cloudX(c: FloatArray, t: Float): Float = ((c[0] + t * 0.018f * c[3]) % 1.7f) - 0.35f

    /**
     * Éclairs : un toutes les 7 à 15 s, avec deux coups (le second plus faible) comme un vrai orage.
     * Intensité 0..1 du flash, [since] = ms depuis le début de l'éclair.
     */
    /** 8/12 (David : « les tuyaux ne s'éclairent pas assez ») : les câbles restent allumés ~2,6 s après l'éclair. */
    fun cableGlow(since: Long): Float = when {
        since < 0 -> 0f
        since < 120 -> 1f
        since < 2600 -> Math.pow(1.0 - (since - 120) / 2480.0, 1.3).toFloat()
        else -> 0f
    }

    fun flash(since: Long): Float = when {
        since < 0 -> 0f
        since < 90 -> 1f
        since < 160 -> 0.25f
        since < 260 -> 0.75f
        since < 900 -> 0.75f * (1f - (since - 260) / 640f)
        else -> 0f
    }

    /**
     * 6/12 (David : « la silhouette, à chaque coup d'éclair » + ses silhouettes encapuchonnées faites avec Gemini) :
     * à chaque éclair, UNE des quatre silhouettes apparaît à sa place entre les tombes, le temps du flash.
     * (x du pied, y du pied, hauteur) en fractions de l'écran ; l'index = l'image tueur_666_N.
     */
    // 6/12 (2) : les quatre tueurs de David (Gemini, ses créatures à lui), TOUS ensemble à chaque éclair,
    // éloignés les uns des autres dans le fond : le sac, la capuche aux cisailles, le crâne de cerf, la poupée.
    val FIGURE_SPOTS = listOf(
        Triple(0.215f, 0.66f, 0.27f), Triple(0.37f, 0.65f, 0.27f), Triple(0.575f, 0.575f, 0.17f), Triple(0.74f, 0.60f, 0.15f)
    )

    fun nextBoltDelayMs(r: kotlin.random.Random) = 7_000L + r.nextLong(8_000L)

    /** Zébrure ramifiée (points en fractions d'écran) : un tronc qui descend jusqu'aux arbres, et 2-3 branches. */
    fun bolt(r: kotlin.random.Random): List<List<Pair<Float, Float>>> {
        val trunk = mutableListOf<Pair<Float, Float>>()
        var x = 0.08f + r.nextFloat() * 0.84f; var y = 0f
        trunk += x to y
        while (y < 0.5f) {
            x += (r.nextFloat() - 0.5f) * 0.05f
            y += 0.025f + r.nextFloat() * 0.04f
            trunk += x to y
        }
        val all = mutableListOf<List<Pair<Float, Float>>>(trunk)
        repeat(2 + r.nextInt(2)) {
            val from = trunk[1 + r.nextInt((trunk.size - 2).coerceAtLeast(1))]
            val dir = if (r.nextBoolean()) 1f else -1f
            val b = mutableListOf(from)
            var bx = from.first; var by = from.second
            repeat(3 + r.nextInt(3)) {
                bx += dir * (0.01f + r.nextFloat() * 0.03f); by += 0.02f + r.nextFloat() * 0.03f
                b += bx to by
            }
            all += b
        }
        return all
    }
}
