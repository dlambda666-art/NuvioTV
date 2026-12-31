package com.nuvio.tv.core.tools

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 31/12 (lot 1, protection des données) : les règles des sauvegardes, sans rien d'Android (donc testables
 * avec de vrais fichiers).
 *  - une copie est écrite sous un NOUVEAU nom, relue et comparée ; seulement après, on fait le ménage ;
 *  - une installation neuve n'écrase jamais les bonnes copies d'avant ;
 *  - une copie abîmée n'est jamais proposée ni restaurée.
 */
object Coffre666 {
    const val DAY_MS = 24L * 3600 * 1000
    /** Les 24 premières heures d'une installation neuve : aucune sauvegarde automatique. */
    const val NEW_WAIT_MS = DAY_MS
    /** Les 7 premiers jours, ses copies sont marquées « installation neuve ». */
    const val NEW_MARK_MS = 7 * DAY_MS
    const val RETRY_ALL_MS = 3600_000L
    const val RETRY_DISK_MS = 6 * 3600_000L
    const val ALERT_MS = 3 * DAY_MS
    /** 1er janvier 2025 : en dessous, l'heure de la Shield n'est pas encore réglée (démarrage sans réseau). */
    const val CLOCK_OK_MS = 1_735_689_600_000L

    /** Dernier fichier du zip : prouve qu'il est complet. Les anciennes versions de Frank l'ignorent. */
    const val MANIFEST = "_frank666.json"
    /** Installation d'avant cette version (et copies sans fiche). */
    const val OLD_LINE = "ancienne"

    // ---------- La fiche d'une sauvegarde ----------

    /** @property line une installation de Frank (change après une réinitialisation, revient après une restauration). */
    data class Meta(
        val at: Long, val device: String, val app: String, val files: Int, val bytes: Long,
        val fresh: Boolean, val line: String, val skipped: Int = 0
    )

    data class Source(val tag: String, val dir: File, val accept: (File) -> Boolean = { true })

    data class Built(val data: ByteArray, val meta: Meta, val skipped: List<String>)

    const val MAX_FILE = 8L * 1024 * 1024

    /** Fabrique le zip. Un fichier illisible ou trop gros est noté et sauté : il n'annule plus tout le reste. */
    fun build(
        sources: List<Source>, at: Long, device: String, app: String, fresh: Boolean, line: String,
        extra: Map<String, ByteArray> = emptyMap()
    ): Built {
        val out = ByteArrayOutputStream()
        val skipped = mutableListOf<String>()
        var files = 0
        var bytes = 0L
        var meta: Meta? = null
        ZipOutputStream(out).use { zip ->
            fun put(name: String, data: ByteArray) {
                zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry()
                files++; bytes += data.size
            }
            sources.forEach { s ->
                if (!s.dir.isDirectory) return@forEach
                // « x.xml.bak » seul = « x.xml » est en train d'être réécrit : il compte quand même
                val list = s.dir.walkTopDown().filter { it.isFile }.map { File(it.path.removeSuffix(".bak")) }.distinct().sortedBy { it.path }.toList()
                list.forEach files@{ f ->
                    if (f.name.endsWith(".tmp") || f.name.endsWith(RESTORE_TMP) || !s.accept(f)) return@files
                    val name = s.tag + "/" + f.relativeTo(s.dir).invariantSeparatorsPath
                    if (f.length() > MAX_FILE) { skipped += name; return@files }
                    val data = readStable(f)
                    if (data == null) { if (f.exists()) skipped += name; return@files }
                    put(name, data)
                }
            }
            extra.forEach { (name, data) -> put(name, data) }
            meta = Meta(at, device, app, files, bytes, fresh, line, skipped.size)
            zip.putNextEntry(ZipEntry(MANIFEST)); zip.write(toJson(meta!!).toString().toByteArray()); zip.closeEntry()
        }
        return Built(out.toByteArray(), meta!!, skipped)
    }

