package com.nuvio.tv.core.tools

import android.content.Context
import org.json.JSONObject

/**
 * 23/12 (David : « toutes les semaines c'est pareil avec Raw et/ou SmackDown ») : le WWE de HEEL en VFF n'est que
 * chez Lumio, qui répond le soir (le cri) mais dort souvent le matin. Le cri garde donc le lien exact qui a prouvé
 * la VF (lien prêt qui nomme l'épisode, bonne date, VF sûre, pas de 720p) ; l'enregistrement auto de la Shield
 * du bas l'essaie en premier, tout de suite, avant de refaire une recherche. Gardé 3 jours.
 * Le lien reste sur la Shield (préférences privées de l'appli), jamais affiché ni dans le Rapport.
 */
object CryLink666 {
    private const val KEEP_MS = 3L * 24 * 3600 * 1000
    private const val PREFS = "666tv_cry_links"

    data class Link(val url: String, val headers: Map<String, String>, val text: String, val at: Long)

    fun save(context: Context, key: String, url: String, headers: Map<String, String>?, text: String) {
        if (!url.startsWith("http", ignoreCase = true)) return
        runCatching {
            val h = JSONObject(); headers.orEmpty().forEach { (k, v) -> h.put(k, v) }
            val o = JSONObject().put("url", url).put("h", h).put("t", text).put("at", System.currentTimeMillis())
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val e = p.edit().putString(key, o.toString())
            // ménage : plus de 3 jours
            val now = System.currentTimeMillis()
            p.all.forEach { (k, v) ->
                val at = runCatching { JSONObject(v as String).optLong("at") }.getOrDefault(0L)
                if (k != key && now - at > KEEP_MS) e.remove(k)
            }
            e.apply()
        }
    }

    fun get(context: Context, key: String, now: Long = System.currentTimeMillis()): Link? = runCatching {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, null) ?: return null
        val o = JSONObject(raw)
        val at = o.optLong("at")
        if (now - at > KEEP_MS) return null
        val h = o.optJSONObject("h")
        val headers = h?.keys()?.asSequence()?.associateWith { h.optString(it) }.orEmpty()
        Link(o.getString("url"), headers, o.optString("t"), at)
    }.getOrNull()

    fun remove(context: Context, key: String) {
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(key).apply() }
    }

    private val LOW = Regex("""(?i)(?<![0-9])(720p|576p|480p|360p)|\bSD\b|\bCAM\b|\bTS\b|""" + TitreCam666.RARES)
    private val UHD = Regex("""(?i)2160p|\b4k\b|\bUHD\b""")

    /** Règle pure (testée) : le lien du cri est bon à enregistrer (1080p, jamais 4K ni 720p). */
    fun recordable(text: String): Boolean = "1080" in text && !UHD.containsMatchIn(text) && !LOW.containsMatchIn(text)

    /** 01/01 (lot 3, problème 4) : … et en VF prouvée (un lien gardé par une ancienne version est revérifié aussi). */
    fun recordable(text: String, titles: Collection<String>): Boolean = recordable(text) && FrankVf666.episodeVf(text, titles)
}
