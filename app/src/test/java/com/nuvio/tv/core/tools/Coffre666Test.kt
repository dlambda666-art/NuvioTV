package com.nuvio.tv.core.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 31/12 (lot 1, problèmes 1 et 9) : pannes et restaurations des sauvegardes, avec de vrais fichiers. */
class Coffre666Test {
    private val day = Coffre666.DAY_MS
    private val t0 = 1_798_700_000_000L // fin décembre 2026
    private val base = "frank-mdarcy"

    private fun temp() = kotlin.io.path.createTempDirectory("coffre666").toFile()

    /** Une fausse Shield : ses réglages dans [dir]. */
    private fun fill(dir: File, files: Int, mark: String) {
        repeat(files) { i -> File(dir, "shared_prefs/r$i.xml").apply { parentFile!!.mkdirs() }.writeText("$mark $i " + "x".repeat(200)) }
    }

    private fun zip(files: Int, at: Long, line: String = "aaaa", fresh: Boolean = false, mark: String = "bon"): ByteArray {
        val d = temp()
        fill(d, files, mark)
        return Coffre666.build(listOf(Coffre666.Source("shared_prefs", File(d, "shared_prefs"))), at, "mdarcy", "2.0", fresh, line).data
            .also { d.deleteRecursively() }
    }

    /** Une sauvegarde faite par la 2.0.183 ou avant : pas de fiche. */
    private fun oldZip(files: Int): ByteArray = ByteArrayOutputStream().also { o ->
        ZipOutputStream(o).use { z -> repeat(files) { z.putNextEntry(ZipEntry("shared_prefs/r$it.xml")); z.write("ancien $it".toByteArray()); z.closeEntry() } }
    }.toByteArray()

    private fun shelf(dir: File) = Coffre666.FolderShelf("essai", dir, base)
    private fun ok(o: Coffre666.Outcome) = o is Coffre666.Outcome.Ok

    // ---------- Installation neuve ----------

    @Test fun `installation neuve - rien pendant 24 h, puis chaque jour`() {
        assertEquals(Coffre666.Due.NO, Coffre666.due(t0, 0, t0, 0, false))
        assertEquals(Coffre666.Due.NO, Coffre666.due(t0 + day - 1, 0, t0, 0, false))
        assertEquals(Coffre666.Due.ALL, Coffre666.due(t0 + day, 0, t0, 0, false))
        // installation neuve pas encore datée (horloge de la Shield pas réglée) : rien
        assertEquals(Coffre666.Due.NO, Coffre666.due(t0, 0, 0, 0, false))
        assertEquals(Coffre666.Due.NO, Coffre666.due(1_000_000L, 0, 1, 0, false))
    }

    @Test fun `Shield deja reglee - chaque jour comme avant, disque rate reessaye apres 6 h`() {
        assertEquals(Coffre666.Due.ALL, Coffre666.due(t0, t0 - day, 0, 0, false))
        assertEquals(Coffre666.Due.NO, Coffre666.due(t0, t0 - day + 1, 0, 0, false))
        assertEquals(Coffre666.Due.NO, Coffre666.due(t0, t0 - 5 * 3600_000L, 0, t0 - 5 * 3600_000L, true))
        assertEquals(Coffre666.Due.DISK_ONLY, Coffre666.due(t0, t0 - 7 * 3600_000L, 0, t0 - 7 * 3600_000L, true))
        // tout a raté il y a 10 min : on n'insiste pas à chaque passage
        assertEquals(Coffre666.Due.NO, Coffre666.due(t0, t0 - 3 * day, 0, t0 - 600_000L, true))
        // date dans le futur (horloge déréglée) : on ne reste pas bloqué
        assertEquals(Coffre666.Due.ALL, Coffre666.due(t0, t0 + 300 * day, 0, 0, false))
    }

    @Test fun `copie vide recente et bonne copie ancienne - la bonne est choisie`() {
        val d = temp()
        assertTrue(ok(Coffre666.store(shelf(d), base, zip(40, t0 - 20 * day), 7, t0 - 20 * day)))
        assertTrue(ok(Coffre666.store(shelf(d), base, zip(40, t0, line = "neuf", fresh = true, mark = "vide"), 7, t0)))
        val best = Coffre666.best(shelf(d).copies(), t0)!!
        assertEquals(t0 - 20 * day, best.meta.at)
        // même sans la marque « neuve » (copie faite par la 2.0.183), une copie presque vide n'est pas choisie
        File(d, "$base.zip").writeBytes(oldZip(3)); File(d, "$base.zip").setLastModified(t0 + day)
        assertEquals(t0 - 20 * day, Coffre666.best(shelf(d).copies(), t0 + day)!!.meta.at)
        d.deleteRecursively()
    }

