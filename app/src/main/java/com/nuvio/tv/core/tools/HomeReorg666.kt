package com.nuvio.tv.core.tools

import com.nuvio.tv.domain.model.CollectionFolder
import java.text.Normalizer

/**
 * 13/12 (David : « tout ce dont je ne me sers pas et qu'on enlève, tu vires vraiment ») : l'ancien
 * « Réorganiser mon accueil » (et son « Annuler ») est retiré. Il ne reste que deux petites règles.
 */
object HomeReorg666 {
    internal fun norm(s: String?): String =
        Normalizer.normalize(s.orEmpty(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase().trim()

    internal fun isComingSoon(f: CollectionFolder) =
        f.coverImageUrl.orEmpty().contains("cLGKrgcd") || norm(f.title).let { "prochainement" in it || "coming soon" in it }
}
