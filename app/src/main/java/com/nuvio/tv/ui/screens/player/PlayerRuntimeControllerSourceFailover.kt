package com.nuvio.tv.ui.screens.player

import android.util.Log
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamDebridCacheState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 666TV : passer tout seul au lien suivant.
 *
 * Quand la lecture échoue pour de bon (les nouvelles tentatives du lecteur sont épuisées
 * et le message d'erreur va s'afficher), on lance à la place le flux prêt suivant de la
 * liste, dans l'ordre des cavaliers choisi dans Outils 666 (Comet666 d'abord par défaut).
 * Idée reprise de Nuvio Arc (ysosrs123/NuvioTV-Fork, GPL-3.0), réécrite pour 666TV.
 *
 * - Jamais deux fois le même lien pour un même film / épisode ; 6 essais au maximum.
 * - 666TVF : un lien refusé par le serveur (HTTP 401/403/404/5xx) → les autres liens
 *   de la même source sont sautés (ils seraient refusés aussi), on passe à la suivante.
 * - Seulement des liens prêts à lire (http/https), jamais de torrent pair-à-pair.
 * - La lecture reprend au même endroit (progression enregistrée avant le changement).
 * - Rien trouvé : le message d'erreur habituel s'affiche.
 */
internal object SourceFailoverRules {
    const val MAX_FAILOVERS = 6
    const val LIST_WAIT_MS = 25_000L
    const val LIST_POLL_MS = 300L

    fun failoverKey(stream: Stream): String? =
        stream.getStreamUrl()?.takeIf { it.isNotBlank() }
            ?: (stream.infoHash ?: stream.clientResolve?.infoHash)?.lowercase()
                ?.let { "$it:${stream.fileIdx ?: stream.clientResolve?.fileIdx ?: -1}" }

    fun isPlayable(stream: Stream): Boolean {
        if (stream.isExternal()) return false
        // 666TVF (07/11) : lignes « Comet666 enquête / diagnostic » : de l'info, jamais un lien à lancer
        if (com.nuvio.tv.core.player.StreamAutoPlaySelector.isDiag666(stream)) return false
        when (stream.debridCacheStatus?.state) {
            null, StreamDebridCacheState.CACHED -> Unit
            else -> return false
        }
        // 666TVF : un torrent Comet666 confirmé en cache chez le débrideur est aussi un bon
        // candidat (Comet666 passe en tête) ; s'il échoue à la préparation, on enchaîne.
        if (stream.getStreamUrl().isNullOrBlank() && (stream.infoHash ?: stream.clientResolve?.infoHash) != null) {
            return stream.debridCacheStatus?.state == StreamDebridCacheState.CACHED
        }
        // Sinon, seulement des liens déjà prêts à lire (http/https).
        val url = stream.getStreamUrl()?.trim() ?: return false
        return url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
    }

    /** Premier flux jouable de la liste (déjà dans l'ordre 666TV) qui n'a pas encore été essayé. */
    fun selectNext(streams: List<Stream>, tried: Set<String>, season: Int? = null, episode: Int? = null): Stream? =
        streams.firstOrNull { stream ->
            val key = failoverKey(stream) ?: return@firstOrNull false
            key !in tried && isPlayable(stream) && sourceKey(stream) !in tried &&
                // 01/12 (David) : jamais un REMUX comme lien suivant (buffering)
                !com.nuvio.tv.core.player.StreamAutoPlaySelector.neverAuto666(stream) &&
                // 666TVF : jamais un autre épisode (vieux Raw) ni du Dolby Vision sans HDR (violet)
                !com.nuvio.tv.core.player.StreamAutoPlaySelector.autoPlayBlocked(stream, season, episode)
        }

    /** Clé « toute la source » (ex. Frenchio666), utilisée quand ses liens sont refusés. */
    fun sourceKey(stream: Stream): String =
        "source:" + (com.nuvio.tv.core.player.StreamAutoPlaySelector.cavalier666(stream) ?: displayName(stream)).lowercase()

    fun sourceKey(name: String?): String? = name?.takeIf { it.isNotBlank() }?.let { "source:" + it.lowercase() }

    /** Erreur venant du serveur du lien (refus, introuvable, panne) plutôt que du fichier. */
    /**
     * 15/11 — règle pure (testée) : lien refusé (401/403/410…) APRÈS avoir joué au moins 30 s,
     * jamais encore rafraîchi → on le relance à la même seconde au lieu de changer de lien.
     */
    fun shouldRefreshExpired(error: String, hasPlayed: Boolean, positionMs: Long, url: String?, refreshed: Set<String>): Boolean =
        !url.isNullOrBlank() && url !in refreshed && hasPlayed && positionMs >= 30_000L &&
            (isServerRefusal(error) || Regex("HTTP\\s*410|expired|expir", RegexOption.IGNORE_CASE).containsMatchIn(error))

