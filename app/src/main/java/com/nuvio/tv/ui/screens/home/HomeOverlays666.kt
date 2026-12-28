package com.nuvio.tv.ui.screens.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.core.tools.Clock666
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val shadow666 = Shadow(Color.Black, Offset(0f, 2f), 8f)

/** 666TV : heure + météo, en haut à droite de l'accueil. */
@Composable
fun HomeClock666(modifier: Modifier = Modifier) {
    if (!Clock666.enabled) return
    var now by remember { mutableStateOf(Date()) }
    var weather by remember { mutableStateOf<Clock666.Weather?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(20_000L)
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            weather = withContext(Dispatchers.IO) { Clock666.weather() } ?: weather
            delay(30 * 60_000L)
        }
    }
    val time = remember(now) { SimpleDateFormat("HH:mm", Locale.FRANCE).format(now) }
    val day = remember(now) { SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(now) }
    Column(modifier, horizontalAlignment = Alignment.End) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            weather?.let {
                Text(
                    "${it.icon} ${it.tempC}°",
                    style = TextStyle(fontSize = 20.sp, color = Color(0xFFE6E0DA), shadow = shadow666),
                    modifier = Modifier.padding(end = 14.dp)
                )
            }
            Text(
                time,
                style = TextStyle(
                    fontSize = 38.sp,
                    fontFamily = com.nuvio.tv.ui.components.Font666.Creepster,
                    color = com.nuvio.tv.ui.components.Font666.Green,
                    shadow = Shadow(Color(0xCC56AF1E), Offset.Zero, 10f)
                )
            )
        }
        // 28/12 : heure verte, date mauve (comme FRANKEN / STREAM)
        Text(day, style = TextStyle(fontSize = 15.sp, fontFamily = com.nuvio.tv.ui.components.Font666.Creepster, color = com.nuvio.tv.ui.components.Font666.Mauve, shadow = Shadow(Color(0xCC7A1E99), Offset.Zero, 8f)))
    }
}

