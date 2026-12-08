package com.nuvio.tv.ui.screens.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import com.nuvio.tv.ui.components.wall666
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.core.calendar.CalendarEpisode
import com.nuvio.tv.core.calendar.VfState
import com.nuvio.tv.ui.theme.NuvioTheme
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 666TV : page « Calendrier » (sorties de tes séries, avec la VF). */
@Composable
fun CalendarScreen(
    viewModel: CalendarViewModel = hiltViewModel(),
    onOpenEpisode: (seriesId: String, addonBaseUrl: String?, season: Int, episode: Int) -> Unit,
    // 26/11 (David : « on peut pas lancer depuis le calendrier ») : un épisode sorti se lance directement
    onPlayEpisode: (com.nuvio.tv.core.calendar.CalendarEpisode) -> Unit = { onOpenEpisode(it.seriesId, it.addonBaseUrl, it.season, it.episode) }
) {
    val state by viewModel.state.collectAsState()
    val playScope666 = androidx.compose.runtime.rememberCoroutineScope()
    val bells by viewModel.bells.collectAsState()
    val firstFocus = remember { FocusRequester() }
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }

    LaunchedEffect(state.isLoading) {
        if (!state.isLoading) runCatching { firstFocus.requestFocus() }
    }
    // 666TVF (01/11) : à chaque retour sur le calendrier, les « pas encore de VF » sont revérifiés
    LaunchedEffect(Unit) { viewModel.onShown() }

    // 8/12 (David) : le calendrier aussi est une pièce du vaisseau
    LazyColumn(
        modifier = Modifier.fillMaxSize().wall666(com.nuvio.tv.R.drawable.bg_vaisseau_666, alpha = 0.6f),
        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Calendrier",
                        style = MaterialTheme.typography.headlineMedium,
                        color = NuvioTheme.colors.TextPrimary
                    )
                    Text(
                        text = "Tes séries (bibliothèque et en cours) : 7 derniers jours et 30 prochains. " +
                            "🔔 = être prévenu quand un nouvel épisode est dispo en VF.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NuvioTheme.colors.TextSecondary
                    )
                }
                SmallButton(
                    text = if (state.isLoading) "Chargement…" else "↻ Actualiser",
                    onClick = viewModel::refresh,
                    modifier = if (state.recent.isEmpty() && state.upcoming.isEmpty()) {
                        Modifier.focusRequester(firstFocus)
                    } else Modifier
                )
            }
        }

        // 666TV : prochains UFC numérotés.
        if (state.ufc.isNotEmpty()) {
            item(key = "ufc_title") { SectionTitle("🥊 Prochains UFC numérotés") }
            items(state.ufc, key = { "ufc_" + it.name }) { ev ->
                val local = ev.start.atZone(zone)
                Text(
                    text = "${ev.name}  —  ${UFC_DAY_FORMAT.format(local).replaceFirstChar { it.uppercase() }}" +
                        if (local.hour == 0 && local.minute == 0) "" else ", ${TIME_FORMAT.format(local)}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = NuvioTheme.colors.TextPrimary,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
        }

        if (!state.isLoading && state.recent.isEmpty() && state.upcoming.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = if (state.followedCount == 0) {
                        "Aucune série suivie trouvée. Ajoute des séries à ta bibliothèque ou commence-en une : " +
                            "leurs prochains épisodes apparaîtront ici."
                    } else {
                        "${state.followedCount} série(s) suivie(s), mais aucun épisode sorti ces 7 derniers jours " +
                            "ni annoncé pour les 30 prochains."
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = NuvioTheme.colors.TextSecondary,
                    modifier = Modifier.padding(top = 24.dp)
                )
            }
        }

        if (state.recent.isNotEmpty()) {
            item(key = "recent_title") { SectionTitle("Sortis récemment") }
            items(state.recent, key = { "r_" + it.key }) { ep ->
                val isFirst = ep == state.recent.first()
                EpisodeRow(
                    episode = ep,
                    dateText = dayLabel(ep, today, zone) + timeSuffix(ep, zone),
                    vf = state.vf[ep.key] ?: VfState.CHECKING,
                    bellOn = ep.seriesId in bells,
                    onOpen = { playScope666.launch { onPlayEpisode(viewModel.playTarget(ep)) }; Unit },
                    onBell = { viewModel.toggleBell(ep.seriesId) },
                    modifier = if (isFirst) Modifier.focusRequester(firstFocus) else Modifier
                )
            }
        }

        if (state.upcoming.isNotEmpty()) {
            item(key = "upcoming_title") { SectionTitle("À venir") }
            val byDay = state.upcoming.groupBy { it.airDate(zone) }
            byDay.forEach { (day, episodes) ->
                item(key = "day_$day") {
                    Text(
                        text = dayLabel(day, today),
                        style = MaterialTheme.typography.titleSmall,
                        color = NuvioTheme.colors.Secondary,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(episodes, key = { "u_" + it.key }) { ep ->
                    val isFirst = state.recent.isEmpty() && ep == state.upcoming.first()
                    EpisodeRow(
                        episode = ep,
                        dateText = dayLabel(day, today) + timeSuffix(ep, zone),
                        vf = null,
                        bellOn = ep.seriesId in bells,
                        onOpen = { onOpenEpisode(ep.seriesId, ep.addonBaseUrl, ep.season, ep.episode) },
                        onBell = { viewModel.toggleBell(ep.seriesId) },
                        modifier = if (isFirst) Modifier.focusRequester(firstFocus) else Modifier
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = NuvioTheme.colors.TextPrimary,
        modifier = Modifier.padding(top = 20.dp, bottom = 4.dp)
    )
}

@Composable
private fun EpisodeRow(
    episode: CalendarEpisode,
    dateText: String,
    vf: VfState?,
    bellOn: Boolean,
    onOpen: () -> Unit,
    onBell: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(NuvioTheme.radii.md)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        Surface(
            onClick = onOpen,
            modifier = modifier.weight(1f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundCard,
                focusedContainerColor = NuvioTheme.colors.BackgroundElevated
            ),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = Border(
                    border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                    shape = shape
                )
            ),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f)
        ) {
            Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = episode.poster,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 54.dp, height = 80.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.3f))
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = episode.seriesName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = NuvioTheme.colors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(episode.code, episode.title).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.colors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.bodySmall,
                        color = NuvioTheme.colors.TextSecondary
                    )
                }
                if (vf != null) VfChip(vf)
            }
        }
        SmallButton(text = if (bellOn) "🔔" else "🔕", onClick = onBell)
    }
}

