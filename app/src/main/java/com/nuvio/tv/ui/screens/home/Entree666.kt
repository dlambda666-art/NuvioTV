package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.geometry.Rect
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
    // 10/12 (David) : flocons flous de formes différentes, gros flous qui passent devant l'écran
    val flakes = remember { com.nuvio.tv.core.horreur.Tempete666.storm(light, 666L) }
    val flocons666 = ImageBitmap.imageResource(com.nuvio.tv.R.drawable.flocons_666)
    val floconsFront666 = ImageBitmap.imageResource(com.nuvio.tv.R.drawable.flocons_front_666)
    val floconsBlanc666 = ImageBitmap.imageResource(com.nuvio.tv.R.drawable.flocons_blanc_666)
    val floconsFrontBlanc666 = ImageBitmap.imageResource(com.nuvio.tv.R.drawable.flocons_front_blanc_666)
    // 6/12 : nuages qui passent devant la lune, et l'orage (éclairs muets)
    val clouds = remember {
        val rng = java.util.Random(13)
        List(7) { floatArrayOf(rng.nextFloat() * 1.7f, 0.02f + rng.nextFloat() * 0.2f, 0.10f + rng.nextFloat() * 0.12f, 0.6f + rng.nextFloat() * 0.9f) }
    }
    val boltRng = remember { kotlin.random.Random(System.nanoTime()) }
    val storm = remember { longArrayOf(System.currentTimeMillis() + 4_000L, 0L) }   // prochain éclair, début du dernier
    var bolt by remember { mutableStateOf<List<List<Pair<Float, Float>>>>(emptyList()) }
    var figureSpot by remember { mutableStateOf(0) }
    val figures: List<ImageBitmap> = listOf(
        com.nuvio.tv.R.drawable.tueur_666_0, com.nuvio.tv.R.drawable.tueur_666_1,
        com.nuvio.tv.R.drawable.tueur_666_2, com.nuvio.tv.R.drawable.tueur_666_3
    ).map { ImageBitmap.imageResource(it) }
    val sprites: List<ImageBitmap> = listOf(
        com.nuvio.tv.R.drawable.ghost_666_0, com.nuvio.tv.R.drawable.ghost_666_1,
        com.nuvio.tv.R.drawable.ghost_666_2, com.nuvio.tv.R.drawable.ghost_666_3
    ).map { ImageBitmap.imageResource(it) }
    // 8/12 (David) : la plaque biomécanique de Gemini, l'épitaphe est gravée dessus
    val plaque666: ImageBitmap = ImageBitmap.imageResource(com.nuvio.tv.R.drawable.plaque_epitaphe_666)
    val crane666: ImageBitmap = ImageBitmap.imageResource(com.nuvio.tv.R.drawable.crane_trophee_666)
    // 8/12 (David) : à chaque éclair, les câbles du cimetière s'allument en vert (version de Gemini, même cadrage)
    val cables666: ImageBitmap = ImageBitmap.imageResource(com.nuvio.tv.R.drawable.cables_eclair_666)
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
    val moonPhase = remember { com.nuvio.tv.core.horreur.Moon666.phase() }
    // 6/12 : relu à chaque image (change dès qu'on a regardé autre chose)
    val epCache = remember { arrayOfNulls<Any>(2) }
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val illum = com.nuvio.tv.core.horreur.Moon666.illumination(moonPhase)
        // la lune (même éclat que dans le cimetière derrière la pierre) — 5/12 : éclat selon la vraie phase
        val mx = w * (1144f / 1920f); val my = h * (161f / 1072f); val r = w * (50f / 1920f)
        drawCircle(
            Brush.radialGradient(0f to Color(0x78FF6E50), 0.82f to Color(0x64F02819), 1f to Color.Transparent,
                center = Offset(mx, my), radius = r * 1.1f),
            radius = r * 1.1f, center = Offset(mx, my), alpha = alpha * (0.15f + 0.85f * illum), blendMode = BlendMode.Plus
        )
        drawCircle(
            Brush.radialGradient(0.3f to Color(0xA0FF3C28), 0.6f to Color(0x3CD21414), 1f to Color.Transparent,
                center = Offset(mx, my), radius = r * 3.6f),
            radius = r * 3.6f, center = Offset(mx, my), alpha = alpha * (0.1f + 0.9f * illum), blendMode = BlendMode.Plus
        )
        // 5/12 : la partie de la lune dans l'ombre, selon la vraie phase du jour
        drawMoonPhase666(Offset(w * (1145f / 1920f), h * (162f / 1072f)), w * (50f / 1920f), moonPhase, alpha)
        // 6/12 : l'orage — un éclair toutes les 7 à 15 s (deux coups), sans son
        val nowMs = System.currentTimeMillis()
        if (alpha >= 0.99f && nowMs >= storm[0]) {
            storm[1] = nowMs; storm[0] = nowMs + com.nuvio.tv.core.horreur.Tempete666.nextBoltDelayMs(boltRng)
            bolt = com.nuvio.tv.core.horreur.Tempete666.bolt(boltRng)
            figureSpot = boltRng.nextInt(com.nuvio.tv.core.horreur.Tempete666.FIGURE_SPOTS.size)
        }
        val flash = if (storm[1] > 0) com.nuvio.tv.core.horreur.Tempete666.flash(nowMs - storm[1]) else 0f
        // 6/12 (David : « les nuages trop pâles, on dirait qu'ils n'existent pas ») : vraies masses sombres,
        // bord éclairé de rouge par la lune, qui passent devant elle ; l'éclair les illumine
        for (c in clouds) {
            val cx = com.nuvio.tv.core.horreur.Tempete666.cloudX(c, t) * w
            val cy = c[1] * h; val cr = c[2] * w
            for (k in 0 until 4) {
                val px = cx + (k - 1.5f) * cr * 0.55f
                val py = cy + kotlin.math.sin(k * 1.7f + c[0] * 9f) * cr * 0.12f
                val pr = cr * (0.55f + 0.18f * ((k * 37) % 5) / 4f)
                drawCircle(
                    Brush.radialGradient(0f to Color(0xC04A4C52), 0.6f to Color(0x8C383A40), 1f to Color.Transparent,
                        center = Offset(px, py), radius = pr),
                    radius = pr, center = Offset(px, py), alpha = alpha * 0.85f
                )
                // 6/12 (David : « des nuages normaux, pas rouges ») : juste l'éclat de l'éclair
                // 6/12 (2) (David : « des ronds en haut de l'écran à chaque éclair ») : l'éclat de l'éclair sur le nuage
                // est maintenant un dégradé doux (avant : un disque plein, on voyait les ronds)
                if (flash > 0f) drawCircle(
                    Brush.radialGradient(0f to Color(0x60C8D2FF), 1f to Color.Transparent, center = Offset(px, py), radius = pr),
                    radius = pr, center = Offset(px, py), alpha = alpha * flash, blendMode = BlendMode.Plus
                )
            }
        }
        if (flash > 0f && bolt.isNotEmpty()) {
            for ((i, seg) in bolt.withIndex()) {
                val p = Path().apply {
                    seg.forEachIndexed { j, (bx, by) -> if (j == 0) moveTo(bx * w, by * h) else lineTo(bx * w, by * h) }
                }
                val main = i == 0
                drawPath(p, Color(0xFF8CA0FF), alpha = alpha * 0.30f * flash, style = androidx.compose.ui.graphics.drawscope.Stroke(width = if (main) 26f else 14f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round), blendMode = BlendMode.Plus)
                drawPath(p, Color(0xFFDCE4FF), alpha = alpha * 0.7f * flash, style = androidx.compose.ui.graphics.drawscope.Stroke(width = if (main) 9f else 5f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round), blendMode = BlendMode.Plus)
                drawPath(p, Color.White, alpha = alpha * flash, style = androidx.compose.ui.graphics.drawscope.Stroke(width = if (main) 3.5f else 2f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
        }
        // 5/12 : le brouillard au ras du sol, qui rampe lentement entre les tombes
        drawFog666(t, alpha)
        // 5/12 : l'épitaphe — le dernier film fini, gravé sur la grande tombe de droite
        val epCur = com.nuvio.tv.core.horreur.Epitaphe666.current
        if (epCur != epCache[0]) { epCache[0] = epCur; epCache[1] = com.nuvio.tv.core.horreur.Epitaphe666.lines(epCur) }
        @Suppress("UNCHECKED_CAST") (epCache[1] as? List<String>)?.let { drawEpitaph666(it, alpha, plaque666, crane666, t) }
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
        // 6/12 (David) : presque une tempête, dans tous les sens
        val k666 = w / 1920f
        val T = com.nuvio.tv.core.horreur.Tempete666
        for (f in flakes) {
            val (fx, fy) = T.flakeStorm(f, t)
            val front = T.isFront(f)
            val cell = if (front) T.FRONT_CELL else T.ATLAS_CELL
            val idx = T.stormShape(f)
            val src = if (front) androidx.compose.ui.unit.IntOffset(idx * cell, 0)
                else androidx.compose.ui.unit.IntOffset((idx % T.ATLAS_COLS) * cell, (idx / T.ATLAS_COLS) * cell)
            val px = T.stormCellPx(f) * k666
            val x = fx * w; val y = fy * h
            val ang = T.stormAngle(f, t)
            val draw: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit = {
                drawImage(
                    if (T.isWhite(f)) { if (front) floconsFrontBlanc666 else floconsBlanc666 } else if (front) floconsFront666 else flocons666,
                    srcOffset = src, srcSize = androidx.compose.ui.unit.IntSize(cell, cell),
                    dstOffset = androidx.compose.ui.unit.IntOffset((x - px / 2).toInt(), (y - px / 2).toInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(px.toInt().coerceAtLeast(1), px.toInt().coerceAtLeast(1)),
                    alpha = T.stormAlpha(f) * alpha
                )
            }
            if (ang == 0f) draw() else rotate(ang, Offset(x, y)) { draw() }
        }
        // l'éclair blanchit tout le cimetière un instant
        if (flash > 0f) drawRect(Color(0xFFE6ECFF), alpha = alpha * 0.42f * flash, blendMode = BlendMode.Plus)
        // 8/12 : les câbles s'allument en vert fluo à l'éclair et restent allumés un instant (par-dessus le flash)
        val cg666 = if (storm[1] > 0) com.nuvio.tv.core.horreur.Tempete666.cableGlow(nowMs - storm[1]) else 0f
        if (cg666 > 0f) drawImage(
            cables666, dstSize = androidx.compose.ui.unit.IntSize(w.toInt(), h.toInt()),
            alpha = alpha * cg666, blendMode = BlendMode.Plus
        )
        // 6/12 (David) : à chaque éclair, une silhouette encapuchonnée debout entre les tombes, puis plus rien
        if (flash > 0f) for ((spotIndex, spot) in com.nuvio.tv.core.horreur.Tempete666.FIGURE_SPOTS.withIndex()) {
            val (fx, fy, fh) = spot
            val bmp = figures[spotIndex]
            val fhPx = fh * h; val fwPx = fhPx * bmp.width / bmp.height
            drawImage(
                bmp, srcOffset = IntOffset.Zero, srcSize = IntSize(bmp.width, bmp.height),
                dstOffset = IntOffset((fx * w - fwPx / 2).toInt(), (fy * h - fhPx).toInt()),
                dstSize = IntSize(fwPx.toInt(), fhPx.toInt()),
                alpha = alpha * (flash * 1.3f).coerceAtMost(1f)
            )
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
                        alpha = a   // 8/12 : spectres biomécaniques détourés → dessin normal
                    )
                }
            }
        }
    }
}

