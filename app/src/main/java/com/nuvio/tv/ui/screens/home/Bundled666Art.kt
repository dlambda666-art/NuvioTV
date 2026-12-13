package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.BuildConfig
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.Collection

/**
 * 666TV : images de tuiles intégrées à l'appli. Chaque tuile est reconnue par le lien de
 * son image actuelle et reçoit l'image embarquée : plus de dépendance à internet.
 * (Affichage seulement : les réglages des collections ne sont pas modifiés.)
 */
private data class BundledArt(
    /** Morceau unique du lien d'image d'origine (couverture). */
    val coverUrlKey: String,
    val coverRes: Int? = null,
    val focusGifRes: Int? = null,
    val titleLogoRes: Int? = null,
    /** Ou bien : nom de la tuile (sans accents ni majuscules), quand l'image d'origine n'est pas connue. */
    val titleKey: String? = null,
    /** 666TVF : le nom doit être exactement celui-là (portes de l'horreur). */
    val exact: Boolean = false
)

// 13/12 : il ne reste qu'une tuile sur le compte : Prochainement (ouverte par le menu)
private val BUNDLED_ART = listOf(
    BundledArt("cLGKrgcd", coverRes = R.drawable.tile_coming_soon_666, titleLogoRes = R.drawable.title_prochainement_666),
)

private fun resUri(res: Int) = "android.resource://${BuildConfig.APPLICATION_ID}/$res"

internal fun applyBundled666Art(collections: List<Collection>): List<Collection> =
    collections.map { collection ->
        collection.copy(
            folders = collection.folders.map { folder ->
                val cover = folder.coverImageUrl.orEmpty()
                val name = java.text.Normalizer.normalize(folder.title, java.text.Normalizer.Form.NFD)
                    .replace(Regex("\\p{M}+"), "").lowercase()
                val art = BUNDLED_ART.firstOrNull { cover.contains(it.coverUrlKey) }
                    ?: BUNDLED_ART.firstOrNull { it.titleKey != null && !it.exact && name.contains(it.titleKey) }
                if (art == null) folder else folder.copy(
                    coverImageUrl = art.coverRes?.let(::resUri) ?: folder.coverImageUrl,
                    focusGifUrl = art.focusGifRes?.let(::resUri) ?: folder.focusGifUrl,
                    // 666TVF : les portes s'ouvrent toujours au survol
                    focusGifEnabled = if (art.focusGifRes != null) true else folder.focusGifEnabled,
                    titleLogoUrl = art.titleLogoRes?.let(::resUri) ?: folder.titleLogoUrl
                )
            }
        )
    }
