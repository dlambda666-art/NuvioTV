package com.nuvio.tv.core.tools

import java.text.Normalizer

/**
 * 01/01 (lot 3, problème 3) : « The.French.Dispatch.2021.1080p », « French.Kiss.1995.1080p » et l'épisode
 * « The.French.Toast » passaient pour de la VF : le mot « French » du TITRE était pris pour la langue.
 *
 * Cette règle ne sait qu'une chose : dire qu'un texte déjà reconnu VF ne l'est QUE par son titre ([fooled]).
 * Elle n'accepte jamais rien de nouveau. VFF, VFQ, VF2, VFI et TRUEFRENCH restent des preuves partout.
 */
object TitreVf666 {
    private val WORD = Regex("""[\p{L}\p{N}]+""")
    private val YEAR = Regex("""(?:19|20)\d{2}""")
    private val EPISODE = Regex("""s\d{1,2}(?:e\d{1,3})*|e\d{1,3}|\d{1,2}x\d{1,3}""")
    private val YEAR_END = Regex("""\s*\(\d{4}\)\s*$""")
    private val STRONG = Regex("""(?i)(?<![a-z0-9])(TRUE[ ._-]?FRENCH|VFF|VFQ|VF2|VFI)(?![a-z0-9])""")
    /** L'étiquette posée par un cavalier (« 🇫🇷 VF ») : il l'a déduite du nom, donc du titre piège. */
    private val LABEL = Regex("""(?i)🇫🇷\s*(?:(?:MULTI\s*)?VF|FRENCH|FRAN[CÇ]AIS)(?![a-z0-9])""")

    /** Ce qui suit normalement la langue dans un nom de fichier (jamais un mot de titre, pour cette règle). */
    private val TECH = Regex(
        """\d{3,4}[pi]|[248]k(?:light)?|u?hd\w*|sd|sdr|web\w*|dl|rip|blu|ray|bluray|br\w*rip|bd\w*|dvd\w*|hdtv\w*|tv\w*|[xh]26[45]|[xh]|hevc|avc|av1|xvid|divx|""" +
            """dv|dovi|dolby|vision|(?:8|10|12)bits?|aac\w*|e?ac3|ddp?\w*|dts\w*|truehd|atmos|flac|opus|mp3|ma|m?hd|light|remux|hybrid|""" +
            """multi|dual|vff|vfq|vf2|vfi|vf|vof|vo|vost\w*|stfr|st|subs?|subbed|subtitles?|subfrench|truefrench|french|francais\w*|fr|fra|fre|""" +
            """en|eng|english|canadian|canada|quebec|quebecois|belgian|ad|ld|md|cam\w*|ts\w*|tc|scr\w*|""" +
            """audio|dub|dubbed|version|track|commentary|commentaires?|commentators?|announce\w*|team|desk|proper|repack|rerip|real|read|nfo|final|internal|custom|uncut|unrated|uncensored|extended|""" +
            """theatrical|directors?|cut|edition|remastered|restored|imax|open|matte|ppv|complete|integrale?|season|saison|episode|part|""" +
            """amzn|nf|netflix|dsnp|disney|atvp|hmax|max|hulu|pcok|pmtp|itunes|it|adn|cr|tf1|m6|canal|mycanal|arte|ocs|salto|rtbf|auvio|rtl|paramount|peacock|crave|noovo|illico|toutv|stan|tubi|pluto|prime|amazon|apple|""" +
            """mkv|mp4|avi|m2ts"""
    )

    private class Mot(val raw: String, val norm: String, val at: IntRange)

    private fun words(line: String): List<Mot> = WORD.findAll(line).map { m ->
        Mot(m.value, Normalizer.normalize(m.value, Normalizer.Form.NFD).replace(Regex("""\p{Mn}+"""), "").lowercase(), m.range)
    }.toList()

    private fun tech(w: Mot) = TECH.matches(w.norm)
    private fun year(w: Mot) = YEAR.matches(w.norm)

    /** « French » reconnu comme un mot d'un titre connu : même voisin que dans ce titre. */
    private fun knownTitle(w: List<Mot>, i: Int, titles: List<List<String>>): Boolean = titles.any { t ->
        t.indices.any { k ->
            t[k] == "french" && when {
                k + 1 < t.size -> w.getOrNull(i + 1)?.norm == t[k + 1]
                k > 0 -> w.getOrNull(i - 1)?.norm == t[k - 1]
                // film qui s'appelle « French » : seulement juste devant l'année ou l'épisode
                else -> w.getOrNull(i + 1)?.let { year(it) || EPISODE.matches(it.norm) } == true
            }
        }
    }

    /**
     * Titre inconnu : « French » écrit comme un mot (pas FRENCH), suivi d'un mot qui n'a rien de technique,
     * et placé là où se trouve le titre (avant l'année / SxxEyy, ou entre SxxEyy et les mots techniques).
     */
    private fun looksTitle(w: List<Mot>, i: Int): Boolean {
        if (w[i].raw == w[i].raw.uppercase()) return false
        val next = w.getOrNull(i + 1) ?: return false
        if (tech(next) || year(next) || EPISODE.matches(next.norm)) return false
        val stop = w.drop(i + 1).firstOrNull { tech(it) || year(it) || EPISODE.matches(it.norm) } ?: return false
        if (year(stop) || EPISODE.matches(stop.norm)) return true
        // juste après SxxEyy : un mot en majuscules (étiquette, équipe) n'est pas la suite d'un titre
        if (next.raw == next.raw.uppercase()) return false
        val before = w.take(i).lastOrNull { tech(it) || EPISODE.matches(it.norm) } ?: return false
        return EPISODE.matches(before.norm)
    }

    /** Règle pure (testée) : le « French » du texte ne vient que du titre, et rien d'autre n'y prouve la VF. */
    fun fooled(text: String?, titles: Collection<String> = emptyList()): Boolean {
        if (text.isNullOrBlank() || !text.contains("french", ignoreCase = true)) return false
        if (STRONG.containsMatchIn(text)) return false
        val known = titles.map { t -> words(t.replace(YEAR_END, "")).map { it.norm } }.filter { "french" in it }
        var trapped = false
        for (line in text.replace(LABEL, " ").lines()) {
            val w = words(line)
            val inTitle = w.indices.filter { w[it].norm == "french" && (knownTitle(w, it, known) || looksTitle(w, it)) }.toSet()
            if (inTitle.isEmpty()) continue
            trapped = true
            // la langue écrite dans ce même nom : une vraie VF reste une vraie VF
            if (w.indices.any { it !in inTitle && w[it].norm in PROOF && w.getOrNull(it - 1)?.norm !in SUBS }) return false
        }
        return trapped
    }
    private val PROOF = setOf("french", "vf", "vof", "fr", "francais", "francaise")
    private val SUBS = setOf("sub", "subs", "st", "titres", "titre", "vost")

    /** Vrai s'il vaut la peine de demander les autres noms du film (TMDB) avant de juger. */
    fun doubtful(text: String?): Boolean = !text.isNullOrBlank() && !STRONG.containsMatchIn(text) && text.lines().any { line ->
        val w = words(line)
        w.indices.any { i ->
            w[i].norm == "french" && w.getOrNull(i + 1)?.let { n -> if (year(n)) w[i].raw != w[i].raw.uppercase() else !tech(n) } == true
        }
    }
}
