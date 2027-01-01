package com.nuvio.tv.core.tools

import android.content.Context
import android.util.Log
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.domain.model.MetaPreview
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.text.Normalizer
import java.time.LocalDate

/**
 * 666TVF (09/11) : le cerveau VF de Frank, sur la Shield (Frank a été mis en pause par Hugging Face).
 * Mêmes règles que Frank, dans le même ordre :
 *  1. pas encore sorti → pas de VF ;
 *  2. en abonnement / gratuit sur une grande plateforme FR ou BE qui double (Netflix, Prime, Disney+,
 *     Canal+, Max, Apple TV, Paramount+, TF1, M6, France TV, Arte, Auvio…) → VF ; les chaînes de
 *     niche (Shadowz, Insomnia…, souvent VOSTFR) ne comptent pas, la location / l'achat non plus ;
 *  3. sinon les nouveautés VF des trackers (18/12, à la place de French-Stream, retiré) ;
 *  4. une piste française entendue à la lecture, ou une VF trouvée par le guetteur → VF.
 * Les listes « VF » n'affichent que ce qui est confirmé. Verdicts gardés sur la Shield.
 */
object VfCheck666 {
    /**
     * 11/11 : TOUTES les listes TMDB des tuiles passent au tri VF (Shudder mettait *Cycle*, en CAM et
     * sans VF). Seules les listes « à venir » (sorties après aujourd'hui) y échappent : rien n'y est
     * encore sorti, elles seraient vides.
     */
    fun filtersList(f: com.nuvio.tv.domain.model.TmdbCollectionFilters, today: String): Boolean {
        val gte = f.releaseDateGte?.takeIf { it.length >= 10 }?.take(10) ?: return true
        return gte <= today
    }

    private const val TAG = "VfCheck666"
    private const val PREFS = "666tv_vfcheck"
    enum class Tag { DUB, DUB_SUB, SUB, NONE }
    fun isVf(t: Tag?) = t == Tag.DUB || t == Tag.DUB_SUB

    @Volatile private var ctx: Context? = null
    fun init(context: Context) { if (ctx == null) { ctx = context.applicationContext; runCatching { migrate2211() } } }
    private fun prefs() = ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<Tag?>>()
    private val gate = Semaphore(4)

    // ---------- règles pures (testées) ----------

    private val DUBBING_PROVIDERS = Regex("""netflix|prime video|disney|canal|apple tv|^max\b|hbo|paramount|tf1|^m6|france ?tv|france\.tv|arte|auvio|rtbf|vtm|streamz|salto""", RegexOption.IGNORE_CASE)
    private val NICHE_CHANNEL = Regex("""channel|chaine|chaîne""", RegexOption.IGNORE_CASE)
    val CAM_RELEASE = Regex("""\b(?:HD[ ._-]?)?CAM(?:[ ._-]?RIP)?\b|\b(?:HD[ ._-]?)?TS\b|\bTELE[ ._-]?SYNC\b|\b(?:HD[ ._-]?)?TC\b|\bTELE[ ._-]?CINE\b|\bMD\b|\bMICRO[ ._-]?DUBBED\b|""" + TitreCam666.RARES, RegexOption.IGNORE_CASE)

    /** Plateforme FR/BE qui double (abonnement, gratuit, pub) : la règle 2 de Frank. */
    fun onDubbingPlatform(providersResults: JSONObject?): Boolean {
        if (providersResults == null) return false
        for (region in listOf("FR", "BE")) {
            val r = providersResults.optJSONObject(region) ?: continue
            for (kind in listOf("flatrate", "free", "ads")) {
                val arr = r.optJSONArray(kind) ?: continue
                for (i in 0 until arr.length()) {
                    val name = arr.optJSONObject(i)?.optString("provider_name").orEmpty()
                    if (DUBBING_PROVIDERS.containsMatchIn(name) && !NICHE_CHANNEL.containsMatchIn(name)) return true
                }
            }
        }
        return false
    }

