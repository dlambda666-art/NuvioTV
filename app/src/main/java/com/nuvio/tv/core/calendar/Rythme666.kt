package com.nuvio.tv.core.calendar

/**
 * 01/01/2027 (David) : la VF d'un épisode est guettée 30 jours après sa diffusion. Les 10 premiers jours, comme
 * avant (toutes les 20 à 30 min) ; ensuite une fois par jour. Règles pures (testées).
 *  - Jamais de trou au 10e jour : un épisode qui entre dans la phase lente n'a pas encore de prochain essai noté,
 *    il est donc vérifié tout de suite ; une VF déjà connue crie sans attendre.
 *  - Un cavalier en panne n'use pas la vérification du jour : nouvel essai 2 h après.
 */
object Rythme666 {
    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR
    const val FAST_DAYS = 10L
    const val MAX_DAYS = 30L
    /** Une série jamais suivie dans la phase lente : ses VF de plus de 12 jours s'enregistrent sans crier. */
    const val QUIET_DAYS = 12L
    /** Au plus 10 épisodes lents par tour de 20 min (les cavaliers ne sont jamais pris en rafale). */
    const val PER_TURN = 10

    fun slow(airMs: Long, now: Long): Boolean = now - airMs > FAST_DAYS * DAY

    /** [nextAt] = null : jamais vérifié dans la phase lente → tout de suite. Une heure absurde (horloge) ne bloque pas. */
    fun due(nextAt: Long?, now: Long): Boolean = nextAt == null || now >= nextAt || nextAt - now > DAY + HOUR

    fun next(state: VfState, now: Long): Long = if (state == VfState.NOT_YET) now + DAY else now + 2 * HOUR

    /** 1er passage sur une série ([known] = faux) : pas d'avalanche de cris pour de vieux épisodes. */
    fun quiet(known: Boolean, airMs: Long, now: Long): Boolean = !known && now - airMs > QUIET_DAYS * DAY
}