    /**
     * Réglages Android : pendant qu'un « x.xml » est réécrit, la version complète est dans « x.xml.bak ».
     * On prend alors celle-là (sinon la sauvegarde contiendrait un fichier à moitié écrit).
     */
    private fun readStable(f: File): ByteArray? {
        repeat(2) {
            val bak = File(f.path + ".bak")
            if (bak.isFile) runCatching { bak.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
            runCatching { f.readBytes() }.getOrNull()?.let { return it }
        }
        return null
    }

    fun toJson(m: Meta): JSONObject = JSONObject().put("v", 1).put("at", m.at).put("device", m.device).put("app", m.app)
        .put("files", m.files).put("bytes", m.bytes).put("fresh", m.fresh).put("line", m.line).put("skipped", m.skipped)

    fun metaFromJson(o: JSONObject): Meta = Meta(
        o.getLong("at"), o.optString("device"), o.optString("app"), o.getInt("files"), o.optLong("bytes"),
        o.optBoolean("fresh"), o.optString("line").ifBlank { OLD_LINE }, o.optInt("skipped")
    )

    private val TAGS = setOf("datastore", "shared_prefs", "nobackup")

    /** Lit TOUT le zip (sommes de contrôle comprises). Null s'il est coupé, abîmé ou pas de Frank. */
    fun open(data: ByteArray, fileTime: Long): Pair<Meta, Map<String, ByteArray>>? = runCatching {
        // un zip complet finit par cette marque ; coupé en route, elle manque
        val e = data.size - 22
        if (e < 0 || data[e] != 0x50.toByte() || data[e + 1] != 0x4b.toByte() || data[e + 2] != 5.toByte() || data[e + 3] != 6.toByte()) return null
        val entries = LinkedHashMap<String, ByteArray>()
        var meta: Meta? = null
        ZipInputStream(ByteArrayInputStream(data)).use { zip ->
            while (true) {
                val z = zip.nextEntry ?: break
                if (z.isDirectory) continue
                val b = zip.readBytes()
                if (z.name == MANIFEST) meta = metaFromJson(JSONObject(String(b))) else entries[z.name] = b
            }
        }
        if (entries.keys.none { it.substringBefore('/') in TAGS && '/' in it }) return null
        val m = meta ?: Meta(fileTime, "", "", entries.size, entries.values.sumOf { it.size.toLong() }, false, OLD_LINE)
        if (m.files != entries.size) return null
        m to entries
    }.getOrNull()

    fun inspect(data: ByteArray, fileTime: Long): Meta? = open(data, fileTime)?.first

    fun sha(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    // ---------- Un emplacement (disque, Téléchargements, dossier de l'appli, autre Shield) ----------

    data class Slot(val name: String, val time: Long, val size: Long)
    data class Copy(val slot: Slot, val meta: Meta) { val name: String get() = slot.name }

    interface Shelf {
        val label: String
        fun list(): List<Slot>
        fun read(name: String): ByteArray?
        /** Écrit un NOUVEAU fichier (jamais par-dessus un autre). */
        fun write(name: String, data: ByteArray): Boolean
        fun delete(name: String)
        fun copies(): List<Copy> = list().mapNotNull { s -> read(s.name)?.let { inspect(it, s.time) }?.let { Copy(s, it) } }
    }

    private const val STAMP = "yyyyMMdd-HHmmss"
    fun stamped(base: String, at: Long): String = base + "-" + SimpleDateFormat(STAMP, Locale.ROOT).format(Date(at)) + ".zip"
    /** Seulement les noms exacts des sauvegardes de Frank : ancien nom, nom daté, « (1) » ajouté par Android. */
    fun isMine(base: String, name: String): Boolean =
        Regex(Regex.escape(base) + """(-\d{8}-\d{6})?( \(\d+\))?\.zip""").matches(name)

    class FolderShelf(override val label: String, private val dir: File, private val base: String) : Shelf {
        override fun list(): List<Slot> = dir.listFiles().orEmpty().filter { it.isFile && isMine(base, it.name) }
            .map { Slot(it.name, it.lastModified(), it.length()) }
        override fun read(name: String): ByteArray? =
            if (!isMine(base, name)) null else runCatching { File(dir, name).readBytes() }.getOrNull()
        override fun write(name: String, data: ByteArray): Boolean {
            val f = File(dir, name)
            if (!isMine(base, name) || f.exists()) return false
            val tmp = File(dir, "$name.tmp")
            return try {
                dir.mkdirs()
                FileOutputStream(tmp).use { it.write(data); it.fd.sync() }
                tmp.length() == data.size.toLong() && tmp.renameTo(f)
            } catch (e: Exception) { false } finally { if (tmp.exists()) tmp.delete() }
        }
        override fun delete(name: String) { if (isMine(base, name)) runCatching { File(dir, name).delete() } }
    }

    sealed class Outcome {
        data class Ok(val name: String) : Outcome()
        data class Failed(val why: String) : Outcome()
    }

    /**
     * Range une copie : écrite sous un nouveau nom, relue, comparée. Le ménage ne vient qu'APRÈS :
     * si l'écriture ou la relecture rate, aucune ancienne copie n'est touchée.
     */
    fun store(shelf: Shelf, base: String, data: ByteArray, limit: Int, now: Long): Outcome {
        val meta = inspect(data, now) ?: return Outcome.Failed("sauvegarde illisible")
        val sha = sha(data)
        val taken = runCatching { shelf.list().map { it.name }.toSet() }.getOrDefault(emptySet())
        var at = now
        while (stamped(base, at) in taken) at += 1000
        val name = stamped(base, at)
        val written = runCatching { shelf.write(name, data) }.getOrDefault(false)
        val back = if (written) runCatching { shelf.read(name) }.getOrNull() else null
        if (back == null || sha(back) != sha) {
            if (written) runCatching { shelf.delete(name) }
            return Outcome.Failed(if (!written) "écriture impossible" else "copie relue différente")
        }
        runCatching {
            val copies = shelf.copies()
            // la nouvelle doit être vue dans la liste avant de retirer quoi que ce soit
            if (copies.any { it.name == name }) toDelete(copies, name, meta.line, limit, now).forEach { shelf.delete(it.name) }
        }
        return Outcome.Ok(name)
    }

    // ---------- Règles pures ----------

    private fun time(c: Copy, now: Long): Long = if (c.meta.at > now + DAY_MS) 0L else c.meta.at

    /** Beaucoup plus petite que les autres : réglages sans doute perdus. */
    private fun small(c: Copy, all: List<Copy>): Boolean =
        c.meta.files * 2 < all.maxOf { it.meta.files } || c.meta.bytes * 5 < all.maxOf { it.meta.bytes }

    /** La copie à proposer : complète, pas celle d'une installation neuve s'il y en a une autre, la plus récente. */
    fun best(copies: List<Copy>, now: Long): Copy? {
        val old = copies.filter { !it.meta.fresh }.ifEmpty { copies }
        val full = old.filter { !small(it, old) }.ifEmpty { old }
        return full.maxByOrNull { time(it, now) }
    }

    /**
     * Ce qu'on peut retirer. Toujours gardées : celle qu'on vient d'écrire, la meilleure des autres, et la
     * dernière d'une installation précédente (sinon 7 jours après une réinitialisation, tout serait perdu).
     * Le reste : une par jour d'abord, les plus récentes. Les copies illisibles ne sont pas dans la liste : on n'y touche pas.
     */
    fun toDelete(copies: List<Copy>, just: String, line: String, limit: Int, now: Long): List<Copy> {
        if (copies.size <= limit) return emptyList()
        val recent = copies.sortedByDescending { time(it, now) }
        val keep = LinkedHashSet<String>()
        keep += just
        val others = copies.filter { it.name != just }
        val newest = copies.first { it.name == just }
        // la nouvelle est maigre ou neuve : la meilleure d'avant reste
        best(copies, now)?.let { b -> if (b.name != newest.name) keep += b.name }
        best(others.filter { it.meta.line != line && !it.meta.fresh }, now)?.let { keep += it.name }
        val perDay = recent.distinctBy { day(it.meta.at) }
        (perDay + recent).forEach { if (keep.size < limit) keep += it.name }
        return copies.filter { it.name !in keep }
    }

    private fun day(at: Long): Int = Calendar.getInstance().run { timeInMillis = at; get(Calendar.YEAR) * 1000 + get(Calendar.DAY_OF_YEAR) }

    enum class Due { NO, ALL, DISK_ONLY }

    /** Faut-il sauvegarder maintenant ? [born] = première ouverture d'une installation neuve (0 = installation déjà en route). */
    fun due(now: Long, last: Long, born: Long, lastTry: Long, diskFailed: Boolean): Due {
        if (now < CLOCK_OK_MS) return Due.NO
        val sinceTry = if (lastTry > now) Long.MAX_VALUE else now - lastTry
        if (last == 0L) return if (born in 1..(now - NEW_WAIT_MS) && sinceTry >= RETRY_ALL_MS) Due.ALL else Due.NO
        if (last > now + DAY_MS || now - last >= DAY_MS) return if (sinceTry >= RETRY_ALL_MS) Due.ALL else Due.NO
        return if (diskFailed && sinceTry >= RETRY_DISK_MS) Due.DISK_ONLY else Due.NO
    }

    fun isFresh(now: Long, born: Long): Boolean = born > 0 && now - born < NEW_MARK_MS

    /** La cloche, une fois : 3 jours sans copie vérifiée sur le disque ([since] = dernière réussie, ou premier essai). */
    fun alertDue(now: Long, since: Long, alerted: Boolean): Boolean = since > 0 && !alerted && now - since > ALERT_MS

    /** La même adresse, écrite de deux façons (« ::ffff:192.168.1.5 » et « 192.168.1.5 »). */
    fun sameHost(a: String?, b: String?): Boolean {
        fun n(s: String?) = s.orEmpty().trim().lowercase().substringBefore('%').removePrefix("::ffff:")
        return n(a).isNotEmpty() && n(a) == n(b)
    }

    // ---------- Restaurer ----------

    private const val RESTORE_TMP = ".r666"

    /**
     * Remet les fichiers. Tout est d'abord écrit à côté ; seulement si TOUT est écrit, on remplace.
     * Si un remplacement rate, ce qui a déjà été remplacé revient comme avant. Vrai si tout est en place.
     */
    fun restoreFiles(files: Map<File, ByteArray>): Boolean {
        if (files.isEmpty()) return false
        fun tmp(f: File) = File(f.path + RESTORE_TMP)
        val before = LinkedHashMap<File, ByteArray?>()
        try {
            files.forEach { (f, b) ->
                f.parentFile?.mkdirs()
                FileOutputStream(tmp(f)).use { it.write(b); it.fd.sync() }
                if (tmp(f).length() != b.size.toLong()) throw java.io.IOException("écriture incomplète")
            }
            files.keys.forEach { f ->
                val old = if (f.isFile) f.readBytes() else null
                val bak = File(f.path + ".bak")
                if (!tmp(f).renameTo(f)) throw java.io.IOException("remplacement refusé")
                before[f] = old
                // sinon Android reprendrait cette ancienne version au redémarrage
                if (bak.exists()) bak.delete()
            }
            return true
        } catch (e: Exception) {
            before.forEach { (f, b) -> runCatching { if (b == null) f.delete() else f.writeBytes(b) } }
            return false
        } finally {
            files.keys.forEach { f -> tmp(f).let { if (it.exists()) it.delete() } }
        }
    }

    /** Où va chaque fichier du zip (les chemins qui sortent des dossiers prévus sont ignorés). */
    fun targets(entries: Map<String, ByteArray>, roots: Map<String, File>): Map<File, ByteArray> {
        val out = LinkedHashMap<File, ByteArray>()
        entries.forEach { (name, b) ->
            val root = roots[name.substringBefore('/')] ?: return@forEach
            val rel = name.substringAfter('/', "")
            if (rel.isBlank() || rel.split('/', '\\').any { it == ".." || it.isBlank() }) return@forEach
            out[File(root, rel)] = b
        }
        return out
    }

    fun asStream(b: ByteArray): InputStream = ByteArrayInputStream(b)
}