    fun languageTag(text: String): Tag {
        val t = text.uppercase()
        val dub = Regex("""\bVF\b|\bFRENCH\b|\bTRUEFRENCH\b|\bDUB\b""").containsMatchIn(t)
        val sub = Regex("""\bVOSTFR\b|\bSUB\b""").containsMatchIn(t)
        return when { dub && sub -> Tag.DUB_SUB; dub -> Tag.DUB; sub -> Tag.SUB; else -> Tag.NONE }
    }

    fun norm(s: String?): String = Normalizer.normalize(s.orEmpty(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase().replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()
    fun canon(s: String?) = norm(s).split(' ').filter { it.isNotBlank() && it != "1" }.joinToString(" ")

    /** Fusion des étiquettes de plusieurs fiches du même titre (comme Frank). */
    fun merge(tags: List<Tag>): Tag {
        val dub = tags.any { it == Tag.DUB || it == Tag.DUB_SUB }
        val sub = tags.any { it == Tag.SUB || it == Tag.DUB_SUB }
        return when { dub && sub -> Tag.DUB_SUB; dub -> Tag.DUB; sub -> Tag.SUB; else -> Tag.NONE }
    }

    // ---------- cache ----------

    private fun key(id: String) = id.lowercase()

    fun known(id: String): Tag? {
        val raw = prefs()?.getString(key(id), null) ?: return null
        val tag = runCatching { Tag.valueOf(raw.substringBefore('|')) }.getOrNull() ?: return null
        val at = raw.substringAfter('|', "0").toLongOrNull() ?: 0L
        // une VF ne disparaît pas ; « pas de VF » est revérifié (3 jours si récent, sinon 30)
        if (!isVf(tag)) {
            val ttl = if (raw.contains("|r")) 3L else 30L
            if (System.currentTimeMillis() - at > ttl * 24 * 3600 * 1000) return null
        }
        return tag
    }

    private fun store(ids: List<String>, tag: Tag, recent: Boolean, platformOnly: Boolean = false) {
        val p = prefs() ?: return
        val v = "${tag.name}|${System.currentTimeMillis()}" + (if (recent) "|r" else "") + (if (platformOnly) "|p" else "")
        p.edit().apply { ids.filter { it.isNotBlank() }.forEach {
            putString(key(it), v)
            if (isVf(tag)) { remove("doute:" + key(it)); remove("retire:" + key(it)); remove("apres:" + key(it)) }   // 01/01/2027 : preuve neuve
        } }.apply()
    }

    /** Identifiant IMDb connu d'un titre (tmdb:N → tt…), pour les affiches et le badge VF. */
    fun imdbFor(id: String?): String? = when {
        id == null -> null
        id.startsWith("tt") -> id.substringBefore(':')
        id.startsWith("tmdb:") -> prefs()?.getString("imdb:$id", null)
        else -> null
    }

    /** Vrai si ce titre est confirmé en VF (badge « VF » sur l'affiche). Lecture du cache seulement. */
    fun isKnownVf(id: String?, imdbId: String? = null): Boolean =
        listOfNotNull(imdbId, id?.substringBefore(":")?.takeIf { it.startsWith("tt") }, id?.takeIf { it.startsWith("tmdb:") })
            .any { runCatching { isVf(known(it)) }.getOrDefault(false) }

    // ---------- dernier recours : les cavaliers ----------

    private fun enqueueStreamCheck(imdb: String, type: String) {
        val p = prefs() ?: return
        synchronized(this) {
            val q = p.getStringSet("stream_queue", emptySet()).orEmpty()
            if (q.size < 300) p.edit().putStringSet("stream_queue", q + "$imdb|$type").apply()
        }
    }

    /** Titres à faire vérifier par les cavaliers (imdb, type), au plus [max]. Après une panne, pas avant l'heure du nouvel essai. */
    fun pendingStreamChecks(max: Int, now: Long = System.currentTimeMillis()): List<Pair<String, String>> {
        val p = prefs() ?: return emptyList()
        return p.getStringSet("stream_queue", emptySet()).orEmpty()
            .filter { (p.getString("panne:$it", null)?.substringAfter('|')?.toLongOrNull() ?: 0L) <= now }.take(max)
            .map { it.substringBefore('|') to it.substringAfter('|', "movie") }
    }

    /**
     * 01/01 (lot 2, problème 6) : le cavalier était en panne → le verdict ne bouge pas, le titre reste à vérifier :
     * dans 30 min, 1 h, 2 h, puis toutes les 12 h.
     */
    fun streamPostponed(imdb: String, type: String, now: Long = System.currentTimeMillis()) {
        val p = prefs() ?: return
        val k = "panne:$imdb|$type"
        val tries = p.getString(k, null)?.substringBefore('|')?.toIntOrNull() ?: 0
        p.edit().putString(k, "${tries + 1}|${now + (Reponse666.retryDelay(tries) ?: (12L * 3600 * 1000))}").apply()
    }

    fun streamChecked(imdb: String, type: String) {
        val p = prefs() ?: return
        synchronized(this) {
            p.edit().putStringSet("stream_queue", p.getStringSet("stream_queue", emptySet()).orEmpty() - "$imdb|$type").remove("panne:$imdb|$type").apply()
        }
    }

    /** Preuve directe (piste française entendue, guetteur, cloche) : VF pour de bon. */
    /** 666TVF (13/11) : oublie le verdict (faux cri retiré) : le titre sera revérifié normalement. */
    fun forget(id: String?) {
        val i = id?.substringBefore(':')?.takeIf { it.startsWith("tt") } ?: return
        prefs()?.edit()?.remove(key(i))?.apply()
    }

    /** Règle pure (testée) : un verdict « plateforme » est à confirmer si le titre est sorti il y a moins de 180 jours. */
    fun platformProvisional(date: String, today: LocalDate): Boolean =
        runCatching { !LocalDate.parse(date.take(10)).isBefore(today.minusDays(180)) }.getOrDefault(false)

    /** Règle pure (testée) : ce verdict en cache est une VF « plateforme » pas encore confirmée par les liens. */
    fun isProvisional(raw: String?): Boolean = raw != null && raw.startsWith("DUB|") && raw.contains("|p")

    /** 22/11 : le 1er cavalier n'a trouvé aucune release VF : une VF « plateforme » à confirmer est retirée. */
    fun refute(id: String?) {
        val i = id?.substringBefore(':')?.takeIf { it.startsWith("tt") } ?: return
        val raw = prefs()?.getString(key(i), null)
        if (!isProvisional(raw)) return
        val tmdbKeys = prefs()?.all?.filter { (k, v) -> k.startsWith("imdb:tmdb:") && v == i }?.keys?.map { it.removePrefix("imdb:") }.orEmpty()
        store(listOf(i) + tmdbKeys, Tag.NONE, true)
    }

    /**
     * 22/11 : une fois, on oublie les VF récentes venues des plateformes (elles n'avaient pas encore la
     * marque « à confirmer ») : elles sont revérifiées avec la nouvelle règle. Les VF confirmées par une
     * piste française entendue ou par les liens (confirm) ne sont pas touchées.
     */
    fun migrate2211() {
        val p = prefs() ?: return
        if (p.getBoolean("mig_2211", false)) return
        val e = p.edit()
        p.all.forEach { (k, v) -> if (v is String && v.startsWith("DUB|") && v.endsWith("|r")) e.remove(k) }
        e.putBoolean("mig_2211", true).apply()
    }

    fun confirm(id: String?, heard: Boolean = false) {
        val i = id?.substringBefore(':')?.takeIf { it.startsWith("tt") } ?: return
        val p = prefs() ?: return
        if (!heard && Perime666.heard(p.getString(key(i), null))) return   // déjà entendue : rien de plus fort
        store(listOf(i), Tag.DUB, false)
        if (heard) p.edit().putString(key(i), "${Tag.DUB.name}|${System.currentTimeMillis()}${Perime666.HEARD}").apply()
    }

    // ---------- VF périmées (01/01/2027, lot 3, problème 17 : règles dans Perime666) ----------

    private fun tmdbKeys(imdb: String): List<String> =
        prefs()?.all?.filter { (k, v) -> k.startsWith("imdb:tmdb:") && v == imdb }?.keys?.map { it.removePrefix("imdb:") }.orEmpty()

    fun doubtAt(imdb: String): Long? = prefs()?.getLong("doute:" + key(imdb), 0L)?.takeIf { it > 0 }

    /** Les titres à revérifier : d'abord ceux qui ont déjà une vérification sans VF, puis les plus anciens. */
    fun stale(max: Int, now: Long = System.currentTimeMillis()): List<String> {
        val p = prefs() ?: return emptyList()
        return p.all.filter { (k, v) -> k.startsWith("tt") && v is String && p.getLong("apres:$k", 0L) <= now && Perime666.due(v, doubtAt(k), now) }
            .keys.sortedWith(compareBy({ if (doubtAt(it) != null) 0 else 1 }, { Perime666.date(p.getString(it, null)) })).take(max)
    }

    /** Applique le résultat d'une vérification. Renvoie ce qui a été décidé. */
    fun rechecked(imdb: String, verdict: Perime666.Verdict, now: Long = System.currentTimeMillis()): Perime666.Suite {
        val p = prefs() ?: return Perime666.Suite.ATTENDRE
        val k = key(imdb)
        val s = Perime666.suite(verdict, doubtAt(k), now)
        when (s) {
            Perime666.Suite.GARDER -> confirm(imdb)
            Perime666.Suite.DOUTE -> p.edit().putLong("doute:$k", now).remove("apres:$k").apply()
            Perime666.Suite.ATTENDRE -> p.edit().putLong("apres:$k", now + if (verdict == Perime666.Verdict.DOUTEUX) Perime666.GAP_MS else Perime666.RETRY_MS).apply()
            Perime666.Suite.RETIRER -> retire(imdb, now)
        }
        return s
    }

    private fun retire(imdb: String, at: Long) {
        val ids = (listOf(imdb) + tmdbKeys(imdb)).filter { !Perime666.heard(prefs()?.getString(key(it), null)) }
        store(ids, Tag.NONE, true)
        prefs()?.edit()?.apply { ids.forEach { putLong("retire:" + key(it), at); remove("doute:" + key(it)); remove("apres:" + key(it)) } }?.apply()
    }

    /** Pour les essais sur simulateur seulement (toujours null dans l'appli). */
    internal var essaiFiche: Fiche? = null
    data class Fiche(val series: Boolean, val platform: Boolean, val lastSeason: Int?, val lastEpisode: Int?)

    /** La fiche TMDB d'un titre à revérifier. Null = TMDB ne répond pas (rien n'est conclu). */
    suspend fun fiche(imdb: String): Fiche? {
        essaiFiche?.let { return it }
        val f = tmdb("/find/$imdb?external_source=imdb_id") ?: return null
        val movie = f.optJSONArray("movie_results")?.optJSONObject(0)?.optInt("id") ?: 0
        val tv = f.optJSONArray("tv_results")?.optJSONObject(0)?.optInt("id") ?: 0
        if (movie <= 0 && tv <= 0) return null
        val series = movie <= 0
        val d = tmdb(if (series) "/tv/$tv?append_to_response=watch/providers" else "/movie/$movie?append_to_response=watch/providers") ?: return null
        val last = d.optJSONObject("last_episode_to_air")
        return Fiche(series,
            onDubbingPlatform(d.optJSONObject("watch/providers")?.optJSONObject("results")) &&
                !platformProvisional(d.optString(if (series) "first_air_date" else "release_date"), LocalDate.now()),
            last?.optInt("season_number")?.takeIf { it > 0 }, last?.optInt("episode_number")?.takeIf { it > 0 })
    }

    // ---------- vérification ----------

    private suspend fun tmdb(path: String): JSONObject? {
        val key = BuildConfig.TMDB_API_KEY.takeIf { it.isNotBlank() } ?: return null
        val sep = if ('?' in path) '&' else '?'
        val raw = Http666.get("https://api.themoviedb.org/3$path${sep}api_key=$key", 15_000) ?: return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    /** Verdict (en cache, sinon vérifié maintenant). Null = pas de réponse (on réessaiera). */
    suspend fun check(id: String, type: String): Tag? {
        known(id)?.let { return it }
        val d = running.computeIfAbsent(key(id)) {
            scope.async { gate.withPermit { runCatching { detect(id, type) }.onFailure { Log.w(TAG, "vérif : ${it.message}") }.getOrNull() } }
        }
        return try { d.await() } finally { running.remove(key(id)) }
    }

    private suspend fun detect(id: String, type: String): Tag? {
        val series = type == "series" || type == "tv"
        val kind = if (series) "tv" else "movie"
        val tmdbId: String = when {
            id.startsWith("tmdb:") -> id.removePrefix("tmdb:")
            id.startsWith("tt") -> {
                val f = tmdb("/find/${id.substringBefore(':')}?external_source=imdb_id") ?: return null
                (f.optJSONArray(if (series) "tv_results" else "movie_results")?.optJSONObject(0)?.optInt("id") ?: 0)
                    .takeIf { it > 0 }?.toString() ?: run { store(listOf(id), Tag.NONE, false); return Tag.NONE }
            }
            else -> return null
        }
        val d = tmdb("/$kind/$tmdbId?language=fr-FR&append_to_response=external_ids,watch/providers") ?: return null
        var imdb = d.optJSONObject("external_ids")?.optString("imdb_id").orEmpty().ifBlank { d.optString("imdb_id") }
        // 20/12 (Soy ouvrait « Bloodline » de 2018) : fiche TMDB d'un film récent reliée au mauvais IMDb → refusée
        if (!series && id.startsWith("tmdb:") && imdb.startsWith("tt") && !imdbYearOk(imdb, d.optString("release_date").take(4).toIntOrNull())) imdb = ""
        val ids = listOf(id, "tmdb:$tmdbId", imdb).filter { it.isNotBlank() }.distinct()
        if (imdb.startsWith("tt")) prefs()?.edit()?.putString("imdb:tmdb:$tmdbId", imdb)?.apply()
        val date = d.optString(if (series) "first_air_date" else "release_date")
        val year = date.take(4).toIntOrNull()
        val recent = year != null && year >= Anciennete666.MIN_YEAR
        // 1. pas encore sorti
        if (date.isBlank() || date > LocalDate.now().plusDays(1).toString()) { store(ids, Tag.NONE, true); return Tag.NONE }
        // 2. grande plateforme qui double
        // 22/11 (Psycho Killer, Disney+) : un film tout juste arrivé sur une plateforme n'a pas forcément
        // de VF (ou pas encore de lien VF) → verdict « à confirmer » : le 1er cavalier vérifie, et s'il ne
        // trouve aucune release VF, le titre sort des listes (revérifié dans 3 jours).
        if (onDubbingPlatform(d.optJSONObject("watch/providers")?.optJSONObject("results"))) {
            val provisional = platformProvisional(date, LocalDate.now())
            store(ids, Tag.DUB, recent, platformOnly = provisional)
            if (provisional && imdb.startsWith("tt")) enqueueStreamCheck(imdb, if (series) "series" else "movie")
            return Tag.DUB
        }
        // 3. 18/12 : les nouveautés VF des trackers (YggReborn, C411), à la place de French-Stream (retiré)
        val titles = listOf(d.optString("title").ifBlank { d.optString("name") }, d.optString("original_title").ifBlank { d.optString("original_name") })
            .filter { it.isNotBlank() }.distinctBy { canon(it) }
        val tag = if (!series && titles.any { TrackerNews666.hasVf(canon(it), year, titles) }) Tag.DUB else Tag.NONE
        store(ids, tag, recent)
        // 4. dernier recours de Frank : tes sources de liens, en douce (le 1er cavalier, quand tu ne regardes rien)
        if (!isVf(tag) && imdb.startsWith("tt")) enqueueStreamCheck(imdb, if (series) "series" else "movie")
        return tag
    }

    // ---------- Mémoire partagée (11/11) ----------

    /** Les titres confirmés en VF (et les correspondances TMDB → IMDb), pour l'autre Shield / la clé. */
    fun exportVf(): JSONObject {
        val out = JSONObject()
        prefs()?.all.orEmpty().forEach { (k, v) ->
            val sv = v as? String ?: return@forEach
            if ((k.startsWith("tt") || k.startsWith("tmdb:")) && sv.startsWith("DUB")) out.put(k, sv)
            else if (k.startsWith("imdb:tmdb:")) out.put(k, sv)
        }
        // 01/01/2027 : les retraits voyagent aussi, datés (une ancienne version les ignore)
        prefs()?.all.orEmpty().forEach { (k, v) -> if (k.startsWith("retire:") && v is Long) out.put(k, v.toString()) }
        return out
    }

    /** Fusionne : une VF confirmée ailleurs l'est ici aussi. Renvoie le nombre de nouveaux titres VF. */
    fun importVf(json: JSONObject): Int {
        val p = prefs() ?: return 0
        var n = 0
        val e = p.edit()
        json.keys().forEach { k ->
            val v = json.optString(k)
            if (k.startsWith("imdb:tmdb:")) { if (!p.contains(k)) e.putString(k, v) }
            else if (k.startsWith("retire:")) {
                val id = k.removePrefix("retire:"); val at = v.toLongOrNull() ?: return@forEach
                if (Perime666.acceptsRetire(p.getString(id, null), at)) {
                    e.putString(id, "${Tag.NONE.name}|$at|r").putLong(k, at).remove("doute:$id").remove("apres:$id")
                }
            }
            else if (v.startsWith("DUB")) {
                // 01/01/2027 : la dernière information gagne (avant : une VF retirée ici revenait de l'autre Shield)
                val here = p.getString(k, null)
                val keep = Perime666.mergeVf(here, p.getLong("retire:$k", 0L).takeIf { it > 0 }, v)
                // retirée là-bas après cette preuve (même envoi) : on ne la reprend pas
                val gone = json.optString("retire:$k").toLongOrNull()
                if (keep != null && keep != here && !(gone != null && Perime666.acceptsRetire(keep, gone))) {
                    e.putString(k, keep).remove("doute:$k").remove("retire:$k").remove("apres:$k")
                    if (!Perime666.isDub(here)) n++
                }
            }
        }
        e.apply()
        return n
    }

    /**
     * Règle pure (testée) : le bon titre TMDB pour un nom vu dans les nouveautés des trackers (titre exact, français ou
     * original). Films : sortis depuis [minYear] (des nouveautés, pas un vieux film du même nom).
     */
    /**
     * 20/12 (Soy → Bloodline 2018) : l'IMDb relié à une fiche TMDB, vérifié une fois (année de Cinemeta à ±1 an
     * de celle de TMDB). Faux → null, et retenu (« imdbok:tmdb:N »), même pour une fiche déjà connue avant.
     */
    suspend fun imdbForChecked(tmdbKey: String, tmdbYear: Int?): String? {
        val imdb = imdbFor(tmdbKey) ?: return null
        return imdb.takeIf { imdbYearOk(it, tmdbYear) }
    }

    /** Vrai si l'IMDb est bien de l'année attendue (±1 an, Cinemeta), retenu par IMDb ; inconnu → vrai. */
    suspend fun imdbYearOk(imdb: String, tmdbYear: Int?): Boolean {
        val p = prefs() ?: return true
        when (p.getString("imdbok:$imdb", null)) { "1" -> return true; "0" -> return false }
        if (tmdbYear == null) return true
        val metaYear = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                Http666.get("https://v3-cinemeta.strem.io/meta/movie/$imdb.json", 10_000)?.let { raw ->
                    org.json.JSONObject(raw).optJSONObject("meta")?.let { m -> (m.optString("releaseInfo").ifBlank { m.optString("year") }).take(4).toIntOrNull() }
                }
            }.getOrNull()
        } ?: return true
        val ok = !imdbYearClash(tmdbYear, metaYear)
        p.edit().putString("imdbok:$imdb", if (ok) "1" else "0").apply()
        if (!ok) Log.w(TAG, "$imdb ($metaYear) ne correspond pas à la fiche TMDB ($tmdbYear) : refusé")
        return ok
    }

    /** IMDb refusé (autre film que la fiche TMDB) : à retirer aussi des listes gardées 30 jours. */
    fun imdbRefused(imdb: String): Boolean = prefs()?.getString("imdbok:$imdb", null) == "0"

    /** Règle pure (testée) — 20/12 : les deux fiches d'un même film ne peuvent pas avoir plus d'un an d'écart. */
    fun imdbYearClash(tmdbYear: Int?, imdbYear: Int?): Boolean =
        tmdbYear != null && imdbYear != null && kotlin.math.abs(tmdbYear - imdbYear) > 1

    fun pickTmdb(results: org.json.JSONArray?, title: String, series: Boolean, minYear: Int, today: String): Int? {
        if (results == null) return null
        val want = canon(title)
        var best: Pair<Int, String>? = null
        for (i in 0 until results.length()) {
            val o = results.optJSONObject(i) ?: continue
            val names = listOf("title", "name", "original_title", "original_name").map { canon(o.optString(it)) }
            if (want !in names) continue
            val date = o.optString(if (series) "first_air_date" else "release_date")
            if (date.isBlank() || date > today) continue
            if (!series && (date.take(4).toIntOrNull() ?: 0) < minYear) continue
            if (best == null || date > best.second) best = o.optInt("id") to date
        }
        return best?.first?.takeIf { it > 0 }
    }

    /**
     * La ligne « Moteur VF » d'Outils 666. 18/12 : French-Stream retiré (David) ; les nouveautés VF viennent
     * des trackers (TrackerNews666, lues par le guetteur des sorties). (texte, état : vrai = ok, null = à surveiller)
     */
    suspend fun engineStatus(): Pair<String, Boolean?> {
        val all = prefs()?.all.orEmpty()
        val vf = all.count { (k, v) -> (k.startsWith("tt") || k.startsWith("tmdb:")) && (v as? String)?.startsWith("DUB") == true }
        val queue = prefs()?.getStringSet("stream_queue", emptySet()).orEmpty().size
        val known = "$vf titres VF connus · $queue en attente des cavaliers"
        val news = TrackerNews666.status()
        return "$news · $known" to (if (TrackerNews666.fresh()) true else null)
    }

    /**
     * Les titres d'une liste confirmés en VF. Attend au plus [budgetMs] les vérifications des titres
     * pas encore connus ; celles qui ne finissent pas à temps continuent en douce (prêtes la fois suivante).
     */
    suspend fun keepVf(items: List<MetaPreview>, budgetMs: Long = 12_000): List<MetaPreview> {
        if (items.isEmpty()) return items
        val verdicts = withTimeoutOrNull(budgetMs) {
            items.map { m -> scope.async { m.id to check(m.imdbId?.takeIf { it.startsWith("tt") } ?: m.id, m.rawType) } }.awaitAll().toMap()
        } ?: items.associate { m -> m.id to (known(m.imdbId ?: m.id) ?: known(m.id)) }
        // (les vérifications pas finies à temps continuent en douce : prêtes à la prochaine ouverture)
        return items.filter { isVf(verdicts[it.id]) }.map { m -> if (m.imdbId == null) m.copy(imdbId = imdbFor(m.id)) else m }
    }
}
