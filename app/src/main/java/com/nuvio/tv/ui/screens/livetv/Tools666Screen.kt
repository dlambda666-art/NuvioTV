package com.nuvio.tv.ui.screens.livetv

import com.nuvio.tv.ui.components.wall666
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.paint
import com.nuvio.tv.ui.components.vein666
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.graphics.graphicsLayer
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.core.tools.Backup666
import com.nuvio.tv.core.tools.Clock666
import com.nuvio.tv.core.tools.Http666
import com.nuvio.tv.core.tools.Light666
import com.nuvio.tv.data.local.PluginDataStore
import com.nuvio.tv.domain.repository.AddonRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Blood = Color(0xFF9B30D9)
/** 666TVF : rouge gardé pour les pannes seulement ; le reste est mauve (28/10). */
private val Red666 = Color(0xFFC3121F)
private val Green666 = Color(0xFF4CC36B)
private val Orange666 = Color(0xFFE59A2B)

/** Une ligne de l'écran « État 666 ». Les adresses ne sont jamais affichées (elles contiennent tes clés). */
data class Health666(val name: String, val detail: String, val ok: Boolean?)

@HiltViewModel
class Tools666ViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val appCtx666: android.content.Context,
    private val addonRepository: AddonRepository,
    private val pluginDataStore: PluginDataStore,
    private val pluginHealth: com.nuvio.tv.core.tools.PluginHealth666,
    private val startupSync666: com.nuvio.tv.core.sync.StartupSyncService,
    private val homeReorg666: com.nuvio.tv.core.tools.HomeReorg666
) : ViewModel() {
    // 666TVF : réorganisation de l'accueil (portes de l'horreur)
    private val _reorgReport = MutableStateFlow<List<String>>(emptyList())
    val reorgReport: StateFlow<List<String>> = _reorgReport
    private val _canUndoReorg = MutableStateFlow(homeReorg666.canUndo())
    val canUndoReorg: StateFlow<Boolean> = _canUndoReorg

    fun reorganizeHome() {
        viewModelScope.launch {
            _reorgReport.value = listOf("Réorganisation en cours…")
            _reorgReport.value = runCatching { homeReorg666.apply() }.getOrElse { listOf("Erreur : ${it.message}") }
            _canUndoReorg.value = homeReorg666.canUndo()
        }
    }

    fun undoReorganize() {
        viewModelScope.launch {
            val ok = runCatching { homeReorg666.undo() }.getOrDefault(false)
            _reorgReport.value = listOf(if (ok) "Accueil remis comme avant" else "Rien à annuler")
            _canUndoReorg.value = homeReorg666.canUndo()
        }
    }

    private val _checks = MutableStateFlow<List<Health666>>(emptyList())
    val checks: StateFlow<List<Health666>> = _checks
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    fun runChecks() {
        if (_running.value) return
        _running.value = true
        viewModelScope.launch {
            val rows = withContext(Dispatchers.IO) {
                val list = mutableListOf<suspend () -> Health666>()
                list += { webRow("Internet", "https://clients3.google.com/generate_204") }
                list += { webRow("TorBox", "https://api.torbox.app/") }
                list += { webRow("Passer le générique (IntroDB)", "https://api.introdb.app/") }
                // 666TVF (11/11) : Mémoire 666 — les deux Shield se parlent-elles ? (vrai échange, pas seulement un ping)
                list += {
                    val m = runCatching { com.nuvio.tv.core.tools.Lien666.syncNow(appCtx666) }.getOrNull()
                    val peer = com.nuvio.tv.core.tools.Lien666.peer
                    when {
                        m != null -> Health666("Lien entre les Shield", "${peer?.name ?: "autre Shield"} · échange fait : ${m.text} reçus", true)
                        peer == null -> Health666("Lien entre les Shield", "Autre Shield introuvable sur le wifi (allumée ? FrankenStream ouvert ?)", null)
                        else -> Health666("Lien entre les Shield", "${peer.name} ne répond pas (éteinte, FrankenStream fermé, ou modem en train de redémarrer)", null)
                    }
                }
                // 666TVF (12/11) : la mise à jour automatique de l'autre Shield
                list += {
                    val theirs = runCatching { com.nuvio.tv.core.tools.Lien666.peerVersion() }.getOrNull()
                    val mine = com.nuvio.tv.core.tools.Maj666.myCode(appCtx666)
                    when {
                        theirs == null -> Health666("Mise à jour de l'autre Shield", "Autre Shield injoignable pour l'instant", null)
                        theirs.code >= mine -> Health666("Mise à jour de l'autre Shield", "À jour (${theirs.name})", true)
                        else -> Health666("Mise à jour de l'autre Shield", "En retard (${theirs.name}) · " +
                            (com.nuvio.tv.core.tools.Maj666.lastStatus(appCtx666) ?: "envoi au prochain passage"), null)
                    }
                }
                // 666TVF (11/11) : le moteur VF (French-Stream + ce que la Shield a appris)
                list += {
                    val (detail, ok) = runCatching { com.nuvio.tv.core.tools.VfCheck666.engineStatus() }.getOrDefault("Erreur" to false)
                    Health666("Moteur VF", detail, ok)
                }
                // 666TVF : commencé en bas, repris en haut — passe par le compte Nuvio des deux Shield.
                list += {
                    if (startupSync666.hasAccount666) Health666("Reprise entre les Shield", "Compte Nuvio connecté", true)
                    else Health666("Reprise entre les Shield", "Pas de compte Nuvio : connecte le même sur les deux Shield", false)
                }
                val addons = withTimeoutOrNull(5_000) { addonRepository.getInstalledAddons().first() }.orEmpty()
                addons.forEach { a ->
                    list += {
                        val code = Http666.status(a.baseUrl.trimEnd('/') + "/manifest.json")
                        Health666("Addon · ${a.displayName}", statusText(code), code in 200..299)
                    }
                }
                val repos = withTimeoutOrNull(5_000) { pluginDataStore.repositories.first() }.orEmpty()
                val scrapers = withTimeoutOrNull(5_000) { pluginDataStore.scrapers.first() }.orEmpty()
                repos.forEach { r ->
                    list += {
                        val active = scrapers.count { it.repositoryId == r.id && it.enabled }
                        val code = Http666.status(r.url)
                        val ok = code in 200..299
                        Health666(
                            "Plugins · ${r.name}",
                            (if (ok) "Dépôt joignable" else statusText(code)) + " · $active actif(s)",
                            if (!ok) false else if (active == 0) null else true
                        )
                    }
                }
                coroutineScopeAll(list)
            }
            // 666TVF : chaque plugin passe le test Matrix sur la Shield (liens de config compris).
            _checks.value = rows + Health666("Plugins · test Matrix", "en cours (environ 1 min)…", null)
            val plugins = withContext(Dispatchers.IO) { runCatching { pluginHealth.checkAll() }.getOrDefault(emptyList()) }
            // 10/12 (David : « je ne vois pas où est C411 ») : l'état de chaque source de Comet666, une ligne chacune
            val src666 = runCatching { pluginHealth.sources() }.getOrDefault(emptyList()).map {
                Health666("Comet666 · ${it.name}", it.status.ifBlank { "pas interrogé" },
                    when { it.status.startsWith("ok") -> true; it.status.startsWith("panne") || it.status == "vide" -> false; else -> null })
            }
            _checks.value = rows + plugins.map { Health666("Plugin · ${it.name}", it.detail, it.ok) } + src666
            _running.value = false
        }
    }

    private suspend fun coroutineScopeAll(list: List<suspend () -> Health666>): List<Health666> =
        kotlinx.coroutines.coroutineScope { list.map { async { it() } }.awaitAll() }

    private fun webRow(name: String, url: String): Health666 {
        val code = Http666.status(url)
        // Un serveur qui répond, même par une erreur de page, est en ligne.
        val up = code in 100..499
        return Health666(name, if (up) "En ligne" else statusText(code), up)
    }

    private fun statusText(code: Int): String = when {
        code in 200..299 -> "OK"
        code == -1 -> "Injoignable"
        code in 500..599 -> "Serveur en panne ($code)"
        else -> "Erreur $code"
    }
}