@Composable
private fun VfChip(state: VfState) {
    val (text, color) = when (state) {
        VfState.AVAILABLE -> "🇫🇷 VF dispo" to Color(0xFF2E7D32)
        VfState.NOT_YET -> "VF pas encore" to Color(0xFF6D4C41)
        VfState.CHECKING -> "VF ? …" to Color(0xFF424242)
        VfState.NO_CHECKER -> "Plugins 666 désactivés" to Color(0xFF424242)
        VfState.UNKNOWN -> return
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge, color = com.nuvio.tv.ui.components.Font666.Green)
    }
}

@Composable
private fun SmallButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Surface(
        onClick = onClick,
        modifier = modifier,
        colors = ClickableSurfaceDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundCard,
            focusedContainerColor = NuvioTheme.colors.BackgroundElevated
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border), shape = shape),
            focusedBorder = Border(border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape = shape)
        ),
        shape = ClickableSurfaceDefaults.shape(shape)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = NuvioTheme.colors.TextPrimary,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
        )
    }
}

private val DAY_FORMAT = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)
private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.FRENCH)
private val UFC_DAY_FORMAT = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)

private fun dayLabel(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Aujourd'hui"
    today.plusDays(1) -> "Demain"
    today.minusDays(1) -> "Hier"
    else -> day.format(DAY_FORMAT).replaceFirstChar { it.uppercase() }
}

private fun dayLabel(ep: CalendarEpisode, today: LocalDate, zone: ZoneId): String =
    dayLabel(ep.airDate(zone), today)

