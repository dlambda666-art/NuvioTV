package com.nuvio.tv.ui.screens.search

/**
 * 13/12 (David : « une vignette d'UFC dans le calendrier une fois qu'il a crié, j'ai dû le noter à la main ») :
 * une recherche toute prête. Le calendrier y dépose le nom du gala, l'écran de recherche le reprend une fois.
 */
object SearchPrefill666 {
    @Volatile private var pending: String? = null
    fun set(query: String) { pending = query }
    fun take(): String? = pending.also { pending = null }
}