@Composable
fun Tools666Screen(viewModel: Tools666ViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val checks by viewModel.checks.collectAsState()
    val running by viewModel.running.collectAsState()
    val reorgReport by viewModel.reorgReport.collectAsState()
    val canUndoReorg by viewModel.canUndoReorg.collectAsState()
    var lastBackup by remember { mutableStateOf(Backup666.lastBackupAt(context)) }
    var busy by remember { mutableStateOf(false) }
    val sourceStats = remember { com.nuvio.tv.core.tools.SourceStats666.summary(context) }
    var morgue by remember { mutableStateOf(com.nuvio.tv.ui.screens.home.Morgue666.enabled(context)) }
    var menuOrder by remember { mutableStateOf(com.nuvio.tv.core.tools.MenuOrder666.fullOrder()) }
    var movingRoute by remember { mutableStateOf<String?>(null) }
    var pluginOrder by remember { mutableStateOf(com.nuvio.tv.core.tools.PluginOrder666.order) }
    var movingPlugin by remember { mutableStateOf<String?>(null) }
    val first = remember { FocusRequester() }
    var annonces by remember { mutableStateOf(com.nuvio.tv.core.tools.Announce666.entries(context)) }
    var overlayOk by remember { mutableStateOf(com.nuvio.tv.core.tools.Announce666.canOverlay(context)) }
    // 16/11 : toujours revenir à FrankenStream, ouverture sur l'Abattoir, journal des coupures
    var returnOk by remember { mutableStateOf(com.nuvio.tv.core.wake.Return666.enabled(context)) }
    var abattoirOpen by remember { mutableStateOf(com.nuvio.tv.core.wake.WakeLaunch666.abattoirOnOpen(context)) }
    var antiPub666 by remember { mutableStateOf(com.nuvio.tv.core.tools.AntiPub666.wanted(context)) }
    var netLocal by remember { mutableStateOf(com.nuvio.tv.core.tools.Net666.entries(context)) }
    var netRemote by remember { mutableStateOf<List<com.nuvio.tv.core.tools.Net666.Entry>?>(null) }
    // 22/11 : Rapport pour Claude (QR code vers la page du rapport, sur le réseau de la maison)
    var showRapport by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { netRemote = runCatching { com.nuvio.tv.core.tools.Lien666.remoteNetLog() }.getOrNull() }
    LaunchedEffect(Unit) {
        // l'autorisation se donne dans les réglages Android, puis on revient ici
        while (true) {
            kotlinx.coroutines.delay(2_000L)
            overlayOk = com.nuvio.tv.core.tools.Announce666.canOverlay(context)
            annonces = com.nuvio.tv.core.tools.Announce666.entries(context)
            returnOk = com.nuvio.tv.core.wake.Return666.enabled(context)
            netLocal = com.nuvio.tv.core.tools.Net666.entries(context)
        }
    }
    // 01/12 : le livre (chapitres, journal de bord page par page, couverture qui s'ouvre)
    val chapters = remember { Necro666.chapters(com.nuvio.tv.core.tools.Record666.enabledHere()) }
    var chapter by remember { mutableStateOf(chapters.first().id) }
    var journalPage by remember { mutableStateOf(0) }
    var docteurBusy by remember { mutableStateOf(false) }
    var docteurLast by remember { mutableStateOf<String?>(null) }
    var reparationPending by remember { mutableStateOf(com.nuvio.tv.core.tools.Reparation666.pending(context)) }
    val tocFocus = remember { List(chapters.size) { FocusRequester() } }
    var opened by remember { mutableStateOf(false) }
    val coverAngle by androidx.compose.animation.core.animateFloatAsState(
        if (opened) -180f else 0f, androidx.compose.animation.core.tween(1100, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "cover666"
    )
    LaunchedEffect(Unit) {
        viewModel.runChecks()
        kotlinx.coroutines.delay(450)
        opened = true
        runCatching { tocFocus[0].requestFocus() }
    }

    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { Backup666.restore(context, it) } }
                    .getOrNull() == true
            }
            if (!ok) toast(context, "Ce fichier n'est pas une sauvegarde FrankenStream")
        }
    }

    Box(Modifier.fillMaxSize()) {
        Image(
            painter = androidx.compose.ui.res.painterResource(com.nuvio.tv.R.drawable.bg_vaisseau_666),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = 0.6f,
            modifier = Modifier.fillMaxSize()
        )
        // 01/12 (David) : le Necronomicon est un vrai livre. La couverture s'ouvre ; à gauche le sommaire
        // (chaque chapitre se choisit à la télécommande), à droite la page, qui tourne quand on change de chapitre.
        // Tout ce qui est écrit se sélectionne : haut / bas parcourt tout (test de MacReady compris).
        Row(Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 22.dp)) {
            // ---- page de gauche : le sommaire ----
            Column(
                Modifier.weight(0.3f).fillMaxSize()
                    // 8/12 (David) : la page du sommaire est un mur biomécanique, comme le menu latéral
                    .clip(RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp))
                    .wall666(com.nuvio.tv.R.drawable.mur_menu_666, alpha = 0.85f)
                    .background(Color(0x40000000))
                    .padding(horizontal = 18.dp, vertical = 18.dp)
            ) {
                Text("NECRONOMICON", style = androidx.compose.ui.text.TextStyle(fontFamily = com.nuvio.tv.ui.theme.Creepster666Family, fontSize = 30.sp, color = Blood))
                Text("Naturom Demonto · sommaire", color = Color(0xFF8F8A85), style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    chapters.forEachIndexed { i, c ->
                        item(key = "toc_" + c.id) {
                            TocRow666(
                                title = c.title, roman = Necro666.roman(i + 1), selected = c.id == chapter,
                                modifier = Modifier.focusRequester(tocFocus[i]),
                                onFocused = { if (chapter != c.id) { chapter = c.id; journalPage = 0 } }
                            )
                        }
                    }
                }
            }
            // ---- la reliure ----
            Box(Modifier.width(16.dp).fillMaxHeight().background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(PageDark, Color.Black, Color(0xFF2A1D14), Color.Black, PageDark))))
            // ---- page de droite : le chapitre (elle tourne) ----
            val flip = remember { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(chapter) { flip.snapTo(80f); flip.animateTo(0f, androidx.compose.animation.core.tween(380)) }
            Box(
                Modifier.weight(0.7f).fillMaxSize()
                    .graphicsLayer {
                        rotationY = flip.value
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                        cameraDistance = 14f * density
                    }
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(PageDark, PageDark, PageEdge)), RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp))
            ) {
        androidx.compose.runtime.key(chapter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {

            if (chapter == "rapport") {
            // ---------- 22/11 : Rapport pour Claude ----------
            item { Section("Rapport pour Claude", "Un souci ? Scanne le QR code avec ton téléphone et colle le rapport dans la conversation") }
            item {
                ActionRow(
                    "📋 Rapport pour Claude",
                    "Version, réglages, cavaliers, annonces et coupures des 7 derniers jours. Jamais de clé, de token ni de lien de config.",
                    onClick = { showRapport = true }
                )
            }

            }
            if (chapter == "docteur") {
            // ---------- 01/12 : le Docteur Frank ----------
            item { Section("Docteur Frank", "Quand la cloche sonne pour une panne, Claude examine le Rapport et écrit son diagnostic dans le journal de bord. Il peut retester ou mettre un cavalier en pause 24 h, rien d'autre.") }
            // 6/12 : le cerveau de Frank (ce qu'il a appris tout seul sur cette Shield)
            item { Section("Le cerveau de Frank", "Ce que Frank a appris tout seul sur cette Shield : cavaliers, mémoire, heures, génériques. Rien ne sort de la Shield.") }
            item {
                var learned by remember { mutableStateOf(com.nuvio.tv.core.tools.Cerveau666.lines(context)) }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReadRow666 { Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        learned.forEach { Text("🧠 $it", color = Color(0xFFBDB5AA)) }
                    } }
                    ActionRow("🗑 Tout oublier", "Efface tout ce que Frank a appris (il recommence à apprendre de zéro)", onClick = {
                        com.nuvio.tv.core.tools.Cerveau666.forget(context)
                        learned = com.nuvio.tv.core.tools.Cerveau666.lines(context)
                    })
                }
            }
            item { ReadRow666 { Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                val has = com.nuvio.tv.core.tools.Docteur666.hasKey(context)
                Text(if (has) "✓ Clé Claude présente sur cette Shield" else "✗ Pas encore de clé Claude sur cette Shield", color = if (has) com.nuvio.tv.ui.components.Font666.Green else Blood)
                Text("Dépensé ce mois-ci : " + String.format(java.util.Locale.FRANCE, "%.3f", com.nuvio.tv.core.tools.Docteur666.spentMicros(context) / 1_000_000.0) + " $ (plafond 3 $)", color = Color(0xFFBDB5AA))
                val ip = com.nuvio.tv.core.tools.Lien666.ownIp(context)
                Text("Pour coller la clé, depuis ton téléphone : " + (ip?.let { "http://$it:8666/docteur" } ?: "adresse introuvable (pas de réseau ?)"), color = Color(0xFFBDB5AA))
                // 02/12 : étage 2
                val rep = com.nuvio.tv.core.tools.Docteur666.hasRoutine(context)
                Text("⚖️ Le Juge (liens « VF ? ») : ${com.nuvio.tv.core.tools.Juge666.knownCount()} nom(s) de fichier déjà jugé(s)", color = Color(0xFFBDB5AA))
                Text(if (rep) "✓ Réparateur branché : un vrai bug de Frank est envoyé à Claude (passage toutes les 3 h), qui le corrige et te demande ton accord" else "✗ Réparateur pas encore branché (même page, en dessous)", color = if (rep) com.nuvio.tv.ui.components.Font666.Green else Color(0xFFBDB5AA))
            } } }
            // 02/12 : une réparation qui attend ta réponse
            val prop666 = reparationPending
            if (prop666 != null) {
                item { ReadRow666 { Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text("🔧 Claude a réparé : " + prop666.title, color = com.nuvio.tv.ui.components.Font666.Green, fontWeight = FontWeight.Bold)
                    if (prop666.summary.isNotBlank()) Text(prop666.summary, color = Color(0xFFBDB5AA))
                } } }
                item {
                    ActionRow("✅ Installer cette réparation", "Claude la publie à son prochain passage (d'ici 3 h)", onClick = {
                        scope.launch {
                            val err = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.nuvio.tv.core.tools.Reparation666.answer(context, prop666.id, true) }
                            reparationPending = if (err == null) null else prop666
                            docteurLast = err?.let { "Pas possible : $it" } ?: "Réparation acceptée : la mise à jour arrive"
                        }
                    })
                }
                item {
                    ActionRow("❌ Non merci", "Claude range la réparation, rien ne change", onClick = {
                        scope.launch {
                            val err = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.nuvio.tv.core.tools.Reparation666.answer(context, prop666.id, false) }
                            reparationPending = if (err == null) null else prop666
                            docteurLast = err?.let { "Pas possible : $it" } ?: "Réparation refusée"
                        }
                    })
                }
            }
            item {
                ActionRow(
                    if (docteurBusy) "🩺 Le Docteur examine Frank…" else "🩺 Faire examiner Frank maintenant",
                    docteurLast ?: "Claude lit le Rapport et dit si quelque chose cloche (diagnostic seulement, aucune action)",
                    onClick = {
                        if (!docteurBusy) {
                            docteurBusy = true
                            scope.launch {
                                val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    com.nuvio.tv.core.tools.Docteur666.diagnose(context, "Examen demandé par David (pas de panne précise) : regarde le Rapport et dis si quelque chose cloche.")
                                }
                                docteurLast = when (r) {
                                    is com.nuvio.tv.core.tools.Docteur666.Result.Ok -> r.answer.diagnostic
                                    is com.nuvio.tv.core.tools.Docteur666.Result.Skipped -> "Pas possible : " + r.why
                                }
                                com.nuvio.tv.core.tools.Announce666.log(context, "🩺 Docteur Frank (examen demandé) : " + docteurLast, "Docteur Frank")
                                docteurBusy = false
                            }
                        }
                    }
                )
            }
            // 02/12 : une fausse panne, pour voir le Docteur travailler
            item {
                ActionRow(
                    "🧪 Simuler une panne (exercice)",
                    "Le Docteur reçoit une fausse panne de cavalier et écrit son diagnostic au journal de bord (aucune action)",
                    onClick = {
                        if (!docteurBusy) {
                            docteurBusy = true
                            scope.launch {
                                val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    com.nuvio.tv.core.tools.Docteur666.diagnose(context, com.nuvio.tv.core.tools.Docteur666.EXERCICE)
                                }
                                docteurLast = when (r) {
                                    is com.nuvio.tv.core.tools.Docteur666.Result.Ok -> "Exercice : " + r.answer.diagnostic + " (action proposée : " + r.answer.action + ")"
                                    is com.nuvio.tv.core.tools.Docteur666.Result.Skipped -> "Pas possible : " + r.why
                                }
                                com.nuvio.tv.core.tools.Announce666.log(context, "🩺 Docteur Frank (exercice) : " + docteurLast, "Docteur Frank")
                                docteurBusy = false
                            }
                        }
                    }
                )
            }
            }
            if (chapter == "etat") {
            // ---------- État 666 ----------
            item { Section("État 666", "Tout ce dont FrankenStream a besoin pour trouver tes flux") }
            item {
                ActionRow(
                    title = if (running) "Vérification en cours…" else "Revérifier",
                    subtitle = "Internet, TorBox, Cinemeta (fiches), tes dépôts de plugins",
                    modifier = Modifier.focusRequester(first),
                    onClick = { viewModel.runChecks() }
                )
            }
            checks.forEach { row ->
                item { ReadRow666 { Column {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            when (row.ok) { true -> "●"; false -> "●"; null -> "●" },
                            color = when (row.ok) { true -> Green666; false -> Red666; null -> Orange666 },
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(row.name, modifier = Modifier.padding(start = 12.dp).width(380.dp), color = Color.White)
                        Text(row.detail, color = Color(0xFFC8C3BE))
                    }
                } }}
            }
            // 23/11 : le test sanguin de The Thing (les cavaliers dans leurs boîtes de Petri)
            item { ReadRow666 { Column {
                val dishes = checks.filter { it.name.startsWith("Plugin · ") }
                val testing = checks.any { it.name.startsWith("Plugins · test Matrix") && it.ok == null }
                BloodTest666Row(dishes = dishes, running = testing)
            } }}
            item { ReadRow666 { Column {
                Text(
                    "Chaque plugin est testé ici même, avec tes configs (elles ne quittent pas la Shield). Vérification automatique chaque jour : la cloche sonne si l'un d'eux ne renvoie plus rien.",
                    modifier = Modifier.padding(horizontal = 18.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF8F8A85)
                )
            } }}

            }
            if (chapter == "demarrage") {
            // ---------- 16/11 : Démarrage et réseau ----------
            item { Section("Démarrage et réseau", "Toujours revenir sur FrankenStream, et le journal des coupures des deux Shield") }
            item {
                ActionRow(
                    "Toujours revenir à FrankenStream : " + if (returnOk) "activé" else "à activer",
                    if (returnOk) "L'accueil Nvidia ne reste plus : FrankenStream revient tout seul (Accueil, fin d'Orange TV, démarrage). Deux appuis sur Accueil pour y rester (réglages de la Shield)."
                    else "OK : activation automatique (accepte la demande « Autoriser le débogage » sur la TV). Sinon : Paramètres → Préférences de l'appareil → Accessibilité → FrankenStream · Toujours revenir → Activer",
                    onClick = {
                        if (returnOk) com.nuvio.tv.core.wake.Return666.openSettings(context)
                        else scope.launch {
                            toast(context, "Activation… accepte la demande sur la TV si elle apparaît")
                            val msg = withContext(Dispatchers.IO) { com.nuvio.tv.core.wake.Return666.enableByAdb(context) }
                            returnOk = com.nuvio.tv.core.wake.Return666.enabled(context)
                            if (returnOk) toast(context, "Toujours revenir à FrankenStream : activé ✓")
                            else { toast(context, msg); com.nuvio.tv.core.wake.Return666.openSettings(context) }
                        }
                    }
                )
            }
            item {
                ActionRow(
                    "Ouvrir sur l'entrée du cimetière : " + if (abattoirOpen) "activé" else "coupé",
                    "Au réveil de la Shield et en revenant de l'accueil Nvidia, tu arrives à l'entrée du cimetière (jamais pendant un film). Coupé : tu retrouves l'écran où tu étais.",
                    onClick = {
                        abattoirOpen = !abattoirOpen
                        com.nuvio.tv.core.wake.WakeLaunch666.setAbattoirOnOpen(context, abattoirOpen)
                    }
                )
            }
            item {
                ActionRow(
                    "Anti-pub (DNS AdGuard) : " + if (antiPub666) "activé" else "coupé",
                    "Bloque les pubs de RTL play (celles qui figent) pour toute la Shield. Si une appli refuse de démarrer sans sa pub, coupe-le ici : la Shield reprend le DNS normal.",
                    onClick = {
                        antiPub666 = !antiPub666
                        com.nuvio.tv.core.tools.AntiPub666.set(context, antiPub666)
                        toast(context, if (antiPub666) "Anti-pub activé" else "Anti-pub coupé : DNS normal")
                    }
                )
            }
            item { ReadRow666 { Column {
                Text(
                    "JOURNAL DES COUPURES",
                    modifier = Modifier.padding(start = 18.dp, top = 8.dp),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = com.nuvio.tv.ui.components.Font666.Green
                )
                Text(
                    "30 derniers jours, les deux Shield. Même minute en haut et en bas → la box. Seulement en haut → câble, port ou Shield." +
                        if (netRemote == null) " (l'autre Shield ne répond pas : seulement celle-ci)" else "",
                    modifier = Modifier.padding(horizontal = 18.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFC8C3BE)
                )
            } }}
            run {
                val here = com.nuvio.tv.core.tools.Net666.whereAmI()
                val there = if (here == "Haut") "Bas" else "Haut"
                val rows = netLocal.map { here to it } + netRemote.orEmpty().map { there to it }
                val now = System.currentTimeMillis()
                val shown = rows.sortedByDescending { it.second.start }.take(14)
                if (shown.isEmpty()) item { ReadRow666 { Column {
                    Text(
                        "Aucune coupure notée pour l'instant",
                        modifier = Modifier.padding(horizontal = 18.dp),
                        color = Color(0xFFC8C3BE)
                    )
                } }}
                shown.forEach { (where, e) ->
                    item { ReadRow666 { Column {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "●",
                                color = when (e.kind) {
                                    com.nuvio.tv.core.tools.Net666.Kind.LINK, com.nuvio.tv.core.tools.Net666.Kind.INTERNET -> Red666
                                    com.nuvio.tv.core.tools.Net666.Kind.POWER -> Orange666
                                    com.nuvio.tv.core.tools.Net666.Kind.BOOT -> Green666
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(where, modifier = Modifier.padding(start = 12.dp).width(56.dp), color = Color(0xFFC08BFF), fontWeight = FontWeight.Bold)
                            Text(com.nuvio.tv.core.tools.Net666.line(e, now), color = Color.White)
                        }
                    } }}
                }
            }

            }
            if (chapter == "accueil") {
            // ---------- Accueil 666 ----------
            item { Section("Accueil 666", "Les portes de l'horreur : un sous-genre par tuile, en VF · sauvegarde avant, annulable") }
            item {
                ActionRow(
                    "Réorganiser mon accueil",
                    "1re rangée : En VF cette semaine · Pour toi · Shudder · Prochainement, puis les portes (Horreur, Classiques, Slasher…). Netflix, Prime, HBO, Canal+, Films et Séries partent.",
                    onClick = { viewModel.reorganizeHome() }
                )
            }
            item {
                var auto by remember { mutableStateOf(com.nuvio.tv.ui.screens.home.Door666.autoEnter) }
                ActionRow(
                    "Entrer tout seul par les portes : " + if (auto) "activé" else "coupé",
                    "Reste sur une porte : quand la dalle est levée, tu entres dans le cimetière sans appuyer sur OK",
                    onClick = {
                        auto = !auto
                        com.nuvio.tv.ui.screens.home.Door666.setAutoEnter(context, auto)
                    }
                )
            }
            // 18/11 : son d'ambiance de l'Abattoir (fichier choisi sur la Shield, coupé par défaut)
            item {
                var snd by remember { mutableStateOf(com.nuvio.tv.ui.screens.home.AbattoirSound666.settings(context)) }
                var files by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
                var denied by remember { mutableStateOf(false) }
                var fetchMsg by remember { mutableStateOf<String?>(null) }
                val perm = if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO
                    else android.Manifest.permission.READ_EXTERNAL_STORAGE
                val ask = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
                ) { ok ->
                    denied = !ok
                    files = if (ok) com.nuvio.tv.ui.screens.home.AbattoirSound666.audioFiles(context) else emptyList()
                }
                Column {
                    ActionRow(
                        "Son de l'entrée (Machine Head) : " + com.nuvio.tv.ui.screens.home.AbattoirSound666.modeLabel(snd.mode),
                        "Une fois (~20 s), en arrivant dans le cimetière (au lancement et au réveil) ; jamais pendant un film. OK : marche / arrêt",
                        onClick = {
                            com.nuvio.tv.ui.screens.home.AbattoirSound666.nextMode(context)
                            snd = com.nuvio.tv.ui.screens.home.AbattoirSound666.settings(context)
                        }
                    )
                    ActionRow(
                        "Fichier : " + (snd.name ?: "aucun (choisir)"),
                        "Un fichier audio de la Shield (Download, disque). Il reste sur la Shield.",
                        onClick = {
                            if (files != null) files = null
                            else if (androidx.core.content.ContextCompat.checkSelfPermission(context, perm) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                                files = com.nuvio.tv.ui.screens.home.AbattoirSound666.audioFiles(context)
                            else ask.launch(perm)
                        }
                    )
                    files?.let { list ->
                        if (denied) ActionRow(
                            "Autorisation refusée",
                            "OK : ouvre les réglages de Frank › Autorisations › autoriser les fichiers audio, puis reviens choisir",
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                            .setData(android.net.Uri.fromParts("package", context.packageName, null))
                                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                                files = null
                            }
                        ) else if (list.isEmpty()) Text("Aucun fichier audio trouvé (dossier Download de la Shield, disques branchés)", modifier = Modifier.padding(horizontal = 18.dp), color = Color(0xFFC8C3BE))
                        list.forEach { (uri, name) ->
                            ActionRow("♪ $name", "Choisir ce son", onClick = {
                                com.nuvio.tv.ui.screens.home.AbattoirSound666.setFile(context, uri, name)
                                snd = com.nuvio.tv.ui.screens.home.AbattoirSound666.settings(context)
                                files = null
                            })
                        }
                    }
                    // 18/11 (réparation) : récupérer le son choisi sur l'autre Shield, par le lien entre les Shield
                    ActionRow(
                        "Récupérer le son de l'autre Shield",
                        fetchMsg ?: "Prend le son déjà choisi sur l'autre Shield (rien à envoyer) et le garde ici",
                        onClick = {
                            fetchMsg = "Récupération…"
                            scope.launch {
                                val name = com.nuvio.tv.core.tools.Lien666.fetchAbattoirSound(context)
                                if (name != null) {
                                    val f = java.io.File(java.io.File(context.filesDir, "abattoir666"), name)
                                    com.nuvio.tv.ui.screens.home.AbattoirSound666.setFile(context, android.net.Uri.fromFile(f).toString(), name)
                                    snd = com.nuvio.tv.ui.screens.home.AbattoirSound666.settings(context)
                                    files = null
                                    fetchMsg = "✓ $name récupéré"
                                } else {
                                    fetchMsg = "✗ L'autre Shield ne répond pas, ou aucun son n'y est choisi"
                                }
                            }
                        }
                    )
                    ActionRow(
                        "Volume du son : ${snd.volume} %",
                        "Avec fondu de fin. OK : 10 → 20 → 30 → 40 → 60 %",
                        onClick = {
                            com.nuvio.tv.ui.screens.home.AbattoirSound666.nextVolume(context)
                            snd = com.nuvio.tv.ui.screens.home.AbattoirSound666.settings(context)
                        }
                    )
                }
            }
            item {
                var level by remember { mutableStateOf(com.nuvio.tv.ui.screens.player.Level666.enabled(context)) }
                ActionRow(
                    "Volume constant : " + if (level) "activé" else "coupé",
                    "Tous les liens au même niveau (la barre sur 4 suffit partout). Le son est décodé par la Shield. Prend effet au prochain film.",
                    onClick = {
                        level = !level
                        com.nuvio.tv.ui.screens.player.Level666.setEnabled(context, level)
                    }
                )
            }
            if (canUndoReorg) {
                item { ActionRow("Annuler la réorganisation", "Remet l'accueil exactement comme avant", onClick = { viewModel.undoReorganize() }) }
            }
            reorgReport.forEach { line ->
                item { Text(line, modifier = Modifier.padding(horizontal = 18.dp), color = Color(0xFFC8C3BE)) }
            }
            // 666TVF (09/11) : ce qui a remplacé les listes de Frank dans les tuiles
            item {
                val frankFree = remember { com.nuvio.tv.core.tools.FrankFree666.lastReport(context) }
                var open by remember { mutableStateOf(false) }
                ActionRow(
                    "Tuiles sans Frank : " + if (frankFree.isEmpty()) "rien à remplacer" else "${frankFree.size} liste(s) remplacée(s)",
                    "Listes TMDB (sorties en France) et « En VF cette semaine » / « Pour toi » tenus sur la Shield. " +
                        "Groupes VF appris ici : ${com.nuvio.tv.core.tools.Groups666.knownCount()}",
                    onClick = { open = !open }
                )
                if (open) Column { frankFree.forEach { Text(it, modifier = Modifier.padding(horizontal = 18.dp), color = Color(0xFFC8C3BE)) } }
            }

            }
            if (chapter == "enregistrements") {
            // ---------- Enregistrements (Shield du bas) ----------
            if (com.nuvio.tv.core.tools.Record666.enabledHere()) {
                item { Section("Enregistrements", "Shield du bas · pour regarder sans internet") }
                item {
                    val recPrefs = remember { context.getSharedPreferences("666tv_auto_rec", android.content.Context.MODE_PRIVATE) }
                    var autoRec by remember { mutableStateOf(recPrefs.getBoolean("on", true)) }
                    ActionRow(
                        "Enregistrer tout seul les nouveaux épisodes VF : " + if (autoRec) "activé" else "coupé",
                        "Quand la cloche annonce un épisode en VF, il s'enregistre tout seul (1080p VF qui tient sur la clé). Vu → effacé 3 jours après, sauf « Garder »",
                        onClick = {
                            autoRec = !autoRec
                            recPrefs.edit().putBoolean("on", autoRec).apply()
                        }
                    )
                }
            }

            }
            if (chapter == "bilan") {
            // ---------- Bilan des sources de Comet666 (07/11) ----------
            item { Section("Bilan Comet666 (7 jours)", "D'où viennent tes liens VF : proposés · lancés. Une source à 0 lancé depuis longtemps ne sert à rien") }
            if (sourceStats.isEmpty()) {
                item { ReadRow666 { Column {
                    Text("Pas encore de chiffres : ça se remplit au fil des recherches", modifier = Modifier.padding(horizontal = 18.dp), color = Color(0xFFC8C3BE))
                } }}
            }
            sourceStats.forEach { l ->
                item {
                    ActionRow(
                        l.source + " : " + l.played + (if (l.played > 1) " lancés" else " lancé"),
                        l.shown.toString() + (if (l.shown > 1) " liens VF proposés" else " lien VF proposé"),
                        onClick = {}
                    )
                }
            }

            }
            if (chapter == "journal") {
            // ---------- Dernières annonces ----------
            // 01/12 (David) : le journal de bord du livre, page par page
            val jPages = Necro666.pageCount(annonces.size)
            val jPage = journalPage.coerceIn(0, jPages - 1)
            item { Section("Journal de bord · page ${jPage + 1}/$jPages", "Tout ce qui a fait sonner la cloche, le plus récent en haut (effacé tout seul après 7 jours)") }
            if (annonces.isNotEmpty()) {
                item {
                    ActionRow("Effacer les annonces", "Vide la liste maintenant (" + annonces.size + if (annonces.size > 1) " annonces)" else " annonce)", onClick = {
                        com.nuvio.tv.core.tools.Announce666.clear(context)
                        annonces = emptyList()
                        toast(context, "Annonces effacées")
                    })
                }
            }
            if (annonces.isEmpty()) {
                item { ReadRow666 { Column {
                    Text("Aucune annonce pour l'instant", modifier = Modifier.padding(horizontal = 18.dp), color = Color(0xFFC8C3BE))
                } }}
            }
            // 666TVF (03/11) : chaque annonce se sélectionne à la télécommande ; celle choisie
            // s'ouvre en entier (tous les films trouvés par le guetteur, d'où elle a été vue).
            Necro666.page(annonces, jPage).forEach { a ->
                item { AnnonceRow(a) }
            }
            if (jPages > 1) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (jPage > 0) ActionRow("◀ Page précédente", null, modifier = Modifier.weight(1f), onClick = { journalPage = jPage - 1 })
                        if (jPage < jPages - 1) ActionRow("Page suivante ▶", null, modifier = Modifier.weight(1f), onClick = { journalPage = jPage + 1 })
                    }
                }
            }

            }
            if (chapter == "partout") {
            // ---------- Annonces partout ----------
            item { Section("Annonces partout", "Pour que la bannière apparaisse aussi dans Orange, YouTube…") }
            item {
                ActionRow(
                    "Autoriser l'affichage par-dessus les autres applis",
                    "À faire une seule fois sur chaque Shield · état : " + if (overlayOk) "autorisé ✓" else "pas encore autorisé",
                    onClick = {
                        val pkg = android.net.Uri.parse("package:" + context.packageName)
                        val opened = runCatching {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }.isSuccess || runCatching {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }.isSuccess
                        if (!opened) toast(context, "Réglages Android → Applis → Accès spécial → Afficher par-dessus d'autres applis → FrankenStream")
                    }
                )
            }
            item {
                ActionRow(
                    "Tester la bannière",
                    "La cloche sonne dans 20 s avec une annonce d'essai : tu as le temps d'aller sur Orange",
                    onClick = {
                        com.nuvio.tv.core.tools.Announce666.requestTest()
                        toast(context, "Annonce d'essai dans 20 s")
                    }
                )
            }

            }
            if (chapter == "memoire") {
            // ---------- Mémoire 666 (11/11) ----------
            item {
                Section("Mémoire 666", "Ce que les Shield apprennent (groupes VF, fichiers menteurs, titres VF vérifiés) : partagé entre les deux toutes les 6 h, copié chaque nuit sur la clé d'en bas. Jamais de clé ni de config")
            }
            item {
                var syncText by remember {
                    mutableStateOf(com.nuvio.tv.core.tools.Lien666.lastSync(context).let { (at, t) ->
                        if (at == 0L) "jamais" else SimpleDateFormat("d MMM 'à' HH:mm", Locale.FRANCE).format(Date(at)) + (t?.let { " · $it reçus" } ?: "")
                    })
                }
                val peer = com.nuvio.tv.core.tools.Lien666.peer
                ActionRow(
                    "Échanger avec l'autre Shield maintenant",
                    (if (peer == null) "Autre Shield pas encore trouvée sur le réseau" else "Trouvée : ${peer.name}") + " · dernier échange : $syncText",
                    onClick = {
                        if (busy) return@ActionRow
                        busy = true
                        scope.launch {
                            val m = com.nuvio.tv.core.tools.Lien666.syncNow(context)
                            busy = false
                            if (m == null) toast(context, "L'autre Shield ne répond pas (allumée ? FrankenStream ouvert ?)")
                            else { syncText = "à l'instant · ${m.text} reçus"; toast(context, "Reçu : ${m.text}") }
                        }
                    }
                )
            }
            if (com.nuvio.tv.core.tools.Record666.enabledHere()) {
                item {
                    val copy = remember { com.nuvio.tv.core.tools.Memoire666.usbCopy(context) }
                    ActionRow(
                        "Reprendre la mémoire depuis la clé",
                        if (copy == null) "Pas encore de copie sur la clé (faite chaque nuit)" else
                            "Copie du " + SimpleDateFormat("d MMM 'à' HH:mm", Locale.FRANCE).format(Date(copy.lastModified())) + " · après une réinitialisation de la Shield",
                        onClick = {
                            if (busy) return@ActionRow
                            busy = true
                            scope.launch {
                                val m = withContext(Dispatchers.IO) { com.nuvio.tv.core.tools.Memoire666.restoreFromUsb(context) }
                                busy = false
                                toast(context, m?.let { "Repris : ${it.text}" } ?: "Pas de copie lisible sur la clé")
                            }
                        }
                    )
                }
            }

            }
            if (chapter == "sauvegarde") {
            // ---------- Sauvegarde ----------
            item {
                val date = if (lastBackup == 0L) "jamais" else
                    SimpleDateFormat("d MMM yyyy 'à' HH:mm", Locale.FRANCE).format(Date(lastBackup))
                Section("Sauvegarde", "Réglages, plugins et leurs configs, Mes applis… · dernière : $date · automatique chaque jour")
            }
            item {
                ActionRow("Sauvegarder maintenant", "Dans Téléchargements/${Backup666.FILE_NAME}", onClick = {
                    if (busy) return@ActionRow
                    busy = true
                    scope.launch {
                        val n = withContext(Dispatchers.IO) { runCatching { Backup666.backup(context) }.getOrDefault(-1) }
                        busy = false
                        lastBackup = Backup666.lastBackupAt(context)
                        toast(context, if (n >= 0) "Sauvegarde faite ($n fichiers)" else "La sauvegarde a échoué")
                    }
                })
            }
            item {
                ActionRow("Restaurer la dernière sauvegarde", "FrankenStream redémarre tout seul ensuite", onClick = {
                    if (busy) return@ActionRow
                    busy = true
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching { Backup666.openLatest(context)?.use { Backup666.restore(context, it) } }.getOrNull()
                        }
                        busy = false
                        if (ok != true) toast(context, "Aucune sauvegarde trouvée : utilise « Choisir un fichier »")
                    }
                })
            }
            item {
                ActionRow("Choisir un fichier de sauvegarde…", "Après une réinstallation, ou une sauvegarde venue de l'autre Shield", onClick = {
                    runCatching { pickBackup.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }
                        .onFailure { toast(context, "Pas de sélecteur de fichiers sur cette Shield") }
                })
            }

            }
            if (chapter == "menu") {
            // ---------- Ordre du menu ----------
            item { Section("Ordre du menu", "Appui long sur OK sur un onglet, flèches haut/bas pour le déplacer, OK pour le poser") }
            menuOrder.forEachIndexed { index, route ->
                item(key = "menu_$route") {
                    val moving = movingRoute == route
                    Surface(
                        onClick = { },
                        onLongClick = { movingRoute = route },
                        modifier = Modifier
                            .fillMaxWidth()
                            .onPreviewKeyEvent { ev ->
                                if (!moving) return@onPreviewKeyEvent false
                                if (ev.nativeKeyEvent.action != android.view.KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent true
                                // L'appui long envoie des répétitions de OK : on les ignore,
                                // sinon l'onglet est « posé » aussitôt pris.
                                if (ev.nativeKeyEvent.repeatCount > 0) return@onPreviewKeyEvent true
                                val delta = when (ev.nativeKeyEvent.keyCode) {
                                    android.view.KeyEvent.KEYCODE_DPAD_UP -> -1
                                    android.view.KeyEvent.KEYCODE_DPAD_DOWN -> 1
                                    else -> 0
                                }
                                if (delta != 0) {
                                    val target = (index + delta).coerceIn(0, menuOrder.lastIndex)
                                    if (target != index) {
                                        val list = menuOrder.toMutableList().apply { add(target, removeAt(index)) }
                                        menuOrder = list
                                        com.nuvio.tv.core.tools.MenuOrder666.save(context, list)
                                    }
                                    return@onPreviewKeyEvent true
                                }
                                when (ev.nativeKeyEvent.keyCode) {
                                    android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER,
                                    android.view.KeyEvent.KEYCODE_NUMPAD_ENTER, android.view.KeyEvent.KEYCODE_BACK -> movingRoute = null
                                }
                                true
                            },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color(0x33000000),
                            focusedContainerColor = if (moving) Color(0xFF1F6F2E) else Blood,
                            contentColor = com.nuvio.tv.ui.components.Font666.Green,
                            focusedContentColor = Color.White
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = if (moving) 1.04f else 1.01f)
                    ) {
                        Text(
                            (if (moving) "⇅  " else "${index + 1}.  ") + com.nuvio.tv.core.tools.MenuOrder666.labelOf(route),
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            }
            if (chapter == "cavaliers") {
            // ---------- Ordre des cavaliers ----------
            item { Section("Ordre des cavaliers", "Ordre de la liste des flux, de « Lecture VF » et du lien suivant. Appui long sur OK, flèches haut/bas, OK pour poser") }
            pluginOrder.forEachIndexed { index, name ->
                item(key = "plugin_$name") {
                    val moving = movingPlugin == name
                    Surface(
                        onClick = { },
                        onLongClick = { movingPlugin = name },
                        modifier = Modifier
                            .fillMaxWidth()
                            .onPreviewKeyEvent { ev ->
                                if (!moving) return@onPreviewKeyEvent false
                                if (ev.nativeKeyEvent.action != android.view.KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent true
                                if (ev.nativeKeyEvent.repeatCount > 0) return@onPreviewKeyEvent true
                                val delta = when (ev.nativeKeyEvent.keyCode) {
                                    android.view.KeyEvent.KEYCODE_DPAD_UP -> -1
                                    android.view.KeyEvent.KEYCODE_DPAD_DOWN -> 1
                                    else -> 0
                                }
                                if (delta != 0) {
                                    val target = (index + delta).coerceIn(0, pluginOrder.lastIndex)
                                    if (target != index) {
                                        val list = pluginOrder.toMutableList().apply { add(target, removeAt(index)) }
                                        pluginOrder = list
                                        com.nuvio.tv.core.tools.PluginOrder666.save(context, list)
                                    }
                                    return@onPreviewKeyEvent true
                                }
                                when (ev.nativeKeyEvent.keyCode) {
                                    android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER,
                                    android.view.KeyEvent.KEYCODE_NUMPAD_ENTER, android.view.KeyEvent.KEYCODE_BACK -> movingPlugin = null
                                }
                                true
                            },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color(0x33000000),
                            focusedContainerColor = if (moving) Color(0xFF1F6F2E) else Blood,
                            contentColor = com.nuvio.tv.ui.components.Font666.Green,
                            focusedContentColor = Color.White
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = if (moving) 1.04f else 1.01f)
                    ) {
                        Text(
                            (if (moving) "⇅  " else "${index + 1}.  ") + "🐎 " + com.nuvio.tv.core.tools.PluginOrder666.labelOf(name),
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            }
            if (chapter == "affichage") {
            // ---------- Affichage ----------
            item { Section("Affichage", null) }
            item {
                ActionRow(
                    "Morgue : " + if (morgue) "activée ⚰️" else "coupée",
                    if (morgue) "« Continuer à regarder » derrière la porte de la morgue (on voit la boucherie). Relance FrankenStream après un changement"
                    else "« Continuer à regarder » en rangée de petites affiches",
                    onClick = {
                        morgue = !morgue
                        com.nuvio.tv.ui.screens.home.Morgue666.setEnabled(context, morgue)
                    }
                )
            }
            item {
                val auto = if (Light666.lowEndDevice) "Auto (activé : petite Shield)" else "Auto (désactivé : Shield puissante)"
                val label = when (Light666.mode) {
                    Light666.Mode.AUTO -> auto
                    Light666.Mode.ON -> "Activé"
                    Light666.Mode.OFF -> "Désactivé"
                }
                ActionRow("Mode léger : $label", "Coupe les GIF des tuiles et l'effet poussière pour rester fluide", onClick = {
                    val next = when (Light666.mode) {
                        Light666.Mode.AUTO -> Light666.Mode.ON
                        Light666.Mode.ON -> Light666.Mode.OFF
                        Light666.Mode.OFF -> Light666.Mode.AUTO
                    }
                    Light666.setMode(context, next)
                })
            }
            item {
                ActionRow(
                    "Heure et météo sur l'accueil : " + if (Clock666.enabled) "affichées" else "masquées",
                    "En haut à droite de l'accueil",
                    onClick = { Clock666.setEnabled(context, !Clock666.enabled) }
                )
            }
            item { CityPicker666() }
            item {
                var voice by remember { mutableStateOf(com.nuvio.tv.core.dream.Dream666Data.voiceEnabled(context)) }
                ActionRow(
                    "Voix des spectres (écran de veille) : " + if (voice) "activée" else "coupée",
                    "Une voix d'outre-tombe quand le grand spectre passe (environ une fois par minute) · muette de minuit à 5 h",
                    onClick = {
                        voice = !voice
                        com.nuvio.tv.core.dream.Dream666Data.setVoiceEnabled(context, voice)
                    }
                )
            }
            item {
                ActionRow(
                    "Pierres tombales : " + if (com.nuvio.tv.ui.components.Tomb666.enabled) "activées" else "désactivées",
                    "Affiches dans les tombes, fond cimetière",
                    onClick = {
                        com.nuvio.tv.ui.components.Tomb666.setEnabled(context, !com.nuvio.tv.ui.components.Tomb666.enabled)
                    }
                )
            }
            }
        }
        }
            }
        }
        // ---- la couverture, qui s'ouvre comme un livre ----
        if (coverAngle > -175f) {
            Image(
                painter = androidx.compose.ui.res.painterResource(com.nuvio.tv.R.drawable.necronomicon_666),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    rotationY = coverAngle
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    cameraDistance = 16f * density
                    alpha = if (coverAngle < -90f) 0f else 1f
                }
            )
        }
        if (showRapport) Rapport666Overlay(onClose = { showRapport = false })
    }
}

/** 22/11 : Frank tient la feuille, le QR code est dessus ; l'adresse en clair à côté. Retour = fermer. */
@Composable
private fun Rapport666Overlay(onClose: () -> Unit) {
    val context = LocalContext.current
    androidx.activity.compose.BackHandler { onClose() }
    val url = remember { com.nuvio.tv.core.tools.Rapport666.pageUrl(com.nuvio.tv.core.tools.Lien666.ownIp(context)) }
    val qr = remember(url) { url?.let { runCatching { com.nuvio.tv.core.qr.QrCodeGenerator.generate(it, 600, 1).asImageBitmap() }.getOrNull() } }
    val preview = remember { com.nuvio.tv.core.tools.Rapport666.build(context).lines().take(14).joinToString("\n") }
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { closeFocus.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0xF20E0C0E))) {
        Row(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxHeight().aspectRatio(750f / 1000f)) {
                val w = maxWidth; val h = maxHeight
                Image(
                    painter = androidx.compose.ui.res.painterResource(com.nuvio.tv.R.drawable.frank_rapport_666),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize()
                )
                // le QR code, posé sur la feuille que Frank tient
                // 7/12 : Frank biomécanique de David, la feuille est plus bas et plus grande
                // 8/12 : nouveau Frank tête de mort ; le QR en bas de la feuille, sous les griffes
                val side = w * 0.28f
                if (qr != null) Image(
                    bitmap = qr,
                    contentDescription = "QR code du rapport",
                    modifier = Modifier.offset(w * 0.503f - side / 2, h * 0.853f - side / 2).size(side)
                )
            }
            Column(Modifier.weight(1f).padding(start = 40.dp)) {
                Text("RAPPORT POUR CLAUDE", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, color = Green666)
                Text(
                    "1. Scanne le QR code avec ton téléphone (sur le WiFi de la maison).\n2. Appuie sur « Tout copier ».\n3. Colle le texte dans la conversation avec Claude.",
                    modifier = Modifier.padding(top = 10.dp), color = Color.White, style = MaterialTheme.typography.titleMedium
                )
                Text(
                    url ?: "Pas de réseau : branche la Shield sur la box, puis réessaie.",
                    modifier = Modifier.padding(top = 14.dp), color = if (url != null) com.nuvio.tv.ui.components.Font666.Green else Red666,
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
                )
                Text(
                    "Seulement sur le réseau de la maison. Jamais de clé, de token, de passkey ni de lien de config.",
                    modifier = Modifier.padding(top = 6.dp), color = Color(0xFFC8C3BE), style = MaterialTheme.typography.bodySmall
                )
                Text(
                    preview,
                    modifier = Modifier.padding(top = 16.dp).background(Color(0x55000000), RoundedCornerShape(8.dp)).padding(12.dp),
                    color = Color(0xFFE6E0DA), style = MaterialTheme.typography.bodySmall, maxLines = 14
                )
                ActionRow("Fermer", null, modifier = Modifier.padding(top = 16.dp).width(220.dp).focusRequester(closeFocus), onClick = onClose)
            }
        }
    }
}

