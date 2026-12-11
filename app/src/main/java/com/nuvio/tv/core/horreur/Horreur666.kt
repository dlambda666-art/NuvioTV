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

    // ---------- Evil Dead / Halloween / The Thing : rythme des apparitions dans l'écran de veille ----------
    /** 23/11 (David) : la tempête de neige est TOUJOURS là (fond du cimetière enneigé refait avec Gemini). */
    fun snowNight(@Suppress("UNUSED_PARAMETER") epochDay: Long): Boolean = true

    /**
     * 01/12 — règle pure (testée) : part de la lune rouge découverte par le nuage qui passe (1 = rien devant).
     * dx = écart entre le centre du nuage et la lune, cloudW = largeur du nuage, fade = apparition du nuage.
     */
    fun moonUncovered(dx: Float, cloudW: Float, fade: Float): Float {
        if (cloudW <= 0f) return 1f
        val cover = (1f - kotlin.math.abs(dx) / (cloudW * 0.45f)).coerceIn(0f, 1f)
        return (1f - 0.8f * cover * fade.coerceIn(0f, 1f)).coerceIn(0.2f, 1f)
    }

    /**
     * 01/12 (2) — règle pure (testée) : la tempête voile la lune puis la découvre, en douceur (≈ 30 s le cycle).
     * 1 = découverte, 0,35 = voilée au plus fort.
     */
    fun stormVeil(tSec: Float): Float {
        val c = 0.5f + 0.5f * kotlin.math.cos(tSec * VEIL_W)       // 1 → 0 → 1
        val e = c * c * (3f - 2f * c)
        return 0.35f + 0.65f * e
    }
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

    /** 01/12 — règle pure (testée) : scintillement de la lune, entre 0 et 1 (deux battements lents mêlés). */
    fun moonTwinkle(tSec: Float): Float =
        (0.5f + 0.3f * kotlin.math.sin(tSec * 2.3f) + 0.2f * kotlin.math.sin(tSec * 7.1f + 1f)).coerceIn(0f, 1f)

    /** Règle pure (testée) : la caméra-entité d'Evil Dead passe toutes les 7 min (12 s de course). */
    const val ENTITY_EVERY_MS = 7 * 60_000L
    const val ENTITY_RUN_MS = 12_000L
    fun entityProgress(tMs: Long): Float? {
        val p = Math.floorMod(tMs - 3 * 60_000L, ENTITY_EVERY_MS)
        return if (p < ENTITY_RUN_MS) p.toFloat() / ENTITY_RUN_MS else null
    }

    /**
     * Règle pure (testée) : la silhouette masquée (clin d'œil à Halloween) est derrière la tombe
     * du milieu un passage de nuage sur trois ; au passage suivant, elle a disparu.
     */
    fun figureVisible(cloudPass: Int): Boolean = Math.floorMod(cloudPass, 3) == 1

    // ---------- Nosferatu (1922, domaine public) : l'ombre qui monte le long du mur de l'Abattoir ----------
    /**
     * Règle pure (testée) : progression (0..1) de l'ombre, ou null si elle n'est pas là. Elle apparaît quand le néon
     * se rallume après la grosse coupure (6,7 s du cycle de 9 s), un cycle sur trois, et disparaît à la coupure suivante.
     */
    fun nosferatu(t: Double): Float? {
        val u = t - 6.7
        if (u < 0) return null
        val cycle = Math.floor(u / 9.0).toLong()
        val within = u - cycle * 9.0
        if (Math.floorMod(cycle, 3L) != 1L || within >= 8.2) return null
        return (within / 8.2).toFloat()
    }

    // ---------- Predator : le viseur (trois points laser en triangle) sur le bouton du programme en cours ----------
    // 25/11 (David) : toutes les 30 s, 10 s bien calés sur le bouton ; à 5 s, de la fumée monte (laser = chaleur)
    const val LASER_EVERY_MS = 30_000L
    const val LASER_SHOW_MS = 10_000L

    /**
     * Règle pure (testée) : progression (0..1) du viseur, ou null s'il n'est pas là.
     * 25/11 (David, 21 h 23) : synchro avec la bête : les lasers arrivent quand le facehugger se pose sur le
     * visage de Frank (CLING_AT_S) et restent 10 s ; toutes les 30 s.
     */
    fun predatorLaser(tMs: Long): Float? {
        val p = leapCyclePhase(tMs / 1000.0) ?: return null
        val q = p - CLING_AT_S
        return if (q >= 0 && q < LASER_SHOW_MS / 1000.0) (q * 1000.0 / LASER_SHOW_MS).toFloat() else null
    }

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

    // ---------- Alien : l'œuf de l'Abattoir (25/11 : un seul, à gauche du corps pendu) ----------
    /** 25/11 (David) : une respiration verte (lueur + fumée) toutes les 15 s ; une sur deux, le facehugger sort (toutes les 30 s). */
    const val EGG_EVERY_S = 15.0
    private const val EGG_START_S = 20.0

    /** Règle pure (testée) : intensité (0..1) : 6 s toutes les 15 s (montée, tenue, retombée), 0 le reste du temps. */
    fun eggStir(t: Double): Float {
        val u = (t - EGG_START_S)
        if (u < 0) return 0f
        val p = u % EGG_EVERY_S
        return when {
            p < 1.5 -> (p / 1.5).toFloat()
            p < 4.5 -> 1f
            p < 6.0 -> ((6.0 - p) / 1.5).toFloat()
            else -> 0f
        }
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
    const val BEAST_HAS_OWN_TEAR = true   // 9/12 : le Frank de David (Gemini) arrive avec sa déchirure sanglante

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

    /** Règle pure (testée) : le trou déchiré dans le bandeau (contour irrégulier), points en dp autour du centre. */
    fun burstTear(): List<Pair<Float, Float>> {
        // 6/12 (2) : la bête de David (Gemini) arrive avec son propre papier déchiré → plus de trou dessiné
        if (BEAST_HAS_OWN_TEAR) return emptyList()
        val r = java.util.Random(666)
        return List(22) { i ->
            val a = i / 22f * 6.2832f
            val k = 0.7f + r.nextFloat() * 0.5f
            kotlin.math.cos(a) * 46f * k to kotlin.math.sin(a) * 26f * k
        }
    }

    /** Règle pure (testée) : 9/12 — la déchirure sanglante s'ouvre en 320 ms (léger rebond), puis reste. */
    fun tearOpen(tMs: Long): Float = when {
        tMs < 0 -> 0f
        tMs < 240 -> 0.25f + 0.85f * (tMs / 240f)
        tMs < 320 -> 1.1f - 0.1f * ((tMs - 240) / 80f)
        else -> 1f
    }

    /** 5/12 (David : « le chestburster disparaît très vite ») : il reste tant que l'annonce est là. */
    fun burstAlpha(tMs: Long): Float = if (tMs < 0) 0f else 1f

    /**
     * Règle pure (testée) : le facehugger sort de l'œuf une ouverture sur deux (25/11 : toutes les 30 s).
     * 1) ses pattes sortent de l'œuf grand ouvert (1,2 s) ; 2) il bondit vers nous (1,1 s).
     * Entre deux, l'œuf garde sa lueur verte et sa fumée (rien ne sort).
     */
    private fun leapCyclePhase(t: Double): Double? {
        // 25/11 : phase dans une période de 30 s qui commence à chaque 2e respiration (0..30 s), pour que la
        // bête, les lasers et la fumée qui suivent le bond restent dans la même scène
        val u = t - EGG_START_S - EGG_EVERY_S
        if (u < 0) return null
        return u % (2 * EGG_EVERY_S)
    }

    // 25/11 (David, photo des œufs) : l'œuf est FERMÉ au repos ; une fois sur deux : ça pulse vert (0-2,5 s),
    // il s'ouvre doucement (2,5-5,5 s), la bête monte d'entre les pétales (5,5-7,5 s), bond (7,5 s + LEAP_S),
    // puis il se referme doucement (11,5-14 s).
    const val OPEN_AT_S = 2.5
    const val OPEN_S = 3.0
    const val EMERGE_AT_S = 5.5
    const val EMERGE_S = 2.0   // 25/11 (David) : on voit d'abord le bout des pattes dépasser, puis il bondit
    const val LEAP_AT_S = EMERGE_AT_S + EMERGE_S
    const val CLOSE_AT_S = 11.5
    const val CLOSE_S = 2.5

    private fun smooth(x: Double): Float { val c = x.coerceIn(0.0, 1.0); return (c * c * (3 - 2 * c)).toFloat() }

    /** Règle pure (testée) : ouverture de l'œuf 0 (fermé) .. 1 (grand ouvert), toujours en douceur. */
    fun eggOpen(t: Double): Float {
        val p = leapCyclePhase(t) ?: return 0f
        return when {
            p < OPEN_AT_S -> 0f
            p < OPEN_AT_S + OPEN_S -> smooth((p - OPEN_AT_S) / OPEN_S)
            p < CLOSE_AT_S -> 1f
            p < CLOSE_AT_S + CLOSE_S -> 1f - smooth((p - CLOSE_AT_S) / CLOSE_S)
            else -> 0f
        }
    }

    /** La bête monte d'entre les pétales : progression 0..1, ou null. */
    fun facehuggerEmerge(t: Double): Float? {
        val p = leapCyclePhase(t) ?: return null
        return if (p >= EMERGE_AT_S && p < LEAP_AT_S) ((p - EMERGE_AT_S) / EMERGE_S).toFloat() else null
    }

    // 25/11 (David : « ralentis le bond, qu'on ait le temps de voir la bête ») : 2,2 s
    const val LEAP_S = 2.2

    /** Le bond (25/11 au soir : vers le visage de Frank) : progression 0..1, ou null. */
    fun facehuggerLeap(t: Double): Float? {
        val p = leapCyclePhase(t) ?: return null
        return if (p >= LEAP_AT_S && p < LEAP_AT_S + LEAP_S) ((p - LEAP_AT_S) / LEAP_S).toFloat() else null
    }

    // 25/11 (David, 21 h 23) : la bête se pose sur le visage de Frank, les lasers se calent sur elle ; quand le laser
    // chauffe (5 s), la fumée monte et elle se dissout (2 s) ; puis plus rien jusqu'au tour suivant.
    const val CLING_AT_S = LEAP_AT_S + LEAP_S
    const val DISSOLVE_AT_S = CLING_AT_S + 5.5
    const val DISSOLVE_S = 2.0

    /** Règle pure (testée) : opacité (0..1) de la bête agrippée au visage, ou null si elle n'y est pas. */
    fun facehuggerCling(t: Double): Float? {
        val p = leapCyclePhase(t) ?: return null
        return when {
            p < CLING_AT_S - 0.35 -> null
            p < CLING_AT_S -> ((p - (CLING_AT_S - 0.35)) / 0.35).toFloat()   // elle se referme sur la tête en touchant
            p < DISSOLVE_AT_S -> 1f
            p < DISSOLVE_AT_S + DISSOLVE_S -> (1.0 - (p - DISSOLVE_AT_S) / DISSOLVE_S).toFloat()
            else -> null
        }
    }
}
