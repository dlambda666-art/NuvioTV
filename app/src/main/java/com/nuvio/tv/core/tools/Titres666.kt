package com.nuvio.tv.core.tools

import com.nuvio.tv.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * 14/12 (David : « Runner » de 2026 enregistré… c'était « The Runner » ; « cherche aussi les titres en français,
 * Runner se nomme aussi Le Transport au Québec ») : tous les noms connus d'un film (original, anglais, français,
 * titres d'autres pays dont le Québec) d'après TMDB, pour reconnaître le bon fichier sous un autre nom.
 */
object Titres666 {
    private val cache = ConcurrentHashMap<String, Set<String>>()

    suspend fun of(imdbId: String?): Set<String> {
        val id = imdbId?.takeIf { it.startsWith("tt") } ?: return emptySet()
        cache[id]?.let { return it }
        return withContext(Dispatchers.IO) {
            val key = BuildConfig.TMDB_API_KEY
            if (key.isBlank()) return@withContext emptySet()
            val out = linkedSetOf<String>()
            runCatching {
                val find = Http666.get("https://api.themoviedb.org/3/find/$id?api_key=$key&external_source=imdb_id", 10_000)
                    ?: return@runCatching
                val m = JSONObject(find).optJSONArray("movie_results")?.optJSONObject(0) ?: return@runCatching
                m.optString("title").takeIf { it.isNotBlank() }?.let(out::add)
                m.optString("original_title").takeIf { it.isNotBlank() }?.let(out::add)
                val tmdb = m.optInt("id").takeIf { it > 0 } ?: return@runCatching
                val raw = Http666.get(
                    "https://api.themoviedb.org/3/movie/$tmdb?api_key=$key&language=fr-FR&append_to_response=alternative_titles",
                    10_000
                ) ?: return@runCatching
                val d = JSONObject(raw)
                d.optString("title").takeIf { it.isNotBlank() }?.let(out::add)
                d.optString("original_title").takeIf { it.isNotBlank() }?.let(out::add)
                d.optJSONObject("alternative_titles")?.optJSONArray("titles")?.let { arr ->
                    for (i in 0 until arr.length()) arr.optJSONObject(i)?.optString("title")?.takeIf { it.isNotBlank() }?.let(out::add)
                }
            }
            out.toSet().also { if (it.isNotEmpty()) cache[id] = it }
        }
    }
}
