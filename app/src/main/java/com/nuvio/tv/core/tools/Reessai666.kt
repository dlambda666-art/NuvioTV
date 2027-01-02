package com.nuvio.tv.core.tools

import org.json.JSONArray
import org.json.JSONObject

/**
 * 02/01/2027 (David : « toute VF disponible doit finir par s'enregistrer ») : un film dont l'enregistrement AUTO a
 * échoué est retenté 2 fois par jour pendant 14 jours (28 vrais essais).
 *  - une panne (cavalier, débrideur, TMDB, disque) ne compte pas : on refait plus tard ;
 *  - un seul film par tour, et jamais pendant qu'un enregistrement est en cours ou en file ;
 *  - chaque essai est noté (date, résultat) ;
 *  - rien ici ne touche à un fichier : tant qu'aucun lien n'est trouvé, la fiche en échec ne bouge pas.
 * Les épisodes et les liens choisis à la main ne sont pas concernés. Rien d'Android ici : tout est testable.
 */
object Reessai666 {
    const val MAX = 28
    const val EVERY_MS = 12L * 3600 * 1000
    /** Un échec plus vieux que ça n'est pas repris ; et au plus 30 jours en tout si les pannes s'enchaînent. */
    const val FRESH_MS = 14L * 24 * 3600 * 1000
    const val LIMIT_MS = 30L * 24 * 3600 * 1000
    private const val FORGET_MS = 60L * 24 * 3600 * 1000
    /** Marque d'une ancienne fiche mise de côté : elle n'est jamais relancée. */
    const val ASIDE = "_averifier_"

    data class Trace(val at: Long, val what: String)

    data class Suivi(
        val id: String, val name: String, val first: Long, val nextAt: Long, val tries: Int = 0, val pannes: Int = 0,
        val ended: String? = null, val log: List<Trace> = emptyList(), val bad: List<String> = emptyList(),
        /** Un essai a été lancé : son résultat n'est pas encore noté. */
        val launched: Boolean = false
    ) {
        fun note(at: Long, what: String) = copy(log = (log + Trace(at, what)).takeLast(60))
    }

    /** Ce qu'a donné un essai. Seuls [Lance] et [Rien] comptent. */
    sealed class Resultat {
        data class Lance(val origin: String?) : Resultat()
        data class Rien(val why: String) : Resultat()
        data class Panne(val why: String) : Resultat()
        data class PlusTard(val why: String) : Resultat()
        object Cinema : Resultat()
        object Deja : Resultat()
        data class Exclu(val why: String) : Resultat()
    }

    /** Règle pure (testée) : cet enregistrement en échec est-il à retenter ? */
    fun concerns(r: Record666.Rec): Boolean = r.status == Record666.Status.FAILED && r.auto && r.season == null && r.episode == null &&
        r.contentId?.startsWith("tt") == true && ASIDE !in r.id

    fun active(list: List<Record666.Rec>) = list.any { it.status == Record666.Status.QUEUED || it.status == Record666.Status.RUNNING }

    /** Règle pure (testée) : met le suivi à jour d'après la liste (nouveaux échecs, réussites, résultats des essais lancés). */
    fun sync(suivis: List<Suivi>, recs: List<Record666.Rec>, now: Long): List<Suivi> {
        val out = suivis.filter { it.ended == null || now - (it.log.lastOrNull()?.at ?: it.first) < FORGET_MS }.map { s ->
            val r = recs.firstOrNull { it.id == s.id }
            when {
                r == null -> if (s.ended == null) s.copy(ended = "retiré de la liste", launched = false).note(now, "retiré de la liste") else s
                r.status == Record666.Status.DONE -> if (s.ended == OK) s else
                    s.copy(ended = OK, launched = false).note(now, if (r.doubt == null) "enregistré en entier" else "enregistré, à vérifier (${r.doubt})")
                r.status == Record666.Status.FAILED && s.launched ->
                    s.copy(launched = false, bad = (s.bad + listOfNotNull(r.origin)).distinct().takeLast(20)).note(now, "échec : ${r.error ?: "raison inconnue"}")
                else -> s
            }
        }.toMutableList()
        for (r in recs.filter { concerns(it) }) {
            val old = out.firstOrNull { it.id == r.id }
            // arrêté : on ne recommence que pour un enregistrement plus récent que l'arrêt
            if (old != null && (old.ended == null || (old.ended != OK && r.addedAt <= (old.log.lastOrNull()?.at ?: 0L)))) continue
            if (old == null && now - r.addedAt > FRESH_MS) continue
            // repris 12 h après l'enregistrement raté (tout de suite si c'est déjà passé)
            val s = Suivi(r.id, r.label, now, maxOf(now, r.addedAt + EVERY_MS), log = old?.log.orEmpty(), bad = (old?.bad.orEmpty() + listOfNotNull(r.origin)).distinct())
                .note(now, "échec : ${r.error ?: "raison inconnue"}")
            out.removeAll { it.id == r.id }; out += s
        }
        return out
    }

