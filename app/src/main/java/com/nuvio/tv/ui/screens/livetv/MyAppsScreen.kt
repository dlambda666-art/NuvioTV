package com.nuvio.tv.ui.screens.livetv

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 666TV : « Mes applis » — toutes les applis de la Shield, pour utiliser 666TV comme launcher.
 * Les raccourcis de « TV en direct » (Orange TV, TizenTube, Cache Cleaner) n'y figurent pas.
 */
private val Green666 = Color(0xFF49DD89)

private data class ShieldApp(val label: String, val launch: Intent, val icon: Drawable?, val banner: Drawable?) {
    val key: String get() = launch.`package` ?: launch.component?.packageName ?: label
}

private const val ORDER_PREFS = "666tv_mes_applis"
private fun loadOrder(context: Context): List<String> =
    context.getSharedPreferences(ORDER_PREFS, Context.MODE_PRIVATE).getString("order", null)
        ?.split('|')?.filter { it.isNotBlank() } ?: emptyList()
private fun saveOrder(context: Context, keys: List<String>) {
    context.getSharedPreferences(ORDER_PREFS, Context.MODE_PRIVATE).edit().putString("order", keys.joinToString("|")).apply()
}
/** Ordre choisi par l'utilisateur d'abord, puis les nouvelles applis par ordre alphabétique. */
private fun applyOrder(apps: List<ShieldApp>, order: List<String>): List<ShieldApp> {
    val byKey = apps.associateBy { it.key }
    val ordered = order.mapNotNull { byKey[it] }
    return ordered + apps.filter { it.key !in order }
}

/**
 * 16/12 (David) : fini les plaques d'horreur (pierre, bois, rouille, écailles, ancien thème) : chaque appli est un
 * écran de bord du vaisseau, son logo en vert phosphore (comme MAMAN).
 */
private val PHOSPHORE_666 = androidx.compose.ui.graphics.ColorFilter.colorMatrix(
    androidx.compose.ui.graphics.ColorMatrix(floatArrayOf(
        0.06f, 0.12f, 0.02f, 0f, 0f,
        0.30f, 0.59f, 0.11f, 0f, 40f,
        0.13f, 0.26f, 0.05f, 0f, 8f,
        0f, 0f, 0f, 1f, 0f
    ))
)

private val HIDDEN_LABELS = listOf("orange", "rtl play", "rtlplay", "auvio", "tf1", "tizentube", "tizen tube", "tduk", "cache cleaner", "accueil d'android tv",
    // 16/12 (David)
    "input viewer", "fichier", "mise à niveau système", "mise a niveau systeme", "system upgrade", "remote locator")

/**
 * 16/12 (bis, David : « t'as oublié de cacher les applis demandées ») : sur une Shield en français les noms ne sont pas
 * ceux qu'on croit (« Mise à niveau du système », « Localisateur de télécommande »…) → on compare aussi les noms sans
 * accents ni espaces, et les paquets eux-mêmes.
 */
private val HIDDEN_SQUASHED_666 = listOf("inputviewer", "fichiers", "miseaniveau", "systemupgrade",
    "majsysteme", "remotelocator", "localisateur", "retrouverlatelecommande", "localiserlatelecommande",
    // 16/12 (ter, David) : en haut
    "geforcenow", "galerie", "gallery", "livechannels", "chainesendirect", "chainesentdirect")
private val HIDDEN_PACKAGES_666 = listOf("inputviewer", "remotelocator", "com.nvidia.ota", "systemupdate", "systemupgrade",
    "com.android.documentsui", "com.google.android.documentsui", "com.google.android.apps.nbu.files", "com.android.tv.filemanager",
    "geforcenow", "gallery")
/** Paquets cachés tels quels (Live Channels : com.google.android.tv, à ne pas confondre avec com.google.android.tvlauncher…). */
private val HIDDEN_EXACT_PACKAGES_666 = setOf("com.google.android.tv", "com.android.tv")

/** Règle pure (testée) : appli à cacher dans Mes applis. */
internal fun hiddenApp666(label: String, pkg: String): Boolean {
    val l = label.lowercase()
    if (HIDDEN_LABELS.any { l.contains(it) }) return true
    val squashed = java.text.Normalizer.normalize(l, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]"), "")
    if (HIDDEN_SQUASHED_666.any { squashed.contains(it) }) return true
    val p = pkg.lowercase()
    return p in HIDDEN_EXACT_PACKAGES_666 || HIDDEN_PACKAGES_666.any { p.contains(it) }
}