private fun toast(context: Context, msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()

@Composable
private fun Section(title: String, subtitle: String?) {
    Column(Modifier.padding(top = 14.dp)) {
        Text(title.uppercase(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Green666)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color(0xFFC8C3BE))
    }
}

@Composable
private fun AnnonceRow(a: com.nuvio.tv.core.tools.Announce666.Entry) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = {},
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color(0x667B3FA0),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = if (focused) 8.dp else 2.dp), verticalAlignment = Alignment.Top) {
            Text(
                SimpleDateFormat("EEE d · HH:mm", Locale.FRANCE).format(Date(a.at)),
                modifier = Modifier.width(150.dp),
                color = if (focused) com.nuvio.tv.ui.components.Font666.Green else Color(0xFFC8C3BE)
            )
            if (focused) {
                Column(Modifier.weight(1f)) {
                    Text(a.text, color = Color.White)
                    Text(a.where, style = MaterialTheme.typography.bodySmall, color = Color(0xFFE6E0DA))
                }
            } else {
                Text(a.text, modifier = Modifier.width(470.dp), color = Color.White, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(a.where, color = Color(0xFFC8C3BE), maxLines = 1)
            }
        }
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0x33000000),
            focusedContainerColor = Blood,
            contentColor = com.nuvio.tv.ui.components.Font666.Green,
            focusedContentColor = Color.White
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f)
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color(0xFFE6E0DA))
        }
    }
}

