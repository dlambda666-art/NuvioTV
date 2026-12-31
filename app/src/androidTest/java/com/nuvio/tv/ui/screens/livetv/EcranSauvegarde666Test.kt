package com.nuvio.tv.ui.screens.livetv

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.MainActivity
import com.nuvio.tv.core.tools.Backup666
import com.nuvio.tv.core.tools.Coffre666
import com.nuvio.tv.core.tools.Record666
import com.nuvio.tv.core.tools.Sauvegarde666
import com.nuvio.tv.ui.screens.home.Morgue666
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 31/12 (lot 1) : le vrai écran Sauvegarde, dans la vraie appli, piloté comme à la télécommande.
 *
 * À lancer sur un simulateur Android TV avec un disque USB virtuel, JAMAIS sur une vraie Shield : les sauvegardes
 * de l'appli d'essai sont effacées et refaites. Les essais « restaure… » ferment l'appli (elle redémarre) : ils ne
 * tournent que demandés un par un (-e restaurer oui), suivis de « verifie… ».
 */
@RunWith(AndroidJUnit4::class)
class EcranSauvegarde666Test {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ui = inst.uiAutomation
    private val context: Context get() = inst.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private var activity: Activity? = null
    private val messages = java.util.Collections.synchronizedList(mutableListOf<String>())
    private val day = Coffre666.DAY_MS
    private val fr = SimpleDateFormat("EEEE d MMMM yyyy 'à' HH:mm", Locale.FRANCE)

    // ---------- outils ----------

    private fun shell(c: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(c)).bufferedReader().use { it.readText() }
    private fun key(k: String, wait: Long = 900) { shell("input keyevent $k"); Thread.sleep(wait) }
    private fun say(s: String) = android.util.Log.i("ECRAN666", s)

