package com.nuvio.tv.core.tools

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.MainActivity
import com.nuvio.tv.core.calendar.CalendarEpisode
import com.nuvio.tv.core.calendar.CalendarRepository
import com.nuvio.tv.core.calendar.VfState
import com.nuvio.tv.core.plugin.PluginManager
import com.nuvio.tv.data.local.PluginDataStore
import com.nuvio.tv.ui.screens.home.Morgue666
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.ServerSocket
import java.time.Instant

/**
 * 01/01 (lot 2) : les vraies pannes, dans la vraie appli. Le vrai cavalier Lumio publié (copié dans /data/local/tmp)
 * interroge un petit serveur de l'essai, qui tombe en panne à la demande. Simulateur seulement, jamais une vraie Shield.
 */
@RunWith(AndroidJUnit4::class)
class Panne666Test {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ui = inst.uiAutomation
    private val context: Context get() = inst.targetContext
    private lateinit var activity: Activity
    private lateinit var server: ServerSocket
    @Volatile private var mode = "vide"
    private val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
    private val film = "tt7654321"

    private fun shell(c: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(c)).bufferedReader().use { it.readText() }
    private fun say(s: String) = android.util.Log.i("ECRAN666", s)
    private fun <T> field(o: Any, n: String): T {
        var c: Class<*>? = o.javaClass
        while (c != null) { runCatching { @Suppress("UNCHECKED_CAST") return c!!.getDeclaredField(n).apply { isAccessible = true }.get(o) as T }; c = c.superclass }
        throw NoSuchFieldException(n)
    }

    private fun answer(path: String): Pair<Int, String> = when {
        path.endsWith("manifest.json") && "/cfg" !in path -> 200 to "{\"name\":\"Essai\",\"version\":\"1.0.0\",\"scrapers\":[" +
            (if (path.startsWith("/deux")) listOf("lumio666", "wastream666") else listOf("lumio666")).joinToString(",") {
                """{"id":"$it","name":"$it","version":"1.0.0","filename":"$it.js","supportedTypes":["movie","tv"],"enabled":true}"""
            } + "]}"
        path.endsWith("666.js") -> 200 to shell("cat /data/local/tmp/" + path.substringAfterLast('/'))
        path.endsWith("manifest.json") -> 200 to """{"id":"x","name":"Lumio","version":"1.0.0"}"""
        mode == "wastream" && "/cfg2" in path -> 502 to "Bad gateway"
        mode == "un" && "tt9000001" in path -> 502 to "Bad gateway"
        mode == "panne" -> 502 to "Bad gateway"
        mode == "maintenance" -> 200 to "<!DOCTYPE html><html>Maintenance</html>"
        mode == "vf" -> 200 to """{"streams":[{"name":"Lumio 1080p","title":"Essai.Panne.2026.TRUEFRENCH.1080p.WEB.x264-FW.mkv","url":"http://127.0.0.1:${server.localPort}/v.mkv"}]}"""
        else -> 200 to """{"streams":[]}"""
    }

