package com.nuvio.tv.ui.screens.home

import androidx.lifecycle.repeatOnLifecycle
import com.nuvio.tv.ui.components.dust666Source
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.focusable
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.ContinueWatchingCardStyle
import com.nuvio.tv.ui.theme.Creepster666Family
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 666TVF (07/11) : la morgue. Sous « Reprendre en VF », la rangée de petites affiches est remplacée
 * par UNE tuile (la porte de la morgue) : on voit la boucherie. Arrêté sur la tuile, les battants
 * s'ouvrent, la boucherie passe en morgue (même minutage que les portes du cimetière) et on entre :
 * tes étiquettes « Continuer à regarder » s'affichent en grille sur le fond de la morgue.
 * Trois pièces : boucherie, morgue, cimetière.
 */
object Morgue666 {
    private const val PREFS = "666tv_morgue"

    fun enabled(context: Context): Boolean =
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", true) }.getOrDefault(true)

    fun setEnabled(context: Context, on: Boolean) {
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply() }
    }

    /** Vrai pendant que les battants s'ouvrent : la boucherie glisse vers la morgue. */
    var opening by mutableStateOf(false)

    /** Vrai quand on est dans la morgue (grille des étiquettes). */
    var open by mutableStateOf(false)

    /** Au retour de la morgue, la tuile garde le focus sans se rouvrir tant qu'on ne la quitte pas. */
    var calmUntilBlur = false

    /** Position des battants dans l'image de la porte (fractions de la tuile 16:9). */
    const val DOOR_LEFT = 0.255f   // 29/12 : portes V.A.V (GPT)
    const val DOOR_RIGHT = 0.745f
    const val DOOR_TOP = 0.02f
    const val DOOR_BOTTOM = 0.94f
    /** Ouverture des battants (dans le temps du fondu de 4 s, comme la dalle du cimetière). */
    const val LEAVES_MS = 1_800

    /** 13/12 : ouvrir la morgue (menu « Continuer à regarder », ou OK sur le cimetière) : portes en plein écran. */
    var request by mutableStateOf(false)

    /** 14/12 : raccourci demandé depuis le cimetière (route du menu), pris en charge par MainActivity. */
    var shortcut by mutableStateOf<String?>(null)

    /** Route du menu « Continuer à regarder » (elle ramène à l'accueil et ouvre la morgue). */
    const val MENU_ROUTE = "morgue_666"
}

/** 22/11 : réglages de l'accueil (l'Abattoir). */
object Home666 {
    /** Abattoir dégagé : pas de description ni de bouton Lecture / Reprendre en haut à gauche. */
    const val ABATTOIR_DEGAGE = true

    /** Libellé du bouton sur le tiroir choisi dans la morgue (pur, testé). */
    fun drawerPlayLabel(progress: Float): String = if (progress > 0f) "▶ Reprendre en VF" else "▶ Lecture VF"

    /** Bas du corps pendu (coordonnées de l'image 1920 × 1080) et centre du corps. */
    const val BODY_X = 330f
    const val BODY_BOTTOM = 487f

    data class Spot(val centerX: Float, val top: Float)

    /**
     * Règle pure (testée) : où poser le bouton du programme en cours, en dp. Fond en Crop calé en haut
     * à droite (comme l'Abattoir) : sous le corps, centré sur lui, jamais dans les rangées du bas.
     */
    fun bodyButtonSpot(widthDp: Float, heightDp: Float, rowsDp: Float, buttonDp: Float = 28f): Spot {
        val scale = maxOf(widthDp / 1920f, heightDp / 1080f)
        val left = widthDp - 1920f * scale
        val wanted = BODY_BOTTOM * scale
        val limit = heightDp - rowsDp - buttonDp - 6f
        return Spot(left + BODY_X * scale, minOf(wanted, limit).coerceAtLeast(0f))
    }

    /** Règle pure (testée) : le titre du programme en cours dans le bouton (court, jamais vide). */
    fun bodyButtonLabel(title: String?): String =
        title?.trim()?.takeIf { it.isNotEmpty() }?.let { if (it.length > 34) it.take(33).trimEnd() + "…" else it } ?: "Reprendre en VF"
}

