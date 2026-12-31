package com.nuvio.tv.core.tools

/**
 * 31/12 (lot 1) : deux œuvres différentes peuvent porter le même nom (« Charmed » 1998 et 2018, « Le Bossu »…).
 * On les reconnaît à leur numéro de fiche (IMDb, TMDB), jamais au titre seul. Règles pures (testées).
 */
object Oeuvre666 {
    enum class Same { YES, NO, UNKNOWN }

    /** « tt123:4:5 » → « tt123 » ; « tmdb:42:1:2 » → « tmdb:42 ». Null si pas de fiche. */
    fun key(contentId: String?, videoId: String? = null): String? {
        val raw = (contentId?.takeIf { it.isNotBlank() } ?: videoId?.takeIf { it.isNotBlank() })?.trim() ?: return null
        Regex("^tt\\d+").find(raw)?.let { return it.value }
        Regex("^tmdb:(?:movie:|tv:|series:)?(\\d+)").find(raw)?.let { return "tmdb:" + it.groupValues[1] }
        return raw.split(':').take(2).joinToString(":")
    }

    private fun source(k: String) = if (k.startsWith("tt")) "tt" else k.substringBefore(':')

    /** @param imdbOf l'IMDb déjà connu d'une fiche TMDB (null si on ne le sait pas) */
    fun same(a: String?, b: String?, imdbOf: (String) -> String?): Same {
        if (a == null || b == null) return Same.UNKNOWN
        if (a == b) return Same.YES
        if (source(a) == source(b)) return Same.NO
        val (tmdb, other) = if (a.startsWith("tmdb:")) a to b else b to a
        if (!tmdb.startsWith("tmdb:") || !other.startsWith("tt")) return Same.UNKNOWN
        val imdb = imdbOf(tmdb) ?: return Same.UNKNOWN
        return if (imdb == other) Same.YES else Same.NO
    }

    /**
     * Un film avec la même année et le même titre, sans fiche pour les départager : c'est le même.
     * Un épisode ou un film sans année : on ne peut pas le savoir → les deux sont gardés.
     */
    fun decide(same: Same, episode: Boolean, year: String?): Boolean =
        same == Same.YES || (same == Same.UNKNOWN && !episode && !year.isNullOrBlank())

    private val TAG = Regex(""" \[(tt\d+|tmdb\d+)]$""")

    /** Ajouté au nom du fichier seulement s'il est déjà pris par une autre œuvre : « Charmed S01E01 [tt6394324] ». */
    fun tag(key: String?): String? = key?.let { k -> " [" + k.replace(":", "") + "]" }?.takeIf { TAG.containsMatchIn("x$it") }

    /** Nom sans la marque, et la fiche lue dedans. */
    fun untag(name: String): Pair<String, String?> {
        val m = TAG.find(name) ?: return name to null
        val k = m.groupValues[1]
        return name.removeRange(m.range) to if (k.startsWith("tmdb")) "tmdb:" + k.removePrefix("tmdb") else k
    }
}
