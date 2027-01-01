package com.nuvio.tv.core.tools

import android.content.Context
import com.nuvio.tv.domain.model.LocalScraperResult
import java.util.concurrent.ConcurrentHashMap

/**
 * 01/01 (lot 2, problème 6) : un cavalier en panne n'est plus compris comme « pas de VF ».
 * Frank regarde lui-même si les serveurs interrogés ont répondu (les cavaliers ne changent pas).
 * Un lien trouvé reste toujours bon à prendre ; mais « il n'y a rien » n'est cru que si la réponse est COMPLÈTE.
 */
object Reponse666 {
    /** COMPLETE : on peut croire « rien ». PARTIELLE : une source n'a pas répondu. PANNE : rien n'a répondu. ABSENT : cavalier pas réglé. */
    enum class Etat { COMPLETE, PARTIELLE, PANNE, ABSENT }

    /** Un appel réseau fait par un cavalier. [ok] = le serveur a vraiment répondu. */
    data class Appel(val host: String, val ok: Boolean, val why: String)

    /** Ce que Frank note pendant qu'un cavalier travaille. */
    class Trace {
        val calls: MutableCollection<Appel> = java.util.concurrent.ConcurrentLinkedQueue()
        /** Délai dépassé, plantage… (null = allé au bout). */
        @Volatile var broken: String? = null
        @Volatile var settings: Map<String, Any> = emptyMap()
        fun call(url: String, code: Int, body: String, why: String) { calls += appel(url, code, body, why) }
    }

    /**
     * [complete] : il a vraiment répondu, son « rien » est cru. [sure] : il n'empêche pas de croire les autres
     * (réponse complète, cavalier pas réglé, ou mort depuis plus d'un jour). [dead] : plus rien ne répond chez lui.
     */
    data class Reponse(val results: List<LocalScraperResult>, val sure: Boolean, val why: String? = null, val dead: Boolean = false, val complete: Boolean = false)

    // ---------- Règles pures (testées) ----------

    fun hostOf(url: String): String =
        Regex("""^https?://([^/?#:]+)""", RegexOption.IGNORE_CASE).find(url.trim())?.groupValues?.get(1)?.lowercase()?.removePrefix("www.").orEmpty()

    /** Un « 200 » avec une page d'erreur de tracker (clé refusée, trop de demandes) n'est pas une réponse. */
    fun appel(url: String, code: Int, body: String, why: String): Appel {
        val start = body.trimStart().take(400)
        return when {
            code !in 200..299 -> Appel(hostOf(url), false, if (code > 0) "HTTP $code" else why.ifBlank { "pas de réponse" })
            start.startsWith("<!doctype html", true) || start.startsWith("<html", true) -> Appel(hostOf(url), false, "page web à la place de la réponse")
            Regex("""^(<\?xml[^>]*>\s*)?<error\b""", RegexOption.IGNORE_CASE).containsMatchIn(start) -> Appel(hostOf(url), false, "refusé par le site")
            else -> Appel(hostOf(url), true, "")
        }
    }

    private const val TMDB = "api.themoviedb.org"
    /** Les sources françaises de Comet666 : sans elles, jamais « pas de VF ». (site, nom, réglage) */
    private val COMET = listOf(Triple("yggreborn.org", "YggReborn", "yggreborn"), Triple("c411.org", "C411", "c411"))
    /** Comet666 n'interroge plus rien après 55 s : sa réponse peut être incomplète. */
    const val COMET_BUDGET_MS = 55_000L

    /** L'état d'une réponse, et pourquoi. [id] = nom court du cavalier (« comet666 »). */
    fun judge(id: String, calls: Collection<Appel>, settings: Map<String, Any>, broken: String?, ms: Long): Pair<Etat, String?> {
        val comet = id == "comet666"
        val own = calls.filter { it.host != TMDB }
        fun set(k: String) = settings[k]?.toString()?.isNotBlank() == true
        if (!comet && id.endsWith("666") && !set("url")) return Etat.ABSENT to "pas réglé"
        val down = own.groupBy { it.host }.filter { (_, l) -> l.none { it.ok } }
        if (broken != null) return (if (own.any { it.ok }) Etat.PARTIELLE else Etat.PANNE) to broken
        if (own.isNotEmpty() && own.none { it.ok }) return Etat.PANNE to own.last().why
        if (comet) {
            if (own.isEmpty()) return Etat.PANNE to "rien demandé"
            val missing = COMET.filter { set(it.third) }.mapNotNull { (host, name, _) ->
                val l = own.filter { it.host == host || it.host.endsWith(".$host") }
                when { l.isEmpty() -> "$name pas interrogé"; l.any { !it.ok } -> "$name ${l.first { !it.ok }.why}"; else -> null }
            }
            if (missing.isNotEmpty()) return Etat.PARTIELLE to missing.joinToString(", ")
            if (ms >= COMET_BUDGET_MS) return Etat.PARTIELLE to "trop lent (${ms / 1000} s)"
            return Etat.COMPLETE to null
        }
        // rien demandé au serveur : normal (pas encore sorti…), sauf si c'est la fiche TMDB qui manque
        if (own.isEmpty()) return calls.lastOrNull { !it.ok }?.let { Etat.PANNE to "fiche TMDB : ${it.why}" } ?: (Etat.COMPLETE to null)
        return down.values.firstOrNull()?.let { Etat.PARTIELLE to it.last().why } ?: (Etat.COMPLETE to null)
    }

