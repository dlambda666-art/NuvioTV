package com.nuvio.tv.core.wake

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.File

/**
 * 04/12 (Shield du haut : Frank se ferme, « OutOfMemoryError: pthread_create » au Rapport) : on mesure avant
 * de corriger. Toutes les minutes (et toutes les 5 s pendant un film), Frank note combien de fils il fait
 * tourner et sa mémoire (virtuelle, réelle). Le Rapport montre le maximum de chaque vie de Frank et le dernier
 * relevé avant qu'il meure.
 */
object Mem666 {
    private const val PREFS = "666tv_mem"
    private val processStart = System.currentTimeMillis()
    @Volatile private var started = false
    @Volatile private var lastWrite = 0L
    private var maxThreads = 0; private var maxVmMb = 0; private var maxRssMb = 0

    data class Snap(val threads: Int, val vmMb: Int, val rssMb: Int)

    /** Règle pure (testée) : lit Threads / VmSize / VmRSS dans /proc/self/status. */
    fun parseStatus(text: String): Snap {
        fun kb(key: String) = Regex("""(?m)^$key:\s+(\d+)""").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        return Snap(kb("Threads").toInt(), (kb("VmSize") / 1024).toInt(), (kb("VmRSS") / 1024).toInt())
    }

    fun now(): Snap? = runCatching { parseStatus(File("/proc/self/status").readText()) }.getOrNull()

    /** Les fils par famille de nom (« OkHttp … » → OkHttp), les plus nombreux d'abord. */
    fun threadFamilies(max: Int = 12): String = runCatching {
        Thread.getAllStackTraces().keys.groupingBy { familyOf(it.name) }.eachCount()
            .entries.sortedByDescending { it.value }.take(max).joinToString(" · ") { "${it.key} ×${it.value}" }
    }.getOrDefault("?")

    /** Règle pure (testée) : famille d'un nom de fil (sans numéros ni adresses). */
    fun familyOf(name: String): String =
        name.replace(Regex("""https?://\S+"""), "").replace(Regex("""@[0-9a-f]+"""), "").replace(Regex("""\d+"""), "#").trim().take(40)

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        val h = Handler(Looper.getMainLooper())
        h.post(object : Runnable {
            override fun run() { sample(app); h.postDelayed(this, 60_000L) }
        })
    }

    fun sample(context: Context) {
        val s = now() ?: return
        var changed = false
        if (s.threads > maxThreads) { maxThreads = s.threads; changed = true }
        if (s.vmMb > maxVmMb) { maxVmMb = s.vmMb; changed = true }
        if (s.rssMb > maxRssMb) { maxRssMb = s.rssMb; changed = true }
        val t = System.currentTimeMillis()
        if (!changed && t - lastWrite < 30_000L) return
        lastWrite = t
        val line = "$processStart|$t|$maxThreads|$maxVmMb|$maxRssMb|${s.threads}|${s.vmMb}|${s.rssMb}"
        runCatching {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val cur = p.getString("cur", null)
            val ed = p.edit()
            if (cur != null && cur.substringBefore('|') != processStart.toString()) {
                val hist = p.getString("hist", "").orEmpty().lines().filter { it.isNotBlank() }.takeLast(7)
                ed.putString("hist", (hist + cur).joinToString("\n"))
            }
            ed.putString("cur", line).apply()
        }
    }

    /** Règle pure (testée) : une ligne lisible pour le Rapport. */
    fun describe(line: String): String? {
        val f = line.split('|'); if (f.size < 8) return null
        val start = f[0].toLongOrNull() ?: return null; val last = f[1].toLongOrNull() ?: return null
        fun hm(ms: Long) = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.FRANCE).format(java.util.Date(ms))
        return "vie de Frank ${hm(start)} → dernier relevé ${hm(last)} · fils max ${f[2]} · mémoire virtuelle max ${f[3]} Mo · " +
            "réelle max ${f[4]} Mo · au dernier relevé : ${f[5]} fils, ${f[6]} Mo virtuels, ${f[7]} Mo réels"
    }

    fun lines(context: Context): List<String> {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val all = p.getString("hist", "").orEmpty().lines().filter { it.isNotBlank() } + listOfNotNull(p.getString("cur", null))
        val head = "appareil : ${Build.SUPPORTED_ABIS.joinToString()} · processus ${if (android.os.Process.is64Bit()) "64" else "32"} bits · " +
            "mémoire de Frank ${Runtime.getRuntime().maxMemory() / 1048576} Mo"
        return listOf(head) + all.reversed().mapNotNull { describe(it) }
    }
}
