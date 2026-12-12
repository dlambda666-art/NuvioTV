package com.nuvio.tv.core.player

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 666TV : images d'aperçu quand on avance ou recule dans la vidéo.
 *
 * Idée de Nuvio Arc (ysosrs123/NuvioTV-Fork), en version légère : pas de fabrication
 * de vignettes en arrière-plan (pas de stockage usé, pas de téléchargement en continu).
 * On va chercher UNE image, à l'endroit visé, seulement quand on fait une pause sur la
 * barre de progression. Les images déjà vues restent en mémoire (cases de 10 s).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SeekThumbnailProvider(context: android.content.Context? = null) {
    // 15/11 : quand le lecteur d'images d'Android échoue (MKV 4K, HDR, Dolby Vision, liens debrid…),
    // FFmpeg prend le relais, dans un processus à part (ThumbService666).
    private val ffmpeg666 = context?.let { ThumbService666.Client(it) }
    // 11/12 (David : « pas de vignette visible ») : ce qui se passe s'écrit dans le Rapport (étapes du lecteur).
    private val app666 = context?.applicationContext
    private var firstNoted666 = false
    private fun note666(step: String) { app666?.let { com.nuvio.tv.core.tools.Lecteur666.note(it, "vignettes : $step") } }
    private var useFfmpegFor666: String? = null
    private var ffmpegFailures666 = 0
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)
    private val mutex = Mutex()
    private var retriever: MediaMetadataRetriever? = null
    private var openedUrl: String? = null
    private var failedUrl: String? = null
    private val cache = object : LruCache<Long, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount
    }

    /** 12/12 : la dernière position visée par David (les demandes plus anciennes sont abandonnées). */
    @Volatile private var latestBucket666 = -1L

    /** Image à [positionMs] dans [url], ou null si le fichier ne s'y prête pas. */
    suspend fun frameAt(url: String, headers: Map<String, String>, positionMs: Long): Bitmap? {
        if (url.isBlank() || !url.startsWith("http", ignoreCase = true)) return null
        val bucket = positionMs / BUCKET_MS
        latestBucket666 = bucket
        // 12/12 (David : « la même image pendant 5-6 sauts ») : une image déjà prête à moins d'une minute
        // (préparée en douce ou déjà vue) s'affiche tout de suite, sans faire attendre MPV
        if (url == openedUrl) nearest666(bucket)?.let { return it }
        return withContext(dispatcher) {
            mutex.withLock {
                // pendant qu'on attendait son tour, David a déjà visé ailleurs : on laisse tomber celle-ci
                if (bucket != latestBucket666) return@withLock cache.get(bucket)
                grabLocked666(url, headers, bucket)
            }
        }
    }

    /**
     * 12/12 : préparation en douce pendant que le film tourne. Ne passe jamais devant une demande de David :
     * si le lecteur d'images est occupé, on ne fait rien.
     */
    suspend fun prefetch(url: String, headers: Map<String, String>, positionMs: Long): Boolean {
        if (url.isBlank() || !url.startsWith("http", ignoreCase = true)) return false
        val bucket = positionMs / BUCKET_MS
        return withContext(dispatcher) {
            if (!mutex.tryLock()) return@withContext false
            try {
                if (url == openedUrl && cache.get(bucket) != null) true
                else grabLocked666(url, headers, bucket) != null
            } finally { mutex.unlock() }
        }
    }

    /** Vrai si une image proche (moins d'une minute) de [positionMs] est déjà prête pour [url]. */
    fun hasNear(url: String, positionMs: Long): Boolean = url == openedUrl && nearest666(positionMs / BUCKET_MS) != null

    /** Vrai quand ce film ne donne plus de vignettes (trop d'échecs). */
    fun givenUp(url: String): Boolean = url == openedUrl && ffmpegFailures666 >= 3

    private fun nearest666(bucket: Long): Bitmap? {
        cache.get(bucket)?.let { return it }
        for (d in 1..NEAR_BUCKETS) {
            cache.get(bucket + d)?.let { return it }
            cache.get(bucket - d)?.let { return it }
        }
        return null
    }

    private suspend fun grabLocked666(url: String, headers: Map<String, String>, bucket: Long): Bitmap? {
                if (url != openedUrl) reset(url)
                cache.get(bucket)?.let { return it }
                if (url == failedUrl || url == useFfmpegFor666) return ffmpegFrame666(url, headers, bucket)
                val mmr = retriever ?: open(url, headers) ?: return ffmpegFrame666(url, headers, bucket)
                val timeUs = (bucket * BUCKET_MS + BUCKET_MS / 2) * 1000L
                // 12/12 (Rapports : « fichier ouvert » puis plus rien — Android restait bloqué à chercher l'image
                // pendant que le film chargeait) : 8 s maximum, sinon FFmpeg prend la main pour ce film
                val timed = grabTimed666(mmr, timeUs)
                if (timed === TIMEOUT666) {
                    note666("Android bloqué (8 s) → FFmpeg")
                    useFfmpegFor666 = url
                    retriever = null
                    Thread { runCatching { mmr.release() } }.start()
                    return ffmpegFrame666(url, headers, bucket)
                }
                var frame = timed as Bitmap?
                if (frame == null && !androidNullNoted666) { androidNullNoted666 = true; note666("Android ne sort pas d'image → FFmpeg") }
                // 666TV : image toute noire (souvent en 4K HDR / Dolby Vision, que la Shield ne sait
                // pas « photographier ») : on réessaie un peu plus loin, puis on n'affiche plus rien.
                if (frame != null && isBlack(frame)) {
                    frame = grab(mmr, timeUs + 4_000_000L, MediaMetadataRetriever.OPTION_NEXT_SYNC)
                        ?.takeUnless { isBlack(it) }
                    if (frame == null) {
                        blackCount++
                        if (blackCount >= 2) {
                            Log.d(TAG, "black frames only: thumbnails disabled for this stream")
                            note666("images noires (HDR / Dolby Vision ?) → FFmpeg")
                            failedUrl = url
                            cache.evictAll()
                        }
                        return ffmpegFrame666(url, headers, bucket)
                    }
                }
                if (frame != null) blackCount = 0
                if (frame != null && isStuckFrame(frame, bucket)) {
                    // Le fichier ne se laisse pas parcourir (enregistrement TV, MKV sans index…) :
                    // on renvoie toujours la même image. Mieux vaut ne rien montrer qu'une image fausse.
                    Log.d(TAG, "same frame at different positions: thumbnails disabled for this stream")
                    note666("toujours la même image → FFmpeg")
                    failedUrl = url
                    cache.evictAll()
                    return ffmpegFrame666(url, headers, bucket)
                }
                return frame?.also { cache.put(bucket, it); firstImage666("Android") } ?: ffmpegFrame666(url, headers, bucket)
    }

    private var blackCount = 0
    private var androidNullNoted666 = false

    /** 15/11 : l'image par FFmpeg (processus à part). Trois échecs de suite → on arrête pour ce fichier. */
    private suspend fun ffmpegFrame666(url: String, headers: Map<String, String>, bucket: Long): Bitmap? {
        val client = ffmpeg666 ?: return null
        if (ffmpegFailures666 >= 3) return null
        useFfmpegFor666 = url
        val timeUs = (bucket * BUCKET_MS + BUCKET_MS / 2) * 1000L
        val t0 = android.os.SystemClock.elapsedRealtime()
        // 12/12 (2) : c'est MPV qui sort l'image, et MPV lit le https lui-même → plus besoin du relais (plus rapide)
        val frame = client.frame(url, headers, timeUs)?.takeUnless { isBlack(it) }
        if (frame == null) {
            if (client.lastFailure?.contains("dépassée") == true) return null   // juste remplacée par une demande plus récente
            ffmpegFailures666++
            note666("FFmpeg sans image (" + (android.os.SystemClock.elapsedRealtime() - t0) / 100 / 10.0 + " s" +
                (client.lastFailure?.let { " : $it" } ?: "") + ")" +
                if (ffmpegFailures666 >= 3) " → plus de vignettes pour ce film" else "")
            return null
        }
        firstImage666("FFmpeg")
        ffmpegFailures666 = 0
        cache.put(bucket, frame)
        return frame
    }

    private var askedAt666 = 0L
    private fun firstImage666(how: String) {
        if (firstNoted666) return
        firstNoted666 = true
        note666("1re image prête ($how, " + (android.os.SystemClock.elapsedRealtime() - askedAt666) / 100 / 10.0 + " s)")
    }

    private val TIMEOUT666 = Any()
    private val grabber666 = java.util.concurrent.Executors.newCachedThreadPool { r -> Thread(r, "vignette-android").apply { isDaemon = true } }
    private fun grabTimed666(mmr: MediaMetadataRetriever, timeUs: Long): Any? = try {
        grabber666.submit<Bitmap?> {
            grab(mmr, timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: grab(mmr, timeUs, MediaMetadataRetriever.OPTION_PREVIOUS_SYNC)   // 11/12 : 2e essai
        }.get(8, java.util.concurrent.TimeUnit.SECONDS)
    } catch (_: java.util.concurrent.TimeoutException) { TIMEOUT666 } catch (_: Exception) { null }

    private fun grab(mmr: MediaMetadataRetriever, timeUs: Long, option: Int): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            mmr.getScaledFrameAtTime(timeUs, option, WIDTH, HEIGHT)
        } else {
            mmr.getFrameAtTime(timeUs, option)?.let { Bitmap.createScaledBitmap(it, WIDTH, HEIGHT, true) }
        }
    }.onFailure { Log.d(TAG, "frame failed at ${timeUs / 1000}ms: ${it.message}") }.getOrNull()

    /** Vrai si l'image est (presque) entièrement noire. */
    private fun isBlack(bitmap: Bitmap): Boolean {
        val sig = runCatching { signature(bitmap) }.getOrNull() ?: return false
        return sig.average() < 10.0 && (sig.maxOrNull() ?: 0L) < 28L
    }

    private var firstSignature: LongArray? = null
    private var firstSignatureBucket: Long = -1
    private var stuckCount = 0

    /** Empreinte grossière de l'image (8×8 niveaux de gris). */
    private fun signature(bitmap: Bitmap): LongArray {
        val small = Bitmap.createScaledBitmap(bitmap, 8, 8, true)
        return LongArray(64) { i ->
            val c = small.getPixel(i % 8, i / 8)
            (((c shr 16) and 0xFF) * 3L + ((c shr 8) and 0xFF) * 6L + (c and 0xFF)) / 10L
        }
    }

    /**
     * Vrai si la toute première image revient pour deux autres positions, à au moins
     * 20 s d'écart (petits sauts de 10 s compris) : le fichier ne se laisse pas parcourir.
     */
    private fun isStuckFrame(frame: Bitmap, bucket: Long): Boolean {
        val sig = runCatching { signature(frame) }.getOrNull() ?: return false
        val first = firstSignature
        if (first == null) {
            firstSignature = sig; firstSignatureBucket = bucket
            return false
        }
        if (first.isEmpty()) return false   // déjà vérifié : le fichier se parcourt bien
        if (kotlin.math.abs(bucket - firstSignatureBucket) < 2) return false
        val diff = sig.indices.sumOf { kotlin.math.abs(sig[it] - first[it]) } / 64.0
        if (diff < 3.0) stuckCount++ else if (stuckCount == 0) {
            // Le fichier se parcourt normalement : on ne surveille plus.
            firstSignature = LongArray(0)
        }
        return stuckCount >= 2
    }

    private fun open(url: String, headers: Map<String, String>): MediaMetadataRetriever? {
        val mmr = MediaMetadataRetriever()
        val t0 = android.os.SystemClock.elapsedRealtime()
        return runCatching {
            mmr.setDataSource(url, headers)
            note666("fichier ouvert (" + (android.os.SystemClock.elapsedRealtime() - t0) / 100 / 10.0 + " s)")
            retriever = mmr
            mmr
        }.onFailure {
            Log.d(TAG, "cannot open stream for thumbnails: ${it.message}")
            note666("Android n'ouvre pas le fichier → FFmpeg")
            runCatching { mmr.release() }
            failedUrl = url
        }.getOrNull()
    }

    private fun reset(url: String?) {
        retriever?.let { runCatching { it.release() } }
        retriever = null
        openedUrl = url
        firstNoted666 = false
        askedAt666 = android.os.SystemClock.elapsedRealtime()
        useFfmpegFor666 = null
        ffmpegFailures666 = 0
        cache.evictAll()
        firstSignature = null
        firstSignatureBucket = -1
        stuckCount = 0
        blackCount = 0
        androidNullNoted666 = false
    }

    suspend fun release() = withContext(dispatcher) {
        mutex.withLock { reset(null) }
        ffmpeg666?.release()
    }

    private companion object {
        const val TAG = "SeekThumbnail"
        const val BUCKET_MS = 10_000L
        const val WIDTH = 384
        const val HEIGHT = 216
        const val CACHE_BYTES = 32 * 1024 * 1024
        const val NEAR_BUCKETS = 6   // une minute de chaque côté
    }
}