    @Test fun `installation neuve qui tourne 60 jours sans restaurer - la bonne copie d'avant est toujours la`() {
        val d = temp()
        repeat(7) { Coffre666.store(shelf(d), base, zip(40, t0 + it * day, line = "avant"), 7, t0 + it * day) }
        val good = t0 + 6 * day
        val start = good + day
        repeat(60) { val at = start + it * day
            assertTrue(ok(Coffre666.store(shelf(d), base, zip(38, at, line = "neuf", fresh = it < 7), 7, at))) }
        val c = shelf(d).copies()
        assertEquals(7, c.size)
        assertEquals(listOf(good), c.filter { it.meta.line == "avant" }.map { it.meta.at })
        d.deleteRecursively()
    }

    // ---------- Une bonne copie ne part jamais avant que la nouvelle soit vérifiée ----------

    /** Disque qui se comporte mal. */
    private class BadShelf(val real: Coffre666.Shelf, val mode: String) : Coffre666.Shelf by real {
        val deleted = mutableListOf<String>()
        var wrote = ""
        override fun write(name: String, data: ByteArray): Boolean { wrote = name; return when (mode) {
            "refuse" -> false
            "erreur" -> throw java.io.IOException("disque débranché")
            "coupe" -> real.write(name, data.copyOf(data.size / 2))
            "abime" -> real.write(name, data.copyOf().also { it[it.size / 3] = (it[it.size / 3] + 1).toByte() })
            else -> real.write(name, data)
        } }
        override fun read(name: String): ByteArray? = if (mode == "relecture" && name == wrote) null else real.read(name)
        override fun copies(): List<Coffre666.Copy> = real.copies()
        override fun delete(name: String) { deleted += name; real.delete(name) }
    }

    @Test fun `panne pendant l'ecriture ou la relecture - les 7 anciennes restent, intactes`() {
        listOf("refuse", "erreur", "coupe", "abime", "relecture").forEach { mode ->
            val d = temp()
            repeat(7) { Coffre666.store(shelf(d), base, zip(20, t0 + it * day), 7, t0 + it * day) }
            val before = d.listFiles()!!.associate { it.name to Coffre666.sha(it.readBytes()) }
            assertEquals(7, before.size)
            val bad = BadShelf(shelf(d), mode)
            assertTrue(mode, Coffre666.store(bad, base, zip(20, t0 + 8 * day), 7, t0 + 8 * day) is Coffre666.Outcome.Failed)
            assertEquals(mode, before, d.listFiles()!!.associate { it.name to Coffre666.sha(it.readBytes()) })
            assertTrue(mode, bad.deleted.all { it == bad.wrote })
            d.deleteRecursively()
        }
    }

    @Test fun `la nouvelle est entierement ecrite et relue avant le premier effacement`() {
        val d = temp()
        repeat(7) { Coffre666.store(shelf(d), base, zip(20, t0 + it * day), 7, t0 + it * day) }
        val data = zip(20, t0 + 9 * day)
        val log = mutableListOf<String>()
        val real = shelf(d)
        val spy = object : Coffre666.Shelf by real {
            override fun write(name: String, data: ByteArray) = real.write(name, data).also { log += "écrite" }
            override fun read(name: String) = real.read(name).also { if (it != null && it.contentEquals(data)) log += "relue" }
            override fun copies() = real.copies()
            override fun delete(name: String) {
                assertTrue(d.listFiles()!!.any { it.readBytes().contentEquals(data) })
                log += "ménage"; real.delete(name)
            }
        }
        assertTrue(ok(Coffre666.store(spy, base, data, 7, t0 + 9 * day)))
        assertEquals(listOf("écrite", "relue", "ménage"), log)
        d.deleteRecursively()
    }

