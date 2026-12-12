package com.nuvio.tv.core.wake

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent

/**
 * FrankenStream (16/11) : « toujours revenir à FrankenStream ».
 *
 * Un service d'accessibilité (activé une seule fois dans les réglages de la Shield) regarde quelle appli
 * passe au premier plan. Quand c'est l'accueil Nvidia / Google TV (bouton Accueil, fin d'Orange TV,
 * démarrage), il rouvre FrankenStream aussitôt. Il ne fait rien pendant Orange TV, Kodi, un film… :
 * seulement quand l'accueil d'Android apparaît.
 *
 * Porte de sortie : si l'accueil Nvidia réapparaît dans les 10 s qui suivent un retour (deux appuis sur
 * Accueil), on le laisse — pour atteindre les réglages de la Shield.
 */
object Return666 {
    const val EXTRA_RETURN = "666tv.return"
    private const val TAG = "Return666"

    /** Les accueils connus (Android TV, Google TV, Nvidia). Les autres sont trouvés par Android. */
    val KNOWN_HOMES = setOf(
        "com.google.android.tvlauncher",
        "com.google.android.apps.tv.launcherx",
        "com.google.android.leanbacklauncher"
    )

    /** Ce qui n'est jamais un accueil, même si ça se déclare comme tel (réglages, écran de veille…). */
    private val NEVER = setOf("com.android.systemui", "com.android.tv.settings", "android")

    /**
     * Règle pure (testée) : faut-il rouvrir FrankenStream ?
     * - l'appli au premier plan est un accueil (pas FrankenStream lui-même) ;
     * - l'écran est allumé ;
     * - on n'a pas déjà ramené FrankenStream il y a moins de 10 s (deux appuis sur Accueil = on reste).
     */
    fun shouldReturn(foreground: String, homes: Set<String>, own: String, screenOn: Boolean, sinceLastReturnMs: Long): Boolean =
        screenOn && foreground != own && foreground !in NEVER && foreground in homes &&
            (sinceLastReturnMs < 0 || sinceLastReturnMs >= 10_000L)

    /**
     * 17/11 (piège Orange TV) : les accueils à surveiller. Avant : toutes les applis qui se déclarent
     * « accueil » auprès d'Android — or Orange TV se déclare comme tel, et Frank la prenait pour l'accueil
     * Nvidia (impossible d'ouvrir Orange TV). Maintenant : seulement les accueils connus d'Android TV /
     * Google TV, plus l'accueil réellement choisi par Android s'il est d'un fabricant connu.
     */
    fun homes(context: Context): Set<String> {
        val default = runCatching {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            context.packageManager.resolveActivity(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
        }.getOrNull()
        return homesFrom(default, context.packageName)
    }

    /** Règle pure (testée) : l'accueil par défaut n'est retenu que s'il ressemble à un vrai accueil système. */
    fun homesFrom(defaultHome: String?, own: String): Set<String> {
        val d = defaultHome?.takeIf { it != own && it != "android" && looksLikeSystemHome(it) }
        return if (d != null) KNOWN_HOMES + d else KNOWN_HOMES
    }

    private fun looksLikeSystemHome(pkg: String): Boolean =
        pkg in KNOWN_HOMES || Regex("""(^com\.google\.android\..*launcher|^com\.nvidia\..*launcher|^com\.android\.launcher|tvlauncher)""").containsMatchIn(pkg)

    /**
     * 6/12 (David) : en quittant RTL (ou une autre appli) proprement, la Shield retombe sur YouTube au lieu
     * de l'accueil — YouTube n'a pas été choisi, c'est juste l'appli d'en dessous. Les applis « de chute ».
     */
    val FALLBACKS = setOf("com.google.android.youtube.tv", "com.google.android.youtube.tvunplugged")

    /** Ce qui ne compte pas comme « appli d'avant » (clavier, barre système, réglages rapides…). */
    fun isTransient(pkg: String): Boolean =
        pkg in NEVER || pkg.contains("inputmethod") || pkg.endsWith(".ime") || pkg.contains("leanback.ime")

    /**
     * Règle pure (testée) : YouTube passe devant juste après une autre appli (RTL, Orange TV…) sans passer par
     * l'accueil ni par Frank → c'est une chute après fermeture, retour au cimetière. YouTube ouvert depuis Frank
     * ou depuis l'accueil reste ouvert. Même porte de sortie de 10 s que pour l'accueil.
     */
    fun shouldReturnFromFallback(foreground: String, previous: String?, homes: Set<String>, own: String,
                                 screenOn: Boolean, sinceLastReturnMs: Long): Boolean =
        screenOn && foreground in FALLBACKS && previous != null && previous != foreground && previous != own &&
            previous !in homes && !isTransient(previous) &&
            (sinceLastReturnMs < 0 || sinceLastReturnMs >= 10_000L)

    fun component(context: Context): String = context.packageName + "/" + Return666Service::class.java.name

    /** Le service est-il activé dans les réglages d'accessibilité de la Shield ? */
    fun enabled(context: Context): Boolean = runCatching {
        val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        isListed(list, context.packageName, Return666Service::class.java.name)
    }.getOrDefault(false)

    /** Règle pure (testée) : le service figure-t-il dans la liste d'Android (formes longue ou courte) ? */
    fun isListed(list: String, pkg: String, cls: String): Boolean {
        val short = cls.removePrefix(pkg)
        return list.split(':').map { it.trim() }.any { it.equals("$pkg/$cls", true) || it.equals("$pkg/$short", true) }
    }

    /** Règle pure (testée) : la nouvelle liste d'Android avec notre service ajouté (sans doublon). */
    fun withService(list: String?, component: String): String {
        val items = list.orEmpty().split(':').map { it.trim() }.filter { it.isNotEmpty() && !it.equals(component, true) }
        return (items + component).joinToString(":")
    }

    /** Ouvre les réglages d'accessibilité de la Shield (pour l'activer à la main). */
    fun openSettings(context: Context) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { Log.w(TAG, "réglages d'accessibilité introuvables", it) }
    }

