package com.nuvio.tv.core.tools

import android.content.Context
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.plugin.PluginManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 666TVF : le guetteur des sorties. Deux fois par jour, la Shield fait vérifier par les cavaliers
 * les films récents : ceux que Frank croit encore sans VF, et (03/11) les films sortis récemment en
 * VOD / Blu-ray (TMDB, France et USA), sans rien présélectionner. Une vraie release VF (TRUEFRENCH,
 * VFF, VFQ…) en 1080p ou 4K (HDLight compris, jamais 720p) → le film arrive dans
 * « En VF cette semaine », et (03/11) cri + bannière, une seule fois par film.
 * Jamais pendant un film : il s'arrête dès qu'on lance et reprend au passage suivant.
 */
@Singleton
class VfWatcher666 @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val pluginManager: PluginManager,
    private val calendarRepository: dagger.Lazy<com.nuvio.tv.core.calendar.CalendarRepository>
) {
    private val prefs by lazy { context.getSharedPreferences("666tv_guetteur", Context.MODE_PRIVATE) }

    /** Compte rendu d'un passage terminé : films vérifiés, titres trouvés en VF, et ceux à crier. */
    data class Run(val checked: Int, val found: List<String>)

    /** Film trouvé en VF pendant ce passage (pour la bannière et le cri). */
    data class Found(val imdbId: String, val name: String, val poster: String?, val ple: Boolean = false, val season: Int = 0)

    private data class Cand(val name: String, val poster: String?, val released: LocalDate? = null, val tmdbId: Int = 0)

    /** Pour les essais sur simulateur seulement : films à vérifier (toujours null dans l'appli). */
    internal var essai666: List<String>? = null

    /** Null si pas encore l'heure, ou passage mis en pause (il reprendra). */
    suspend fun dailyRun(busy: () -> Boolean): Run? {
        // 666TVF : la version qui nomme les films refait un passage complet une fois (29/10)
        if (!prefs.getBoolean("named_v2", false)) {
            prefs.edit().remove("at").remove("day").remove("done").putBoolean("named_v2", true).apply()
        }
        // 666TVF (03/11) : nouveau guetteur (sorties TMDB + cri) → un passage tout de suite
        if (!prefs.getBoolean("tmdb_v1", false)) {
            prefs.edit().remove("at").remove("done").remove("found_names").putBoolean("pass_open", false).putBoolean("tmdb_v1", true).apply()
        }
        // 666TVF (13/11) : les films déjà criés sont revérifiés (Clayface criait avant la règle du cinéma)
        if (System.currentTimeMillis() - prefs.getLong("cinema_clean_at", 0L) > 12 * 3_600_000L) {
            runCatching { cleanCinemaOnly() }
            prefs.edit().putLong("cinema_clean_at", System.currentTimeMillis()).apply()
        }
        // 18/12 : toutes les heures, les nouveautés VF des trackers ; un film nouveau → passage tout de suite
        runCatching { trackerTick666() }
        if (System.currentTimeMillis() - prefs.getLong("at", 0L) < INTERVAL_MS) return null
        val names = LinkedHashMap<String, Cand>()
        // 18/12 : d'abord les films passés en VF sur les trackers (YggReborn, C411), comme ceux que David voit sur Flemmix
        essai666?.forEach { names[it] = Cand(it, null) }
        runCatching { trackerCandidates666() }.getOrDefault(emptyList()).forEach { (id, cand) ->
            if (id !in names && names.size < MAX_CANDIDATES) names[id] = cand
        }
        // 666TVF (09/11) : plus de liste de Frank (mis en pause par Hugging Face) : TMDB seulement.
        // 666TVF (03/11) : + les sorties VOD / Blu-ray récentes, sans présélection
        val known = prefs.getStringSet("vf_known", emptySet()).orEmpty()
        val firstTmdb = !prefs.getBoolean("tmdb_baseline", false)
        // 11/12 : premier passage avec la liste horreur → ses vieux films déjà en VF depuis longtemps ne crient pas
        val firstHorror = !prefs.getBoolean("horror_baseline", false)
        runCatching { recentReleases() }.getOrDefault(emptyList()).forEach { (id, cand) ->
            if (id !in known && id !in names && names.size < MAX_CANDIDATES) names[id] = cand
        }
        if (names.isEmpty()) return null
        val list = names.keys.toList()
        val order = PluginOrder666.order.map { it.lowercase() }
        val cavaliers = runCatching { pluginManager.enabledScrapers.first() }.getOrDefault(emptyList())
            .filter { s -> s.id.substringAfterLast(':').lowercase() in order && s.supportsType("movie") && Background666.allowed(s.id) }
            .sortedBy { s -> order.indexOf(s.id.substringAfterLast(':').lowercase()) }
        if (cavaliers.isEmpty()) return null
        // Reprise : un passage mis en pause reprend là où il en était (films déjà vérifiés pas refaits).
        val resuming = prefs.getBoolean("pass_open", false)
        if (!resuming) prefs.edit().putBoolean("pass_open", true).remove("done").remove("found_names").apply()
        val done = prefs.getStringSet("done", emptySet()).orEmpty().toMutableSet()
        val found = prefs.getString("found_names", null)?.split("\n")?.filter { it.isNotBlank() }?.toMutableList() ?: mutableListOf()
        // 01/01 (lot 2, problème 6) : films pas vérifiés parce qu'un cavalier était en panne, et cavaliers morts ce passage-ci
        val missed = LinkedHashSet<String>()
        val retry = prefs.getInt("film_pannes", 0) > 0
        val oldMissed = if (retry) prefs.getStringSet("film_missed", emptySet()).orEmpty() else emptySet()
        val oldBad = prefs.getStringSet("film_bad", emptySet()).orEmpty()
        val down = Down666(strict = retry)
        for (id in list) {
            if (id in done) continue
            // nouvel essai d'un film : seulement les cavaliers qui étaient en panne (les autres ont déjà répondu)
            val toAsk = if (id in oldMissed) cavaliers.filter { it.id in oldBad }.ifEmpty { cavaliers } else cavaliers
            if (down.all(toAsk.map { it.id })) { missed += id; continue }   // plus personne ne répond : on n'insiste pas
            // fiche / liste de flux ouverte ou film lancé : pause, reprise au prochain passage (20 min)
            if (busy()) { save(done, found); return null }
            // VF sûre ; le cri seulement en 1080p / 4K (jamais 720p ni CAM).
            var sure = false
            var complete = true
            var answered = false   // au moins un cavalier a vraiment répondu
            val cry = toAsk.any { scraper ->
                if (busy()) { complete = false; return@any false }
                if (down.skip(scraper.id)) { if (scraper.id in down.bad) complete = false; return@any false }
                val answer = Background666.ask { pluginManager.executeScraperChecked(scraper, id, "movie", null, null) }
                if (!down.note(scraper.id, answer)) complete = false
                if (answer.complete) answered = true
                val res = answer.results
                // 20/12 (Breeder 2026 a crié avec les fichiers du Breeder de 2020) : pas les fichiers d'une autre année
                val year666 = names[id]?.released?.year
                val texts = res.map { r -> listOfNotNull(r.name, r.title).joinToString(" ") }
                    .filterNot { com.nuvio.tv.core.player.StreamAutoPlaySelector.otherYear666(it, year666) }
                // 01/01 (lot 3) : les autres noms du film ne sont demandés que si « French » peut venir du titre
                val titles666 = listOfNotNull(names[id]?.name) + if (texts.any { TitreVf666.doubtful(it) }) Titres666.of(id) else emptySet()
                Groups666.observe(texts, titles666)
                if (texts.any { FrankVf666.announcesVf(it, titles666) }) sure = true
                texts.any { isCryRelease(it, titles666) }
            }
            // 666TVF (13/11) : Clayface a crié en plein cinéma (French-Stream : VF en CAM). Un film étranger
            // encore en salle, sans aucune sortie VOD / Blu-ray : une « VF » en HD n'est qu'un son de salle ou un faux.
            // 01/01/2027 : la vraie 1re sortie (TMDB), pas la date de ressortie → jamais un film d'avant 2025
            if ((cry || sure) && !Anciennete666.filmOk(names[id]?.name, LocalCatalogs666.releaseDate(id))) { done += id; continue }
            if (cry && cinemaOnly(names[id]?.tmdbId ?: 0)) { done += id; continue }
            if ((sure || cry) && (names[id]?.name ?: id) !in found) found += names[id]?.name ?: id
            if (cry) {
                val c = names[id]
                // Premier passage avec les sorties TMDB : ce qui est déjà en VF depuis longtemps ne crie pas
                // (sauf une sortie de la semaine : celle-là, on veut la savoir).
                if (shouldCry(firstTmdb || (firstHorror && id in lastHorrorIds), id in prefs.getStringSet("vf_known", emptySet()).orEmpty(), c?.released, LocalDate.now())) {
                    val poster = c?.poster ?: posterFor(id)
                    addFresh(Found(id, c?.name ?: id, poster))
                    // 666TVF (09/11) : « En VF cette semaine » est maintenant tenu sur la Shield
                    LocalCatalogs666.recordVf(id, "movie", (c?.name ?: id).replace(Regex("""\s*\(\d{4}\)$"""), ""), poster)
                }
                remember(id)
            }
            // « rien trouvé » n'est cru que si tous les cavaliers ont vraiment répondu
            if (cry || (complete && answered)) done += id else missed += id
            if (busy()) { save(done, found); return null }   // pause : reprise au prochain passage
        }
        save(done, found)
        // 01/01 (lot 2) : panne → les films pas vérifiés sont refaits dans 30 min, 1 h, 2 h (pas dans 12 h)
        prefs.edit().putStringSet("film_missed", missed).putStringSet("film_bad", down.bad.toSet()).apply()
        if (missed.isNotEmpty() && postpone("film_pannes", "at", INTERVAL_MS, "${missed.size} film(s) pas pu être vérifiés (${down.why()})", "guetteur des sorties")) return null
        prefs.edit().remove("film_pannes").apply()
        prefs.edit().putLong("at", System.currentTimeMillis()).putInt("last_found", found.size)
            .putBoolean("tmdb_baseline", true).putBoolean("horror_baseline", true).putBoolean("pass_open", false).apply()
        return Run(checked = done.size, found = found)
    }

    /** Les cavaliers qui ne répondent plus du tout pendant un passage : après 3 pannes de suite, on ne les dérange plus. */
    private class Down666(private val strict: Boolean = false) {
        private val row = HashMap<String, Int>()
        private val half = HashMap<String, Int>()
        private var last: String? = null
        /** Ceux qui n'ont pas pu répondre complètement pendant ce passage. */
        val bad = LinkedHashSet<String>()
        /** [strict] (nouvel essai) : une panne partielle toujours là (YggReborn…) suffit, inutile de tout redemander. */
        fun skip(id: String) = (row[id] ?: 0) >= 3 || (strict && (half[id] ?: 0) >= 5)
        fun all(ids: List<String>) = ids.isNotEmpty() && ids.all { skip(it) }
        /** Note la réponse ; vrai si on peut croire ce cavalier. */
        fun note(id: String, r: Reponse666.Reponse): Boolean {
            row[id] = if (r.dead || (!r.sure && r.why?.startsWith("ne répond pas") == true)) (row[id] ?: 0) + 1 else 0
            half[id] = if (r.sure) 0 else (half[id] ?: 0) + 1
            if (!r.sure) bad += id
            if (!r.sure) last = id.substringAfterLast(':').removeSuffix("666") + " : " + (r.why ?: "pas de réponse")
            return r.sure
        }
        fun why() = last ?: "cavalier en panne"
    }

    /** Programme le nouvel essai d'un passage raté. Faux après 3 essais : on reprend le rythme normal. */
    private fun postpone(triesKey: String, atKey: String, interval: Long, what: String, who: String): Boolean {
        val tries = prefs.getInt(triesKey, 0)
        val wait = Reponse666.retryDelay(tries)
        if (wait == null) { Announce666.log(context, "⚠ Guetteur : $what · toujours en panne, on réessaie au prochain passage normal", who); return false }
        prefs.edit().putInt(triesKey, tries + 1).putLong(atKey, System.currentTimeMillis() - interval + wait).apply()
        Announce666.log(context, "⚠ Guetteur : $what · nouvel essai dans ${if (wait < 3_600_000L) "30 min" else "${wait / 3_600_000L} h"}", who)
        return true
    }

    private fun addFresh(f: Found) {
        val list = (pendingFresh() + f).distinctBy { "${it.imdbId}|${it.season}" }
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.imdbId).put("name", it.name).put("poster", it.poster ?: "").put("ple", it.ple).put("season", it.season)) }
        prefs.edit().putString("fresh", arr.toString()).apply()
    }

    /** Films trouvés en VF à crier maintenant (vidé à la lecture). */
    fun takePendingFresh(): List<Found> {
        val list = pendingFresh()
        if (list.isNotEmpty()) prefs.edit().remove("fresh").apply()
        return list
    }

    private fun pendingFresh(): List<Found> = runCatching {
        val arr = JSONArray(prefs.getString("fresh", "[]"))
        (0 until arr.length()).map { i -> arr.getJSONObject(i).let { Found(it.getString("id"), it.optString("name"), it.optString("poster").ifBlank { null }, it.optBoolean("ple"), it.optInt("season", 0)) } }
    }.getOrDefault(emptyList())

    // ---------- 666TVF (09/11) : dernier recours du moteur VF de Frank ----------

    /**
     * Les titres des listes VF que ni les plateformes ni French-Stream n'ont confirmés : le 1er
     * cavalier cherche, en douce (jamais pendant un film). Une release VF sûre (TRUEFRENCH, VFF,
     * FRENCH…, jamais CAM) → le titre est confirmé en VF. 15 titres par passage.
     */
    suspend fun vfStreamPass(busy: () -> Boolean) {
        val todo = VfCheck666.pendingStreamChecks(15)
        if (todo.isEmpty()) return
        val order = PluginOrder666.order.map { it.lowercase() }
        val all = runCatching { pluginManager.enabledScrapers.first() }.getOrDefault(emptyList())
            .filter { s -> s.id.substringAfterLast(':').lowercase() in order && Background666.allowed(s.id) }
            .sortedBy { s -> order.indexOf(s.id.substringAfterLast(':').lowercase()) }
        val down = Down666(strict = true)
        for ((imdb, type) in todo) {
            if (busy()) return
            val tv = type == "series"
            // 01/01 (lot 2) : le 1er cavalier ; s'il n'est pas réglé ou mort depuis plus d'un jour, le suivant
            var got: Reponse666.Reponse? = null
            for (scraper in all.filter { it.supportsType(if (tv) "tv" else "movie") }) {
                if (down.skip(scraper.id)) return   // plus rien ne répond : les titres restent à vérifier
                if (busy()) return
                val a = Background666.ask {
                    pluginManager.executeScraperChecked(scraper, imdb, if (tv) "tv" else "movie", if (tv) 1 else null, if (tv) 1 else null)
                }
                got = a
                down.note(scraper.id, a)
                if (a.complete || !a.sure) break
            }
            val answer = got ?: return
            if (!answer.complete && busy()) return
            val texts = answer.results.map { r -> listOfNotNull(r.name, r.title).joinToString(" ") }
            // 30/12 (Cat Cam) : les noms du film ne sont demandés que si un « CAM » est vu
            // 01/01 (lot 3) : ou si « French » peut venir du titre
            val titles = if (!tv && texts.any { VfCheck666.CAM_RELEASE.containsMatchIn(it) || TitreVf666.doubtful(it) }) Titres666.of(imdb) else emptySet()
            Groups666.observe(texts, titles)
            if (texts.any { FrankVf666.announcesVf(it, titles) && !VfCheck666.CAM_RELEASE.containsMatchIn(TitreCam666.without(it, titles, VfCheck666.CAM_RELEASE)) }) VfCheck666.confirm(imdb)
            // 22/11 : le cavalier a répondu sans aucune release VF → une VF « plateforme » à confirmer sort des listes
            // 01/01 (lot 2, problème 6) : … mais seulement s'il a VRAIMENT répondu ; sinon on revérifie plus tard
            else if (answer.complete) VfCheck666.refute(imdb)
            else { VfCheck666.streamPostponed(imdb, type); continue }
            VfCheck666.streamChecked(imdb, type)
        }
    }

    // ---------- 01/01/2027 (problème 17) : les VF confirmées, revérifiées tous les 30 jours ----------

    /** Quelques titres par passage, en douce. Règles : [Perime666]. Ne touche à aucun enregistrement. */
    suspend fun perimePass(busy: () -> Boolean) {
        val day = LocalDate.now().toString()
        var today = if (prefs.getString("perime_day", null) == day) prefs.getInt("perime_n", 0) else 0
        for (imdb in VfCheck666.stale(Perime666.PER_PASS)) {
            if (busy() || today >= Perime666.PER_DAY) return
            today++
            prefs.edit().putString("perime_day", day).putInt("perime_n", today).apply()
            val verdict = if (LocalCatalogs666.isWatched(imdb)) Perime666.Verdict.VF else recheck(imdb, busy) ?: return
            val done = VfCheck666.rechecked(imdb, verdict)
            if (done == Perime666.Suite.RETIRER) {
                LocalCatalogs666.removeVf(imdb)
                if (AutoRecord666.reopenFilm(context, imdb))
                    prefs.edit().putStringSet("vf_known", prefs.getStringSet("vf_known", emptySet()).orEmpty() - imdb).apply()
                Announce666.log(context, "VF retirée ($imdb) : deux vérifications complètes sans VF, à 7 jours d'écart. Elle reviendra si une VF sort.", "guetteur des sorties")
            }
        }
    }

    /** Tous les cavaliers sur un titre. Null : interrompu (un film est lancé), on refera. */
    private suspend fun recheck(imdb: String, busy: () -> Boolean): Perime666.Verdict? {
        val f = VfCheck666.fiche(imdb) ?: return Perime666.Verdict.INCOMPLET
        if (f.platform) return Perime666.Verdict.VF   // toujours sur une grande plateforme qui double
        val type = if (f.series) "tv" else "movie"
        val order = PluginOrder666.order.map { it.lowercase() }
        fun mine(l: List<com.nuvio.tv.domain.model.ScraperInfo>) = l.filter { it.id.substringAfterLast(':').lowercase() in order && it.supportsType(type) }
        // un cavalier mis en pause par le Docteur Frank compte comme « n'a pas répondu »
        val installed = mine(runCatching { pluginManager.scrapers.first() }.getOrDefault(emptyList()))
        if (installed.any { Docteur666.isPaused(context, it.id) }) return Perime666.Verdict.INCOMPLET
        // StreamFusion en dernier : il n'accepte que de rares questions
        val all = mine(runCatching { pluginManager.enabledScrapers.first() }.getOrDefault(emptyList())).sortedBy { if (Background666.allowed(it.id)) 0 else 1 }
        // une série : le 1er épisode et le dernier diffusé, sans VF tous les deux
        val eps: List<Pair<Int?, Int?>> = if (!f.series) listOf(null to null)
            else listOfNotNull<Pair<Int?, Int?>>(1 to 1, f.lastSeason?.let { it to f.lastEpisode }).distinct()
        val titles = if (f.series) emptySet() else Titres666.of(imdb)
        val avis = ArrayList<Perime666.Avis>()
        var expected = 0
        for ((s, e) in eps) for (c in all) {
            if (busy()) return null
            // StreamFusion : une seule question par titre (le dernier épisode), il bloque si on insiste
            if (!Background666.allowed(c.id) && (s to e) != eps.last()) continue
            expected++
            if (!Background666.allowed(c.id) && !Background666.takeRare(c.id, "perime:$imdb:$s:$e")) continue
            val a = Background666.ask { pluginManager.executeScraperChecked(c, imdb, type, s, e) }
            if (a.why == "pas réglé") { expected--; continue }   // jamais configuré : il ne compte pas
            val texts = a.results.filterNot { it.name?.contains("diagnostic", ignoreCase = true) == true }.map { r -> listOfNotNull(r.name, r.title).joinToString(" ") }
            val vf = texts.any { FrankVf666.episodeVf(it, titles) && !VfCheck666.CAM_RELEASE.containsMatchIn(TitreCam666.without(it, titles, VfCheck666.CAM_RELEASE)) }
            avis += Perime666.Avis(vf, texts.any { it.contains("VF ?") }, a.complete)
            if (vf) return Perime666.Verdict.VF   // un incomplet n'arrête rien : un autre peut encore montrer la VF
        }
        return Perime666.verdict(avis, expected)
    }

    // ---------- 666TVF (07/11) : le guetteur séries ----------

    /**
     * Toutes les 12 h : les séries qui démarrent ou reprennent une saison (TMDB, 45 derniers jours),
     * que tu ne suis pas encore (les tiennes, c'est la cloche du calendrier). L'épisode 1 de la saison
     * en VF sûre 1080p / 4K → cri + bannière « 📺 », une fois par saison.
     */
    suspend fun seriesPass(busy: () -> Boolean) {
        if (System.currentTimeMillis() - prefs.getLong("series_at", 0L) < INTERVAL_MS) return
        val today = LocalDate.now()
        val followed = runCatching { calendarRepository.get().followedSeriesIds() }.getOrDefault(emptySet())
        val known = prefs.getStringSet("series_known", emptySet()).orEmpty()
        val firstPass = !prefs.getBoolean("series_baseline", false)
        val cands = runCatching { recentSeasons(today) }.getOrDefault(emptyList())
            .filter { it.imdbId.lowercase() !in followed && seasonKey(it) !in known }
        val order = PluginOrder666.order.map { it.lowercase() }
        val cavaliers = runCatching { pluginManager.enabledScrapers.first() }.getOrDefault(emptyList())
            .filter { s -> s.id.substringAfterLast(':').lowercase() in order && s.supportsType("tv") && Background666.allowed(s.id) }
            .sortedBy { s -> order.indexOf(s.id.substringAfterLast(':').lowercase()) }
        if (cavaliers.isEmpty()) return
        val done = prefs.getStringSet("series_done", emptySet()).orEmpty().toMutableSet()
        var missed = 0
        val down = Down666(strict = prefs.getInt("series_pannes", 0) > 0)
        for (c in cands) {
            val key = seasonKey(c)
            if (key in done) continue
            if (down.all(cavaliers.map { it.id })) { missed++; continue }
            var complete = true
            var answered = false
            if (busy()) { prefs.edit().putStringSet("series_done", done).apply(); return }   // reprise au prochain tour
            val cry = cavaliers.any { scraper ->
                if (busy()) return@any false
                if (down.skip(scraper.id)) { if (scraper.id in down.bad) complete = false; return@any false }
                val answer = Background666.ask { pluginManager.executeScraperChecked(scraper, c.imdbId, "tv", c.season, 1) }
                if (!down.note(scraper.id, answer)) complete = false
                if (answer.complete) answered = true
                val res = answer.results
                res.any { r -> isSeriesCryRelease(listOfNotNull(r.name, r.title).joinToString(" "), c.season, listOf(c.name)) }
            }
            if (busy()) { prefs.edit().putStringSet("series_done", done).apply(); return }
            if (cry) {
                if (shouldCry(firstPass, false, c.seasonStart, today)) {
                    addFresh(Found(c.imdbId, c.name, c.poster, season = c.season))
                    LocalCatalogs666.recordVf(c.imdbId, "series", c.name, c.poster)
                    Announce666.log(context, "📺 Guetteur séries : ${c.name} saison ${c.season} en VF", "guetteur des séries")
                }
                rememberSeason(key)
            }
            if (cry || (complete && answered)) done += key else missed++
        }
        if (missed > 0) {
            prefs.edit().putStringSet("series_done", done).apply()
            if (postpone("series_pannes", "series_at", INTERVAL_MS, "$missed série(s) pas pu être vérifiées (${down.why()})", "guetteur des séries")) return
        }
        prefs.edit().remove("series_pannes").apply()
        prefs.edit().putLong("series_at", System.currentTimeMillis()).putBoolean("series_baseline", true)
            .remove("series_done").apply()
    }

    data class SeasonCand(val imdbId: String, val name: String, val poster: String?, val season: Int, val seasonStart: LocalDate?)

    private fun seasonKey(c: SeasonCand) = "${c.imdbId.lowercase()}:${c.season}"

    private fun rememberSeason(key: String) {
        val k = prefs.getStringSet("series_known", emptySet()).orEmpty()
        prefs.edit().putStringSet("series_known", (k.toList() + key).takeLast(800).toSet()).apply()
    }

    /** Séries avec un épisode diffusé ces 45 derniers jours, dont la saison en cours a démarré dans ce délai. */
    private suspend fun recentSeasons(today: LocalDate): List<SeasonCand> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val key = BuildConfig.TMDB_API_KEY
        if (key.isBlank()) return@withContext emptyList()
        val from = today.minusDays(SERIES_WINDOW_DAYS)
        val ids = LinkedHashSet<Int>()
        for (page in 1..3) {
            val url = "https://api.themoviedb.org/3/discover/tv?api_key=$key&language=fr-FR&air_date.gte=$from&air_date.lte=$today" +
                "&without_genres=10762%2C10763%2C10764%2C10766%2C10767%2C99&sort_by=popularity.desc&include_adult=false&page=$page"
            val raw = Http666.get(url, 20_000) ?: continue
            runCatching {
                val arr = JSONObject(raw).optJSONArray("results")
                if (arr != null) for (i in 0 until arr.length()) arr.optJSONObject(i)?.optInt("id")?.takeIf { it > 0 }?.let { ids += it }
            }
        }
        ids.take(MAX_SERIES_CANDIDATES).mapNotNull { id ->
            val raw = Http666.get("https://api.themoviedb.org/3/tv/$id?api_key=$key&language=fr-FR&append_to_response=external_ids", 15_000)
                ?: return@mapNotNull null
            runCatching { parseSeason(raw, today) }.getOrNull()
        }
    }

    // ---------- 666TVF (04/11) : les PLE de la WWE (Survivor Series, Royal Rumble, WrestleMania…) ----------

    /**
     * Toutes les 2 h : les PLE WWE / NXT sortis ces 4 derniers jours (TMDB les range comme des films)
     * sont vérifiés par les cavaliers. VF sûre en 1080p / 4K → cri + bannière « 🤼 », une fois par PLE,
     * et enregistrement auto en bas comme un film. Rien du tout s'il n'y a pas de PLE cette semaine.
     */
    suspend fun plePass(busy: () -> Boolean) {
        if (System.currentTimeMillis() - prefs.getLong("ple_at", 0L) < PLE_INTERVAL_MS) return
        val today = LocalDate.now()
        val window = pleCalendar().filter { inPleWindow(it.released, today) }
        val known = prefs.getStringSet("vf_known", emptySet()).orEmpty()
        // 01/12 : un PLE est connu sous son id IMDb ou, tant que TMDB n'en a pas, sous « tmdb:… »
        val todo = window.filter { it.imdbId !in known && "tmdb:${it.tmdbId}" !in known }
        // 01/12 (Survivor Series jamais crié, sans aucune trace) : une ligne par jour et par PLE dans le
        // Necronomicon, même quand il n'y a encore rien, pour qu'on sache que le guetteur l'a cherché
        if (todo.isNotEmpty()) {
            val order = PluginOrder666.order.map { it.lowercase() }
            val cavaliers = runCatching { pluginManager.enabledScrapers.first() }.getOrDefault(emptyList())
                .filter { s -> s.id.substringAfterLast(':').lowercase() in order && s.supportsType("movie") && Background666.allowed(s.id) }
                .sortedBy { s -> order.indexOf(s.id.substringAfterLast(':').lowercase()) }
            if (cavaliers.isEmpty()) return
            val down = Down666()
            var missed = 0
            for (p in todo) {
                if (busy()) return   // reprise au prochain tour (20 min), ple_at pas mis à jour
                var complete = true
                var answered = false
                val cry = cavaliers.any { scraper ->
                    if (busy()) { complete = false; return@any false }
                    val answer = Background666.ask { pluginManager.executeScraperChecked(scraper, p.imdbId, "movie", null, null) }
                    if (!down.note(scraper.id, answer)) complete = false
                    if (answer.complete) answered = true
                    val res = answer.results
                    res.any { r -> isCryRelease(listOfNotNull(r.name, r.title).joinToString(" "), listOf(p.title)) }
                }
                val day = LocalDate.now().toString()
                if (!answered) complete = false
                if (!cry && !complete) { if (busy()) return; missed++ }
                if (!cry && complete && prefs.getString("ple_log_${p.tmdbId}", null) != day) {
                    prefs.edit().putString("ple_log_${p.tmdbId}", day).apply()
                    Announce666.log(context, "🤼 Guetteur : ${p.title} cherché, pas encore de VF 1080p (on recommence toutes les 2 h)", "guetteur des PLE")
                }
                if (cry) {
                    LocalCatalogs666.recordVf(p.imdbId, "movie", p.title, p.poster)
                    addFresh(Found(p.imdbId, p.title, p.poster, ple = true))
                    remember(p.imdbId); remember("tmdb:${p.tmdbId}")
                    Announce666.log(context, "🤼 Guetteur : ${p.title} trouvé en VF", "guetteur des PLE")
                }
            }
            if (missed > 0 && postpone("ple_pannes", "ple_at", PLE_INTERVAL_MS, "$missed PLE pas pu être vérifiés (${down.why()})", "guetteur des PLE")) return
            prefs.edit().remove("ple_pannes").apply()
        }
        prefs.edit().putLong("ple_at", System.currentTimeMillis()).apply()
    }

    data class Ple(val imdbId: String, val title: String, val released: LocalDate?, val poster: String?, val tmdbId: Int = 0)

    /** Les PLE de l'année (TMDB), gardés 24 h. */
    private suspend fun pleCalendar(): List<Ple> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val cachedAt = prefs.getLong("ple_cal2_at", 0L)
        if (System.currentTimeMillis() - cachedAt < 24L * 3600 * 1000) readPleCache()?.let { return@withContext it }
        val key = BuildConfig.TMDB_API_KEY
        if (key.isBlank()) return@withContext readPleCache().orEmpty()
        val year = LocalDate.now().year
        val seen = LinkedHashMap<Int, TmdbRelease>()
        for (q in PLE_QUERIES) {
            val url = "https://api.themoviedb.org/3/search/movie?api_key=$key&language=fr-FR&include_adult=false" +
                "&year=$year&query=" + java.net.URLEncoder.encode(q, "UTF-8")
            val raw = Http666.get(url, 15_000) ?: continue
            parseDiscover(raw).filter { isPleTitle(it.title) }.forEach { seen.putIfAbsent(it.tmdbId, it) }
        }
        val idCache = context.getSharedPreferences("666tv_guetteur_ids", Context.MODE_PRIVATE)
        val list = seen.values.mapNotNull { r ->
            val imdb = idCache.getString(r.tmdbId.toString(), null) ?: Http666.get(
                "https://api.themoviedb.org/3/movie/${r.tmdbId}/external_ids?api_key=$key", 15_000
            )?.let { runCatching { JSONObject(it).optString("imdb_id") }.getOrNull() }
                ?.takeIf { it.startsWith("tt") }?.also { idCache.edit().putString(r.tmdbId.toString(), it).apply() }
            // 01/12 : un PLE tout neuf n'a souvent pas encore d'id IMDb sur TMDB (il était oublié) :
            // on le cherche alors par son id TMDB (Comet666 ≥ 1.1.44 cherche par le titre)
            Ple(imdb ?: "tmdb:${r.tmdbId}", r.title, r.released, r.poster, r.tmdbId)
        }
        if (list.isNotEmpty()) {
            val arr = JSONArray()
            list.forEach { arr.put(JSONObject().put("id", it.imdbId).put("t", it.title).put("d", it.released?.toString() ?: "").put("p", it.poster ?: "").put("tm", it.tmdbId)) }
            prefs.edit().putString("ple_cal2", arr.toString()).putLong("ple_cal2_at", System.currentTimeMillis()).apply()
        }
        list.ifEmpty { readPleCache().orEmpty() }
    }

    private fun readPleCache(): List<Ple>? = runCatching {
        val arr = JSONArray(prefs.getString("ple_cal2", null) ?: return null)
        (0 until arr.length()).map { i ->
            arr.getJSONObject(i).let { Ple(it.getString("id"), it.optString("t"), runCatching { LocalDate.parse(it.optString("d")) }.getOrNull(), it.optString("p").ifBlank { null }, it.optInt("tm", 0)) }
        }
    }.getOrNull()

    /** 666TVF (04/11) : l'affiche du film pour la bannière, quand Frank ne l'a pas donnée. */
    private suspend fun posterFor(imdbId: String): String? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val key = BuildConfig.TMDB_API_KEY
        if (key.isBlank()) return@withContext null
        val raw = Http666.get("https://api.themoviedb.org/3/find/$imdbId?api_key=$key&external_source=imdb_id", 15_000) ?: return@withContext null
        runCatching {
            JSONObject(raw).optJSONArray("movie_results")?.optJSONObject(0)?.optString("poster_path")
                ?.takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/w342$it" }
        }.getOrNull()
    }

    private fun remember(id: String) {
        val k = prefs.getStringSet("vf_known", emptySet()).orEmpty()
        prefs.edit().putStringSet("vf_known", (k.toList() + id).takeLast(2000).toSet()).apply()
    }

    /** 11/12 : les films (imdb) venus de la liste horreur au dernier passage. */
    private var lastHorrorIds: Set<String> = emptySet()

    /** Sorties VOD / Blu-ray des 75 derniers jours (France puis USA), les plus vues d'abord. */
    /**
     * 18/12 (French-Stream retiré) : toutes les heures, Comet666 lit les dernières sorties de films sur YggReborn et
     * C411 (mode « news666 ») ; TrackerNews666 garde la VF sûre en 1080p / 4K de cette année et de l'an dernier.
     */
    private suspend fun trackerTick666() {
        if (System.currentTimeMillis() - prefs.getLong("tracker_at", 0L) < TRACKER_EVERY_MS) return
        prefs.edit().putLong("tracker_at", System.currentTimeMillis()).apply()
        val comet = pluginManager.enabledScrapers.first().firstOrNull { it.id.substringAfterLast(':').lowercase() == "comet666" } ?: return
        val res = withTimeoutOrNull(90_000) {
            runCatching { Background666.paced { pluginManager.executeScraper(comet, "news666", "movie", null, null) } }.getOrNull()
        }.orEmpty()
        val releases = res.mapNotNull { r -> r.title?.lineSequence()?.firstOrNull()?.takeIf { it.isNotBlank() } }
        val fresh = TrackerNews666.save(releases)
        if (fresh.isNotEmpty()) prefs.edit().remove("at").apply()   // nouveau film en VF : on vérifie tout de suite
    }

    /** Les films VF des trackers → fiche TMDB (titre exact, cette année ou l'an dernier) → IMDb. */
    private suspend fun trackerCandidates666(): List<Pair<String, Cand>> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val key = BuildConfig.TMDB_API_KEY
        if (key.isBlank()) return@withContext emptyList()
        val today = LocalDate.now()
        val idCache = context.getSharedPreferences("666tv_guetteur_ids", Context.MODE_PRIVATE)
        TrackerNews666.latest(MAX_TRACKER).mapNotNull { item ->
            val q = java.net.URLEncoder.encode(item.title, "UTF-8")
            // 19/12 (Cat Cam : « 2025 » dans le nom de la release, sortie 2026 chez TMDB) : avec l'année, puis sans
            var results: JSONArray? = null
            var tmdbId: Int? = null
            for (yearPart in listOfNotNull(item.year?.let { "&year=$it" }, "").distinct()) {
                val raw = Http666.get("https://api.themoviedb.org/3/search/movie?api_key=$key&language=fr-FR&query=$q$yearPart", 15_000) ?: continue
                results = runCatching { JSONObject(raw).optJSONArray("results") }.getOrNull()
                tmdbId = VfCheck666.pickTmdb(results, item.title, false, Anciennete666.MIN_YEAR, today.toString())
                if (tmdbId != null) break
            }
            val tid: Int = tmdbId ?: return@mapNotNull null
            val found = results
            val o = (0 until (found?.length() ?: 0)).mapNotNull { found?.optJSONObject(it) }.firstOrNull { it.optInt("id") == tid }
            // 19/12 : mêmes exclusions que les listes TMDB du guetteur : zéro romance (26/11), ni documentaire,
            // ni téléfilm, ni animation
            if (excludedGenres666(o?.optJSONArray("genre_ids"))) return@mapNotNull null
            val poster = o?.optString("poster_path")?.takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/w342$it" }
            val released = o?.optString("release_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val imdb = idCache.getString(tid.toString(), null) ?: Http666.get(
                "https://api.themoviedb.org/3/movie/$tid/external_ids?api_key=$key", 15_000
            )?.let { runCatching { JSONObject(it).optString("imdb_id") }.getOrNull() }
                ?.takeIf { it.startsWith("tt") }?.also { idCache.edit().putString(tid.toString(), it).apply() }
                // 20/12 (Soy → Bloodline 2018) : l'IMDb doit être du même film (même année à ±1)
                ?.takeIf { VfCheck666.imdbYearOk(it, released?.year) }
            val name = o?.optString("title")?.takeIf { it.isNotBlank() } ?: item.title
            imdb?.let { it to Cand(name + (item.year?.let { y -> " ($y)" } ?: ""), poster, released, tid) }
        }
    }

    private suspend fun recentReleases(): List<Pair<String, Cand>> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val key = BuildConfig.TMDB_API_KEY
        if (key.isBlank()) return@withContext emptyList()
        val today = LocalDate.now()
        val from = today.minusDays(75)
        val seen = LinkedHashMap<Int, TmdbRelease>()
        for (region in listOf("FR", "US")) for (page in 1..2) {
            val url = "https://api.themoviedb.org/3/discover/movie?api_key=$key&language=fr-FR&region=$region" +
                "&with_release_type=4%7C5&release_date.gte=$from&release_date.lte=$today" +
                "&without_genres=99%2C10770%2C10749%2C16&sort_by=popularity.desc&include_adult=false&page=$page"
            val raw = Http666.get(url, 20_000) ?: continue
            parseDiscover(raw).forEach { seen.putIfAbsent(it.tmdbId, it) }
        }
        // 666TVF (08/11) : + les films encore au cinéma ou sortis en salle ces 5 derniers mois. L'Odyssée
        // est passé en HDLight VF avant sa sortie VOD (17/11) : il n'était pas surveillé. Le cri garde ses
        // règles (VF sûre, 1080p / 4K, jamais de CAM / TS / MD).
        val vod = seen.values.take(MAX_TMDB).toList()
        val cinema = LinkedHashMap<Int, TmdbRelease>()
        val cinemaFrom = today.minusDays(CINEMA_WINDOW_DAYS)
        for (region in listOf("FR", "US")) {
            val url = "https://api.themoviedb.org/3/discover/movie?api_key=$key&language=fr-FR&region=$region" +
                "&with_release_type=2%7C3&release_date.gte=$cinemaFrom&release_date.lte=$today" +
                "&without_genres=99%2C10770%2C10749%2C16&sort_by=popularity.desc&include_adult=false&page=1"
            val raw = Http666.get(url, 20_000) ?: continue
            parseDiscover(raw).forEach { if (it.tmdbId !in seen) cinema.putIfAbsent(it.tmdbId, it) }
        }
        // 11/12 (David : « Crawlers n'a pas crié, Spider Island non plus », vus sur Flemmix le matin) : les petits
        // films d'horreur ne sont jamais dans les 40 plus populaires du mois → une recherche à part, horreur
        // seulement (sa priorité), sorties numériques ET salles récentes, États-Unis, Royaume-Uni et France.
        val horror = LinkedHashMap<Int, TmdbRelease>()
        for (region in listOf("US", "GB", "FR")) for ((types, fromDay) in listOf("4%7C5" to from, "2%7C3" to cinemaFrom)) for (page in 1..2) {
            val url = "https://api.themoviedb.org/3/discover/movie?api_key=$key&language=fr-FR&region=$region" +
                "&with_release_type=$types&release_date.gte=$fromDay&release_date.lte=$today&with_genres=27" +
                "&without_genres=99%2C10770%2C10749%2C16&sort_by=popularity.desc&include_adult=false&page=$page"
            val raw = Http666.get(url, 20_000) ?: continue
            parseDiscover(raw).forEach { if (it.tmdbId !in seen && it.tmdbId !in cinema) horror.putIfAbsent(it.tmdbId, it) }
        }
        val idCache = context.getSharedPreferences("666tv_guetteur_ids", Context.MODE_PRIVATE)
        val horrorTmdb = horror.values.take(MAX_HORROR).map { it.tmdbId }.toSet()
        // 16/12 (David : « The Game de 98 avec Michael Douglas qui crie VF ») : les ressorties (4K, nouvelle édition)
        // de vieux films sont dans les sorties numériques / Blu-ray du mois → seulement les films de 2025 et après.
        (vod + horror.values.take(MAX_HORROR) + cinema.values.take(MAX_CINEMA)).filter { isNewFilm666(it.year) }.mapNotNull { r ->
            val imdb = idCache.getString(r.tmdbId.toString(), null) ?: Http666.get(
                "https://api.themoviedb.org/3/movie/${r.tmdbId}/external_ids?api_key=$key", 15_000
            )?.let { runCatching { JSONObject(it).optString("imdb_id") }.getOrNull() }
                ?.takeIf { it.startsWith("tt") }?.also { idCache.edit().putString(r.tmdbId.toString(), it).apply() }
            imdb?.let { it to Cand(r.title + (r.year?.let { y -> " ($y)" } ?: ""), r.poster, r.released, r.tmdbId) }
        }.also { l -> lastHorrorIds = l.filter { it.second.tmdbId in horrorTmdb }.map { it.first }.toSet() }
    }

    /**
     * Retire de « En VF cette semaine », de l'attente d'enregistrement et des verdicts VF les films
     * étrangers encore seulement au cinéma (faux cris d'avant la règle). Ils reviendront d'eux-mêmes
     * quand une vraie VF sortira (ils ne sont plus « connus » du guetteur).
     */
    private suspend fun cleanCinemaOnly() {
        val key = BuildConfig.TMDB_API_KEY.takeIf { it.isNotBlank() } ?: return
        LocalCatalogs666.foundMovieIds().forEach { imdb ->
            val raw = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                Http666.get("https://api.themoviedb.org/3/find/$imdb?external_source=imdb_id&api_key=$key", 15_000)
            } ?: return@forEach
            val tmdbId = runCatching { JSONObject(raw).optJSONArray("movie_results")?.optJSONObject(0)?.optInt("id") ?: 0 }.getOrDefault(0)
            if (tmdbId > 0 && cinemaOnly(tmdbId)) {
                LocalCatalogs666.removeVf(imdb)
                AutoRecord666.removeFilm(context, imdb)
                VfCheck666.forget(imdb)
                val k = prefs.getStringSet("vf_known", emptySet()).orEmpty()
                prefs.edit().putStringSet("vf_known", k - imdb).apply()
            }
        }
    }

    /** Vrai si le film (TMDB) est encore seulement au cinéma (pas de sortie numérique) : pas de cri. */
    private suspend fun cinemaOnly(tmdbId: Int): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val key = BuildConfig.TMDB_API_KEY
        if (tmdbId <= 0 || key.isBlank()) return@withContext false
        val raw = Http666.get("https://api.themoviedb.org/3/movie/$tmdbId?api_key=$key&append_to_response=release_dates", 15_000)
            ?: return@withContext false
        runCatching {
            val o = JSONObject(raw)
            val dates = mutableListOf<RelDate>()
            val arr = o.optJSONObject("release_dates")?.optJSONArray("results") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val list = c.optJSONArray("release_dates") ?: continue
                for (j in 0 until list.length()) {
                    val d = list.optJSONObject(j) ?: continue
                    val day = runCatching { LocalDate.parse(d.optString("release_date").take(10)) }.getOrNull() ?: continue
                    dates += RelDate(c.optString("iso_3166_1"), d.optInt("type"), day)
                }
            }
            isCinemaOnly(o.optString("original_language"), dates, LocalDate.now())
        }.getOrDefault(false)
    }

    private fun save(done: Set<String>, found: List<String>) {
        prefs.edit().putStringSet("done", done).putString("found_names", found.joinToString("\n")).apply()
    }

    data class RelDate(val region: String, val type: Int, val date: LocalDate)

    data class TmdbRelease(val tmdbId: Int, val title: String, val year: String?, val poster: String?, val released: LocalDate? = null)

    companion object {
        /** Règle pure (testée) — 19/12 : romance, documentaire, téléfilm ou animation → jamais de cri. */
        fun excludedGenres666(genreIds: JSONArray?): Boolean {
            if (genreIds == null) return false
            val banned = setOf(10749, 99, 10770, 16)
            val ids = (0 until genreIds.length()).map { genreIds.optInt(it) }
            if (ids.any { it in banned }) return true
            // 23/12 (David : « pas de drame », Le Sucre de la vie) : drame pur écarté ; un drame qui est aussi
            // horreur, thriller, crime, SF, fantastique, mystère, action, aventure ou guerre reste
            return 18 in ids && ids.none { it in DRAMA_KEEP }
        }
        private val DRAMA_KEEP = setOf(27, 53, 80, 878, 14, 9648, 28, 12, 10752)

        const val INTERVAL_MS = 12L * 3600 * 1000
        const val MAX_CANDIDATES = 170   // 11/12 : + la liste horreur ; 18/12 : + les nouveautés des trackers
        const val MAX_TRACKER = 30
        const val TRACKER_EVERY_MS = 3_600_000L
        const val MAX_TMDB = 40
        const val MAX_CINEMA = 20
        const val MAX_HORROR = 80
        const val CINEMA_WINDOW_DAYS = 150L

        private val HD = Regex("""(?i)(?<![0-9])(1080[pi]?|2160p|4k|uhd)(?![0-9])|\bhd[ ._-]?light\b""")
        private val LOW = Regex("""(?i)(?<![0-9])(720p|576p|480p|360p)(?![0-9])|\b(cam|hdcam|camrip|ts|telesync|hdts|tc|hdtc|telecine|md|scr|screener|dvdscr)\b|""" + TitreCam666.RARES)

        /** Règle pure (testée) : release qui fait crier — VF sûre, 1080p ou 4K (HDLight compris), pas de 720p ni de CAM. */
        fun isCryRelease(text: String?, titles: Collection<String> = emptyList()): Boolean =
            FrankVf666.announcesVf(text, titles) && HD.containsMatchIn(text!!) &&
                // 30/12 (Cat Cam) : le « Cam » du titre n'est pas une version cinéma
                !LOW.containsMatchIn(TitreCam666.without(text, titles, LOW))

        /** Lecture de /discover/movie (testée sans org.json réel : appelée seulement sur la Shield). */
        /** Règle pure (testée) — 16/12 : film de 2025 ou après (année inconnue : gardé). */
        fun isNewFilm666(year: String?): Boolean = Anciennete666.filmOk(year?.toIntOrNull())

        fun parseDiscover(raw: String): List<TmdbRelease> = runCatching {
            val arr = JSONObject(raw).optJSONArray("results") ?: return emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                if (excludedGenres666(o.optJSONArray("genre_ids"))) return@mapNotNull null   // 23/12 : drame pur
                val title = o.optString("title").ifBlank { return@mapNotNull null }
                TmdbRelease(
                    o.optInt("id").takeIf { it > 0 } ?: return@mapNotNull null,
                    title,
                    o.optString("release_date").take(4).takeIf { it.length == 4 },
                    o.optString("poster_path").takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/w342$it" },
                    runCatching { LocalDate.parse(o.optString("release_date")) }.getOrNull()
                )
            }
        }.getOrDefault(emptyList())

        /**
         * Règle pure (testée) : un film trouvé en VF crie-t-il ? Jamais deux fois. Au tout premier
         * passage, seulement une sortie des 7 derniers jours (le reste est en VF depuis longtemps).
         */
        fun shouldCry(firstPass: Boolean, alreadyKnown: Boolean, released: LocalDate?, today: LocalDate): Boolean =
            !alreadyKnown && (!firstPass || (released != null && !released.isAfter(today) && !released.isBefore(today.minusDays(7))))

        private val CINEMA_REGIONS = setOf("FR", "BE", "CH", "CA", "US")

        /**
         * Règle pure (testée) : film étranger sorti en salle (France, Belgique, Suisse, Québec, USA) sans
         * aucune sortie VOD / Blu-ray (types 4 et 5) dans ces pays → encore au cinéma, une VF en HD est
         * impossible (son de salle ou faux) : pas de cri. Les films français gardent leurs propres règles.
         */
        fun isCinemaOnly(originalLanguage: String?, dates: List<RelDate>, today: LocalDate): Boolean {
            if (originalLanguage.equals("fr", ignoreCase = true)) return frenchStillInCinema(dates, today)
            val here = dates.filter { it.region.uppercase() in CINEMA_REGIONS && !it.date.isAfter(today) }
            if (here.any { it.type == 4 || it.type == 5 }) return false
            return here.any { it.type == 2 || it.type == 3 }
        }

        /**
         * Règle pure (testée) — 23/12 (Kraken : le film français de Chabane est en salle depuis le 30/09, le
         * guetteur a crié et enregistré le Kraken russe de 2026 doublé) : un film français sorti en salle en
         * France ou en Belgique depuis moins de 4 mois (fenêtre légale avant la VOD), sans sortie VOD /
         * Blu-ray connue, n'a pas encore de vrai fichier : une « VF » trouvée est un homonyme.
         */
        fun frenchStillInCinema(dates: List<RelDate>, today: LocalDate): Boolean {
            val here = dates.filter { it.region.uppercase() in setOf("FR", "BE") && !it.date.isAfter(today) }
            if (here.any { it.type == 4 || it.type == 5 }) return false
            return here.any { (it.type == 2 || it.type == 3) && !it.date.isBefore(today.minusMonths(4)) }
        }

        /** 23/12 : le film (id IMDb) est-il encore seulement au cinéma ? Pour l'écran des liens (⚠ Autre film ?). */
        suspend fun stillInCinemaImdb(imdb: String): Boolean = cinemaState(imdb) ?: false

        /** 02/01/2027 : pareil, mais null quand TMDB n'a pas répondu (on ne conclut rien). */
        suspend fun cinemaState(imdb: String): Boolean? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val key = BuildConfig.TMDB_API_KEY
            if (!imdb.startsWith("tt") || key.isBlank()) return@withContext null
            runCatching {
                val find = Http666.get("https://api.themoviedb.org/3/find/$imdb?external_source=imdb_id&api_key=$key", 8_000) ?: return@withContext null
                val id = JSONObject(find).optJSONArray("movie_results")?.optJSONObject(0)?.optInt("id") ?: 0
                if (id <= 0) return@withContext false
                val raw = Http666.get("https://api.themoviedb.org/3/movie/$id?api_key=$key&append_to_response=release_dates", 8_000) ?: return@withContext null
                val o = JSONObject(raw)
                val dates = mutableListOf<RelDate>()
                val arr = o.optJSONObject("release_dates")?.optJSONArray("results") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val c = arr.optJSONObject(i) ?: continue
                    val list = c.optJSONArray("release_dates") ?: continue
                    for (j in 0 until list.length()) {
                        val d = list.optJSONObject(j) ?: continue
                        val day = runCatching { LocalDate.parse(d.optString("release_date").take(10)) }.getOrNull() ?: continue
                        dates += RelDate(c.optString("iso_3166_1"), d.optInt("type"), day)
                    }
                }
                isCinemaOnly(o.optString("original_language"), dates, LocalDate.now())
            }.getOrNull()
        }

        const val SERIES_WINDOW_DAYS = 45L
        const val MAX_SERIES_CANDIDATES = 30
        private val SEASON_EP = Regex("""(?i)\bS(\d{1,2})[ ._-]?E(\d{1,3})\b""")
        private val SEASON_ONLY = Regex("""(?i)\bS(\d{1,2})\b(?![ ._-]?E\d)|\bSaison[ ._-]?(\d{1,2})\b|\bSeason[ ._-]?(\d{1,2})\b""")

        /**
         * Règle pure (testée) : release qui fait crier le guetteur séries — comme un film (VF sûre, 1080p/4K)
         * ET de la bonne saison (épisode 1 ou pack de la saison) : jamais la VF d'une vieille saison.
         */
        fun isSeriesCryRelease(text: String?, season: Int, titles: Collection<String> = emptyList()): Boolean {
            // 01/01 (lot 3) : le titre ne sert ici que pour « French » (les filtres CAM / 720p ne changent pas)
            if (!isCryRelease(text) || TitreVf666.fooled(text, titles)) return false
            val t = text!!
            SEASON_EP.find(t)?.let { m -> return m.groupValues[1].toInt() == season && m.groupValues[2].toInt() == 1 }
            SEASON_ONLY.find(t)?.let { m ->
                val n = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.toIntOrNull()
                return n == season
            }
            return false
        }

        /**
         * Lecture de /tv/{id} (Shield seulement) : saison en cours, son 1er jour, l'id IMDb.
         * Null si la saison a démarré il y a plus de [SERIES_WINDOW_DAYS] jours, ou pas d'id IMDb.
         */
        fun parseSeason(raw: String, today: LocalDate): SeasonCand? {
            val o = JSONObject(raw)
            val imdb = o.optJSONObject("external_ids")?.optString("imdb_id")?.takeIf { it.startsWith("tt") } ?: return null
            val last = o.optJSONObject("last_episode_to_air") ?: return null
            val season = last.optInt("season_number", 0).takeIf { it > 0 } ?: return null
            val seasons = o.optJSONArray("seasons")
            var start: LocalDate? = null
            if (seasons != null) for (i in 0 until seasons.length()) {
                val s = seasons.optJSONObject(i) ?: continue
                if (s.optInt("season_number") == season) start = runCatching { LocalDate.parse(s.optString("air_date")) }.getOrNull()
            }
            if (start == null || start.isAfter(today) || start.isBefore(today.minusDays(SERIES_WINDOW_DAYS))) return null
            val name = o.optString("name").ifBlank { o.optString("original_name") }.ifBlank { return null }
            val poster = o.optString("poster_path").takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/w342$it" }
            return SeasonCand(imdb, name, poster, season, start)
        }

        const val PLE_INTERVAL_MS = 2L * 3600 * 1000
        val PLE_QUERIES = listOf(
            "WWE", "NXT", "Survivor Series", "Royal Rumble", "WrestleMania", "SummerSlam", "Crown Jewel",
            "Elimination Chamber", "Money in the Bank", "Saturday Night's Main Event", "Wrestlepalooza",
            "Clash in Paris", "King and Queen of the Ring", "Night of Champions"
        )
        private val PLE_STRONG = Regex(
            """(?i)survivor series|royal rumble|wrestlemania|summerslam|crown jewel|elimination chamber|money in the bank|""" +
                """saturday night'?s main event|wrestlepalooza|clash in paris|king (and|&) queen of the ring"""
        )
        private val PLE_WWE = Regex("""(?i)(?<![a-z])(wwe|nxt)(?![a-z])""")
        private val NOT_PLE = Regex("""(?i)documentary|documentaire|best of|greatest|top 10|untold|legends|biography|2k\d""")

        /** Règle pure (testée) : un titre TMDB est-il un PLE WWE / NXT (pas un docu ni un « best of ») ? */
        fun isPleTitle(title: String): Boolean =
            !NOT_PLE.containsMatchIn(title) && (PLE_STRONG.containsMatchIn(title) || PLE_WWE.containsMatchIn(title))

        /** Règle pure (testée) : le PLE est sorti entre aujourd'hui et il y a 6 jours (01/12 : 4 avant ; la VF arrive parfois tard). */
        fun inPleWindow(released: LocalDate?, today: LocalDate): Boolean =
            released != null && !released.isAfter(today) && !released.isBefore(today.minusDays(6))

        /** Ligne de « Dernières annonces » (testée). */
        fun summary(run: Run): String =
            if (run.found.isEmpty()) "🔎 Guetteur : ${run.checked} film(s) vérifié(s), rien de nouveau en VF"
            else "🔎 Guetteur : ${run.checked} film(s) vérifié(s) · " + run.found.joinToString(", ") + " en VF"
    }
}