private fun loadApps(context: Context): List<ShieldApp> {
    val pm = context.packageManager
    val found = linkedMapOf<String, ShieldApp>()
    val hidden = mutableSetOf<String>()
    listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER).forEach { category ->
        val infos = runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)
        }.getOrDefault(emptyList())
        infos.forEach { info ->
            val pkg = info.activityInfo.packageName
            if (pkg == context.packageName || found.containsKey(pkg) || pkg in hidden) return@forEach
            val label = info.loadLabel(pm).toString()
            // 16/12 : une appli cachée le reste, même si elle revient sous un autre nom (lanceur TV puis lanceur classique)
            if (hiddenApp666(label, pkg)) { hidden += pkg; return@forEach }
            val launch = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg) ?: return@forEach
            val banner = runCatching { info.activityInfo.loadBanner(pm) }.getOrNull()
                ?: runCatching { pm.getApplicationBanner(pkg) }.getOrNull()
            val icon = runCatching { pm.getApplicationIcon(pkg) }.getOrNull()
            found[pkg] = ShieldApp(label, launch, icon, banner)
        }
    }
    val settings = Intent(android.provider.Settings.ACTION_SETTINGS)
    val list = found.values.sortedBy { it.label.lowercase() }.toMutableList()
    if (list.none { it.label.contains("Paramètres", true) || it.label.contains("Settings", true) }) {
        list.add(0, ShieldApp("Paramètres Shield", settings, null, null))
    }
    // 666TV : outils maison (état, sauvegarde, mode léger…), toujours en premier.
    list.add(0, ShieldApp(TOOLS_LABEL, Intent(TOOLS_ACTION).setPackage(context.packageName), null, null))
    return list
}

private const val TOOLS_LABEL = "Livre des morts" // 23/11 : ex « Outils 666 » (Evil Dead)
private const val TOOLS_ACTION = "com.nuvio.tv.OUTILS_666"