    /**
     * Chaque texte à l'écran, et s'il est sous le curseur. Le curseur est celui annoncé à Android ou, à défaut,
     * reconnu comme à l'œil : fond violet juste à gauche du texte.
     */
    private fun texts(look: Boolean = false): List<Pair<String, Boolean>> {
        val out = mutableListOf<Pair<String, Boolean>>()
        val shot = if (look) ui.takeScreenshot()?.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else null
        fun violet(n: AccessibilityNodeInfo): Boolean {
            shot ?: return false
            val r = android.graphics.Rect().also { n.getBoundsInScreen(it) }
            val x = r.left - 12; val y = r.centerY()
            if (r.isEmpty || x < shot.width * 0.33 || x >= shot.width || y !in 0 until shot.height) return false
            val c = shot.getPixel(x, y)
            return android.graphics.Color.red(c) > 85 && android.graphics.Color.blue(c) > 85 && android.graphics.Color.green(c) < 80
        }
        fun walk(n: AccessibilityNodeInfo?, f: Boolean) {
            n ?: return
            n.refresh() // l'état réel, pas celui gardé en mémoire (en retard quand la page défile)
            val focus = f || n.isFocused
            n.text?.toString()?.takeIf { it.isNotBlank() }?.let { out += it to (focus || violet(n)) }
            for (i in 0 until n.childCount) walk(n.getChild(i), focus)
        }
        ui.serviceInfo = ui.serviceInfo // vide la mémoire d'Android : sinon l'écran lu date d'avant le défilement
        walk(ui.rootInActiveWindow, false)
        return out
    }
    private fun all() = texts().joinToString(" | ") { it.first }
    private fun cursor() = texts(look = true).filter { it.second }.joinToString(" | ") { it.first }
    private fun waitFor(what: String, seconds: Int = 60, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000L
        while (System.currentTimeMillis() < end) { if (ok()) return; Thread.sleep(700) }
        photo("ko-${System.currentTimeMillis() % 100000}")
        throw AssertionError("attendu : $what · à l'écran : ${all()} · curseur : ${cursor()}")
    }
    private fun photo(name: String) = runCatching {
        ui.takeScreenshot()?.let { b -> File(context.getExternalFilesDir(null), "$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) } }
    }

    // ---------- fausses sauvegardes (vrais fichiers) ----------

    private val base get() = Sauvegarde666.baseName(Build.DEVICE)!!
    private val disk get() = File(Record666.place(context)!!.dir, "Sauvegardes")
    private val marker get() = File(context.filesDir.parentFile, "shared_prefs/essai_marque.xml")
    private fun mark(v: String) { marker.parentFile!!.mkdirs(); marker.writeText("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><string name=\"v\">$v</string></map>") }
    private fun marked() = Regex(">([^<>]+)</string>").find(marker.takeIf { it.isFile }?.readText().orEmpty())?.groupValues?.get(1)

    private fun copy(at: Long, name: String, files: Int = 40, fresh: Boolean = false): Coffre666.Built {
        val d = File(context.cacheDir, "essai").apply { deleteRecursively(); mkdirs() }
        File(d, "essai_marque.xml").writeText("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><string name=\"v\">$name</string></map>")
        repeat(files) { File(d, "essai_$it.xml").writeText("<map><string name=\"r\">réglage $it de $name</string></map>") }
        return Coffre666.build(listOf(Coffre666.Source("shared_prefs", d)), at, Build.DEVICE, "essai", fresh, if (fresh) "neuve001" else Coffre666.OLD_LINE)
    }
    private fun put(at: Long, name: String, files: Int = 40, fresh: Boolean = false) {
        val f = File(disk.apply { mkdirs() }, Coffre666.stamped(base, at)); f.writeBytes(copy(at, name, files, fresh).data)
    }
    private fun wipe() {
        disk.deleteRecursively()
        context.getExternalFilesDir(null)?.listFiles()?.filter { it.name.endsWith(".zip") }?.forEach { it.delete() }
        context.contentResolver.query(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, arrayOf("_id"), "_display_name LIKE '${Backup666.BASE}%'", null, null)?.use { c ->
            while (c.moveToNext()) context.contentResolver.delete(android.content.ContentUris.withAppendedId(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0)), null, null)
        }
    }
    private val now = System.currentTimeMillis() / 60_000 * 60_000
    private val d1 = now - day; private val d2 = now - 2 * day; private val d3 = now - 3 * day; private val d4 = now - 4 * day; private val neuve = now - 2 * 3600_000L

    /** 3 bonnes versions, une plus récente faite par une installation neuve, et une abîmée. */
    private fun five() {
        wipe()
        put(d1, "version 1"); put(d2, "version 2"); put(d3, "version 3"); put(neuve, "vide", files = 2, fresh = true)
        File(disk, Coffre666.stamped(base, d4)).writeBytes(copy(d4, "abîmée").data.let { it.copyOf(it.size / 2) })
        mark("actuel")
    }
    private fun prints() = disk.listFiles().orEmpty().filter { it.isFile }.associate { it.name to Coffre666.sha(it.readBytes()) }.toSortedMap()
    private val before get() = File(context.filesDir, "essai_avant.txt")

    // ---------- l'écran ----------

    /** Ouvre Frank, passe l'accueil, puis va au livre et au chapitre Sauvegarde. */
    private fun open() {
        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
        ui.setOnAccessibilityEventListener { e -> if (e.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) e.text.forEach { messages += it.toString() } }
        activity = inst.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val end = System.currentTimeMillis() + 150_000
        while (System.currentTimeMillis() < end && "NECRONOMICON" !in all()) {
            val c = cursor(); val a = all()
            when {
                "Nuvio experience" in a || "without account" in c || listOf("Continue", "Next", "Skip", "Get started", "Done").any { it == c } -> key("DPAD_CENTER", 5000)
                "without account" in a -> key(if (c.isEmpty() || "Terms" in c) "DPAD_DOWN" else "DPAD_RIGHT")
                else -> { inst.runOnMainSync { Morgue666.shortcut = "tools_666" }; Thread.sleep(4000) }
            }
        }
        waitFor("le livre ouvert", 5) { "NECRONOMICON" in all() }
        waitFor("le curseur sur le sommaire", 20) { cursor().isNotEmpty() }
        repeat(20) { if (!cursor().endsWith("Sauvegarde")) key("DPAD_DOWN") }
        assertTrue("chapitre Sauvegarde sous le curseur : ${cursor()}", cursor().endsWith("Sauvegarde"))
        waitFor("le chapitre Sauvegarde", 20) { "Sauvegarder maintenant" in all() }
        Thread.sleep(8000) // lecture du disque
        key("DPAD_RIGHT", 1500)
    }

    /** Descend la page, ligne par ligne. */
    private fun rows(): List<String> {
        val out = mutableListOf<String>()
        repeat(30) { val c = cursor(); if (c.isNotEmpty() && c !in out) out += c; if ("Choisir un fichier" in c) return out; key("DPAD_DOWN") }
        return out
    }
    private fun goTo(part: String) {
        repeat(25) { if (part in cursor()) return; key("DPAD_UP", 500) }
        repeat(30) { if (part in cursor()) return; key("DPAD_DOWN", 700) }
        photo("ko-${System.currentTimeMillis() % 100000}")
        throw AssertionError("ligne « $part » introuvable · curseur : ${cursor()} · écran : ${all()}")
    }
    private fun versions(r: List<String>) = r.filter { " fichiers" in it && "Sauvegarder" !in it }

    @Before fun ready() {
        // garde-fou : cet essai efface les sauvegardes, donc jamais ailleurs que sur un simulateur
        assumeTrue("simulateur seulement", Build.HARDWARE in setOf("ranchu", "goldfish") && context.packageName == "com.nuviodebug.com")
        assumeTrue("disque USB virtuel nécessaire", Record666.place(context)?.usb == true)
        // une Shield déjà en route : pas de fenêtre « installation neuve », pas de sauvegarde automatique pendant l'essai
        context.getSharedPreferences("666tv_outils", Context.MODE_PRIVATE).edit().putString("bk_line", Coffre666.OLD_LINE).putLong("last_backup", System.currentTimeMillis()).commit()
    }
    @After fun close() { runCatching { inst.runOnMainSync { activity?.finish() } }; Thread.sleep(1500) }

    // ---------- essais ----------

    @Test fun a_l_ecran_s_ouvre_et_montre_les_bonnes_sauvegardes() {
        five(); open(); say("première ligne choisie en entrant : ${cursor()}")
        goTo("Sauvegarder maintenant"); photo("ecran-1-haut") // le haut de la page
        assertTrue(all(), "Disque de la Shield du bas" in all() && "Téléchargements" in all() && "Dossier de l'appli" in all())
        val r = rows(); r.forEach { say("ligne : $it") }; photo("ecran-2-versions")
        val v = versions(r)
        assertEquals("4 versions lisibles, l'abîmée n'est pas proposée : $v", 4, v.size)
        listOf(neuve, d1, d2, d3).forEachIndexed { i, at -> assertTrue("ligne $i : ${v[i]}", fr.format(Date(at)) in v[i]) }
        assertTrue(v[0], "installation neuve" in v[0]); assertTrue(v.drop(1).none { "installation neuve" in it })
        assertTrue(v.drop(1).all { "41 fichiers" in it && "Disque de la Shield du bas" in it })
        assertTrue(r.any { "Sauvegarder maintenant" in it } && r.any { "Restaurer la dernière" in it })
    }

    @Test fun b_choisir_une_version_demande_une_confirmation() {
        five(); val p = prints(); open()
        goTo(fr.format(Date(d2))); key("DPAD_CENTER", 1500)
        assertTrue(cursor(), "Encore OK pour restaurer · " + fr.format(Date(d2)) in cursor()); photo("ecran-3-confirmer")
        assertEquals(1, Regex("Encore OK").findAll(all()).count())
        // changer d'avis : une autre ligne, la première n'est plus armée
        goTo(fr.format(Date(d3))); key("DPAD_CENTER", 1500)
        assertTrue(cursor(), "Encore OK pour restaurer · " + fr.format(Date(d3)) in cursor()); assertEquals(1, Regex("Encore OK").findAll(all()).count())
        key("BACK", 2000)
        assertEquals("actuel", marked()); assertEquals(p, prints())
    }

    @Test fun c_sauvegarder_maintenant_ajoute_une_version_verifiee_et_garde_les_autres() {
        five(); val p = prints(); open()
        goTo("Sauvegarder maintenant"); key("DPAD_CENTER", 1000)
        waitFor("3 copies vérifiées", 40) { Regex("copie vérifiée").findAll(all()).count() == 3 }; photo("ecran-4-verifiee")
        assertTrue("les anciennes sont intactes", prints().entries.containsAll(p.entries)); assertEquals(p.size + 1, prints().size)
        Thread.sleep(8000)
        val v = versions(rows()); say("après : $v"); assertEquals(5, v.size)
        assertTrue(v[0], listOf("Disque de la Shield du bas", "Téléchargements", "Dossier de l'appli").all { it in v[0] })
        say("messages : $messages")
    }

    @Test fun d_version_devenue_illisible_rien_n_est_change() {
        five(); open()
        goTo(fr.format(Date(d2))); key("DPAD_CENTER", 1500); assertTrue("Encore OK" in cursor())
        File(disk, Coffre666.stamped(base, d2)).writeBytes("abîmé entre-temps".toByteArray()); val p = prints()
        val pid = android.os.Process.myPid(); key("DPAD_CENTER", 6000); photo("ecran-5-illisible"); say("messages : $messages")
        assertEquals("actuel", marked()); assertEquals(p, prints()); assertEquals(pid, android.os.Process.myPid())
        assertTrue("Frank reste ouvert sur l'écran", "Sauvegarde" in all()); assertFalse("plus armée", "Encore OK" in all())
        assertTrue("message clair : $messages", messages.any { "plus lisible" in it })
    }

    @Test fun e_aucune_sauvegarde() {
        wipe(); mark("actuel"); open()
        waitFor("« Aucune trouvée »", 30) { "Aucune trouvée" in all() }; photo("ecran-6-aucune")
        assertEquals(0, versions(rows()).size)
        goTo("Restaurer la dernière"); key("DPAD_CENTER", 6000); say("messages : $messages")
        assertEquals("actuel", marked()); assertTrue(messages.toString(), messages.any { "Aucune sauvegarde trouvée" in it }); assertTrue("Sauvegarde" in all())
    }

    @Test fun f_seulement_des_sauvegardes_abimees() {
        wipe(); disk.mkdirs(); mark("actuel")
        listOf(d1, d2).forEach { File(disk, Coffre666.stamped(base, it)).writeBytes(copy(it, "x").data.copyOf(700)) }; File(disk, "$base.zip").writeText("")
        val p = prints(); open()
        waitFor("« Aucune trouvée »", 30) { "Aucune trouvée" in all() }
        goTo("Restaurer la dernière"); key("DPAD_CENTER", 6000)
        assertEquals("actuel", marked()); assertEquals("les fichiers abîmés ne sont pas effacés", p, prints()); assertTrue(messages.toString(), messages.any { "Aucune sauvegarde trouvée" in it })
    }

    // ---------- vraies restaurations (l'appli se ferme et redémarre) ----------

    private fun alone() = assumeTrue("à demander un par un", args.getString("restaurer") == "oui")
    private fun remember(expected: String) = before.writeText(expected + "\n" + prints().entries.joinToString("\n") { "${it.key}=${it.value}" })

    @Test fun restaure_la_version_choisie() {
        alone(); five(); open(); goTo(fr.format(Date(d2))); key("DPAD_CENTER", 1500); assertTrue("Encore OK" in cursor())
        remember("version 2"); key("DPAD_CENTER", 20_000); throw AssertionError("Frank aurait dû redémarrer")
    }

    @Test fun restaure_la_derniere() {
        alone(); five(); open(); goTo("Restaurer la dernière"); remember("version 1") // ni l'installation neuve plus récente, ni l'abîmée
        key("DPAD_CENTER", 20_000); throw AssertionError("Frank aurait dû redémarrer")
    }

    /** La copie du disque s'abîme après l'affichage : la même version est prise dans Téléchargements. */
    @Test fun restaure_depuis_un_autre_emplacement() {
        alone(); wipe(); mark("aujourd'hui"); repeat(40) { File(marker.parentFile, "essai_$it.xml").writeText("<map/>") }
        assertEquals(3, Backup666.backup(context).okCount); mark("actuel"); open()
        goTo(" fichiers"); key("DPAD_CENTER", 1500); assertTrue("Encore OK" in cursor())
        disk.listFiles()!!.single().writeText("abîmé"); remember("aujourd'hui"); key("DPAD_CENTER", 20_000); throw AssertionError("Frank aurait dû redémarrer")
    }

    @Test fun verifie_apres_restauration() {
        alone(); assertNotNull(before.takeIf { it.isFile }); val l = before.readLines()
        assertEquals("réglages restaurés", l[0], marked())
        assertEquals("aucune copie touchée par la restauration", l.drop(1).sorted(), prints().entries.map { "${it.key}=${it.value}" }.sorted())
        // la sauvegarde suivante s'ajoute, sans retirer les anciennes
        val p = prints(); assertTrue(Backup666.backup(context).okCount >= 1); assertTrue(prints().keys.containsAll(p.keys)); before.delete()
    }
}
