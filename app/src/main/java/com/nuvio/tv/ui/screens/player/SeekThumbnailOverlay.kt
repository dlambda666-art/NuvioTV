package com.nuvio.tv.ui.screens.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 666TV : vignette au-dessus de la barre de progression pendant qu'on avance ou recule.
 * L'image est demandée dès qu'on vise une nouvelle position (une à la fois).
 */
@Composable
internal fun SeekThumbnailOverlay(
    viewModel: PlayerViewModel,
    previewPositionMs: Long?,
    controlsVisible: Boolean
) {
    val timeline by viewModel.playbackTimeline.collectAsState()
    var shown by remember { mutableStateOf<Pair<Long, ImageBitmap>?>(null) }
    // 11/12 (David : « pas de vignette visible ») : la vignette reste 1,5 s après le saut au lieu de disparaître
    // aussitôt, et un cadre « SCAN » apparaît tout de suite pendant que l'image arrive.
    var linger by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(previewPositionMs) {
        if (previewPositionMs != null) linger = previewPositionMs
        else if (linger != null) { kotlinx.coroutines.delay(1_500L); linger = null }
    }
    val position = previewPositionMs ?: linger ?: return
    if (timeline.isLive || timeline.duration <= 0L) return

    val bucket = position / 10_000L
    val latestPosition = rememberUpdatedState(position)
    // Une image à la fois : pendant qu'elle arrive, on ne garde que la dernière position visée.
    // 12/12 : collectLatest — une nouvelle position annule l'attente de l'ancienne (avant, on attendait la fin
    // de chaque image, d'où « la même image pendant 5-6 sauts »)
    LaunchedEffect(Unit) {
        if (!viewModel.thumbs666) return@LaunchedEffect
        snapshotFlow { latestPosition.value / 10_000L }
            .distinctUntilChanged()
            .collectLatest { wanted ->
                val bitmap = viewModel.seekThumbnail(wanted * 10_000L + 5_000L) ?: return@collectLatest
                // 11/12 (David, idée Predator) : l'aperçu passe en vision thermique, comme s'il scannait le film
                shown = wanted to thermal666(bitmap).asImageBitmap()
            }
    }
    val shownBucket = shown?.first
    val image = shown?.second
    val isCurrent = shownBucket == bucket
    // 12/12 (David : « la même image pendant 5-6 sauts ») : une image d'il y a plus d'une minute n'est plus
    // montrée — c'est le cadre SCAN, avec l'heure, en attendant la bonne
    val close = shownBucket != null && kotlin.math.abs(shownBucket - bucket) <= 6

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val thumbWidth = 256.dp
        val thumbHeight = 144.dp
        val sidePadding = 48.dp
        val fraction = (position.toFloat() / timeline.duration.toFloat()).coerceIn(0f, 1f)
        val available = (maxWidth - sidePadding * 2 - thumbWidth).coerceAtLeast(0.dp)
        val shape = RoundedCornerShape(10.dp)
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = sidePadding + available * fraction)
                .padding(bottom = if (controlsVisible) 160.dp else 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!viewModel.thumbs666) Unit   // petite Shield : juste l'heure
            else if (image != null && close) Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(thumbWidth, thumbHeight)
                    .clip(shape)
                    .background(Color.Black)
                    .border(2.dp, Color.White.copy(alpha = 0.85f), shape)
                    .alpha(if (isCurrent) 1f else 0.7f)
            ) else androidx.compose.foundation.layout.Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(thumbWidth, thumbHeight)
                    .clip(shape)
                    .background(Color(0xFF0A0420))
                    .border(2.dp, com.nuvio.tv.ui.components.Font666.Green.copy(alpha = 0.7f), shape)
            ) {
                Text("SCAN…", style = MaterialTheme.typography.titleSmall, color = com.nuvio.tv.ui.components.Font666.Green)
            }
            Text(
                text = formatThumbTime(position),
                style = MaterialTheme.typography.titleSmall,
                color = com.nuvio.tv.ui.components.Font666.Green,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

/** 11/12 — vision thermique : la luminance devient une palette « fer chaud » (bleu nuit → violet → rouge → jaune → blanc). */
internal fun thermal666(src: android.graphics.Bitmap): android.graphics.Bitmap = runCatching {
    val w = src.width; val h = src.height
    val px = IntArray(w * h); src.getPixels(px, 0, w, 0, 0, w, h)
    val stops = intArrayOf(0x050418, 0x2A0A6B, 0x8C0F8C, 0xD62828, 0xF77F00, 0xFCDC3C, 0xFFFFF0)
    val lut = IntArray(256) { v ->
        val t = v / 255f * (stops.size - 1); val i = t.toInt().coerceAtMost(stops.size - 2); val f = t - i
        val a = stops[i]; val b = stops[i + 1]
        fun ch(sh: Int) = (((a shr sh) and 255) * (1 - f) + ((b shr sh) and 255) * f).toInt()
        (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
    for (k in px.indices) {
        val c = px[k]
        val l = (((c shr 16) and 255) * 77 + ((c shr 8) and 255) * 150 + (c and 255) * 29) shr 8
        px[k] = lut[l]
    }
    android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888)
}.getOrDefault(src)

private fun formatThumbTime(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