/**
 * 13/12 (David : « "Continuer à regarder" dans le menu ; quand je clique, les portes de la morgue apparaissent et
 * s'ouvrent sur les tiroirs ; ça libère complètement le cimetière ») : plus de tuile visible sur l'accueil. Il ne
 * reste qu'un repère invisible qui garde la place du focus (OK dessus ouvre aussi la morgue).
 */
@Composable
fun MorgueTile666(
    width: Dp,
    height: Dp,
    requester: FocusRequester,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val latestOnFocused by rememberUpdatedState(onFocused)
    LaunchedEffect(focused) { if (focused) latestOnFocused() }
    // retour de la morgue : le focus revient sur le repère
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(Morgue666.open) {
        if (wasOpen && !Morgue666.open) { delay(120); runCatching { requester.requestFocus() } }
        wasOpen = Morgue666.open
    }
    Box(
        modifier = modifier
            .size(width, height)
            .focusRequester(requester)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                // 14/12 (David : « des raccourcis comme la morgue pour ce que j'utilise le plus ») :
                // → TV en direct, ↓ Mes applis, ↑ Enregistrements ; ← reste le menu
                val shortcut = when (e.key) {
                    Key.DirectionRight -> "live_tv"
                    Key.DirectionDown -> "my_apps"
                    Key.DirectionUp -> "records_666"
                    else -> null
                }
                if (shortcut != null) {
                    if (e.type == KeyEventType.KeyUp && !Morgue666.open) Morgue666.shortcut = shortcut
                    return@onKeyEvent true
                }
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (ok && e.type == KeyEventType.KeyUp) { Morgue666.request = true; true } else ok
            }
            .focusable()
    )
}

/**
 * 13/12 : les portes de la morgue en plein écran (depuis le menu « Continuer à regarder ») : elles apparaissent,
 * les battants s'ouvrent sur les tiroirs, puis la grille des étiquettes s'affiche.
 */
