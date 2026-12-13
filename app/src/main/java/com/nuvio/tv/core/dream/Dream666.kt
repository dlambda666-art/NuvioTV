package com.nuvio.tv.core.dream

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.view.View
import com.nuvio.tv.R
import com.nuvio.tv.core.tools.Clock666
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ce que l'écran de veille affiche : le programme (épisodes avec la cloche, galas) et ce que tu regardais.
 * Rempli par Frank, lu par l'écran de veille.
 */
object Dream666Data {
    private const val PREFS = "666tv_veille"

    fun save(context: Context, label: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("label", label.orEmpty()).apply()
    }

    fun label(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("label", "").orEmpty()

    /** Programme : « instant|nom » par ligne (3 au plus). */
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
}

/**
 * 666TV : écran de veille « cimetière » (Paramètres de la Shield → Écran de veille).
 * 12/12 (David : « image fixe, mais le nôtre, le cimetière, avec une petite différence avec l'accueil ») :
 * le cimetière en image fixe, un peu plus sombre que l'accueil, avec la grande horloge verte, la date et la météo,
 * la plaque PROGRAMME et ce que tu regardais. Redessiné une fois par minute seulement (l'heure), et décalé de
 * quelques pixels à chaque fois pour ne pas marquer l'écran. Plus de neige, d'orage, de spectres ni de voix.
 */
class Dream666Service : DreamService() {
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        setContentView(Dream666View(this))
    }

    override fun onDreamingStopped() {
        super.onDreamingStopped()
        // en sortant de la veille, on revient dans Frank (jamais sur l'appli restée derrière), sauf pendant un film
        if (!com.nuvio.tv.core.tools.Announce666.inPlayer()) {
            runCatching { com.nuvio.tv.core.wake.WakeLaunch666.launchApp(this) }
        }
    }
}

/** Les 4 tueurs : centre x, pied y, hauteur (fractions de l'écran), entre les tombes du cimetière. */
private val TUEURS = listOf(
    floatArrayOf(0.215f, 0.66f, 0.27f), floatArrayOf(0.37f, 0.65f, 0.27f),
    floatArrayOf(0.575f, 0.575f, 0.17f), floatArrayOf(0.74f, 0.60f, 0.15f)
)

