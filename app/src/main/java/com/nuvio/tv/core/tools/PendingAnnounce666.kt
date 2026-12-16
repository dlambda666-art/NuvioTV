package com.nuvio.tv.core.tools

import android.content.Context
import com.nuvio.tv.core.calendar.CalendarEpisode
import org.json.JSONArray
import org.json.JSONObject

/**
 * 16/12 : les annonces qui attendent d'être vues survivent à un redémarrage de Frank.
 * Avant, elles n'étaient gardées qu'en mémoire : Raw (VF trouvée le 15/12 à 5 h 14, TV éteinte)
 * attendait l'allumage de l'écran, la mise à jour de 9 h 41 a relancé Frank… et l'annonce
 * était perdue (l'épisode était déjà marqué « signalé »). Rien ne sort de la Shield.
 */
object PendingAnnounce666 {
    private const val PREFS = "666tv_annonces_en_attente"
    private const val KEY = "liste"
    /** Une annonce en attente plus vieille que ça n'a plus de sens (3 jours). */
    private const val MAX_AGE_MS = 3L * 24 * 3600_000L

    fun save(context: Context, list: List<CalendarEpisode>) {
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY, encode(list, System.currentTimeMillis())).apply()
        }
    }

    fun load(context: Context): List<CalendarEpisode> = runCatching {
        decode(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null), System.currentTimeMillis())
    }.getOrDefault(emptyList())

    /** Règle pure (testée). */
    fun encode(list: List<CalendarEpisode>, now: Long): String {
        val arr = JSONArray()
        list.take(30).forEach { e ->
            arr.put(JSONObject().apply {
                put("sid", e.seriesId); put("name", e.seriesName); put("poster", e.poster ?: "")
                put("s", e.season); put("e", e.episode); put("title", e.title ?: "")
                put("air", e.airInstant.toEpochMilli()); put("vid", e.videoId ?: ""); put("at", now)
            })
        }
        return arr.toString()
    }

    /** Règle pure (testée) : relit la liste ; jette ce qui est illisible ou trop vieux. */
    fun decode(json: String?, now: Long): List<CalendarEpisode> {
        if (json.isNullOrBlank()) return emptyList()
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val out = ArrayList<CalendarEpisode>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val sid = o.optString("sid"); if (sid.isBlank()) continue
            if (now - o.optLong("at", 0L) > MAX_AGE_MS) continue
            out += CalendarEpisode(
                seriesId = sid,
                seriesName = o.optString("name"),
                poster = o.optString("poster").ifBlank { null },
                season = o.optInt("s"),
                episode = o.optInt("e"),
                title = o.optString("title").ifBlank { null },
                airInstant = java.time.Instant.ofEpochMilli(o.optLong("air")),
                addonBaseUrl = null,
                videoId = o.optString("vid").ifBlank { null }
            )
        }
        return out
    }
}
