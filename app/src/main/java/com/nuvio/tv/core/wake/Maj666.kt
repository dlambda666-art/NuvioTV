package com.nuvio.tv.core.wake

import android.content.Context

/**
 * 5/12 (David, Shield du bas : « souvent un écran noir après la mise à jour, puis tout bloque ») : on note
 * chaque étape d'une mise à jour (réponse d'Android, Frank remplacé, réouverture, premier écran) pour voir
 * où ça coince. → Rapport « Dernières mises à jour ».
 */
object Maj666 {
    private const val PREFS = "666tv_maj"

    fun note(context: Context, step: String) = runCatching {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val t = java.text.SimpleDateFormat("dd/MM HH:mm:ss", java.util.Locale.FRANCE).format(java.util.Date())
        val lines = p.getString("log", "").orEmpty().lines().filter { it.isNotBlank() }.takeLast(29)
        p.edit().putString("log", (lines + "$t · $step").joinToString("\n")).commit()
    }

    fun lines(context: Context): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("log", "").orEmpty()
            .lines().filter { it.isNotBlank() }.reversed()
}