// ---------- 01/12 (David) : le Necronomicon, un vrai livre ----------
private val PageDark = Color(0xFF15100C)
private val PageEdge = Color(0xFF2B2018)

/** Règles pures (testées) du livre : chapitres, chiffres romains, pages du journal de bord. */
internal object Necro666 {
    data class Chapter(val id: String, val title: String)

    const val PER_PAGE = 8

    fun chapters(recordHere: Boolean): List<Chapter> = listOfNotNull(
        Chapter("journal", "Journal de bord"),
        Chapter("etat", "État 666 · test de MacReady"),
        Chapter("rapport", "Rapport pour Claude"),
        Chapter("docteur", "Docteur Frank"),
        Chapter("demarrage", "Démarrage et réseau"),
        Chapter("accueil", "Accueil 666"),
        if (recordHere) Chapter("enregistrements", "Enregistrements") else null,
        Chapter("bilan", "Bilan Comet666"),
        Chapter("partout", "Annonces partout"),
        Chapter("memoire", "Mémoire 666"),
        Chapter("sauvegarde", "Sauvegarde"),
        Chapter("menu", "Ordre du menu"),
        Chapter("cavaliers", "Ordre des cavaliers"),
        Chapter("affichage", "Affichage")
    )

    fun pageCount(entries: Int): Int = ((entries + PER_PAGE - 1) / PER_PAGE).coerceAtLeast(1)