@Composable
fun MorgueEntree666(modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf(false) }
    var leaves by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(false) }
    // 15/12 (David : « plus de portes, juste un fondu, jusqu'à un forcer l'arrêt », après une mise à jour ou le
    // réveil de la TV) : un deuxième écran Frank caché ouvrait les portes à la place de celui qu'on voit. Seul
    // l'écran au premier plan répond désormais.
    val lifecycle666 = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle666) {
        lifecycle666.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
        androidx.compose.runtime.snapshotFlow { Morgue666.request }.collect { asked ->
            if (!asked) return@collect
            Morgue666.request = false
            if (Morgue666.open) return@collect
            try {
                shown = true
                Morgue666.opening = true
                delay(700L)
                leaves = true
                delay(Morgue666.LEAVES_MS.toLong() + 100L)
                // 13/12 (David : « au lieu d'entrer dans la pièce, les portes refermées une seconde puis ça saute aux
                // tiroirs ») : on avance dans l'embrasure jusqu'à la pièce, puis fondu vers les tiroirs ; les battants
                // ne se referment qu'une fois tout l'écran effacé
                zoom = true
                // 20/12 (David : « un léger à-coup à la toute fin, là où il y a la tête de Frank ») : la morgue (tiroirs,
                // affiches) se construisait PENDANT le zoom → une image sautée. Maintenant : zoom jusqu'au noir complet,
                // puis seulement la morgue derrière le noir, puis le fondu.
                delay(1150L)
                Morgue666.calmUntilBlur = true
                Morgue666.open = true
                delay(250L)
                shown = false
                delay(800L)
            } finally {
                shown = false; leaves = false; zoom = false
                if (!Morgue666.open) Morgue666.opening = false
            }
        }
        }
    }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) 400 else 700), label = "morgueEntree666")
    val p by animateFloatAsState(
        targetValue = if (leaves) 1f else 0f,
        animationSpec = tween(durationMillis = if (leaves) Morgue666.LEAVES_MS else 0, easing = FastOutSlowInEasing),
        label = "morgueLeaves666"
    )
    val scale by animateFloatAsState(
        targetValue = if (zoom) 2.4f else 1f,
        animationSpec = tween(durationMillis = if (zoom) 1100 else 0, easing = FastOutSlowInEasing),
        label = "morgueZoom666"
    )
    // en avançant, la pièce s'assombrit : fondu propre vers les tiroirs (sans deux images l'une sur l'autre)
    val dark by animateFloatAsState(
        targetValue = if (zoom) 1f else 0f,
        animationSpec = tween(durationMillis = if (zoom) 1100 else 0, easing = LinearEasing),
        label = "morgueDark666"
    )
    if (alpha <= 0.001f) return
    val door: ImageBitmap = ImageBitmap.imageResource(R.drawable.tile_morgue_666)
    val inside: ImageBitmap = ImageBitmap.imageResource(R.drawable.bg_morgue_666)
    val density = LocalDensity.current
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxSize().graphicsLayer {
        this.alpha = alpha
        // on entre dans la pièce : agrandi vers le centre de l'embrasure
        transformOrigin = TransformOrigin(0.5f, (Morgue666.DOOR_TOP + Morgue666.DOOR_BOTTOM) / 2f)
        scaleX = scale; scaleY = scale
    }) {
        val width = maxWidth; val height = maxHeight
        Image(painterResource(R.drawable.tile_morgue_666), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        if (p > 0.001f) {
            val dl = width * Morgue666.DOOR_LEFT
            val dt = height * Morgue666.DOOR_TOP
            val dw = width * (Morgue666.DOOR_RIGHT - Morgue666.DOOR_LEFT)
            val dh = height * (Morgue666.DOOR_BOTTOM - Morgue666.DOOR_TOP)
            // derrière les battants : la morgue
            Box(
                Modifier.offset(dl, dt).size(dw, dh).drawBehind {
                    val iw = inside.width; val ih = inside.height
                    val sw = (iw * 0.34f).toInt(); val sh = (sw * size.height / size.width).toInt().coerceAtMost(ih)
                    drawImage(
                        inside,
                        srcOffset = IntOffset((iw - sw) / 2, (ih - sh) / 2),
                        srcSize = IntSize(sw, sh),
                        dstSize = IntSize(size.width.toInt(), size.height.toInt())
                    )
                    drawRect(Color(0xFF78F52A).copy(alpha = 0.22f * (1f - p)))
                }
            )
            // les deux battants, ouverts en 3D sur leurs gonds
            for (left in listOf(true, false)) {
                Box(
                    Modifier
                        .offset(if (left) dl else dl + dw / 2, dt)
                        .size(dw / 2, dh)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(if (left) 0f else 1f, 0.5f)
                            // 13/12 (David : « pas de porte qui s'ouvre, un fondu ») : en plein écran, les battants sont
                            // grands ; avec la caméra de la petite tuile, ils sortaient de l'image d'un coup
                            rotationY = (if (left) -1f else 1f) * 80f * p
                            cameraDistance = 40f * density.density
                        }
                        .drawBehind {
                            val bw = door.width; val bh = door.height
                            val sx = (bw * (Morgue666.DOOR_LEFT + (if (left) 0f else (Morgue666.DOOR_RIGHT - Morgue666.DOOR_LEFT) / 2f))).toInt()
                            val sy = (bh * Morgue666.DOOR_TOP).toInt()
                            val sw = (bw * (Morgue666.DOOR_RIGHT - Morgue666.DOOR_LEFT) / 2f).toInt()
                            val sh = (bh * (Morgue666.DOOR_BOTTOM - Morgue666.DOOR_TOP)).toInt()
                            drawImage(door, IntOffset(sx, sy), IntSize(sw, sh), dstSize = IntSize(size.width.toInt(), size.height.toInt()))
                            drawRect(Color.Black.copy(alpha = 0.5f * p))
                        }
                )
            }
        }
        if (dark > 0.001f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dark)))
    }
}

/** Portes des 8 tiroirs dans l'image du mur (fractions de l'écran 16:9), 4 colonnes × 2 rangées. */
internal object Drawers666 {
    // 29/12 : mur de tiroirs V.A.V (GPT) : les affiches tombent dans les hublots carrés
    val COLS = listOf(0.1742f to 0.3042f, 0.3668f to 0.4968f, 0.5573f to 0.6873f, 0.7463f to 0.8763f)
    val ROWS = listOf(0.2559f to 0.4669f, 0.5565f to 0.7675f)
    const val PER_WALL = 8

