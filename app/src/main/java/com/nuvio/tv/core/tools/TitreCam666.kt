package com.nuvio.tv.core.tools

import java.text.Normalizer

/**
 * 30/12 (David : « Cat Cam » sans aucun lien VF) : le mot « Cam » du TITRE était pris pour une version filmée en
 * salle. Règle pure (testée) : le titre du film est retiré du texte avant de chercher CAM / TS / MD… Un vrai CAM
 * reste écarté. Titre d'un seul mot (« Cam ») : retiré seulement s'il est suivi de l'année.
 */
object TitreCam666 {
    /**
     * 30/12 : étiquettes « filmé en salle / copie de presse » collées ou rares (HDCAMRip, HQCAM, TSRip, HDTSRip, DVDSCR…)
     * qui passaient. S'ajoute aux filtres existants, sans rien en retirer.
     */
    const val RARES = """(?<![A-Za-z0-9])(?:(?:HD|HQ)CAM(?:RIP)?|CAMRIP|(?:HD|HQ)TS(?:RIP)?|TSRIP|HDTC(?:RIP)?|TCRIP|TELE[ ._-]?SYNC|TELE[ ._-]?CINE|(?:DVD|HD|BD|WEB)?SCR(?:EENER)?)(?![A-Za-z0-9])"""

    private val YEAR_END = Regex("""\s*\(\d{4}\)\s*$""")
    private val NOT_WORD = Regex("""[^A-Za-z0-9]+""")

    private fun plain(t: String): String =
        Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("""\p{Mn}+"""), "")

    /** [text] sans le titre du film, seulement si ce titre contient lui-même un mot attrapé par [filter]. */
    fun without(text: String, titles: Collection<String>, filter: Regex): String {
        val risky = titles.map { plain(it.replace(YEAR_END, "")) }.filter { filter.containsMatchIn(it) }
        if (risky.isEmpty()) return text
        var out = plain(text)
        for (t in risky.sortedByDescending { it.length }) {
            val words = t.split(NOT_WORD).filter { it.isNotEmpty() }
            if (words.isEmpty()) continue
            val core = words.joinToString("[^A-Za-z0-9]+")
            val after = if (words.size > 1) "(?![A-Za-z0-9])" else "(?=[^A-Za-z0-9]+(?:19|20)[0-9]{2}(?![0-9]))"
            out = Regex("(?<![A-Za-z0-9])$core$after", RegexOption.IGNORE_CASE).replace(out, " ")
        }
        return out
    }
}