    /**
     * 27/11 — règle pure (testée) : reprise après un changement de source. Si les deux fichiers n'ont pas
     * la même durée (écart > 1 %), la même seconde ne tombe pas au même moment du film (ex. 1 h 58 d'un
     * fichier de 2 h 00 = déjà le générique d'une version 25 i/s de 1 h 55) : on reprend au même
     * pourcentage. Durées inconnues ou presque égales → la même seconde.
     */
    fun mapResume666(positionMs: Long, oldDurationMs: Long, newDurationMs: Long): Long {
        if (positionMs <= 0L || oldDurationMs <= 0L || newDurationMs <= 0L) return positionMs
        val ratio = newDurationMs.toDouble() / oldDurationMs.toDouble()
        if (kotlin.math.abs(ratio - 1.0) <= 0.01) return positionMs
        return (positionMs * ratio).toLong().coerceIn(0L, (newDurationMs - 1_000L).coerceAtLeast(0L))
    }

    /**
     * 01/12 — règle pure (testée) : au bout du délai de démarrage, le lien est-il resté bloqué ? Pas
     * d'image du tout, ou une image mais toujours en chargement sans avoir avancé d'une seconde.
     */
    /**
     * 5/12 (David, Avengers : « ça charge au même endroit, même en revenant en arrière » ; un autre lien passait) —
     * règle pure (testée) : le lecteur recoince à moins de 4 s d'un endroit où il a déjà coincé, au moins 10 s
     * plus tard (pas la même attente) → c'est un passage abîmé du fichier. [stalls] : (position, heure) des
     * précédentes attentes sur ce lien.
     */
    fun sameSpotAgain666(stalls: List<Pair<Long, Long>>, posMs: Long, nowMs: Long): Boolean =
        posMs > 5_000L && stalls.any { (p, at) -> kotlin.math.abs(posMs - p) <= 4_000L && nowMs - at >= 10_000L }

    /** 10/12 — règle pure (testée) : un saut (reculer, avancer) ou une pause pendant la mesure du chien de garde. */
    fun userActedDuring666(lastSeekAtMs: Long, measuredAtMs: Long, pausedSeen: Boolean): Boolean =
        pausedSeen || lastSeekAtMs >= measuredAtMs

    fun stuckAtStart666(firstFrame: Boolean, buffering: Boolean, startPosMs: Long, nowPosMs: Long, wantsToPlay: Boolean = false): Boolean =
        !firstFrame || ((buffering || wantsToPlay) && nowPosMs - startPosMs < 1_000L)

