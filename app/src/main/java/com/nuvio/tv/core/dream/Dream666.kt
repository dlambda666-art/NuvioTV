package com.nuvio.tv.core.dream

import androidx.compose.ui.graphics.asAndroidPath
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.view.View
import com.nuvio.tv.R
import com.nuvio.tv.core.tools.Clock666
import com.nuvio.tv.core.tools.Light666
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * 666TV : ce que l'écran de veille affiche (tes 3 derniers films / épisodes en cours).
 * Rempli par l'accueil, lu par l'écran de veille.
 */
object Dream666Data {
    private const val PREFS = "666tv_veille"

    fun save(context: Context, posters: List<String>, label: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("posters", posters.take(3).joinToString("\n"))
            .putString("label", label.orEmpty())
            .apply()
    }

    fun posters(context: Context): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("posters", "").orEmpty()
            .split("\n").filter { it.startsWith("http") }

    fun label(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("label", "").orEmpty()

    /** 666TVF : voix d'outre-tombe quand le grand spectre passe (Outils 666). */
    fun voiceEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("voice", true)

    fun setVoiceEnabled(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("voice", value).apply()
    }

    // 666TVF : trop rare à 3 min (29/10) → environ une fois par minute
    const val VOICE_GAP_MS = 45_000L

    /** 666TVF : programme (épisodes avec la cloche, galas UFC) : « instant|nom » par ligne. */
    fun saveProgramme(context: Context, items: List<Pair<Long, String>>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("programme", items.sortedBy { it.first }.take(3).joinToString("\n") { "${it.first}|${it.second.replace("\n", " ")}" })
            .apply()
    }

    fun programme(context: Context, now: Long = System.currentTimeMillis()): List<Pair<Long, String>> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("programme", "").orEmpty()
            .lines().mapNotNull { l -> l.substringBefore("|").toLongOrNull()?.let { it to l.substringAfter("|") } }
            .filter { it.first > now - 3 * 3600_000L }

    /** « Ce soir 22:00 », « Demain 02:00 », « Sam. 01:00 » (heure de la Shield). */
    fun whenLabel(at: Long, now: Long = System.currentTimeMillis(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val t = java.time.Instant.ofEpochMilli(at).atZone(zone)
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val hm = "%02d:%02d".format(t.hour, t.minute)
        return when (t.toLocalDate()) {
            today -> (if (t.hour >= 17) "Ce soir " else "Aujourd'hui ") + hm
            today.plusDays(1) -> "Demain $hm"
            else -> t.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.FRANCE)
                .replaceFirstChar { it.uppercase() }.let { if (it.endsWith(".")) it else "$it." } + " " + hm
        }
    }

    /** Règle (testée) : muette de minuit à 5 h seulement (lever tôt avec les chats), et au plus une fois toutes les 45 s. */
    fun voiceAllowed(hour: Int, now: Long, lastAt: Long): Boolean =
        hour !in 0..4 && (lastAt == 0L || now - lastAt >= VOICE_GAP_MS)
}

/** 666TV : écran de veille « cimetière » (à choisir dans Paramètres Shield → Écran de veille). */
class Dream666Service : DreamService() {
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        Light666.init(this)
        setContentView(Dream666View(this).also { view666 = it })
    }

    private var view666: Dream666View? = null

    // 5/12 : la plainte des spectres s'arrête dès que l'écran de veille se termine
    override fun onDreamingStopped() {
        view666?.stopVoice()
        super.onDreamingStopped()
        // 6/12 (David : « je sors de la veille avec Retour et je tombe sur YouTube, puis RTL ») : en sortant de
        // l'écran de veille, on revient toujours dans Frank (à l'entrée), comme quand on rallume la TV — jamais
        // sur l'appli restée derrière. Sauf pendant un film (Frank y est déjà).
        if (!com.nuvio.tv.core.tools.Announce666.inPlayer()) {
            runCatching { com.nuvio.tv.core.wake.WakeLaunch666.launchApp(this) }
        }
    }

    override fun onDetachedFromWindow() {
        view666?.stopVoice()
        view666 = null
        super.onDetachedFromWindow()
    }
}

// 02/12 (David) : nouveau fond fait avec Gemini : ciel de visages de vampire, neige qui souffle vers la
// droite, zombie et lune à droite. Plus de miroir. La lune est à (1144, 161) dans l'image (1920 × 1072).
private const val MOON_X = 1144f
private const val MOON_Y = 161f

