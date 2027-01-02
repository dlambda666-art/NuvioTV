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
    /** Série quotidienne : les épisodes dont la VF est sortie. */
    @Volatile private var dispo = setOf<Int>()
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
        mode == "vf" || mode == "liste" || mode == "film" -> 200 to """{"streams":[{"name":"Lumio 1080p","title":"Essai.Panne.2026.TRUEFRENCH.1080p.WEB.x264-FW.mkv","url":"http://127.0.0.1:${server.localPort}/v.mkv"}]}"""
        mode == "quotidienne" -> 200 to Regex("tt7100001[:%3A]+1[:%3A]+(\\d+)").find(path)?.groupValues?.get(1)?.toInt().let { n ->
            if (n == null || n !in dispo) """{"streams":[]}""" else """{"streams":[{"name":"Lumio 1080p","title":"Quotidienne.S01E0$n.${listOf("VFF", "VFQ", "FRENCH", "MULTi.VF")[n % 4]}.1080p.WEB.x264-FW.mkv","url":"http://127.0.0.1:${server.localPort}/q$n.mkv"}]}"""
        }
        mode == "episode" -> 200 to """{"streams":[{"name":"Lumio 1080p","title":"Essai.Panne.S02E03.VFQ.1080p.WEB.x264-FW.mkv","url":"http://127.0.0.1:${server.localPort}/e.mkv"}]}"""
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
                            val (code, body) = if (path == "/v.mkv") 200 to "" else answer(path)
                            val b = if (path != "/v.mkv") body.toByteArray() else if (mode == "film") vraiFilm else ("#EXTM3U\n" + "#EXTINF:6,\nhttp://exemple.invalid/1.ts\n".repeat(1490)).toByteArray()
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

    // ---------- 01/01/2027 (lot 3) ----------

    private val day = 24L * 3600_000
    private fun perime(m: String) = runBlocking {
        mode = m; asked.clear(); vf.edit().remove("apres:$film").commit(); guet.edit().remove("perime_n").commit()
        watcher.perimePass { false }; say("périmé, $m → ${vf.getString(film, null)} · doute ${vf.getLong("doute:$film", 0L)} · retrait ${vf.getLong("retire:$film", 0L)} · demandes ${asked.size}")
    }

    @Test fun i_vf_perimee_deux_fois_sept_jours() {
        val now = System.currentTimeMillis(); val auto = context.getSharedPreferences("666tv_auto_rec", Context.MODE_PRIVATE)
        install("/deux"); VfCheck666.essaiFiche = VfCheck666.Fiche(false, false, null, null)
        vf.edit().clear().putBoolean("mig_2211", true).putString(film, "DUB|${now - 40 * day}").commit()
        val queue = """[{"id":"tt9999999","name":"Autre (2026)","poster":"","tries":2,"next":${now + day},"why":"","gave":0}]"""
        auto.edit().putString("films", queue).putStringSet("films_seen", setOf(film, "tt9999999")).commit()
        guet.edit().putStringSet("vf_known", setOf(film, "tt9999999")).commit()
        perime("panne"); assertEquals("DUB", verdict()); assertEquals("une panne ne note rien", 0L, vf.getLong("doute:$film", 0L))
        perime("wastream"); assertEquals("un seul cavalier manque : rien", 0L, vf.getLong("doute:$film", 0L)); assertEquals("DUB", verdict())
        perime("vide"); assertEquals("1re fois : toujours en VF", "DUB", verdict()); assertTrue(vf.getLong("doute:$film", 0L) > 0); assertEquals("les deux ont répondu", 2, asked.size)
        perime("vide"); assertEquals("pas avant 7 jours", 0, asked.size); assertEquals("DUB", verdict())
        vf.edit().putLong("doute:$film", now - 8 * day).commit()
        perime("wastream"); assertEquals("8 jours après, un cavalier en panne : rien", "DUB", verdict())
        perime("vide"); assertEquals("2e fois complète : retirée", "NONE", verdict()); assertTrue(vf.getLong("retire:$film", 0L) > 0)
        assertEquals("la file d'enregistrement ne bouge pas", queue, auto.getString("films", ""))
        assertEquals("ce film peut recrier", setOf("tt9999999"), guet.getStringSet("vf_known", null)); assertEquals(setOf("tt9999999"), auto.getStringSet("films_seen", null))
        // l'autre Shield renvoie son ancienne VF
        VfCheck666.importVf(org.json.JSONObject().put(film, "DUB|${now - 40 * day}")); assertEquals("elle ne revient pas", "NONE", verdict())
        assertTrue(VfCheck666.exportVf().has("retire:$film"))
        // une vraie VF sort : cri et file d'enregistrement
        guet.edit().putBoolean("named_v2", true).putBoolean("tmdb_v1", true).putBoolean("tmdb_baseline", true).putBoolean("horror_baseline", true)
            .putLong("cinema_clean_at", now).putLong("tracker_at", now).remove("fresh").commit()
        watcher.essai666 = listOf(film); films("vf"); val cri = watcher.takePendingFresh(); say("cri : $cri")
        assertEquals(listOf(film), cri.map { it.imdbId }); assertEquals("DUB", verdict()); assertEquals(0L, vf.getLong("retire:$film", 0L))
        field<AutoRecord666>(activity, "autoRecord666").offerFilms(cri); assertTrue(auto.getString("films", "")!!.contains(film))
        // entendue à la lecture : définitive
        vf.edit().putString(film, "DUB|${now - 400 * day}|h").commit(); perime("vide"); assertEquals(0, asked.size); assertEquals("DUB", verdict())
        auto.edit().remove("films").remove("films_seen").commit(); VfCheck666.essaiFiche = null
    }

    @Test fun j_film_vf_des_jours_apres() = runBlocking {
        assumeTrue(Record666.place(context)?.usb == true); Record666.init(context)
        val auto: AutoRecord666 = field(activity, "autoRecord666"); val p = context.getSharedPreferences("666tv_auto_rec", Context.MODE_PRIVATE)
        val gave = System.currentTimeMillis() - 9 * day
        p.edit().putString("films", """[{"id":"$film","name":"Essai Panne (2026)","poster":"","tries":8,"next":0,"why":"","gave":$gave}]""").commit()
        mode = "vide"; auto.runOnce({ false }); val o = org.json.JSONArray(p.getString("films", "[]")).getJSONObject(0); say("9 jours, rien → $o")
        assertEquals("toujours guetté", gave, o.getLong("gave")); assertTrue((o.getLong("next") - System.currentTimeMillis()) / 3600_000 in 11..12)
        mode = "vf"; asked.clear(); auto.runOnce({ false }); assertEquals("pas avant 12 h", 0, asked.size)
        p.edit().putString("films", p.getString("films", "")!!.replace(Regex("\"next\":\\d+"), "\"next\":0")).commit()
        auto.runOnce({ false }); val r = Record666.items.value.firstOrNull { it.contentId == film }; say("VF arrivée → ${r?.label} ${r?.status} · file ${p.getString("films", "")}")
        assertTrue("enregistrement lancé", r != null); assertEquals("[]", p.getString("films", ""))
        Record666.delete(context, r!!.id); Unit
    }

    /** De la vraie cloche jusqu'à la vraie file d'enregistrement : 8 épisodes, un par jour, VF en ordre et en retard. */
    @Test fun l_serie_quotidienne_un_cri_un_enregistrement_par_episode() = runBlocking {
        assumeTrue(Record666.place(context)?.usb == true); Record666.init(context)
        Thread.sleep(40_000)   // la cloche de l'appli a fait son premier tour (le suivant est 20 min après)
        val id = "tt7100001"; val cal: CalendarRepository = field(activity, "calendarRepository"); val auto: AutoRecord666 = field(activity, "autoRecord666")
        val p = context.getSharedPreferences("666tv_auto_rec", Context.MODE_PRIVATE); val now = System.currentTimeMillis()
        val rythme = context.getSharedPreferences("666tv_rythme_1", Context.MODE_PRIVATE)
        field<com.nuvio.tv.domain.repository.WatchProgressRepository>(cal, "watchProgressRepository").saveProgress(
            com.nuvio.tv.domain.model.WatchProgress(id, "series", "Quotidienne", null, null, null, "$id:1:99", 1, 99, null, 60_000, 3_000_000, now), false)
        val eps = (1..8).map { CalendarEpisode(seriesId = id, seriesName = "Quotidienne", poster = null, season = 1, episode = it, title = null,
            airInstant = Instant.ofEpochMilli(now - (27 - 2 * it) * 12L * 3600_000), addonBaseUrl = null, videoId = "$id:1:$it") }
        val cache: MutableMap<String, Any> = field(cal, "episodeCache")
        val box = Class.forName("com.nuvio.tv.core.calendar.CalendarRepository\$CachedEpisodes").declaredConstructors.first { it.parameterCount == 2 }.apply { isAccessible = true }
        fun garde() { cache[id] = box.newInstance(System.currentTimeMillis(), eps) }
        garde(); cal.toggleBell(id); p.edit().remove("pending").remove("seen").commit(); mode = "quotidienne"
        suspend fun tour(vararg n: Int): List<Int> {
            dispo = n.toSet(); garde(); cal.clearVfNegativeCache(); rythme.edit().apply { rythme.all.keys.filter { it.startsWith("n:") }.forEach { remove(it) } }.commit()
            val cri = cal.newVfEpisodesToAnnounce().filter { it.seriesId == id }
            auto.offer(cri + cal.takeSilent666(), cal.episodes(daysBack = 45, daysAhead = 3))
            return cri.map { it.episode }.sorted().also { say("VF de ${dispo} → cri $it · file ${auto.pending().map { x -> x.episode }}") }
        }
        assertEquals(listOf(4), tour(4)); assertEquals("le lendemain et le surlendemain, au même tour", listOf(5, 6), tour(4, 5, 6))
        assertEquals("la veille, en retard", listOf(3), tour(3, 4, 5, 6)); assertEquals("plus de 10 jours", listOf(1, 2), tour(1, 2, 3, 4, 5, 6))
        assertEquals(listOf(7, 8), tour(1, 2, 3, 4, 5, 6, 7, 8)); assertEquals("aucun double cri", emptyList<Int>(), tour(1, 2, 3, 4, 5, 6, 7, 8))
        assertEquals("tous mis de côté", (1..8).toList(), auto.pending().map { it.episode }.sorted())
        // criés par l'ancienne version mais jamais mis de côté : retrouvés une fois
        garde(); assertEquals((1..8).toList(), cal.missedDaily666().filter { it.seriesId == id }.map { it.episode }.sorted())
        auto.runOnce({ false }, { eps }); val r = Record666.items.value.filter { it.contentId == id }
        say("enregistrements : " + r.sortedBy { it.episode }.map { "${it.label} ← ${it.url.substringAfterLast('/')}" })
        assertEquals("un enregistrement par épisode, avec son propre fichier", (1..8).map { it to "q$it.mkv" }, r.map { it.episode to it.url.substringAfterLast('/') }.sortedBy { it.first })
        r.forEach { Record666.delete(context, it.id) }; p.edit().remove("pending").remove("seen").commit()
        // la même série, mais toute la saison sortie le même jour
        val bloc = com.nuvio.tv.core.calendar.markTwins666(eps.map { it.copy(airInstant = Instant.ofEpochMilli(now - 3 * day)) })
        auto.offer(bloc, bloc); assertEquals((1..8).toList(), auto.pending().map { it.episode }.sorted())
        auto.runOnce({ false }, { bloc }); val r2 = Record666.items.value.filter { it.contentId == id }
        say("saison d'un coup : " + r2.sortedBy { it.episode }.map { "${it.label} ← ${it.url.substringAfterLast('/')}" })
        assertEquals((1..8).map { it to "q$it.mkv" }, r2.map { it.episode to it.url.substringAfterLast('/') }.sortedBy { it.first })
        r2.forEach { Record666.delete(context, it.id) }; cal.toggleBell(id); p.edit().remove("pending").remove("seen").commit(); Unit
    }

    @Test fun k_episode_passage_du_dixieme_jour() = runBlocking {
        val cal: CalendarRepository = field(activity, "calendarRepository"); val now = System.currentTimeMillis()
        val rythme = { context.getSharedPreferences("666tv_rythme_1", Context.MODE_PRIVATE) }
        rythme().edit().clear().commit()
        fun ep(id: String, hours: Long) = CalendarEpisode(seriesId = id, seriesName = "Essai Panne", poster = null, season = 2, episode = 3, title = null,
            airInstant = Instant.ofEpochMilli(now - hours * 3600_000), addonBaseUrl = null, videoId = "$id:2:3")
        suspend fun tour(m: String, e: CalendarEpisode): List<String> { mode = m; asked.clear(); return cal.slowPass666(listOf(e), setOf(e.seriesId), System.currentTimeMillis()).map { it.key }.also { say("$m ${e.key} → cri $it · demandes ${asked.size} · ${rythme().all}") } }
        // VF déjà là quand l'épisode passe le 10e jour
        val a = ep("tt7000001", 241); assertEquals(listOf(a.key), tour("episode", a))
        // une vérification faite juste avant (réponse retenue 30 min) ne cache pas la VF
        val b = ep("tt7000002", 241); mode = "vide"; assertEquals(VfState.NOT_YET, cal.checkVf(b)); assertEquals(listOf(b.key), tour("episode", b))
        // pas encore de VF : une fois par jour, puis le cri
        val c = ep("tt7000003", 241); assertTrue(tour("vide", c).isEmpty()); assertTrue(asked.isNotEmpty()); assertTrue(tour("episode", c).isEmpty()); assertEquals("une fois par jour", 0, asked.size)
        rythme().edit().putLong("n:${c.key}", now - 1).commit(); assertEquals(listOf(c.key), tour("episode", c))
        // panne : la vérification du jour n'est pas perdue
        val d = ep("tt7000004", 241); assertTrue(tour("panne", d).isEmpty()); assertTrue((rythme().getLong("n:${d.key}", 0L) - System.currentTimeMillis()) / 60_000 in 115..120)
        // vieil épisode d'une série jamais suivie ici : pas de cri, mais pris pour l'enregistrement
        cal.takeSilent666(); val e = ep("tt7000005", 20 * 24); assertTrue(tour("episode", e).isEmpty()); assertEquals(listOf(e.key), cal.takeSilent666().map { it.key })
        val f = ep("tt7000003", 20 * 24).copy(episode = 3); rythme().edit().putLong("s:tt7000003", now).commit(); assertEquals("série suivie : il crie", listOf(f.key), tour("episode", f))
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

    // ---------- 02/01/2027 : films en échec retentés ----------

    /** Un vrai petit MKV de 3 Mo, entier. */
    private val vraiFilm: ByteArray by lazy {
        fun h(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
        val n = 3_000_000
        h(0x1A, 0x45, 0xDF, 0xA3, 0x85, 1, 2, 3, 4, 5) + h(0x18, 0x53, 0x80, 0x67, 0x01) + ByteArray(7) { (n.toLong() shr (8 * (6 - it))).toByte() } + ByteArray(n) { (it * 31).toByte() }
    }

    @Test fun m_film_en_echec_retente_jusqu_au_bon_lien() = runBlocking {
        assumeTrue(Record666.place(context)?.usb == true)
        val auto: AutoRecord666 = field(activity, "autoRecord666"); val p = context.getSharedPreferences("666tv_auto_rec", Context.MODE_PRIVATE)
        val items: kotlinx.coroutines.flow.MutableStateFlow<List<Record666.Rec>> = field(Record666, "_items")
        val dir = Record666.place(context)!!.dir.apply { mkdirs() }; val h = 3_600_000L; val t0 = System.currentTimeMillis()
        fun rec(id: String, name: String, st: Record666.Status, doubt: String? = null) = Record666.Rec(id, name, name, id, "movie", id, null, null, null, "2026", "1080p", "", emptyMap(),
            File(dir, "$name (2026).mkv").path, null, null, null, -1, st, if (st == Record666.Status.FAILED) "Fichier incomplet" else null, t0 - 13 * h, true, auto = true, doubt = doubt, checked = true)
        val ancien = File(dir, "Essai Panne (2026).mkv").apply { writeBytes(ByteArray(1_500_000) { 7 }) }; val douteux = File(dir, "Douteux (2026).mkv").apply { writeBytes(ByteArray(90_000) { 9 }) }
        val a0 = ancien.readBytes(); val d0 = douteux.readBytes()
        p.edit().remove("films").remove("films_retry").putBoolean("on", true).commit()
        items.value = listOf(rec(film, "Essai Panne", Record666.Status.FAILED), rec("tt7000001", "Douteux", Record666.Status.DONE, "0 Mo au lieu de 8,7 Go"))
        fun suivi() = AutoRecord666.suivi(context, film)!!
        suspend fun essai(m: String, at: Long) { mode = m; asked.clear(); auto.retryFailed({ false }, at); say("$m → ${suivi().tries}/28 · demandes ${asked.size} · ${suivi().log.last().what}") }
        fun intacts(q: String) { assertTrue("$q : ancien fichier", ancien.readBytes().contentEquals(a0)); assertTrue("$q : fichier à vérifier", douteux.readBytes().contentEquals(d0)); assertEquals("$q : sa fiche", "0 Mo au lieu de 8,7 Go", items.value.single { it.id == "tt7000001" }.doubt) }
        suspend fun fini(): Record666.Rec { repeat(120) { val r = items.value.firstOrNull { it.id == film }; if (r != null && r.status != Record666.Status.QUEUED && r.status != Record666.Status.RUNNING) return r; kotlinx.coroutines.delay(1_000) }; error("pas fini : ${items.value}") }

        try {
        auto.essaiDroit = { AutoRecord666.Droit.OUI }
        essai("panne", t0); assertEquals("une panne ne compte pas", 0, suivi().tries); assertTrue(suivi().nextAt <= t0 + h)
        essai("vide", t0 + h); assertEquals("une vraie réponse compte", 1, suivi().tries); intacts("sans lien")
        essai("vide", t0 + 2 * h); assertEquals("pas avant 12 h", 0, asked.size)
        auto.essaiDroit = { AutoRecord666.Droit.CINEMA }; essai("film", t0 + 14 * h); assertEquals("cinéma : rien demandé", 0, asked.size); assertEquals(1, suivi().tries)
        auto.essaiDroit = { AutoRecord666.Droit.OUI }
        val autre = rec("tt7000002", "Autre", Record666.Status.RUNNING); items.value = items.value + autre
        essai("film", t0 + 27 * h); assertEquals("un enregistrement en cours : rien demandé", 0, asked.size); assertEquals(autre, items.value.single { it.id == "tt7000002" }); items.value = items.value - autre
        // le lien donne une liste de lecture : échec noté, rien d'écrasé
        essai("liste", t0 + 27 * h); val r1 = fini(); say("liste → ${r1.status} ${r1.error} · ${File(r1.path).name}"); assertEquals(Record666.Status.FAILED, r1.status); intacts("liste de lecture")
        assertFalse("autre nom que l'ancien fichier", r1.path == ancien.path)
        essai("vide", t0 + 28 * h); assertTrue(suivi().log.last().what, suivi().log.last().what.startsWith("échec")); assertEquals(2, suivi().tries)
        // le MÊME lien donne maintenant le vrai film
        essai("film", t0 + 40 * h); val r2 = fini(); say("film → ${r2.status} · ${File(r2.path).name} · ${File(r2.path).length()} octets · ${r2.origin}")
        assertEquals(Record666.Status.DONE, r2.status); assertTrue("entier", File(r2.path).readBytes().contentEquals(vraiFilm)); assertEquals("3 Mo seulement : signalé, c'est voulu", "tout petit fichier (2 Mo)", r2.doubt); intacts("film récupéré")
        essai("film", t0 + 60 * h); assertEquals("plus rien après la réussite", 0, asked.size); assertEquals(3, suivi().tries)
        assertEquals("un seul bon enregistrement", 1, items.value.count { it.status == Record666.Status.DONE && it.contentId == film })
        suivi().log.forEach { say("trace : ${it.what}") }; items.value.forEach { say("fiche : ${it.id} ${it.status} ${File(it.path).name}") }
        } finally {
            auto.essaiDroit = null; p.edit().remove("films_retry").commit(); items.value.forEach { Record666.delete(context, it.id) }; kotlinx.coroutines.delay(4_000); ancien.delete(); douteux.delete()
        }
    }
}