/** Heure seulement si la fiche donne une vraie heure (pas juste une date). */
private fun timeSuffix(ep: CalendarEpisode, zone: ZoneId): String {
    val utc = ep.airInstant.atOffset(ZoneOffset.UTC)
    if (utc.hour == 0 && utc.minute == 0) return ""
    return " · " + ep.airInstant.atZone(zone).format(TIME_FORMAT)
}

/** 666TV : bandeau « nouvel épisode en VF » (séries avec la cloche), quelques secondes. */
@Composable
fun CalendarVfBanner(episodes: List<CalendarEpisode>, modifier: Modifier = Modifier) {
    // 20/11 : Frankhorreur surgit à côté de l'annonce (le cri)
    androidx.compose.foundation.layout.Row(modifier = modifier, verticalAlignment = androidx.compose.ui.Alignment.Top) {
        // 24/11 (David) : Alien : un film en VF le jour même de sa sortie → le chestburster déchire la carte
        val ctx666 = androidx.compose.ui.platform.LocalContext.current
        val burst = androidx.compose.runtime.remember(episodes) {
            com.nuvio.tv.core.horreur.Horreur666.chestbursterFor(ctx666, episodes.map { it.seriesId })
        }
        // 8/12 (David) : quand la bête perce le bandeau, pas de Frank à gauche (même pose, doublon)
        // 8/12 (David) : une réparation de Claude → Frank branché sur la table d'opération
        val repaired666 = episodes.any { it.seriesId.startsWith("alerte:reparation:") }
        // 8/12 (David : « rien à côté du bandeau ») : seulement le docteur, pour une réparation
        if (!burst && repaired666) androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(com.nuvio.tv.R.drawable.frank_docteur_666),
            contentDescription = null,
            modifier = Modifier.height(170.dp).offset(x = 18.dp)
        )
        androidx.compose.foundation.layout.Box {
            CalendarVfBannerBox666(episodes)
            if (burst) {
                val bt = androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(-1L) }
                // 01/12 : à chaque cri (pas à l'affichage de la bannière, qui peut précéder le cri de 30 s)
                val cryAt by com.nuvio.tv.core.horreur.Horreur666.cryAt.collectAsState()
                androidx.compose.runtime.LaunchedEffect(cryAt) {
                    bt.longValue = -1L
                    if (cryAt == 0L || System.currentTimeMillis() - cryAt > 60_000L) return@LaunchedEffect
                    // 6/12 (David) : 2 s après l'annonce, il perce le bandeau
                    kotlinx.coroutines.delay(com.nuvio.tv.core.horreur.Horreur666.BURST_DELAY_MS)
                    val start = System.currentTimeMillis()
                    while (bt.longValue < 5_200) { bt.longValue = System.currentTimeMillis() - start; kotlinx.coroutines.delay(16) }
                }
                val tms = bt.longValue
                // 6/12 : le trou déchiré dans le bandeau (derrière la bête), puis la giclée de sang (devant)
                if (tms >= 0) androidx.compose.foundation.Canvas(
                    Modifier.align(androidx.compose.ui.Alignment.TopStart).offset(x = 247.dp, y = 18.dp).width(159.dp).height(150.dp)
                ) {
                    val cx = size.width / 2; val cy = size.height * 0.78f
                    val open = (tms / 250f).coerceIn(0f, 1f)
                    val tear = androidx.compose.ui.graphics.Path().apply {
                        com.nuvio.tv.core.horreur.Horreur666.burstTear().forEachIndexed { i, (dx, dy) ->
                            val x = cx + dx.dp.toPx() * open; val y = cy + dy.dp.toPx() * open
                            if (i == 0) moveTo(x, y) else lineTo(x, y)
                        }
                        close()
                    }
                    drawPath(tear, Color(0xFF120002))
                    drawPath(tear, Color(0xFF8A0A12), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx()))
                }
                if (tms >= 0) androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(com.nuvio.tv.R.drawable.chestburster_666),
                    contentDescription = null,
                    // 24/11 (retouche de David) : il sort du bandeau lui-même, au bout à droite, et regarde vers le texte
                    modifier = Modifier
                        .align(androidx.compose.ui.Alignment.TopStart)
                        .offset(x = 288.dp, y = 18.dp)
                        .width(118.dp)   // 8/12 : le nouveau Frank de David est en hauteur
                        .graphicsLayer {
                            val sc = com.nuvio.tv.core.horreur.Horreur666.burstScale(tms)
                            scaleX = sc; scaleY = sc
                            alpha = com.nuvio.tv.core.horreur.Horreur666.burstAlpha(tms)
                            translationX = if (tms < 700) (kotlin.math.sin(tms / 18.0) * 6).toFloat() else 0f
                            // 6/12 : il sort du trou (monte depuis le bandeau)
                            translationY = (1f - (tms / 450f).coerceIn(0f, 1f)) * 40.dp.toPx()
                        }
                )
                if (tms >= 0) androidx.compose.foundation.Canvas(
                    Modifier.align(androidx.compose.ui.Alignment.TopStart).offset(x = 247.dp, y = 18.dp).width(159.dp).height(150.dp)
                ) {
                    val cx = size.width / 2; val cy = size.height * 0.78f
                    for (d in com.nuvio.tv.core.horreur.Horreur666.burstSplash(tms)) {
                        drawCircle(Color(0xFFB0101C).copy(alpha = d[3]), radius = d[2].dp.toPx(), center = androidx.compose.ui.geometry.Offset(cx + d[0].dp.toPx(), cy + d[1].dp.toPx()))
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarVfBannerBox666(episodes: List<CalendarEpisode>) {
    val shape = RoundedCornerShape(NuvioTheme.radii.md)
    Column(
        modifier = Modifier
            .width(420.dp)
            .clip(shape)
            .background(NuvioTheme.colors.BackgroundElevated.copy(alpha = 0.96f))
            .border(2.dp, androidx.compose.ui.graphics.Color(0xFF9B30D9), shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val vf = episodes.none { it.seriesId.startsWith("alerte:") || it.seriesId.startsWith("sport:") || it.seriesId.startsWith("retard:") }
        Text(
            text = com.nuvio.tv.announceTitle666(episodes),
            style = MaterialTheme.typography.titleMedium,
            // 666TVF : « Nouveau en VF » en vert (28/10)
            color = if (vf) androidx.compose.ui.graphics.Color(0xFF4CC36B) else NuvioTheme.colors.TextPrimary
        )
        // 23/11 : clin d'œil à L'Exorciste : le 1er titre arrive à l'envers, puis se remet droit
        val exorcistT = androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(0L) }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            val start = System.currentTimeMillis()
            while (true) {
                exorcistT.longValue = System.currentTimeMillis() - start
                if (exorcistT.longValue > com.nuvio.tv.core.horreur.Horreur666.UPSIDE_MS + com.nuvio.tv.core.horreur.Horreur666.UPSIDE_TURN_MS) break
                kotlinx.coroutines.delay(16)
            }
        }
        // 666TVF (04/11) : l'affiche à côté du nom, pour voir tout de suite de quel film / série il s'agit
        episodes.take(4).forEachIndexed { i, ep ->
            androidx.compose.foundation.layout.Row(
                modifier = if (i == 0) Modifier.graphicsLayer { rotationZ = com.nuvio.tv.core.horreur.Horreur666.titleRotation(exorcistT.longValue) } else Modifier,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!ep.poster.isNullOrBlank()) {
                    coil3.compose.AsyncImage(
                        model = ep.poster,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier
                            .width(40.dp)
                            .height(60.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .border(1.dp, androidx.compose.ui.graphics.Color(0x889B30D9), RoundedCornerShape(4.dp))
                    )
                }
                Text(
                    text = com.nuvio.tv.announceLine666(ep),
                    style = MaterialTheme.typography.bodyMedium,
                    color = NuvioTheme.colors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (episodes.size > 4) {
            Text(
                text = "+ ${episodes.size - 4} autre(s) · OK pour fermer · voir le Calendrier",
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextSecondary
            )
        } else {
            Text(
                text = "Appuie sur OK pour fermer · Détails dans le Calendrier",
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextSecondary
            )
        }
    }
}