    /** 16/11 : erreur due au réseau de la maison (câble, box) plutôt qu'au lien. */
    fun isNetworkError(error: String): Boolean =
        Regex(
            "IO_NETWORK|NETWORK_CONNECTION|UnknownHost|Unable to resolve|SocketTimeout|timed out|Connection reset|" +
                "ECONNRESET|ENETUNREACH|EHOSTUNREACH|Network is unreachable|Failed to connect|ConnectException|connection abort",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(error)

    /**
     * 16/11 — règle pure (testée) : coupure réseau pendant la lecture (Shield du haut, « Ethernet non
     * connecté »). Le lien n'y est pour rien : on attend le retour du réseau et on reprend à la même
     * seconde, au lieu de changer de lien (qui échouerait aussi). Il faut que le film ait déjà joué, et
     * que le réseau soit coupé en ce moment ou l'ait été il y a moins de 2 min ([dropAgoMs] : 0 = coupé,
     * -1 = jamais coupé).
     */
    fun shouldWaitForNetwork(error: String, hasPlayed: Boolean, linkedNow: Boolean, dropAgoMs: Long): Boolean =
        hasPlayed && isNetworkError(error) && (!linkedNow || dropAgoMs in 0L..120_000L)

    /** 16/11 : combien de temps on attend le réseau avant d'abandonner. */
    const val NETWORK_WAIT_MS = 180_000L

    fun isServerRefusal(error: String): Boolean =
        Regex("HTTP\\s*(40[134]|5\\d\\d)|BAD_HTTP_STATUS", RegexOption.IGNORE_CASE).containsMatchIn(error)

    /** Nom affiché : la source (StreamFusion666…) plutôt que le titre formaté (🗣️ 🇫🇷). */
    fun displayName(stream: Stream): String =
        stream.addonName.takeIf { it.isNotBlank() } ?: stream.name.orEmpty()
}

private fun PlayerRuntimeController.currentSourceRequestKey(): String? {
    return if (contentType in listOf("series", "tv") && currentSeason != null && currentEpisode != null) {
        val type = contentType ?: return null
        val vid = currentVideoId ?: contentId ?: return null
        buildSourceRequestKey(type, vid, currentSeason, currentEpisode)
    } else {
        val vid = contentId ?: return null
        buildSourceRequestKey(contentType ?: "movie", vid, null, null)
    }
}

/** 666TV : message quand le fichier n'a aucune piste française (déclenche le lien suivant). */
internal const val NETWORK_GONE_666 = "Plus de réseau depuis 3 min : relance quand internet est revenu"

private fun PlayerRuntimeController.waitForNetworkThenResume666() {
    val pos = _playbackTimeline.value.currentPosition
    Log.i(PlayerRuntimeController.TAG, "Network drop during playback → waiting, then resume at ${pos}ms")
    _uiState.update {
        it.copy(
            error = null, isBuffering = true, showLoadingOverlay = it.loadingOverlayEnabled,
            showStreamSourceIndicator = true, streamSourceIndicatorText = "Plus de réseau : reprise toute seule dès son retour…"
        )
    }
    hideStreamSourceIndicatorJob?.cancel()
    networkWaitJob666 = scope.launch {
        val deadline = System.currentTimeMillis() + SourceFailoverRules.NETWORK_WAIT_MS
        var back = false
        while (System.currentTimeMillis() < deadline) {
            if (kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.nuvio.tv.core.tools.Net666.internetUp() }) {
                back = true
                break
            }
            delay(3_000)
        }
        if (back) {
            _uiState.update { it.copy(streamSourceIndicatorText = "Réseau revenu : reprise à la même seconde") }
            scheduleDeferredPlayerReinitialize(fromPositionMs = pos)
            hideStreamSourceIndicatorJob = scope.launch {
                delay(4_000)
                _uiState.update { it.copy(showStreamSourceIndicator = false) }
            }
        } else {
            _uiState.update {
                it.copy(isBuffering = false, showLoadingOverlay = false, showStreamSourceIndicator = false, error = NETWORK_GONE_666)
            }
        }
    }
}

internal const val NO_FRENCH_AUDIO_666 = "Aucune piste audio française dans ce fichier"

/** 666TVF : torrent que le débrideur n'a pas pu préparer (déclenche le lien suivant). */
internal const val DEBRID_RESOLVE_FAILED_666 = "Le débrideur n'a pas pu préparer ce lien"

private fun TrackInfo.isFrench666(): Boolean {
    val lang = language?.lowercase()?.trim().orEmpty()
    if (lang.startsWith("fr")) return true
    val n = name.lowercase()
    return Regex("fran[cç]ais|french|\\bvf[fqi2]?\\b|truefrench").containsMatchIn(n)
}

private fun TrackInfo.knownOtherLanguage666(): Boolean {
    val lang = language?.lowercase()?.trim().orEmpty()
    return lang.isNotEmpty() && lang !in setOf("und", "unknown", "mul", "zxx", "mis") && !isFrench666()
}

/** 666TV : le lien n'a montré aucune image au bout de 35 s (chargement sans fin). */
internal const val STARTUP_TIMEOUT_666 = "Le lien ne démarre pas"
internal const val SAME_SPOT_666 = "Le fichier coince toujours au même endroit"

/** 5/12 (2) (David : « je rewind un peu et ça me sort du film ») : un chargement juste après un saut
 *  (retour en arrière, avance) est normal ; il ne compte jamais comme un passage abîmé. */
@Volatile internal var lastSeekAt666: Long = 0L
// 01/12 (David : reprise depuis la morgue, titre qui pulse sans fin) : 15 s au lieu de 25
private const val STARTUP_TIMEOUT_MS_666 = 16_000L

