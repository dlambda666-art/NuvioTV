package com.nuvio.tv.ui.screens.livetv

import com.nuvio.tv.ui.components.wall666
import kotlinx.coroutines.launch
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * 666TV : « TV en direct ». Raccourcis vers les applis officielles des chaînes belges
 * (leurs directs sont protégés et ne se lisent que dans leurs propres applis).
 * L'appli est retrouvée par son nom parmi les applis installées sur la Shield.
 */
private data class LiveTvApp(
    val title: String,
    val channels: String,
    val labelMatches: List<String>,
    val storeQuery: String,
    /** 666TV : image de tuile intégrée (sinon la bannière de l'appli). */
    val tileRes: Int? = null,
    /** 10/12 : tuile cachée si l'appli n'est pas (plus) installée (Orange TV après le changement d'opérateur). */
    val onlyIfInstalled: Boolean = false
)

// 10/12 (David change d'opérateur et coupe Orange TV) : les chaînes passent par leurs applis gratuites,
// réunies dans une seule tuile « Stream Cell » (image de Gemini) : chaque capsule ouvre son appli.
private val STREAM_CELL_APPS = listOf(
    LiveTvApp("RTL play", "RTL tvi, Club RTL, Plug RTL", listOf("rtl play", "rtlplay"), "RTL play"),
    LiveTvApp("Auvio", "La Une, Tipik, La Trois", listOf("auvio"), "RTBF Auvio"),
    LiveTvApp("TF1+", "TF1, TMC, TFX… (catalogue)", listOf("tf1"), "TF1+")
)
/** Les capsules dans l'image (fractions : gauche, haut, largeur, hauteur). */
private val STREAM_CELL_ZONES = listOf(
    // 29/12 : tuile Stream Cell V.A.V (GPT) : RTL play à gauche, Auvio en bas au centre, TF1+ à droite
    floatArrayOf(0.066f, 0.493f, 0.219f, 0.215f),
    floatArrayOf(0.375f, 0.694f, 0.258f, 0.181f),
    floatArrayOf(0.707f, 0.493f, 0.223f, 0.215f)
)

private val LIVE_TV_APPS = listOf(
    LiveTvApp("TizenTube", "YouTube sans pub", listOf("tizentube", "tizen tube"), "TizenTube", tileRes = com.nuvio.tv.R.drawable.tile_tizentube_666),
    LiveTvApp("Cache Cleaner", "Vide le cache des applis", listOf("tduk", "cache cleaner"), "TDUK App Cache Cleaner", tileRes = com.nuvio.tv.R.drawable.tile_cache_cleaner_666)
)

private data class InstalledApp(val packageName: String, val banner: Drawable?)

private fun findInstalledApp(context: Context, app: LiveTvApp): InstalledApp? {
    val pm = context.packageManager
    val intents = listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER).flatMap { category ->
        runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)
        }.getOrDefault(emptyList())
    }
    val match = intents.firstOrNull { info ->
        val label = info.loadLabel(pm).toString().lowercase().replace(" ", " ")
        app.labelMatches.any { label.contains(it) }
    } ?: return null
    val pkg = match.activityInfo.packageName
    val banner = runCatching { pm.getApplicationBanner(pkg) }.getOrNull()
        ?: runCatching { pm.getApplicationIcon(pkg) }.getOrNull()
    return InstalledApp(pkg, banner)
}

/**
 * 16/12 (David) : plus de vidage du cache avant RTL play / TF1+ : la box neutre (sans ménage) ne figeait pas aux pubs,
 * la Shield sans Frank non plus. Retiré pour de bon.
 */
private fun openLiveApp(context: Context, app: LiveTvApp, installed: InstalledApp?) {
    val pm = context.packageManager
    val intent = installed?.let {
        pm.getLeanbackLaunchIntentForPackage(it.packageName) ?: pm.getLaunchIntentForPackage(it.packageName)
    } ?: Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(app.storeQuery)))
    // 666TV : l'appli démarre toujours dans une tâche neuve. Avant, on retrouvait
    // l'ancienne pile d'écrans d'Orange TV : « Quitter » fermait un écran… et on
    // restait dans Orange.
    if (installed != null) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    if (installed != null) LaunchedApp666.pending = installed.packageName
}

// 666TV : appli lancée depuis TV en direct (Orange…). Quand 666TV revient au
// premier plan — par Retour ou par le bouton Accueil —, elle est arrêtée si
// elle tourne encore en arrière-plan. Appelé depuis MainActivity.onResume.
object LaunchedApp666 {
    @Volatile var pending: String? = null

    fun stopIfBackground(context: Context) {
        val pkg = pending ?: return
        pending = null
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            am.killBackgroundProcesses(pkg)
        }
    }
}

