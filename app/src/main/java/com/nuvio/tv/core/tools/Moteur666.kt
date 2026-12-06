package com.nuvio.tv.core.tools

import android.content.Context

/**
 * 6/12 (David : « ça change de lecteur tout le temps, ExoPlayer et l'autre, c'est assez chiant ») : quand le
 * lecteur a dû passer d'ExoPlayer à MPV (ou l'inverse) pour qu'un film démarre, Frank s'en souvient pour CE
 * film / épisode : la prochaine fois (reprise depuis la morgue…), il démarre directement sur le bon lecteur,
 * sans le passage par l'autre. Si un jour le lecteur retenu échoue, le changement automatique corrige la mémoire.
 */
object Moteur666 {
    private const val PREFS = "666tv_moteur"

    /** Règle pure (testée) : la clé d'un film / épisode. */
    fun key(contentId: String?, videoId: String?): String? =
        (videoId?.takeIf { it.isNotBlank() } ?: contentId?.takeIf { it.isNotBlank() })

    fun remembered(context: Context, key: String?): String? = key?.let {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(it, null)
    }

    fun remember(context: Context, key: String?, engine: String) {
        if (key == null) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.getString(key, null) == engine) return
        val ed = p.edit().putString(key, engine)
        // garder la mémoire petite : 200 titres au plus
        if (p.all.size > 200) p.all.keys.take(50).forEach { ed.remove(it) }
        ed.apply()
    }
}
