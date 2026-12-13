package com.nuvio.tv.ui.screens.home

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.Text
import com.nuvio.tv.core.tools.FrankFree666
import com.nuvio.tv.core.tools.HomeReorg666
import com.nuvio.tv.core.tools.LocalCatalogs666

/**
 * 13/12 (David : « on vire la tuile de la pierre et ce qu'elle contient… juste garder Coming soon, en onglet
 * dans le menu ») : l'onglet « Prochainement » ouvre directement la tuile Prochainement (qui était une des
 * tombes derrière la pierre). Les tuiles restent dans ton compte (rien n'est effacé) ; seule la pierre
 * disparaît de l'accueil.
 */
object Prochainement666 {
    @dagger.hilt.EntryPoint
    @dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
    interface Entry { fun collections(): com.nuvio.tv.data.local.CollectionsDataStore }

    /** (collectionId, folderId) de la tuile Prochainement, ou null si elle n'existe pas. */
    suspend fun find(context: Context): Pair<String, String>? {
        val store = dagger.hilt.android.EntryPointAccessors.fromApplication(context.applicationContext, Entry::class.java).collections()
        val cols = runCatching { store.getCurrentCollections() }.getOrNull() ?: return null
        for (c in cols) for (f in c.folders) {
            val coming = HomeReorg666.isComingSoon(f) || f.sources.any { s ->
                (s as? com.nuvio.tv.domain.model.AddonCatalogCollectionSource)?.addonId == LocalCatalogs666.UPCOMING
            }
            if (coming && f.id != FrankFree666.CIMETIERE_ID) return c.id to f.id
        }
        return null
    }
}

/** Écran d'aiguillage : trouve la tuile Prochainement et l'ouvre (sinon un petit message). */
@Composable
fun Prochainement666Redirect(onOpen: (collectionId: String, folderId: String) -> Unit) {
    val context = LocalContext.current
    var missing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val ids = Prochainement666.find(context)
        if (ids == null) missing = true else onOpen(ids.first, ids.second)
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (missing) Text("Prochainement : tuile introuvable dans ton compte")
    }
}