    @Test fun `huitieme sauvegarde - la plus ancienne part, 7 restent, les autres fichiers ne bougent pas`() {
        val d = temp()
        File(d, "frank-sif.zip").writeText("autre Shield"); File(d, "photo.zip").writeText("à moi"); File(d, "$base-copie.zip").writeText("à moi")
        repeat(8) { assertTrue(ok(Coffre666.store(shelf(d), base, zip(20, t0 + it * day), 7, t0 + it * day))) }
        assertEquals((1..7).map { t0 + it * day }, shelf(d).copies().map { it.meta.at }.sorted())
        assertEquals(10, d.listFiles()!!.size)
        d.deleteRecursively()
    }

    @Test fun `plusieurs sauvegardes le meme jour ne chassent pas les autres jours`() {
        val d = temp()
        repeat(7) { Coffre666.store(shelf(d), base, zip(20, t0 + it * day), 7, t0 + it * day) }
        repeat(5) { Coffre666.store(shelf(d), base, zip(20, t0 + 6 * day + (it + 1) * 1000), 7, t0 + 6 * day + (it + 1) * 1000) }
        assertEquals(7, shelf(d).copies().map { (it.meta.at - t0) / day }.distinct().size)
        d.deleteRecursively()
    }

    @Test fun `reglages soudain presque vides - la derniere copie complete reste`() {
        val d = temp()
        Coffre666.store(shelf(d), base, zip(40, t0), 7, t0)
        (1..30).forEach { Coffre666.store(shelf(d), base, zip(4, t0 + it * day), 7, t0 + it * day) }
        assertTrue(shelf(d).copies().any { it.meta.at == t0 })
        assertEquals(t0, Coffre666.best(shelf(d).copies(), t0 + 30 * day)!!.meta.at)
        d.deleteRecursively()
    }

    @Test fun `horloge dereglee - celle qu'on vient d'ecrire n'est jamais retiree`() {
        val d = temp()
        repeat(7) { Coffre666.store(shelf(d), base, zip(20, t0 + it * day), 7, t0 + it * day) }
        val o = Coffre666.store(shelf(d), base, zip(20, 5_000L), 7, 5_000L) as Coffre666.Outcome.Ok
        assertTrue(File(d, o.name).isFile)
        d.deleteRecursively()
    }

    @Test fun `copie illisible sur le disque - ni proposee, ni effacee`() {
        val d = temp()
        val broken = File(d, "$base-20200101-000000.zip").apply { writeBytes(zip(20, t0).copyOf(300)) }
        repeat(9) { Coffre666.store(shelf(d), base, zip(20, t0 + it * day), 7, t0 + it * day) }
        assertTrue(broken.exists())
        assertEquals(7, shelf(d).copies().size)
        d.deleteRecursively()
    }

    // ---------- Contenu ----------

    @Test fun `fichier coupe n'importe ou, ou un octet change - refuse`() {
        val z = zip(5, t0)
        assertNotNull(Coffre666.inspect(z, 0))
        for (n in 0 until z.size step 7) assertNull("coupé à $n", Coffre666.inspect(z.copyOf(n), 0))
        assertNull(Coffre666.inspect("bonjour".toByteArray(), 0))
    }

    @Test fun `ancienne sauvegarde sans fiche - acceptee, datee par le fichier`() {
        val m = Coffre666.inspect(oldZip(12), 1234L)!!
        assertEquals(12, m.files); assertEquals(1234L, m.at); assertEquals(Coffre666.OLD_LINE, m.line); assertFalse(m.fresh)
    }

    @Test fun `reglage en cours d'ecriture - c'est la version complete qui est prise`() {
        val d = temp()
        File(d, "a.xml").writeText("à moit"); File(d, "a.xml.bak").writeText("complet")
        File(d, "b.xml.bak").writeText("seul") // Android vient de le mettre de côté, le neuf n'existe pas encore
        File(d, "c.xml.tmp").writeText("brouillon")
        val b = Coffre666.build(listOf(Coffre666.Source("shared_prefs", d)), t0, "x", "", false, "l")
        val e = Coffre666.open(b.data, 0)!!.second.mapValues { String(it.value) }
        assertEquals(mapOf("shared_prefs/a.xml" to "complet", "shared_prefs/b.xml" to "seul"), e)
        d.deleteRecursively()
    }

