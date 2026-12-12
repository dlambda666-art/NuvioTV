package com.nuvio.tv.core.horreur

import android.content.Context

/**
 * 23/11 : les clins d'œil aux films d'horreur dans Frank (idées de David : slasher, possession,
 * vampire, et The Thing, son film préféré).
 * 12/12 (allègement) : il ne reste que les sons (le rire des annonces, le chuchotement de Slasher) ;
 * le chestburster, l'Exorciste, le laser, la vision thermique et la neige sont partis avec les animations.
 */
object Horreur666 {
    // ---------- 23/11 : un son court joué jusqu'au bout (lecteur gardé, sinon Android peut le couper) ----------
    private val held = java.util.Collections.synchronizedSet(HashSet<android.media.MediaPlayer>())

    fun playHeld(context: Context, res: Int, volume: Float) {
        runCatching {
            android.media.MediaPlayer.create(context.applicationContext, res)?.apply {
                held += this
                setVolume(volume, volume)
                setOnCompletionListener { mp -> held -= mp; mp.release() }
                start()
            }
        }
    }

    // ---------- Vendredi 13 : « ki-ki-ki ma-ma-ma » à l'entrée de l'onglet Slasher ----------
    private val SLASHER = Regex("slasher", RegexOption.IGNORE_CASE)
    /** 25/11 (David) : encore plus bas (0,55 en 2.0.8). */
    const val KIKI_VOLUME = 0.35f
    const val KIKI_GAP_MS = 6_000L   // 23/11 (réparation 3) : à chaque entrée sur Slasher (6 s : pas de doublon)
    @Volatile private var kikiAt = 0L
    @Volatile private var lastLabel: String? = null
    @Volatile private var whisper: android.media.MediaPlayer? = null

    /** Règle pure (testée) : jouer le chuchotement ? Onglet / rangée Slasher, pas pendant un film, pas deux fois en 6 s. */
    fun shouldWhisper(tabLabel: String?, inPlayer: Boolean, sinceLastMs: Long): Boolean =
        tabLabel != null && SLASHER.containsMatchIn(tabLabel) && !inPlayer && (sinceLastMs < 0 || sinceLastMs >= KIKI_GAP_MS)

    fun onTab(context: Context, tabLabel: String?) {
        val now = System.currentTimeMillis()
        val since = if (kikiAt == 0L) -1L else now - kikiAt
        // seulement en ARRIVANT sur Slasher (pas à chaque redessin de la même rangée)
        val isSlasher = tabLabel != null && SLASHER.containsMatchIn(tabLabel)
        val entering = isSlasher && tabLabel != lastLabel
        lastLabel = tabLabel
        if (!entering || !shouldWhisper(tabLabel, com.nuvio.tv.core.tools.Announce666.inPlayer(), since)) return
        kikiAt = now
        // 23/11 (réparation) : le lecteur est gardé jusqu'au bout (sans référence, Android pouvait le couper
        // en plein son : « seulement 2 ki ») ; un nouveau passage relance proprement depuis le début.
        runCatching { whisper?.let { it.stop(); it.release() } }
        whisper = runCatching {
            android.media.MediaPlayer.create(context.applicationContext, com.nuvio.tv.R.raw.kikimama_666)?.apply {
                setVolume(KIKI_VOLUME, KIKI_VOLUME)
                setOnCompletionListener { mp -> if (whisper === mp) whisper = null; mp.release() }
                start()
            }
        }.getOrNull()
    }
}
