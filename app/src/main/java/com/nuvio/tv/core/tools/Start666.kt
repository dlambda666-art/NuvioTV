package com.nuvio.tv.core.tools

import android.content.Context
import android.os.SystemClock

/**
 * 01/12 (David : « Frank pourrait démarrer plus vite ? Dis-moi franchement si un bout d'habillage pèse lourd
 * pour peu ») : le chronomètre du démarrage. Chaque étape est notée en secondes depuis le lancement de
 * l'appli (processus Android), puis la ligne complète part au Rapport pour Claude (8 derniers démarrages).
 */
object Start666 {
    private const val PREFS = "666tv_start"
    private const val MAX = 8

    @Volatile private var t0 = 0L
    private val marks = LinkedHashMap<String, Long>()
    @Volatile private var saved = false

    /** Au tout début de l'appli (Application.onCreate). */
    fun processStarted() {
        synchronized(marks) {
            t0 = if (android.os.Build.VERSION.SDK_INT >= 24) android.os.Process.getStartElapsedRealtime() else SystemClock.elapsedRealtime()
            marks.clear(); saved = false
        }
        mark("appli")
    }

    /** Une étape (la première fois seulement). */
    fun mark(step: String) {
        if (t0 == 0L) return
        synchronized(marks) { if (step !in marks) marks[step] = SystemClock.elapsedRealtime() - t0 }
    }

    /** Fin du démarrage (portes du cinéma ouvertes) : la ligne est gardée pour le Rapport. */
    fun finish(context: Context) {
        mark("portes ouvertes")
        val snapshot = synchronized(marks) { if (saved || t0 == 0L) return; saved = true; LinkedHashMap(marks) }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val list = prefs.getString("lines", "").orEmpty().split('\n').filter { it.isNotBlank() }
        val when666 = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.FRANCE).format(java.util.Date())
        val line = "$when666 · " + line(snapshot)
        prefs.edit().putString("lines", (listOf(line) + list).take(MAX).joinToString("\n")).apply()
    }

    fun lines(context: Context): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("lines", "").orEmpty().split('\n').filter { it.isNotBlank() }

    /** Règle pure (testée) : « appli 0,4 s · écran 0,9 s · … » (dans l'ordre des étapes). */
    fun line(marks: Map<String, Long>): String =
        marks.entries.joinToString(" · ") { (k, v) -> "$k " + String.format(java.util.Locale.FRANCE, "%.1f s", v / 1000.0) }
}
