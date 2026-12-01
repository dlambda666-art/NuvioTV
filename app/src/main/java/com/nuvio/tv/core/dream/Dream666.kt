package com.nuvio.tv.core.dream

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
        setContentView(Dream666View(this))
    }
}

// 01/12 (David : la neige du fond partait vers la gauche, celle de Frank vers la droite) : le fond est
// dessiné en miroir ; la lune passe donc de 1137 à 1920 − 1137 = 783 dans l'image.
private const val BG_W = 1920f
private const val MOON_X = BG_W - 1137f
private const val MOON_Y = 163f

private class Dream666View(context: Context) : View(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val rng = Random(System.currentTimeMillis())
    private val light = Light666.active
    private val frameMs = if (light) 66L else 33L

    private val bg: Bitmap? = runCatching {
        val raw = BitmapFactory.decodeResource(resources, R.drawable.bg_cimetiere_666, BitmapFactory.Options().apply { inScaled = false })
        // 01/12 : en miroir (la tempête du fond souffle maintenant vers la droite, comme la neige)
        val m = android.graphics.Matrix().apply { preScale(-1f, 1f) }
        Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also { if (it !== raw) raw.recycle() }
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
        color = Color.rgb(240, 245, 255); style = Paint.Style.STROKE; strokeWidth = 4f
        strokeJoin = Paint.Join.ROUND; setShadowLayer(24f, 0f, 0f, Color.rgb(170, 190, 255))
    }

    private val start = System.currentTimeMillis()
    private var nextBolt = start + 6_000L + rng.nextLong(8_000L)
    private var boltAt = 0L
    private var bolt: Path? = null
    // Nuages sombres qui filent en haut du ciel.
    private val clouds = List(9) { floatArrayOf(rng.nextFloat() * 1.3f, 0.03f + rng.nextFloat() * 0.25f, 0.12f + rng.nextFloat() * 0.18f, 0.6f + rng.nextFloat() * 0.8f) }
    private val puffs = List(14) { floatArrayOf(rng.nextFloat(), 0.62f + rng.nextFloat() * 0.38f, 0.15f + rng.nextFloat() * 0.25f, 0.2f + rng.nextFloat() * 0.8f) }

    // ---- 20/11 : lune rouge (dans le fond), cachée de temps en temps par un nuage qui passe ----
    // 01/12 (David) : ce nuage uniquement : le nuage de visages de Vampire, vous avez dit vampire ?, à peine visible
    private val cloudBitmaps: List<Bitmap> = listOf(R.drawable.nuage_vampire_666).mapNotNull { res ->
        runCatching { BitmapFactory.decodeResource(resources, res, BitmapFactory.Options().apply { inScaled = false }) }.getOrNull()
    }
    private val cloudPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var cloudStart = start + 5_000L
    private var cloudDuration = 16_000L
    private var cloudSprite = 0
    private var cloudToLeft = false
    private var lastHalfPass = 0L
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
    private val figureBitmap: Bitmap? = runCatching {
        BitmapFactory.decodeResource(resources, R.drawable.silhouette_666, BitmapFactory.Options().apply { inScaled = false })
    }.getOrNull()
    private val figureDim = android.graphics.LightingColorFilter(0xC8C8C8, 0)

    /** The Thing : tempête de neige, toutes les nuits (23/11 : fond enneigé de David). */
    private val snowNight = com.nuvio.tv.core.horreur.Horreur666.snowNight(System.currentTimeMillis() / 86_400_000L)
    private val flakes = List(if (Light666.active) 90 else 170) { floatArrayOf(rng.nextFloat(), rng.nextFloat(), 0.4f + rng.nextFloat() * 0.6f, rng.nextFloat() * 6.28f) }
    private val snowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private fun drawSnow(canvas: Canvas, t: Float, w: Float, h: Float) {
        if (!snowNight) return
        for (f in flakes) {
            val sp = f[2]
            val y = ((f[1] + t * 0.12f * sp) % 1.05f) * h
            val x = ((f[0] + t * 0.11f * sp + sin(t * 1.3f + f[3]) * 0.01f) % 1f + 1f) % 1f * w   // vent du blizzard
            snowPaint.alpha = (110 + 120 * sp).toInt()
            canvas.drawCircle(x, y, 1.8f + 3.6f * sp, snowPaint)
        }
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

    /** Nuage devant la lune (coordonnées de l'image du fond : lune en 1137 × 163, rayon 52). */
    private fun drawMoonCloud(canvas: Canvas, now: Long, dst: RectF, scale: Float) {
        val moonX0 = dst.left + MOON_X * scale
        val moonY0 = dst.top + MOON_Y * scale
        moonPos.set(moonX0, moonY0); moonScale = scale
        if (cloudBitmaps.isEmpty()) { moonUncovered = 1f; drawMoonGlow(canvas, now, moonX0, moonY0, scale); return }
        if (now >= cloudStart + cloudDuration) {
            cloudStart = now + 12_000L + rng.nextLong(18_000L)
            cloudDuration = 14_000L + rng.nextLong(8_000L)
            cloudSprite = rng.nextInt(cloudBitmaps.size)
            cloudToLeft = rng.nextBoolean()
        }
        if (now < cloudStart) { moonUncovered = 1f; drawMoonGlow(canvas, now, moonX0, moonY0, scale); return }
        val bmp = cloudBitmaps[cloudSprite]
        val p = ((now - cloudStart).toFloat() / cloudDuration).coerceIn(0f, 1f)
        val moonX = dst.left + MOON_X * scale
        val moonY = dst.top + MOON_Y * scale
        val cw = bmp.width * scale
        val ch = bmp.height * scale
        val travel = 900f * scale
        val from = if (cloudToLeft) moonX + travel else moonX - travel
        val to = if (cloudToLeft) moonX - travel else moonX + travel
        val cx = from + (to - from) * p
        // 23/11 : quand le nuage cache la lune, la silhouette (dé)apparaît derrière la tombe du milieu
        if (p >= 0.5f && lastHalfPass != cloudStart) { lastHalfPass = cloudStart; cloudPasses++; figureChangedAt = now }
        val fade = minOf(1f, p * 6f, (1f - p) * 6f)
        // 01/12 : la lune brille plus quand le nuage la découvre (et éclaire la scène, voir drawMoonLight)
        moonUncovered = com.nuvio.tv.core.horreur.Horreur666.moonUncovered(cx - moonX, cw, fade)
        drawMoonGlow(canvas, now, moonX, moonY, scale)
        // 01/12 : les visages se devinent à peine (avant : nuage plein, alpha 200)
        cloudPaint.alpha = (CLOUD_ALPHA * fade).toInt()
        canvas.drawBitmap(bmp, null, RectF(cx - cw / 2, moonY - ch / 2, cx + cw / 2, moonY + ch / 2), cloudPaint)
    }

    // ---- 01/12 (David) : lune rouge plus étincelante, qui éclaire la scène quand les nuages la découvrent ----
    private val CLOUD_ALPHA = 150
    private val moonPos = android.graphics.PointF()
    private var moonScale = 0f
    private var moonUncovered = 1f
    private val moonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (android.os.Build.VERSION.SDK_INT >= 29) blendMode = android.graphics.BlendMode.PLUS
        else xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD)
    }
    private fun drawMoonGlow(canvas: Canvas, now: Long, mx: Float, my: Float, scale: Float) {
        val t = (now - start) / 1000f
        val tw = com.nuvio.tv.core.horreur.Horreur666.moonTwinkle(t)
        val u = moonUncovered
        val r = 52f * scale
        // halo rouge qui respire
        val halo = r * (3.4f + 0.5f * tw)
        moonPaint.shader = android.graphics.RadialGradient(mx, my, halo,
            intArrayOf(Color.argb((150 * u).toInt(), 255, 70, 50), Color.argb((60 * u).toInt(), 200, 20, 20), Color.TRANSPARENT),
            floatArrayOf(0.25f, 0.55f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(mx, my, halo, moonPaint)
        moonPaint.shader = null
        // éclat : quatre fines branches qui scintillent
        val a = (u * (90 + 120 * tw)).toInt().coerceIn(0, 255)
        if (a > 8) {
            moonPaint.color = Color.argb(a, 255, 150, 130)
            moonPaint.strokeWidth = 1.6f * (1f + scale)
            val len = r * (2.2f + 1.4f * tw)
            canvas.drawLine(mx - len, my, mx + len, my, moonPaint)
            canvas.drawLine(mx, my - len * 0.8f, mx, my + len * 0.8f, moonPaint)
            moonPaint.alpha = a / 2
            val d = len * 0.45f
            canvas.drawLine(mx - d, my - d, mx + d, my + d, moonPaint)
            canvas.drawLine(mx - d, my + d, mx + d, my - d, moonPaint)
        }
    }

    /** La lumière rouge de la lune sur le cimetière (plus forte quand aucun nuage ne la cache). */
    private fun drawMoonLight(canvas: Canvas, w: Float, h: Float, now: Long) {
        if (moonScale <= 0f) return
        val tw = com.nuvio.tv.core.horreur.Horreur666.moonTwinkle((now - start) / 1000f)
        val a = (moonUncovered * (34 + 10 * tw)).toInt()
        if (a <= 2) return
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
    private val ghostPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (android.os.Build.VERSION.SDK_INT >= 29) blendMode = android.graphics.BlendMode.PLUS
        else xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD)
    }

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
            android.media.MediaPlayer.create(context, R.raw.voix_spectre_666)?.apply {
                setVolume(1f, 1f)
                setOnCompletionListener { it.release() }
                start()
            }
        }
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
    override fun onDetachedFromWindow() { handler.removeCallbacks(tick); super.onDetachedFromWindow() }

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
            boltAt = now; nextBolt = now + 9_000L + rng.nextLong(16_000L); bolt = makeBolt(w, h)
        }
        val sinceBolt = now - boltAt
        val flash = if (boltAt > 0 && sinceBolt < 700) (1f - sinceBolt / 700f) else 0f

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
            val window = RectF(left + fw * 0.2381f, top + fh * 0.2456f, left + fw * 0.7651f, top + fh * 0.7379f)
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
            val x = ((c[0] + t * 0.06f * c[3]) % 1.6f - 0.3f) * w
            val y = c[1] * h
            val r = c[2] * w
            fogPaint.shader = android.graphics.RadialGradient(
                x, y, r, Color.argb(if (light) 55 else 85, 40, 44, 52), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            canvas.drawOval(x - r * 1.6f, y - r * 0.55f, x + r * 1.6f, y + r * 0.55f, fogPaint)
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
            paint.color = Color.WHITE; paint.alpha = (90 * flash).toInt(); canvas.drawRect(0f, 0f, w, h, paint)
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
                // 01/12 : fond en miroir → le zombie est passé de 1150 à 1920 − 1150 − 320 = 450
                val zl = lastBgDst.left + (BG_W - 1150f - 320f) * lastBgK; val zt = lastBgDst.top + 640f * lastBgK
                hc.save(); hc.scale(-1f, 1f, zl + 160f * lastBgK, 0f)
                hc.drawBitmap(z, null, RectF(zl, zt, zl + 320f * lastBgK, zt + 320f * lastBgK), heatPaint)
                hc.restore()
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

    private fun makeBolt(w: Float, h: Float): Path {
        val p = Path()
        var x = w * (0.1f + rng.nextFloat() * 0.8f); var y = 0f
        p.moveTo(x, y)
        while (y < h * 0.42f) {
            x += (rng.nextFloat() - 0.5f) * w * 0.05f
            y += h * (0.03f + rng.nextFloat() * 0.04f)
            p.lineTo(x, y)
        }
        return p
    }
}
