package com.nuvio.tv.ui.screens.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/**
 * 12/12 (David : « on allège… les vignettes, on vire ») : plus d'images d'aperçu (deuxième lecteur MPV, trop
 * lourd). Il reste l'heure visée, au-dessus de la barre, pendant qu'on avance ou recule (1,5 s après le saut).
 */
@Composable
internal fun SeekTimeOverlay666(
    viewModel: PlayerViewModel,
    previewPositionMs: Long?,
    controlsVisible: Boolean
) {
    val timeline by viewModel.playbackTimeline.collectAsState()
    var linger by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(previewPositionMs) {
        if (previewPositionMs != null) linger = previewPositionMs
        else if (linger != null) { kotlinx.coroutines.delay(1_500L); linger = null }
    }
    val position = previewPositionMs ?: linger ?: return
    if (timeline.isLive || timeline.duration <= 0L) return
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val labelWidth = 90.dp
        val sidePadding = 48.dp
        val fraction = (position.toFloat() / timeline.duration.toFloat()).coerceIn(0f, 1f)
        val available = (maxWidth - sidePadding * 2 - labelWidth).coerceAtLeast(0.dp)
        Text(
            text = formatSeekTime666(position),
            style = MaterialTheme.typography.titleMedium,
            color = com.nuvio.tv.ui.components.Font666.Green,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = sidePadding + available * fraction)
                .padding(bottom = if (controlsVisible) 160.dp else 96.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

private fun formatSeekTime666(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