/** À appeler une fois à la création du lecteur. */
internal fun PlayerRuntimeController.observeSourceFailover() {
    scope.launch {
        _uiState.map { it.error }.distinctUntilChanged().collect { error ->
            if (error != null) maybeFailoverToNextSource(error)
        }
    }
    // 666TV : un lien qui charge sans jamais démarrer (titre qui pulse sans fin)
    // passe au lien suivant au bout de 25 s, au lieu de rester bloqué.
    // 18/12 (Super Frank apprend) : le lecteur qui recharge pendant la lecture (libmpv) → noté pour ce cavalier
    scope.launch {
        _uiState.map { it.isBuffering }.distinctUntilChanged().collect { buffering ->
            if (buffering && _playbackTimeline.value.currentPosition > 60_000L) runCatching { com.nuvio.tv.core.tools.Savoir666.stall(context) }
        }
    }
    scope.launch {
        var watchdog: kotlinx.coroutines.Job? = null
        _uiState.map { it.currentStreamUrl }.distinctUntilChanged().collect { url ->
            watchdog?.cancel()
            if (url.isNullOrBlank()) return@collect
            run {
                val st = _uiState.value
                val host = runCatching { android.net.Uri.parse(url).host }.getOrNull().orEmpty()
                com.nuvio.tv.core.tools.Lecteur666.start(context,
                    "${st.contentName ?: st.title} · lien « ${(st.currentStreamName ?: st.currentStreamAddonName).orEmpty().lines().firstOrNull().orEmpty().take(50)} » ($host) · départ à ${_playbackTimeline.value.currentPosition / 1000} s",
                    com.nuvio.tv.core.player.StreamAutoPlaySelector.cavalierFromBinge666(currentStreamBingeGroup) ?: st.currentStreamAddonName)
                // 18/12 (Super Frank apprend) : une note au début du lien, une à la fin
                runCatching {
                    com.nuvio.tv.core.tools.Savoir666.linkStart(context, contentId, currentSeason, currentEpisode,
                        com.nuvio.tv.core.player.StreamAutoPlaySelector.cavalierFromBinge666(currentStreamBingeGroup) ?: st.currentStreamAddonName,
                        st.currentStreamName, currentRelease666)
                }
            }
            watchdog = scope.launch {
                // 6/12 (David : « Reprendre depuis la morgue reste sur l'écran noir ») : le Rapport montrait une
                // première image puis plus rien, et le chien de garde se taisait : il comparait la position de
                // départ (0 s, avant le saut vers la reprise) à celle d'après le saut → « ça a avancé ».
                // Maintenant : on mesure si la lecture AVANCE entre +8 s et +16 s (après le saut de reprise).
                kotlinx.coroutines.delay(STARTUP_TIMEOUT_MS_666 / 2)
                val startPos666 = _playbackTimeline.value.currentPosition
                val measuredAt666 = android.os.SystemClock.elapsedRealtime()
                var pausedSeen666 = userPausedManually
                repeat(8) {
                    kotlinx.coroutines.delay(STARTUP_TIMEOUT_MS_666 / 16)
                    if (userPausedManually) pausedSeen666 = true
                }
                // 10/12 (David, Shield du haut : « quand je recule, ça sort du film » ; « en pause, ça reprend seul ») :
                // reculer dans les 16 premières secondes faisait croire au chien de garde que la lecture n'avançait
                // pas → lien suivant (qui reprenait en lecture, et le changement de lecteur faisait mourir Frank).
                // Un saut ou une pause pendant la mesure = c'est toi qui commandes : on ne touche à rien.
                if (SourceFailoverRules.userActedDuring666(lastSeekAt666, measuredAt666, pausedSeen666)) return@launch
                val state = _uiState.value
                // 01/12 : aussi quand une image est sortie mais que la lecture n'a jamais avancé (reprise à une
                // position : le titre pulse toujours, le fichier ne suit pas)
                val neverMoved666 = SourceFailoverRules.stuckAtStart666(
                    hasRenderedFirstFrame, state.isBuffering, startPos666, _playbackTimeline.value.currentPosition,
                    wantsToPlay = !userPausedManually
                )
                if (state.currentStreamUrl == url && neverMoved666 && state.error == null && !userPausedManually) {
                    Log.w(PlayerRuntimeController.TAG, "No first frame after ${STARTUP_TIMEOUT_MS_666}ms → next link")
                    com.nuvio.tv.core.tools.Lecteur666.linkFailed(context, atStart = true)
                    com.nuvio.tv.core.tools.Lecteur666.note(context, "la lecture n'avance pas après 16 s (image : ${if (hasRenderedFirstFrame) "oui" else "non"}, chargement : ${if (state.isBuffering) "oui" else "non"}) → lien suivant")
                    _uiState.update { it.copy(error = STARTUP_TIMEOUT_666) }
                }
            }
        }
    }
    // 5/12 : le lecteur coince deux fois au même endroit (passage abîmé du fichier) → autre lien, même seconde
    scope.launch {
        var url666: String? = null
        val stalls = mutableListOf<Pair<Long, Long>>()
        _uiState.map { it.currentStreamUrl to it.isBuffering }.distinctUntilChanged().collect { (url, buffering) ->
            if (url != url666) { url666 = url; stalls.clear() }
            if (!buffering || url.isNullOrBlank() || !hasRenderedFirstFrame || userPausedManually) return@collect
            if (_uiState.value.error != null || !com.nuvio.tv.core.tools.Net666.linked(context)) return@collect
            val pos = _playbackTimeline.value.currentPosition
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastSeekAt666 < 8_000L) return@collect   // chargement dû à un saut : normal
            if (SourceFailoverRules.sameSpotAgain666(stalls, pos, now)) {
                Log.i(PlayerRuntimeController.TAG, "Stalled again at the same spot (${pos}ms) → next link")
                stalls.clear()
                _uiState.update { it.copy(error = SAME_SPOT_666) }
            } else {
                stalls += pos to now
                if (stalls.size > 12) stalls.removeAt(0)
            }
        }
    }
    // 27/12 (Resident Evil : Apocalypse relancé, piste « Anglais » choisie alors que le fichier a la VF) :
    // s'il y a une piste française, c'est elle qui joue, toujours (FrankenStream = 100 % VF)
    scope.launch {
        var fixedFor: String? = null
        var tries = 0
        _uiState.map { Triple(it.currentStreamUrl, it.audioTracks, it.selectedAudioTrackIndex) }.distinctUntilChanged().collect { (url, tracks, sel) ->
            if (url.isNullOrBlank() || tracks.isEmpty()) return@collect
            if (url != fixedFor) { fixedFor = url; tries = 0 }
            if (tries >= 3) return@collect
            val french = tracks.firstOrNull { it.isFrench666() } ?: return@collect
            val current = tracks.firstOrNull { it.isSelected } ?: tracks.getOrNull(sel)
            if (current != null && current.isFrench666()) return@collect
            tries++
            com.nuvio.tv.core.tools.Lecteur666.note(context, "piste « ${current?.language ?: "?"} » choisie alors qu'il y a la VF → piste française")
            selectAudioTrack(tracks.indexOf(french))
        }
    }
    // 666TV : « VF » annoncée mais aucune piste française dans le fichier → lien suivant.
    scope.launch {
        var checkedFor: String? = null
        _uiState.map { it.currentStreamUrl to it.audioTracks }.distinctUntilChanged().collect { (url, tracks) ->
            if (url.isNullOrBlank() || tracks.isEmpty() || url == checkedFor) return@collect
            if (contentType.equals("cloud", ignoreCase = true)) return@collect
            checkedFor = url
            // 666TVF : ce que contient vraiment ce fichier (VF ou pas) : la Shield
            // apprend ainsi quels groupes de release « MULTi » ont la VF.
            val hasFrench666 = tracks.any { it.isFrench666() }
            val surelyNoFrench666 = !hasFrench666 && tracks.all { it.knownOtherLanguage666() }
            if (hasFrench666 || surelyNoFrench666) {
                // 666TVF (07/11) : le vrai nom du fichier (avant : 1re ligne de la carte, « 🗣️ 🇫🇷 », inutile pour Frank)
                val release = releaseNameForVerdict666(currentRelease666, currentStreamDescription, _uiState.value.currentStreamName)
                if (release.isNotBlank()) reportReleaseVerdict666(release, hasFrench666)
            }
            // 666TVF (09/11) : piste française entendue → ce titre est confirmé en VF (listes VF)
            if (hasFrench666) com.nuvio.tv.core.tools.VfCheck666.confirm(contentId, heard = true)   // 01/01/2027 : entendue = définitive
            // 23/12 (The Whisper Man : lien « VF ? » de Comet cru VF par le Juge, en anglais) : un lien dont le nom
            // ne garantit pas la VF, avec plusieurs pistes et aucune française, est un menteur aussi
            val releaseNow666 = releaseNameForVerdict666(currentRelease666, currentStreamDescription, _uiState.value.currentStreamName)
            // 27/12 (Resident Evil, lien StreamFusion en anglais lancé par la Roulette) : plus besoin de 2 pistes,
            // un lien « VF ? » sans aucune piste française est refusé (David : « refuser les liens non VF »)
            val unsureNoFrench666 = tracks.isNotEmpty() && tracks.none { it.isFrench666() } &&
                !com.nuvio.tv.core.tools.FrankVf666.isSureVfRelease(releaseNow666)
            if (unsureNoFrench666 && !surelyNoFrench666 && releaseNow666.isNotBlank()) reportReleaseVerdict666(releaseNow666, false)
            if (tracks.none { it.isFrench666() } && (tracks.all { it.knownOtherLanguage666() } || unsureNoFrench666)) {
                Log.i(PlayerRuntimeController.TAG, "No French audio track (${tracks.joinToString { it.language.orEmpty() }}) → next link")
                // fichier menteur : plus jamais proposé (liste, lecture auto, guetteur, cloche)
                com.nuvio.tv.core.tools.NoFrench666.remember(context, _uiState.value.currentStreamInfoHash)
                // 18/12 : deux fois pour une même série → ce cavalier ment sur la VF de cette série
                runCatching { com.nuvio.tv.core.tools.Savoir666.noFrench(context, contentId,
                    com.nuvio.tv.core.player.StreamAutoPlaySelector.cavalierFromBinge666(currentStreamBingeGroup) ?: _uiState.value.currentStreamAddonName) }
                _uiState.update { it.copy(error = NO_FRENCH_AUDIO_666) }
            }
        }
    }
}

