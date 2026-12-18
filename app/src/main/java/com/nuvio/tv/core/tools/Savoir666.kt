package com.nuvio.tv.core.tools

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 18/12 (David : « un Super Frank doit tout savoir… si ça n'alourdit rien ») — ce que Frank apprend de l'usage,
 * partagé entre les deux Shields (cerveau) et oublié tout seul avec le temps :
 *  1. Décalage d'épisode d'un cavalier pour une série (Lumio : son épisode 50 = notre John Cena Classic, le 51) :
 *     appris quand un lien « ↔ Ép. N ? » proposé par « Pas le bon épisode » est regardé ≥ 10 min (14 jours).
 *  2. Mauvais liens : « Pas le bon épisode » écarte ce lien pour cet épisode (30 jours).
 *  3. Cavalier qui ment sur la VF d'une série (« Aucune piste audio française » 2 fois) → ses liens en dernier (30 j).
 *  4. Liens « ⚠ Autre épisode ? » qu'on accepte (≥ 10 min) → ce cavalier numérote juste pour cette série (60 j).
 *  5. Heures de faiblesse d'un cavalier (« ne répond pas », lectures qui chargent sans cesse) → en dernier à ces
 *     heures-là (événements des 14 derniers jours, par tranche de 6 h).
 * Coût : quelques lignes JSON ; rien ne tourne pendant la lecture (une note au début et à la fin d'un lien).
 */
object Savoir666 {
    private const val PREFS = "666tv_savoir"
    private const val DAY = 86_400_000L
    const val WATCH_LEARN_MS = 10 * 60_000L
    private const val OFFSET_DAYS = 14L
    private const val WRONG_DAYS = 30L
    private const val LIAR_DAYS = 30L
    private const val TRUST_DAYS = 60L
    private const val WEAK_DAYS = 14L

    // ---------- règles pures (testées) ----------

    /** Tranche de 6 h (0 : nuit 0-5 h, 1 : matin, 2 : après-midi, 3 : soir). */
    fun band(hour: Int): Int = (hour.coerceIn(0, 23)) / 6

    /** Clé d'un lien, stable d'une fois à l'autre : la première ligne du nom de fichier / titre (sans la marque de Frank). */
    @Suppress("UNUSED_PARAMETER")
    fun linkKey(cavalier: String?, release: String?): String =
        release.orEmpty().lineSequence().firstOrNull().orEmpty()
            .replace(Regex("^(↔[^·]*·|⚠[^·]*·)\\s*"), "")
            .lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    /**
     * Un cavalier a plusieurs noms (« Wastream MULTI666 » à l'écran, « wastream666 » dans les liens) : les
     * 5 premières lettres suffisent à les reconnaître (comet, lumio, wastr, strea).
     */
    fun cavKey(cavalier: String?): String = cavalier.orEmpty().lowercase().filter { it in 'a'..'z' }.take(5)

    /** Le numéro d'épisode « voisin » d'un lien proposé par Frank : « ↔ Ép. 50 ? · … » → 50. */
    fun neighborEpisode(name: String?): Int? =
        Regex("↔ (?:Ép\\.|Appris · ép\\.) (\\d+)").find(name.orEmpty())?.groupValues?.get(1)?.toIntOrNull()

    /** Lien marqué « ⚠ Autre épisode ? » par Frank. */
    fun isWarned(name: String?): Boolean = name.orEmpty().contains("⚠ Autre épisode")

    /** Faible à cette heure : au moins 3 ennuis sur 14 jours dans cette tranche, et sur au moins 2 jours. */
    fun weak(events: List<Long>, band: Int, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Boolean {
        val recent = events.filter { now - it in 0..WEAK_DAYS * DAY }
            .filter { band(java.time.Instant.ofEpochMilli(it).atZone(zone).hour) == band }
        return recent.size >= 3 && recent.map { it / DAY }.distinct().size >= 2
    }

    /** Fusion de deux listes d'événements (deux Shields) : sans doublons à la minute près, 14 jours, 60 max. */
    fun mergeEvents(a: List<Long>, b: List<Long>, now: Long): List<Long> =
        (a + b).filter { now - it in 0..WEAK_DAYS * DAY }.distinctBy { it / 60_000L }.sorted().takeLast(60)

    // ---------- stockage ----------

    /** Réglé au démarrage (NuvioApplication) : pour les règles appelées sans contexte (tri des liens). */
    @Volatile var app: Context? = null
    fun init(c: Context) { app = c.applicationContext }

    /** Sans contexte (tri des liens) : 1 = en dernier pour cette série, maintenant. */
    fun rankNow(series: String?, cavalier: String?): Int = app?.let { penalty(it, series, cavalier) } ?: 0
    fun trustedNow(series: String?, cavalier: String?): Boolean = app?.let { isTrusted(it, series, cavalier) } == true
    fun wrongNow(series: String?, season: Int?, episode: Int?, release: String?): Boolean =
        app?.let { isWrong(it, series, season, episode, linkKey(null, release)) } == true

    /** 18/12 : « Pas le bon épisode » → le calendrier oublie la VF de cet épisode (branché par CalendarRepository). */
    @Volatile var forgetVf: ((String, Int, Int) -> Unit)? = null

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    @Volatile private var mem: JSONObject? = null

    private fun load(c: Context): JSONObject = mem ?: runCatching { JSONObject(prefs(c).getString("s", "{}") ?: "{}") }
        .getOrDefault(JSONObject()).also { mem = it }

    private fun save(c: Context, o: JSONObject) {
        mem = o
        prefs(c).edit().putString("s", o.toString()).apply()
    }

    private fun obj(o: JSONObject, name: String): JSONObject = o.optJSONObject(name) ?: JSONObject().also { o.put(name, it) }

    /** Retire ce qui a vieilli (appelé à chaque écriture). */
    private fun prune(o: JSONObject, now: Long) {
        fun dropOld(name: String, days: Long) {
            val m = o.optJSONObject(name) ?: return
            m.keys().asSequence().toList().forEach { k ->
                val at = m.optJSONObject(k)?.optLong("at") ?: m.optLong(k)
                if (now - at > days * DAY) m.remove(k)
            }
        }
        dropOld("offset", OFFSET_DAYS); dropOld("wrong", WRONG_DAYS); dropOld("trust", TRUST_DAYS)
        o.optJSONObject("liar")?.let { m ->
            m.keys().asSequence().toList().forEach { k -> if (now - (m.optJSONObject(k)?.optLong("at") ?: 0L) > LIAR_DAYS * DAY) m.remove(k) }
        }
        o.optJSONObject("weak")?.let { m ->
            m.keys().asSequence().toList().forEach { k ->
                val arr = m.optJSONArray(k) ?: return@forEach
                val kept = (0 until arr.length()).map { arr.optLong(it) }.filter { now - it in 0..WEAK_DAYS * DAY }.takeLast(60)
                if (kept.isEmpty()) m.remove(k) else m.put(k, JSONArray(kept))
            }
        }
    }

    private fun edit(c: Context, block: (JSONObject) -> Unit) = runCatching {
        synchronized(this) {
            val o = JSONObject(load(c).toString())
            block(o)
            prune(o, System.currentTimeMillis())
            save(c, o)
        }
    }

    private fun sc(series: String?, cavalier: String?) = series.orEmpty().substringBefore(':') + "|" + cavKey(cavalier)

    // 1. décalage
    fun offsetFor(c: Context, series: String?, cavalier: String?): Int? = runCatching {
        load(c).optJSONObject("offset")?.optJSONObject(sc(series, cavalier))?.let { o ->
            if (System.currentTimeMillis() - o.optLong("at") <= OFFSET_DAYS * DAY) o.optInt("d") else null
        }
    }.getOrNull()

    /** Les décalages connus d'une série : cavalier → décalage. */
    fun offsetsFor(c: Context, series: String?): Map<String, Int> = runCatching {
        val m = load(c).optJSONObject("offset") ?: return@runCatching emptyMap()
        val prefix = series.orEmpty().substringBefore(':') + "|"
        val now = System.currentTimeMillis()
        m.keys().asSequence().filter { it.startsWith(prefix) }.mapNotNull { k ->
            val o = m.optJSONObject(k) ?: return@mapNotNull null
            if (now - o.optLong("at") > OFFSET_DAYS * DAY) null else k.removePrefix(prefix) to o.optInt("d")
        }.toMap()
    }.getOrDefault(emptyMap())

    fun learnOffset(c: Context, series: String?, cavalier: String?, delta: Int) {
        if (series.isNullOrBlank() || cavalier.isNullOrBlank() || delta == 0) return
        edit(c) { o -> obj(o, "offset").put(sc(series, cavalier), JSONObject().put("d", delta).put("at", System.currentTimeMillis())) }
        Announce666.log(c, "🧠 Frank a appris : chez $cavalier, l'épisode de cette série est décalé de ${if (delta > 0) "+" else ""}$delta", "cerveau")
    }

    // 2. mauvais liens
    private fun wk(series: String?, season: Int?, episode: Int?, key: String) = "${series.orEmpty().substringBefore(':')}:${season ?: 0}:${episode ?: 0}#$key"
    fun markWrong(c: Context, series: String?, season: Int?, episode: Int?, key: String) {
        if (series.isNullOrBlank() || key.isBlank()) return
        edit(c) { o -> obj(o, "wrong").put(wk(series, season, episode, key), System.currentTimeMillis()) }
    }
    fun isWrong(c: Context, series: String?, season: Int?, episode: Int?, key: String): Boolean = runCatching {
        load(c).optJSONObject("wrong")?.has(wk(series, season, episode, key)) == true
    }.getOrDefault(false)

    // 3. menteur sur la VF
    fun noFrench(c: Context, series: String?, cavalier: String?) {
        if (series.isNullOrBlank() || cavalier.isNullOrBlank()) return
        var becameLiar = false
        edit(c) { o ->
            val m = obj(o, "liar"); val k = sc(series, cavalier)
            val n = (m.optJSONObject(k)?.optInt("n") ?: 0) + 1
            m.put(k, JSONObject().put("n", n).put("at", System.currentTimeMillis()))
            becameLiar = n == 2
        }
        if (becameLiar) Announce666.log(c, "🧠 Frank a appris : $cavalier annonce une fausse VF pour cette série → ses liens passent en dernier", "cerveau")
    }
    fun isLiar(c: Context, series: String?, cavalier: String?): Boolean = runCatching {
        (load(c).optJSONObject("liar")?.optJSONObject(sc(series, cavalier))?.optInt("n") ?: 0) >= 2
    }.getOrDefault(false)

    // 4. « ⚠ » accepté
    fun trust(c: Context, series: String?, cavalier: String?) {
        if (series.isNullOrBlank() || cavalier.isNullOrBlank()) return
        val first = !isTrusted(c, series, cavalier)
        edit(c) { o -> obj(o, "trust").put(sc(series, cavalier), System.currentTimeMillis()) }
        if (first) Announce666.log(c, "🧠 Frank a appris : $cavalier numérote juste pour cette série (plus de ⚠ sur ses liens)", "cerveau")
    }
    fun isTrusted(c: Context, series: String?, cavalier: String?): Boolean = runCatching {
        load(c).optJSONObject("trust")?.has(sc(series, cavalier)) == true
    }.getOrDefault(false)

    // 5. heures de faiblesse
    fun trouble(c: Context, cavalier: String?) {
        if (cavKey(cavalier).isBlank()) return
        edit(c) { o ->
            val m = obj(o, "weak")
            val arr = m.optJSONArray(cavKey(cavalier)) ?: JSONArray().also { m.put(cavKey(cavalier), it) }
            arr.put(System.currentTimeMillis())
        }
    }
    fun isWeakNow(c: Context, cavalier: String?, now: Long = System.currentTimeMillis()): Boolean = runCatching {
        val arr = load(c).optJSONObject("weak")?.optJSONArray(cavKey(cavalier)) ?: return@runCatching false
        val events = (0 until arr.length()).map { arr.optLong(it) }
        weak(events, band(java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).hour), now)
    }.getOrDefault(false)

    /** Rang de tri d'un cavalier pour cette série, maintenant (0 = normal, 1 = en dernier). */
    fun penalty(c: Context, series: String?, cavalier: String?): Int =
        if (isLiar(c, series, cavalier) || isWeakNow(c, cavalier)) 1 else 0

    // ---------- le lien en cours (une note au début, une à la fin) ----------

    private class Current(
        val series: String?, val season: Int?, val episode: Int?, val cavalier: String?,
        val name: String?, val key: String, var firstImageAt: Long = 0L, var stalls: Int = 0
    )
    @Volatile private var cur: Current? = null
    /** 18/12 : dernier lien joué (pour le bouton « Pas le bon épisode »). */
    @Volatile var lastKey: String? = null
        private set

    fun linkStart(c: Context, series: String?, season: Int?, episode: Int?, cavalier: String?, name: String?, release: String?) {
        linkEnd(c)
        val key = linkKey(cavalier, release ?: name)
        cur = Current(series, season, episode, cavalier, name, key)
        lastKey = key
    }

    fun firstImage() { cur?.let { if (it.firstImageAt == 0L) it.firstImageAt = android.os.SystemClock.elapsedRealtime() } }

    /** Une « attente réseau » pendant la lecture ; à la 4e sur un même lien → ennui noté pour ce cavalier. */
    fun stall(c: Context) {
        val k = cur ?: return
        if (k.firstImageAt == 0L) return
        k.stalls++
        if (k.stalls == 4) trouble(c, k.cavalier)
    }

    /** Le lien s'arrête (autre lien, sortie du lecteur) : si regardé ≥ 10 min, Frank apprend. */
    fun linkEnd(c: Context) {
        val k = cur ?: return
        cur = null
        if (k.firstImageAt == 0L) return
        val watched = android.os.SystemClock.elapsedRealtime() - k.firstImageAt
        if (watched < WATCH_LEARN_MS) return
        val neighbor = neighborEpisode(k.name)
        if (neighbor != null && k.episode != null) learnOffset(c, k.series, k.cavalier, neighbor - k.episode)
        else if (isWarned(k.name)) trust(c, k.series, k.cavalier)
    }

    fun current(): Triple<String?, Int?, Int?>? = cur?.let { Triple(it.series, it.season, it.episode) }

    // ---------- cerveau commun ----------

    fun exportJson(c: Context): JSONObject = runCatching { JSONObject(load(c).toString()) }.getOrDefault(JSONObject())

    /** Fusion avec l'autre Shield : le plus récent gagne, les événements s'additionnent. Renvoie le nombre de faits reçus. */
    fun importJson(c: Context, theirs: JSONObject): Int = runCatching {
        var added = 0
        edit(c) { o ->
            for (name in listOf("offset", "liar")) {
                val t = theirs.optJSONObject(name) ?: continue
                val m = obj(o, name)
                t.keys().forEach { k ->
                    val tv = t.optJSONObject(k) ?: return@forEach
                    val mv = m.optJSONObject(k)
                    if (mv == null || tv.optLong("at") > mv.optLong("at")) { if (mv == null) added++; m.put(k, tv) }
                }
            }
            for (name in listOf("wrong", "trust")) {
                val t = theirs.optJSONObject(name) ?: continue
                val m = obj(o, name)
                t.keys().forEach { k -> val at = t.optLong(k); if (at > m.optLong(k)) { if (!m.has(k)) added++; m.put(k, at) } }
            }
            theirs.optJSONObject("weak")?.let { t ->
                val m = obj(o, "weak"); val now = System.currentTimeMillis()
                t.keys().forEach { k ->
                    val ta = t.optJSONArray(k) ?: return@forEach
                    val ma = m.optJSONArray(k)
                    val merged = mergeEvents((0 until (ma?.length() ?: 0)).map { ma!!.optLong(it) }, (0 until ta.length()).map { ta.optLong(it) }, now)
                    m.put(k, JSONArray(merged))
                }
            }
        }
        added
    }.getOrDefault(0)

    /** Pour le Rapport. */
    fun lines(c: Context): List<String> = runCatching {
        val o = load(c); val out = mutableListOf<String>()
        o.optJSONObject("offset")?.let { m -> m.keys().forEach { k -> out += "Décalage appris $k : ${m.optJSONObject(k)?.optInt("d")}" } }
        o.optJSONObject("liar")?.let { m -> m.keys().forEach { k -> out += "Fausse VF $k : ${m.optJSONObject(k)?.optInt("n")} fois" } }
        o.optJSONObject("trust")?.let { m -> m.keys().forEach { k -> out += "⚠ accepté $k" } }
        o.optJSONObject("wrong")?.let { m -> if (m.length() > 0) out += "Mauvais liens écartés : ${m.length()}" }
        o.optJSONObject("weak")?.let { m -> m.keys().forEach { k -> out += "Ennuis récents $k : ${m.optJSONArray(k)?.length() ?: 0}" + if (isWeakNow(c, k)) " (faible à cette heure → en dernier)" else "" } }
        out
    }.getOrDefault(emptyList())
}
