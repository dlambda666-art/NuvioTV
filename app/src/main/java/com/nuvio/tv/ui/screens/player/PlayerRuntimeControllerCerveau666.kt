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
/** 14/12 : générique appris par sa durée (« frank-duree:123.4 ») */
internal const val FRANK_DUREE_666 = "frank-duree:"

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
    // 14/12 : appuis espacés jusqu'à 8 s = un seul saut ; 30/12 (Quatrième dimension, rien d'appris en 5 épisodes) : 15 s
    if (w.anchorMs < 0 || now - w.at > 15_000L) w.anchorMs = fromMs
    w.targetMs = toMs
    w.at = now
    w.job?.cancel()
    w.job = scope.launch {
        delay(15_000L)
        val a = w.anchorMs
        val t = w.targetMs
        w.anchorMs = -1L
        if (a >= 0 && t > a) Cerveau666.noteIntroSkip(context, series, a / 1000.0, t / 1000.0)
    }
}

/** Ajoute le générique appris si aucune base (IntroDB, chapitres…) n'en donne un pour cet épisode. */
internal fun PlayerRuntimeController.withLearnedIntro666(intervals: List<SkipInterval>): List<SkipInterval> {
    if (intervals.any { it.type in setOf("intro", "op", "opening", "mixed-op") }) return intervals
    Cerveau666.learnedIntro(context, series666())?.let { learned ->
        return intervals + SkipInterval(startTime = learned.first, endTime = learned.second, type = "intro", provider = "frank")
    }
    // 14/12 : générique qui ne commence pas toujours au même moment → bouton pendant la fenêtre des départs vus ;
    // il saute la durée apprise à partir de l'instant où tu appuies (jamais tout seul)
    val byDur = Cerveau666.learnedIntroByDuration(context, series666()) ?: return intervals
    return intervals + SkipInterval(startTime = byDur.first, endTime = byDur.second, type = "intro", provider = FRANK_DUREE_666 + byDur.third)
}