    fun <T> page(list: List<T>, page: Int): List<T> = list.drop(page * PER_PAGE).take(PER_PAGE)

    fun roman(n: Int): String {
        val v = intArrayOf(10, 9, 5, 4, 1); val r = arrayOf("X", "IX", "V", "IV", "I")
        var x = n; val sb = StringBuilder()
        for (i in v.indices) while (x >= v[i]) { sb.append(r[i]); x -= v[i] }
        return sb.toString()
    }
}

@Composable
private fun TocRow666(title: String, roman: String, selected: Boolean, modifier: Modifier = Modifier, onFocused: () -> Unit) {
    // 8/12 (David) : sommaire biomécanique, comme le menu : plaque de métal, veine verte sur le chapitre choisi
    var focused666 by remember { mutableStateOf(false) }
    val vein666 = com.nuvio.tv.ui.components.rememberVeinClock666(focused666)
    Surface(
        onClick = onFocused,
        modifier = modifier.fillMaxWidth()
            .onFocusChanged { focused666 = it.isFocused; if (it.isFocused) onFocused() }
            .vein666(focused666, selected, vein666),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            contentColor = if (selected) Color.White else com.nuvio.tv.ui.components.Font666.Green,
            focusedContentColor = Color.White
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f)
    ) {
        Box {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(com.nuvio.tv.R.drawable.plaque_menu_666),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            alpha = if (focused666 || selected) 1f else 0.8f,
            modifier = Modifier.matchParentSize()
        )
        Row(Modifier.padding(start = 26.dp, end = 14.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(roman, modifier = Modifier.width(38.dp), color = Color(0xFF9C8B78), style = MaterialTheme.typography.bodySmall)
            // 02/12 (David : titres coupés) : le chapitre choisi fait défiler son titre en entier
            Text(
                title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
                modifier = if (selected) Modifier.basicMarquee666() else Modifier
            )
        }
        }
    }
}


@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.basicMarquee666(): Modifier =
    this.then(Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 600, velocity = 40.dp))

/** 01/12 : une ligne qu'on ne fait que lire, mais qu'on peut atteindre à la télécommande (la page défile jusqu'à elle). */
@Composable
private fun ReadRow666(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        onClick = {},
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color(0x557B3FA0),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) { content() }
}