@Composable
fun LiveTvScreen() {
    val context = LocalContext.current
    val apps = LIVE_TV_APPS
    val installed = remember { apps.map { findInstalledApp(context, it) } }
    val cellInstalled = remember { STREAM_CELL_APPS.map { findInstalledApp(context, it) } }
    // 12/12 (David : « vire Stream Cell en haut, on ne s'en sert pas ») : pas de Stream Cell sur la petite Shield
    val withCell666 = !com.nuvio.tv.core.player.StreamAutoPlaySelector.noAv1666
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 16/12 (David) : la pièce du vaisseau derrière les tuiles (avant : fond noir)
            .then(Modifier.wall666(com.nuvio.tv.R.drawable.bg_vaisseau_666, alpha = 0.65f))
            .padding(horizontal = 48.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        Text(
            text = "TV EN DIRECT",
            style = com.nuvio.tv.ui.components.Font666.horror(MaterialTheme.typography.headlineLarge, 1.15f),
            color = com.nuvio.tv.ui.components.Font666.Green
        )
        Text(
            text = (if (withCell666) "Stream Cell : choisis RTL play, Auvio ou TF1+ avec les flèches et appuie. " else "") +
                "YouTube sans pub avec TizenTube, le ménage avec Cache Cleaner. Une appli pas encore installée ouvre le Play Store.",
            style = MaterialTheme.typography.bodySmall,
            color = NuvioTheme.colors.TextSecondary
        )
        Spacer(Modifier.height(NuvioTheme.spacing.sm))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            if (withCell666) StreamCellCard(
                installed = cellInstalled,
                onOpen = { i -> openLiveApp(context, STREAM_CELL_APPS[i], cellInstalled[i]) },
                firstFocus = firstFocus,
                modifier = Modifier.weight(2f)
            )
            apps.forEachIndexed { index, app ->
                LiveTvCard(
                    app = app,
                    installed = installed[index],
                    onClick = { openLiveApp(context, app, installed[index]) },
                    modifier = Modifier.weight(1f)
                        .then(if (!withCell666 && index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                )
            }
        }
    }
}

@Composable
private fun LiveTvCard(
    app: LiveTvApp,
    installed: InstalledApp?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    // 29/12 (David : « pas de tuile dans une tuile ») : une appli avec son illustration V.A.V = l'image seule,
    // sans fond noir ni texte dessous, comme Stream Cell
    if (app.tileRes != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.aspectRatio(16f / 9f),
            colors = ClickableSurfaceDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent, focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape = shape)),
            shape = ClickableSurfaceDefaults.shape(shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
        ) {
            Box(Modifier.fillMaxSize()) {
                Image(
                    painter = androidx.compose.ui.res.painterResource(app.tileRes),
                    contentDescription = app.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(shape)
                )
                if (installed == null) Text(
                    "à installer", style = MaterialTheme.typography.labelSmall, color = com.nuvio.tv.ui.components.Font666.Green,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp)
                )
            }
        }
        return
    }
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
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
                contentAlignment = Alignment.Center
            ) {
                val bitmap = remember(installed) {
                    installed?.banner?.let { runCatching { it.toBitmap(640, 360) }.getOrNull() }
                }
                if (app.tileRes != null) {
                    Image(
                        painter = androidx.compose.ui.res.painterResource(app.tileRes),
                        contentDescription = app.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp))
                    )
                } else if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = app.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = "📺",
                        style = MaterialTheme.typography.displayMedium
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = app.title,
                style = com.nuvio.tv.ui.components.Font666.horror(MaterialTheme.typography.titleLarge),
                color = com.nuvio.tv.ui.components.Font666.Green
            )
            Text(
                text = app.channels,
                style = MaterialTheme.typography.bodyMedium,
                color = NuvioTheme.colors.TextSecondary
            )
            if (installed == null) {
                Spacer(Modifier.size(6.dp))
                Text(
                    text = "Appli pas trouvée : appuie pour l'installer",
                    style = MaterialTheme.typography.bodySmall,
                    color = NuvioTheme.colors.TextSecondary
                )
            }
        }
    }
}


/**
 * 10/12 : la tuile Stream Cell de David. Une seule image, trois capsules : chacune prend le focus
 * (gauche / droite pour passer de l'une à l'autre) et ouvre son appli.
 */
@Composable
private fun StreamCellCard(
    installed: List<InstalledApp?>,
    onOpen: (Int) -> Unit,
    firstFocus: FocusRequester,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = modifier
            .aspectRatio(16f / 9f)
            .clip(shape)
    ) {
        Image(
            painter = androidx.compose.ui.res.painterResource(com.nuvio.tv.R.drawable.tile_stream_cell_666),
            contentDescription = "Stream Cell",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        STREAM_CELL_ZONES.forEachIndexed { i, z ->
            val capsule = RoundedCornerShape(percent = 50)   // 29/12 : arrondi du verre GPT
            Surface(
                onClick = { onOpen(i) },
                modifier = Modifier
                    .offset(maxWidth * z[0], maxHeight * z[1])
                    .width(maxWidth * z[2])
                    .height(maxHeight * z[3])
                    .then(if (i == 0) Modifier.focusRequester(firstFocus) else Modifier),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    focusedContainerColor = com.nuvio.tv.ui.components.Font666.Green.copy(alpha = 0.12f)
                ),
                border = ClickableSurfaceDefaults.border(
                    focusedBorder = Border(BorderStroke(3.dp, com.nuvio.tv.ui.components.Font666.Green), shape = capsule)
                ),
                shape = ClickableSurfaceDefaults.shape(capsule),
                // 29/12 (David : le cadre doit épouser la pastille) : plus d'agrandissement, halo mauve autour
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                glow = ClickableSurfaceDefaults.glow(focusedGlow = androidx.tv.material3.Glow(elevationColor = com.nuvio.tv.ui.components.Font666.Mauve, elevation = 14.dp))
            ) {
                if (installed[i] == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    Text("à installer", style = MaterialTheme.typography.labelSmall, color = com.nuvio.tv.ui.components.Font666.Green)
                }
            }
        }
    }
}

