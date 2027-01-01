package com.nuvio.tv.core.calendar

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/**
 * 01/01/2027 (David : « le cri d'un épisode ne doit jamais empêcher celui de la veille ou du lendemain »).
 *
 * Un épisode crié est noté par son numéro ET par son jour. Le jour servait à reconnaître le même épisode numéroté
 * autrement (11/11, NXT : Cinemeta puis TMDB), à ±1 jour près. Mais pour une série quotidienne, le jour de lundi
 * bloquait mardi. Maintenant, chaque jour noté est d'abord rendu à l'épisode qui a vraiment crié ; seul un jour qui
 * n'appartient plus à personne (l'épisode a changé de numéro) peut encore bloquer, et un seul épisode.
 * Règles pures (testées).
 */
object Voisins666 {
    private fun day(e: CalendarEpisode): LocalDate = e.airInstant.atZone(ZoneOffset.UTC).toLocalDate()
    private fun gap(a: LocalDate, b: LocalDate) = kotlin.math.abs(ChronoUnit.DAYS.between(a, b))

    /** Série quotidienne autour de cet épisode : un autre épisode à un ou deux jours. Jamais une émission datée (WWE, UFC…). */
    fun daily(e: CalendarEpisode, all: List<CalendarEpisode>): Boolean =
        !CalendarVfRule666.isDatedShow(e.seriesName) &&
            all.any { it.seriesId == e.seriesId && it.key != e.key && gap(day(it), day(e)) in 1..2 }

    /** Le jour américain de diffusion : celui des noms de fichiers, et le bon jour aussi pour une diffusion du soir en Europe. */
    fun nameDay(e: CalendarEpisode): LocalDate = nameDay(e.airInstant)
    fun nameDay(at: java.time.Instant): LocalDate = at.atZone(ZoneId.of("America/New_York")).toLocalDate()

    /**
     * Les épisodes de [all] déjà criés (ou déjà mis de côté) d'après la mémoire [noted]. [all] doit contenir la série
     * entière autour des épisodes qui intéressent, pas seulement ceux qui restent à crier.
     */
    fun already(all: List<CalendarEpisode>, noted: Set<String>): Set<String> {
        val out = HashSet<String>()
        for ((id, list) in all.groupBy { it.seriesId }) {
            val eps = list.distinctBy { it.key }.sortedBy { it.airInstant }
            val (owners, others) = eps.partition { it.key in noted }
            out += owners.map { it.key }
            val free = noted.mapNotNull { n ->
                if (n.startsWith("$id@") && '#' !in n) runCatching { LocalDate.parse(n.substringAfterLast('@')) }.getOrNull() else null
            }.toSortedSet()
            // 1. chaque jour noté est rendu à un épisode qui a vraiment crié (à ±1 jour : les deux sources datent parfois autrement)
            for (o in owners) free.firstOrNull { gap(it, day(o)) <= 1 }?.let { free -= it }
            // 2. un jour qui reste = un épisode qui a changé de numéro : le même jour d'abord…
            val rest = others.filter { it.twinRank666 < 0 }.toMutableList()
            for (e in rest.toList()) if (free.remove(day(e))) { out += e.key; rest -= e }
            // … puis à ±1 jour, sauf dans une série quotidienne (le voisin est un autre épisode : mieux vaut crier)
            for (e in rest) if (!daily(e, eps)) free.firstOrNull { gap(it, day(e)) <= 1 }?.let { free -= it; out += e.key }
        }
        return out
    }
}
