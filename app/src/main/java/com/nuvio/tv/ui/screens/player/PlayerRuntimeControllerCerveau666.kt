package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.tools.Cerveau666
import com.nuvio.tv.data.repository.SkipInterval
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 6/12 (cerveau) : Frank apprend où est le générique d'une série en te regardant le sauter à la main
 * (avance rapide au début d'un épisode). Les appuis rapprochés (< 4 s) comptent pour un seul saut.
 */
internal object IntroWatch666 {
    @Volatile var anchorMs = -1L
    @Volatile var targetMs = 0L
    @Volatile var at = 0L
    var job: Job? = null
}

/** La série en cours (null pour un film). */
internal fun PlayerRuntimeController.series666(): String? =
    contentId?.takeIf { _uiState.value.currentSeason != null && _uiState.value.currentEpisode != null && it.isNotBlank() }

internal fun PlayerRuntimeController.learnUserSeek666(fromMs: Long, toMs: Long) {
    val series = series666() ?: return
    val now = android.os.SystemClock.elapsedRealtime()
    val w = IntroWatch666
    if (w.anchorMs < 0 || now - w.at > 4_000L) w.anchorMs = fromMs
    w.targetMs = toMs
    w.at = now
    w.job?.cancel()
    w.job = scope.launch {
        delay(4_000L)
        val a = w.anchorMs
        val t = w.targetMs
        w.anchorMs = -1L
        if (a >= 0 && t > a) Cerveau666.noteIntroSkip(context, series, a / 1000.0, t / 1000.0)
    }
}

/** Ajoute le générique appris si aucune base (IntroDB, chapitres…) n'en donne un pour cet épisode. */
internal fun PlayerRuntimeController.withLearnedIntro666(intervals: List<SkipInterval>): List<SkipInterval> {
    if (intervals.any { it.type in setOf("intro", "op", "opening", "mixed-op") }) return intervals
    val learned = Cerveau666.learnedIntro(context, series666()) ?: return intervals
    return intervals + SkipInterval(startTime = learned.first, endTime = learned.second, type = "intro", provider = "frank")
}
