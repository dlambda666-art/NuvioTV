package com.nuvio.tv.core.horreur

import android.content.Context

/**
 * 23/11 : les clins d'œil aux films d'horreur dans Frank (idées de David : slasher, possession,
 * vampire, et The Thing, son film préféré). Les règles sont pures et testées ; le dessin et les sons
 * sont posés là où ils servent (écran de veille, Abattoir, Outils 666, annonces).
 */
object Horreur666 {
    // ---------- 23/11 : un son court joué jusqu'au bout (lecteur gardé, sinon Android peut le couper) ----------
    private val held = java.util.Collections.synchronizedSet(HashSet<android.media.MediaPlayer>())

    fun playHeld(context: Context, res: Int, volume: Float) {
        runCatching {
            android.media.MediaPlayer.create(context.applicationContext, res)?.apply {
                held += this
                setVolume(volume, volume)
                setOnCompletionListener { mp -> held -= mp; mp.release() }
                start()
            }
        }
    }

    // ---------- Vendredi 13 : « ki-ki-ki ma-ma-ma » à l'entrée de l'onglet Slasher ----------
    private val SLASHER = Regex("slasher", RegexOption.IGNORE_CASE)
    /** 25/11 (David) : encore plus bas (0,55 en 2.0.8). */
    const val KIKI_VOLUME = 0.35f
    const val KIKI_GAP_MS = 6_000L   // 23/11 (réparation 3) : à chaque entrée sur Slasher (6 s : pas de doublon)
    @Volatile private var kikiAt = 0L
    @Volatile private var lastLabel: String? = null
    @Volatile private var whisper: android.media.MediaPlayer? = null

    /** Règle pure (testée) : jouer le chuchotement ? Onglet / rangée Slasher, pas pendant un film, pas deux fois en 6 s. */
    fun shouldWhisper(tabLabel: String?, inPlayer: Boolean, sinceLastMs: Long): Boolean =
        tabLabel != null && SLASHER.containsMatchIn(tabLabel) && !inPlayer && (sinceLastMs < 0 || sinceLastMs >= KIKI_GAP_MS)

    fun onTab(context: Context, tabLabel: String?) {
        val now = System.currentTimeMillis()
        val since = if (kikiAt == 0L) -1L else now - kikiAt
        // seulement en ARRIVANT sur Slasher (pas à chaque redessin de la même rangée)
        val isSlasher = tabLabel != null && SLASHER.containsMatchIn(tabLabel)
        val entering = isSlasher && tabLabel != lastLabel
        lastLabel = tabLabel
        if (!entering || !shouldWhisper(tabLabel, com.nuvio.tv.core.tools.Announce666.inPlayer(), since)) return
        kikiAt = now
        // 23/11 (réparation) : le lecteur est gardé jusqu'au bout (sans référence, Android pouvait le couper
        // en plein son : « seulement 2 ki ») ; un nouveau passage relance proprement depuis le début.
        runCatching { whisper?.let { it.stop(); it.release() } }
        whisper = runCatching {
            android.media.MediaPlayer.create(context.applicationContext, com.nuvio.tv.R.raw.kikimama_666)?.apply {
                setVolume(KIKI_VOLUME, KIKI_VOLUME)
                setOnCompletionListener { mp -> if (whisper === mp) whisper = null; mp.release() }
                start()
            }
        }.getOrNull()
    }

    // ---------- L'Exorciste : le titre d'un nouveau film en VF s'affiche une seconde à l'envers ----------
    const val UPSIDE_MS = 1_100L
    const val UPSIDE_TURN_MS = 450L

    /** Règle pure (testée) : rotation du titre (degrés) à l'instant t de l'annonce : 180° puis se remet droit. */
    fun titleRotation(tMs: Long): Float = when {
        tMs < UPSIDE_MS -> 180f
        tMs < UPSIDE_MS + UPSIDE_TURN_MS -> {
            val k = (tMs - UPSIDE_MS).toFloat() / UPSIDE_TURN_MS
            val e = 1f - (1f - k) * (1f - k) * (1f - k)
            180f * (1f - e)
        }
        else -> 0f
    }

    // ---------- Halloween / The Thing : rythme des apparitions dans l'écran de veille ----------
    /** 23/11 (David) : la tempête de neige est TOUJOURS là (fond du cimetière enneigé refait avec Gemini). */
    fun snowNight(@Suppress("UNUSED_PARAMETER") epochDay: Long): Boolean = true

    private const val VEIL_W = 0.21f

    /** 01/12 (2) — règle pure (testée) : numéro du voile en cours (change quand la lune est le plus voilée). */
    fun veilPass(tSec: Float): Long =
        kotlin.math.floor((tSec * VEIL_W - Math.PI.toFloat()) / (2f * Math.PI.toFloat())).toLong() + 1L

