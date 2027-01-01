package com.nuvio.tv.core.calendar

import java.time.LocalDate

/**
 * 666TVF (07/11) : un résultat de cavalier prouve-t-il que CET épisode est en VF ?
 * SmackDown : la cloche a sonné « VF dispo » parce que Lumio renvoyait un lien… de la semaine
 * passée ; AHS S13 pareil. Avant, n'importe quel lien http comptait. Maintenant on écarte :
 *  - les VF douteuses (« VF ? », VOSTFR, SUBFRENCH…) ;
 *  - un autre épisode (SxxEyy différent) ;
 *  - une autre date (WWE, UFC… : 2026.10.31 pour un épisode du 06/11) — à un jour près ;
 *  - le 720p et moins (jamais regardé).
 */
object CalendarVfRule666 {
    private val UNSURE = Regex("""(?i)VF ?\?|(?<![a-z0-9])(VOST(FR)?|STFR|SUB[ ._-]?FRENCH|FRENCH[ ._-]?(SUBS?|SUBBED|SUBTITLES?))(?![a-z0-9])""")
    private val EPISODE = Regex("""(?i)(?<![a-z0-9])S(\d{1,2})[ ._-]?E(\d{1,3})(?!\d)""")
    private val YMD = Regex("""(?<!\d)(20\d{2})[ ._/-](\d{1,2})[ ._/-](\d{1,2})(?!\d)""")
    private val DMY = Regex("""(?<!\d)(\d{1,2})[ ._/-](\d{1,2})[ ._/-](20\d{2})(?!\d)""")
    private val HD = Regex("""(?i)(1080p|1440p|2160p|\b4k\b|\buhd\b)""")
    private val LOW = Regex("""(?i)(?<![0-9])(720p|576p|480p|360p)""")

    /** Règle pure (testée). [airDates] = jours de diffusion admis (US et France). */
    fun counts(text: String, quality: String?, season: Int?, episode: Int?, airDates: Set<LocalDate>,
               titles: Collection<String> = emptyList()): Boolean =
        rejectReason(text, quality, season, episode, airDates, titles) == null

    /** 26/11 : la raison pour laquelle un résultat ne compte pas (pour le Rapport), ou null s'il compte. */
    fun rejectReason(text: String, quality: String?, season: Int?, episode: Int?, airDates: Set<LocalDate>,
                     titles: Collection<String> = emptyList(), daily: Boolean = false): String? {
        if (UNSURE.containsMatchIn(text) && !com.nuvio.tv.core.tools.FrankVf666.strongVf(text)) return "VF pas sûre"
        // 01/01 (lot 3) : « The.French.Toast » en anglais, étiqueté VF par le cavalier à cause du titre
        if (com.nuvio.tv.core.tools.TitreVf666.fooled(text, titles)) return "« French » du titre, pas une VF"
        if (season != null && episode != null) {
            val eps = EPISODE.findAll(text).map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }.toList()
            if (eps.isNotEmpty() && eps.none { (s, e) -> s == season && e == episode }) return "autre épisode"
        }
        if (airDates.isNotEmpty()) {
            val dates = (YMD.findAll(text).mapNotNull { m -> date(m.groupValues[1], m.groupValues[2], m.groupValues[3]) } +
                DMY.findAll(text).mapNotNull { m -> date(m.groupValues[3], m.groupValues[2], m.groupValues[1]) }).toList()
            // 01/01/2027 : série quotidienne sans SxxEyy dans le nom → le jour exact (±1 jour = l'épisode voisin)
            val exact = daily && !(season != null && episode != null && EPISODE.findAll(text).any { it.groupValues[1].toInt() == season && it.groupValues[2].toInt() == episode })
            val ok = if (exact) airDates else airDates.flatMap { listOf(it.minusDays(1), it, it.plusDays(1)) }.toSet()
            if (dates.isNotEmpty() && dates.none { it in ok }) return "autre date"
        }
        val q = listOfNotNull(quality, text).joinToString(" ")
        if (LOW.containsMatchIn(q) && !HD.containsMatchIn(q)) return "720p ou moins"
        // 01/01 (lot 3, problème 4) : sans aucune mention de VF, ce n'est pas une preuve
        if (!com.nuvio.tv.core.tools.FrankVf666.episodeVf(text, titles)) return "sans mention de VF"
        return null
    }

    private val DATED_SHOW = Regex("""(?i)\b(WWE|NXT|SmackDown|Raw|AEW|UFC|TNA|Dynamite|Collision)\b""")

    /** 26/11 — règle pure (testée) : émission datée (les noms de sorties portent la date, pas SxxEyy). */
    fun isDatedShow(seriesName: String?): Boolean = seriesName != null && DATED_SHOW.containsMatchIn(seriesName)

    private fun date(y: String, m: String, d: String): LocalDate? =
        runCatching { LocalDate.of(y.toInt(), m.toInt(), d.toInt()) }.getOrNull()

    /**
     * Règle pure (testée) : le texte nomme-t-il CET épisode ? SxxEyy identique, ou une date de
     * diffusion (à un jour près). Un titre sans numéro ni date ne prouve rien.
     */
    fun namesEpisode(text: String, season: Int?, episode: Int?, airDates: Set<LocalDate>, dated: Boolean = false, daily: Boolean = false): Boolean {
        // 26/11 (faux cri NXT S20E47 : pas encore sorti sur YGG) : pour une émission datée (WWE, UFC…), la
        // numérotation diffère d'un site à l'autre (PLE comptés ou non) : « S20E47 » seul ne prouve rien, il faut la date.
        if (!dated && season != null && episode != null &&
            EPISODE.findAll(text).any { it.groupValues[1].toInt() == season && it.groupValues[2].toInt() == episode }) return true
        if (airDates.isEmpty()) return false
        val ok = if (daily) airDates else airDates.flatMap { listOf(it.minusDays(1), it, it.plusDays(1)) }.toSet()
        val dates = YMD.findAll(text).mapNotNull { m -> date(m.groupValues[1], m.groupValues[2], m.groupValues[3]) } +
            DMY.findAll(text).mapNotNull { m -> date(m.groupValues[3], m.groupValues[2], m.groupValues[1]) }
        return dates.any { it in ok }
    }
}