    /**
     * Active le service tout seul, par le débogage réseau de cette Shield (la même autorisation que
     * pour les mises à jour entre Shield : « Autoriser » une fois sur la TV). Renvoie un texte pour l'écran.
     */
    fun enableByAdb(context: Context): String = runCatching {
        val dir = java.io.File(context.filesDir, "adb666").apply { mkdirs() }
        val priv = java.io.File(dir, "adbkey"); val pub = java.io.File(dir, "adbkey.pub")
        if (!priv.exists() || !pub.exists()) dadb.AdbKeyPair.generate(priv, pub)
        dadb.Dadb.create("127.0.0.1", 5555, dadb.AdbKeyPair.read(priv, pub)).use { d ->
            val now = d.shell("settings get secure enabled_accessibility_services").output.trim().takeIf { it != "null" }
            val next = withService(now, component(context))
            d.shell("settings put secure enabled_accessibility_services '$next'")
            d.shell("settings put secure accessibility_enabled 1")
        }
        if (enabled(context)) "Activé ✓" else "Envoyé : vérifie dans quelques secondes"
    }.getOrElse { e ->
        Log.w(TAG, "activation par le débogage impossible", e)
        "Le débogage réseau n'est pas activé sur cette Shield (ou la demande n'a pas été acceptée) : active-le à la main"
    }

    /** Ouvre FrankenStream (depuis le service : Android l'autorise toujours à un service d'accessibilité). */
    /** 11/12 : l'appli au premier plan (vue par le service), pour mettre les téléchargements en pause devant RTL play. */
    @Volatile var foreground666: String? = null

    fun bringBack(context: Context) {
        val launch = context.packageManager.getLeanbackLaunchIntentForPackage(context.packageName)
            ?: context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        launch.putExtra(EXTRA_RETURN, true)
        runCatching { context.startActivity(launch) }.onFailure { Log.w(TAG, "retour refusé", it) }
    }
}

private const val CACHE_SWEEP_MS = 12 * 60_000L

