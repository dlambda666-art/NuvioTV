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
    fun flakeCount(light: Boolean) = if (light) 280 else 560   // 10/12 : plus de petits au loin (profondeur)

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

    // ---------- 10/12 (David, photo de neige « bokeh ») : flocons flous de formes différentes ----------
    // Atlas flocons_666 : 8 × 4 cases de 64 px (ronds, ovales, carrés, triangles, polygones, étoile, paquets),
    // flous, cœur plus clair. flocons_front_666 : 4 cases de 128 px très floues (les gros qui passent devant l'écran).
    const val ATLAS_COLS = 8
    const val ATLAS_CELLS = 32
    const val ATLAS_CELL = 64
    const val FRONT_CELLS = 4
    const val FRONT_CELL = 128
    /** Rayon de la forme dans sa case (px de l'atlas). */
    private const val CELL_R = 11f
    private const val FRONT_R = 22f

    fun frontCount(light: Boolean) = if (light) 5 else 9
    /** Un flocon : x0, y0, vitesse (0,4–1 ; 1,6–2,6 = gros flou devant l'écran), phase. */
    /**
     * 10/12 (David : « des flocons en arrière-plan puis de plus en plus proches, à tous les niveaux ; des rapides,
     * des lents, mélange les vitesses, c'est ça l'effet tempête ») : f[2] = profondeur (0,4 au loin → 1 tout près ;
     * 1,6–2,6 = gros flou devant l'écran), f[4] = vitesse propre (0,45–2,6), indépendante de la taille.
     */
    fun newFlake(rng: java.util.Random, front: Boolean): FloatArray {
        val depth = if (front) 1.6f + rng.nextFloat() else if (rng.nextFloat() < 0.6f) 0.4f + 0.6f * rng.nextFloat() else 0.4f + 0.3f * rng.nextFloat()   // + une couche lointaine
        val r = rng.nextFloat()
        val vmul = if (front) 1.8f + 1.4f * rng.nextFloat() else if (r < 0.25f) 0.45f + 0.3f * rng.nextFloat()
            else if (r < 0.8f) 0.8f + 0.6f * rng.nextFloat() else 2.0f + 1.4f * rng.nextFloat()   // 10/12 : les rapides filent
        return floatArrayOf(rng.nextFloat(), rng.nextFloat(), depth, rng.nextFloat() * 6.28f, vmul)
    }
    /** La neige complète, triée : les petits au fond, les gros flous devant en dernier. */
    fun storm(light: Boolean, seed: Long): List<FloatArray> {
        val rng = java.util.Random(seed)
        return (List(flakeCount(light)) { newFlake(rng, false) } + List(frontCount(light)) { newFlake(rng, true) })
            .sortedBy { it[2] }
    }
    fun isFront(f: FloatArray) = f[2] > 1.2f
    /** 10/12 (la belle-fille de David : « mélanger des blancs ») : environ 1 flocon sur 3 est blanc. */
    fun isWhite(f: FloatArray) = frac(f[3] * 17.31f) < 0.3f
    private fun frac(v: Float) = v - kotlin.math.floor(v)

    /**
     * Règle pure (testée) : position (fractions de l'écran). Chacun sa direction (même vers le haut un instant),
     * des tourbillons et des rafales qui changent de sens ; en moyenne tout descend.
     */
    fun flakeStorm(f: FloatArray, t: Float): Pair<Float, Float> {
        val sp = f[2]; val ph = f[3]
        val dir = frac(ph * 7.13f) * 6.2832f
        val dx = cos(dir); val dy = sin(dir) * 0.6f + 0.5f
        val k = 0.32f * (0.35f + 0.65f * kotlin.math.min(sp, 1.6f)) * (if (f.size > 4) f[4] else 1f)   // loin = lent (parallaxe) × vitesse propre
        val gust = 0.5f * k * sin(ph * 3.7f) * (-cos(t * 0.9f + ph * 0.3f) / 0.9f) * 1.4f
        val sw = 0.4f + 0.6f * kotlin.math.min(sp, 1.6f)   // les tourbillons du lointain paraissent plus petits
        val x = f[0] + k * 0.6f * dx * t + sw * (0.06f * sin(t * 1.3f + ph) + 0.035f * sin(t * 0.7f + 2 * ph)) + gust
        val y = f[1] + k * (0.6f * dy + 0.35f) * t + sw * (0.05f * cos(t * 1.1f + ph) + 0.03f * cos(t * 0.9f + ph * 1.7f))
        return (frac(x)) to (frac((y + 0.06f) / 1.12f) * 1.12f - 0.06f)
    }
    /** Rayon de la forme (px pour un écran de 1920 de large). */
    fun stormRadius(f: FloatArray): Float =
        if (isFront(f)) 44f + 52f * frac(f[3] * 3.3f)
        else { val q = (f[2] - 0.4f) / 0.6f; 2.4f + 18f * Math.pow(q.coerceIn(0f, 1f).toDouble(), 2.6).toFloat() }
    fun stormAlpha(f: FloatArray): Float {
        val a = if (isFront(f)) 0.35f + 0.2f * frac(f[3] * 5.1f)
            else { val q = (f[2] - 0.4f) / 0.6f; 0.42f + 0.48f * q }   // 10/12 : le lointain plus pâle (brume), le proche plus franc
        // 11/12 (David : « quelques flocons sur la gauche tirent encore sur le rose ») : un rouge trop transparent
        // sur la brume claire du fond devient rose → les flocons rouges restent assez opaques pour rester sang.
        return if (isWhite(f)) a else a.coerceAtLeast(if (isFront(f)) 0.5f else 0.66f)
    }
    /** Case de l'atlas. */
    fun stormShape(f: FloatArray): Int = if (isFront(f)) (frac(f[3] * 11.7f) * FRONT_CELLS).toInt().coerceIn(0, FRONT_CELLS - 1)
        else (frac(f[3] * 13.37f) * ATLAS_CELLS).toInt().coerceIn(0, ATLAS_CELLS - 1)
    /** Il tourne sur lui-même (degrés) ; les tout petits ne tournent pas (invisible, et plus léger). */
    fun stormAngle(f: FloatArray, t: Float): Float = if (stormRadius(f) < 5f) 0f else (f[3] * 57f + t * 60f * sin(f[3] * 5.1f)) % 360f
    /** Taille de la case à l'écran (px à 1920) : la forme fait stormRadius. */
    fun stormCellPx(f: FloatArray): Float = if (isFront(f)) FRONT_CELL * stormRadius(f) / FRONT_R else ATLAS_CELL * stormRadius(f) / CELL_R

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
