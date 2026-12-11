package com.nuvio.tv.core.wake

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import java.io.File

/**
 * 04/12 (David, Shield du haut : « au réveil c'est YouTube, RTL ou l'écran de mise à jour », « la 4e dimension
 * coupe et me remet sur YouTube ») : le Rapport montre que Frank se ferme (plantage, ou fermé par Android) —
 * et avec lui mouraient aussi le service qui le rouvre au réveil et celui qui le ramène en plein film,
 * puisqu'ils vivaient dans le même processus. Au réveil, plus personne pour rouvrir Frank : l'appli d'en
 * dessous restait devant.
 *
 * Le gardien vit dans un tout petit processus à part (« :garde ») qui ne charge rien de Frank. Il :
 * - rouvre Frank quand l'écran s'allume, si Frank n'est plus en vie (sinon Frank s'en occupe lui-même) ;
 * - voit Frank mourir (Frank est attaché à lui) et le rouvre aussitôt s'il était à l'écran ou en plein film.
 * L'état passe par deux petits fichiers (pas de préférences partagées entre deux processus).
 */
object Garde666 {
    private const val TAG = "Garde666"
    const val PROCESS_SUFFIX = ":garde"

    private fun dir(context: Context) = File(context.filesDir, "garde666").apply { mkdirs() }

    /** Frank est à l'écran (onResume) ou non (onPause). Un plantage laisse « oui » : c'est voulu. */
    fun markFront(context: Context, front: Boolean) {
        runCatching { File(dir(context), "front").writeText(if (front) "1" else "0") }
    }

    /** Battement du lecteur (toutes les 5 s pendant un film). */
    fun markBeat(context: Context, at: Long) {
        runCatching { File(dir(context), "beat").writeText(at.toString()) }
    }

    /** 6/12 : une mise à jour s'installe → le gardien ne rouvre rien pendant 4 min (Android est occupé). */
    fun markUpdating(context: Context) { runCatching { File(dir(context), "maj").writeText(System.currentTimeMillis().toString()) } }
    fun clearUpdating(context: Context) { runCatching { File(dir(context), "maj").delete() } }
    fun updatingRecently(context: Context, now: Long = System.currentTimeMillis()): Boolean =
        runCatching { now - File(dir(context), "maj").readText().trim().toLong() in 0..240_000L }.getOrDefault(false)

    fun wasFront(context: Context): Boolean = runCatching { File(dir(context), "front").readText().trim() == "1" }.getOrDefault(false)
    fun lastBeat(context: Context): Long = runCatching { File(dir(context), "beat").readText().trim().toLong() }.getOrDefault(0L)

    /**
     * Règle pure (testée) : Frank vient de mourir, faut-il le rouvrir tout de suite ?
     * Seulement s'il était devant (à l'écran ou en plein film), écran allumé, et pas plus de 3 fois en 15 min
     * (un Frank qui replanterait aussitôt ne doit pas tourner en boucle).
     */
    fun shouldReviveOnDeath(wasFront: Boolean, lastBeat: Long, now: Long, screenOn: Boolean, recentRevives: Int): Boolean =
        screenOn && recentRevives < 3 && (wasFront || (lastBeat > 0 && now - lastBeat in 0..20_000L))

    /** Règle pure (testée) : à l'allumage de l'écran, le gardien rouvre Frank seulement si Frank n'est plus en vie. */
    fun shouldLaunchOnScreenOn(mainAlive: Boolean, recentRevives: Int): Boolean = !mainAlive && recentRevives < 3

