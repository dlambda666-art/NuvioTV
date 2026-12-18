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
    /** 6/12 (cerveau) : le cavalier du lien en cours, et ce qu'on a déjà appris de ce démarrage. */
    @Volatile private var cavalier: String? = null
    @Volatile private var firstImageSeen = false
    @Volatile private var failNoted = false

    fun start(context: Context, what: String, cavalier: String? = null) {
        startedAt = android.os.SystemClock.elapsedRealtime()
        this.cavalier = cavalier
        firstImageSeen = false
        failNoted = false
        note(context, "▶ $what")
    }

    /** Première image : notée, et le cerveau apprend que ce cavalier démarre (et en combien de temps). */
    fun firstImage(context: Context, engine: String) {
        note(context, "première image ($engine)")
        if (firstImageSeen) return
        firstImageSeen = true
        val ms = if (startedAt > 0) android.os.SystemClock.elapsedRealtime() - startedAt else 0L
        Cerveau666.sourceOk(context, cavalier, ms)
        Savoir666.firstImage()
        Cerveau666.playStarted(context)
    }

    /** Le lien a lâché : avant la première image = démarrage raté, après = coupure. Une fois par lien. */
    fun linkFailed(context: Context, atStart: Boolean = false) {
        if (failNoted) return
        failNoted = true
        if (firstImageSeen && !atStart) Cerveau666.sourceCut(context, cavalier) else Cerveau666.sourceFail(context, cavalier)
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