private class Dream666View(context: Context) : View(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val opts = BitmapFactory.Options().apply { inScaled = false; inPreferredConfig = Bitmap.Config.RGB_565 }
    private val bg: Bitmap? = runCatching { BitmapFactory.decodeResource(resources, R.drawable.bg_cimetiere_666, opts) }.getOrNull()
    private val programme = Dream666Data.programme(context)
    private val plaque: Bitmap? = if (programme.isEmpty()) null else runCatching {
        BitmapFactory.decodeResource(resources, R.drawable.frame_plaque_666, BitmapFactory.Options().apply { inScaled = false })
    }.getOrNull()
    // 12/12 (David : « mets aussi les tuyaux du sol en vert, et les 4 tueurs en fixe ») : les câbles du sol
    // allumés en vert (lumière ajoutée) et les 4 silhouettes debout entre les tombes, toujours là, immobiles
    private val argb = BitmapFactory.Options().apply { inScaled = false }
    private val cables: Bitmap? = runCatching { BitmapFactory.decodeResource(resources, R.drawable.cables_eclair_666, argb) }.getOrNull()
    private val tueurs: List<Bitmap?> = listOf(R.drawable.tueur_666_0, R.drawable.tueur_666_1, R.drawable.tueur_666_2, R.drawable.tueur_666_3)
        .map { id -> runCatching { BitmapFactory.decodeResource(resources, id, argb) }.getOrNull() }
    private val cablePaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD); alpha = 255
    }
    private val label = Dream666Data.label(context)
    private var weather: Clock666.Weather? = null
    private var minute = 0L

    private val creepster: Typeface? = runCatching { androidx.core.content.res.ResourcesCompat.getFont(context, R.font.creepster_666) }.getOrNull()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val veil = Paint().apply { color = Color.argb(115, 0, 0, 0) }
    private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(91, 227, 107); typeface = creepster ?: Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER; setShadowLayer(18f, 0f, 0f, Color.rgb(31, 175, 58))
    }
    private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(205, 205, 205); textAlign = Paint.Align.CENTER; setShadowLayer(10f, 0f, 3f, Color.BLACK)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(91, 227, 107); typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER; setShadowLayer(10f, 0f, 3f, Color.BLACK)
    }
    private val plaqueTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0xC2, 0x7B, 0xFF); textAlign = Paint.Align.CENTER
        typeface = creepster; setShadowLayer(10f, 0f, 0f, Color.rgb(0x9B, 0x30, 0xD9))
    }
    private val plaqueWhenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0x4C, 0xC3, 0x6B); setShadowLayer(6f, 0f, 0f, Color.argb(160, 0x4C, 0xC3, 0x6B))
    }
    private val plaqueNamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(235, 235, 235) }
    private val plaqueFill = Paint().apply { color = Color.argb(225, 8, 8, 10) }

    private val tick = object : Runnable {
        override fun run() {
            minute++
            invalidate()
            val now = System.currentTimeMillis()
            handler.postDelayed(this, 60_000L - now % 60_000L + 200L)   // au changement de minute
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        handler.post(tick)
        Thread {
            val w = runCatching { Clock666.weather() }.getOrNull()
            handler.post { weather = w; invalidate() }
        }.apply { isDaemon = true }.start()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        // quelques pixels de décalage par minute : rien ne reste au même endroit (pas de marque sur l'écran)
        val dx = ((minute % 7) - 3) * w * 0.003f
        val dy = (((minute / 7) % 5) - 2) * h * 0.003f
        canvas.drawColor(Color.BLACK)
        bg?.let { b ->
            val dst = RectF(-w * 0.012f + dx, -h * 0.012f + dy, w * 1.012f + dx, h * 1.012f + dy)
            canvas.drawBitmap(b, centerCrop(b, dst), dst, paint)
        }
        canvas.drawRect(0f, 0f, w, h, veil)   // la veille : le cimetière plus sombre que l'accueil
        // 13/12 (David : « harmoniser la chose ») : exactement comme l'accueil — une couche pleine + une à 35 %
        cables?.let {
            val r = RectF(-w * 0.012f + dx, -h * 0.012f + dy, w * 1.012f + dx, h * 1.012f + dy)
            cablePaint.alpha = 255; canvas.drawBitmap(it, null, r, cablePaint)
            cablePaint.alpha = 89; canvas.drawBitmap(it, null, r, cablePaint)
        }
        for ((i, spot) in TUEURS.withIndex()) {
            val b = tueurs.getOrNull(i) ?: continue
            val th = spot[2] * h; val tw = th * b.width / b.height
            val cx = spot[0] * w + dx; val bottom = spot[1] * h + dy
            canvas.drawBitmap(b, null, RectF(cx - tw / 2, bottom - th, cx + tw / 2, bottom), paint)
        }
        drawProgramme(canvas, w, h, dx, dy)
        val d = Date()
        clockPaint.textSize = h * 0.13f
        canvas.drawText(SimpleDateFormat("HH:mm", Locale.FRANCE).format(d), w / 2 + dx, h * 0.2f + dy, clockPaint)
        smallPaint.textSize = h * 0.033f
        val wx = weather?.let { "${it.tempC}°  ·  " } ?: ""
        canvas.drawText(wx + SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(d), w / 2 + dx, h * 0.27f + dy, smallPaint)
        if (label.isNotBlank()) {
            labelPaint.textSize = h * 0.032f
            canvas.drawText("$label — reprends quand tu veux", w / 2 + dx, h * 0.93f + dy, labelPaint)
        }
    }

    private fun drawProgramme(canvas: Canvas, w: Float, h: Float, dx: Float, dy: Float) {
        val pl = plaque ?: return
        val pw = w * 0.29f; val ph = pw * pl.height / pl.width
        val px = w * 0.69f + dx; val py = h * 0.04f + dy
        canvas.drawRect(px + pw * 0.05f, py + ph * 0.06f, px + pw * 0.95f, py + ph * 0.77f, plaqueFill)
        canvas.drawBitmap(pl, null, RectF(px, py, px + pw, py + ph), paint)
        plaqueTitlePaint.textSize = ph * 0.12f
        canvas.drawText("PROGRAMME", px + pw / 2, py + ph * 0.2f, plaqueTitlePaint)
        val fs = ph * 0.068f
        plaqueWhenPaint.textSize = fs; plaqueNamePaint.textSize = fs
        val x0 = px + pw * 0.075f; val x1 = x0 + fs * 7.8f; val maxW = px + pw * 0.93f - x1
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
}