    /** Le processus principal de Frank tourne-t-il ? */
    fun mainAlive(context: Context): Boolean = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        am.runningAppProcesses.orEmpty().any { it.processName == context.packageName }
    }.getOrDefault(true)

    /** Au démarrage de Frank : ce que le gardien a fait → journal des annonces (puis on vide). */
    fun flushRevives(context: Context) {
        val f = File(dir(context), "revives")
        val lines = runCatching { f.readLines() }.getOrDefault(emptyList()).filter { it.isNotBlank() }
        if (lines.isEmpty()) return
        runCatching { f.delete() }
        lines.takeLast(5).forEach { l ->
            val at = l.substringBefore(' ').toLongOrNull() ?: return@forEach
            val why = l.substringAfter(' ')
            val t = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
            com.nuvio.tv.core.tools.Announce666.log(
                context,
                "🛡 Le gardien a rouvert Frank à %02d:%02d (%s)".format(t.hour, t.minute,
                    if (why == "réveil") "TV allumée, Frank était fermé" else "Frank venait de se fermer"),
                "gardien"
            )
        }
    }

    /** Depuis Frank : démarre le gardien et s'y attache (le gardien saura quand Frank meurt). */
    fun attach(context: Context) {
        val app = context.applicationContext
        val intent = Intent(app, GardeService::class.java)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) app.startForegroundService(intent) else app.startService(intent)
        }.onFailure { Log.w(TAG, "gardien non démarré", it) }
        runCatching {
            app.bindService(intent, object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) = Unit
                override fun onServiceDisconnected(name: ComponentName?) = Unit
            }, Context.BIND_AUTO_CREATE)
        }.onFailure { Log.w(TAG, "attache au gardien impossible", it) }
    }
}

class GardeService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var receiver: BroadcastReceiver? = null
    private val revives = ArrayDeque<Long>()

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm?.createNotificationChannel(NotificationChannel(CHANNEL, "FrankenStream, le gardien", NotificationManager.IMPORTANCE_MIN))
        }
        val notification = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this))
            .setContentTitle("FrankenStream")
            .setContentText("Rouvre Frank s'il se ferme")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(ID, notification)
            }
        }
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != Intent.ACTION_SCREEN_ON) return
                // Frank en vie : il s'ouvre lui-même au réveil (WakeLaunchService). Sinon, c'est le gardien.
                handler.postDelayed({
                    if (Garde666.shouldLaunchOnScreenOn(Garde666.mainAlive(this@GardeService), recent())) revive("réveil")
                }, 1_200L)
            }
        }
        receiver = r
        registerReceiver(r, IntentFilter(Intent.ACTION_SCREEN_ON))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder = Binder()

    /** Frank (le seul attaché) s'est détaché : il vient de mourir (ou de s'arrêter). */
    override fun onUnbind(intent: Intent?): Boolean {
        handler.postDelayed({
            if (Garde666.mainAlive(this)) return@postDelayed
            val screenOn = runCatching { (getSystemService(POWER_SERVICE) as PowerManager).isInteractive }.getOrDefault(true)
            if (Garde666.shouldReviveOnDeath(Garde666.wasFront(this), Garde666.lastBeat(this), System.currentTimeMillis(), screenOn, recent()))
                revive("mort")
        }, 1_500L)
        return true
    }

    override fun onRebind(intent: Intent?) = Unit

    private fun recent(): Int {
        val now = System.currentTimeMillis()
        while (revives.isNotEmpty() && now - revives.first() > 15 * 60_000L) revives.removeFirst()
        return revives.size
    }

    private fun revive(why: String) {
        if (Garde666.updatingRecently(this)) return   // 6/12 : pas pendant une mise à jour
        revives.addLast(System.currentTimeMillis())
        runCatching { File(File(filesDir, "garde666").apply { mkdirs() }, "revives").appendText("${System.currentTimeMillis()} $why\n") }
        if (!WakeLaunch666.canAutoLaunch(this)) return
        val launch = packageManager.getLeanbackLaunchIntentForPackage(packageName)
            ?: packageManager.getLaunchIntentForPackage(packageName) ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        launch.putExtra(WakeLaunch666.EXTRA_WAKE, true)
        runCatching { startActivity(launch) }.onFailure { Log.w("Garde666", "réouverture refusée", it) }
    }

    override fun onDestroy() {
        receiver?.let { runCatching { unregisterReceiver(it) } }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "frank666_garde"
        private const val ID = 6662
    }
}
