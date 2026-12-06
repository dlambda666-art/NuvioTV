package com.nuvio.tv.core.wake

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build

/**
 * FrankenStream (20/11) : au démarrage, Frank note dans le journal des annonces pourquoi il s'est fermé
 * la dernière fois, quand ce n'était pas normal (manque de mémoire, plantage, blocage). Sert à comprendre
 * les « film qui démarre puis YouTube revient » (surtout sur la Shield du haut).
 */
object ExitReason666 {
    private const val PREFS = "666tv_exit"

    /** Règle pure (testée) : texte du journal pour une raison de fermeture (null = fermeture normale). */
    fun describe(reason: Int): String? = when (reason) {
        ApplicationExitInfo.REASON_LOW_MEMORY -> "fermé par Android : manque de mémoire"
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "plantage"
        ApplicationExitInfo.REASON_ANR -> "bloqué (ne répondait plus)"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "fermé par Android : trop de ressources"
        ApplicationExitInfo.REASON_SIGNALED -> "fermé par Android (signal)"
        else -> null
    }

    /** 23/11 : une fois, on récupère la pile des derniers blocages déjà notés (avant que le Rapport sache les lire). */
    private fun backfill(context: Context, am: ActivityManager) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("backfill_2311", false)) return
        prefs.edit().putBoolean("backfill_2311", true).apply()
        val entries = am.getHistoricalProcessExitReasons(context.packageName, 0, 8)
            .filter { it.reason == ApplicationExitInfo.REASON_ANR }
            .sortedBy { it.timestamp }
            .mapNotNull { info ->
                val frames = runCatching { info.traceInputStream?.bufferedReader()?.use { mainThreadFrames(it.readText()) } }.getOrNull()
                    ?: return@mapNotNull null
                val z = java.time.Instant.ofEpochMilli(info.timestamp).atZone(java.time.ZoneId.systemDefault())
                "%02d/%02d %02d:%02d · %s\n%s".format(z.dayOfMonth, z.monthValue, z.hour, z.minute, describe(info.reason), frames)
            }
        if (entries.isNotEmpty()) prefs.edit().putString("traces", entries.takeLast(4).joinToString("\n\n")).apply()
    }

    fun logLastExit(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching { backfill(context, context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager) }
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        // 04/12 : seulement le processus principal (pas le gardien ni celui des images d'aperçu)
        val info = am.getHistoricalProcessExitReasons(context.packageName, 0, 6)
            .firstOrNull { it.processName == context.packageName } ?: return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (info.timestamp <= prefs.getLong("seen", 0L)) return
        prefs.edit().putLong("seen", info.timestamp).apply()
        val why = describe(info.reason) ?: return
        val t = java.time.Instant.ofEpochMilli(info.timestamp).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
        val inPlayer = Rescue666.lastBeat(context).let { it > 0 && info.timestamp - it in 0..Rescue666.PLAYER_FRESH_MS }
        com.nuvio.tv.core.tools.Announce666.log(
            context,
            "🧟 Frank s'est fermé à %02d:%02d : %s%s".format(t.hour, t.minute, why, if (inPlayer) " (pendant un film)" else ""),
            Build.MODEL ?: "Shield"
        )
        // 6/12 (cerveau) : mort pendant un film faute de mémoire (ou tué / plantage natif) → réserve plus petite ;
        // mort juste après une mise à jour → version suspecte
        if (inPlayer && info.reason in setOf(ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_CRASH_NATIVE,
                ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE)) {
            com.nuvio.tv.core.tools.Cerveau666.memoryStrike(context, why, info.timestamp)
        }
        if (info.reason == ApplicationExitInfo.REASON_CRASH || info.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
            info.reason == ApplicationExitInfo.REASON_ANR) {
            com.nuvio.tv.core.tools.Cerveau666.deathAfterUpdate(context, info.timestamp)
        }
        // 23/11 : où Frank était bloqué / a planté (les lignes du code, jamais de lien ni de clé) → Rapport pour Claude
        val where = when (info.reason) {
            ApplicationExitInfo.REASON_ANR -> runCatching {
                info.traceInputStream?.bufferedReader()?.use { mainThreadFrames(it.readText()) }
            }.getOrNull()
            else -> prefs.getString("crash_pending", null)
        }
        prefs.edit().remove("crash_pending").apply()
        // 04/12 : ce qu'Android dit de la fermeture (signal, mémoire au moment de mourir) → Rapport
        val details = details(info)
        // 02/12 : un plantage ou un blocage → le Docteur Frank l'examine (et si c'est un bug, le réparateur)
        if (info.reason == ApplicationExitInfo.REASON_CRASH || info.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
            info.reason == ApplicationExitInfo.REASON_ANR
        ) {
            com.nuvio.tv.core.tools.Docteur666.report(
                context, "plantage",
                "Frank s'est fermé tout seul : $why" + (if (inPlayer) " (pendant un film)" else "") +
                    (where?.let { "\nLignes du code au moment du problème :\n$it" } ?: "")
            )
        }
        if (!where.isNullOrBlank() || details.isNotBlank()) {
            val list = prefs.getString("traces", "").orEmpty().split("\n\n").filter { it.isNotBlank() }.takeLast(4)
            val entry = "%02d/%02d %02d:%02d · %s\n%s".format(
                java.time.Instant.ofEpochMilli(info.timestamp).atZone(java.time.ZoneId.systemDefault()).dayOfMonth,
                java.time.Instant.ofEpochMilli(info.timestamp).atZone(java.time.ZoneId.systemDefault()).monthValue,
                t.hour, t.minute, why, listOfNotNull(details.ifBlank { null }, where?.ifBlank { null }).joinToString("\n")
            )
            prefs.edit().putString("traces", (list + entry).joinToString("\n\n")).apply()
        }
    }

    /** 04/12 : ce qu'Android a noté sur la mort de Frank (et, pour un plantage natif, les bibliothèques en cause). */
    private fun details(info: ApplicationExitInfo): String {
        val base = "Android : ${info.description.orEmpty().take(120).ifBlank { "-" }} · code ${info.status} · " +
            "importance ${info.importance} · mémoire au moment de mourir ${info.pss / 1024} Mo (pss), ${info.rss / 1024} Mo (rss)"
        val native = if (info.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) runCatching {
            info.traceInputStream?.use { nativeHints(it.readBytes()) }
        }.getOrNull() else null
        return listOfNotNull(base, native?.ifBlank { null }?.let { "natif : $it" }).joinToString("\n")
    }

    /** Règle pure (testée) : dans un rapport de plantage natif (binaire), les noms lisibles utiles (.so, abort…). */
    fun nativeHints(bytes: ByteArray, max: Int = 10): String {
        val runs = Regex("""[\x20-\x7e]{6,}""").findAll(String(bytes, Charsets.ISO_8859_1)).map { it.value.trim() }
        return runs.filter { r ->
            r.contains(".so") || r.contains("Abort", true) || r.contains("signal", true) || r.startsWith("SIG") ||
                r.contains("Thread", false) || r.contains("fault", true)
        }.map { it.take(140) }.distinct().take(max).joinToString(" | ")
    }

    /** Règle pure (testée) : les 14 premières lignes « at … » du fil principal d'un rapport de blocage Android. */
    fun mainThreadFrames(dump: String, max: Int = 14): String? {
        val start = dump.indexOf("\"main\"")
        if (start < 0) return null
        return dump.substring(start).lineSequence().drop(1)
            .map { it.trim() }
            .takeWhile { it.isNotEmpty() }
            .filter { it.startsWith("at ") || it.startsWith("- ") }
            .take(max)
            .joinToString("\n")
            .ifBlank { null }
    }

    /** Règle pure (testée) : résumé d'un plantage (type + 12 premières lignes de la pile). */
    fun crashFrames(e: Throwable, max: Int = 12): String =
        (listOf("${e.javaClass.name}: ${e.message.orEmpty().take(120)}") +
            e.stackTrace.take(max).map { "at $it" } +
            (e.cause?.let { c -> listOf("cause: ${c.javaClass.name}: ${c.message.orEmpty().take(120)}") + c.stackTrace.take(6).map { "at $it" } } ?: emptyList())
        ).joinToString("\n")

    /** 23/11 : garde le résumé du plantage pour le journal du prochain démarrage (puis laisse Android faire). */
    fun installCrashCatcher(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString("crash_pending", "fil « ${thread.name} »\n" + crashFrames(e) +
                        // 04/12 : plus de fils possibles (pthread_create) → qui les occupe ?
                        (if (e is OutOfMemoryError || e.cause is OutOfMemoryError)
                            "\nfils : " + (Mem666.now()?.threads ?: "?") + " · " + Mem666.threadFamilies() else "")
                    ).commit()
            }
            previous?.uncaughtException(thread, e)
        }
    }

    /** Les derniers blocages / plantages (pour le Rapport pour Claude). */
    fun traces(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("traces", "").orEmpty()
}
