package com.nuvio.tv.core.tools

import android.content.Context
import android.util.Log
import com.nuvio.tv.core.calendar.CalendarEpisode
import com.nuvio.tv.core.debrid.DirectDebridResolveResult
import com.nuvio.tv.core.debrid.DirectDebridResolver
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.player.StreamAutoPlaySelector
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamDebridCacheState
import com.nuvio.tv.domain.repository.StreamRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 666TVF (30/10) : la suite des enregistrements, Shield du bas.
 *  - quand la cloche trouve un nouvel épisode VF d'une série suivie, il s'enregistre tout seul
 *    (1080p VF qui tient sur la clé, jamais de 4K ni de 720p, jamais un autre épisode) ;
 *  - « Vu ✓ » quand tu l'as regardé, et effacé tout seul 3 jours après (sauf « Garder »).
 */
@Singleton
class AutoRecord666 @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val streamRepository: StreamRepository,
    private val directDebridResolver: DirectDebridResolver
) {
    private val prefs by lazy { context.getSharedPreferences("666tv_auto_rec", Context.MODE_PRIVATE) }

    /** 20/12 : la raison du dernier essai raté (affichée dans Enregistrements et dans l'annonce d'abandon). */
    @Volatile private var lastWhy: String? = null
    /** 01/01 (lot 2) : un cavalier était en panne pendant la dernière recherche de liens. */
    @Volatile private var lastTrouble: String? = null

    // 666TVF (14/11) : un enregistrement dont le lien est mort va chercher tout seul un lien neuf
    init { Record666.relinker = { r -> freshLink(r) } }

    /** Un lien neuf pour un enregistrement (film ou épisode) : 1080p VF sûre, en cache, qui tient sur le disque. */
    private suspend fun freshLink(r: Record666.Rec): Record666.Lien? {
        val id = r.contentId?.substringBefore(':')?.takeIf { it.startsWith("tt") } ?: return null
        val series = r.season != null && r.episode != null
        val place = Record666.place(context) ?: return null
        var last: List<Stream> = emptyList()
        withTimeoutOrNull(180_000) {
            val flow = if (series) streamRepository.getStreamsFromAllAddons("series", "$id:${r.season}:${r.episode}", r.season, r.episode)
                else streamRepository.getStreamsFromAllAddons("movie", id, null, null)
            flow.collect { res -> if (res is NetworkResult.Success) last = res.data.flatMap { it.streams } }
        }
        val room = minOf(place.maxFile, place.usable - Record666.queuedBytes() + r.total.coerceAtLeast(0L))
        val names = if (series) emptySet() else setOf(r.contentName) + Titres666.of(r.contentId)
        val candidates = if (series) pickAll(last, r.season, r.episode, room, vfTitles = listOfNotNull(r.contentName, r.episodeTitle)).map { Identite666.Choix(it, null) }
            else Identite666.sort(pickFilm(last, room, r.year?.take(4)?.toIntOrNull() ?: filmYear(id), names), id, names)
        for ((s, strange) in candidates.take(5)) {
            val url = if (directDebridResolver.shouldResolveToPlayableStream(s)) {
                // 28/12 : un débrideur qui ne répond pas ne bloque plus tout (45 s par lien)
                (kotlinx.coroutines.withTimeoutOrNull(45_000) { directDebridResolver.resolve(s, r.season, r.episode) } as? DirectDebridResolveResult.Success)?.url
            } else s.getStreamUrl()
            if (url.isNullOrBlank() || !url.startsWith("http") || url == r.url) continue
            Announce666.log(context, "↻ Lien neuf trouvé pour ${r.label}", "enregistrement")
            return Record666.Lien(url, s.behaviorHints?.proxyHeaders?.request ?: emptyMap(), Identite666.origin(s), strange)
        }
        return null
    }

    data class Pending(
        val seriesId: String,
        val seriesName: String,
        val poster: String?,
        val season: Int,
        val episode: Int,
        val title: String?,
        val tries: Int,
        val nextAt: Long,
        /** 11/11 : jour de diffusion (retrouver le bon numéro si la source a numéroté autrement). */
        val air: Long = 0L,
        val why: String? = null,
        /** 20/12 : abandonné après 8 essais (gardé visible, « OK : relancer »), 0 sinon. */
        val gaveUp: Long = 0L,
        /** 01/01 (lot 2) : essais perdus à cause d'une panne (ne comptent pas dans les 8). */
        val pannes: Int = 0
    ) {
        val key get() = "$seriesId:$season:$episode"
    }

    /** Pour l'écran Enregistrements : ce qui attend un lien (films et épisodes). */
    data class Waiting(val label: String, val poster: String?, val tries: Int, val nextAt: Long, val why: String?, val filmId: String? = null, val epKey: String? = null, val gaveUp: Long = 0L)

    var enabled: Boolean
        get() = prefs.getBoolean("on", true)
        set(v) { prefs.edit().putBoolean("on", v).apply() }

    /** La cloche vient d'annoncer ces épisodes en VF : on les met de côté pour les enregistrer. */
    fun offer(episodes: List<CalendarEpisode>, around: List<CalendarEpisode> = emptyList()) {
        if (!enabled || !Record666.enabledHere()) return
        val real = episodes.filter { !it.seriesId.contains(':') && it.seriesId.startsWith("tt") && it.season > 0 && it.episode > 0 }
        if (real.isEmpty()) return
        val seen = prefs.getStringSet("seen", emptySet())!!.toMutableSet()
        val list = pending().toMutableList()
        real.forEach { ep ->
            // 11/11 : même épisode numéroté autrement (TMDB au lieu de Cinemeta) → pas deux enregistrements
            // 01/01/2027 : mais l'épisode de la veille ou du lendemain est un autre épisode (voir Voisins666)
            if (ep.key in com.nuvio.tv.core.calendar.Voisins666.already(around.filter { it.seriesId == ep.seriesId } + real, seen)) return@forEach
            seen += ep.key
            seen += ep.dayKey666
            list += Pending(ep.seriesId, ep.seriesName, ep.poster, ep.season, ep.episode, ep.title, 0, 0, ep.airInstant.toEpochMilli())
        }
        prefs.edit().putStringSet("seen", seen.toList().takeLast(2000).toSet()).apply()
        save(list)
    }

    /**
     * 20/12 (David : « j'en suis à S5E29 et il m'enregistre l'épisode 26 ») : un épisode resté en attente
     * (souvent des jours, faute de lien) est oublié dès qu'on a regardé plus loin dans la série ; un
     * enregistrement pas encore fini derrière l'épisode suivant est retiré aussi.
     */
    fun pruneBehind(seriesId: String, season: Int, episode: Int) {
        val keep = pending().filterNot { it.seriesId == seriesId && isBehind(it.season, it.episode, season, episode) }
        if (keep.size != pending().size) save(keep)
        Record666.items.value.filter { r ->
            r.contentId?.substringBefore(':') == seriesId && r.status != Record666.Status.DONE &&
                r.season != null && r.episode != null && isBehind(r.season, r.episode, season, episode)
        }.forEach { r ->
            Record666.delete(context, r.id)
            Announce666.log(context, "🗑 Retiré (déjà vu plus loin) : ${r.label}", "enregistrement")
        }
    }

    fun pending(): List<Pending> = runCatching {
        val arr = JSONArray(prefs.getString("pending", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Pending(
                o.getString("id"), o.optString("name"), o.optString("poster").ifBlank { null },
                o.getInt("s"), o.getInt("e"), o.optString("title").ifBlank { null },
                o.optInt("tries"), o.optLong("next"), o.optLong("air"), o.optString("why").ifBlank { null }, o.optLong("gave"), o.optInt("pannes")
            )
        }
    }.getOrDefault(emptyList())

    private fun save(list: List<Pending>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().put("id", p.seriesId).put("name", p.seriesName).put("poster", p.poster ?: "")
                .put("s", p.season).put("e", p.episode).put("title", p.title ?: "")
                .put("tries", p.tries).put("next", p.nextAt).put("air", p.air).put("why", p.why ?: "").put("gave", p.gaveUp).put("pannes", p.pannes))
        }
        prefs.edit().putString("pending", arr.toString()).apply()
    }

    // ---------- Films trouvés en VF par le guetteur (04/11) ----------

    data class FilmPending(val imdbId: String, val name: String, val poster: String?, val tries: Int, val nextAt: Long, val why: String? = null, val gaveUp: Long = 0L, val pannes: Int = 0)

    /** Le guetteur vient de crier pour ces films : on les enregistre aussi (Shield du bas). */
    fun offerFilms(films: List<VfWatcher666.Found>) {
        if (!enabled || !Record666.enabledHere()) return
        val real = films.filter { it.imdbId.startsWith("tt") }
        if (real.isEmpty()) return
        val seen = prefs.getStringSet("films_seen", emptySet())!!.toMutableSet()
        val list = filmsPending().toMutableList()
        real.forEach { f ->
            if (f.imdbId in seen || !Anciennete666.filmOk(f.name, null)) return@forEach   // 01/01/2027 : jamais avant 2025
            seen += f.imdbId
            list += FilmPending(f.imdbId, f.name, f.poster, 0, 0)
        }
        prefs.edit().putStringSet("films_seen", seen.toList().takeLast(2000).toSet()).apply()
        saveFilms(list)
    }

    /**
     * 13/12 (David : « l'UFC, on peut l'enregistrer si possible ») : le gala qui vient de crier est cherché dans
     * Cinemeta (comme dans la recherche de Frank) pour retrouver sa fiche, puis enregistré comme un film
     * (lien 1080p VF qui tient sur le disque, comme les autres).
     */
    suspend fun offerGala(name: String) = withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (!enabled || !Record666.enabledHere()) return@withContext
        val num = Regex("""UFC\s*(\d+)""", RegexOption.IGNORE_CASE).find(name)?.groupValues?.get(1) ?: return@withContext
        val q = java.net.URLEncoder.encode("UFC $num", "UTF-8").replace("+", "%20")
        val body = runCatching {
            (java.net.URL("https://v3-cinemeta.strem.io/catalog/movie/top/search=$q.json").openConnection() as java.net.HttpURLConnection)
                .apply { connectTimeout = 10_000; readTimeout = 15_000 }
                .inputStream.bufferedReader().use { it.readText() }
        }.getOrNull() ?: return@withContext
        val metas = runCatching { JSONObject(body).optJSONArray("metas") }.getOrNull() ?: return@withContext
        for (i in 0 until metas.length()) {
            val m = metas.optJSONObject(i) ?: continue
            val id = m.optString("id"); val n = m.optString("name")
            if (id.startsWith("tt") && Regex("""\bUFC\s*$num\b""", RegexOption.IGNORE_CASE).containsMatchIn(n)) {
                offerFilms(listOf(VfWatcher666.Found(id, n, m.optString("poster").ifBlank { null })))
                return@withContext
            }
        }
    }

    fun filmsPending(): List<FilmPending> = runCatching {
        val arr = JSONArray(prefs.getString("films", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            FilmPending(o.getString("id"), o.optString("name"), o.optString("poster").ifBlank { null }, o.optInt("tries"), o.optLong("next"), o.optString("why").ifBlank { null }, o.optLong("gave"), o.optInt("pannes"))
        }
    }.getOrDefault(emptyList())

    private fun saveFilms(list: List<FilmPending>) {
        val arr = JSONArray()
        list.forEach { f ->
            arr.put(JSONObject().put("id", f.imdbId).put("name", f.name).put("poster", f.poster ?: "").put("tries", f.tries).put("next", f.nextAt).put("why", f.why ?: "").put("gave", f.gaveUp).put("pannes", f.pannes))
        }
        prefs.edit().putString("films", arr.toString()).apply()
    }

    private suspend fun runFilms(busy: () -> Boolean) {
        val now = System.currentTimeMillis()
        for (f in filmsPending()) {
            if (busy()) return
            // 20/12 : un abandonné attend « Relancer » (14 jours, puis il s'efface)
            // 01/01 (lot 3) : … et la VF reste guettée tout ce temps, 2 fois par jour
            if (expired(f.gaveUp, now)) { dropFilm(f); continue }
            if (f.nextAt > now) continue
            val id = Record666.idFor(f.imdbId, null, null, null)
            if (Record666.items.value.any { it.id == id && it.status != Record666.Status.FAILED }) { dropFilm(f); continue }
            lastWhy = null; lastTrouble = null
            val msg = runCatching { tryRecordFilm(f) }.getOrElse { Log.w(TAG, "auto film ${f.imdbId}", it); null }
            if (msg != null) {
                dropFilm(f)
                Announce666.log(context, journal(msg, f.name), "enregistrement")
            } else if (f.gaveUp > 0) {
                saveFilms(filmsPending().map { if (it.imdbId == f.imdbId) it.copy(nextAt = now + SLOW_MS, why = lastTrouble ?: lastWhy ?: NO_LINK) else it })
            } else if (lastTrouble != null && f.pannes < MAX_PANNES) {
                // 01/01 (lot 2, problème 6) : cavalier en panne → cet essai ne compte pas
                saveFilms(filmsPending().map { if (it.imdbId == f.imdbId) it.copy(pannes = f.pannes + 1, nextAt = now + (Reponse666.retryDelay(f.pannes) ?: RETRY_MS), why = lastTrouble) else it })
            } else if (f.tries + 1 >= MAX_TRIES) {
                saveFilms(filmsPending().map { if (it.imdbId == f.imdbId) it.copy(tries = MAX_TRIES, gaveUp = now, nextAt = now + SLOW_MS, why = lastWhy ?: NO_LINK) else it })
                Announce666.log(context, "Pas encore de VF à enregistrer pour ${f.name} : ${lastWhy ?: "pas de lien 1080p VF prêt"} (recherchée 2 fois par jour pendant 14 jours ; Enregistrements → OK pour relancer)", "enregistrement")
            } else {
                saveFilms(filmsPending().map { if (it.imdbId == f.imdbId) it.copy(tries = it.tries + 1, nextAt = now + RETRY_MS, why = lastWhy ?: NO_LINK) else it })
            }
        }
    }

    private suspend fun filmYear(imdbId: String): Int? = withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { LocalCatalogs666.releaseDate(imdbId)?.year }.getOrNull() }

    /**
     * 02/01/2027 (Avengers) : les films de « En VF cette semaine » passent la même règle que le guetteur : encore
     * seulement au cinéma → pas d'enregistrement auto. TMDB ne répond pas → on redemande au prochain tour (rien n'est perdu).
     */
    suspend fun offerWeek(films: List<VfWatcher666.Found>) {
        if (!enabled || !Record666.enabledHere()) return
        val seen = prefs.getStringSet("films_seen", emptySet()).orEmpty()
        val now = System.currentTimeMillis()
        offerFilms(films.filter { f ->
            f.imdbId !in seen && now - (cinemaAt[f.imdbId] ?: 0L) > CINEMA_RECHECK_MS && when (VfWatcher666.cinemaState(f.imdbId)) {
                false -> true
                true -> { cinemaAt[f.imdbId] = now; false }
                null -> false
            }
        })
    }
    private val cinemaAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    // ---------- Films en échec, retentés 2 fois par jour (02/01/2027, règles dans Reessai666) ----------

    enum class Droit { OUI, CINEMA, EXCLU, INCONNU }
    /** Pour les essais sur simulateur seulement (toujours null dans l'appli). */
    internal var essaiDroit: ((String) -> Droit)? = null

    /** Mêmes règles que pour un nouveau film : 2025 et après, déjà sorti, et plus seulement au cinéma. */
    private suspend fun droit(imdbId: String, name: String, year: Int?): Droit {
        essaiDroit?.let { return it(imdbId) }
        val gala = Regex("""(?i)\b(WWE|NXT|UFC|AEW)\b""").containsMatchIn(name)
        val date = withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { LocalCatalogs666.releaseDate(imdbId) }.getOrNull() }
        if (!Anciennete666.filmOk(date?.year ?: year)) return Droit.EXCLU
        if (gala) return Droit.OUI
        if (date == null || date.isAfter(java.time.LocalDate.now())) return Droit.INCONNU
        return when (VfWatcher666.cinemaState(imdbId)) { true -> Droit.CINEMA; false -> Droit.OUI; null -> Droit.INCONNU }
    }

    /** Un tour, au plus un film. [now] : pour les essais. */
    internal suspend fun retryFailed(busy: () -> Boolean, now: Long = System.currentTimeMillis()) {
        if (!enabled || !Record666.enabledHere()) return
        val before = Reessai666.fromJson(prefs.getString(RETRY_KEY, null))
        val after = Reessai666.tour(before, { Record666.items.value }, filmsPending().map { it.imdbId }.toSet(), now, busy,
            save = { prefs.edit().putString(RETRY_KEY, Reessai666.toJson(it)).apply() }) { r, s ->
            val id = r.contentId!!.substringBefore(':')
            when (droit(id, r.contentName, r.year?.take(4)?.toIntOrNull())) {
                Droit.EXCLU -> return@tour Reessai666.Resultat.Exclu("film sorti avant ${Anciennete666.MIN_YEAR}")
                Droit.CINEMA -> return@tour Reessai666.Resultat.Cinema
                Droit.INCONNU -> return@tour Reessai666.Resultat.PlusTard("date de sortie pas vérifiable (TMDB)")
                Droit.OUI -> Unit
            }
            val place = Record666.place(context) ?: return@tour Reessai666.Resultat.PlusTard("disque absent")
            if (place.usable < MIN_ROOM) return@tour Reessai666.Resultat.PlusTard("plus de place sur le disque")
            lastWhy = null; lastTrouble = null
            val f = FilmPending(id, r.contentName + (r.year?.let { " ($it)" } ?: ""), r.posterUrl, 0, 0)
            // supprimé par David pendant la recherche : on ne le remet pas
            val msg = tryRecordFilm(f, s.bad) { Record666.items.value.any { it.id == r.id && Reessai666.concerns(it) } }
            when {
                msg?.startsWith("⬇") == true -> Reessai666.Resultat.Lance(Record666.items.value.firstOrNull { it.id == r.id }?.origin)
                msg != null -> Reessai666.Resultat.Deja
                lastTrouble != null -> Reessai666.Resultat.Panne(lastTrouble!!)
                else -> Reessai666.Resultat.Rien(lastWhy ?: NO_LINK)
            }
        }
        // au journal : seulement ce qui vient d'être décidé
        after.forEach { s ->
            val t = s.log.lastOrNull() ?: return@forEach
            if (t != before.firstOrNull { it.id == s.id }?.log?.lastOrNull() && t.at == now) Announce666.log(context, "🔁 ${s.name} : ${t.what}", "enregistrement")
        }
    }

    private fun dropFilm(f: FilmPending) = saveFilms(filmsPending().filterNot { it.imdbId == f.imdbId })

    /** [bad] : fichiers qui ont déjà échoué. Ils restent possibles (un lien mort peut revivre), mais après les autres. */
    private suspend fun tryRecordFilm(f: FilmPending, bad: Collection<String> = emptyList(), still: () -> Boolean = { true }): String? {
        val place = Record666.place(context) ?: return null
        var last: List<Stream> = emptyList()
        val from = System.currentTimeMillis()
        withTimeoutOrNull(180_000) {
            streamRepository.getStreamsFromAllAddons("movie", f.imdbId, null, null).collect { r ->
                if (r is NetworkResult.Success) last = r.data.flatMap { it.streams }
            }
        }
        lastTrouble = Reponse666.trouble("movie", from)
        val room = minOf(place.maxFile, place.usable - Record666.queuedBytes())
        val title = f.name.replace(Regex("""\s*\((\d{4})\)\s*$"""), "")
        // 02/01/2027 : « En VF cette semaine » donne le nom sans l'année → tout passait (voir yearOk) ; elle vient alors de la fiche
        val year = Regex("""\((\d{4})\)\s*$""").find(f.name)?.groupValues?.get(1) ?: filmYear(f.imdbId)?.toString()
        val titles = setOf(title) + Titres666.of(f.imdbId)
        lastWhy = whyNone(last, room, true, year?.toIntOrNull(), titles)
        val picked = pickFilm(last, room, year?.toIntOrNull(), titles)
        val choices = Identite666.sort(picked, f.imdbId, titles).sortedBy { if (Identite666.origin(it.stream) in bad) 1 else 0 }
        // 02/01/2027 : rien que des fichiers d'un autre film (Scrooge) → on attend le bon, et on dit pourquoi
        if (picked.isNotEmpty() && choices.isEmpty()) lastWhy = "${picked.size} lien(s) d'un autre film : ${com.nuvio.tv.core.player.StreamAutoPlaySelector.streamText666(picked.first()).lineSequence().first().take(60)}"
        for ((s, strange) in choices.take(5)) {
            val url = if (directDebridResolver.shouldResolveToPlayableStream(s)) {
                val got = directDebridResolver.resolve(s, null, null)
                // 02/01/2027 : débrideur en panne (pas « lien mort ») → l'essai ne comptera pas
                if (got is DirectDebridResolveResult.Error && lastTrouble == null) lastTrouble = "débrideur en panne"
                (got as? DirectDebridResolveResult.Success)?.url
            } else s.getStreamUrl()
            if (url.isNullOrBlank() || !url.startsWith("http")) continue
            if (!still()) return null
            val msg = Record666.enqueue(
                context,
                Record666.Request666(
                    title = title, contentName = title, contentId = f.imdbId, contentType = "movie",
                    videoId = f.imdbId, season = null, episode = null, episodeTitle = null, year = year,
                    quality = Record666.qualityOf(textOf(s)), url = url, headers = s.behaviorHints?.proxyHeaders?.request ?: emptyMap(),
                    filename = s.behaviorHints?.filename, size = s.behaviorHints?.videoSize,
                    poster = f.poster, backdrop = null, logo = null, origin = Identite666.origin(s), nameDoubt = strange
                ),
                auto = true
            )
            if (msg.startsWith("⬇") || msg.startsWith("Déjà")) return msg
        }
        return null
    }

    /** Un tour : cherche un lien pour chaque épisode en attente (quand tu ne regardes ni ne cherches rien). */
    suspend fun runOnce(busy: () -> Boolean, recent: suspend (String) -> List<CalendarEpisode> = { emptyList() }) {
        if (!Record666.enabledHere()) return
        Record666.init(context)
        runCatching { runFilms(busy) }
        runCatching { retryFailed(busy) }.onFailure { Log.w(TAG, "nouveaux essais", it) }
        val now = System.currentTimeMillis()
        for (p0 in pending()) {
            if (busy()) return
            if (expired(p0.gaveUp, now)) { drop(p0); continue }
            if (p0.nextAt > now) continue
            // 11/11 : numéroté par TMDB (Cinemeta en panne) → le vrai numéro, retrouvé par le jour de diffusion
            val near = runCatching { recent(p0.seriesId) }.getOrDefault(emptyList())
            val p = runCatching { renumbered(p0, near) }.getOrNull()?.also { replace(p0, it) } ?: p0
            val id = Record666.idFor(p.seriesId, null, p.season, p.episode)
            if (Record666.items.value.any { it.id == id && it.status != Record666.Status.FAILED }) { drop(p); continue }
            lastWhy = null; lastTrouble = null
            val msg = runCatching { tryRecord(p, isDaily(p, near)) }.getOrElse { Log.w(TAG, "auto ${p.key}", it); null }
            if (msg != null) {
                drop(p)
                Announce666.log(context, journal(msg, "${p.seriesName} S${p.season}E${p.episode}"), "enregistrement")
            } else if (p.gaveUp > 0) {
                replace(p, p.copy(nextAt = now + SLOW_MS, why = lastTrouble ?: lastWhy ?: NO_LINK))
            } else if (lastTrouble != null && p.pannes < MAX_PANNES) {
                replace(p, p.copy(pannes = p.pannes + 1, nextAt = now + (Reponse666.retryDelay(p.pannes) ?: RETRY_MS), why = lastTrouble))
            } else if (p.tries + 1 >= MAX_TRIES) {
                replace(p, p.copy(tries = MAX_TRIES, gaveUp = now, nextAt = now + SLOW_MS, why = lastWhy ?: NO_LINK))
                Announce666.log(context, "Pas encore de VF à enregistrer pour ${p.seriesName} S${p.season}E${p.episode} : ${lastWhy ?: "pas de lien 1080p VF prêt"} (recherchée 2 fois par jour pendant 14 jours ; Enregistrements → OK pour relancer)", "enregistrement")
            } else {
                replace(p, p.copy(tries = p.tries + 1, nextAt = now + RETRY_MS, why = lastWhy ?: NO_LINK))
            }
        }
    }

    private fun drop(p: Pending) = save(pending().filterNot { it.key == p.key })
    private fun replace(old: Pending, new: Pending) = save(pending().map { if (it.key == old.key) new else it })

    /** Renvoie le message de Record666.enqueue si lancé, sinon null. */
    private suspend fun tryRecord(p: Pending, daily: Boolean = false): String? {
        val place = Record666.place(context) ?: return null
        val videoId = "${p.seriesId}:${p.season}:${p.episode}"
        // 23/12 : d'abord le lien exact qui a fait crier (bon épisode, bonne date, VF sûre), tout de suite
        val vfTitles = listOfNotNull(p.seriesName, p.title)
        CryLink666.get(context, p.key)?.takeIf { CryLink666.recordable(it.text, vfTitles) }?.let { c ->
            val msg = Record666.enqueue(
                context,
                Record666.Request666(
                    title = p.seriesName, contentName = p.seriesName, contentId = p.seriesId, contentType = "series",
                    videoId = videoId, season = p.season, episode = p.episode, episodeTitle = p.title, year = null,
                    quality = Record666.qualityOf(c.text), url = c.url, headers = c.headers,
                    filename = null, size = null,
                    poster = p.poster, backdrop = null, logo = null, origin = Identite666.origin(c.text, "lien du cri")
                ),
                auto = true
            )
            if (msg.startsWith("⬇") || msg.startsWith("Déjà")) { CryLink666.remove(context, p.key); return msg }
            lastWhy = "lien du cri refusé : $msg"
        }
        var last: List<Stream> = emptyList()
        val from = System.currentTimeMillis()
        withTimeoutOrNull(180_000) {
            streamRepository.getStreamsFromAllAddons("series", videoId, p.season, p.episode).collect { r ->
                if (r is NetworkResult.Success) last = r.data.flatMap { it.streams }
            }
        }
        lastTrouble = Reponse666.trouble("series", from)
        val room = minOf(place.maxFile, place.usable - Record666.queuedBytes())
        lastWhy = whyNone(last, room, false, season = p.season, episode = p.episode, vfTitles = vfTitles)
        // 29/12 (David : le Raw enregistré cette nuit n'était pas le bon épisode) : émission datée → seulement un
        // fichier qui porte la date de diffusion (± 2 jours) ; un fichier sans date ou d'une autre semaine est écarté
        val air666 = p.air.takeIf { it > 0L }?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString() }
        val dated666 = air666 != null && last.any { StreamAutoPlaySelector.hasDate(textOf(it)) }
        // 01/01/2027 : série quotidienne → jamais le fichier de la veille ou du lendemain
        val day = com.nuvio.tv.core.calendar.Voisins666.nameDay(java.time.Instant.ofEpochMilli(p.air)).toString()
        val candidates = pickAll(last, p.season, p.episode, room, vfTitles = vfTitles).filter {
            if (daily && p.air > 0) StreamAutoPlaySelector.rightDaily666(it, textOf(it), p.season, p.episode, day, dated666)
            else !dated666 || StreamAutoPlaySelector.rightDay666(textOf(it), air666)
        }
        if (dated666 && candidates.isEmpty()) lastWhy = "pas encore de fichier VF daté du jour de diffusion"
        for (s in candidates.take(5)) {
            val url = if (directDebridResolver.shouldResolveToPlayableStream(s)) {
                (directDebridResolver.resolve(s, p.season, p.episode) as? DirectDebridResolveResult.Success)?.url
            } else s.getStreamUrl()
            if (url.isNullOrBlank() || !url.startsWith("http")) continue
            val msg = Record666.enqueue(
                context,
                Record666.Request666(
                    title = p.seriesName, contentName = p.seriesName, contentId = p.seriesId, contentType = "series",
                    videoId = videoId, season = p.season, episode = p.episode, episodeTitle = p.title, year = null,
                    quality = Record666.qualityOf(textOf(s)), url = url, headers = s.behaviorHints?.proxyHeaders?.request ?: emptyMap(),
                    filename = s.behaviorHints?.filename, size = s.behaviorHints?.videoSize,
                    poster = p.poster, backdrop = null, logo = null, origin = Identite666.origin(s)
                ),
                auto = true
            )
            if (msg.startsWith("⬇") || msg.startsWith("Déjà")) return msg
        }
        return null
    }

    // ---------- Vu / ménage ----------

    /** Efface ce qui a été regardé (l'enregistrement lui-même) depuis plus d'un jour. Le reste, c'est toi qui l'effaces. */
    suspend fun sweep(repo: WatchProgressRepository) {
        if (!Record666.enabledHere()) return
        Record666.init(context)
        val now = System.currentTimeMillis()
        // 13/12 : plus de « Vu » déduit du compte (un titre vu ailleurs effaçait l'enregistrement pas regardé) ;
        // c'est le lecteur qui marque « Vu » quand l'enregistrement lui-même est regardé jusqu'au bout
        Record666.items.value.filter { Record666.shouldAutoDelete(it, now) }.forEach { r ->
            Record666.delete(context, r.id)
            Announce666.log(context, "🗑 Effacé (vu hier) : ${r.label}", "enregistrement")
        }
    }

    companion object {
        private const val TAG = "AutoRecord666"
        internal const val RETRY_KEY = "films_retry"
        private const val MIN_ROOM = 300L * 1024 * 1024   // la plus petite taille acceptée pour un film (pickAll)
        /** Pour l'écran Enregistrements : le suivi d'un film en échec (ou récupéré). */
        fun suivi(context: Context, id: String): Reessai666.Suivi? =
            Reessai666.fromJson(context.getSharedPreferences("666tv_auto_rec", Context.MODE_PRIVATE).getString(RETRY_KEY, null)).firstOrNull { it.id == id }

        /** 31/12 — règle pure (testée) : « lancé » seulement si c'est vraiment lancé ; refusé, le journal dit pourquoi. */
        fun journal(answer: String, name: String): String =
            if (answer.startsWith("⬇")) "⬇ Enregistrement auto lancé : $name" else "✓ $answer, rien lancé : $name"

        /** 666TVF (06/11) : oublie des épisodes notés sous une mauvaise numérotation (et leurs attentes). */
        fun forget(context: Context, keys: Set<String>, days: Set<String> = emptySet()) {
            val p = context.getSharedPreferences("666tv_auto_rec", Context.MODE_PRIVATE)
            val seen = p.getStringSet("seen", emptySet()).orEmpty() - keys - days
            val pend = runCatching {
                val arr = JSONArray(p.getString("pending", "[]")); val out = JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    if ("${o.getString("id")}:${o.getInt("s")}:${o.getInt("e")}" !in keys) out.put(o)
                }
                out.toString()
            }.getOrNull()
            p.edit().putStringSet("seen", seen).apply { if (pend != null) putString("pending", pend) }.apply()
        }
        const val NO_LINK = "Pas encore de lien 1080p VF prêt"

        /** 12/11 : retirer un film de la file (appui long dans l'écran, ou trop vieux). */
        fun removeFilm(context: Context, imdbId: String) {
            val prefs = context.getSharedPreferences("666tv_auto_rec", Context.MODE_PRIVATE)
            runCatching {
                val arr = JSONArray(prefs.getString("films", "[]"))
                val out = JSONArray()
                for (i in 0 until arr.length()) arr.getJSONObject(i).let { if (it.optString("id") != imdbId) out.put(it) }
                prefs.edit().putString("films", out.toString()).apply()
            }
        }

        /**
         * 01/01/2027 (problème 17) : la VF de ce film a été retirée → si une vraie VF revient, elle crie et s'enregistre
         * de nouveau. Rien ne change s'il est enregistré, en attente d'enregistrement ou déjà regardé.
         * Renvoie vrai si le film peut de nouveau crier.
         */
        fun reopenFilm(context: Context, imdbId: String): Boolean {
            val p = context.getSharedPreferences("666tv_auto_rec", Context.MODE_PRIVATE)
            val waits = waiting(context).any { it.filmId == imdbId }
            val recorded = runCatching { Record666.items.value.any { it.contentId?.substringBefore(':') == imdbId } }.getOrDefault(true)
            if (waits || recorded || LocalCatalogs666.isWatched(imdbId)) return false
            p.edit().putStringSet("films_seen", p.getStringSet("films_seen", emptySet()).orEmpty() - imdbId).apply()
            return true
        }

        /**
         * 20/12 (David : « bouton Relancer ») : un enregistrement abandonné repart pour 8 essais
         * (film par son identifiant IMDb, épisode par « série:saison:épisode »).
         */
        fun relaunch(context: Context, filmId: String?, epKey: String?) {
            val prefs = context.getSharedPreferences("666tv_auto_rec", Context.MODE_PRIVATE)
            fun redo(key: String, match: (JSONObject) -> Boolean) = runCatching {
                val arr = JSONArray(prefs.getString(key, "[]"))
                for (i in 0 until arr.length()) arr.getJSONObject(i).let {
                    if (match(it)) it.put("tries", 0).put("pannes", 0).put("next", 0L).put("gave", 0L).put("why", "")
                }
                prefs.edit().putString(key, arr.toString()).apply()
            }
            filmId?.let { id -> redo("films") { it.optString("id") == id } }
            epKey?.let { k -> redo("pending") { "${it.optString("id")}:${it.optInt("s")}:${it.optInt("e")}" == k } }
        }

        /** Retirer un épisode de la file (appui long dans l'écran). */
        fun removeEpisode(context: Context, key: String) {
            val prefs = context.getSharedPreferences("666tv_auto_rec", Context.MODE_PRIVATE)
            runCatching {
                val arr = JSONArray(prefs.getString("pending", "[]"))
                val out = JSONArray()
                for (i in 0 until arr.length()) arr.getJSONObject(i).let {
                    if ("${it.optString("id")}:${it.optInt("s")}:${it.optInt("e")}" != key) out.put(it)
                }
                prefs.edit().putString("pending", out.toString()).apply()
            }
        }

        /**
         * Règle pure (testée) : le même épisode dans le calendrier du moment, s'il porte un autre numéro.
         * Par le jour de diffusion ; sans jour (anciennes attentes) : si ce numéro n'existe pas dans le
         * calendrier, le dernier épisode sorti de la série. Null si rien à changer.
         */
        fun renumbered(p: Pending, cal: List<CalendarEpisode>, now: Long = System.currentTimeMillis()): Pending? {
            val mine = cal.filter { it.seriesId == p.seriesId && it.season > 0 && it.episode > 0 && it.airInstant.toEpochMilli() <= now }
            if (mine.isEmpty() || mine.any { it.season == p.season && it.episode == p.episode }) return null
            val match = if (p.air > 0) {
                val day = java.time.Instant.ofEpochMilli(p.air).atZone(java.time.ZoneOffset.UTC).toLocalDate()
                // 01/01/2027 : le même jour d'abord ; à ±1 jour seulement si ce n'est pas l'épisode voisin d'une série quotidienne
                mine.firstOrNull { e -> e.twinRank666 < 0 && e.dayKey666 == "${p.seriesId}@$day" }
                    ?: mine.firstOrNull { e -> e.dayKeys666.contains("${p.seriesId}@$day") && !com.nuvio.tv.core.calendar.Voisins666.daily(e, cal) }
            } else mine.maxByOrNull { it.airInstant }
            match ?: return null
            return p.copy(season = match.season, episode = match.episode, title = match.title ?: p.title, air = match.airInstant.toEpochMilli())
        }

        /** 01/01/2027 : cet épisode en attente a-t-il un voisin à un ou deux jours (série quotidienne) ? */
        fun isDaily(p: Pending, cal: List<CalendarEpisode>): Boolean =
            cal.firstOrNull { it.key == p.key }?.let { com.nuvio.tv.core.calendar.Voisins666.daily(it, cal) } == true

        fun waiting(context: Context): List<Waiting> {
            val prefs = context.getSharedPreferences("666tv_auto_rec", Context.MODE_PRIVATE)
            val films = runCatching {
                val arr = JSONArray(prefs.getString("films", "[]"))
                (0 until arr.length()).map { i -> arr.getJSONObject(i) }.map { o ->
                    Waiting(o.optString("name"), o.optString("poster").ifBlank { null }, o.optInt("tries"), o.optLong("next"), o.optString("why").ifBlank { null }, filmId = o.optString("id"), gaveUp = o.optLong("gave"))
                }
            }.getOrDefault(emptyList())
            val eps = runCatching {
                val arr = JSONArray(prefs.getString("pending", "[]"))
                (0 until arr.length()).map { i -> arr.getJSONObject(i) }.map { o ->
                    Waiting("${o.optString("name")} · S${o.optInt("s")}E${o.optInt("e")}", o.optString("poster").ifBlank { null },
                        o.optInt("tries"), o.optLong("next"), o.optString("why").ifBlank { null },
                        epKey = "${o.optString("id")}:${o.optInt("s")}:${o.optInt("e")}", gaveUp = o.optLong("gave"))
                }
            }.getOrDefault(emptyList())
            return films + eps
        }

        const val MAX_TRIES = 8
        const val CINEMA_RECHECK_MS = 6L * 3600 * 1000
        /** 01/01 (lot 2) : au plus 24 essais « gratuits » pour panne (environ 3 jours), ensuite ils comptent. */
        const val MAX_PANNES = 24
        /** 20/12 : un abandonné reste 14 jours à l'écran (le temps de le relancer), puis s'efface. */
        const val GAVE_UP_KEEP_MS = 14L * 24 * 3600 * 1000
        const val RETRY_MS = 3L * 3600 * 1000
        /** 01/01 (lot 3) : après les 8 essais, la VF reste cherchée 2 fois par jour (elle arrive parfois des jours après). */
        const val SLOW_MS = 12L * 3600 * 1000

        /** Règle pure (testée) : 14 jours de guet lent écoulés → on oublie. */
        fun expired(gaveUp: Long, now: Long): Boolean = gaveUp > 0 && now - gaveUp > GAVE_UP_KEEP_MS

        private val LOW = Regex("""(?i)(?<![0-9])(720p|576p|480p|360p)|\bSD\b|\bCAM\b|\bTS\b|""" + TitreCam666.RARES)
        private val UHD = Regex("""(?i)2160p|\b4k\b|\bUHD\b""")

        fun textOf(s: Stream): String =
            listOfNotNull(s.name, s.title, s.description, s.behaviorHints?.filename).joinToString(" ")

        /**
         * Règle pure (testée) : les liens enregistrables tout seuls, du meilleur au moins bon.
         * 1080p, VF sûre (pas « VF ? »), le bon épisode, taille connue qui tient, pas de DV sans HDR,
         * pas « pas en cache ». Ordre : épisode écrit d'abord, puis l'ordre des cavaliers (celui de la liste).
         */
        fun pickAll(streams: List<Stream>, season: Int?, episode: Int?, roomBytes: Long, titles: Collection<String> = emptyList(),
                    vfTitles: Collection<String> = emptyList()): List<Stream> =
            streams.withIndex().filter { (_, s) ->
                val t = textOf(s)
                val size = s.behaviorHints?.videoSize ?: 0L
                !s.isExternal() &&
                    s.debridCacheStatus?.state.let { it == null || it == StreamDebridCacheState.CACHED } &&
                    (s.getStreamUrl() != null || s.isTorrent() || s.isDirectDebrid()) &&
                    !t.contains("VF ?") &&
                    // 01/01 (lot 3, problème 4) : un épisode aussi doit prouver sa VF (les films : pickFilm)
                    (season == null || FrankVf666.episodeVf(t, vfTitles)) &&
                    "1080" in t && !UHD.containsMatchIn(t) && !LOW.containsMatchIn(TitreCam666.without(t, titles, LOW)) &&
                    // 20/12 (5 films perdus la nuit) : taille inconnue acceptée, en dernier ; la place est
                    // revérifiée au téléchargement (Record666 s'arrête proprement si ça ne rentre pas)
                    (size <= 0L || size in 300L * 1024 * 1024..roomBytes) &&
                    !StreamAutoPlaySelector.autoPlayBlocked(s, season, episode)
            }.sortedWith(
                compareBy<IndexedValue<Stream>> { StreamAutoPlaySelector.episodeRank(it.value, season, episode) }
                    // 26/11 (David) : pas de REMUX enregistré s'il y a autre chose (buffering, fichier énorme)
                    .thenBy { if (StreamAutoPlaySelector.isRemux(it.value)) 1 else 0 }
                    .thenBy { if ((it.value.behaviorHints?.videoSize ?: 0L) <= 0L) 1 else 0 }
                    .thenBy { it.index }
            ).map { it.value }

        /** Règle pure (testée) : un film trouvé par le guetteur — comme un épisode, et en VF sûre seulement. */
        fun pickFilm(streams: List<Stream>, roomBytes: Long, year: Int? = null, titles: Collection<String> = emptyList()): List<Stream> =
            pickAll(streams, null, null, roomBytes, titles).filter {
                FrankVf666.announcesVf(textOf(it), titles) && yearOk(textOf(it), year) &&
                    // 14/12 : pas un autre film au titre proche (« The Runner » au lieu de « Runner »)
                    !com.nuvio.tv.core.player.StreamAutoPlaySelector.otherFilm666(
                        com.nuvio.tv.core.player.StreamAutoPlaySelector.streamText666(it), titles)
            }.sortedBy {
                // 14/12 : un fichier qui porte un des noms connus du film (même en français / québécois) passe devant
                if (com.nuvio.tv.core.player.StreamAutoPlaySelector.knownTitle666(
                        com.nuvio.tv.core.player.StreamAutoPlaySelector.streamText666(it), titles)) 0 else 1
            }

        /**
         * Règle pure (testée) — 20/12 (David : « tous les films en attente ne se sont pas enregistrés ») :
         * pourquoi aucun lien ne passe, en clair (« 14 liens : 9 en 4K, 3 sans VF sûre »).
         */
        /** Règle pure (testée) : S·E est avant l'épisode suivant à regarder (donc déjà vu). */
        fun isBehind(s: Int, e: Int, nextS: Int, nextE: Int): Boolean = s < nextS || (s == nextS && e < nextE)

        fun whyNone(streams: List<Stream>, roomBytes: Long, film: Boolean, year: Int? = null, titles: Collection<String> = emptyList(),
                    season: Int? = null, episode: Int? = null, vfTitles: Collection<String> = emptyList()): String {
            if (streams.isEmpty()) return "aucun lien trouvé"
            val counts = LinkedHashMap<String, Int>()
            for (s in streams) {
                val t = textOf(s)
                val size = s.behaviorHints?.videoSize ?: 0L
                val why = when {
                    s.isExternal() || !(s.getStreamUrl() != null || s.isTorrent() || s.isDirectDebrid()) -> "sans lien direct"
                    s.debridCacheStatus?.state.let { it != null && it != StreamDebridCacheState.CACHED } -> "pas en cache"
                    UHD.containsMatchIn(t) -> "en 4K"
                    LOW.containsMatchIn(TitreCam666.without(t, titles, LOW)) -> "en 720p ou moins"
                    "1080" !in t -> "pas en 1080p"
                    t.contains("VF ?") || (if (film) !FrankVf666.announcesVf(t, titles) else !FrankVf666.episodeVf(t, vfTitles)) -> "sans VF sûre"
                    size > 0L && size < 300L * 1024 * 1024 -> "trop petits"
                    size > roomBytes -> "trop gros pour la place"
                    StreamAutoPlaySelector.autoPlayBlocked(s, season, episode) -> "autre épisode"
                    film && !yearOk(t, year) -> "sans la bonne année"
                    film && StreamAutoPlaySelector.otherFilm666(StreamAutoPlaySelector.streamText666(s), titles) -> "autre film"
                    else -> "bons mais refusés au lancement"
                }
                counts[why] = (counts[why] ?: 0) + 1
            }
            return "${streams.size} lien(s) : " + counts.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.value} ${it.key}" }
        }

        private val YEAR = Regex("""(?<![0-9])(19[2-9][0-9]|20[0-9][0-9])(?![0-9])""")

        /**
         * Règle pure (testée) — 14/11 : « Street Fighter » (2026) enregistré… c'était le dessin animé.
         * Un film enregistré tout seul doit porter son année dans le nom du fichier (± 1 an).
         */
        fun yearOk(text: String, year: Int?): Boolean {
            if (year == null) return true
            val found = YEAR.findAll(text).map { it.value.toInt() }.toList()
            return found.any { kotlin.math.abs(it - year) <= 1 }
        }
    }
}