private fun PlayerRuntimeController.maybeFailoverToNextSource(error: String) {
    if (error == NETWORK_GONE_666) return
    if (networkWaitJob666?.isActive == true) return
    // 16/11 : coupure réseau pendant la lecture → on attend le réseau, puis reprise à la même seconde
    // (avant : l'épisode s'arrêtait au milieu et il fallait le relancer). Aussi pour les fichiers du disque.
    val linked666 = com.nuvio.tv.core.tools.Net666.linked(context)
    if (SourceFailoverRules.shouldWaitForNetwork(error, hasRenderedFirstFrame, linked666, com.nuvio.tv.core.tools.Net666.lastDropAgo(context))) {
        waitForNetworkThenResume666()
        return
    }
    if (contentType.equals("cloud", ignoreCase = true)) { com.nuvio.tv.core.tools.Lecteur666.note(context, "erreur « ${error.take(60)} » sur un fichier du disque"); return }
    if (sourceFailoverJob?.isActive == true) return
    val requestKey = currentSourceRequestKey() ?: return
    if (requestKey != sourceFailoverRequestKey) {
        sourceFailoverRequestKey = requestKey
        sourceFailoverWokeAll666 = false
        sourceFailoverTriedKeys.clear()
        sourceFailoverCount = 0
        sourceFailoverExhausted = false
    }
    if (sourceFailoverExhausted || sourceFailoverCount >= SourceFailoverRules.MAX_FAILOVERS) return

    // 15/11 (idée du Nuvio TV Launcher) : un lien qui JOUAIT et qui est refusé d'un coup (longue pause,
    // lien debrid périmé) n'est pas un mauvais lien : on le relance une fois, à la même seconde (le
    // serveur redonne un lien frais). S'il est encore refusé, on passe au suivant comme avant.
    val url666 = _uiState.value.currentStreamUrl
    val pos666 = _playbackTimeline.value.currentPosition
    if (SourceFailoverRules.shouldRefreshExpired(error, hasRenderedFirstFrame, pos666, url666, expiredRefreshed666)) {
        expiredRefreshed666 += url666!!
        Log.i(PlayerRuntimeController.TAG, "Link refused after playing ($error) → refreshing the same link at ${pos666}ms")
        _uiState.update {
            it.copy(
                error = null, isBuffering = true, showLoadingOverlay = it.loadingOverlayEnabled,
                showStreamSourceIndicator = true, streamSourceIndicatorText = "Lien expiré : on le rafraîchit…"
            )
        }
        scheduleDeferredPlayerReinitialize(fromPositionMs = pos666)
        hideStreamSourceIndicatorJob?.cancel()
        hideStreamSourceIndicatorJob = scope.launch {
            delay(4_000)
            _uiState.update { it.copy(showStreamSourceIndicator = false) }
        }
        return
    }

    // Le lien qui vient d'échouer ne sera plus proposé.
    val state = _uiState.value
    state.currentStreamUrl?.takeIf { it.isNotBlank() }?.let { sourceFailoverTriedKeys += it }
    state.currentStreamInfoHash?.lowercase()?.let {
        sourceFailoverTriedKeys += "$it:${state.currentStreamFileIdx ?: -1}"
    }
    // 666TVF : lien refusé par le serveur → toute cette source est sautée pour ce film / épisode.
    if (SourceFailoverRules.isServerRefusal(error)) {
        SourceFailoverRules.sourceKey(
            com.nuvio.tv.core.player.StreamAutoPlaySelector.cavalierFromBinge666(currentStreamBingeGroup)
                ?: state.currentStreamAddonName ?: state.currentStreamName
        )?.let {
            Log.i(PlayerRuntimeController.TAG, "Source refused ($error) → skipping $it")
            sourceFailoverTriedKeys += it
        }
    }

    val failedUrl666 = state.currentStreamUrl
    sourceFailoverJob = scope.launch {
        // 29/12 : erreur passagère alors que l'image avance → pas de recherche du tout, on laisse jouer
        if (error != NO_FRENCH_AUDIO_666 && error != SAME_SPOT_666 && playingNow666(failedUrl666)) {
            com.nuvio.tv.core.tools.Lecteur666.note(context, "erreur « ${error.take(60)} » mais la vidéo joue → pas de recherche")
            _uiState.update { it.copy(error = null, isBuffering = false, showLoadingOverlay = false, showStreamSourceIndicator = false) }
            return@launch
        }
        // On cache l'erreur pendant qu'on cherche le lien suivant.
        _uiState.update {
            it.copy(
                error = null,
                isBuffering = true,
                showLoadingOverlay = it.loadingOverlayEnabled,
                showStreamSourceIndicator = true,
                streamSourceIndicatorText = if (error == NO_FRENCH_AUDIO_666) "Pas de VF dans ce fichier : recherche du suivant…"
                    else if (error == SAME_SPOT_666) "Passage abîmé dans ce fichier : recherche d'un autre lien…"
                    else "Lien indisponible : recherche du suivant…"
            )
        }

        if (sourceStreamsCacheRequestKey != requestKey || _uiState.value.sourceAllStreams.isEmpty()) {
            loadSourceStreams(forceRefresh = false)
        }
        var next: Stream? = null
        var waited = 0L
        while (waited <= SourceFailoverRules.LIST_WAIT_MS) {
            next = SourceFailoverRules.selectNext(
                _uiState.value.sourceAllStreams, sourceFailoverTriedKeys,
                _uiState.value.currentSeason, _uiState.value.currentEpisode
            )
            if (next != null) break
            if (sourceStreamsFetchCompleted && !_uiState.value.isLoadingSourceStreams &&
                sourceStreamsCacheRequestKey == requestKey
            ) break
            delay(SourceFailoverRules.LIST_POLL_MS)
            waited += SourceFailoverRules.LIST_POLL_MS
        }

        // 666TVF (10/11) : rien d'autre dans la liste (le 1er cavalier suffisait, les autres dormaient) →
        // on réveille tous les cavaliers et on cherche une fois de plus (4e dimension S03E07).
        if (next == null && !sourceFailoverWokeAll666) {
            sourceFailoverWokeAll666 = true
            _uiState.update { it.copy(streamSourceIndicatorText = "Pas de VF ici : les cavaliers cherchent encore…") }
            loadSourceStreams(forceRefresh = true)
            waited = 0L
            while (waited <= SourceFailoverRules.LIST_WAIT_MS * 3) {
                delay(SourceFailoverRules.LIST_POLL_MS)
                waited += SourceFailoverRules.LIST_POLL_MS
                next = SourceFailoverRules.selectNext(
                    _uiState.value.sourceAllStreams.filterNot { s ->
                        s.getEffectiveInfoHash()?.lowercase()?.let { com.nuvio.tv.core.tools.NoFrench666.isLiar(context, it) } == true
                    }, sourceFailoverTriedKeys,
                    _uiState.value.currentSeason, _uiState.value.currentEpisode
                )
                if (next != null) break
                if (sourceStreamsFetchCompleted && !_uiState.value.isLoadingSourceStreams) break
            }
        }

        // 29/12 (David, 4e dimension en haut : l'épisode démarre, mais « indisponible » + recherche + Frank en
        // panne par-dessus l'image qui joue) : si la vidéo avance bien, on laisse jouer et on range la recherche
        if (error != NO_FRENCH_AUDIO_666 && error != SAME_SPOT_666 && playingNow666(failedUrl666)) {
            com.nuvio.tv.core.tools.Lecteur666.note(context, "erreur « ${error.take(60)} » mais la vidéo joue → on laisse jouer")
            _uiState.update { it.copy(error = null, isBuffering = false, showLoadingOverlay = false, showStreamSourceIndicator = false) }
            return@launch
        }
        if (next == null) {
            Log.w(PlayerRuntimeController.TAG, "Source failover: no other ready link")
            com.nuvio.tv.core.tools.Lecteur666.linkFailed(context)
            com.nuvio.tv.core.tools.Lecteur666.note(context, "aucun autre lien prêt (erreur : ${error.take(60)}) → arrêt")
            sourceFailoverExhausted = true
            // 02/12 : plus aucun lien ne marche → le Docteur Frank examine (journal de bord)
            run {
                val st = _uiState.value
                val what = listOfNotNull(st.contentName, st.title.takeIf { it.isNotBlank() }).joinToString(" · ")
                com.nuvio.tv.core.tools.Docteur666.report(
                    context, "lecteur",
                    "Dans le lecteur : plus aucun lien ne marche pour « $what » (dernière erreur : $error ; " +
                        "$sourceFailoverCount autre(s) lien(s) essayé(s), ${st.sourceAllStreams.size} lien(s) dans la liste)."
                )
            }
            _uiState.update {
                it.copy(
                    error = error,
                    isBuffering = false,
                    showLoadingOverlay = false,
                    showStreamSourceIndicator = false
                )
            }
            return@launch
        }

        sourceFailoverCount++
        SourceFailoverRules.failoverKey(next)?.let { sourceFailoverTriedKeys += it }
        val name = SourceFailoverRules.displayName(next)
        Log.i(PlayerRuntimeController.TAG, "Source failover ${sourceFailoverCount}/${SourceFailoverRules.MAX_FAILOVERS} → $name")
        com.nuvio.tv.core.tools.Lecteur666.linkFailed(context)
        com.nuvio.tv.core.tools.Lecteur666.note(context, "erreur « ${error.take(60)} » → autre lien : $name")
        switchToSourceStream(next)

        hideStreamSourceIndicatorJob?.cancel()
        _uiState.update {
            it.copy(
                showStreamSourceIndicator = true,
                streamSourceIndicatorText = if (error == NO_FRENCH_AUDIO_666) "Pas de VF → $name"
                    else if (error == SAME_SPOT_666) "Passage abîmé dans ce fichier → $name"
                    else if (SourceFailoverRules.isServerRefusal(error)) "Lien refusé par la source → $name"
                    else "Lien indisponible → $name"
            )
        }
        hideStreamSourceIndicatorJob = scope.launch {
            delay(4_000)
            _uiState.update { it.copy(showStreamSourceIndicator = false) }
        }
    }
}


