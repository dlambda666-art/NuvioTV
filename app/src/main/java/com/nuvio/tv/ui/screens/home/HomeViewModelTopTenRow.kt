package com.nuvio.tv.ui.screens.home

import androidx.lifecycle.viewModelScope
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 666TV : rangée « Top 10 VF de la semaine ».
 * Les films les plus populaires du moment parmi ceux déjà sortis en vidéo en France
 * (VOD, Blu-ray). Un film seulement au cinéma n'existe qu'en CAM/TS : il n'entre jamais.
 * Le titre contient « Top 10 », donc les grands chiffres s'affichent tout seuls.
 */
internal fun HomeViewModel.observeTopTenVfRow() {
    viewModelScope.launch {
        runCatching { profileManager.activeProfileReady.first { it } }
        // 13/12 (David) : la pierre, Top 10, Shudder et Pour toi effacés pour de bon ; Prochainement dans le menu.
        // (Les anciennes réorganisations de l'accueil, déjà faites sur les deux Shields, sont retirées du code.)
        runCatching { com.nuvio.tv.core.tools.FrankFree666.applyAccueil1312(appContext, collectionsDataStore) }
    }
}

internal const val TOP_TEN_VF_ROW_ADDON_ID = "666tv.top10vf"
internal const val TOP_TEN_SERIES_VF_ROW_ADDON_ID = "666tv.top10series"
