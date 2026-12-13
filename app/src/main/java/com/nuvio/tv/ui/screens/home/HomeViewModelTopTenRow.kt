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
        // 666TVF : la tuile « TOP 10 » rejoint la 1re rangée (une fois)
        runCatching { com.nuvio.tv.core.tools.Top10Folder666.ensure(collectionsDataStore) }
        // 666TVF (09/11) : les listes de Frank (mis en pause par Hugging Face) remplacées dans les tuiles
        if (!com.nuvio.tv.core.tools.FrankFree666.isDisabled(appContext)) {
            runCatching { com.nuvio.tv.core.tools.FrankFree666.ensure(appContext, collectionsDataStore, addonRepository) }
            // puis aiometa est retiré (fiches : Cinemeta + TMDB en français)
            runCatching { com.nuvio.tv.core.tools.FrankFree666.retireAiometa(collectionsDataStore, addonRepository) }
            runCatching { com.nuvio.tv.core.tools.FrankFree666.ensureCinemeta(addonRepository) }
            // 666TVF (11/11) : la 1re rangée voulue par David (une fois)
            runCatching { com.nuvio.tv.core.tools.FrankFree666.applyAccueil1111(appContext, collectionsDataStore) }
            runCatching { com.nuvio.tv.core.tools.FrankFree666.applyAVoir1411(appContext, collectionsDataStore) }
        }
        // 666TVF (26/11, 22 h 40, David) : exit la pierre ; sous la morgue, les 4 tombes côte à côte (une fois)
        runCatching { com.nuvio.tv.core.tools.FrankFree666.applyAccueil2611b(appContext, collectionsDataStore) }
        // 666TVF (27/11, David) : la pierre revient ; elle ouvre le cimetière avec les 4 tombes (une fois)
        runCatching { com.nuvio.tv.core.tools.FrankFree666.applyAccueil2711(appContext, collectionsDataStore) }
        // 13/12 (David : « vire la pierre et ce qu'elle contient ») : le Top 10 n'est plus affiché nulle part →
        // plus de calcul toutes les 12 h (une tâche de fond en moins au démarrage)
    }
}

internal const val TOP_TEN_VF_ROW_ADDON_ID = "666tv.top10vf"
internal const val TOP_TEN_SERIES_VF_ROW_ADDON_ID = "666tv.top10series"
