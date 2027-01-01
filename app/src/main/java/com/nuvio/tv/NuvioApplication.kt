package com.nuvio.tv

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.StrictMode
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.nuvio.tv.core.image.CustomPosterFallbackInterceptor
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.gif.GifDecoder
import coil3.gif.AnimatedImageDecoder
import coil3.svg.SvgDecoder
import coil3.request.crossfade
import coil3.request.allowHardware
import coil3.request.allowRgb565
import coil3.bitmapFactoryMaxParallelism

import okio.Path.Companion.toOkioPath
import com.nuvio.tv.core.diagnostics.SentryInitializer
import com.nuvio.tv.core.image.StaleWhileRevalidateCacheStrategy
import com.nuvio.tv.core.runtime.PluginRuntimeHooks
import com.nuvio.tv.core.sync.StartupSyncService
import com.nuvio.tv.core.sync.androidtv.AndroidTvChannelSyncService
import com.nuvio.tv.core.network.IPv4FirstDns
import com.nuvio.tv.data.local.ImagePerformancePreferences
import com.nuvio.tv.data.local.SentrySettingsDataStore
import com.nuvio.tv.data.simkl.SimklAnimeIdPreferenceHolder
import dagger.hilt.android.HiltAndroidApp
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class NuvioApplication : Application(), SingletonImageLoader.Factory {

    // 12/12 (Rapport : le processus des images meurt au démarrage — « plantage Java » — et le gardien ne démarre pas
    // à temps — ANR startForeground) : ces services démarraient (synchro, réseau…) dans CHAQUE processus de Frank,
    // même les petits. Ils ne sont plus créés que dans le processus principal (dagger.Lazy).
    @Inject lateinit var startupSyncServiceLazy: dagger.Lazy<StartupSyncService>
    @Inject lateinit var androidTvChannelSyncServiceLazy: dagger.Lazy<AndroidTvChannelSyncService>
    @Inject lateinit var sentrySettingsDataStoreLazy: dagger.Lazy<SentrySettingsDataStore>
    @Inject lateinit var imagePerformancePreferencesLazy: dagger.Lazy<ImagePerformancePreferences>
    @Inject lateinit var simklAnimeIdPreferenceHolderLazy: dagger.Lazy<SimklAnimeIdPreferenceHolder>
    private val sentrySettingsDataStore get() = sentrySettingsDataStoreLazy.get()
    private val androidTvChannelSyncService get() = androidTvChannelSyncServiceLazy.get()
    private val imagePerformancePreferences get() = imagePerformancePreferencesLazy.get()

    companion object {
        /**
         * Shared cookie jar for CloudStream extension HTTP requests.
         * Accessible so the player's OkHttpClient can share cookies
         * obtained during scraping (e.g., session tokens needed for playback).
         */
        val extensionCookieJar: CookieJar = object : CookieJar {
            private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                val hostCookies = store[url.host] ?: return emptyList()
                synchronized(hostCookies) {
                    return hostCookies.filter { cookie ->
                        cookie.expiresAt > System.currentTimeMillis()
                    }
                }
            }

            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                val hostCookies = store.getOrPut(url.host) { mutableListOf() }
                synchronized(hostCookies) {
                    cookies.forEach { newCookie ->
                        hostCookies.removeAll { it.name == newCookie.name }
                        hostCookies.add(newCookie)
                    }
                }
            }
        }
    }

    override fun onCreate() {
        // 12/12 : un plantage dans un petit processus (images, gardien) est gardé pour le Rapport
        runCatching {
            val p = if (android.os.Build.VERSION.SDK_INT >= 28) android.app.Application.getProcessName() else null
            if (p != null && p.contains(':')) {
                val prev = Thread.getDefaultUncaughtExceptionHandler()
                Thread.setDefaultUncaughtExceptionHandler { t, e ->
                    runCatching {
                        java.io.File(filesDir, "plantage_" + p.substringAfter(':') + ".txt").writeText(
                            java.text.SimpleDateFormat("dd/MM HH:mm:ss", java.util.Locale.FRANCE).format(java.util.Date()) + "\n" +
                                android.util.Log.getStackTraceString(e).lines().take(25).joinToString("\n"))
                    }
                    prev?.uncaughtException(t, e)
                }
            }
        }
        super.onCreate()
        // 15/11 : le petit processus des images d'aperçu (FFmpeg) ne lance rien d'autre
        val proc666 = if (android.os.Build.VERSION.SDK_INT >= 28) android.app.Application.getProcessName() else null
        // 04/12 : le gardien (rouvre Frank s'il meurt) ne charge rien de Frank
        if (proc666?.endsWith(com.nuvio.tv.core.wake.Garde666.PROCESS_SUFFIX) == true) return
        // processus principal seulement : la synchro et l'anime Simkl démarrent comme avant
        startupSyncServiceLazy.get()
        simklAnimeIdPreferenceHolderLazy.get()
        runCatching { com.nuvio.tv.core.horreur.Epitaphe666.init(this) }
        // 12/12 : la petite Shield (32 bits ou moins de 2,6 Go) ne décode pas l'AV1 → ces liens passent en dernier
        runCatching {
            val mi = android.app.ActivityManager.MemoryInfo()
            (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(mi)
            com.nuvio.tv.core.player.StreamAutoPlaySelector.noAv1666 =
                !android.os.Process.is64Bit() || mi.totalMem < 2_600L * 1024 * 1024
        }
        // 01/12 : chronomètre du démarrage (Rapport pour Claude)
        com.nuvio.tv.core.tools.Start666.processStarted()
        com.nuvio.tv.core.tools.Announce666.app666 = this
        // 12/12 : le mouchard (Frank bloqué plus de 3 s → noté pour le Rapport)
        runCatching { com.nuvio.tv.core.tools.Mouchard666.start(this) }
        SentryInitializer.start(this, sentrySettingsDataStore)
        PluginRuntimeHooks.onApplicationCreate(this)
        // 666TVF (09/11) : ce que Frank tenait, maintenant gardé sur la Shield
        com.nuvio.tv.core.tools.Groups666.init(this)
        com.nuvio.tv.core.tools.LocalCatalogs666.init(this)
        com.nuvio.tv.core.tools.VfCheck666.init(this)
        com.nuvio.tv.core.tools.Reponse666.init(this)
        runCatching { com.nuvio.tv.core.tools.NoFrench666.hashes(this) }   // fichiers sans VF connus dès le départ
        // 26/11 (réparation) : le lien entre les deux Shield démarre avec l'appli elle-même, pas seulement avec
        // l'écran de Frank. Android relance l'appli en fond (service « toujours revenir ») sans ouvrir l'écran :
        // la Shield du bas était allumée mais ne répondait plus à celle du haut (Enregistrements vides).
        // 18/12 (Super Frank apprend) : le savoir partagé (décalages d'épisode, cavaliers menteurs / faibles…)
        runCatching { com.nuvio.tv.core.tools.Savoir666.init(this) }
        runCatching { com.nuvio.tv.core.tools.TrackerNews666.init(this) }
        // 18/12 : les épisodes jumeaux (RAW 1751 / 1752) survivent aux redémarrages
        runCatching {
            val jp = getSharedPreferences("666tv_jumeaux", MODE_PRIVATE)
            if (jp.contains("j")) jp.edit().remove("j").apply()   // 01/01/2027 : notés aussi pour des séries normales ; le calendrier les réapprend
            com.nuvio.tv.core.player.StreamAutoPlaySelector.loadTwins666(
                (jp.getString("j2", "") ?: "").split(';').mapNotNull { e -> e.split('=').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
            )
            com.nuvio.tv.core.player.StreamAutoPlaySelector.twinSaver666 = { m ->
                jp.edit().putString("j2", m.entries.joinToString(";") { "${it.key}=${it.value}" }).apply()
            }
        }
        runCatching { com.nuvio.tv.core.tools.Lien666.start(this) }
        // 12/12 : l'essai anti-pub est retiré → la Shield reprend son DNS normal (45 s après le démarrage)
        val app666 = this
        Thread { runCatching { Thread.sleep(45_000L); com.nuvio.tv.core.tools.AntiPub666.undo(app666) } }.apply { isDaemon = true }.start()
        androidTvChannelSyncService.start()
        // Load locale synchronously so it's available before Activity.attachBaseContext.
        // SharedPreferences reads are fast (cached in memory after first access).
        val tag = getSharedPreferences("app_locale", Context.MODE_PRIVATE)
            .getString("locale_tag", null)
        LocaleCache.localeTag = tag ?: ""
        runCatching { com.nuvio.tv.core.tools.Juge666.init(this) }   // 02/12 : verdicts du Juge (étage 3)
        com.nuvio.tv.core.tools.Start666.mark("appli prête")
    }

    override fun newImageLoader(context: android.content.Context): ImageLoader {
        val imageOkHttpClient by lazy {
            val imageDispatcher = okhttp3.Dispatcher().apply {
                maxRequests = 32
                maxRequestsPerHost = 16
            }
            OkHttpClient.Builder()
                .dispatcher(imageDispatcher)
                .dns(IPv4FirstDns())
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .callTimeout(12, TimeUnit.SECONDS)
                .addInterceptor { chain ->
                    try {
                        chain.proceed(chain.request())
                    } catch (e: java.net.SocketTimeoutException) {
                        chain.withConnectTimeout(3, TimeUnit.SECONDS)
                            .withReadTimeout(4, TimeUnit.SECONDS)
                            .proceed(chain.request())
                    }
                }
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

        val imageLoaderRef: () -> ImageLoader = { SingletonImageLoader.get(this) }

        return ImageLoader.Builder(this)
            .components {
                add(CustomPosterFallbackInterceptor())
                if (Build.VERSION.SDK_INT >= 28) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
                add(SvgDecoder.Factory())
                add(
                    coil3.network.okhttp.OkHttpNetworkFetcherFactory(
                        callFactory = { imageOkHttpClient },
                        cacheStrategy = {
                            StaleWhileRevalidateCacheStrategy(
                                revalidationClient = { imageOkHttpClient },
                                imageLoaderProvider = imageLoaderRef,
                            )
                        },
                    )
                )
            }
            .memoryCache {
                val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val memoryInfo = ActivityManager.MemoryInfo()
                activityManager.getMemoryInfo(memoryInfo)
                val totalRamMb = memoryInfo.totalMem / (1024 * 1024)
                // Low-RAM devices (≤2GB): use 0.15 — larger cache reduces GC pressure
                // from rapid bitmap eviction during scrolling.
                // Mid-range devices (≤3GB): use 0.20 for decent image caching.
                // Normal devices (>3GB): use 0.25 for snappy image loading.
                // - allowHardware(false) keeps bitmaps on heap instead of GPU memory
                val cachePercent = when {
                    totalRamMb <= 2048 -> 0.15
                    totalRamMb <= 3072 -> 0.20
                    else -> 0.25
                }
                // maxSizePercent takes the share of largeMemoryClass under largeHeap (512 MB on
                // 1 GB TVs, ~77 MB of bitmaps), so a device the platform marks low-RAM takes it of
                // the standard memory class instead.
                val builder = MemoryCache.Builder()
                if (activityManager.isLowRamDevice) {
                    builder.maxSizeBytes((activityManager.memoryClass * 1024L * 1024L * cachePercent).toLong())
                } else {
                    builder.maxSizePercent(context, cachePercent)
                }
                builder.build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache").toOkioPath())
                    .maxSizeBytes(200L * 1024 * 1024)
                    .build()
            }
            .crossfade(false)
            .precision(coil3.size.Precision.INEXACT)
            .allowHardware(false)
            .allowRgb565(imagePerformancePreferences.rgb565Enabled)
            .bitmapFactoryMaxParallelism(4)
            .build()
    }
}
