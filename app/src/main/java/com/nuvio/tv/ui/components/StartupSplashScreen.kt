package com.nuvio.tv.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R

private val Splash666Bg = Color(0xFF0C0F0E)

/** 666TVF (10/11) : l'ouverture est à l'écran (la morgue ne s'ouvre pas, le néon se tait dessous). */
object Splash666 {
    @Volatile var showing: Boolean = false
        set(v) { field = v; visible.value = v }
    /** 25/11 : même chose en état Compose : tant que le cinéma est là, l'accueil n'affiche pas son pentacle de chargement. */
    val visible = androidx.compose.runtime.mutableStateOf(false)
    /** À l'arrivée sur l'accueil : le curseur va sur le bouton mauve (une fois par ouverture). */
    @Volatile var focusHeroOnce: Boolean = true
}
/**
 * 23/11 (réparation 3) : LA bobine du cinéma, une seule pour toute l'appli. Démarrer quand elle tourne déjà
 * ne fait rien ; s'arrêter se fait toujours en fondu (jamais net).
 */
object Bobine666 {
    const val VOLUME = 0.7f
    // 25/11 (David : « garde la bobine qui s'arrête, et lance MH quand les portes sont ouvertes ; pas de fin de
    // bobine sur le son de MH ») : la bobine s'éteint en douceur PENDANT l'ouverture des portes (4,5 s), Machine
    // Head ne démarre qu'une fois les portes ouvertes (DOORS_MS) : jamais les deux en même temps.
    // 25/11 (David : « MH une seconde plus tôt ») : Machine Head part 1 s avant la fin de l'ouverture,
    // la bobine est éteinte pile à ce moment-là (jamais sa fin sur Machine Head)
    // 01/12 (David : « les portes, par quoi les remplacer ? » → « la brûlure, si c'est bien fait ») : plus de
    // portes (4,9 s). La bobine se bloque, l'image tremble et surchauffe, puis la pellicule BRÛLE : des trous
    // qui fondent et s'agrandissent, bord blanc-jaune, braise orange, bordure carbonisée ; l'Abattoir est derrière.
    const val CROSSFADE_MS = 700L
    /** La bobine se bloque (l'image tremble et surchauffe). */
    const val STALL_MS = 320L
    /** La pellicule brûle jusqu'à ce qu'il n'en reste rien. */
    const val BURN_MS = 1_650L
    /** Durée totale de la fin du cinéma (avant : portes, 4,9 s). */
    const val DOORS_MS = STALL_MS + BURN_MS
    /** Départ de Machine Head (depuis le début de la fermeture du cinéma) : quand la pellicule cède. */
    const val MH_AT_MS = STALL_MS + 900L

    /**
     * 27/11 (David, Rapport : Machine Head prêt en 1-13 ms, mais en bas il ne s'entend que ~2 s plus tard ;
     * en haut, sans barre de son, il part à l'heure) : la barre Majority met ~2 s à sortir un nouveau son.
     * Sur la Shield du bas, Machine Head est donc lancé 2 s plus tôt pour s'entendre au même moment.
     */
    const val SOUNDBAR_LEAD_MS = 2_000L

    /** Règle pure (testée) : départ de Machine Head selon la Shield (« Bas » = avec la barre de son). */
    fun mhAtMs(where: String): Long =
        if (where == "Bas") (MH_AT_MS - SOUNDBAR_LEAD_MS).coerceAtLeast(0L) else MH_AT_MS
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var player: android.media.MediaPlayer? = null
    private var vol = VOLUME

    /** Règle pure (testée) : volume du fondu de sortie à l'instant t (part du volume courant, descend jusqu'à 0). */
    fun fadeLevel(from: Float, tMs: Long, durationMs: Long): Float {
        if (durationMs <= 0 || tMs >= durationMs) return 0f
        if (tMs <= 0) return from
        // 24/11 (David : « encore trop sec ») : avant (cube) la bobine avait presque disparu en 1,5 s.
        // Maintenant courbe en cloche : elle reste présente au début, se mêle à Machine Head au milieu,
        // et s'éteint tout doucement (aucune cassure ni au début ni à la fin).
        val u = tMs.toFloat() / durationMs
        return (from * 0.5f * (1f + kotlin.math.cos(Math.PI.toFloat() * u))).coerceIn(0f, from)
    }