/**
 * 5/12 : l'ombre de la lune pour une phase donnée (hémisphère nord : la lune croissante est éclairée à
 * droite). Une ombre presque noire, un peu rougeâtre, qui laisse deviner le disque (lumière cendrée).
 */
fun DrawScope.drawMoonPhase666(c: Offset, r: Float, phase: Float, alpha: Float = 1f) {
    drawPath(moonShadowPath666(c, r, phase), Color(0xFF140A0C), alpha = 0.86f * alpha)
}

/**
 * Le contour de la partie dans l'ombre (aussi utilisé par l'écran de veille).
 * 6/12 (David : « c'est normal, la lune ? » — une demi-lune noire au lieu du fin croissant du jour) : les
 * opérations sur les formes (différence d'ovales) donnaient une moitié pleine sur la Shield. On trace
 * maintenant l'ombre directement : un demi-cercle côté ombre + la courbe du terminateur (demi-ellipse).
 */
fun moonShadowPath666(c: Offset, r: Float, phase: Float): Path {
    val k = kotlin.math.cos(2 * Math.PI * phase).toFloat()          // > 0 : croissant ; < 0 : gibbeuse
    val rx = r * kotlin.math.abs(k)
    val waxing = phase < 0.5f                                         // croissante : éclairée à droite
    val circle = Rect(c, r)
    val ellipse = Rect(c.x - rx, c.y - r, c.x + rx, c.y + r)
    val crescent = k > 0f
    return Path().apply {
        moveTo(c.x, c.y - r)
        // demi-cercle côté ombre : à droite si décroissante, à gauche si croissante
        arcTo(circle, -90f, if (waxing) -180f else 180f, false)
        // retour par le terminateur : il mord sur le côté éclairé (croissant) ou sur le côté ombre (gibbeuse)
        val throughLeft = if (waxing) !crescent else crescent
        arcTo(ellipse, 90f, if (throughLeft) 180f else -180f, false)
        close()
    }
}