@Composable
fun MyAppsScreen(onOpenTools: () -> Unit = {}) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<ShieldApp>?>(null) }
    LaunchedEffect(Unit) { apps = withContext(Dispatchers.IO) { applyOrder(loadApps(context), loadOrder(context)) } }
    // Appui long sur OK : l'appli « se décolle » et se déplace avec les flèches ; OK ou Retour pour la poser.
    var movingKey by remember { mutableStateOf<String?>(null) }
    val tileFocus = remember { mutableMapOf<String, FocusRequester>() }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(apps) { if (!apps.isNullOrEmpty()) runCatching { firstFocus.requestFocus() } }

    Box(modifier = Modifier.fillMaxSize()) {
    // Ton fond horreur, assombri, derrière les plaques.
    Image(
        painter = androidx.compose.ui.res.painterResource(com.nuvio.tv.R.drawable.bg_vaisseau_666),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alpha = 0.6f,
        modifier = Modifier.fillMaxSize()
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 48.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "MES APPLIS",
            style = com.nuvio.tv.ui.components.Font666.horror(MaterialTheme.typography.headlineLarge, 1.15f),
            color = com.nuvio.tv.ui.components.Font666.Green
        )
        Text(
            text = if (movingKey != null) "Déplace l'appli avec les flèches, puis OK pour la poser"
            else "Toutes les applis de ta Shield · appui long sur OK pour changer l'ordre",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFC8C3BE)
        )
        val list = apps ?: return@Column
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            contentPadding = PaddingValues(top = 18.dp, bottom = 24.dp, start = 4.dp, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(list, key = { _, app -> app.key }) { index, app ->
                val fr = tileFocus.getOrPut(app.key) { FocusRequester() }
                val moving = movingKey == app.key
                LaunchedEffect(index, moving) { if (moving) runCatching { fr.requestFocus() } }
                AppTile(
                    app = app,
                    moving = moving,
                    modifier = Modifier
                        .focusRequester(fr)
                        .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                        .onPreviewKeyEvent { event ->
                            if (!moving) return@onPreviewKeyEvent false
                            if (event.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent true
                            // Répétitions du OK maintenu (l'appui long qui vient de lancer le déplacement) : ignorées.
                            if (event.nativeKeyEvent.repeatCount > 0 &&
                                (event.key == androidx.compose.ui.input.key.Key.DirectionCenter || event.key == androidx.compose.ui.input.key.Key.Enter)
                            ) return@onPreviewKeyEvent true
                            val delta = when (event.key) {
                                androidx.compose.ui.input.key.Key.DirectionLeft -> -1
                                androidx.compose.ui.input.key.Key.DirectionRight -> 1
                                androidx.compose.ui.input.key.Key.DirectionUp -> -4
                                androidx.compose.ui.input.key.Key.DirectionDown -> 4
                                else -> 0
                            }
                            if (delta != 0) {
                                val target = (index + delta).coerceIn(0, list.lastIndex)
                                if (target != index) {
                                    val newList = list.toMutableList().apply { add(target, removeAt(index)) }
                                    apps = newList
                                    saveOrder(context, newList.map { it.key })
                                }
                                return@onPreviewKeyEvent true
                            }
                            // OK, Entrée ou Retour : on pose l'appli.
                            movingKey = null
                            true
                        },
                    onLongClick = { movingKey = app.key },
                    onClick = {
                        if (app.launch.action == TOOLS_ACTION) onOpenTools()
                        else runCatching { context.startActivity(Intent(app.launch).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                )
            }
        }
    }
    }
}

@Composable
private fun AppTile(app: ShieldApp, moving: Boolean, modifier: Modifier, onLongClick: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .onFocusChanged { focused = it.hasFocus },
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF0C0F0E),
                focusedContainerColor = Color(0xFF0C0F0E)
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border.None,
                focusedBorder = Border(BorderStroke(if (moving) 5.dp else 3.dp, Green666), shape = shape)
            ),
            glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(elevationColor = Green666, elevation = 14.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = if (moving) 1.12f else 1.06f)
        ) {
            // 23/11 (David) : le Livre des morts = la couverture du Necronomicon, sans rien écrit dessus
            if (app.launch.action == TOOLS_ACTION) {
                Image(
                    painter = androidx.compose.ui.res.painterResource(com.nuvio.tv.R.drawable.necronomicon_666),
                    contentDescription = app.label,
                    contentScale = ContentScale.Crop,
                    alignment = androidx.compose.ui.BiasAlignment(0f, -0.25f),
                    modifier = Modifier.fillMaxSize()
                )
            } else
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                // l'écran de bord (cadre biomécanique, vitre noire)
                Image(
                    painter = androidx.compose.ui.res.painterResource(com.nuvio.tv.R.drawable.ecran_appli_666),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                // la vitre : logo en vert phosphore + lignes de balayage ; allumée plus fort quand elle est choisie
                Box(
                    modifier = Modifier
                        .fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.46f)
                            .fillMaxHeight(0.62f)
                            .background(
                                androidx.compose.ui.graphics.Brush.radialGradient(
                                    listOf(Color(0xFF39FF88).copy(alpha = if (focused) 0.28f else 0.10f), Color.Transparent)
                                ),
                                RoundedCornerShape(18.dp)
                            )
                            .drawWithContent {
                                drawContent()
                                var y = 0f
                                while (y < size.height) {
                                    drawLine(Color.Black.copy(alpha = 0.28f), androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 1.5f)
                                    y += 5f
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        // Le logo de l'appli (sinon sa bannière, sinon ses initiales)
                        val bitmap = remember(app) {
                            (app.icon ?: app.banner)?.let { d ->
                                runCatching { if (app.icon != null) d.toBitmap(160, 160) else d.toBitmap(320, 180) }.getOrNull()
                            }
                        }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = app.label,
                                contentScale = ContentScale.Fit,
                                colorFilter = PHOSPHORE_666,
                                alpha = if (focused) 1f else 0.78f,
                                modifier = Modifier.fillMaxSize().padding(if (app.icon != null) 10.dp else 6.dp)
                            )
                        } else {
                            Text(
                                text = app.label.split(" ").take(2).joinToString("") { it.take(1) }.uppercase(),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFF5CFF9A).copy(alpha = if (focused) 1f else 0.78f)
                            )
                        }
                    }
                }
            }
        }
        Text(
            text = app.label,
            style = if (focused) MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
            else com.nuvio.tv.ui.components.Font666.horror(MaterialTheme.typography.bodyMedium, 1.15f),
            color = if (focused) Color.White else com.nuvio.tv.ui.components.Font666.Green,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
