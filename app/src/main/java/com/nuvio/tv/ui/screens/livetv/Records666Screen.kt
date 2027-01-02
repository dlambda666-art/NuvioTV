package com.nuvio.tv.ui.screens.livetv

import com.nuvio.tv.ui.components.ignoreHeldOk666
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.core.tools.Record666
import kotlinx.coroutines.delay

private val RGreen = Color(0xFF60C321)
private val RMauve = Color(0xFFCC3CF0)
private val RMauveLight = Color(0xFFCC3CF0)
private val RGrey = Color(0xFFC8C3BE)
private val RDim = Color(0xFF8F8A85)

/** 666TVF : les films et épisodes enregistrés (Shield du bas), lisibles même sans internet. */
@Composable
fun Records666Screen(
    onPlay: (Record666.Rec, Boolean) -> Unit,
    onPlayRemote: (Record666.Rec, String) -> Unit = { _, _ -> },
    // 666TVF (14/11) : voir la fiche du film / de la série (de quoi ça parle), en haut comme en bas
    onOpenDetail: (Record666.Rec) -> Unit = {}
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Record666.init(context) }
    val items by Record666.items.collectAsState()
    val live by Record666.live.collectAsState()
    var place by remember { mutableStateOf(Record666.place(context)) }
    var menuFor by remember { mutableStateOf<Record666.Rec?>(null) }
    var removed666 by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(Unit) {
        while (true) { delay(5_000); place = Record666.place(context) }
    }
    val ongoing = items.filter { it.status == Record666.Status.QUEUED || it.status == Record666.Status.RUNNING || it.status == Record666.Status.FAILED }
        .sortedBy { it.addedAt }
    val ready = items.filter { it.status == Record666.Status.DONE }.sortedByDescending { it.addedAt }
    val first = remember { FocusRequester() }
    // 666TVF (11/11) : Shield du haut → les enregistrements d'en bas, lus par le réseau de la maison
    var remote by remember { mutableStateOf<List<Record666.Rec>?>(null) }
    // 29/12 : appui long sur un enregistrement de la Shield du bas → fiche ou suppression
    var farMenuFor by remember { mutableStateOf<Record666.Rec?>(null) }
    val scope666 = rememberCoroutineScope()
    // 26/11 : « elle ne répond pas » ≠ « rien de prêt » ; tant qu'elle ne répond pas, on redemande toutes les 30 s
    var noAnswer by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!Record666.enabledHere()) {
            while (true) {
                val got = com.nuvio.tv.core.tools.Lien666.remoteRecs()
                if (got != null) { remote = got.sortedByDescending { it.addedAt }; noAnswer = false; break }
                noAnswer = true
                delay(30_000)
            }
            runCatching { first.requestFocus() }
        }
    }
    LaunchedEffect(ongoing.isEmpty() && ready.isEmpty()) { runCatching { first.requestFocus() } }

    Box(Modifier.fillMaxSize()) {
        Image(
            painter = androidx.compose.ui.res.painterResource(com.nuvio.tv.R.drawable.bg_vaisseau_666),
            contentDescription = null, contentScale = ContentScale.Crop, alpha = 0.6f, modifier = Modifier.fillMaxSize()
        )
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 56.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 30.dp)) {
            item {
                Text(
                    "ENREGISTREMENTS",
                    style = com.nuvio.tv.ui.components.Font666.horror(androidx.tv.material3.MaterialTheme.typography.headlineLarge, 1.15f),
                    color = com.nuvio.tv.ui.components.Font666.Green
                )
                val p = place
                Text(
                    if (p == null) "Pas de stockage disponible"
                    else "${p.label} · ${Record666.gb(p.free)} libres sur ${Record666.gb(p.totalSpace)}" +
                        if (p.maxFile < Long.MAX_VALUE) " · clé en FAT32 : 4 Go max par fichier" else "",
                    color = RGrey, fontSize = 16.sp
                )
                if (p != null && p.totalSpace > 0) {
                    Bar(1f - p.free.toFloat() / p.totalSpace, Modifier.width(520.dp).padding(top = 10.dp))
                }
                if (!Record666.enabledHere()) {
                    Text(
                        when {
                            remote == null && noAnswer -> "La Shield du bas ne répond pas (éteinte, ou plus sur le réseau de la maison). Je réessaie toutes les 30 s…"
                            remote == null -> "Je demande à la Shield du bas…"
                            remote!!.isEmpty() -> "Rien de prêt sur la Shield du bas pour l'instant."
                            else -> "Sur la Shield du bas · lus par le réseau de la maison, même si TorBox tombe"
                        },
                        color = RDim, fontSize = 16.sp, modifier = Modifier.padding(top = 30.dp)
                    )
                } else if (ongoing.isEmpty() && ready.isEmpty()) {
                    Text(
                        "Rien d'enregistré pour l'instant.\nDans la liste des liens d'un film ou d'un épisode : appui long sur OK → « Enregistrer ».",
                        color = RGrey, fontSize = 18.sp, modifier = Modifier.padding(top = 30.dp)
                    )
                }
            }
            val far = remote.orEmpty()
            if (!Record666.enabledHere() && far.isNotEmpty()) {
                val rowsFar = far.chunked(6)
                items(rowsFar.size, key = { "far_$it" }) { i ->
                    Row(horizontalArrangement = Arrangement.spacedBy(22.dp), modifier = Modifier.padding(bottom = 16.dp, top = if (i == 0) 20.dp else 0.dp)) {
                        rowsFar[i].forEach { r ->
                            ReadyCard(
                                r,
                                modifier = if (i == 0 && r == rowsFar[0].first()) Modifier.focusRequester(first) else Modifier,
                                onClick = { com.nuvio.tv.core.tools.Lien666.recUrl(r.id)?.let { onPlayRemote(r, it) } },
                                onLongClick = { farMenuFor = r },
                                remote = true
                            )
                        }
                    }
                }
            }
            if (ongoing.isNotEmpty()) {
                item { Section("En cours") }
                items(ongoing, key = { "o_" + it.id }) { r ->
                    OngoingCard(
                        r, live[r.id],
                        modifier = if (r == ongoing.first()) Modifier.focusRequester(first) else Modifier,
                        onClick = { if (r.status == Record666.Status.FAILED) Record666.retry(context, r.id) else menuFor = r },
                        onLongClick = { menuFor = r }
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
            if (ready.isNotEmpty()) {
                item { Section("Prêts à regarder, même sans internet") }
                val rows = ready.chunked(6)
                items(rows.size, key = { "r_$it" }) { i ->
                    Row(horizontalArrangement = Arrangement.spacedBy(22.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                        rows[i].forEach { r ->
                            ReadyCard(
                                r,
                                modifier = if (ongoing.isEmpty() && i == 0 && r == rows[0].first()) Modifier.focusRequester(first) else Modifier,
                                onClick = { if (r.file.exists()) onPlay(r, false) else menuFor = r },
                                onLongClick = { menuFor = r }
                            )
                        }
                    }
                }
                item {
                    Text("OK : regarder · appui long sur OK : la fiche / reprendre du début / garder / supprimer · vu → effacé 3 jours après", color = RDim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
            // 666TVF (12/11) : en bas (en haut, le curseur ne pouvait plus descendre) — ce qui attend un lien pour s'enregistrer tout seul (essais toutes les 3 h)
            val waiting666 = if (Record666.enabledHere()) com.nuvio.tv.core.tools.AutoRecord666.waiting(context).filterNot { it.label in removed666 } else emptyList()
            if (waiting666.isNotEmpty()) {
                item { Section("En attente (enregistrement auto)") }
                val rowsW = waiting666.chunked(6)
                items(rowsW.size, key = { "w_$it" }) { i ->
                    Row(horizontalArrangement = Arrangement.spacedBy(22.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                        rowsW[i].forEach { w ->
                            WaitingCard666(
                                w,
                                modifier = if (ongoing.isEmpty() && ready.isEmpty() && i == 0 && w == rowsW[0].first()) Modifier.focusRequester(first) else Modifier,
                                onRelaunch = {
                                    com.nuvio.tv.core.tools.AutoRecord666.relaunch(context, w.filmId, w.epKey)
                                    removed666 = removed666 + w.label
                                    android.widget.Toast.makeText(context, "${w.label} : relancé (8 nouveaux essais)", android.widget.Toast.LENGTH_SHORT).show()
                                },
                                onRemove = {
                                    w.filmId?.let { com.nuvio.tv.core.tools.AutoRecord666.removeFilm(context, it) }
                                    w.epKey?.let { com.nuvio.tv.core.tools.AutoRecord666.removeEpisode(context, it) }
                                    removed666 = removed666 + w.label
                                    android.widget.Toast.makeText(context, "${w.label} : retiré de la file", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }
            }
        }
        farMenuFor?.let { r ->
            RecordMenu(
                r,
                onPlayFromStart = {},
                onOpenDetail = { farMenuFor = null; onOpenDetail(r) },
                onRetry = {},
                onDelete = {
                    farMenuFor = null
                    scope666.launch {
                        val ok = com.nuvio.tv.core.tools.Lien666.remoteDelete(r.id)
                        if (ok) remote = remote.orEmpty().filterNot { it.id == r.id }
                        android.widget.Toast.makeText(context, if (ok) "${r.label} : effacé de la Shield du bas" else "La Shield du bas ne répond pas : rien d'effacé", android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                onToggleKeep = {},
                onDismiss = { farMenuFor = null },
                far = true
            )
        }
        menuFor?.let { r ->
            RecordMenu(
                r,
                onPlayFromStart = { menuFor = null; onPlay(r, true) },
                onOpenDetail = { menuFor = null; onOpenDetail(r) },
                onRetry = { menuFor = null; Record666.retry(context, r.id) },
                onDelete = { menuFor = null; Record666.delete(context, r.id) },
                onToggleKeep = { menuFor = null; Record666.setKeep(context, r.id, !r.keep) },
                onChecked = { menuFor = null; Record666.clearDoubt(context, r.id) },
                onDismiss = { menuFor = null }
            )
        }
    }
}

@Composable
private fun WaitingCard666(w: com.nuvio.tv.core.tools.AutoRecord666.Waiting, modifier: Modifier = Modifier, onRelaunch: () -> Unit = {}, onRemove: () -> Unit = {}) {
    val now = System.currentTimeMillis()
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.width(150.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // sélectionnable (rien ne se passe au clic) : sinon la liste ne peut pas défiler jusqu'ici
        Surface(
            // 12/11 : appui long = retirer de la file
            // 20/12 : abandonné → OK = relancer
            onClick = {
                if (w.gaveUp > 0) onRelaunch()
                else android.widget.Toast.makeText(context, "Appui long sur OK : retirer de la file", android.widget.Toast.LENGTH_SHORT).show()
            },
            onLongClick = onRemove,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(40.dp)),
            border = ClickableSurfaceDefaults.border(focusedBorder = androidx.tv.material3.Border.None),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
            glow = androidx.tv.material3.ClickableSurfaceDefaults.glow(focusedGlow = androidx.tv.material3.Glow(Phosphore666.copy(alpha = 0.45f), 16.dp)),
            modifier = modifier.size(150.dp, 300.dp).onFocusChanged { focused = it.hasFocus }
        ) {
            Capsule666(w.poster, w.label, focused)
        }
        Text(w.label, color = com.nuvio.tv.ui.components.Font666.Mauve.copy(alpha = if (focused) 1f else 0.85f), fontSize = 14.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 10f)),   /* 28/12 : en attente aussi en mauve */ maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        val (line, color) = when {
            w.gaveUp > 0 -> "VF guettée 2 fois par jour · OK : relancer" to Color(0xFFE8B04A)
            w.nextAt <= now -> "Recherche au prochain passage" to RGreen
            else -> ("Essai ${w.tries}/${com.nuvio.tv.core.tools.AutoRecord666.MAX_TRIES} · prochain à " +
                java.text.SimpleDateFormat("HH:mm", java.util.Locale.FRANCE).format(java.util.Date(w.nextAt))) to Color(0xFFE8B04A)
        }
        Text(line, color = color, fontSize = 12.sp)
        if (w.why != null && (w.nextAt > now || w.gaveUp > 0)) Text(w.why, color = RDim, fontSize = 12.sp, maxLines = 3)
    }
}

@Composable
private fun Section(t: String) {
    Text(t, color = RMauve, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 22.dp, bottom = 10.dp))
}

@Composable
private fun Bar(frac: Float, modifier: Modifier) {
    Box(modifier.height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF2A2626))) {
        Box(
            Modifier.fillMaxHeight().fillMaxWidth(frac.coerceIn(0f, 1f))
                .background(Brush.horizontalGradient(listOf(RGreen, RMauve)))
        )
    }
}

private fun posterModel(r: Record666.Rec): Any? = if (r.posterFile.exists()) android.net.Uri.fromFile(r.posterFile).toString() else r.posterUrl

@Composable
private fun OngoingCard(r: Record666.Rec, l: Record666.Live?, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.width(820.dp),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xE61C1A1A), focusedContainerColor = Color(0xFF2A2230)),
        border = ClickableSurfaceDefaults.border(focusedBorder = androidx.tv.material3.Border(BorderStroke(2.dp, RMauve), shape = shape)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = posterModel(r), contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(70.dp, 104.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF2A2626))
            )
            Spacer(Modifier.width(18.dp))
            Column {
                Text(r.label, color = Color(0xFFF2EFE9), fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val total = l?.total?.takeIf { it > 0 } ?: r.total
                val bytes = l?.bytes ?: r.partFile.length()
                val parts = buildList {
                    if (r.quality.isNotBlank()) add(r.quality)
                    if (total > 0) add("${Record666.gb(bytes)} / ${Record666.gb(total)}") else if (bytes > 0) add(Record666.gb(bytes))
                    if (r.status == Record666.Status.RUNNING && l != null && l.note == null && l.bytesPerSec > 0) {
                        add(String.format(java.util.Locale.FRANCE, "%.1f Mo/s", l.bytesPerSec / 1048576.0))
                        if (total > 0) add("encore ~${((total - bytes) / l.bytesPerSec / 60).coerceAtLeast(1)} min")
                    }
                    if (r.status == Record666.Status.QUEUED) add("en file d'attente")
                }
                Text(parts.joinToString(" · "), color = RGrey, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
                if (total > 0) Bar(bytes.toFloat() / total, Modifier.width(560.dp).padding(top = 10.dp))
                when {
                    r.status == Record666.Status.FAILED ->
                    {
                        Text("${r.error ?: "Échec"} · OK pour réessayer", color = Color(0xFFE05A5A), fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
                        // 02/01/2027 : quand Frank réessaiera tout seul
                        val ctx666 = LocalContext.current
                        val next666 = remember(r) { com.nuvio.tv.core.tools.Reessai666.line(com.nuvio.tv.core.tools.AutoRecord666.suivi(ctx666, r.id), System.currentTimeMillis()) }
                        if (next666 != null) Text("🔁 $next666", color = Color(0xFFE8B04A), fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    l?.note != null ->
                        Text(l.note, color = RMauveLight, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
                    else ->
                        Text("⏸ Se met en pause tout seul quand tu regardes un film", color = RMauveLight, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

/**
 * 16/12 (David) : chaque enregistrement dort dans une capsule d'hypersommeil (image Gemini de David) : l'affiche
 * derrière la vitre embuée, la capsule choisie s'allume en vert et sa vitre s'éclaircit ; le titre en vert phosphore.
 */
@Composable
private fun Capsule666(poster: Any?, label: String, focused: Boolean, dim: String? = null) {
    Box(Modifier.fillMaxSize()) {
        // l'affiche, juste derrière la vitre (vitre : x 32,4 → 67,4 %, y 25,7 → 66,7 % de la capsule)
        Box(
            Modifier
                .fillMaxSize()
                .padding(start = 0.dp),
            contentAlignment = Alignment.TopStart
        ) {
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                val w = maxWidth; val h = maxHeight
                Box(
                    Modifier
                        .padding(start = w * 0.304f, top = h * 0.19f)   // 27/12 : capsule GPT, vitre plus grande
                        .size(w * 0.392f, h * 0.478f)
                        .clip(RoundedCornerShape(percent = 45))
                        .background(Color(0xFF0B120E))
                ) {
                    if (poster != null) AsyncImage(model = poster, contentDescription = label, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    // la buée verte (moins forte sur la capsule choisie)
                    Box(Modifier.fillMaxSize().background(Color(0xFF1F5A3A).copy(alpha = if (focused) 0.10f else 0.42f)))
                    if (dim != null) Box(Modifier.fillMaxSize().background(Color(0xB3000000)), contentAlignment = Alignment.Center) {
                        Text(dim, color = RGrey, fontSize = 12.sp, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        // la capsule par-dessus (la vitre de l'image est transparente)
        Image(
            painter = androidx.compose.ui.res.painterResource(com.nuvio.tv.R.drawable.capsule_666),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize()
        )
    }
}

private val Phosphore666 = Color(0xFF78F52A)

@Composable
private fun ReadyCard(r: Record666.Rec, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit, remote: Boolean = false) {
    val shape = RoundedCornerShape(40.dp)
    val missing = !remote && !r.file.exists()
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.width(150.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier.size(150.dp, 300.dp).onFocusChanged { focused = it.hasFocus },
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
            border = ClickableSurfaceDefaults.border(focusedBorder = androidx.tv.material3.Border.None),
            glow = androidx.tv.material3.ClickableSurfaceDefaults.glow(focusedGlow = androidx.tv.material3.Glow(Phosphore666.copy(alpha = 0.55f), 18.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f)
        ) {
            Capsule666(posterModel(r), r.label, focused, if (missing) "Clé débranchée" else null)
        }
        Text(
            r.label,
            // 28/12 : vert sur couloir vert = illisible → mauve fluo, détouré de noir
            color = if (focused) com.nuvio.tv.ui.components.Font666.Mauve else com.nuvio.tv.ui.components.Font666.Mauve.copy(alpha = 0.85f),
            fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 10f)),
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp)
        )
        val now = System.currentTimeMillis()
        when {
            // 01/01 (lot 2) : fichier louche, gardé quand même
            r.doubt != null -> Text("⚠ à vérifier", color = Color(0xFFE8B04A), fontSize = 13.sp)
            r.watchedAt > 0 && r.keep -> Text("Vu ✓ · 📌 gardé", color = RGreen, fontSize = 13.sp)
            r.watchedAt > 0 -> {
                val left = ((Record666.AUTO_DELETE_AFTER_MS - (now - r.watchedAt)) / (24L * 3600 * 1000)).coerceAtLeast(0) + 1
                Text("Vu ✓ · effacé dans ${left} j", color = RGreen, fontSize = 13.sp)
            }
            else -> Text(
                listOfNotNull(
                    if (r.keep) "📌" else null,
                    if (r.auto) "auto" else null,
                    r.total.takeIf { it > 0 }?.let { Record666.gb(it) },
                    r.quality.ifBlank { null }
                ).joinToString(" · "),
                color = RDim, fontSize = 13.sp
            )
        }
    }
}

private fun hasDetail666(r: Record666.Rec): Boolean = r.contentId?.substringBefore(':')?.let { it.startsWith("tt") || it.startsWith("tmdb") } == true

@Composable
private fun RecordMenu(r: Record666.Rec, onPlayFromStart: () -> Unit, onOpenDetail: () -> Unit, onRetry: () -> Unit, onDelete: () -> Unit, onToggleKeep: () -> Unit, onDismiss: () -> Unit, far: Boolean = false, onChecked: () -> Unit = {}) {
    val first = remember { FocusRequester() }
    // 666TVF (11/11) : Shield du haut → les enregistrements d'en bas, lus par le réseau de la maison
    var remote by remember { mutableStateOf<List<Record666.Rec>?>(null) }
    LaunchedEffect(Unit) {
        if (!Record666.enabledHere()) {
            remote = com.nuvio.tv.core.tools.Lien666.remoteRecs().orEmpty().sortedByDescending { it.addedAt }
            runCatching { first.requestFocus() }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.ignoreHeldOk666().width(480.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF1C1A1A))
                .border(2.dp, RMauve, RoundedCornerShape(16.dp)).padding(24.dp)
        ) {
            Text(r.label, color = Color(0xFFF2EFE9), fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            if (r.doubt != null) Text(
                "⚠ À vérifier : ${r.doubt}. Regarde si c'est le bon. Sinon, relance depuis la liste des liens : celui-ci reste à côté.",
                color = Color(0xFFE8B04A), fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp)
            )
            // 02/01/2027 : lu dans le fichier à l'ouverture du menu ; rien n'est modifié
            var lieu666 by remember(r.id) { mutableStateOf<com.nuvio.tv.core.tools.Entier666.Lieu?>(null) }
            LaunchedEffect(r.id) {
                if (!far && r.status == Record666.Status.DONE) lieu666 = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.nuvio.tv.core.tools.Entier666.lieu(r.file) }
            }
            when (lieu666) {
                com.nuvio.tv.core.tools.Entier666.Lieu.DISQUE -> "💾 Le film est bien sur le disque" to RGrey
                com.nuvio.tv.core.tools.Entier666.Lieu.DISTANT -> "🌐 Pas sur le disque : ce fichier ne contient qu'une adresse, lue par Internet" to Color(0xFFE8B04A)
                com.nuvio.tv.core.tools.Entier666.Lieu.PAS_UN_FILM -> "⚠ Ce fichier ne contient pas de film" to Color(0xFFE8B04A)
                com.nuvio.tv.core.tools.Entier666.Lieu.INCONNU -> "Fichier pas vérifiable (disque débranché ?)" to RGrey
                null -> null
            }?.let { (t, c) -> Text(t, color = c, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
            if (r.origin != null) Text("Fichier d'origine : ${r.origin}", color = RGrey, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            val ctx666 = LocalContext.current
            val tries666 = remember(r.id) { if (far) emptyList() else com.nuvio.tv.core.tools.Reessai666.traces(com.nuvio.tv.core.tools.AutoRecord666.suivi(ctx666, r.id)) }
            if (tries666.isNotEmpty()) Text("Essais automatiques :\n" + tries666.joinToString("\n"), color = RGrey, fontSize = 12.sp, maxLines = 8, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(16.dp))
            var firstUsed = false
            fun Modifier.firstOnce(): Modifier = if (!firstUsed) { firstUsed = true; this.focusRequester(first) } else this
            val colors = ButtonDefaults.colors(
                containerColor = Color(0xFF2A2626), contentColor = Color(0xFFF2EFE9),
                focusedContainerColor = RMauve, focusedContentColor = Color.White
            )
            if (r.status == Record666.Status.DONE && r.file.exists()) {
                Button(onClick = onPlayFromStart, colors = colors, modifier = Modifier.fillMaxWidth().firstOnce()) {
                    Text("▶  Reprendre du début", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(10.dp))
            }
            if (hasDetail666(r)) {
                Button(onClick = onOpenDetail, colors = colors, modifier = Modifier.fillMaxWidth().firstOnce()) {
                    Text("📖  Voir la fiche", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(10.dp))
            }
            if (r.status == Record666.Status.DONE && !far) {
                Button(onClick = onToggleKeep, colors = colors, modifier = Modifier.fillMaxWidth().firstOnce()) {
                    Text(
                        if (r.keep) "Ne plus garder (effacé 3 jours après l'avoir vu)" else "📌  Garder (jamais effacé tout seul)",
                        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
            if (r.doubt != null && !far) {
                Button(onClick = onChecked, colors = colors, modifier = Modifier.fillMaxWidth().firstOnce()) {
                    Text("✓  C'est bon, enlever l'alerte", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(10.dp))
            }
            if (r.status == Record666.Status.FAILED) {
                Button(onClick = onRetry, colors = colors, modifier = Modifier.fillMaxWidth().firstOnce()) {
                    Text("↻  Réessayer", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(10.dp))
            }
            Button(onClick = onDelete, colors = colors, modifier = Modifier.fillMaxWidth().firstOnce()) {
                Text(if (far) "🗑  Supprimer (disque de la Shield du bas)" else if (r.status == Record666.Status.DONE) "🗑  Supprimer" else "✕  Arrêter et supprimer", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(10.dp))
            Button(onClick = onDismiss, colors = colors, modifier = Modifier.fillMaxWidth()) {
                Text("Annuler", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            }
        }
    }
}