/** 5/12 : nappes de brouillard qui glissent lentement au ras du sol. (5/12, 2 : David ne le voyait pas → plus
 *  épais, plus large, gris pâle bien visible sur la neige rouge.) */
private fun DrawScope.drawFog666(t: Float, alpha: Float) {
    val w = size.width; val h = size.height
    for (i in 0 until 8) {
        val speed = 0.008f + i * 0.003f
        val x = (((i * 0.17f + t * speed) % 1.4f) - 0.2f) * w
        val y = h * (0.62f + (i % 4) * 0.08f) + kotlin.math.sin(t * 0.21f + i) * h * 0.012f
        val rw = w * (0.30f + (i % 2) * 0.10f)
        val a = (0.34f + (i % 3) * 0.06f) * alpha
        translate(x, y) {
            scale(1f, 0.28f, pivot = Offset.Zero) {
                drawCircle(
                    Brush.radialGradient(0f to Color(0xFFD8DCE4).copy(alpha = a), 0.6f to Color(0xFFD8DCE4).copy(alpha = a * 0.5f), 1f to Color.Transparent,
                        center = Offset.Zero, radius = rw),
                    radius = rw, center = Offset.Zero
                )
            }
        }
    }
}

/** 5/12 : texte gravé (creux sombre + arête claire) sur la grande tombe de droite. */
private fun DrawScope.drawEpitaph666(lines: List<String>, alpha: Float, plaque: ImageBitmap, crane: ImageBitmap? = null, t: Float = 0f) {
    val w = size.width; val h = size.height
    val cx = w * (1775f / 1920f)
    var y = h * (700f / 1072f)
    val maxW = w * (160f / 1920f)
    val base = w / 1920f
    val dark = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = android.graphics.Paint.Align.CENTER
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
        color = android.graphics.Color.argb((245 * alpha).toInt(), 14, 14, 18)
    }
    // 8/12 (David, cimetière biomécanique) : la tombe est sculptée (colonne, côtes) → l'épitaphe est gravée sur
    // une plaque de métal rivetée posée sur la tombe : texte os clair, creux sombre
    dark.color = android.graphics.Color.argb((235 * alpha).toInt(), 8, 8, 10)
    val light = android.graphics.Paint(dark).apply { color = android.graphics.Color.argb((245 * alpha).toInt(), 222, 214, 196) }
    val rows = mutableListOf<Pair<String, Float>>()
    lines.forEachIndexed { i, raw ->
        // 6/12 (David : « je ne vois pas l'épitaphe ») : plus grand et plus contrasté
        val size = base * when (i) { 0 -> 34f; else -> if (raw.startsWith("†")) 17f else 25f }
        dark.textSize = size
        val parts = if (i == 1) wrap(raw, dark, maxW).take(3) else listOf(ellipsize(raw, dark, maxW))
        parts.forEach { rows += it to size }
        if (i == 0) rows += "" to size * 0.2f / 1.25f
    }
    val total = rows.sumOf { (it.second * 1.25f).toDouble() }.toFloat()
    val top = y - (rows.firstOrNull()?.second ?: 0f) * 1.05f
    // la plaque (proportions gardées) : la zone lisse du centre fait ~66 % de la largeur et ~70 % de la hauteur
    val ratio = plaque.height.toFloat() / plaque.width
    val pw = maxOf(maxW / 0.58f, total / 0.64f / ratio)
    val ph = pw * ratio
    val pTop = top + total / 2 - ph / 2
    drawImage(
        plaque, dstOffset = androidx.compose.ui.unit.IntOffset((cx - pw / 2).toInt(), pTop.toInt()),
        dstSize = androidx.compose.ui.unit.IntSize(pw.toInt(), ph.toInt()), alpha = alpha
    )
    // 11/12 (David, idée Predator) : le crâne trophée (sa plaque Gemini) accroché au sommet de la tombe du dernier film vu
    if (crane != null) {
        val sw = pw * 0.42f
        val sh = sw * crane.height / crane.width
        drawImage(
            crane, dstOffset = androidx.compose.ui.unit.IntOffset((cx - sw / 2).toInt(), (pTop - sh + ph * 0.12f).toInt()),
            dstSize = androidx.compose.ui.unit.IntSize(sw.toInt(), sh.toInt()), alpha = alpha
        )
        // 11/12 (David) : le viseur du Predator (trois points laser) se cale sur le front du crâne, puis fumée
        com.nuvio.tv.core.horreur.Horreur666.trophyLaser((t * 1000f).toLong())?.let { p ->
            drawPredatorLaser666(Offset(cx, pTop - sh + ph * 0.12f + sh * 0.34f), sw * 0.075f, p, t, alpha * (if (alpha >= 0.99f) 1f else 0f))
        }
    }
    for ((p, size) in rows) {
        if (p.isNotEmpty()) {
            dark.textSize = size; light.textSize = size
            drawContext.canvas.nativeCanvas.drawText(p, cx + base * 1.2f, y + base * 1.2f, dark)
            drawContext.canvas.nativeCanvas.drawText(p, cx, y, light)
        }
        y += size * 1.25f
    }
}

