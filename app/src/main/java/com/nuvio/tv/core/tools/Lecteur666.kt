package com.nuvio.tv.core.tools

import android.content.Context

/**
 * 6/12 (David : « Reprendre depuis la morgue charge sur un écran noir, je dois m'y reprendre plusieurs fois ») :
 * chaque démarrage du lecteur, étape par étape (quel lien, première image au bout de combien, chien de garde,
 * lien suivant…) → Rapport « Lecteur (derniers démarrages) ». Pour voir où ça coince avant de corriger.
 */
object Lecteur666 {
    private const val PREFS = "666tv_lecteur"
    @Volatile private var startedAt = 0L

    fun start(context: Context, what: String) {
        startedAt = android.os.SystemClock.elapsedRealtime()
        note(context, "▶ $what")
    }

    fun note(context: Context, step: String) = runCatching {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val t = java.text.SimpleDateFormat("dd/MM HH:mm:ss", java.util.Locale.FRANCE).format(java.util.Date())
        val since = if (startedAt > 0) " (+" + ((android.os.SystemClock.elapsedRealtime() - startedAt) / 100) / 10.0 + " s)" else ""
        val lines = p.getString("log", "").orEmpty().lines().filter { it.isNotBlank() }.takeLast(39)
        p.edit().putString("log", (lines + "$t$since · ${step.take(160)}").joinToString("\n")).apply()
    }

    fun lines(context: Context): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("log", "").orEmpty()
            .lines().filter { it.isNotBlank() }.reversed()
}
