package com.nuvio.tv.core.tools

import android.content.Context
import com.nuvio.tv.core.plugin.PluginManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 666TVF : chaque plugin passe le test « Matrix » directement sur la Shield
 * (c'est elle qui a les liens de config, ils n'en sortent jamais).
 * Sert à l'État 666 et à la vérification quotidienne : une config qui répond
 * mais ne renvoie plus rien (Wastream, 26/10) est repérée et signalée.
 */
@Singleton
class PluginHealth666 @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val pluginManager: PluginManager,
    private val localDebridService: com.nuvio.tv.core.debrid.LocalDebridService,
    private val debridSettingsDataStore: com.nuvio.tv.data.local.DebridSettingsDataStore
) {
    data class Result(val id: String, val name: String, val links: Int, val detail: String) {
        val ok: Boolean get() = links > 0
    }

    private val prefs by lazy { context.getSharedPreferences("666tv_plugin_health", Context.MODE_PRIVATE) }

    /** Teste tous les plugins actifs, l'un après l'autre (les plugins ne tournent pas en parallèle). */
    suspend fun checkAll(): List<Result> {
        val scrapers = runCatching { pluginManager.enabledScrapers.first() }.getOrDefault(emptyList())
        val results = scrapers.map { scraper ->
            val test = withTimeoutOrNull(70_000) {
                pluginManager.health666 = true
                try { runCatching { pluginManager.testScraper(scraper.id) }.getOrNull() } finally { pluginManager.health666 = false }
            }
            val streams = test?.getOrNull()?.first.orEmpty()
            val real = streams.filter { !it.url.contains("diagnostic.invalid") }
            // 01/12 : Comet666 dit l'état de chacune de ses sources (C411, YggReborn, compte TorBox, AllDebrid)
            streams.firstOrNull { it.title.startsWith(SOURCES_TAG) }?.let { saveSources(it.title.removePrefix(SOURCES_TAG)) }
            val firstDiag = streams.firstOrNull { it.url.contains("diagnostic.invalid") && !it.title.startsWith(SOURCES_TAG) }
                ?.title?.lineSequence()?.firstOrNull()
            // 666TVF : la liste ne suffit pas — le 1er lien doit aussi s'ouvrir (Frenchio en 403, 26/10).
            val refused = real.firstOrNull { it.url.startsWith("http", ignoreCase = true) }?.let { probe(it.url, it.headers) }
                ?.takeIf { it == -1 || it >= 400 }
            // 666TVF : torrents (Comet666) : il faut qu'au moins un soit en cache chez le débrideur,
            // sinon rien ne se lance (vérifié comme pour le calendrier).
            if (real.isNotEmpty() && real.none { it.url.startsWith("http", ignoreCase = true) }) {
                val hashes = real.mapNotNull { r ->
                    r.infoHash?.lowercase() ?: Regex("btih:([0-9a-fA-F]{40})").find(r.url)?.groupValues?.get(1)?.lowercase()
                }.distinct()
                val cached = cachedCount(hashes)
                if (cached == 0) {
                    return@map Result(scraper.id, scraper.name, 0, "${real.size} torrent(s), aucun en cache chez le débrideur")
                }
                if (cached != null) {
                    return@map Result(scraper.id, scraper.name, cached, "$cached/${hashes.size} en cache pour Matrix")
                }
            }
            if (refused != null) {
                return@map Result(scraper.id, scraper.name, 0,
                    if (refused == -1) "${real.size} lien(s), mais le 1er ne répond pas" else "${real.size} lien(s), mais refusés (HTTP $refused)")
            }
            Result(
                id = scraper.id,
                name = scraper.name,
                links = real.size,
                detail = when {
                    test == null -> "Pas de réponse en 70 s"
                    real.isNotEmpty() -> "${real.size} lien(s) pour Matrix"
                    firstDiag != null -> firstDiag
                    else -> "Aucun lien pour Matrix"
                }
            )
        }
        save(results)
        return results
    }

    /** Nombre de torrents en cache chez le débrideur actif ; null si on ne peut pas vérifier. */
    private suspend fun cachedCount(hashes: List<String>): Int? {
        if (hashes.isEmpty()) return null
        val account = runCatching { debridSettingsDataStore.settings.first().activeResolverCredential }.getOrNull() ?: return null
        return runCatching { localDebridService.checkCached(account, hashes.take(40))?.size }.getOrNull()
    }

    /** Code HTTP de l'ouverture du lien (2 premiers octets seulement), -1 si pas de réponse. */
    private suspend fun probe(url: String, headers: Map<String, String>?): Int = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                instanceFollowRedirects = true
                setRequestProperty("Range", "bytes=0-1")
                headers?.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            try { conn.responseCode } finally { conn.disconnect() }
        }.getOrDefault(-1)
    }

    fun lastRunAt(): Long = prefs.getLong("at", 0L)

    fun lastResults(): List<Result> = runCatching {
        val json = JSONObject(prefs.getString("results", "{}") ?: "{}")
        json.keys().asSequence().map { id ->
            val o = json.getJSONObject(id)
            Result(id, o.optString("name"), o.optInt("links"), o.optString("detail"))
        }.toList()
    }.getOrDefault(emptyList())

    /**
     * Vérification quotidienne : renvoie les plugins tombés à 0 lien qui n'ont pas
     * encore été signalés (une seule alerte par panne ; elle se réarme quand ça remarche).
     */
    suspend fun dailyCheckNewlyBroken(): List<Result> {
        if (System.currentTimeMillis() - lastRunAt() < 24L * 3600 * 1000) return emptyList()
        // 16/11 : Shield sans internet → tous les plugins répondraient « HTTP 0 » : on réessaie plus tard
        if (!kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Net666.internetUp() }) return emptyList()
        val results = checkAll()
        if (results.isEmpty()) return emptyList()
        val alerted = prefs.getStringSet("alerted", emptySet()).orEmpty().toMutableSet()
        val broken = results.filter { !it.ok }
        alerted.retainAll(broken.map { it.id }.toSet())          // réparé → réarmé
        val fresh = broken.filter { it.id !in alerted }
        alerted += fresh.map { it.id }
        prefs.edit().putStringSet("alerted", alerted).apply()
        return fresh + newlyBrokenSources()
    }

    // ---------- 01/12 : le Docteur Frank (diagnostic par Claude + une action sûre) ----------

    /**
     * Après une cloche de panne : diagnostic au Necronomicon, puis au plus une action de la liste sûre
     * (retester dans 10 min, ou pause 24 h d'un cavalier installé). Sans clé : ne fait rien.
     */
    suspend fun docteur(broken: List<Result>) {
        if (broken.isEmpty() || !Docteur666.hasKey(context)) return
        val panne = broken.joinToString("\n") { "- ${it.name} (${it.id}) : ${it.detail}" }
        val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Docteur666.diagnose(context, panne) }
        when (r) {
            is Docteur666.Result.Skipped ->
                Announce666.log(context, "🩺 Docteur Frank n'a pas pu examiner la panne : ${r.why}", "Docteur Frank")
            is Docteur666.Result.Ok -> {
                val a = r.answer
                Announce666.log(context, "🩺 Docteur Frank : ${a.diagnostic}", "Docteur Frank")
                if (a.bug) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Reparation666.wake(context, panne, a.diagnostic) }
                when (a.action) {
                    "retester" -> {
                        Announce666.log(context, "🩺 Docteur Frank : je reteste les cavaliers dans 10 minutes", "Docteur Frank")
                        kotlinx.coroutines.delay(10 * 60_000L)
                        val still = runCatching { checkAll() }.getOrDefault(emptyList()).filter { res -> broken.any { it.id == res.id } && res.links == 0 }
                        Announce666.log(context, if (still.isEmpty()) "🩺 Docteur Frank : c'est reparti tout seul ✅" else
                            "🩺 Docteur Frank : toujours en panne après le nouveau test (${still.joinToString { it.name }})", "Docteur Frank")
                    }
                    "pause" -> {
                        val installed = runCatching { pluginManager.scrapers.first() }.getOrDefault(emptyList())
                        val target = installed.firstOrNull { it.id == a.target || it.id.endsWith(a.target ?: "\u0000") || it.name.equals(a.target, true) }
                        if (target != null && target.enabled) {
                            pluginManager.toggleScraper(target.id, false)
                            Docteur666.notePause(context, target.id)
                            Announce666.log(context, "🩺 Docteur Frank : ${target.name} mis en pause 24 h (il revient tout seul)", "Docteur Frank")
                        }
                    }
                }
            }
        }
    }

    /** Remet en marche les cavaliers dont la pause de 24 h est finie. */
    suspend fun resumeDocteurPauses() {
        val due = Docteur666.duePauses(context)
        if (due.isEmpty()) return
        val installed = runCatching { pluginManager.scrapers.first() }.getOrDefault(emptyList())
        due.forEach { id ->
            installed.firstOrNull { it.id == id }?.let { sc ->
                pluginManager.toggleScraper(sc.id, true)
                Announce666.log(context, "🩺 Docteur Frank : ${sc.name} remis en marche après sa pause", "Docteur Frank")
            }
        }
    }

    // ---------- 01/12 : les sources de Comet666, une par une ----------

    /** État du dernier test de chaque source de Comet666 + jours de panne d'affilée. */
    data class Source(val name: String, val status: String, val badDays: Int)

    private fun saveSources(json: String) {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return
        val today = java.time.LocalDate.now().toString()
        val e = prefs.edit()
        val names = mutableListOf<String>()
        o.keys().forEach { name ->
            names += name
            val status = o.optString(name)
            val bad = isBadSource(status)
            val lastDay = prefs.getString("src_day_$name", null)
            val prevBad = prefs.getInt("src_bad_$name", 0)
            val days = when {
                !bad -> 0
                lastDay == today -> prevBad.coerceAtLeast(1)   // 2e test le même jour : même journée
                else -> prevBad + 1
            }
            e.putString("src_$name", status).putInt("src_bad_$name", days).putString("src_day_$name", today)
        }
        e.putString("src_names", names.joinToString(",")).putLong("src_at", System.currentTimeMillis()).apply()
    }

    fun sources(): List<Source> = prefs.getString("src_names", "").orEmpty().split(',').filter { it.isNotBlank() }.map {
        Source(it, prefs.getString("src_$it", "").orEmpty(), prefs.getInt("src_bad_$it", 0))
    }

    fun sourcesAt(): Long = prefs.getLong("src_at", 0L)

    /** Sources en panne / vides 2 jours d'affilée, pas encore signalées (l'alerte se réarme quand ça remarche). */
    private fun newlyBrokenSources(): List<Result> {
        val list = sources()
        val alerted = prefs.getStringSet("src_alerted", emptySet()).orEmpty().toMutableSet()
        val broken = list.filter { shouldAlertSource(it.badDays) }
        alerted.retainAll(broken.map { it.name }.toSet())
        val fresh = broken.filter { it.name !in alerted }
        alerted += fresh.map { it.name }
        prefs.edit().putStringSet("src_alerted", alerted).apply()
        return fresh.map { Result("comet666-source:${it.name}", "Comet666 · ${it.name}", 0, sourceAlertText(it)) }
    }

    companion object {
        const val SOURCES_TAG = "santé666:"

        /** Règle pure (testée) : « panne (…) » ou « vide » = mauvais ; « ok N », « sans clé », « pas interrogé » = non. */
        fun isBadSource(status: String): Boolean = status.startsWith("panne") || status == "vide"

        /** Règle pure (testée) : on sonne au 2e jour d'affilée. */
        fun shouldAlertSource(badDays: Int): Boolean = badDays >= 2

        /** Ligne de la cloche / du Rapport (testée). */
        fun sourceAlertText(s: Source): String = when {
            s.status.startsWith("panne") -> "${s.name} en panne depuis ${s.badDays} jours " + s.status.removePrefix("panne").trim() + " : dis-le à Claude"
            else -> "${s.name} ne donne plus rien depuis ${s.badDays} jours : dis-le à Claude"
        }.replace("  ", " ")
    }

    private fun save(results: List<Result>) {
        val json = JSONObject()
        results.forEach { r ->
            json.put(r.id, JSONObject().put("name", r.name).put("links", r.links).put("detail", r.detail))
        }
        prefs.edit().putString("results", json.toString()).putLong("at", System.currentTimeMillis()).apply()
    }
}