    /** 01/12 — règle pure (testée) : le temps qui reste, écrit sous la ligne verte (« encore 47 min »). */
    fun remainingLabel(positionMs: Long, durationMs: Long): String? {
        if (durationMs <= 0L || positionMs <= 0L) return null
        val min = ((durationMs - positionMs).coerceAtLeast(0L) + 30_000L) / 60_000L
        return when {
            min < 1L -> "presque fini"
            min < 60L -> "encore $min min"
            else -> "encore ${min / 60} h" + if (min % 60 != 0L) " %02d".format(min % 60) else ""
        }
    }

    /** Règle pure (testée) : nombre de murs pour n en-cours. */
    fun walls(n: Int): Int = if (n <= 0) 1 else (n + PER_WALL - 1) / PER_WALL

    /** Règle pure (testée) : SxxEyy de l'étiquette, rien pour un film. */
    fun code(season: Int?, episode: Int?): String =
        if (season != null && episode != null && season > 0) "S%02dE%02d".format(season, episode) else ""
}

private data class Drawer666(val backdrop: String?, val logo: String?, val poster: String?, val code: String, val progress: Float, val left: String? = null)

private fun ContinueWatchingItem.drawer666(): Drawer666 = when (this) {
    is ContinueWatchingItem.InProgress -> Drawer666(
        progress.backdrop, progress.logo, progress.poster,
        Drawers666.code(progress.season, progress.episode), progress.progressPercentage,
        Drawers666.remainingLabel(progress.position, progress.duration)
    )
    is ContinueWatchingItem.NextUp -> Drawer666(info.backdrop, info.logo, info.poster, Drawers666.code(info.season, info.episode), 0f)
}

/**
 * Dans la morgue : le mur de tiroirs. Chaque porte porte l'image de fond de la série + son logo
 * (sinon l'affiche), le SxxEyy dans le porte-étiquette et la progression verte. 8 par mur ; flèche
 * bas / haut pour changer de mur. Appui long = options ; Retour = on ressort.
 */
@Composable
fun Morgue666Overlay(
    items: List<ContinueWatchingItem>,
    @Suppress("UNUSED_PARAMETER") cardWidth: Dp,
    @Suppress("UNUSED_PARAMETER") cardHeight: Dp,
    @Suppress("UNUSED_PARAMETER") cardStyle: ContinueWatchingCardStyle,
    @Suppress("UNUSED_PARAMETER") cornerRadius: Dp,
    @Suppress("UNUSED_PARAMETER") blurUnwatchedEpisodes: Boolean,
    @Suppress("UNUSED_PARAMETER") useEpisodeThumbnails: Boolean,
    onClick: (ContinueWatchingItem) -> Unit,
    onOptions: (ContinueWatchingItem) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = Morgue666.open,
        enter = fadeIn(tween(700, easing = LinearEasing)),
        exit = fadeOut(tween(600, easing = LinearEasing)),
        modifier = modifier
    ) {
        BackHandler(enabled = Morgue666.open) { Morgue666.open = false; Morgue666.opening = false }
        LaunchedEffect(items.isEmpty()) { if (items.isEmpty()) { Morgue666.open = false; Morgue666.opening = false; Morgue666.calmUntilBlur = false } }
        var wall by remember { mutableStateOf(0) }
        val walls = Drawers666.walls(items.size)
        if (wall >= walls) wall = walls - 1
        val requesters = remember { List(Drawers666.PER_WALL) { FocusRequester() } }
        var focusSlot by remember { mutableStateOf(0) }
        LaunchedEffect(wall) { delay(80); runCatching { requesters[focusSlot.coerceAtMost(((items.size - wall * Drawers666.PER_WALL) - 1).coerceAtLeast(0))].requestFocus() } }
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier.fillMaxSize().background(Color.Black)
                // 5/12 (David : « dans la morgue, le menu latéral ne répond plus ») : le focus ne sort plus du mur
                // par le haut, le bas ni la droite, mais il peut partir vers le menu latéral (gauche, ou le menu
                // qui le demande)
                .focusProperties {
                    onExit = {
                        if (requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Up ||
                            requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Down ||
                            requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Right
                        ) cancelFocusChange()
                    }
                }
                .focusGroup()
        ) {
            val sw = maxWidth; val sh = maxHeight
            Image(painterResource(R.drawable.bg_morgue_tiroirs_666), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            // 12/12 (allègement) : plus de spectre ni de grésillement : le titre en néon vert, fixe
            // 29/12 : le titre dans le cartouche en haut à droite du nouveau mur
            Box(Modifier.offset(sw * 0.742f, sh * 0.09f).size(sw * 0.222f, sh * 0.08f), contentAlignment = Alignment.Center) { NeonTitle666(fontSize = 22.sp) }
            for (slot in 0 until Drawers666.PER_WALL) {
                val index = wall * Drawers666.PER_WALL + slot
                val item = items.getOrNull(index) ?: continue
                val col = slot % 4; val row = slot / 4
                val (x0, x1) = Drawers666.COLS[col]; val (y0, y1) = Drawers666.ROWS[row]
                DrawerDoor666(
                    drawer = item.drawer666(),
                    requester = requesters[slot],
                    // 14/11 : le tiroir retiré part en poussière, comme les cartes avant la morgue
                    modifier = Modifier.offset(sw * x0, sh * y0).size(sw * (x1 - x0), sh * (y1 - y0)).dust666Source(item.contentId()),
                    onFocused = { focusSlot = slot },
                    onClick = { onClick(item) },
                    onLongPress = { onOptions(item) },
                    onDownEdge = if (row == 1 && wall < walls - 1) ({ focusSlot = col; wall += 1 }) else null,
                    onUpEdge = if (row == 0 && wall > 0) ({ focusSlot = 4 + col; wall -= 1 }) else null
                )
            }
            if (walls > 1) {
                Text(
                    "Mur ${wall + 1}/$walls  ·  ▼ ▲ pour changer de mur",
                    style = TextStyle(fontSize = 14.sp, color = Color(0xFFC8C3BE)),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp)
                )
            }
        }
    }
}