    /** Règle pure (testée) : le suivi après un essai. */
    fun after(s: Suivi, res: Resultat, now: Long): Suivi = when (res) {
        is Resultat.Lance -> s.copy(tries = s.tries + 1, pannes = 0, nextAt = now + EVERY_MS, launched = true).note(now, "essai ${s.tries + 1}/$MAX : lancé (${res.origin ?: "origine inconnue"})")
        is Resultat.Rien -> s.copy(tries = s.tries + 1, pannes = 0, nextAt = now + EVERY_MS).note(now, "essai ${s.tries + 1}/$MAX : ${res.why}")
        is Resultat.Panne -> s.copy(pannes = s.pannes + 1, nextAt = now + (Reponse666.retryDelay(s.pannes) ?: (3L * 3600 * 1000))).note(now, "ne compte pas : ${res.why}")
        is Resultat.PlusTard -> s.copy(nextAt = now + 3L * 3600 * 1000).note(now, "ne compte pas : ${res.why}")
        // encore au cinéma : le compte à rebours des 30 jours repart
        Resultat.Cinema -> s.copy(nextAt = now + EVERY_MS, first = now).let { if (s.log.lastOrNull()?.what == CINEMA) it else it.note(now, CINEMA) }
        Resultat.Deja -> s.copy(ended = "déjà enregistré").note(now, "déjà enregistré, rien lancé")
        is Resultat.Exclu -> s.copy(ended = res.why).note(now, "arrêt : ${res.why}")
    }.let { n ->
        // rien écrit deux fois de suite pour la même panne (le journal resterait illisible)
        if (n.log.size >= 2 && n.log[n.log.size - 1].what == n.log[n.log.size - 2].what) n.copy(log = n.log.dropLast(2) + n.log.last()) else n
    }

    /**
     * Un tour : au plus UN film. [busy] : un film est regardé. [waiting] : films déjà dans la file d'attente VF.
     * [records] est relu juste avant l'essai. [save] est appelé à chaque changement.
     */
    suspend fun tour(suivis: List<Suivi>, records: () -> List<Record666.Rec>, waiting: Set<String>, now: Long, busy: () -> Boolean,
                     save: (List<Suivi>) -> Unit, attempt: suspend (Record666.Rec, Suivi) -> Resultat): List<Suivi> {
        var list = sync(suivis, records(), now)
        if (list != suivis) save(list)
        for (s0 in list.filter { it.ended == null && it.nextAt <= now }.sortedBy { it.nextAt }) {
            if (busy() || active(records())) return list
            val r = records().firstOrNull { it.id == s0.id && concerns(it) } ?: continue
            if (r.contentId in waiting) continue
            val end = when {
                s0.tries >= MAX -> "$MAX essais sans résultat (14 jours)"
                now - s0.first > LIMIT_MS -> "30 jours écoulés, trop de pannes"
                else -> null
            }
            if (end != null) {
                list = list.map { if (it.id == s0.id) it.copy(ended = end).note(now, "arrêt : $end") else it }; save(list); continue
            }
            val res = try { attempt(r, s0) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Resultat.Panne(e.javaClass.simpleName) }
            list = list.map { if (it.id == s0.id) after(it, res, now) else it }; save(list)
            return list
        }
        return list
    }

    private const val OK = "enregistré"
    private const val CINEMA = "ne compte pas : encore seulement au cinéma"

    /** La ligne sous un film en échec. Null : pas suivi. */
    fun line(s: Suivi?, now: Long): String? = when {
        s == null -> null
        s.ended != null -> "Essais automatiques terminés : ${s.ended}"
        else -> "Nouvel essai automatique ${if (s.nextAt <= now) "bientôt" else "vers " + hour(s.nextAt)} · ${s.tries}/$MAX faits"
    }
    fun traces(s: Suivi?, max: Int = 4): List<String> = s?.log.orEmpty().takeLast(max).map { hour(it.at) + " : " + it.what }
    private fun hour(t: Long) = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.FRANCE).format(java.util.Date(t))

    fun toJson(l: List<Suivi>): String = JSONArray().apply {
        l.forEach { s ->
            put(JSONObject().put("id", s.id).put("name", s.name).put("first", s.first).put("next", s.nextAt).put("tries", s.tries).put("pannes", s.pannes)
                .put("launched", s.launched).put("ended", s.ended ?: "").put("bad", JSONArray(s.bad))
                .put("log", JSONArray().apply { s.log.forEach { put(JSONObject().put("at", it.at).put("w", it.what)) } }))
        }
    }.toString()

    fun fromJson(raw: String?): List<Suivi> = runCatching {
        val a = JSONArray(raw ?: "[]")
        (0 until a.length()).mapNotNull { i ->
            runCatching {
                val o = a.getJSONObject(i); val b = o.optJSONArray("bad") ?: JSONArray(); val g = o.optJSONArray("log") ?: JSONArray()
                Suivi(o.getString("id"), o.optString("name"), o.getLong("first"), o.getLong("next"), o.optInt("tries"), o.optInt("pannes"), o.optString("ended").ifBlank { null },
                    (0 until g.length()).map { g.getJSONObject(it).let { t -> Trace(t.optLong("at"), t.optString("w")) } }, (0 until b.length()).map { b.getString(it) }, o.optBoolean("launched"))
            }.getOrNull()
        }
    }.getOrDefault(emptyList())
}
