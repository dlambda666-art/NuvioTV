package com.nuvio.tv.core.tools

import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream

/**
 * 31/12 (lot 1, problème 8) : la liste des enregistrements, écrite sans jamais pouvoir se retrouver vide.
 *  - on écrit à côté, on force l'enregistrement, puis on remplace d'un seul coup ; la version d'avant est gardée ;
 *  - un fichier illisible est mis de côté, jamais écrasé ;
 *  - une copie sans aucun lien reste à côté des films, et sert à les retrouver.
 * Rien d'Android ici : testable avec de vrais fichiers.
 */
object Registre666 {
    private const val PREV = ".avant"
    private const val TMP = ".tmp"
    private const val ASIDE = ".illisible-"

    enum class Origin { MAIN, PREVIOUS, NONE }
    data class Read(val text: String?, val origin: Origin, val aside: File?)

    fun valid(text: String): Boolean = runCatching { JSONArray(text) }.isSuccess

    private fun put(f: File, text: String) {
        val tmp = File(f.path + TMP)
        try {
            FileOutputStream(tmp).use { it.write(text.toByteArray()); it.fd.sync() }
            if (!tmp.renameTo(f)) throw java.io.IOException("remplacement refusé")
        } finally { if (tmp.exists()) tmp.delete() }
    }

    /** Écrit la liste. En cas d'échec (exception), le fichier d'avant est toujours là, entier. */
    fun write(f: File, text: String, valid: (String) -> Boolean = ::valid) {
        f.parentFile?.mkdirs()
        val old = if (f.isFile) runCatching { f.readText() }.getOrNull() else null
        if (old == text) return
        if (old != null) { if (valid(old)) put(File(f.path + PREV), old) else setAside(f) }
        put(f, text)
    }

    /** Lit la liste, sinon la version d'avant. Un fichier illisible est mis de côté. */
    fun read(f: File, valid: (String) -> Boolean = ::valid): Read {
        val main = if (f.isFile) runCatching { f.readText() }.getOrNull() else null
        if (main != null && valid(main)) return Read(main, Origin.MAIN, null)
        val aside = if (f.exists()) setAside(f) else null
        val prev = File(f.path + PREV).takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }
        return if (prev != null && valid(prev)) Read(prev, Origin.PREVIOUS, aside) else Read(null, Origin.NONE, aside)
    }

    /** Garde une copie d'un fichier dont des lignes n'ont pas pu être lues (3 au plus). */
    fun setAside(f: File, copy: Boolean = false): File? = runCatching {
        val to = File(f.path + ASIDE + System.currentTimeMillis())
        if (copy) f.copyTo(to) else if (!f.renameTo(to)) return null
        f.parentFile?.listFiles().orEmpty().filter { it.name.startsWith(f.name + ASIDE) }
            .sortedByDescending { it.name }.drop(3).forEach { it.delete() }
        to
    }.getOrNull()

    // ---------- Règles pures ----------

    /** Ce qui peut quitter la mémoire de la Shield : ni lien debrid, ni en-têtes, ni message contenant une adresse. */
    fun safe(r: Record666.Rec): Record666.Rec =
        r.copy(url = "", headers = emptyMap(), error = r.error?.takeUnless { "://" in it })

    data class Disk(val name: String, val size: Long, val time: Long)

    private val VIDEO = setOf("mkv", "mp4", "avi", "m4v", "ts", "webm", "mov")
    private const val MIN_ORPHAN = 1024L * 1024
    const val FOUND = "Retrouvé sur le disque"
    const val FOUND_ID = "retrouve_"
    const val INCOMPLETE = "Fichier incomplet (coupure) : OK pour le refaire"
    const val RELAUNCH = "Liste retrouvée : relance depuis la liste des liens"

    /**
     * Complète la liste avec ce qui est vraiment dans le dossier. N'enlève JAMAIS rien de [current].
     * @param copies fiches de la copie du disque ou d'une sauvegarde (sans lien)
     * @param lost la liste a été perdue : les enregistrements pas finis reviennent aussi (à relancer)
     * @param busy fichiers en train d'être effacés (à ne pas « retrouver »)
     * Tout ce qui revient est marqué « Garder » : jamais effacé tout seul.
     */
    fun merge(
        current: List<Record666.Rec>, copies: List<Record666.Rec>, dir: File, usb: Boolean, files: List<Disk>,
        lost: Boolean, busy: Set<String>
    ): List<Record666.Rec> {
        val out = current.toMutableList()
        val byName = files.associateBy { it.name }
        fun has(id: String, name: String) = out.any { it.id == id || it.file.name == name }
        copies.forEach { c ->
            val name = c.file.name
            val path = File(dir, name).path
            if (has(c.id, name) || path in busy) return@forEach
            val f = byName[name]
            // pas de la taille annoncée par le serveur : incomplet, donc jamais « terminé »
            if (f != null && f.size > 0 && c.serverTotal > 0 && f.size != c.serverTotal)
                out += safe(c).copy(path = path, usb = usb, status = Record666.Status.FAILED, error = INCOMPLETE, keep = true, fromZero = true)
            else if (f != null && f.size > 0) out += safe(c).copy(path = path, usb = usb, status = Record666.Status.DONE, error = null, total = f.size, keep = true)
            else if (lost && c.status != Record666.Status.DONE)
                out += safe(c).copy(path = path, usb = usb, status = Record666.Status.FAILED, error = RELAUNCH)
        }
        files.forEach { f ->
            val path = File(dir, f.name).path
            if (f.name.startsWith(".") || f.name.substringAfterLast('.', "").lowercase() !in VIDEO || f.size < MIN_ORPHAN) return@forEach
            if (path in busy || out.any { it.file.name == f.name }) return@forEach
            out += orphan(path, f, usb)
        }
        return out
    }

    /** Une fiche minimale, lue dans le nom du fichier : « Dune (2024).mkv », « Monstre S04E05.mkv ». */
    private fun orphan(path: String, f: Disk, usb: Boolean): Record666.Rec {
        // « [tt123] » à la fin : la fiche, notée dans le nom quand deux œuvres ont le même titre
        val (base, key) = Oeuvre666.untag(f.name.substringBeforeLast('.'))
        val ep = Regex("""^(.*) S(\d{2,})E(\d{2,})$""").find(base)
        val film = Regex("""^(.*) \((\d{4})\)$""").find(base)
        val title = ep?.groupValues?.get(1) ?: film?.groupValues?.get(1) ?: base
        return Record666.Rec(
            id = FOUND_ID + base.replace(Regex("[^A-Za-z0-9]"), "") + "_" + Integer.toHexString(f.name.hashCode()),
            title = title, contentName = title, contentId = key, contentType = if (ep != null) "series" else "movie", videoId = null,
            season = ep?.groupValues?.get(2)?.toIntOrNull(), episode = ep?.groupValues?.get(3)?.toIntOrNull(), episodeTitle = null,
            year = film?.groupValues?.get(2), quality = FOUND, url = "", headers = emptyMap(), path = path,
            posterUrl = null, backdropUrl = null, logoUrl = null, total = f.size, status = Record666.Status.DONE, error = null,
            addedAt = f.time, usb = usb, keep = true
        )
    }
}
