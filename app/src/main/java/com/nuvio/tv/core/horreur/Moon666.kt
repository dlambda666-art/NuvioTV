package com.nuvio.tv.core.horreur

import android.content.Context

/**
 * 5/12 (David : « la vraie lune, j'adore ; il faut que ça colle aux vraies phases, avec le loup à la pleine
 * lune ») : la phase réelle de la lune, calculée (aucun réseau) à partir d'une nouvelle lune connue
 * (6 janvier 2000, 18:14 UTC) et du mois lunaire moyen (29,530588853 jours). Précision : quelques heures,
 * largement assez pour un croissant ou une pleine lune.
 */
object Moon666 {
    private const val REF_NEW_MOON_MS = 947_182_440_000L   // 2000-01-06T18:14:00Z
    private const val SYNODIC_MS = 29.530588853 * 86_400_000.0

    /** Règle pure (testée) : 0 = nouvelle lune, 0,25 = premier quartier, 0,5 = pleine lune, 0,75 = dernier quartier. */
    fun phase(nowMs: Long = System.currentTimeMillis()): Float {
        val cycles = (nowMs - REF_NEW_MOON_MS) / SYNODIC_MS
        return (cycles - Math.floor(cycles)).toFloat()
    }

    /** Part éclairée du disque (0 à 1). */
    fun illumination(phase: Float): Float = ((1.0 - Math.cos(2 * Math.PI * phase)) / 2).toFloat()

    /** Règle pure (testée) : pleine lune = à moins d'environ 1,3 jour du moment exact. */
    fun isFull(nowMs: Long = System.currentTimeMillis()): Boolean = kotlin.math.abs(phase(nowMs) - 0.5f) < 0.045f

    fun name(phase: Float): String = when {
        phase < 0.033f || phase > 0.967f -> "nouvelle lune"
        phase < 0.217f -> "premier croissant"
        phase < 0.283f -> "premier quartier"
        phase < 0.455f -> "lune gibbeuse croissante"
        phase < 0.545f -> "pleine lune"
        phase < 0.717f -> "lune gibbeuse décroissante"
        phase < 0.783f -> "dernier quartier"
        else -> "dernier croissant"
    }

    /** Le hurlement du loup (pleine lune), à la place de Machine Head à l'arrivée dans le cimetière. */
    fun wolfUri(context: Context): String = "android.resource://${context.packageName}/${com.nuvio.tv.R.raw.loup_666}"
}

/**
 * 5/12 (David : « l'épitaphe peut vraiment être top ») : le dernier film (ou épisode) que tu as fini est gravé
 * sur la grande tombe de l'entrée. Noté quand une lecture atteint « vu ».
 */
object Epitaphe666 {
    private const val PREFS = "666tv_epitaphe"
    @Volatile private var app: Context? = null
    @Volatile var current: String? = null
        private set

    fun init(context: Context) {
        app = context.applicationContext
        current = runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("last", null) }.getOrNull()
    }

    /** Règle pure (testée) : « titre|SxxEyy|date » → les lignes gravées. */
    fun lines(stored: String?): List<String>? {
        val f = stored?.split('|') ?: return null
        if (f.size < 3 || f[0].isBlank()) return null
        val day = f[2].toLongOrNull() ?: return null
        val date = java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale.FRANCE).format(java.util.Date(day))
        return listOfNotNull("R.I.P.", f[0].trim(), f[1].ifBlank { null }, "† $date")
    }

    fun note(name: String, season: Int?, episode: Int?, at: Long) {
        if (name.isBlank()) return
        val ep = if (season != null && episode != null) "S%02dE%02d".format(season, episode) else ""
        val v = "${name.replace('|', ' ')}|$ep|$at"
        if (v.substringBeforeLast('|') == current?.substringBeforeLast('|')) return
        current = v
        runCatching { app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString("last", v)?.apply() }
    }
}
