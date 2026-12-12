package com.nuvio.tv.core.tools

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * 12/12 (réparation « Frank bloqué à 20:40 », au moment où la pub de RTL play figeait) : le mouchard.
 * Un petit fil vérifie chaque seconde que Frank répond. S'il ne répond plus depuis 3 s, il note ce que Frank
 * faisait (les lignes du code en cours), l'appli qui était devant et l'heure ; puis combien de temps ça a duré.
 * Les 8 derniers blocages vont dans le Rapport. Avec la clé des traces gardée à chaque version, Claude peut lire
 * exactement quelle partie de Frank bloquait.
 */
object Mouchard666 {
    private const val PREFS = "666tv_mouchard"
    private const val MAX = 8
    const val LIMIT_MS = 3_000L
    @Volatile private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        val bornAt = SystemClock.elapsedRealtime()
        Thread({
            while (true) {
                val ack = java.util.concurrent.atomic.AtomicBoolean(false)
                val postedAt = SystemClock.elapsedRealtime()
                main.post { ack.set(true) }
                var logged: Long = -1L
                while (!ack.get()) {
                    Thread.sleep(250L)
                    val waited = SystemClock.elapsedRealtime() - postedAt
                    if (logged < 0 && waited >= LIMIT_MS) logged = runCatching { begin(app, bornAt) }.getOrDefault(0L)
                }
                if (logged > 0) runCatching { end(app, logged, SystemClock.elapsedRealtime() - postedAt) }
                Thread.sleep(1_000L)
            }
        }, "mouchard666").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    private fun begin(app: Context, bornAt: Long): Long {
        val at = System.currentTimeMillis()
        val stack = Looper.getMainLooper().thread.stackTrace.take(14).joinToString("\n") { "  at $it" }
        val fg = com.nuvio.tv.core.wake.Return666.foreground666 ?: "?"
        val front = if (com.nuvio.tv.core.wake.WakeLaunch666.resumed) "Frank devant" else "devant : $fg"
        val since = (SystemClock.elapsedRealtime() - bornAt) / 1000
        val head = java.text.SimpleDateFormat("dd/MM HH:mm:ss", java.util.Locale.FRANCE).format(java.util.Date(at)) +
            " · Frank bloqué ≥ 3 s · $front" + (if (Announce666.inPlayer()) " · film en cours" else "") +
            " · $since s après le lancement"
        save(app, at, "$head\n$stack")
        return at
    }

    private fun end(app: Context, at: Long, totalMs: Long) {
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cur = p.getString("e$at", null) ?: return
        val first = cur.substringBefore('\n')
        p.edit().putString("e$at", first.replace("bloqué ≥ 3 s", "bloqué " + totalMs / 100 / 10.0 + " s") + "\n" + cur.substringAfter('\n')).apply()
    }

    private fun save(app: Context, at: Long, text: String) {
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val keys = p.all.keys.filter { it.startsWith("e") }.sortedBy { it.drop(1).toLongOrNull() ?: 0L }
        val e = p.edit()
        keys.dropLast(MAX - 1).forEach { e.remove(it) }
        e.putString("e$at", text).apply()
    }

    /** Pour le Rapport : les derniers blocages, du plus récent au plus ancien. */
    fun lines(context: Context): List<String> {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return p.all.entries.filter { it.key.startsWith("e") }
            .sortedByDescending { it.key.drop(1).toLongOrNull() ?: 0L }
            .mapNotNull { it.value as? String }
    }
}
