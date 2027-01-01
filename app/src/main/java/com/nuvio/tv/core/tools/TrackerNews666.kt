package com.nuvio.tv.core.tools

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 18/12 (David : French-Stream retiré, « pour pas avoir de retard avec ce que je vois arriver sur Flemmix ») : les
 * nouveautés VF lues à la source, sur les trackers de David (YggReborn, C411), par Comet666 (mode « news666 ») et
 * le guetteur des sorties, toutes les heures. Remplace le flux de nouveautés de French-Stream pour :
 *  - le guetteur des sorties (films à vérifier d'abord) ;
 *  - « En VF cette semaine » ;
 *  - le verdict VF d'un film hors plateforme (VfCheck666, étape 3).
 * Seulement des films, en VF sûre (TRUEFRENCH, VFF, VF2, FRENCH, MULTi VF…), 1080p / 4K, jamais CAM / TS / MD.
 */
object TrackerNews666 {
    private const val PREFS = "666tv_tracker_news"
    private const val KEEP_DAYS = 30L
    private const val DAY = 86_400_000L

    data class Item(val title: String, val year: Int?, val release: String)

    // ---------- règles pures (testées) ----------

    private val SERIES = Regex("""(?i)\bS\d{1,2}(E\d{1,3})?\b|\bsaison\b|\bseason\b|\bintegrale\b|\bcomplete\b""")
    private val VF = Regex("""(?i)\bTRUEFRENCH\b|\bVFF\b|\bVFQ\b|\bVFI\b|\bVF2\b|\bVF\b|\bFRENCH\b|\bMULTI[ ._-]?VF""")
    private val VOSTFR_ONLY = Regex("""(?i)\bVOSTFR\b""")
    private val HD = Regex("""(?i)\b(1080p|2160p|4K|UHD)\b""")
    private val YEAR = Regex("""(?<![0-9])(19[5-9]\d|20[0-4]\d)(?![0-9])""")

    /** Un nom de release de film en VF sûre, 1080p / 4K, sans version cinéma → (titre, année). Sinon null. */
    fun parse(release: String): Item? {
        val r = release.trim()
        if (r.isBlank() || SERIES.containsMatchIn(r)) return null
        if (!VF.containsMatchIn(r)) return null
        if (VOSTFR_ONLY.containsMatchIn(r) && !Regex("""(?i)\bMULTI\b|\bTRUEFRENCH\b|\bVFF\b""").containsMatchIn(r)) return null
        if (!HD.containsMatchIn(r)) return null
        if (TitreVf666.fooled(r)) return null   // 01/01 (lot 3) : le « French » du titre n'est pas une VF
        val y = YEAR.find(r) ?: return null
        // 30/12 (Cat Cam) : avant l'année, c'est le titre (sauf si la langue y est déjà : « Film.FRENCH.CAM.2026 »)
        val head = r.substring(0, y.range.first)
        if (VfCheck666.CAM_RELEASE.containsMatchIn(if (VF.containsMatchIn(head)) r else r.substring(y.range.first))) return null
        val title = r.substring(0, y.range.first).replace(Regex("""[._]+"""), " ").replace(Regex("""[\s(\[\-]+$"""), "").trim()
        if (title.length < 2) return null
        return Item(title, y.value.toInt(), r)
    }

    /** Seulement les films de cette année et de l'an dernier (pas les rééditions 4K de vieux films). */
    fun isNew(item: Item, thisYear: Int): Boolean = (item.year ?: 0) >= thisYear - 1

    // ---------- mémoire ----------

    @Volatile private var ctx: Context? = null
    fun init(c: Context) { if (ctx == null) ctx = c.applicationContext }
    private fun prefs() = ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(): List<Pair<Item, Long>> = runCatching {
        val arr = JSONArray(prefs()?.getString("items", "[]") ?: "[]")
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Item(o.optString("t"), o.optInt("y").takeIf { it > 0 }, o.optString("r")) to o.optLong("at")
        }.filterNot { TitreVf666.fooled(it.first.release) }   // 01/01 (lot 3) : gardés à tort avant la règle
    }.getOrDefault(emptyList())

    /** Ajoute ce que les trackers viennent de montrer (titres nouveaux en tête). Renvoie les titres nouveaux. */
    fun save(releases: List<String>, now: Long = System.currentTimeMillis()): List<Item> {
        val p = prefs() ?: return emptyList()
        val thisYear = java.time.LocalDate.now().year
        val old = load().filter { now - it.second <= KEEP_DAYS * DAY }
        val known = old.map { VfCheck666.canon(it.first.title) + "|" + it.first.year }.toHashSet()
        val fresh = releases.mapNotNull { parse(it) }.filter { isNew(it, thisYear) }
            .distinctBy { VfCheck666.canon(it.title) + "|" + it.year }
            .filter { (VfCheck666.canon(it.title) + "|" + it.year) !in known }
        val all = (fresh.map { it to now } + old).take(400)
        val arr = JSONArray()
        all.forEach { (it, at) -> arr.put(JSONObject().put("t", it.title).put("y", it.year ?: 0).put("r", it.release).put("at", at)) }
        p.edit().putString("items", arr.toString()).putLong("read_at", now).putInt("last_count", releases.size).apply()
        return fresh
    }

    /** Les derniers films VF vus sur les trackers (les plus récents d'abord). */
    fun latest(max: Int): List<Item> = load().take(max).map { it.first }

    /** Ce film (titre normalisé, année) est-il passé en VF sur les trackers ces 30 derniers jours ? */
    fun hasVf(canonTitle: String, year: Int?, titles: Collection<String> = emptyList()): Boolean = load().any { (it, _) ->
        VfCheck666.canon(it.title) == canonTitle && !TitreVf666.fooled(it.release, titles) && (year == null || it.year == null || kotlin.math.abs(it.year - year) <= 1)
    }

    fun fresh(now: Long = System.currentTimeMillis()): Boolean = now - (prefs()?.getLong("read_at", 0L) ?: 0L) < 3 * 3_600_000L

    fun status(): String {
        val at = prefs()?.getLong("read_at", 0L) ?: 0L
        if (at == 0L) return "Nouveautés des trackers : pas encore lues"
        val mins = (System.currentTimeMillis() - at) / 60_000L
        val ago = if (mins < 90) "il y a $mins min" else "il y a ${mins / 60} h"
        return "Nouveautés des trackers ($ago) · ${load().size} films VF ces 30 jours"
    }
}