    /**
     * 02/12 — règles pures (testées) : le vent de la tempête tourne : rafales vers la droite, puis vers la
     * gauche, puis à nouveau vers la droite (deux vents lents mêlés). gust = force du vent (fraction de l'écran
     * par seconde, + = vers la droite) ; windDrift = chemin parcouru (sa somme dans le temps).
     */
    fun gust(tSec: Float): Float = 0.16f * kotlin.math.sin(tSec * 0.33f) + 0.07f * kotlin.math.sin(tSec * 0.81f + 1f)

    fun windDrift(tSec: Float): Float =
        -0.16f / 0.33f * kotlin.math.cos(tSec * 0.33f) - 0.07f / 0.81f * kotlin.math.cos(tSec * 0.81f + 1f)


    /**
     * Règle pure (testée) : la silhouette masquée (clin d'œil à Halloween) est derrière la tombe
     * du milieu un passage de nuage sur trois ; au passage suivant, elle a disparu.
     */
    fun figureVisible(cloudPass: Int): Boolean = Math.floorMod(cloudPass, 3) == 1

    // ---------- Predator : le viseur (trois points laser en triangle) sur le crâne trophée ----------
    // 25/11 (David) : 10 s toutes les 30 s ; à 5 s, de la fumée monte (laser = chaleur)
    const val LASER_EVERY_MS = 30_000L
    const val LASER_SHOW_MS = 10_000L

    /** Règle pure (testée) : les trois points arrivent des coins (0..0,15 = 1,5 s) puis restent calés en triangle. */
    fun laserSpread(progress: Float): Float = if (progress < 0.15f) 1f - progress / 0.15f else 0f

    /** Règle pure (testée) : la fumée sous les points : rien avant 5 s, puis elle monte de plus en plus (0..1). */
    fun laserSmoke(progress: Float): Float = if (progress < 0.5f) 0f else ((progress - 0.5f) / 0.3f).coerceAtMost(1f)

    /**
     * 11/12 (David : « ravoir mon laser à trois points avec la fumée ») : le viseur revient, calé sur le front du
     * crâne trophée de la tombe. Règle pure (testée) : 10 s toutes les 30 s, la première fois 12 s après l'arrivée.
     */
    fun trophyLaser(tMs: Long): Float? {
        val u = tMs - 12_000L
        if (u < 0) return null
        val p = Math.floorMod(u, LASER_EVERY_MS)
        return if (p < LASER_SHOW_MS) p.toFloat() / LASER_SHOW_MS else null
    }

    // ---------- Predator : vision thermique dans l'écran de veille ----------
    const val THERMAL_EVERY_MS = 5 * 60_000L
    const val THERMAL_SHOW_MS = 7_000L

    /** Règle pure (testée) : progression (0..1) de la vision thermique, ou null (7 s toutes les 5 min, après 90 s). */
    fun thermalVision(tMs: Long): Float? {
        val u = tMs - 90_000L
        if (u < 0) return null
        val p = Math.floorMod(u, THERMAL_EVERY_MS)
        return if (p < THERMAL_SHOW_MS) p.toFloat() / THERMAL_SHOW_MS else null
    }

    /** Règle pure (testée) : bascule du casque : clignote à l'entrée et à la sortie, plein au milieu. */
    fun thermalAlpha(p: Float): Float = when {
        p < 0.06f -> if ((p * 100).toInt() % 2 == 0) 1f else 0f
        p > 0.94f -> if ((p * 100).toInt() % 2 == 0) 0f else 1f
        else -> 1f
    }

    /** Règle pure (testée) : couleur de chaleur pour une luminosité 0..255 (froid bleu → vert → jaune → rouge chaud). */
    fun thermalColor(lum: Int): Int {
        val stops = intArrayOf(0x000820, 0x0A1F8F, 0x00A0C8, 0x18D048, 0xF0E020, 0xFF8A00, 0xFF2010, 0xFFFFFF)
        val x = lum.coerceIn(0, 255) / 255f * (stops.size - 1)
        val i = x.toInt().coerceAtMost(stops.size - 2)
        val f = x - i
        fun ch(c: Int, sh: Int) = (c shr sh) and 0xFF
        fun mix(sh: Int) = (ch(stops[i], sh) + (ch(stops[i + 1], sh) - ch(stops[i], sh)) * f).toInt()
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    /**
     * Règle pure (testée) : niveau de chaleur : le décor reste froid (bleu), les corps chauds montent à l'orange-rouge
     * en gardant leurs détails (visage, mains plus chauds que les vêtements), comme la retouche Gemini de David.
     */
    fun thermalLevel(lum: Int, hot: Int): Int {
        val l = lum.coerceIn(0, 255)
        val cold = (l * 0.40f).toInt()
        if (hot <= 8) return cold
        val body = (150 + hot * 0.22f + l * 0.12f).toInt()   // 24/11 : corps orange-rouge comme la retouche de David
        val k = (hot / 255f).coerceIn(0f, 1f)
        return (cold + (body - cold) * k).toInt().coerceIn(0, 255)
    }

    // ---------- Alien : le chestburster quand un film sort en VF le jour même de sa sortie ----------
    /** Règle pure (testée) : la VF arrive le jour de la sortie (ou la veille au soir / le lendemain : ±1 jour). */
    fun releaseDay(released: java.time.LocalDate?, today: java.time.LocalDate): Boolean =
        released != null && kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(released, today)) <= 1

