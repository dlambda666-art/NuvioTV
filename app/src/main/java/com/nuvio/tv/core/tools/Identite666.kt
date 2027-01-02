package com.nuvio.tv.core.tools

import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.player.StreamAutoPlaySelector
import com.nuvio.tv.domain.model.Stream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.Normalizer

/**
 * 02/01/2027 (David : le « Scrooge » de Johnny Depp enregistré sous la fiche d'« Ebenezer Scrooge: A Christmas Carol
 * Horror ») : le nom du fichier est comparé aux noms connus du film AVANT d'enregistrer.
 *  - un des noms connus → enregistré comme avant ;
 *  - le nom exact d'un AUTRE film de la même époque (TMDB) → jamais sous cette fiche ;
 *  - un nom que personne ne connaît (une vraie VF / VFQ peut en porter un) → en dernier, et signalé « à vérifier ».
 */
object Identite666 {
    enum class Avis { OUI, AUTRE, INCONNU }

    private val YEAR = Regex("""(?:19[2-9]|20[0-9])\d""")
    /** Ce qui suit le titre quand le fichier ne porte pas d'année. */
    private val TECH = Regex("""\d{3,4}p|4k|uhd|multi|vff|vfq|vf2|vfi|vf|vof|vostfr|truefrench|french|web|webrip|webdl|bluray|bdrip|brrip|hdlight|x26[45]|h26[45]|hevc|proper|repack|imax|extended|unrated|custom""")
    private val HARD = Regex("""\d{3,4}p|4k|uhd|web|webrip|webdl|bluray|bdrip|brrip|hdlight|x26[45]|h26[45]|hevc""")
    private val LANG = Regex("""multi|vff|vfq|vf2|vfi|vf|vof|vostfr|truefrench|french""")
    private val ARTICLES = setOf("the", "a", "an", "le", "la", "les", "un", "une", "l")
    /** Les galas (WWE, UFC) : TMDB et les fichiers ne les nomment jamais pareil ; ils gardent leurs propres règles. */
    private val GALA = Regex("""(?i)\b(WWE|NXT|UFC|AEW)\b""")
    /** Petits mots et marques d'édition qui ne changent pas le film. */
    private val EDITION = setOf("extended", "unrated", "uncut", "remastered", "imax", "theatrical", "director", "directors", "cut", "version", "longue", "proper", "repack", "custom") +
        setOf("multi", "vff", "vfq", "vf2", "vfi", "vf", "vof", "vostfr", "truefrench", "french", "fr", "canadian", "canada", "quebec", "quebecois", "qc", "ad")

    fun words(t: String): List<String> = Normalizer.normalize(t.lowercase().replace("&", " and "), Normalizer.Form.NFD)
        .replace(Regex("""\p{M}+"""), "").replace(Regex("""[ ._]?['’]s\b|[ ._]s(?=[ ._])"""), "s").replace(Regex("""['’]"""), " ").replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
        .split(' ').filter { it.isNotBlank() }

    private fun clean(name: String) = name.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        .replace(Regex("""^\s*\[[^\]]*]\s*"""), "").replace(Regex("""(?i)^\s*www\.\S+\s*-?\s*"""), "")

    /** Les titres possibles d'un fichier, avec leur année (« Wonder.Woman.1984.2020 » en donne deux). Vide : on ne sait pas lire. */
    fun fileTitles(name: String): List<Pair<List<String>, Int?>> {
        val w = words(clean(name))
        fun title(end: Int): List<List<String>> = w.take(end).let { t ->
            listOf(t.dropLastWhile { it in EDITION }.ifEmpty { t }, t, t.indexOfFirst { HARD.matches(it) }.let { k -> if (k > 0) t.take(k).dropLastWhile { it in EDITION }.ifEmpty { t } else t },
                // la langue écrite avant l'année : « Film.FRENCH.HDR.2026 » (le dernier mot de langue, pas le « French » d'un titre)
                t.indexOfLast { LANG.matches(it) }.let { k -> if (k > 0) t.take(k).dropLastWhile { it in EDITION }.ifEmpty { t } else t }).filterNot { it.size == 1 && it[0] in ARTICLES }.distinct()
        }
        val byYear = w.indices.filter { it > 0 && YEAR.matches(w[it]) }.flatMap { y -> title(y).map { it to w[y].toInt() } }
        if (byYear.isNotEmpty()) return byYear
        val tech = w.indexOfFirst { TECH.matches(it) }
        return if (tech > 0) title(tech).map { it to null } else emptyList()
    }

    private fun norm(t: String) = words(t.replace(Regex("""\s*\(\d{4}\)\s*$"""), "")).filterNot { it == "and" || it == "et" }