private fun ellipsize(s: String, p: android.graphics.Paint, maxW: Float): String {
    if (p.measureText(s) <= maxW) return s
    var e = s
    while (e.length > 1 && p.measureText("$e…") > maxW) e = e.dropLast(1)
    return "$e…"
}

private fun wrap(s: String, p: android.graphics.Paint, maxW: Float): List<String> {
    val out = mutableListOf<String>(); var line = ""
    for (word in s.split(' ')) {
        val tryLine = if (line.isEmpty()) word else "$line $word"
        if (p.measureText(tryLine) <= maxW) line = tryLine else { if (line.isNotEmpty()) out += line; line = word }
    }
    if (line.isNotEmpty()) out += line
    return out.mapIndexed { i, l -> if (i == 2 && out.size > 3) ellipsize("$l…", p, maxW) else ellipsize(l, p, maxW) }
}

/** Pour les autres écrans (cimetière derrière la pierre) : l'ombre de la lune selon la vraie phase. */
object MoonPhaseDraw666 {
    fun DrawScope.draw(c: Offset, r: Float, phase: Float) = drawMoonPhase666(c, r, phase)
}

/**
 * 11/12 (David : « ravoir mon laser à trois points avec la fumée qui s'en suit ») : repris de l'ancienne scène
 * Predator / Frank (25/11) : trois points arrivent des coins et se calent en triangle (1,5 s), à 5 s le laser
 * chauffe : lueur orange et fumée qui monte. Ne dessine rien hors de ses 10 s toutes les 30 s.
 */