@Composable
private fun DrawerDoor666(
    drawer: Drawer666,
    requester: FocusRequester,
    modifier: Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onDownEdge: (() -> Unit)?,
    onUpEdge: (() -> Unit)?
) {
    var focused by remember { mutableStateOf(false) }
    var longFired by remember { mutableStateOf(false) }
    val glow by animateFloatAsState(if (focused) 1f else 0f, tween(250), label = "drawer666")
    val green = Color(0xFF78F52A)
    val useLogo = !drawer.backdrop.isNullOrBlank() && !drawer.logo.isNullOrBlank()
    // 12/12 (allègement) : la veine verte autour du tiroir choisi ne pulse plus (image fixe)
    val veinClock = 0L
    val image = if (useLogo) drawer.backdrop else (drawer.poster ?: drawer.backdrop)
    Box(
        modifier
            .graphicsLayer {
                // le tiroir sélectionné s'entrouvre vers toi
                val s = 1f + 0.05f * glow
                scaleX = s; scaleY = s
                shadowElevation = 18f * glow
            }
            .drawWithContent {
                drawContent()
                if (focused) with(com.nuvio.tv.ui.components.Biomeca666) { drawVein666(veinClock) }
            }
            .focusRequester(requester)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
            .onKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                when {
                    ok && e.type == KeyEventType.KeyDown -> {
                        if (e.nativeKeyEvent.repeatCount >= 4 && !longFired) { longFired = true; onLongPress() }
                        true
                    }
                    ok && e.type == KeyEventType.KeyUp -> { if (!longFired) onClick(); longFired = false; true }
                    e.key == Key.DirectionDown && e.type == KeyEventType.KeyDown && onDownEdge != null -> { onDownEdge(); true }
                    e.key == Key.DirectionUp && e.type == KeyEventType.KeyDown && onUpEdge != null -> { onUpEdge(); true }
                    else -> false
                }
            }
            .focusable()
            .padding(6.dp)
    ) {
        // 8/12 : l'affiche est encastrée au milieu du tiroir de Gemini (le cadre riveté du décor reste visible autour)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .padding(horizontal = maxWidth * 0.15f, vertical = maxHeight * 0.13f)
                .shadow(10.dp, RoundedCornerShape(4.dp))
        ) {
        // l'image collée sur la porte (un peu de métal sale reste visible au travers)
        coil3.compose.AsyncImage(
            model = image, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(4.dp)).graphicsLayer { alpha = 0.9f }
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent, Color.Black.copy(alpha = 0.55f)))))
        if (useLogo) {
            coil3.compose.AsyncImage(
                model = drawer.logo, contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = if (drawer.left != null) 34.dp else 20.dp)
                    .fillMaxWidth().height(46.dp)
            )
        }
        // porte-étiquette : carte papier avec le SxxEyy
        Box(
            // 29/12 (David : l'étiquette cachait l'affiche dans les petits hublots) : étiquette fine, une seule ligne
            Modifier.align(Alignment.TopCenter).padding(top = 3.dp)
                .background(Color(0xFF46423F), RoundedCornerShape(2.dp))
                .border(1.dp, Color(0xFF242020), RoundedCornerShape(2.dp))
                .padding(2.dp)
                .background(Color(0xFFDECEAA))
                .padding(horizontal = 4.dp, vertical = 0.dp)
        ) {
            Text(
                drawer.code.ifBlank { "      " },
                style = TextStyle(fontSize = 10.sp, color = Color(0xFF281912), fontWeight = FontWeight.SemiBold),
                maxLines = 1, softWrap = false
            )
        }
        // progression
        // 01/12 (David) : le temps qui reste, sous la ligne verte (la ligne remonte un peu pour lui faire de la place)
        val barBottom = if (drawer.left != null) 22.dp else 7.dp
        if (drawer.progress > 0f) {
            Box(Modifier.align(Alignment.BottomStart).padding(start = 8.dp, end = 8.dp, bottom = barBottom).fillMaxWidth().height(5.dp).background(Color.Black.copy(alpha = 0.8f)))
            Box(
                Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = barBottom)
                    .fillMaxWidth(drawer.progress.coerceIn(0.02f, 1f) * 0.94f).height(5.dp).background(green)
            )
        }
        drawer.left?.let { left ->
            Text(
                left,
                style = TextStyle(
                    fontFamily = Creepster666Family, fontSize = 11.sp, color = green,
                    shadow = androidx.compose.ui.graphics.Shadow(Color.Black, androidx.compose.ui.geometry.Offset(1.5f, 1.5f), 4f)
                ),
                maxLines = 1, softWrap = false,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 9.dp, bottom = 3.dp)
            )
        }
        }
        // 22/11 : le bouton « Reprendre en VF » sur le tiroir choisi ; 27/12 (David) : au-dessus de l'étiquette, sur le cadre, pour ne plus cacher le titre
        if (glow > 0.01f) {
            Box(
                Modifier.align(Alignment.TopCenter).offset(y = (-4).dp)
                    .graphicsLayer { alpha = glow; val s = 0.85f + 0.15f * glow; scaleX = s; scaleY = s }
                    .background(Color(0xFFCC3CF0), RoundedCornerShape(50))
                    .border(2.dp, Color(0xFFCC3CF0), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    Home666.drawerPlayLabel(drawer.progress),
                    style = TextStyle(fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.SemiBold),
                    maxLines = 1, softWrap = false
                )
            }
        }
        }
    }
}

/** « Continuer à regarder » en néon vert fluo : halo, tube clair au centre, grésillement de temps en temps. */
@Composable
private fun NeonTitle666(modifier: Modifier = Modifier, fontSize: androidx.compose.ui.unit.TextUnit = 40.sp) {
    val glow = Color(0xFFCC3CF0)   // 29/12 : titre en mauve
    Box(modifier) {
        for ((blur, a) in listOf(46f to 0.9f, 22f to 0.9f)) {
            Text(
                "Continuer à regarder",
                style = TextStyle(
                    fontFamily = Creepster666Family, fontSize = fontSize, color = glow.copy(alpha = 0.35f),
                    shadow = androidx.compose.ui.graphics.Shadow(glow.copy(alpha = a), blurRadius = blur)
                )
            )
        }
        Text(
            "Continuer à regarder",
            style = TextStyle(
                fontFamily = Creepster666Family, fontSize = fontSize, color = Color(0xFFF2D2FF),
                shadow = androidx.compose.ui.graphics.Shadow(glow, blurRadius = 8f)
            )
        )
    }
}
