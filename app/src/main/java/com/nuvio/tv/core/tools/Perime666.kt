package com.nuvio.tv.core.tools

/**
 * 01/01/2027 (lot 3, problème 17) : une VF confirmée l'était à vie, sans jamais être revérifiée, et l'autre Shield
 * rendait celle qu'on retirait. Règles pures (testées) :
 *  - une piste française ENTENDUE à la lecture est définitive ;
 *  - les autres preuves sont revérifiées tous les 30 jours ;
 *  - retrait seulement après DEUX vérifications complètes sans VF, à 7 jours d'écart au moins, TOUS les cavaliers ayant
 *    répondu (David). Une panne, une réponse partielle ou un « VF ? » ne comptent jamais.
 * Un retrait ne touche ni aux enregistrements, ni à ce qui attend d'être enregistré.
 */
object Perime666 {
    private const val DAY = 86_400_000L
    const val RECHECK_MS = 30 * DAY
    const val GAP_MS = 7 * DAY
    /** Après une vérification incomplète : nouvel essai 12 h après. */
    const val RETRY_MS = 12 * 3_600_000L
    /** Au plus 12 titres par jour, 2 par passage (les cavaliers ne sont jamais pris en rafale). */
    const val PER_DAY = 12
    const val PER_PASS = 2

    /** DOUTEUX : tous ont répondu, sans VF sûre mais avec un « VF ? » → rien n'est retiré, on redemande 7 jours après. */
    enum class Verdict { VF, RIEN, INCOMPLET, DOUTEUX }
    enum class Suite { GARDER, DOUTE, RETIRER, ATTENDRE }

    // ---------- ce qui est noté : « DUB|date[|r][|p][|h] » (les anciennes versions savent le lire) ----------
    const val HEARD = "|h"
    fun isDub(raw: String?) = raw != null && raw.startsWith("DUB")
    fun heard(raw: String?) = isDub(raw) && raw!!.split('|').drop(2).any { it == "h" }
    fun date(raw: String?): Long = raw?.split('|')?.getOrNull(1)?.toLongOrNull() ?: 0L

    /** Ce titre est-il à revérifier maintenant ? [doubt] = date de la 1re vérification complète sans VF. */
    fun due(raw: String?, doubt: Long?, now: Long): Boolean = when {
        !isDub(raw) || heard(raw) -> false
        doubt != null -> now - doubt >= GAP_MS
        else -> now - date(raw) >= RECHECK_MS
    }

    /** Une réponse : [vf] = il montre une VF, [maybe] = un « VF ? » ou un MULTi, [complete] = il a vraiment tout répondu. */
    data class Avis(val vf: Boolean, val maybe: Boolean, val complete: Boolean)

    /** [expected] = nombre de cavaliers attendus : s'il en manque un seul, rien n'est conclu. */
    fun verdict(answers: List<Avis>, expected: Int): Verdict = when {
        answers.any { it.vf } -> Verdict.VF
        expected <= 0 || answers.size < expected || answers.any { !it.complete } -> Verdict.INCOMPLET
        answers.any { it.maybe } -> Verdict.DOUTEUX
        else -> Verdict.RIEN
    }

    fun suite(v: Verdict, doubt: Long?, now: Long): Suite = when {
        v == Verdict.VF -> Suite.GARDER
        v == Verdict.INCOMPLET || v == Verdict.DOUTEUX -> Suite.ATTENDRE
        doubt == null -> Suite.DOUTE
        now - doubt >= GAP_MS -> Suite.RETIRER
        else -> Suite.ATTENDRE
    }

    // ---------- entre les deux Shield : la dernière information gagne ----------

    /** VF reçue de l'autre Shield : ce qu'il faut garder ici. [retired] = date du retrait fait ici (null : aucun). */
    fun mergeVf(here: String?, retired: Long?, there: String): String? = when {
        !isDub(there) -> here
        heard(here) -> here
        heard(there) -> there
        retired != null && date(there) <= retired -> here
        !isDub(here) -> there
        date(there) > date(here) -> there
        else -> here
    }

    /** Retrait reçu de l'autre Shield : s'applique-t-il ici ? Jamais contre une piste entendue ou une preuve plus récente. */
    fun acceptsRetire(here: String?, retiredThere: Long): Boolean = isDub(here) && !heard(here) && date(here) <= retiredThere
}