    fun start(context: android.content.Context) {
        if (player != null) return
        player = runCatching {
            android.media.MediaPlayer.create(context.applicationContext, R.raw.projecteur_666)?.apply {
                isLooping = false   // 75 s d'une traite
                setVolume(VOLUME, VOLUME)
                setOnCompletionListener { mp -> if (player === mp) player = null; runCatching { mp.release() } }
                start()
            }
        }.getOrNull()
        vol = VOLUME
    }

    /**
     * 27/11 (David : « Machine Head démarre 2 s après l'ouverture des portes », en bas avec la barre de son) :
     * quand plus rien ne joue, la sortie HDMI se met en veille et la barre met ~2 s à se réveiller pour le
     * son suivant. La bobine reste donc là, à un volume qu'on n'entend pas ([TAIL_LEVEL]), [tailMs] de plus :
     * la sortie reste éveillée et Machine Head sort tout de suite.
     */
    const val TAIL_LEVEL = 0.004f
    const val DOORS_TAIL_MS = 2_500L

    /** Règle pure (testée) : volume avec la traîne inaudible après le fondu (0 = on arrête). */
    fun tailLevel(from: Float, tMs: Long, durationMs: Long, tailMs: Long): Float {
        if (tailMs <= 0L) return fadeLevel(from, tMs, durationMs)
        if (tMs >= durationMs + tailMs) return 0f
        return maxOf(fadeLevel(from, tMs, durationMs), minOf(TAIL_LEVEL, from))
    }

    fun fadeOut(durationMs: Long, tailMs: Long = 0L) {
        val mp = player ?: return
        player = null
        val from = vol
        val t0 = android.os.SystemClock.uptimeMillis()
        val step = object : Runnable {
            override fun run() {
                val t = android.os.SystemClock.uptimeMillis() - t0
                val v = tailLevel(from, t, durationMs, tailMs)
                runCatching { mp.setVolume(v, v) }
                if (v <= 0f) { runCatching { mp.stop() }; runCatching { mp.release() } }
                else handler.postDelayed(this, 40L)
            }
        }
        handler.post(step)
    }
}

private val Blood666 = Color(0xFF4E1077)

// Positions sur l'image de la salle (16:9), en fraction de la largeur / hauteur.
// 14/11 : FrankenStream — Frank ado à la place du diable, le nom (vert « Franken », mauve « Stream ») à droite
private const val LOGO_X = 0.5250f
private const val LOGO_Y = 0.3444f
private const val LOGO_W = 0.1979f
private const val LOGO_RATIO = 1011f / 2000f
private const val FRANK_X = 0.3344f
private const val FRANK_Y = 0.3083f
private const val FRANK_W = 0.1823f
private const val FRANK_RATIO = 855f / 1100f
private val BloodGreen666 = Color(0xFF288C14)
// Gouttes : (x, haut) en fraction de l'écran, vert sous FRANKEN, mauve sous STREAM, décalage dans la boucle
private data class Drip666(val fx: Float, val fy: Float, val green: Boolean, val offset: Float)
private val DRIPS = listOf(
    Drip666(0.5724f, 0.4289f, true, 0f), Drip666(0.5476f, 0.4263f, true, 0.55f),
    Drip666(0.6543f, 0.4928f, false, 0.4f), Drip666(0.7012f, 0.4911f, false, 0.75f), Drip666(0.6226f, 0.4898f, false, 0.2f)
)
// Portes (image de la porte, 16:9) : bord gauche, milieu, bord droit, haut, bas.

/**
 * 04/12 (David : « on vire le cinéma et l'Abattoir ») : plus de salle, plus de pellicule. S'il faut charger :
 * écran noir et le médaillon de Riho qui tourne (seulement si ça dure plus d'une demi-seconde). Quand Frank
 * est prêt ([closing]) : court fondu vers le cimetière, et Machine Head part tout de suite.
 */
