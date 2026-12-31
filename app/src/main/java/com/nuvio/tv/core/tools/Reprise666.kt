package com.nuvio.tv.core.tools

import java.io.File
import java.io.FileOutputStream

/**
 * 31/12 (lot 1, problème 2) : à qui appartient le morceau déjà téléchargé ?
 *  - même lien : on reprend où on en était, comme avant ;
 *  - autre lien, ou serveur qui annonce un autre fichier : on repart de zéro, jamais deux fichiers collés.
 * Règles pures et fichiers seulement : testable sans Android.
 */
object Reprise666 {
    private const val TRASH = ".effacer-"

    data class Range(val start: Long?, val total: Long?)

    /** « bytes 100-199/200 », « bytes 100-199/✱ » (taille inconnue), « bytes ✱/200 » (rien à ajouter). */
    fun contentRange(header: String?): Range {
        val m = Regex("""^\s*bytes\s+(?:(\d+)-\d+|\*)\s*/\s*(\d+|\*)\s*$""", RegexOption.IGNORE_CASE).find(header.orEmpty()) ?: return Range(null, null)
        return Range(m.groupValues[1].toLongOrNull(), m.groupValues[2].toLongOrNull())
    }

    /**
     * Réponse « voici la suite » (206) : est-ce bien la suite de NOTRE morceau ? Un serveur qui n'annonce rien
     * garde la reprise d'avant. [known] = taille déjà annoncée par le serveur pour ce lien (0 = inconnue).
     */
    fun continues(from: Long, range: Range, known: Long): Boolean =
        (range.start == null || range.start == from) && (range.total == null || known <= 0 || range.total == known)

    /** Réponse « rien à ajouter » (416) : terminé seulement si le morceau a la taille attendue (inconnue : comme avant). */
    fun complete(part: Long, range: Range, known: Long): Boolean {
        val expected = range.total ?: known.takeIf { it > 0 } ?: return true
        return part == expected && (known <= 0 || known == expected)
    }

    /** Entre deux enregistrements forcés sur le disque : ce qu'on peut reperdre au plus dans une coupure de courant. */
    const val SYNC_BYTES = 32L * 1024 * 1024
    const val SYNC_MS = 20_000L

    /**
     * 31/12 : jusqu'où le morceau est sûr. [safe] = ce que le disque a confirmé avoir écrit (-1 = morceau d'une version
     * d'avant, jamais confirmé). Après une coupure de courant, la fin du morceau peut être abîmée : on la coupe là.
     * Plus court que ce qui était confirmé : le disque a perdu des données → on ne fait confiance à rien.
     */
    fun resumeAt(part: Long, safe: Long): Long = if (safe <= 0 || part < safe) 0L else safe

    /** Coupe le morceau à [size] et le force sur le disque. Vrai si c'est fait. */
    fun cutTo(f: File, size: Long): Boolean = runCatching {
        java.io.RandomAccessFile(f, "rw").use { it.setLength(size); it.fd.sync() }
        f.length() == size
    }.getOrDefault(false)

    enum class Health { OK, RENAME, INCOMPLETE }

    /**
     * Au démarrage, un enregistrement marqué « terminé » dont on connaît la taille ([known]) : son fichier est-il entier ?
     * [file] et [part] : taille sur le disque, -1 si absent. Rien du tout sur le disque : on n'y touche pas (disque débranché).
     */
    fun health(known: Long, safe: Long, file: Long, part: Long): Health = when {
        known <= 0 || file == known || (file < 0 && part < 0) -> Health.OK
        file < 0 && part == known && safe == known -> Health.RENAME
        else -> Health.INCOMPLETE
    }

    /** Même lien et même fichier que l'essai raté : la reprise continue. Sinon on repart de zéro. */
    fun keepsPart(old: Record666.Rec?, url: String, path: String): Boolean =
        old != null && !old.fromZero && old.url.isNotBlank() && old.url == url && old.path == path

    /**
     * Retire un fichier : renommé d'abord (instantané, même pour plusieurs Go), effacé ensuite. Ainsi un nouvel
     * enregistrement du même nom n'est jamais touché. Vrai si le nom est libre (ou, au pire, le fichier vidé).
     */
    fun discard(f: File): Boolean {
        if (!f.exists()) return true
        val aside = File(f.parentFile, TRASH + System.nanoTime() + "-" + f.name)
        if (f.renameTo(aside)) aside.delete() else f.delete()
        if (f.isFile) runCatching { FileOutputStream(f).use { it.fd.sync() } }
        return !f.exists() || f.length() == 0L
    }

    /** Au démarrage : finit d'effacer ce qu'une coupure a laissé. Seulement les noms créés par [discard]. */
    fun isTrash(name: String): Boolean = Regex(Regex.escape(TRASH) + """-?\d+-.+""").matches(name)
}
