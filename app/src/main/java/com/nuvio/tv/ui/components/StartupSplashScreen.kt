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


/** 666TVF (10/11) : l'ouverture est à l'écran (la morgue ne s'ouvre pas, le néon se tait dessous). */
object Splash666 {
    @Volatile var showing: Boolean = false
        set(v) { field = v; visible.value = v }
    /** 25/11 : même chose en état Compose : tant que le cinéma est là, l'accueil n'affiche pas son pentacle de chargement. */
    val visible = androidx.compose.runtime.mutableStateOf(false)
    /** À l'arrivée sur l'accueil : le curseur va sur le bouton mauve (une fois par ouverture). */
    @Volatile var focusHeroOnce: Boolean = true
}
private val Blood666 = Color(0xFF4E1077)

private val BloodGreen666 = Color(0xFF288C14)
// Gouttes : (x, haut) en fraction de l'écran, vert sous FRANKEN, mauve sous STREAM, décalage dans la boucle
private data class Drip666(val fx: Float, val fy: Float, val green: Boolean, val offset: Float)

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
            // 27/12 (David) : le médaillon de Frank (runes vert fluo) dans le creux du nom, sous FRANKEN, devant STREAM
            val md = lh * 0.50f
            Image(
                painter = painterResource(R.drawable.medaillon_666),
                contentDescription = null,
                modifier = Modifier
                    .size(md)
                    .offset(x = (w - lw) / 2 + lw * 0.175f - md / 2, y = (h - lh) / 2 + lh * 0.74f - md / 2)
            )
            // 27/12 (David) : le médaillon de Frank dans le creux du nom, sous FRANKEN, devant STREAM
            val md = lh * 0.50f
            Image(
                painter = painterResource(R.drawable.medaillon_666),
                contentDescription = null,
                modifier = Modifier
                    .size(md)
                    .offset(x = (w - lw) / 2 + lw * 0.175f - md / 2, y = (h - lh) / 2 + lh * 0.74f - md / 2)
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
                // 6/12 (David) : pas de flaque sous le nom, la goutte tombe et disparaît
                when {
                    ph < 0.45f -> {
                        val g = ph / 0.45f
                        drawCircle(blood, r * (0.4f + 0.6f * g), Offset(x, top + r * g))
                    }
                    ph < 0.95f -> {
                        val f = (ph - 0.45f) / 0.5f
                        val y = top + (bottom - top) * f * f
                        drawLine(blood.copy(alpha = 0.8f * (1f - f * 0.6f)), Offset(x, top), Offset(x, y - r), strokeWidth = r * 0.6f + 1f, cap = StrokeCap.Round)
                        drawOval(blood.copy(alpha = 1f - f * f), Offset(x - r, y - r), Size(r * 2f, r * 2.4f))
                    }
                    else -> Unit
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