    /** Nouvel essai après une panne : 30 min, 1 h, 2 h, puis le rythme normal (null). */
    private val DELAYS = longArrayOf(30 * 60_000L, 60 * 60_000L, 120 * 60_000L)
    fun retryDelay(already: Int): Long? = DELAYS.getOrNull(already)

    /** Un cavalier (hors Comet666) mort depuis plus d'un jour ne bloque plus les autres. */
    const val GONE_MS = 24L * 3600 * 1000
    fun blocks(id: String, etat: Etat, downSince: Long, now: Long): Boolean = when {
        etat == Etat.COMPLETE || etat == Etat.ABSENT -> false
        id == "comet666" -> true
        else -> downSince <= 0 || now - downSince < GONE_MS
    }

    // ---------- Mémoire ----------

    private class Last(val at: Long, val type: String, val blocking: Boolean, val why: String?)
    private val last = ConcurrentHashMap<String, Last>()
    private const val PREFS = "666tv_pannes"
    @Volatile private var ctx: Context? = null
    fun init(context: Context) { ctx = context.applicationContext }

    private fun short(id: String) = id.substringAfterLast(':').lowercase()

    /** Retient l'état du cavalier. Renvoie vrai si sa panne empêche de conclure « pas de VF ». */
    fun note(scraperId: String, type: String, season: Int?, episode: Int?, etat: Etat, why: String?, now: Long = System.currentTimeMillis()): Boolean {
        val id = short(scraperId)
        val p = ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val since = p?.getLong("since_$id", 0L) ?: 0L
        val bad = etat == Etat.PARTIELLE || etat == Etat.PANNE
        if (p != null) {
            if (bad && since == 0L) p.edit().putLong("since_$id", now).apply()
            if (!bad && since != 0L) p.edit().remove("since_$id").apply()
            if (bad) p.edit().putLong("at_$id", now).putString("why_$id", why.orEmpty().take(120)).apply()
        }
        val blocking = blocks(id, etat, since, now)
        last["$id|$type|$season|$episode"] = Last(now, type, blocking, why)
        if (last.size > 400) last.entries.filter { now - it.value.at > 3_600_000L }.forEach { last.remove(it.key) }
        return blocking
    }

    /** Une recherche de liens (film ou série) a-t-elle touché un cavalier en panne depuis [since] ? La raison, ou null. */
    fun trouble(type: String, since: Long): String? {
        val kind = if (type == "series" || type == "tv") setOf("series", "tv") else setOf("movie")
        return last.entries.firstOrNull { (_, l) -> l.at >= since && l.blocking && l.type in kind }
            ?.let { (k, l) -> "${k.substringBefore('|').removeSuffix("666").replaceFirstChar { it.uppercase() }} en panne (${l.why ?: "pas de réponse"})" }
    }

    /** Pour le Rapport : les pannes vues ces dernières 48 h. */
    fun lines(context: Context, now: Long = System.currentTimeMillis()): List<String> {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val f = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.FRANCE)
        return p.all.keys.filter { it.startsWith("at_") }.map { it.removePrefix("at_") }.sorted().mapNotNull { id ->
            val at = p.getLong("at_$id", 0L)
            if (now - at > 2 * GONE_MS) return@mapNotNull null
            val since = p.getLong("since_$id", 0L)
            "$id : ${p.getString("why_$id", "").orEmpty().ifBlank { "pas de réponse" }} (${f.format(java.util.Date(at))})" +
                if (since > 0) " · pas revenu depuis le ${f.format(java.util.Date(since))}" else " · revenu"
        }
    }
}