    private fun serve() {
        server = ServerSocket(0)
        Thread {
            while (!server.isClosed) runCatching {
                val s = server.accept()
                Thread {
                    runCatching {
                        s.use {
                            val path = it.getInputStream().bufferedReader().readLine().orEmpty().split(" ").getOrElse(1) { "" }
                            if ("/stream/" in path) asked += path
                            if (mode == "lent" && "/stream/" in path) Thread.sleep(90_000)
                            val (code, body) = answer(path); val b = body.toByteArray()
                            it.getOutputStream().apply { write("HTTP/1.1 $code X\r\nContent-Type: application/json\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(b); flush() }
                        }
                    }
                }.start()
            }
        }.apply { isDaemon = true }.start()
    }

    @Before fun ready() {
        assumeTrue("simulateur seulement", Build.HARDWARE in setOf("ranchu", "goldfish") && context.packageName == "com.nuviodebug.com")
        serve()
        context.getSharedPreferences("666tv_outils", Context.MODE_PRIVATE).edit().putString("bk_line", Coffre666.OLD_LINE).putLong("last_backup", System.currentTimeMillis()).commit()
        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
        activity = inst.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        install("")
    }

    private fun install(root: String) {
        runBlocking {
            val pm: PluginManager = field(watcher, "pluginManager")
            val store: PluginDataStore = field(pm, "dataStore")
            pm.repositories.first().forEach { pm.removeRepository(it.id) }
            val r = pm.addRepository("http://127.0.0.1:${server.localPort}$root/manifest.json")
            assertTrue("cavalier installé : $r", r.isSuccess)
            store.setScraperSettings("lumio666", mapOf("url" to "http://127.0.0.1:${server.localPort}/cfg/manifest.json"))
            store.setScraperSettings("wastream666", mapOf("url" to "http://127.0.0.1:${server.localPort}/cfg2/manifest.json"))
            pm.setPluginsEnabled(true); pm.refreshCavalierSlots()
            val on = pm.enabledScrapers.first().map { it.id }
            say("cavaliers actifs : $on"); assertTrue("$on", on.size == (if (root.isEmpty()) 1 else 2))
        }
        context.getSharedPreferences("666tv_pannes", Context.MODE_PRIVATE).edit().clear().commit()
        asked.clear()
    }
    @After fun close() { runCatching { server.close() }; runCatching { inst.runOnMainSync { activity.finish() } }; Thread.sleep(1500) }

    private val watcher: VfWatcher666 get() = field(activity, "vfWatcher666")
    private val vf get() = context.getSharedPreferences("666tv_vfcheck", Context.MODE_PRIVATE)
    private fun verdict() = vf.getString(film, null)?.substringBefore('|')
    private fun waiting() = vf.getStringSet("stream_queue", emptySet()).orEmpty()
    private fun set(v: String) = vf.edit().putString(film, v).putStringSet("stream_queue", setOf("$film|movie")).remove("panne:$film|movie").commit()
    private fun again() = vf.edit().remove("panne:$film|movie").commit()
    private fun pass() = runBlocking { asked.clear(); watcher.vfStreamPass { false }; say("$mode → ${verdict()} · à vérifier : ${waiting()} · demandes : ${asked.size}") }

    @Test fun a_listes_vf_une_panne_ne_change_rien() {
        val now = System.currentTimeMillis()
        set("DUB|$now|r|p")
        mode = "panne"; pass()
        assertEquals("toujours en VF", "DUB", verdict()); assertEquals("toujours à vérifier", 1, waiting().size); assertEquals(1, asked.size)
        pass(); assertEquals("pas redemandé avant 30 min", 0, asked.size)
        again(); mode = "maintenance"; pass(); assertEquals("DUB", verdict()); assertEquals(1, waiting().size)
        again(); mode = "vide"; pass(); assertEquals("vraie réponse : plus de VF", "NONE", verdict()); assertTrue(waiting().isEmpty())
        set("NONE|$now"); mode = "panne"; pass(); assertEquals("un film pas encore en VF reste à vérifier", 1, waiting().size)
        again(); mode = "vf"; pass(); assertEquals("DUB", verdict()); assertTrue(waiting().isEmpty())
        mode = "vide"; say(Reponse666.lines(context).toString()); assertTrue(Reponse666.lines(context).single().contains("revenu"))
    }

    @Test fun b_listes_vf_cavalier_trop_lent() {
        set("DUB|${System.currentTimeMillis()}|r|p"); mode = "lent"
        val t = System.currentTimeMillis(); pass(); say("attendu ${(System.currentTimeMillis() - t) / 1000} s")
        assertEquals("DUB", verdict()); assertEquals(1, waiting().size); assertTrue(System.currentTimeMillis() - t < 80_000)
    }

    @Test fun c_calendrier_pas_pu_verifier() = runBlocking {
        val cal: CalendarRepository = field(activity, "calendarRepository")
        val ep = CalendarEpisode(seriesId = "tt7654322", seriesName = "Essai", poster = null, season = 2, episode = 3, title = null,
            airInstant = Instant.now().minusSeconds(40 * 3600), addonBaseUrl = null, videoId = "tt7654322:2:3")
        mode = "panne"; assertEquals(VfState.UNVERIFIED, cal.checkVf(ep)); assertEquals("retenu", VfState.UNVERIFIED, cal.checkVf(ep))
        cal.clearVfNegativeCache(); mode = "vide"; assertEquals(VfState.NOT_YET, cal.checkVf(ep)); assertEquals(VfState.NOT_YET, cal.checkVf(ep))
        cal.clearVfNegativeCache(); mode = "panne"; assertEquals(VfState.UNVERIFIED, cal.checkVf(ep))
        com.nuvio.tv.core.calendar.VfWhy666.entries(context).take(1).forEach { say("${it.verdict} ${it.lines}") }
    }

    @Test fun d_enregistrement_auto_la_panne_ne_compte_pas() = runBlocking {
        assumeTrue(Record666.place(context)?.usb == true)
        val auto: AutoRecord666 = field(activity, "autoRecord666")
        val p = context.getSharedPreferences("666tv_auto_rec", Context.MODE_PRIVATE)
        fun one() = org.json.JSONArray(p.getString("films", "[]")).getJSONObject(0)
        fun now() = p.edit().putString("films", p.getString("films", "")!!.replace(Regex("\"next\":\\d+"), "\"next\":0")).commit()
        p.edit().putString("films", """[{"id":"$film","name":"Essai Panne (2026)","poster":"","tries":7,"next":0,"why":"","gave":0}]""").commit()
        mode = "panne"; auto.runOnce({ false }); say("panne → ${one()}")
        assertEquals("l'essai ne compte pas", 7, one().getInt("tries")); assertEquals(1, one().getInt("pannes")); assertEquals("pas abandonné", 0L, one().getLong("gave"))
        assertTrue(one().getString("why"), "en panne" in one().getString("why")); assertTrue(one().getLong("next") > System.currentTimeMillis() + 25 * 60_000)
        now(); mode = "vide"; auto.runOnce({ false }); say("vide → ${one()}")
        assertEquals("une vraie réponse compte", 8, one().getInt("tries")); assertTrue(one().getLong("gave") > 0)
        p.edit().remove("films").commit(); Unit
    }

    // ---------- le guetteur ----------

    private val guet get() = context.getSharedPreferences("666tv_guetteur", Context.MODE_PRIVATE)
    private fun minutes(key: String, interval: Long) = (guet.getLong(key, 0L) + interval - System.currentTimeMillis()) / 60_000
    private val films = (1..4).map { "tt900000$it" }
    private fun films(m: String): VfWatcher666.Run? = runBlocking {
        mode = m; asked.clear(); guet.edit().remove("at").commit()
        watcher.dailyRun { false }.also { say("$m → $it · demandes ${asked.size} (Wastream ${asked.count { a -> "/cfg2" in a }}) · prochain dans ${minutes("at", VfWatcher666.INTERVAL_MS)} min · ${guet.getInt("film_pannes", 0)} panne(s)") }
    }
    private fun neuf() {
        guet.edit().clear().putBoolean("named_v2", true).putBoolean("tmdb_v1", true).putBoolean("tmdb_baseline", true).putBoolean("horror_baseline", true)
            .putLong("cinema_clean_at", System.currentTimeMillis()).putLong("tracker_at", System.currentTimeMillis()).commit()
        watcher.essai666 = films
    }

    @Test fun f_guetteur_films() {
        neuf()
        assertEquals("panne : passage pas fini", null, films("panne")); assertEquals("après 3 pannes de suite on n'insiste pas", 3, asked.size)
        assertTrue("nouvel essai dans 30 min", minutes("at", VfWatcher666.INTERVAL_MS) in 28..30)
        assertEquals(null, films("panne")); assertTrue("puis 1 h", minutes("at", VfWatcher666.INTERVAL_MS) in 58..60)
        assertEquals(null, films("panne")); assertTrue("puis 2 h", minutes("at", VfWatcher666.INTERVAL_MS) in 118..120)
        assertEquals("puis le rythme normal", 0, films("panne")!!.checked); assertTrue(minutes("at", VfWatcher666.INTERVAL_MS) in 715..720)
        neuf()
        assertEquals("un seul film en panne", null, films("un")); assertEquals(4, asked.size)
        assertEquals("seul celui-là est redemandé", 4, films("vide")!!.checked); assertEquals(1, asked.size); assertTrue("tt9000001" in asked.single())
        assertEquals(0, guet.getInt("film_pannes", 0))
        neuf(); val r = films("vf")!!; assertEquals("la VF est toujours criée", 4, r.found.size)
    }

    @Test fun g_guetteur_deux_cavaliers() {
        install("/deux"); neuf()
        assertEquals("un des deux en panne : pas de conclusion", null, films("wastream"))
        assertEquals("seul celui qui était en panne est redemandé", 4, films("vide")!!.checked); assertEquals(4, asked.size); assertTrue(asked.all { "/cfg2" in it })
        // mort depuis plus d'un jour : il ne bloque plus
        neuf(); context.getSharedPreferences("666tv_pannes", Context.MODE_PRIVATE).edit().putLong("since_wastream666", System.currentTimeMillis() - 25 * 3600_000L).commit()
        assertEquals(4, films("wastream")!!.checked)
    }

    @Test fun h_guetteur_ple() = runBlocking {
        guet.edit().clear().putLong("ple_cal2_at", System.currentTimeMillis())
            .putString("ple_cal2", """[{"id":"tt9000009","t":"WWE Survivor Series","d":"${java.time.LocalDate.now().minusDays(1)}","p":"","tm":99}]""").commit()
        mode = "panne"; watcher.plePass { false }; say("PLE panne → ${guet.all}")
        assertEquals("pas de « pas encore de VF »", null, guet.getString("ple_log_99", null)); assertTrue(minutes("ple_at", VfWatcher666.PLE_INTERVAL_MS) in 28..30)
        guet.edit().remove("ple_at").commit(); mode = "vide"; watcher.plePass { false }
        assertTrue("vraie réponse : noté", guet.getString("ple_log_99", null) != null); assertTrue(minutes("ple_at", VfWatcher666.PLE_INTERVAL_MS) in 118..120)
    }

    // ---------- étape 1 : l'écran Enregistrements ----------

    private fun all(): String {
        val out = StringBuilder()
        fun walk(n: AccessibilityNodeInfo?) { n ?: return; n.refresh(); n.text?.let { out.append(it).append('\n') }; for (i in 0 until n.childCount) walk(n.getChild(i)) }
        ui.serviceInfo = ui.serviceInfo; ui.windows.forEach { walk(it.root) }; walk(ui.rootInActiveWindow)
        return out.toString()
    }
    private fun key(k: String, wait: Long = 1200) { shell("input keyevent $k"); Thread.sleep(wait) }

    @Test fun e_ecran_enregistrements_a_verifier() {
        ui.serviceInfo = ui.serviceInfo.apply { flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        val place = Record666.place(context)!!; Record666.init(context); Thread.sleep(3000)
        val f = File(place.dir, "Film louche.mkv").apply { writeBytes(ByteArray(3_000_000) { (it * 7).toByte() }) }
        val rec = Record666.fromJson(org.json.JSONArray("""[{"id":"louche","title":"Film louche","contentName":"Film louche","url":"","path":"${f.path}","status":"DONE","total":3000000,"usb":true,"addedAt":5,"watchedAt":1,"doubt":"2 Mo au lieu de 4,0 Go","checked":true}]"""))
        field<kotlinx.coroutines.flow.MutableStateFlow<List<Record666.Rec>>>(Record666, "_items").value = rec
        val end = System.currentTimeMillis() + 150_000
        while (System.currentTimeMillis() < end && "ENREGISTREMENTS" !in all()) {
            val a = all()
            when {
                "without account" in a -> { key("DPAD_DOWN"); key("DPAD_RIGHT"); key("DPAD_CENTER", 5000) }
                "Nuvio experience" in a || listOf("Get started", "Continue").any { "$it\n" in a } -> key("DPAD_CENTER", 5000)
                else -> { inst.runOnMainSync { Morgue666.shortcut = "records_666" }; Thread.sleep(4000) }
            }
        }
        Thread.sleep(4000); say(all().replace('\n', '|'))
        assertTrue("l'alerte est sur l'affiche", "⚠ à vérifier" in all()); assertFalse("pas de compte à rebours d'effacement", "effacé dans" in all())
        shell("input keyevent --longpress DPAD_CENTER"); Thread.sleep(4000); say(all().replace('\n', '|'))
        assertTrue("la raison est dans le menu", "2 Mo au lieu de 4,0 Go" in all()); assertTrue("C'est bon, enlever l'alerte" in all())
        key("DPAD_DOWN"); key("DPAD_DOWN"); Thread.sleep(3000); key("DPAD_CENTER", 3000)
        assertEquals("alerte enlevée", null, Record666.items.value.single().doubt); assertTrue("fichier toujours là", f.length() == 3_000_000L)
        assertFalse("⚠ à vérifier" in all()); f.delete()
    }
}