    /** Règle pure (testée) : le fichier porte-t-il un des noms connus ? Null : pas lisible, ou aucun nom connu. */
    fun named(name: String, titles: Collection<String>): Boolean? {
        val known = titles.map(::norm).filter { it.isNotEmpty() }.toSet()
        val mine = fileTitles(name).map { (t, _) -> t.filterNot { it == "and" || it == "et" } }
        if (known.isEmpty() || mine.isEmpty()) return null
        return mine.any { it in known }
    }

    data class Fiche(val id: Int, val names: List<String>, val year: Int?)

    /** Règle pure (testée) : ce que TMDB dit du titre écrit dans le fichier ([self] = le film demandé, 0 si inconnu). */
    fun avis(name: String, self: Int, found: List<Fiche>): Avis {
        val exact = fileTitles(name).flatMap { (t, y) ->
            found.filter { f -> f.names.any { norm(it) == t.filterNot { w -> w == "and" || w == "et" } } && (y == null || f.year == null || kotlin.math.abs(f.year - y) <= 1) }
        }
        return when {
            self > 0 && exact.any { it.id == self } -> Avis.OUI
            self > 0 && exact.isNotEmpty() -> Avis.AUTRE
            else -> Avis.INCONNU
        }
    }

    /** Un candidat retenu ; [doubt] : pourquoi il sera « à vérifier » (null : rien à signaler). */
    data class Choix(val stream: Stream, val doubt: String?)

    /** Garde l'ordre ; retire les autres films ; les noms inconnus passent en dernier, signalés. */
    suspend fun sort(list: List<Stream>, imdbId: String?, titles: Collection<String>, ask: suspend (String) -> Pair<Int, List<Fiche>>? = { tmdb(imdbId, it) }): List<Choix> {
        if (titles.any { GALA.containsMatchIn(it) }) return list.map { Choix(it, null) }
        val good = ArrayList<Choix>(); val last = ArrayList<Choix>()
        val seen = HashMap<String, Avis>()
        for (s in list) {
            val name = StreamAutoPlaySelector.streamText666(s)
            if (named(name, titles) != false) { good += Choix(s, null); continue }
            val title = fileTitles(name).first().first.joinToString(" ")
            val a = seen[title] ?: (if (seen.size >= MAX_ASK) Avis.INCONNU else ask(title)?.let { (self, f) -> avis(name, self, f) } ?: Avis.INCONNU).also { seen[title] = it }
            when (a) {
                Avis.OUI -> good += Choix(s, null)
                Avis.AUTRE -> Unit
                Avis.INCONNU -> last += Choix(s, "le fichier s'appelle « $title »")
            }
        }
        return good + last
    }

    private const val MAX_ASK = 6

    private suspend fun tmdb(imdbId: String?, title: String): Pair<Int, List<Fiche>>? = withContext(Dispatchers.IO) {
        val key = BuildConfig.TMDB_API_KEY
        if (key.isBlank() || imdbId?.startsWith("tt") != true) return@withContext null
        runCatching {
            val self = JSONObject(Http666.get("https://api.themoviedb.org/3/find/$imdbId?api_key=$key&external_source=imdb_id", 10_000) ?: return@withContext null)
                .optJSONArray("movie_results")?.optJSONObject(0)?.optInt("id") ?: 0
            val q = java.net.URLEncoder.encode(title, "UTF-8")
            val out = ArrayList<Fiche>()
            for (lang in listOf("fr-FR", "en-US")) {
                val arr = JSONObject(Http666.get("https://api.themoviedb.org/3/search/movie?api_key=$key&language=$lang&query=$q", 10_000) ?: continue).optJSONArray("results") ?: continue
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { o ->
                    out += Fiche(o.optInt("id"), listOf(o.optString("title"), o.optString("original_title")).filter { it.isNotBlank() }, o.optString("release_date").take(4).toIntOrNull())
                }
            }
            self to out.toList()
        }.getOrNull()
    }

    /** Le nom d'origine du fichier et le cavalier, gardés avec l'enregistrement. Jamais de lien ni de clé. */
    fun origin(s: Stream): String = origin(StreamAutoPlaySelector.streamText666(s), StreamAutoPlaySelector.cavalier666(s) ?: s.addonName)
    fun origin(text: String?, from: String?): String =
        listOfNotNull(clean(text.orEmpty()).split(Regex("""\s+""")).filterNot { "://" in it || it.startsWith("magnet:") || Regex("""(?i)(key|token|passkey)=""").containsMatchIn(it) }.joinToString(" ").take(200).ifBlank { null }, from?.takeIf { it.isNotBlank() && "://" !in it })
            .joinToString(" · ")
}