private class Dream666View(context: Context) : View(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val rng = Random(System.currentTimeMillis())
    private val light = Light666.active
    private val frameMs = if (light) 66L else 33L

    private val bg: Bitmap? = runCatching {
        BitmapFactory.decodeResource(resources, R.drawable.bg_cimetiere_666, BitmapFactory.Options().apply { inScaled = false })
    }.getOrNull()
    private val cablePaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD) }
    private val cables666: Bitmap? = runCatching {
        BitmapFactory.decodeResource(resources, R.drawable.cables_eclair_666, BitmapFactory.Options().apply { inScaled = false })
    }.getOrNull()
    private val frame: Bitmap? = runCatching {
        BitmapFactory.decodeResource(resources, R.drawable.frame_tombe_666, BitmapFactory.Options().apply { inScaled = false })
    }.getOrNull()
    private val posters = arrayOfNulls<Bitmap>(3)
    private val label = Dream666Data.label(context)
    private var weather: Clock666.Weather? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    // ---- 666TVF : plaque « PROGRAMME » (prochains épisodes avec la cloche, galas) ----
    private val programme = Dream666Data.programme(context)
    private val plaque: Bitmap? = if (programme.isEmpty()) null else runCatching {
        BitmapFactory.decodeResource(resources, R.drawable.frame_plaque_666, BitmapFactory.Options().apply { inScaled = false })
    }.getOrNull()
    private val creepster: android.graphics.Typeface? = runCatching { androidx.core.content.res.ResourcesCompat.getFont(context, R.font.creepster_666) }.getOrNull()
    private val plaqueTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0xC2, 0x7B, 0xFF); textAlign = Paint.Align.CENTER
        typeface = creepster; setShadowLayer(10f, 0f, 0f, Color.rgb(0x9B, 0x30, 0xD9))
    }
    private val plaqueWhenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0x4C, 0xC3, 0x6B); setShadowLayer(6f, 0f, 0f, Color.argb(160, 0x4C, 0xC3, 0x6B))
    }
    private val plaqueNamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(235, 235, 235) }
    private val plaqueFill = Paint().apply { color = Color.argb(225, 8, 8, 10) }

    private fun drawProgramme(canvas: Canvas, w: Float, h: Float) {
        val pl = plaque ?: return
        if (programme.isEmpty()) return
        val pw = w * 0.29f; val ph = pw * pl.height / pl.width
        val px = w * 0.69f; val py = h * 0.04f
        canvas.drawRect(px + pw * 0.05f, py + ph * 0.06f, px + pw * 0.95f, py + ph * 0.77f, plaqueFill)
        canvas.drawBitmap(pl, null, RectF(px, py, px + pw, py + ph), paint)
        plaqueTitlePaint.textSize = ph * 0.12f
        canvas.drawText("PROGRAMME", px + pw / 2, py + ph * 0.2f, plaqueTitlePaint)
        val fs = ph * 0.068f
        plaqueWhenPaint.textSize = fs; plaqueNamePaint.textSize = fs
        val x0 = px + pw * 0.075f; val x1 = x0 + fs * 7.0f; val maxW = px + pw * 0.93f - x1
        var y = py + ph * 0.36f
        val now = System.currentTimeMillis()
        for ((at, name) in programme) {
            canvas.drawText(Dream666Data.whenLabel(at, now), x0, y, plaqueWhenPaint)
            var n = name
            while (n.length > 3 && plaqueNamePaint.measureText(n) > maxW) n = n.dropLast(2).trimEnd() + "…"
            canvas.drawText(n, x1, y, plaqueNamePaint)
            y += fs * 1.6f
        }
    }

    private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(91, 227, 107)
        typeface = runCatching { androidx.core.content.res.ResourcesCompat.getFont(context, R.font.creepster_666) }.getOrNull()
            ?: Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER; setShadowLayer(18f, 0f, 0f, Color.rgb(31, 175, 58))
    }
    private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(205, 205, 205); textAlign = Paint.Align.CENTER; setShadowLayer(10f, 0f, 3f, Color.BLACK)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        // 01/12 (David) : « … reprends quand tu veux » en vert (avant : rouge)
        color = Color.rgb(91, 227, 107); typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER; setShadowLayer(10f, 0f, 3f, Color.BLACK)
    }
    private val fogPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(240, 245, 255); style = Paint.Style.STROKE; strokeWidth = 6f
        strokeJoin = Paint.Join.ROUND; setShadowLayer(40f, 0f, 0f, Color.rgb(170, 190, 255))
    }

    private val start = System.currentTimeMillis()
    private var nextBolt = start + 6_000L + rng.nextLong(8_000L)
    private var boltAt = 0L
    private var bolt: Path? = null
    private var figureSpot666 = 0
    private val capuches: List<Bitmap?> = listOf(R.drawable.tueur_666_0, R.drawable.tueur_666_1, R.drawable.tueur_666_2, R.drawable.tueur_666_3)
        .map { id -> runCatching { BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false }) }.getOrNull() }
    // Nuages sombres qui filent en haut du ciel.
    private val clouds = List(9) { floatArrayOf(rng.nextFloat() * 1.3f, 0.03f + rng.nextFloat() * 0.25f, 0.12f + rng.nextFloat() * 0.18f, 0.6f + rng.nextFloat() * 0.8f) }
    private val puffs = List(14) { floatArrayOf(rng.nextFloat(), 0.62f + rng.nextFloat() * 0.38f, 0.15f + rng.nextFloat() * 0.25f, 0.2f + rng.nextFloat() * 0.8f) }

    // ---- 20/11 : lune rouge (dans le fond), cachée de temps en temps par un nuage qui passe ----
    // 02/12 : le nuage de visages est maintenant peint dans le fond (image de Gemini) : plus de nuage ajouté
    private var cloudPasses = 0
    private var figureChangedAt = 0L

    // ---- 23/11 : clins d'œil horreur (idées de David) ----
    /** Halloween : une silhouette masquée, immobile, derrière la tombe du milieu ; au passage suivant du nuage, partie. */
    private val figurePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private fun drawFigure(canvas: Canvas, now: Long, w: Float, h: Float, frameTop: Float, frameLeft: Float, frameW: Float) {
        val on = com.nuvio.tv.core.horreur.Horreur666.figureVisible(cloudPasses)
        val k = ((now - figureChangedAt) / 1_500f).coerceIn(0f, 1f)
        val a = if (on) k else 1f - k
        if (a <= 0.01f || figureChangedAt == 0L && !on) return
        // 23/11 : image refaite par David (Gemini), découpée ; calée sur la tombe du milieu (fractions de sa largeur)
        val bmp = figureBitmap ?: return
        val sc = frameW / 438f
        val l = frameLeft + 251f * sc
        val tp = frameTop - 168.6f * sc
        figurePaint.maskFilter = null
        figurePaint.alpha = (255 * a).toInt()
        figurePaint.colorFilter = figureDim   // même voile que le fond du cimetière
        val figDst = RectF(l, tp, l + bmp.width * sc, tp + bmp.height * sc)
        canvas.drawBitmap(bmp, null, figDst, figurePaint)
        lastFigure.set(figDst); lastFigureAlpha = a; lastFigureAt = now
    }
    // 6/12 (David) : Michael retiré de l'écran de veille ; la place attend l'alien de David
    private val figureBitmap: Bitmap? = null
    private val figureDim = android.graphics.LightingColorFilter(0xC8C8C8, 0)

    /** The Thing : tempête de neige, toutes les nuits (23/11 : fond enneigé de David). */
    private val snowNight = com.nuvio.tv.core.horreur.Horreur666.snowNight(System.currentTimeMillis() / 86_400_000L)
    // 10/12 (David) : flocons flous de formes différentes, gros flous qui passent devant l'écran
    private val flakes = com.nuvio.tv.core.horreur.Tempete666.storm(Light666.active, 667L)
    private val flocons666: Bitmap by lazy { BitmapFactory.decodeResource(resources, R.drawable.flocons_666, BitmapFactory.Options().apply { inScaled = false }) }
    private val floconsFront666: Bitmap by lazy { BitmapFactory.decodeResource(resources, R.drawable.flocons_front_666, BitmapFactory.Options().apply { inScaled = false }) }
    private val floconsBlanc666: Bitmap by lazy { BitmapFactory.decodeResource(resources, R.drawable.flocons_blanc_666, BitmapFactory.Options().apply { inScaled = false }) }
    private val floconsFrontBlanc666: Bitmap by lazy { BitmapFactory.decodeResource(resources, R.drawable.flocons_front_blanc_666, BitmapFactory.Options().apply { inScaled = false }) }
    private val flakePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val flakeSrc = android.graphics.Rect()
    private val flakeDst = RectF()
    // 5/12 (David : « tout ce qui est neige devient rouge sang ») : flocons rouge sang
    private val snowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(200, 16, 30) }
    private fun drawSnow(canvas: Canvas, t: Float, w: Float, h: Float) {
        // 6/12 (David : « presque une tempête, dans tous les sens ») : toutes les nuits, et beaucoup plus
        val k = w / 1920f
        val T = com.nuvio.tv.core.horreur.Tempete666
        for (f in flakes) {
            val (fx, fy) = T.flakeStorm(f, t)
            val front = T.isFront(f)
            val cell = if (front) T.FRONT_CELL else T.ATLAS_CELL
            val idx = T.stormShape(f)
            val sx = if (front) idx * cell else (idx % T.ATLAS_COLS) * cell
            val sy = if (front) 0 else (idx / T.ATLAS_COLS) * cell
            flakeSrc.set(sx, sy, sx + cell, sy + cell)
            val px = T.stormCellPx(f) * k
            val x = fx * w; val y = fy * h
            flakeDst.set(x - px / 2, y - px / 2, x + px / 2, y + px / 2)
            flakePaint.alpha = (255 * T.stormAlpha(f)).toInt().coerceIn(0, 255)
            val ang = T.stormAngle(f, t)
            if (ang != 0f) { canvas.save(); canvas.rotate(ang, x, y) }
            val bmp = if (T.isWhite(f)) { if (front) floconsFrontBlanc666 else floconsBlanc666 } else if (front) floconsFront666 else flocons666
            canvas.drawBitmap(bmp, flakeSrc, flakeDst, flakePaint)
            if (ang != 0f) canvas.restore()
        }
        snowPaint.color = Color.rgb(200, 16, 30)
        // le blizzard : un voile blanc qui pulse
        snowPaint.alpha = (8 + 8 * sin(t * 0.7f)).toInt().coerceAtLeast(0)   // fond déjà enneigé : voile léger
        canvas.drawRect(0f, 0f, w, h, snowPaint)
    }

    /** Evil Dead : la caméra-entité fonce à ras du sol à travers le cimetière (12 s toutes les 7 min). */
    private val rushPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun entity(now: Long): Float? = com.nuvio.tv.core.horreur.Horreur666.entityProgress(now - start)
    private fun drawRushStreaks(canvas: Canvas, p: Float, t: Float, w: Float, h: Float) {
        val e = sin(p * Math.PI.toFloat())                  // monte puis retombe
        // la brume file de chaque côté, à ras du sol, de plus en plus vite
        for (i in 0 until 10) {
            val r0 = (t * 1.6f + i / 10f) % 1f
            val side = if (i % 2 == 0) 1f else -1f
            val cx = w * 0.5f + side * w * (0.05f + 0.62f * r0 * r0)
            val cy = h * (0.70f + 0.22f * r0)
            val rad = w * (0.04f + 0.22f * r0)
            rushPaint.shader = android.graphics.RadialGradient(
                cx, cy, rad, Color.argb((150 * e * (0.3f + 0.7f * r0)).toInt(), 205, 210, 220), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            canvas.drawOval(cx - rad, cy - rad * 0.6f, cx + rad, cy + rad * 0.6f, rushPaint)
        }
        // le noir qui se resserre autour (vision de la bête)
        rushPaint.shader = android.graphics.RadialGradient(
            w * 0.5f, h * 0.62f, w * 0.75f, intArrayOf(Color.TRANSPARENT, Color.argb((210 * e).toInt(), 0, 0, 0)), floatArrayOf(0.45f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, rushPaint)
        rushPaint.shader = null
    }

    /**
     * 01/12 (2) (David : « le nuage de visages doit être fixe, pas passer comme un nuage ; la lune doit vraiment
     * scintiller, sans ces rayons bizarres ») : le nuage de visages est un fond permanent, à peine visible, dans
     * le ciel de la tempête ; la lune rouge brille par-dessus, sans rayons. La tempête la voile puis la découvre
     * (≈ toutes les 30 s) : découverte, elle brille plus fort et rougit le cimetière.
     */
    private fun drawMoonCloud(canvas: Canvas, now: Long, dst: RectF, scale: Float) {
        val moonX = dst.left + MOON_X * scale
        val moonY = dst.top + MOON_Y * scale
        moonPos.set(moonX, moonY); moonScale = scale
        val t = (now - start) / 1000f
        // 23/11 : toutes les ~30 s, la silhouette (dé)apparaît derrière la tombe du milieu
        val pass = com.nuvio.tv.core.horreur.Horreur666.veilPass(t)
        if (pass != lastVeilPass) { if (lastVeilPass >= 0) { cloudPasses++; figureChangedAt = now }; lastVeilPass = pass }
        drawMoonGlow(canvas, now, moonX, moonY, scale)
    }

    private var lastVeilPass = -1L

    // ---- 01/12 (David) : lune rouge qui scintille vraiment, et éclaire la scène quand la tempête la découvre ----
    private val moonPos = android.graphics.PointF()
    private var moonScale = 0f
    private val moonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (android.os.Build.VERSION.SDK_INT >= 29) blendMode = android.graphics.BlendMode.PLUS
        else xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD)
    }
    // 01/12 (3) (David : « stop le pulse, juste la laisser hyper brillante ») : plus de battement, plus de voile.
    private fun drawMoonGlow(canvas: Canvas, now: Long, mx: Float, my: Float, scale: Float) {
        // 02/12 : la lune du nouveau fond brille déjà : on l'allume encore, sans la brûler en blanc
        val r = 50f * scale
        moonPaint.shader = android.graphics.RadialGradient(mx, my, r * 1.1f,
            intArrayOf(Color.argb(120, 255, 110, 80), Color.argb(100, 240, 40, 25), Color.TRANSPARENT),
            floatArrayOf(0f, 0.82f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(mx, my, r * 1.1f, moonPaint)
        // halo rouge fixe
        val halo = r * 3.6f
        moonPaint.shader = android.graphics.RadialGradient(mx, my, halo,
            intArrayOf(Color.argb(160, 255, 60, 40), Color.argb(60, 210, 20, 20), Color.TRANSPARENT),
            floatArrayOf(0.3f, 0.6f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(mx, my, halo, moonPaint)
        moonPaint.shader = null
        // 5/12 : la vraie phase de la lune (même calcul que dans les cimetières)
        // l'ombre est calculée une fois (la phase ne change pas pendant l'écran de veille)
        val shadow = moonShadow ?: com.nuvio.tv.ui.screens.home.moonShadowPath666(
            androidx.compose.ui.geometry.Offset(mx + 1f * scale, my + 1f * scale), 50f * scale, com.nuvio.tv.core.horreur.Moon666.phase()
        ).asAndroidPath().also { moonShadow = it }
        canvas.drawPath(shadow, moonShadowPaint)
    }
    private var moonShadow: android.graphics.Path? = null
    private val moonShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(220, 20, 10, 12) }

    /** La lumière rouge de la lune sur le cimetière (fixe). */
    private fun drawMoonLight(canvas: Canvas, w: Float, h: Float, now: Long) {
        if (moonScale <= 0f) return
        val a = 46
        moonPaint.shader = android.graphics.RadialGradient(moonPos.x, moonPos.y, w * 0.95f,
            intArrayOf(Color.argb(a, 150, 30, 25), Color.argb(a / 3, 90, 15, 15), Color.TRANSPARENT), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, moonPaint)
        moonPaint.shader = null
    }

    // ---- Spectres (sprites sur fond noir, dessinés en lumière additive) ----
    private val ghostBitmaps: List<Bitmap> = listOf(
        R.drawable.ghost_666_0, R.drawable.ghost_666_1, R.drawable.ghost_666_2, R.drawable.ghost_666_3
    ).mapNotNull { res ->
        runCatching { BitmapFactory.decodeResource(resources, res, BitmapFactory.Options().apply { inScaled = false }) }.getOrNull()
    }
    // Sens dans lequel chaque spectre « regarde » (true = vers la gauche).
    private val ghostFacesLeft = booleanArrayOf(false, true, false, true)
    // 8/12 : spectres biomécaniques détourés (fond transparent) → dessin normal, plus d'addition de lumière
    private val ghostPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private class Ghost(
        val sprite: Int, val near: Boolean, val start: Long, val duration: Long,
        val fromLeft: Boolean, val y: Float, val size: Float, val phase: Float
    )
    private val ghosts = mutableListOf<Ghost>()
    private var nextGhostAt = start + 1_500L
    private var ghostCount = 0

    private fun spawnGhost(now: Long, h: Float) {
        if (ghostBitmaps.isEmpty()) return
        ghostCount++
        // Un passage sur trois : le grand spectre qui fonce vers nous.
        val near = ghostCount % 3 == 0 && ghosts.none { it.near }
        if (near) maybeVoice(now)
        ghosts += if (near) {
            Ghost(0, true, now, 4_200L + rng.nextLong(1_200L), true, 0.32f, 0f, rng.nextFloat() * 6f)
        } else {
            val sprite = 1 + rng.nextInt(ghostBitmaps.size - 1)
            Ghost(
                sprite, false, now, 5_000L + rng.nextLong(2_500L), rng.nextBoolean(),
                0.22f + rng.nextFloat() * 0.25f, h * (0.14f + rng.nextFloat() * 0.14f), rng.nextFloat() * 6f
            )
        }
    }

    // 666TVF : une voix d'outre-tombe avec le grand spectre, de temps en temps, à volume bas.
    private var lastVoiceAt = 0L
    private val voiceOn = Dream666Data.voiceEnabled(context)
    private fun maybeVoice(now: Long) {
        if (!voiceOn) return
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        if (!Dream666Data.voiceAllowed(hour, now, lastVoiceAt)) return
        lastVoiceAt = now
        runCatching {
            // 666TVF (03/11) : la longue plainte (19 s), à plein volume
            voice?.let { old -> runCatching { old.release() } }
            voice = android.media.MediaPlayer.create(context, R.raw.voix_spectre_666)?.apply {
                setVolume(1f, 1f)
                setOnCompletionListener { mp -> runCatching { mp.release() }; if (voice === mp) voice = null }
                start()
            }
        }
    }

    /** 5/12 (David : « le hououou des spectres continue sur les films après la sortie de veille ») : la plainte
     *  dure 19 s ; elle s'arrête net dès qu'on quitte l'écran de veille. */
    private var voice: android.media.MediaPlayer? = null
    fun stopVoice() {
        val mp = voice ?: return
        voice = null
        runCatching { mp.stop() }
        runCatching { mp.release() }
    }

    private fun drawGhost(canvas: Canvas, g: Ghost, now: Long, w: Float, h: Float, flash: Float) {
        val bmp = ghostBitmaps.getOrNull(g.sprite) ?: return
        val p = ((now - g.start).toFloat() / g.duration).coerceIn(0f, 1f)
        val wave = sin(p * 18f + g.phase)
        val height: Float
        val cx: Float
        val cy: Float
        val alpha: Float
        if (g.near) {
            // Part du fond, grossit vite en venant vers nous et sort par la gauche.
            val e = p * p
            height = h * (0.18f + e * 1.5f)
            cx = w * (0.42f - e * 0.62f)
            cy = h * (0.36f + e * 0.18f) + wave * h * 0.012f
            alpha = (if (p < 0.15f) p / 0.15f else if (p > 0.85f) (1f - p) / 0.15f else 1f) * 0.95f
        } else {
            height = g.size
            val x0 = if (g.fromLeft) -0.15f else 1.15f
            val x1 = if (g.fromLeft) 1.15f else -0.15f
            cx = w * (x0 + (x1 - x0) * p)
            cy = h * g.y + wave * h * 0.02f
            alpha = (if (p < 0.2f) p / 0.2f else if (p > 0.8f) (1f - p) / 0.2f else 1f) * 0.8f
        }
        val width = height * bmp.width / bmp.height
        // Tourné dans le sens de la marche.
        val movingLeft = if (g.near) true else !g.fromLeft
        val flip = movingLeft != ghostFacesLeft[g.sprite]
        ghostPaint.alpha = (255 * (alpha + flash * 0.4f).coerceIn(0f, 1f)).toInt()
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(wave * 3f)
        if (flip) canvas.scale(-1f, 1f)
        canvas.drawBitmap(bmp, null, RectF(-width / 2, -height / 2, width / 2, height / 2), ghostPaint)
        canvas.restore()
    }

    private val tick = object : Runnable {
        override fun run() { invalidate(); handler.postDelayed(this, frameMs) }
    }

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        Thread {
            Dream666Data.posters(context).forEachIndexed { i, url -> if (i < 3) posters[i] = load(url) }
            com.nuvio.tv.core.tools.Meteo666.init(context)
            weather = runCatching { Clock666.weather() }.getOrNull()
            postInvalidate()
        }.apply { isDaemon = true }.start()
    }

    private fun load(url: String): Bitmap? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000
        try { c.inputStream.use { BitmapFactory.decodeStream(it) } } finally { c.disconnect() }
    }.getOrNull()

    override fun onAttachedToWindow() { super.onAttachedToWindow(); handler.post(tick) }
    override fun onDetachedFromWindow() { handler.removeCallbacks(tick); stopVoice(); super.onDetachedFromWindow() }

    private fun drawScene(canvas: Canvas, w: Float, h: Float, now: Long, t: Float, driftX: Float, driftY: Float) {

        // 23/11 : Evil Dead : pendant la course, tout le décor fonce vers nous à ras du sol
        val rush = entity(now)
        canvas.drawColor(Color.BLACK)
        val rushSave = canvas.save()
        if (rush != null) {
            val e = rush * rush * (3f - 2f * rush)
            val z = 1f + 0.55f * e
            val shake = sin(t * 31f) * h * 0.006f + sin(t * 17f) * h * 0.004f
            canvas.translate(sin(t * 2.1f) * w * 0.03f * e, shake + h * 0.05f * e)
            canvas.scale(z, z, w * 0.5f, h * 0.72f)
        }
        // Fond
        bg?.let {
            val scale = max(w / it.width, h / it.height) * 1.06f
            val bw = it.width * scale; val bh = it.height * scale
            val dst = RectF((w - bw) / 2 + driftX, (h - bh) / 2 + driftY, (w + bw) / 2 + driftX, (h + bh) / 2 + driftY)
            lastBgDst.set(dst); lastBgK = bw / it.width
            paint.alpha = 200
            canvas.drawBitmap(it, null, dst, paint)
            paint.alpha = 255
            drawMoonCloud(canvas, now, dst, bw / it.width)
        }

        // Éclair (flash + zébrure), de temps en temps.
        if (now >= nextBolt) {
            // 6/12 (David : « on accentue les éclairs ») : plus souvent, ramifiés, deux coups
            boltAt = now; nextBolt = now + com.nuvio.tv.core.horreur.Tempete666.nextBoltDelayMs(rng); bolt = makeBolt(w, h)
            figureSpot666 = rng.nextInt(com.nuvio.tv.core.horreur.Tempete666.FIGURE_SPOTS.size)
        }
        val sinceBolt = now - boltAt
        val flash = if (boltAt > 0) com.nuvio.tv.core.horreur.Tempete666.flash(sinceBolt) else 0f
        // 8/12 (David) : à chaque éclair, les câbles du cimetière s'allument en vert
        val cg666 = if (boltAt > 0) com.nuvio.tv.core.horreur.Tempete666.cableGlow(sinceBolt) else 0f
        if (cg666 > 0f) cables666?.let { c ->
            cablePaint.alpha = (255 * cg666).toInt()
            canvas.drawBitmap(c, null, lastBgDst, cablePaint)
        }

        // Spectres : apparition, puis les lointains derrière les tombes.
        ghosts.removeAll { now - it.start > it.duration }
        if (now >= nextGhostAt && ghosts.size < 2) {
            spawnGhost(now, h)
            nextGhostAt = now + 2_000L + rng.nextLong(3_000L)
        }
        for (g in ghosts) if (!g.near) drawGhost(canvas, g, now, w, h, flash)

        // Tombes avec tes affiches.
        val sizes = floatArrayOf(0.12f, 0.17f, 0.12f)
        val xs = floatArrayOf(0.2f, 0.5f, 0.8f)
        val ys = floatArrayOf(0.5f, 0.42f, 0.5f)
        val dims = intArrayOf(150, 255, 150)
        for (i in 0..2) {
            val fw = w * sizes[i]
            val f = frame ?: break
            val fh = fw * f.height / f.width
            val left = w * xs[i] - fw / 2 + driftX * 0.5f
            val top = h * ys[i] + driftY * 0.5f
            if (i == 1) { drawFigure(canvas, now, w, h, top, left, fw); lastTomb.set(left, top, left + fw, top + fh) }
            val window = RectF(left + fw * 0.2407f, top + fh * 0.2490f, left + fw * 0.7593f, top + fh * 0.7350f)
            val p = posters[i]
            if (p != null) {
                paint.alpha = dims[i]
                canvas.drawBitmap(p, centerCrop(p, window), window, paint)
            } else {
                paint.color = Color.rgb(12, 12, 12); paint.alpha = 255; canvas.drawRect(window, paint)
            }
            paint.alpha = dims[i]
            canvas.drawBitmap(f, null, RectF(left, top, left + fw, top + fh), paint)
            paint.alpha = 255
        }

        drawMoonLight(canvas, w, h, now)
        canvas.restoreToCount(rushSave)
        if (rush != null) drawRushStreaks(canvas, rush, t, w, h)

        // Nuages qui passent.
        for (c in clouds) {
            val x = com.nuvio.tv.core.horreur.Tempete666.cloudX(c, t) * w
            val y = c[1] * h
            val r = c[2] * w
            // 6/12 (David : « trop pâles, on dirait qu'ils n'existent pas ») : masses bien sombres, liseré rouge, l'éclair les illumine
            for (k in 0 until 4) {
                val px = x + (k - 1.5f) * r * 0.55f
                val py = y + sin(k * 1.7f + c[0] * 9f) * r * 0.12f
                val pr = r * (0.55f + 0.18f * ((k * 37) % 5) / 4f)
                fogPaint.shader = android.graphics.RadialGradient(px, py, pr,
                    intArrayOf(Color.argb(if (light) 170 else 192, 74, 76, 82), Color.argb(if (light) 120 else 140, 56, 58, 64), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
                canvas.drawCircle(px, py, pr, fogPaint)
            }
        }
        // Brouillard qui dérive en bas de l'écran.
        for (pf in puffs) {
            val x = ((pf[0] + t * 0.08f * pf[3]) % 1.4f - 0.2f) * w
            val y = pf[1] * h
            val r = pf[2] * w
            fogPaint.shader = android.graphics.RadialGradient(
                x, y, r, Color.argb(if (light) 40 else 70, 200, 205, 215), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            canvas.drawCircle(x, y, r, fogPaint)
        }
        fogPaint.shader = null

        if (flash > 0f) {
            bolt?.let { boltPaint.alpha = (255 * flash).toInt(); canvas.drawPath(it, boltPaint) }
            paint.color = Color.WHITE; paint.alpha = (110 * flash).toInt(); canvas.drawRect(0f, 0f, w, h, paint)
            // 6/12 (David) : à chaque éclair, une silhouette encapuchonnée entre les tombes
            for ((spotIndex, spot) in com.nuvio.tv.core.horreur.Tempete666.FIGURE_SPOTS.withIndex()) capuches[spotIndex]?.let { bmp ->
                val (fx, fy, fh) = spot
                val fhPx = fh * h; val fwPx = fhPx * bmp.width / bmp.height
                paint.alpha = (255 * (flash * 1.3f).coerceAtMost(1f)).toInt()
                canvas.drawBitmap(bmp, null, RectF(fx * w - fwPx / 2, fy * h - fhPx, fx * w + fwPx / 2, fy * h), paint)
                paint.alpha = 255
            }
            paint.alpha = 255
        }

        // Le grand spectre passe devant tout (sauf l'heure).
        for (g in ghosts) if (g.near) drawGhost(canvas, g, now, w, h, flash)

        // 23/11 : The Thing : tempête de neige (toujours)
        drawSnow(canvas, t, w, h)

        drawProgramme(canvas, w, h)

    }

    // ---- 24/11 : vision thermique de Predator (scène rendue en petit, couleurs de chaleur, agrandie floue) ----
    private var thermBmp: Bitmap? = null
    private var thermPx: IntArray = IntArray(0)
    private val thermLut: IntArray = IntArray(256) { com.nuvio.tv.core.horreur.Horreur666.thermalColor(it) }
    private val thermPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val scanPaint = Paint().apply { color = Color.BLACK }
    private var thermalNow = false
    private var heatBmp: Bitmap? = null
    private var heatPx: IntArray = IntArray(0)
    private val heatPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val whiteHeat = android.graphics.PorterDuffColorFilter(Color.WHITE, android.graphics.PorterDuff.Mode.SRC_IN)
    private val zombieHeat: Bitmap? = runCatching {
        BitmapFactory.decodeResource(resources, R.drawable.chaleur_zombie_666, BitmapFactory.Options().apply { inScaled = false })
    }.getOrNull()
    private val lastBgDst = RectF()
    private var lastBgK = 0f
    private val lastFigure = RectF()
    private val lastTomb = RectF()
    private var lastFigureAlpha = 0f
    private var lastFigureAt = 0L

    private fun drawThermal(canvas: Canvas, w: Float, h: Float, now: Long, t: Float, driftX: Float, driftY: Float, p: Float) {
        // 24/11 (David : « moins net que le mien ») : rendu à moitié de la taille de l'écran (avant : au quart)
        val sw = (w / 2f).toInt().coerceAtLeast(1); val sh = (h / 2f).toInt().coerceAtLeast(1)
        val bmp = thermBmp?.takeIf { it.width == sw && it.height == sh } ?: Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888).also {
            thermBmp = it; thermPx = IntArray(sw * sh)
        }
        val small = Canvas(bmp)
        small.save(); small.scale(sw / w, sh / h)
        drawScene(small, w, h, now, t, driftX, driftY)
        small.restore()
        // la chaleur des corps : le mort-vivant du fond et Michael (s'il est là) sont chauds, le reste froid
        val heat = heatBmp?.takeIf { it.width == sw && it.height == sh } ?: Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888).also {
            heatBmp = it; heatPx = IntArray(sw * sh)
        }
        heat.eraseColor(Color.TRANSPARENT)
        val hc = Canvas(heat)
        hc.save(); hc.scale(sw / w, sh / h)
        zombieHeat?.let { z ->
            if (lastBgK > 0f) {
                // 02/12 : le zombie du nouveau fond (tête vers 1330 × 750)
                val zl = lastBgDst.left + 1170f * lastBgK; val zt = lastBgDst.top + 630f * lastBgK
                hc.drawBitmap(z, null, RectF(zl, zt, zl + 320f * lastBgK, zt + 320f * lastBgK), heatPaint)
            }
        }
        if (now - lastFigureAt < 500L && lastFigureAlpha > 0.05f) figureBitmap?.let { f ->
            heatPaint.colorFilter = whiteHeat; heatPaint.alpha = (255 * lastFigureAlpha).toInt()
            // Michael reste caché derrière la tombe, même en vision thermique
            hc.save()
            if (android.os.Build.VERSION.SDK_INT >= 26 && !lastTomb.isEmpty) hc.clipOutRect(lastTomb)
            hc.drawBitmap(f, null, lastFigure, heatPaint)
            hc.restore()
            heatPaint.colorFilter = null; heatPaint.alpha = 255
        }
        hc.restore()
        heat.getPixels(heatPx, 0, sw, 0, 0, sw, sh)
        bmp.getPixels(thermPx, 0, sw, 0, 0, sw, sh)
        for (i in thermPx.indices) {
            val c = thermPx[i]
            val lum = ((c shr 16 and 0xFF) * 3 + (c shr 8 and 0xFF) * 6 + (c and 0xFF)) / 10
            val hot = (heatPx[i] ushr 24) and 0xFF
            thermPx[i] = thermLut[com.nuvio.tv.core.horreur.Horreur666.thermalLevel(lum, hot)]
        }
        bmp.setPixels(thermPx, 0, sw, 0, 0, sw, sh)
        // entrée / sortie en clignotant, comme le casque qui bascule
        val flick = com.nuvio.tv.core.horreur.Horreur666.thermalAlpha(p)
        if (flick < 1f) drawScene(canvas, w, h, now, t, driftX, driftY)
        thermPaint.alpha = (255 * flick).toInt()
        canvas.drawBitmap(bmp, null, RectF(0f, 0f, w, h), thermPaint)
        // lignes du viseur (comme la retouche de David)
        scanPaint.alpha = (34 * flick).toInt()
        var yy = 0f
        while (yy < h) { canvas.drawRect(0f, yy, w, yy + 1.5f, scanPaint); yy += 5f }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val now = System.currentTimeMillis()
        val t = (now - start) / 1000f
        // Petit décalage lent (évite de marquer l'écran).
        val driftX = sin(t / 37f) * w * 0.012f
        val driftY = sin(t / 53f) * h * 0.01f

        // 24/11 (David) : Predator : de temps en temps, quelques secondes en vision thermique
        val thermal = com.nuvio.tv.core.horreur.Horreur666.thermalVision(now - start)
        thermalNow = thermal != null && com.nuvio.tv.core.horreur.Horreur666.thermalAlpha(thermal) > 0.5f
        if (thermal != null) drawThermal(canvas, w, h, now, t, driftX, driftY, thermal)
        else drawScene(canvas, w, h, now, t, driftX, driftY)

        // Heure, date, météo.
        val d = Date(now)
        clockPaint.textSize = h * 0.13f
        if (thermalNow) {
            // vision thermique : l'heure en cyan, avec un léger dédoublement (affichage du casque)
            val keep = clockPaint.color
            val hhmm = SimpleDateFormat("HH:mm", Locale.FRANCE).format(d)
            clockPaint.color = Color.argb(110, 255, 60, 60)
            canvas.drawText(hhmm, w / 2 - h * 0.004f, h * 0.2f, clockPaint)
            clockPaint.color = Color.rgb(143, 232, 255)
            canvas.drawText(hhmm, w / 2 + h * 0.002f, h * 0.2f, clockPaint)
            clockPaint.color = keep
        } else
        canvas.drawText(SimpleDateFormat("HH:mm", Locale.FRANCE).format(d), w / 2, h * 0.2f, clockPaint)
        smallPaint.textSize = h * 0.033f
        val wx = weather?.let { "${it.tempC}°  ·  " } ?: ""
        canvas.drawText(wx + SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(d), w / 2, h * 0.27f, smallPaint)

        if (label.isNotBlank()) {
            labelPaint.textSize = h * 0.032f
            canvas.drawText("$label — reprends quand tu veux", w / 2, h * 0.93f, labelPaint)
        }
    }

    private fun centerCrop(b: Bitmap, dst: RectF): Rect {
        val target = dst.width() / dst.height()
        val src = b.width.toFloat() / b.height
        return if (src > target) {
            val cw = (b.height * target).toInt(); val x = (b.width - cw) / 2
            Rect(x, 0, x + cw, b.height)
        } else {
            val ch = (b.width / target).toInt(); val y = (b.height - ch) / 2
            Rect(0, y, b.width, y + ch)
        }
    }

    // 6/12 : zébrure ramifiée (tronc + branches), la même que sur l'entrée
    private fun makeBolt(w: Float, h: Float): Path {
        val p = Path()
        for (seg in com.nuvio.tv.core.horreur.Tempete666.bolt(rng)) {
            seg.forEachIndexed { j, (bx, by) -> if (j == 0) p.moveTo(bx * w, by * h) else p.lineTo(bx * w, by * h) }
        }
        return p
    }
}