    @Test fun `fichier trop gros - signale, et le reste est sauvegarde`() {
        val d = temp()
        File(d, "gros.db").outputStream().use { o -> repeat(9) { o.write(ByteArray(1024 * 1024)) } }
        File(d, "petit.xml").writeText("ok")
        val b = Coffre666.build(listOf(Coffre666.Source("datastore", d)), t0, "x", "", false, "l")
        assertEquals(listOf("datastore/gros.db"), b.skipped); assertEquals(1, b.meta.files); assertEquals(1, b.meta.skipped)
        d.deleteRecursively()
    }

    // ---------- Restaurer ----------

    @Test fun `aller-retour - sauvegarder, tout effacer, restaurer, comparer`() {
        val d = temp()
        fill(d, 30, "à moi"); File(d, "shared_prefs/sous").mkdirs(); File(d, "shared_prefs/sous/x.pb").writeBytes(ByteArray(5000) { it.toByte() })
        fun state() = File(d, "shared_prefs").walkTopDown().filter { it.isFile }.associate { it.relativeTo(d).path to Coffre666.sha(it.readBytes()) }
        val before = state()
        val z = Coffre666.build(listOf(Coffre666.Source("shared_prefs", File(d, "shared_prefs"))), t0, "x", "", false, "l").data
        File(d, "shared_prefs").deleteRecursively()
        fill(d, 3, "neuf"); File(d, "shared_prefs/r1.xml.bak").writeText("neuf")
        val t = Coffre666.targets(Coffre666.open(z, 0)!!.second, mapOf("shared_prefs" to File(d, "shared_prefs")))
        assertTrue(Coffre666.restoreFiles(t))
        assertEquals(before, state())
        d.deleteRecursively()
    }

    @Test fun `restauration qui rate au milieu - tout revient comme avant`() {
        val d = temp()
        fill(d, 5, "actuel")
        File(d, "shared_prefs/r3.xml").delete(); File(d, "shared_prefs/r3.xml/x").mkdirs() // impossible à remplacer
        fun state() = d.walkTopDown().filter { it.isFile }.associate { it.relativeTo(d).path to it.readText() }
        val before = state()
        val z = zip(5, t0, mark = "sauvegarde")
        assertFalse(Coffre666.restoreFiles(Coffre666.targets(Coffre666.open(z, 0)!!.second, mapOf("shared_prefs" to File(d, "shared_prefs")))))
        assertEquals(before, state())
        d.deleteRecursively()
    }

    @Test fun `un zip piege ne sort pas des dossiers de Frank`() {
        val root = File("/x/shared_prefs")
        val t = Coffre666.targets(mapOf("shared_prefs/../../etc/a" to ByteArray(1), "autre/b" to ByteArray(1), "shared_prefs//c" to ByteArray(1), "shared_prefs/d..xml" to ByteArray(1)), mapOf("shared_prefs" to root))
        assertEquals(setOf(File(root, "d..xml")), t.keys)
    }

    // ---------- Divers ----------

    @Test fun `noms - seulement les sauvegardes de Frank`() {
        val b = "666tv-sauvegarde"
        listOf("$b.zip", "$b (1).zip", Coffre666.stamped(b, t0)).forEach { assertTrue(it, Coffre666.isMine(b, it)) }
        listOf("$b-perso.zip", "$b.zip.tmp", "x$b.zip", "frank-sif.zip", "../$b.zip").forEach { assertFalse(it, Coffre666.isMine(b, it)) }
        assertFalse(Coffre666.isMine("frank-sif", "frank-sif2-20261231-120000.zip"))
    }

    @Test fun `la cloche - une seule alerte apres 3 jours`() {
        assertFalse(Coffre666.alertDue(t0 + 3 * day, t0, false))
        assertTrue(Coffre666.alertDue(t0 + 3 * day + 1, t0, false))
        assertFalse(Coffre666.alertDue(t0 + 30 * day, t0, true))
        assertFalse(Coffre666.alertDue(t0, 0, false))
    }

    @Test fun `la meme adresse ecrite de deux facons`() {
        assertTrue(Coffre666.sameHost("192.168.1.20", "::ffff:192.168.1.20"))
        assertTrue(Coffre666.sameHost("192.168.1.20", "192.168.1.20"))
        assertFalse(Coffre666.sameHost("192.168.1.20", "192.168.1.21"))
        assertFalse(Coffre666.sameHost(null, null)); assertFalse(Coffre666.sameHost("", ""))
    }
}