/** 666TVF : verdict de lecture (nom de release + VF oui/non) gardé sur la Shield. */
/** Règle pure (testée) : nom de release à envoyer à Frank (fichier, sinon une ligne qui ressemble à une release). */
internal fun releaseNameForVerdict666(release: String?, description: String?, name: String?): String {
    val looksLikeRelease = Regex("[A-Za-z0-9][._ ].*-[A-Za-z0-9]{2,20}(\\.(mkv|mp4|avi|ts|m2ts))?$")
    release?.trim()?.substringAfterLast('/')?.takeIf { it.isNotBlank() }?.let { return it }
    return listOfNotNull(description, name).flatMap { it.lines() }.map { it.trim() }
        .firstOrNull { looksLikeRelease.containsMatchIn(it) && !it.startsWith("🐎") && !it.startsWith("⚡") && !it.startsWith("❔") }
        .orEmpty()
}

private fun PlayerRuntimeController.reportReleaseVerdict666(release: String, hasFrench: Boolean) {
    // 666TVF (09/11) : appris sur la Shield (Frank n'est plus là). Le nom de release seulement.
    com.nuvio.tv.core.tools.Groups666.verdict(release, hasFrench)
}

/**
 * 29/12 : la vidéo joue-t-elle vraiment ? (première image affichée, pas en chargement, et la position avance
 * sur 2 s). Si un autre lien que celui qui a échoué a pris la main entre-temps, c'est lui qu'on regarde.
 */
private suspend fun PlayerRuntimeController.playingNow666(failedUrl: String?): Boolean {
    if (!hasRenderedFirstFrame) return false
    val p0 = _playbackTimeline.value.currentPosition
    kotlinx.coroutines.delay(2_000)
    val st = _uiState.value
    val moved = _playbackTimeline.value.currentPosition - p0 > 1_000
    val otherLink = st.currentStreamUrl != null && st.currentStreamUrl != failedUrl
    return moved || (otherLink && !st.isBuffering && st.error == null)
}