    fun markReleaseDay(context: Context, imdbId: String) {
        val p = context.getSharedPreferences("666tv_horreur", Context.MODE_PRIVATE)
        val set = p.getStringSet("jour_j", emptySet()).orEmpty().toMutableSet()
        set += imdbId
        p.edit().putStringSet("jour_j", set.toList().takeLast(30).toSet()).apply()
    }

    /**
     * Règle pure (testée) — 01/12 (David : « le chestburster n'apparaît pas à chaque cri ») : avant, seulement
     * pour un film en VF le jour même de sa sortie. Maintenant à CHAQUE cri (épisode, film, PLE, série, essai) ;
     * jamais pour une alerte (panne), un match (sport) ou un retard de VF.
     */
    fun chestburster(seriesIds: List<String>): Boolean =
        seriesIds.any { id -> NOT_A_CRY.none { id.startsWith(it) } }
    private val NOT_A_CRY = listOf("alerte:", "sport:", "retard:")

    /**
     * 01/12 (David : « le chestburster n'apparaît pas à chaque cri ») : il partait quand la bannière s'affichait,
     * pas quand le cri sonnait. Le cri attend la fin du cinéma / de Machine Head / d'un film (jusqu'à 30 s) : le
     * chestburster avait déjà fini, caché derrière. Et une 2e annonce dans la même bannière ne le relançait pas.
     * Maintenant : chaque cri qui sonne dans Frank fait sortir le chestburster, à ce moment-là.
     */
    val cryAt = kotlinx.coroutines.flow.MutableStateFlow(0L)
    fun cried() { cryAt.value = System.currentTimeMillis() }

    @Suppress("UNUSED_PARAMETER")
    fun chestbursterFor(context: Context, seriesIds: List<String>): Boolean = chestburster(seriesIds)

    /** Règle pure (testée) : taille du chestburster à l'instant t : il jaillit (rebond) puis reste. */
    fun burstScale(tMs: Long): Float = when {
        tMs < 0 -> 0f
        tMs < 450 -> { val k = tMs / 450f; (k * (1.25f - 0.25f * k)).coerceAtMost(1.15f) }
        tMs < 700 -> 1.15f - 0.15f * ((tMs - 450) / 250f)
        else -> 1f
    }

    /**
     * 6/12 (David : « le chestburster arrive 2 s après l'annonce, il perce le bandeau comme dans le film, une
     * giclée de sang accompagne le perçage ») : délai depuis le cri, et la giclée.
     */
    const val BURST_DELAY_MS = 3_600L

    /**
     * Règle pure (testée) : la giclée, en dp autour du point de perçage. Chaque goutte : [dx, dy, rayon, opacité].
     * Les gouttes jaillissent (surtout vers le haut et les côtés), retombent, puis restent en taches sur le bandeau.
     */
    fun burstSplash(tMs: Long): List<FloatArray> {
        if (tMs < 0) return emptyList()
        val r = java.util.Random(1979)   // l'année d'Alien
        val t = (tMs.coerceAtMost(900L)) / 1000f
        return List(28) {
            val a = (-Math.PI / 2 + (r.nextFloat() - 0.5f) * Math.PI * 1.5).toFloat()
            val v = 120f + r.nextFloat() * 260f
            val size = 2f + r.nextFloat() * 6f
            val dx = kotlin.math.cos(a) * v * t
            val dy = kotlin.math.sin(a) * v * t + 420f * t * t
            val alpha = if (tMs < 900) 1f else 0.85f
            floatArrayOf(dx, dy, if (tMs < 900) size else size * 1.35f, alpha)
        }
    }



    /** 5/12 (David : « le chestburster disparaît très vite ») : il reste tant que l'annonce est là. */
    fun burstAlpha(tMs: Long): Float = if (tMs < 0) 0f else 1f

}