private fun DrawScope.drawPredatorLaser666(c: Offset, spacing: Float, p: Float, tSec: Float, alpha: Float) {
    if (alpha <= 0.01f) return
    val t = tSec.toDouble()
    val spread = com.nuvio.tv.core.horreur.Horreur666.laserSpread(p)
    val smoke = com.nuvio.tv.core.horreur.Horreur666.laserSmoke(p)
    val fade = minOf(1f, (1f - p) * 20f) * alpha
    val u1 = size.width / 1920f
    if (smoke > 0f) {
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0xFFFF6A1A).copy(alpha = 0.35f * smoke * fade), Color.Transparent), center = c, radius = 30f * u1),
            radius = 30f * u1, center = c
        )
        // 11/12 (David : « accentue bien la fumée qui monte ») : colonne plus épaisse, plus haute, plus dense, avec
        // un bord gris pour qu'elle se détache aussi sur le ciel pâle du cimetière
        for (k in 0 until 18) {
            val u = ((t * 0.26 + k / 18.0) % 1.0).toFloat()
            val r = (14f + 85f * u) * u1
            val sc = Offset(
                c.x + ((k % 3) - 1) * 7f * u1 + 40f * u1 * kotlin.math.sin(t * 1.1 + k * 1.7).toFloat() * u,
                c.y - 8f * u1 - 360f * u1 * u
            )
            val a = smoke * fade * (if (u < 0.1f) u / 0.1f else 1f - (u - 0.1f) / 0.9f)
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0xFFF2EEE8).copy(alpha = a), Color(0xFF8E8983).copy(alpha = a * 0.6f), Color.Transparent), center = sc, radius = r),
                radius = r, center = sc
            )
        }
    }
    val red = Color(0xFFFF2D23)
    val dark = Color(0xFF140000)
    listOf(-90.0, 30.0, 150.0).forEachIndexed { i, deg ->
        val a = Math.toRadians(deg).toFloat()
        val from = Math.toRadians(deg + 40.0 * spread).toFloat()
        val far = 520f * u1 * spread
        val jitter = (0.5f + 1.4f * spread) * u1 * kotlin.math.sin(t * 23.0 + i * 2.1).toFloat()
        val pt = Offset(
            c.x + spacing * kotlin.math.cos(a) + far * kotlin.math.cos(from) + jitter,
            c.y + spacing * kotlin.math.sin(a) + far * kotlin.math.sin(from) - jitter
        )
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFFFF281E).copy(alpha = 0.85f * fade), Color(0xFFFF1414).copy(alpha = 0.4f * fade), Color.Transparent),
                center = pt, radius = 14f * u1
            ),
            radius = 14f * u1, center = pt
        )
        val g = 10f * u1 * (0.88f + 0.12f * kotlin.math.sin(t * 9.0 + i).toFloat())
        val hO = Offset(g, 0f); val vO = Offset(0f, g * 0.7f)
        drawLine(dark.copy(alpha = 0.55f * fade), pt - hO, pt + hO, strokeWidth = 4f * u1)
        drawLine(dark.copy(alpha = 0.55f * fade), pt - vO, pt + vO, strokeWidth = 4f * u1)
        drawLine(red.copy(alpha = fade), pt - hO, pt + hO, strokeWidth = 2f * u1)
        drawLine(red.copy(alpha = fade), pt - vO, pt + vO, strokeWidth = 2f * u1)
        drawCircle(dark.copy(alpha = 0.6f * fade), radius = 4f * u1, center = pt)
        drawCircle(Color(0xFFFFF4F0).copy(alpha = fade), radius = 2.6f * u1, center = pt)
    }
}
