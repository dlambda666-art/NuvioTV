package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.imageResource

/**
 * L'entrée de Frank, par-dessus le fond du cimetière.
 * 12/12 (David : « on allège, tout ce qui est animation on oublie… une image fixe ne pose pas de problème ») :
 * plus de neige, d'orage, de nuages, de brouillard, de spectres ni de laser. Une image fixe : l'éclat de la
 * lune selon la vraie phase du jour et l'épitaphe du dernier film vu. Rien ne se redessine tout seul.
 */
/**
 * 13/12 (David : le cimetière refait par Gemini, tueurs biomécaniques et câbles verts dans l'image) : les tueurs
 * et les câbles ne sont plus posés par-dessus. On ajoute le corbeau (sur la grande tombe de droite) et la
 * lanterne biomécanique (au sol, au premier plan) : centre x, pied y, hauteur, en fractions de l'écran.
 */
// 13/12 (David : « le corbeau est caché derrière la tête de mort, fallait le mettre sur l'obélisque ») : perché sur
// l'obélisque, à côté du tueur sans arme (plus loin → plus petit)
internal val CORBEAU_666 = floatArrayOf(0.706f, 0.395f, 0.11f)
internal val LANTERNE_666 = floatArrayOf(0.475f, 0.975f, 0.25f)

/** Pose une image par son pied (centre x, pied y, hauteur en fractions de l'écran). */
internal fun DrawScope.drawStanding666(b: ImageBitmap, spot: FloatArray, alpha: Float) {
    val w = size.width; val h = size.height
    val th = spot[2] * h; val tw = th * b.width / b.height
    drawImage(
        b, dstOffset = androidx.compose.ui.unit.IntOffset((spot[0] * w - tw / 2).toInt(), (spot[1] * h - th).toInt()),
        dstSize = androidx.compose.ui.unit.IntSize(tw.toInt(), th.toInt()), alpha = alpha
    )
}

@Composable
fun Entree666Layer(modifier: Modifier = Modifier, alpha: Float = 1f) {
    val plaque666: ImageBitmap = ImageBitmap.imageResource(com.nuvio.tv.R.drawable.plaque_epitaphe_666)
    val crane666: ImageBitmap = ImageBitmap.imageResource(com.nuvio.tv.R.drawable.crane_trophee_666)
    val corbeau666: ImageBitmap = ImageBitmap.imageResource(com.nuvio.tv.R.drawable.corbeau_666)
    val lanterne666: ImageBitmap = ImageBitmap.imageResource(com.nuvio.tv.R.drawable.lanterne_666)
    val moonPhase = remember { com.nuvio.tv.core.horreur.Moon666.phase() }
    val epCur = com.nuvio.tv.core.horreur.Epitaphe666.current
    val epLines = remember(epCur) { com.nuvio.tv.core.horreur.Epitaphe666.lines(epCur) }
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val illum = com.nuvio.tv.core.horreur.Moon666.illumination(moonPhase)
        val mx = w * (MOON_CX_666 / 1920f); val my = h * (MOON_CY_666 / 1072f); val r = w * (50f / 1920f)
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
        // 22/12 (David : « un bout de lune qui dépasse du noir ») : l'ombre était 3 px trop à gauche et trop petite
        // (rayon 50 pour un disque de 54 + son liseré blanc) : recalée sur le vrai disque du décor, rayon 58.
        drawMoonPhase666(Offset(w * (MOON_CX_666 / 1920f), h * (MOON_CY_666 / 1072f)), w * (MOON_R_666 / 1920f), moonPhase, alpha)
        // la lueur verte de la lanterne sur la neige, puis la lanterne et le corbeau
        // 13/12 (David : « plus éclairée, la lanterne ») : grand halo plus fort + cœur lumineux sur le verre
        val lc = Offset(w * LANTERNE_666[0], h * (LANTERNE_666[1] - LANTERNE_666[2] * 0.5f))
        drawCircle(
            Brush.radialGradient(0f to Color(0xB446DC64), 0.5f to Color(0x4646DC64), 1f to Color.Transparent,
                center = lc, radius = w * 0.17f),
            radius = w * 0.17f, center = lc, alpha = alpha, blendMode = BlendMode.Plus
        )
        drawStanding666(lanterne666, LANTERNE_666, alpha)
        val core = Offset(w * LANTERNE_666[0], h * (LANTERNE_666[1] - LANTERNE_666[2] * 0.48f))
        drawCircle(
            Brush.radialGradient(0f to Color(0x8C78FF8C), 1f to Color.Transparent, center = core, radius = w * 0.045f),
            radius = w * 0.045f, center = core, alpha = alpha, blendMode = BlendMode.Plus
        )
        drawStanding666(corbeau666, CORBEAU_666, alpha)
        epLines?.let { drawEpitaph666(it, alpha, plaque666, crane666) }
    }
}

/** 22/12 : centre et rayon mesurés sur bg_cimetiere_666 (1920×1072), liseré lumineux compris. */
const val MOON_CX_666 = 1148.5f
const val MOON_CY_666 = 160.5f
const val MOON_R_666 = 58f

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

/** 5/12 : texte gravé (creux sombre + arête claire) sur la grande tombe de droite. */
private fun DrawScope.drawEpitaph666(lines: List<String>, alpha: Float, plaque: ImageBitmap, crane: ImageBitmap? = null) {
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
