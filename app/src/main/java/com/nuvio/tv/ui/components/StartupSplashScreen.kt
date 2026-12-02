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
 * 666TVF (10/11) : l'ouverture « cinéma ». Une salle abandonnée aux sièges mauves ; sur l'écran, le
 * diable projeté (yeux jaunes qui pulsent) et le logo 666TVF qui goutte du sang mauve ; la lumière du
 * projecteur vacille, la bobine cliquette ; le pentagramme tourne pendant le chargement.
 * Quand l'appli est prête ([closing]) : fondu vers la porte, qui s'ouvre lentement sur la boucherie
 * pendant que la bobine baisse doucement, puis [onClosed].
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
    val density = LocalDensity.current
    val context = LocalContext.current
    val onClosedNow by rememberUpdatedState(onClosed)
    LaunchedEffect(Unit) { runCatching { com.nuvio.tv.ui.screens.home.AbattoirSound666.preload(context) } }
    DisposableEffect(Unit) {
        Splash666.showing = true
        Splash666.focusHeroOnce = true
        onDispose { Splash666.showing = false }
    }

    // --- Son : la bobine du projecteur tourne tant que la salle est à l'écran ---
    // 23/11 (réparation 3) : une seule bobine pour tout Frank (Bobine666) : jamais deux à la fois, jamais
    // coupée net ; à l'ouverture des portes elle s'efface pendant que Machine Head monte (fondu croisé).
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        Bobine666.start(context)
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) Bobine666.fadeOut(300)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            Bobine666.fadeOut(800)
        }
    }

    // --- La lumière du projecteur vacille (avec de temps en temps une baisse, vieille bobine) ---
    var flicker by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val r = java.util.Random(6)
        var v = 0f
        while (true) {
            v = v * 0.7f + 0.3f * (r.nextFloat() * 0.06f)
            flicker = if (r.nextFloat() < 0.025f) 0.16f else v
            kotlinx.coroutines.delay(80)
        }
    }

    // --- Fermeture : la bobine se bloque, puis la pellicule brûle (01/12, à la place des portes) ---
    val stall = remember { Animatable(0f) }
    val burn = remember { Animatable(0f) }
    val finalFade = remember { Animatable(0f) }
    // 13/11 : les flaques sous les gouttes grandissent doucement (comme dans l'abattoir)
    val pool = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pool.animateTo(1f, tween(12_000, easing = LinearEasing)) }
    LaunchedEffect(closing) {
        if (!closing) return@LaunchedEffect
        // la bobine s'arrête avec la pellicule (traîne inaudible : la barre de son reste éveillée pour Machine Head)
        Bobine666.fadeOut(Bobine666.CROSSFADE_MS, tailMs = Bobine666.DOORS_TAIL_MS)
        launch {
            kotlinx.coroutines.delay(Bobine666.mhAtMs(com.nuvio.tv.core.tools.Net666.whereAmI()))
            runCatching { com.nuvio.tv.ui.screens.home.AbattoirSound666.onDoorsOpening(context) }
        }
        stall.animateTo(1f, tween(Bobine666.STALL_MS.toInt(), easing = LinearEasing))
        // lente au début (une bulle qui fond), puis tout part d'un coup, comme une vraie pellicule
        burn.animateTo(1f, tween(Bobine666.BURN_MS.toInt(), easing = androidx.compose.animation.core.CubicBezierEasing(0.55f, 0f, 0.85f, 0.6f)))
        finalFade.snapTo(1f)
        onClosedNow()
    }

    val transition = rememberInfiniteTransition(label = "cinema666")
    val eyes by transition.animateFloat(
        initialValue = 0.7f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eyes"
    )
    val spin by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(6_000, easing = LinearEasing)),
        label = "spin"
    )
    val drip by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3_000, easing = LinearEasing)),
        label = "drip"
    )

    // Tout s'efface à la fin de l'ouverture des portes : l'accueil (la boucherie) est dessous.
    val fadeOut = finalFade.value
    // 11/11 : une fois la porte affichée, plus de fond plein : l'embrasure laisse voir le VRAI accueil
    Box(modifier = modifier.fillMaxSize().graphicsLayer {
        alpha = 1f - fadeOut
        // 01/12 : pour percer la pellicule (les trous laissent voir l'Abattoir, juste dessous)
        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
    }.background(Splash666Bg)) {
        // ---------------- La salle ----------------
        // 01/12 : la bobine se bloque : l'image saute (cadre qui glisse) et surchauffe
        val st = stall.value
        Box(Modifier.fillMaxSize().graphicsLayer {
            val jam = if (burn.value > 0f) 1f else st
            translationY = size.height * 0.018f * jam * kotlin.math.sin(jam * 7f * Math.PI.toFloat())
        }) {
            Image(
                painter = painterResource(R.drawable.cinema_bg_666),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val w = maxWidth
                val h = maxHeight
                // Frank ado projeté sur l'écran (à la place du diable)
                Image(
                    painter = painterResource(R.drawable.frank_ado_666),
                    contentDescription = null,
                    modifier = Modifier
                        .size(width = w * FRANK_W, height = w * FRANK_W * FRANK_RATIO)
                        .offset(x = w * FRANK_X, y = h * FRANK_Y)
                )
                // Le nom FrankenStream projeté sur l'écran
                Image(
                    painter = painterResource(R.drawable.splash_logo_666),
                    contentDescription = stringResource(R.string.cd_nuvio_logo),
                    modifier = Modifier
                        .size(width = w * LOGO_W, height = w * LOGO_W * LOGO_RATIO)
                        .offset(x = w * LOGO_X, y = h * LOGO_Y)
                )
                // 28/11 (David) : le médaillon de Riho (sa chatte, son nom en runes) qui tourne : c'est le « chargement » (avant : bouclier viking, pentagramme)
                Image(
                    painter = painterResource(R.drawable.riho_666),
                    contentDescription = null,
                    modifier = Modifier
                        .size(w * 0.172f)   // 28/11 : médaillon de Riho, même taille que sur l'image de lancement (330 px)
                        .offset(x = w * 0.5f - w * 0.086f, y = h * 0.835f - w * 0.086f)
                        .graphicsLayer { rotationZ = spin }
                )
            }
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                // Sang vert qui goutte de FRANKEN, mauve de STREAM ; chaque goutte a sa flaque de la même couleur
                DRIPS.forEach { d ->
                    val fx = d.fx; val top = h * d.fy; val offset = d.offset
                    val blood = if (d.green) BloodGreen666 else Blood666
                    val ph = (drip + offset) % 1f
                    val x = w * fx
                    val bottom = h * 0.60f
                    val r = w * 0.0024f
                    // La flaque : elle grandit avec le temps et gonfle un peu à chaque goutte qui tombe
                    val hit = if (ph >= 0.95f) 1f + 0.12f * kotlin.math.sin(((ph - 0.95f) / 0.05f) * Math.PI.toFloat()) else 1f
                    val pr = r * (1.0f + 3.0f * pool.value) * hit
                    // forme irrégulière : trois taches qui se chevauchent, sang sombre, petit reflet
                    val k = (fx * 97f) % 1f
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
                                Size(r * 2f * (1f + f * 3f), r * 0.8f), style = Stroke(width = r * 0.4f))
                        }
                    }
                }
            }
            // Le projecteur qui vacille
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = flicker)))
        }

        // ---------------- La pellicule brûle ----------------
        val heat = (if (burn.value > 0f) 1f else st)
        if (heat > 0f) Canvas(Modifier.fillMaxSize()) {
            // surchauffe : l'image jaunit et blanchit autour de la lampe
            drawRect(
                brush = Brush.radialGradient(
                    listOf(Color(0xFFFFE6A0).copy(alpha = 0.35f * heat), Color(0xFFFF9A2E).copy(alpha = 0.12f * heat), Color.Transparent),
                    center = Offset(size.width * BURN_SEEDS[0].fx, size.height * BURN_SEEDS[0].fy), radius = size.width * 0.45f
                ),
                blendMode = BlendMode.Plus
            )
        }
        if (burn.value > 0f) Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            val b = burn.value
            val wobble = drip * 6.283f
            val paths = BURN_SEEDS.mapNotNull { seed ->
                val r = BurnFilm666.radius(b, seed.delay, seed.reach) * kotlin.math.hypot(w, h)
                if (r <= 0f) null else seed to r
            }
            fun blob(seed: BurnSeed, r: Float): androidx.compose.ui.graphics.Path {
                val path = androidx.compose.ui.graphics.Path()
                val cx = w * seed.fx; val cy = h * seed.fy
                for (i in 0..BurnFilm666.POINTS) {
                    val a = i * 6.283f / BurnFilm666.POINTS
                    val rr = r * BurnFilm666.edge(a, seed.phase, wobble)
                    val x = cx + rr * kotlin.math.cos(a); val y = cy + rr * kotlin.math.sin(a)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close(); return path
            }
            val diag = kotlin.math.hypot(w, h)
            // 02/12 (exemple de David) : avant de percer, l'émulsion BOUT : des bulles qui gonflent autour du foyer
            BURN_SEEDS.forEachIndexed { si, seed ->
                val front = BurnFilm666.radius(b, (seed.delay - 0.12f).coerceAtLeast(0f), seed.reach) * diag
                if (front <= 0f) return@forEachIndexed
                val hole = BurnFilm666.radius(b, seed.delay, seed.reach) * diag
                val cx = w * seed.fx; val cy = h * seed.fy
                for (k in 0 until BurnFilm666.BUBBLES) {
                    val a = BurnFilm666.rnd(si, k) * 6.283f
                    val d = hole * 1.02f + (front * 1.25f + w * 0.025f - hole) * BurnFilm666.rnd(si, k + 100)
                    if (d <= hole * 1.02f) continue
                    val grow = (BurnFilm666.rnd(si, k + 200) * 0.7f + 0.3f) * (front / (diag * seed.reach)).coerceIn(0.25f, 1f)
                    val br = w * (0.004f + 0.02f * BurnFilm666.rnd(si, k + 300) * BurnFilm666.rnd(si, k + 400)) * grow * 1.6f
                    val bx = cx + d * kotlin.math.cos(a); val by = cy + d * kotlin.math.sin(a)
                    drawCircle(Color(0xCC1A0C05), br, Offset(bx, by))
                    drawCircle(Color(0xFFFF8A2A).copy(alpha = 0.35f), br * 0.82f, Offset(bx, by), blendMode = BlendMode.Plus)
                    drawCircle(Color.White.copy(alpha = 0.75f), br, Offset(bx, by), style = androidx.compose.ui.graphics.drawscope.Stroke(width = (br * 0.12f).coerceAtLeast(1f)))
                    drawCircle(Color.White.copy(alpha = 0.9f), br * 0.18f, Offset(bx - br * 0.4f, by - br * 0.4f))
                }
            }
            // 1) la pellicule fondue autour des trous : noir carbonisé, puis la braise orange, puis le bord blanc
            paths.forEach { (seed, r) -> drawPath(blob(seed, r * 1.18f + w * 0.014f), Color(0xFF140904).copy(alpha = 0.95f)) }
            paths.forEach { (seed, r) -> drawPath(blob(seed, r * 1.07f + w * 0.006f), Color(0xFFFF7A12).copy(alpha = 0.85f), blendMode = BlendMode.Plus) }
            paths.forEach { (seed, r) -> drawPath(blob(seed, r * 1.025f + w * 0.002f), Color(0xFFFFF0B8)) }
            // 2) les trous : on voit l'Abattoir à travers
            paths.forEach { (seed, r) -> drawPath(blob(seed, r), Color.Black, blendMode = BlendMode.Clear) }
            // 3) 02/12 : les flammes qui lèchent le bord (montent vers le haut, vacillent)
            paths.forEach { (seed, r) ->
                val si = BURN_SEEDS.indexOf(seed)
                val cx = w * seed.fx; val cy = h * seed.fy
                for (k in 0 until BurnFilm666.FLAMES) {
                    val a = (k + BurnFilm666.rnd(si, k + 500) * 0.8f) * 6.283f / BurnFilm666.FLAMES
                    val rr = r * BurnFilm666.edge(a, seed.phase, wobble) * 1.05f + w * 0.006f
                    val bx = cx + rr * kotlin.math.cos(a); val by = cy + rr * kotlin.math.sin(a)
                    // vers l'extérieur, tiré vers le haut (la chaleur monte)
                    var dx = kotlin.math.cos(a); var dy = kotlin.math.sin(a) - 1.1f
                    val n = kotlin.math.hypot(dx, dy).coerceAtLeast(0.001f); dx /= n; dy /= n
                    val flick = BurnFilm666.flicker(drip * 6.283f * 3f, si * 31 + k)
                    val len = w * (0.018f + 0.05f * BurnFilm666.rnd(si, k + 600)) * flick * (0.6f + 0.8f * b)
                    val half = w * (0.006f + 0.008f * BurnFilm666.rnd(si, k + 700))
                    val px = -dy; val py = dx
                    val tipX = bx + dx * len + px * len * 0.25f * (flick - 1f); val tipY = by + dy * len + py * len * 0.25f * (flick - 1f)
                    val flame = androidx.compose.ui.graphics.Path().apply {
                        moveTo(bx + px * half, by + py * half)
                        quadraticTo(bx + dx * len * 0.55f + px * half * 1.2f, by + dy * len * 0.55f + py * half * 1.2f, tipX, tipY)
                        quadraticTo(bx + dx * len * 0.55f - px * half * 1.2f, by + dy * len * 0.55f - py * half * 1.2f, bx - px * half, by - py * half)
                        close()
                    }
                    drawPath(
                        flame,
                        Brush.linearGradient(
                            listOf(Color(0xFFFFF4C0), Color(0xFFFFA020), Color(0xFFE03A08).copy(alpha = 0.6f), Color.Transparent),
                            start = Offset(bx, by), end = Offset(tipX, tipY)
                        ),
                        blendMode = BlendMode.Plus
                    )
                }
            }
            // 4) fumée qui monte et étincelles
            BURN_SEEDS.forEachIndexed { si, seed ->
                val r = BurnFilm666.radius(b, seed.delay, seed.reach) * diag
                if (r <= 0f) return@forEachIndexed
                val cx = w * seed.fx; val cy = h * seed.fy
                for (k in 0 until 6) {
                    val sx = cx + (BurnFilm666.rnd(si, k + 800) - 0.5f) * r * 1.6f
                    val sy = cy - r * 0.6f - h * 0.12f * b * (0.5f + BurnFilm666.rnd(si, k + 900))
                    val sr = w * (0.04f + 0.05f * BurnFilm666.rnd(si, k + 1000)) * (0.5f + b)
                    drawCircle(Brush.radialGradient(listOf(Color(0xFF2A2522).copy(alpha = 0.35f), Color.Transparent), center = Offset(sx, sy), radius = sr), sr, Offset(sx, sy))
                }
                for (k in 0 until 14) {
                    val a = BurnFilm666.rnd(si, k + 1100) * 6.283f
                    val fly = r * (1.1f + 0.9f * ((BurnFilm666.rnd(si, k + 1200) + drip * 2f) % 1f))
                    val ex = cx + fly * kotlin.math.cos(a); val ey = cy + fly * kotlin.math.sin(a) - h * 0.05f * b
                    drawCircle(Color(0xFFFFC060).copy(alpha = 0.9f), w * 0.0018f, Offset(ex, ey), blendMode = BlendMode.Plus)
                }
            }
        }
    }
}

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
