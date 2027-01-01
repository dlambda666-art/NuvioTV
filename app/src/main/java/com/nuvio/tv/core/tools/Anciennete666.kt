package com.nuvio.tv.core.tools

import java.time.LocalDate

/**
 * 01/01/2027 (David, règle fondamentale) : aucun film sorti avant 2025 n'est pris en compte (nouveautés VF, cri,
 * enregistrement auto, listes) ; tous ceux de 2025 et après le sont. Avant, le plancher était « cette année et l'an
 * dernier » : il avançait tout seul, et le 1er janvier 2027 les films de 2025 sont sortis du guetteur.
 * Seulement les FILMS : une série ou une émission commencée avant 2025 (WWE Raw, 1993) n'est pas concernée.
 */
object Anciennete666 {
    const val MIN_YEAR = 2025
    private val NAME_YEAR = Regex("""\((\d{4})\)\s*$""")

    /** Règle pure (testée) : année inconnue → gardé (on ne perd pas une vraie nouveauté). */
    fun filmOk(year: Int?): Boolean = year == null || year >= MIN_YEAR

    /** Règle pure (testée) : la vraie date de 1re sortie l'emporte, sinon l'année écrite dans « Film (2026) ». */
    fun filmOk(name: String?, released: LocalDate?): Boolean =
        filmOk(released?.year ?: name?.let { NAME_YEAR.find(it)?.groupValues?.get(1)?.toIntOrNull() })
}
