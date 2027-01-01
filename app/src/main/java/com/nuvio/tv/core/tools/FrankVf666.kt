package com.nuvio.tv.core.tools

import android.content.Context

/**
 * 666TVF : la Shield prévient Frank quand elle a la preuve qu'un film / une série est en VF
 * (Affection, 28/10 : VF trouvée par StreamFusion et Lumio, mais French-Stream disait VOSTFR,
 * donc absent de « En VF cette semaine »).
 *  - preuve forte : piste audio française dans le fichier lu ;
 *  - preuve par le nom : release marquée TRUEFRENCH / VFF / VFQ / VF2 / VFI (jamais un « MULTi »).
 * Seuls l'identifiant du titre et son type partent ; jamais de clé, de lien ni de config.
 */
object FrankVf666 {

    // 666TVF (03/11) : « FRENCH » seul compte aussi (Resident Evil était en FRENCH et rien n'a crié).
    // « SUBFRENCH », « FRENCH SUBS » ou un VOSTFR à côté = des sous-titres, pas une VF.
    private val SURE_VF = Regex("""(?i)(?<![a-z0-9])(TRUE[ ._-]?FRENCH|FRENCH|VFF|VFQ|VF2|VFI)(?![a-z0-9])""")
    private val UNSURE = Regex("""(?i)VF ?\?|(?<![a-z0-9])(VOST(FR)?|STFR|SUB[ ._-]?FRENCH|FRENCH[ ._-]?(SUBS?|SUBBED|SUBTITLES?))(?![a-z0-9])""")

    /**
     * Vrai si le nom de la release annonce une VF sûre (pas un MULTi incertain).
     * 01/01 (lot 3) : [titles] = les noms connus du titre ; le « French » du titre ne compte pas.
     */
    fun isSureVfRelease(text: String?, titles: Collection<String> = emptyList()): Boolean =
        !text.isNullOrBlank() && SURE_VF.containsMatchIn(text) && !UNSURE.containsMatchIn(text) && !TitreVf666.fooled(text, titles)

    private val STRONG = Regex("""(?i)(?<![a-z0-9])(TRUE[ ._-]?FRENCH|VFF|VFQ|VF2|VFI)(?![a-z0-9])""")
    private val MAYBE = Regex("""(?i)VF ?\?""")
    private val PLAIN_VF = Regex("""(?i)(?<![a-z0-9])(VF|VOF)(?![a-z0-9])(?! ?\?)""")

    /** Une vraie piste VFF / VFQ / VF2 / VFI / TRUEFRENCH écrite à côté d'un VOSTFR reste une VF. */
    fun strongVf(text: String): Boolean = STRONG.containsMatchIn(text) && !MAYBE.containsMatchIn(text)

    /**
     * 01/01 (lot 3) — David : « toute sortie en VF, VFF, VFQ ou MULTi VF doit s'enregistrer ». Règle pure (testée) :
     * comme [isSureVfRelease], plus « VF » et « MULTi VF » tout court (nom du fichier ou étiquette du cavalier).
     * Un « VF ? », un VOSTFR seul et le « French » du titre ne comptent toujours pas.
     */
    fun announcesVf(text: String?, titles: Collection<String> = emptyList()): Boolean {
        if (text.isNullOrBlank()) return false
        if (strongVf(text)) return true
        return (SURE_VF.containsMatchIn(text) || PLAIN_VF.containsMatchIn(text)) &&
            !UNSURE.containsMatchIn(text) && !TitreVf666.fooled(text, titles)
    }

    /**
     * 01/01 (lot 3, problème 4) — règle pure (testée) : ce fichier d'épisode peut-il s'enregistrer tout seul ?
     * Une VF annoncée, un drapeau 🇫🇷, ou un MULTi d'une équipe dont la Shield sait qu'elle met la VF.
     * Un fichier sans langue, ou ENGLISH, attend : la VF est recherchée de nouveau.
     */
    fun episodeVf(text: String?, titles: Collection<String> = emptyList()): Boolean {
        if (announcesVf(text, titles)) return true
        if (text.isNullOrBlank() || UNSURE.containsMatchIn(text) || TitreVf666.fooled(text, titles)) return false
        return "🇫🇷" in text || (MULTI.containsMatchIn(text) && text.lines().any { Groups666.isFrench(it) })
    }
    private val MULTI = Regex("""(?i)(?<![a-z0-9])MULTI(?![a-z0-9])""")

    /** Identifiant que Frank comprend : tt… (IMDb) seulement. */
    fun frankId(contentId: String?): String? =
        contentId?.substringBefore(":")?.takeIf { Regex("^tt\\d+$", RegexOption.IGNORE_CASE).matches(it) }?.lowercase()

    /** 666TVF (09/11) : plus rien n'est envoyé (Frank mis en pause par Hugging Face). Gardé pour les appels restants. */
    @Suppress("UNUSED_PARAMETER")
    fun confirm(context: Context, contentId: String?, contentType: String?, source: String) = Unit
}