class Return666Service : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var homes: Set<String> = emptySet()
    private var homesAt = 0L
    private var lastReturnAt = -1L
    /** 6/12 : la dernière vraie appli au premier plan (hors clavier/barre système), pour repérer la chute sur YouTube. */
    private var previousApp: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        homes = Return666.homes(this)
        homesAt = SystemClock.elapsedRealtime()
        // 20/11 : le service redémarre après une mise à jour (ou si Android a fermé Frank pendant un film)
        handler.postDelayed({ rescueCheck(rootInActiveWindow?.packageName?.toString()) }, 1_500L)
        handler.postDelayed({ rescueCheck(rootInActiveWindow?.packageName?.toString()) }, 6_000L)
        // 11/12 : après une mise à jour, Frank ne revient qu'après 20 s de répit → on revérifie ensuite
        handler.postDelayed({ rescueCheck(rootInActiveWindow?.packageName?.toString()) }, 24_000L)
        handler.postDelayed({ rescueCheck(rootInActiveWindow?.packageName?.toString()) }, 40_000L)
        handler.removeCallbacks(cacheSweep666); handler.postDelayed(cacheSweep666, CACHE_SWEEP_MS)
    }

    /** 20/11 : retour sur Frank après une mise à jour, ou si une autre appli a pris la place d'un film. */
    private fun rescueCheck(foreground: String?): Boolean {
        val now = System.currentTimeMillis()
        val orange = Rescue666.isOrange(this, foreground)
        if (Rescue666.shouldReturnAfterUpdate(Rescue666.updatePendingAt(this), now, foreground, packageName, orange)) {
            Rescue666.onFrankInFront(this)
            lastReturnAt = SystemClock.elapsedRealtime()
            handler.postDelayed({ Return666.bringBack(this) }, 350L)
            return true
        }
        if (Rescue666.shouldRescuePlayback(Rescue666.lastBeat(this), now, foreground, packageName, orange, Rescue666.isSettings(foreground))) {
            // Accueil ou autre appli choisie par toi : Frank arrête son battement (onStop) dans la seconde.
            // On revérifie 2 s plus tard : seul un Frank vraiment disparu (fermé par Android) garde son battement.
            if (!delayedPlaybackCheck) {
                delayedPlaybackCheck = true
                handler.postDelayed({ delayedPlaybackCheck = false; rescuePlaybackConfirmed() }, 2_000L)
            }
            return false
        }
        return false
    }

    private var delayedPlaybackCheck = false

    private fun rescuePlaybackConfirmed() {
        val foreground = rootInActiveWindow?.packageName?.toString()
        val now = System.currentTimeMillis()
        if (!Rescue666.shouldRescuePlayback(Rescue666.lastBeat(this), now, foreground, packageName,
                Rescue666.isOrange(this, foreground), Rescue666.isSettings(foreground))) return
        run {
            Rescue666.stopBeat(this)
            lastReturnAt = SystemClock.elapsedRealtime()
            runCatching {
                com.nuvio.tv.core.tools.Announce666.log(this, "🧟 Frank fermé pendant la lecture ($foreground est passé devant) → retour sur Frank", "lecture")
            }
            handler.postDelayed({ Return666.bringBack(this) }, 350L)
        }
    }

    /**
     * 11/12 (David : « faudrait pouvoir vider le cache toutes les 10 ou 15 min ») : tant que RTL play ou TF1+ est
     * devant, son cache est vidé toutes les 12 min, SANS fermer l'appli (le programme continue).
     */
    private val cacheSweep666 = object : Runnable {
        override fun run() {
            val fg = Return666.foreground666
            // 12/12 : plus de ménage sur la petite Shield (Stream Cell retirée en haut)
            if (fg != null && !com.nuvio.tv.core.player.StreamAutoPlaySelector.noAv1666 &&
                Regex("rtl|tf1", RegexOption.IGNORE_CASE).containsMatchIn(fg)) {
                val app = applicationContext
                Thread {
                    val ok = com.nuvio.tv.core.tools.Maj666.cleanAppCache(app, fg, stopApp = false)
                    if (!ok) runCatching { com.nuvio.tv.core.tools.Announce666.log(app, "🧹 Cache de $fg pas vidé (débogage réseau éteint ou pas autorisé)", "ménage") }
                }.start()
            }
            handler.postDelayed(this, CACHE_SWEEP_MS)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (!Return666.isTransient(pkg)) Return666.foreground666 = pkg
        // 11/12 : pendant qu'une mise à jour s'installe (fenêtre de confirmation, Android qui travaille), on ne
        // ramène pas Frank par-dessus
        if (Garde666.updatingRecently(this)) return
        if (pkg != packageName && rescueCheck(pkg)) return
        val now = SystemClock.elapsedRealtime()
        if (now - homesAt > 3_600_000L) { homes = Return666.homes(this); homesAt = now }
        val screenOn = runCatching { (getSystemService(POWER_SERVICE) as android.os.PowerManager).isInteractive }.getOrDefault(true)
        val since = if (lastReturnAt < 0) -1L else now - lastReturnAt
        val before = previousApp
        if (!Return666.isTransient(pkg) && pkg != before) previousApp = pkg
        val fallback = Return666.shouldReturnFromFallback(pkg, before, homes, packageName, screenOn, since)
        if (!fallback && !Return666.shouldReturn(pkg, homes, packageName, screenOn, since)) return
        if (fallback) runCatching {
            com.nuvio.tv.core.tools.Announce666.log(this, "🪦 Sortie de $before → $pkg pas demandé → retour au cimetière", "retour")
        }
        lastReturnAt = now
        // petit délai : laisse l'accueil finir d'apparaître (sinon il repasse devant)
        handler.postDelayed({ Return666.bringBack(this) }, 350L)
    }

    override fun onInterrupt() = Unit
}