@Composable
fun StartupSplashScreen(
    profileColorHex: String?,
    profileBackgroundUrl: String?,
    backgroundCacheKey: String? = null,
    skipGradient: Boolean = false,
    brandWordmarkRes: Int? = null,
    modifier: Modifier = Modifier,
    closing: Boolean = false,
    onClosed: () -> Unit = {}
) {
    val context = LocalContext.current
    val onClosedNow by rememberUpdatedState(onClosed)
    LaunchedEffect(Unit) { runCatching { com.nuvio.tv.ui.screens.home.AbattoirSound666.preload(context) } }
    DisposableEffect(Unit) {
        Splash666.showing = true
        Splash666.focusHeroOnce = true
        onDispose { Splash666.showing = false }
    }
    // Riho n'apparaît que si le chargement dure (au-delà d'une demi-seconde)
    val riho = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(500L)
        riho.animateTo(1f, tween(250))
    }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(closing) {
        if (!closing) return@LaunchedEffect
        // Machine Head : en bas, la barre de son met ~2 s à se réveiller → aucun retard ajouté ; en haut non plus
        runCatching { com.nuvio.tv.ui.screens.home.AbattoirSound666.onDoorsOpening(context) }
        fade.animateTo(1f, tween(300, easing = LinearEasing))
        onClosedNow()
    }
    val transition = rememberInfiniteTransition(label = "riho666")
    val spin by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(6_000, easing = LinearEasing)),
        label = "spin"
    )
    // 6/12 (David : « on garde le sang vert et mauve qui goutte, comme au cinéma ») : les gouttes du nom
    val drip by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3_000, easing = LinearEasing)),
        label = "drip"
    )
    val pool = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pool.animateTo(1f, tween(8_000, easing = LinearEasing)) }
    Box(modifier = modifier.fillMaxSize().graphicsLayer { alpha = 1f - fade.value }.background(Color.Black)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = maxWidth
            val h = maxHeight
            // 04/12 (David) : le nom FrankenStream (Creepster, vert / mauve, comme au cinéma), bien centré, sans Frank
            val lw = w * 0.42f
            val lh = lw * (404f / 800f)
            Image(
                painter = painterResource(R.drawable.splash_logo_666),
                contentDescription = null,
                modifier = Modifier
                    .size(width = lw, height = lh)
                    .offset(x = (w - lw) / 2, y = (h - lh) / 2)
            )
            // le médaillon de Riho, sous le nom, s'il faut charger
            Image(
                painter = painterResource(R.drawable.riho_666),
                contentDescription = null,
                modifier = Modifier
                    .size(w * 0.11f)
                    .offset(x = w * 0.5f - w * 0.055f, y = h * 0.88f - w * 0.055f)
                    .graphicsLayer { rotationZ = spin; alpha = riho.value }
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val lw = w * 0.42f
            val lh = lw * (404f / 800f)
            val lx = (w - lw) / 2; val ly = (h - lh) / 2
            val bottom = ly + lh + h * 0.07f
            val r = w * 0.0051f
            // Sang vert qui goutte de FRANKEN, mauve de STREAM ; chaque goutte a sa flaque de la même couleur
            DRIPS_NOM.forEach { d ->
                val x = lx + lw * d.fx
                val top = ly + lh * d.fy
                val blood = if (d.green) BloodGreen666 else Blood666
                val ph = (drip + d.offset) % 1f
                val hit = if (ph >= 0.95f) 1f + 0.12f * kotlin.math.sin(((ph - 0.95f) / 0.05f) * Math.PI.toFloat()) else 1f
                val pr = r * (1.0f + 3.0f * pool.value) * hit
                val k = (d.fx * 97f) % 1f
                val pool666 = if (d.green) Color(0xFF12460A) else Color(0xFF34094F)
                drawOval(pool666.copy(alpha = 0.6f), Offset(x - pr * (1.15f + 0.3f * k), bottom - pr * 0.24f), Size(pr * 1.3f, pr * 0.48f))
                drawOval(pool666.copy(alpha = 0.6f), Offset(x - pr * 0.1f, bottom - pr * 0.26f), Size(pr * (1.1f + 0.4f * k), pr * 0.42f))
                drawOval(pool666.copy(alpha = 0.9f), Offset(x - pr * 0.8f, bottom - pr * 0.25f), Size(pr * 1.6f, pr * 0.46f))
                drawOval((if (d.green) Color(0xFF78FF5A) else Color(0xFF9B5CC4)).copy(alpha = 0.25f), Offset(x - pr * 0.45f, bottom - pr * 0.18f), Size(pr * 0.4f, pr * 0.1f))
                when {
                    ph < 0.45f -> {
                        val g = ph / 0.45f
                        drawCircle(blood, r * (0.4f + 0.6f * g), Offset(x, top + r * g))
                    }
                    ph < 0.95f -> {
                        val f = (ph - 0.45f) / 0.5f
                        val y = top + (bottom - top) * f * f
                        drawLine(blood.copy(alpha = 0.8f * (1f - f * 0.6f)), Offset(x, top), Offset(x, y - r), strokeWidth = r * 0.6f + 1f, cap = StrokeCap.Round)
                        drawOval(blood, Offset(x - r, y - r), Size(r * 2f, r * 2.4f))
                    }
                    else -> {
                        val f = (ph - 0.95f) / 0.05f
                        drawOval(blood.copy(alpha = 1f - f), Offset(x - r * (1f + f * 3f), bottom - r * 0.4f),
                            Size(r * 2f * (1f + f * 3f), r * 0.8f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = r * 0.4f))
                    }
                }
            }
        }
    }
}

