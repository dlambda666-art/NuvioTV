package com.nuvio.tv.core.player

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger

/**
 * FrankenStream (15/11) : images d'aperçu « de secours » quand on avance dans un film.
 * Le lecteur d'images d'Android ne sait pas lire beaucoup de fichiers (MKV en 4K HDR,
 * Dolby Vision, liens debrid…) : les images n'apparaissaient presque jamais. Ici, FFmpeg
 * les lit tous. Il tourne dans un PROCESSUS À PART (« :thumbs666 ») : s'il plante sur un
 * fichier bizarre, seul ce petit processus tombe, jamais le film en cours.
 */
class ThumbService666 : Service() {
    private lateinit var thread: HandlerThread
    private lateinit var messenger: Messenger
    private var openedUrl: String? = null
    @Volatile private var lastErr666: String? = null

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("thumbs666").apply { start() }
        handler666 = object : Handler(thread.looper) {
            override fun handleMessage(msg: Message) {
                if (msg.what != WHAT_FRAME) return
                // 12/12 (David : « deux images puis toujours la même ») : quand on avance vite, les demandes
                // s'empilaient et MPV les faisait une par une. Une demande déjà dépassée par une plus récente est sautée.
                if (hasMessages(WHAT_FRAME)) {
                    runCatching { msg.replyTo?.send(Message.obtain(null, WHAT_FRAME).apply { arg1 = msg.arg1; data = Bundle().apply { putString(KEY_ERR, "dépassée") } }) }
                    return
                }
                val data = msg.data
                var err: String? = null
                val bytes = runCatching {
                    frame(data.getString(KEY_URL).orEmpty(), data.getBundle(KEY_HEADERS), data.getLong(KEY_TIME_US))
                }.onFailure { Log.d(TAG, "frame failed: ${it.message}"); err = (it.javaClass.simpleName + ": " + (it.message ?: "")).take(120) }.getOrNull()
                if (bytes == null && err == null) err = lastErr666
                val reply = Message.obtain(null, WHAT_FRAME).apply {
                    arg1 = msg.arg1
                    this.data = Bundle().apply { if (bytes != null) putByteArray(KEY_JPEG, bytes); err?.let { putString(KEY_ERR, it) } }
                }
                runCatching { msg.replyTo?.send(reply) }
            }
        }
        messenger = Messenger(handler666)
    }
    private lateinit var handler666: Handler

    /**
     * 12/12 (Rapport : « UnsatisfiedLinkError : cannot locate symbol av_init_packet ») : l'ancien lecteur d'images
     * FFmpeg ne pouvait PAS marcher dans Frank (sa bibliothèque se battait avec celle, plus récente, de MPV).
     * Maintenant c'est MPV lui-même — le même moteur que le lecteur — qui sort l'image : chargé en pause, il
     * « photographie » chaque image affichée (vo=image) en petit JPEG ; on saute, on attend le nouveau fichier.
     */
    private var mpv: `is`.xyz.mpv.MPV? = null
    private lateinit var outDir: java.io.File

    private fun ensureMpv(): `is`.xyz.mpv.MPV {
        mpv?.let { return it }
        outDir = java.io.File(cacheDir, "vignettes666").apply { deleteRecursively(); mkdirs() }
        val m = `is`.xyz.mpv.MPV()
        m.create(applicationContext)
        m.setOptionString("vo", "image")
        m.setOptionString("vo-image-format", "jpg")
        m.setOptionString("vo-image-jpeg-quality", "80")
        m.setOptionString("vo-image-outdir", outDir.absolutePath)
        m.setOptionString("vf", "scale=$WIDTH:$HEIGHT")
        m.setOptionString("ao", "null")
        m.setOptionString("aid", "no")
        m.setOptionString("sid", "no")
        m.setOptionString("hwdec", "mediacodec-copy,no")
        m.setOptionString("pause", "yes")
        m.setOptionString("keep-open", "yes")
        m.setOptionString("idle", "yes")
        m.setOptionString("cache", "yes")
        m.setOptionString("demuxer-max-bytes", "16MiB")
        m.setOptionString("demuxer-max-back-bytes", "4MiB")
        m.setOptionString("demuxer-readahead-secs", "1")
        m.setOptionString("hr-seek", "no")
        m.setOptionString("msg-level", "all=error")
        m.init()
        mpv = m
        return m
    }

    private fun newestJpeg(after: Long): java.io.File? =
        outDir.listFiles { f -> f.name.endsWith(".jpg") && f.lastModified() >= after && f.length() > 0 }?.maxByOrNull { it.lastModified() }

    private fun frame(url: String, headers: Bundle?, timeUs: Long): ByteArray? {
        if (!url.startsWith("http", ignoreCase = true)) return null
        lastErr666 = null
        val m = ensureMpv()
        val secs = (timeUs / 1_000_000.0).toString()
        val t0 = System.currentTimeMillis() - 1
        outDir.listFiles()?.forEach { it.delete() }
        if (url != openedUrl) {
            openedUrl = url
            val h = headers?.keySet()?.mapNotNull { k -> headers.getString(k)?.let { "$k: $it" } }.orEmpty()
            if (h.isNotEmpty()) m.setOptionString("http-header-fields", h.joinToString(",") { it.replace(",", "\\,") })
            m.setOptionString("start", secs)
            m.command("loadfile", url, "replace")
        } else {
            m.command("seek", secs, "absolute+keyframes")
        }
        // l'image arrive quand MPV a sauté et décodé (réseau + décodage) : 12 s maximum
        val deadline = System.currentTimeMillis() + 25_000L
        var f: java.io.File? = null
        while (System.currentTimeMillis() < deadline) {
            f = newestJpeg(t0)
            if (f != null) { Thread.sleep(80); break }
            // 12/12 : David vise déjà ailleurs → on abandonne celle-ci, MPV saute directement à la nouvelle
            if (handler666.hasMessages(WHAT_FRAME)) { lastErr666 = "dépassée"; return null }
            Thread.sleep(100)
        }
        if (f == null) { lastErr666 = "MPV n'a pas sorti d'image à temps (25 s)"; return null }
        return runCatching { f.readBytes() }.getOrNull().also { runCatching { f.delete() } }
    }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onDestroy() {
        runCatching { mpv?.destroy() }
        thread.quitSafely()
        super.onDestroy()
    }

    /** Côté lecteur : demande une image au processus à part, avec un délai maximum. */
    class Client(context: Context) {
        private val app = context.applicationContext
        @Volatile private var service: Messenger? = null
        @Volatile private var bound = false
        private val ids = AtomicInteger(0)
        private val waiting = java.util.concurrent.ConcurrentHashMap<Int, CompletableDeferred<ByteArray?>>()
        private val replies = Messenger(object : Handler(Looper.getMainLooper()) {
            override fun handleMessage(msg: Message) {
                val d = waiting.remove(msg.arg1) ?: return   // demande déjà abandonnée côté lecteur
                msg.data?.getString(KEY_ERR)?.let { lastServiceErr = it }
                d.complete(msg.data?.getByteArray(KEY_JPEG))
            }
        })
        private val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) { service = binder?.let { Messenger(it) } }
            override fun onServiceDisconnected(name: ComponentName?) {
                // le processus d'images est tombé (fichier bizarre) : Android le relancera
                service = null
                waiting.values.forEach { it.complete(null) }; waiting.clear()
            }
        }

        private fun ensureBound() {
            if (bound) return
            bound = runCatching { app.bindService(Intent(app, ThumbService666::class.java), connection, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        }

        @Volatile private var lastServiceErr: String? = null
        /** 11/12 : pourquoi la dernière demande n'a rien donné (pour le Rapport). */
        @Volatile var lastFailure: String? = null

        suspend fun frame(url: String, headers: Map<String, String>, timeUs: Long, timeoutMs: Long = 30_000L): Bitmap? {
            lastFailure = null
            lastServiceErr = null
            ensureBound()
            // le premier lancement du processus prend un instant — 11/12 (Rapport de David : « FFmpeg sans image
            // (3,0 s) » trois fois) : 3 s ne suffisaient pas pendant qu'un film 4K tourne → jusqu'à 12 s
            var waited = 0L
            while (service == null && waited < 12_000L) { kotlinx.coroutines.delay(100L); waited += 100L }
            val s = service ?: run {
                lastFailure = (if (bound) "le processus des images ne démarre pas" else "Android refuse le processus des images") +
                    (whyDied666()?.let { " — Android : $it" } ?: "")
                bound = false   // on retentera de le lancer à la prochaine demande
                return null
            }
            val id = ids.incrementAndGet()
            val deferred = CompletableDeferred<ByteArray?>()
            waiting[id] = deferred
            val msg = Message.obtain(null, WHAT_FRAME).apply {
                arg1 = id
                replyTo = replies
                data = Bundle().apply {
                    putString(KEY_URL, url)
                    putBundle(KEY_HEADERS, Bundle().apply { headers.forEach { (k, v) -> putString(k, v) } })
                    putLong(KEY_TIME_US, timeUs)
                }
            }
            if (runCatching { s.send(msg) }.isFailure) { waiting.remove(id); return null }
            val got = try { withTimeoutOrNull(timeoutMs) { deferred.await() ?: ByteArray(0) } } finally { if (!deferred.isCompleted) waiting.remove(id) }
            if (got == null) { waiting.remove(id); lastFailure = "trop long (" + timeoutMs / 1000 + " s)"; return null }
            if (got.isEmpty()) { lastFailure = if (service == null) "le processus des images est tombé (fichier bizarre ?)" else (lastServiceErr ?: "FFmpeg n'a pas su lire ce moment du fichier"); return null }
            val bytes = got
            return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }

        /**
         * 11/12 (Rapport : « le processus des images ne démarre pas », 12 s) : ce qu'Android a noté de la dernière
         * mort du processus des images (plantage, mémoire, refus…), pour le Rapport.
         */
        private fun whyDied666(): String? = runCatching {
            if (android.os.Build.VERSION.SDK_INT < 30) return null
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val e = am.getHistoricalProcessExitReasons(app.packageName, 0, 30)
                .firstOrNull { it.processName.endsWith(":thumbs666") } ?: return "aucune trace de lancement"
            val ago = (System.currentTimeMillis() - e.timestamp) / 1000
            val why = when (e.reason) {
                android.app.ApplicationExitInfo.REASON_CRASH -> "plantage Java"
                android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "plantage natif"
                android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "manque de mémoire"
                android.app.ApplicationExitInfo.REASON_ANR -> "bloqué (ANR)"
                android.app.ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "échec au démarrage"
                android.app.ApplicationExitInfo.REASON_SIGNALED -> "tué (signal ${e.status})"
                android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "trop gourmand"
                android.app.ApplicationExitInfo.REASON_USER_REQUESTED -> "arrêté"
                android.app.ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "Frank est mort"
                else -> "raison ${e.reason}"
            }
            "dernière mort il y a ${ago}s : $why" + (e.description?.take(90)?.let { " ($it)" } ?: "")
        }.getOrNull()

        fun release() {
            if (bound) runCatching { app.unbindService(connection) }
            bound = false; service = null
        }
    }

    companion object {
        private const val TAG = "Thumb666"
        const val WHAT_FRAME = 1
        const val KEY_URL = "url"
        const val KEY_HEADERS = "headers"
        const val KEY_TIME_US = "t"
        const val KEY_JPEG = "jpeg"
        const val KEY_ERR = "err666"
        const val WIDTH = 384
        const val HEIGHT = 216
    }
}