// 6/12 : gouttes sous le nom (en fraction du nom : x, bas des lettres), mêmes places qu'au cinéma
private val DRIPS_NOM = listOf(
    Drip666(0.2395f, 0.475f, true, 0f), Drip666(0.1142f, 0.4606f, true, 0.55f),
    Drip666(0.6534f, 0.8347f, false, 0.4f), Drip666(0.8903f, 0.8251f, false, 0.75f), Drip666(0.4932f, 0.8178f, false, 0.2f)
)

/** 01/12 : un foyer de brûlure sur la pellicule (position, départ, portée, forme du bord). */
private data class BurnSeed(val fx: Float, val fy: Float, val delay: Float, val reach: Float, val phase: Float)
private val BURN_SEEDS = listOf(
    BurnSeed(0.52f, 0.40f, 0.00f, 1.10f, 0.0f),   // sur l'écran du cinéma, là où passe la lumière
    BurnSeed(0.30f, 0.62f, 0.22f, 0.70f, 1.7f),
    BurnSeed(0.76f, 0.24f, 0.35f, 0.65f, 3.1f),
    BurnSeed(0.68f, 0.78f, 0.45f, 0.55f, 4.4f)
)

/** 01/12 — règles pures (testées) de la brûlure de la pellicule. */
internal object BurnFilm666 {
    const val POINTS = 72
    const val BUBBLES = 34
    const val FLAMES = 46

    /** Hasard figé (le même à chaque image) entre 0 et 1. */
    fun rnd(a: Int, b: Int): Float {
        val x = kotlin.math.sin(a * 12.9898 + b * 78.233) * 43758.5453
        return (x - kotlin.math.floor(x)).toFloat()
    }

    /** Vacillement d'une flamme : facteur entre 0,6 et 1,4. */
    fun flicker(t: Float, i: Int): Float =
        (1f + 0.25f * kotlin.math.sin(t + i * 1.7f) + 0.15f * kotlin.math.sin(t * 2.3f + i * 0.9f)).coerceIn(0.6f, 1.4f)

    /** Rayon d'un foyer (fraction de la diagonale de l'écran) à l'instant b (0 → 1) de la brûlure. */
    fun radius(b: Float, delay: Float, reach: Float): Float {
        if (b <= delay) return 0f
        val u = ((b - delay) / (1f - delay)).coerceIn(0f, 1f)
        return reach * u * u * (0.35f + 0.65f * u)
    }

    /** Bord irrégulier et vivant (la braise ronge la pellicule) : facteur autour de 1 (entre 0,78 et 1,22). */
    fun edge(a: Float, phase: Float, t: Float): Float =
        1f + 0.11f * kotlin.math.sin(3f * a + phase + 0.6f * t) +
            0.07f * kotlin.math.sin(7f * a + 2f * phase - 1.3f * t) +
            0.04f * kotlin.math.sin(13f * a + 3f * phase + 2.1f * t)
}
