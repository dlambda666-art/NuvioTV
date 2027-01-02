package com.nuvio.tv.core.tools

import java.io.File
import java.io.RandomAccessFile

/**
 * 31/12 (lot 1) : un enregistrement n'est « terminé » que si son fichier est entier.
 * Trois preuves : la taille annoncée par le serveur, ou sa réponse « rien à ajouter », ou la longueur écrite
 * dans la vidéo elle-même (MKV, MP4). Une vidéo qui se dit plus longue que son fichier est refusée dans tous les cas.
 * Rien d'Android ici : testable avec de vrais fichiers.
 */
object Entier666 {
    /** COMPLETE : la vidéo dit être entière. CUT : il en manque. NOT_VIDEO : page web ou message. UNKNOWN : elle n'en dit rien. */
    enum class Content { COMPLETE, CUT, NOT_VIDEO, UNKNOWN }

    enum class Verdict { DONE, CONFIRM, INCOMPLETE, CUT, NOT_VIDEO }

    /**
     * Règle pure. [known] = taille annoncée par le serveur (0 = jamais), [confirmed] = il a répondu « rien à ajouter ».
     * CONFIRM : rien ne prouve encore que c'est fini → le demander au serveur.
     */
    fun verdict(size: Long, known: Long, confirmed: Boolean, content: Content): Verdict = when {
        size <= 0 || (known > 0 && size != known) -> Verdict.INCOMPLETE
        content == Content.NOT_VIDEO -> Verdict.NOT_VIDEO
        content == Content.CUT -> Verdict.CUT
        known > 0 || confirmed || content == Content.COMPLETE -> Verdict.DONE
        else -> Verdict.CONFIRM
    }

    private const val MIN_FILM = 150L * 1024 * 1024
    private const val MIN_EPISODE = 50L * 1024 * 1024

    /**
     * 01/01 (lot 2, problème 7) — règle pure : ce fichier entier est-il quand même louche ? Null : non. Sinon, pourquoi.
     * Un fichier louche est GARDÉ et signalé « à vérifier », jamais refusé ni effacé.
     * [announced] = taille annoncée par le lien choisi (0 = inconnue). Pour un épisode, elle peut être celle de la
     * saison entière : elle ne compte que si le fichier est aussi tout petit.
     */
    fun doubt(size: Long, announced: Long, episode: Boolean, content: Content): String? {
        val tiny = size < (if (episode) MIN_EPISODE else MIN_FILM)
        return when {
            content == Content.NOT_VIDEO -> "ce n'est pas une vidéo"
            content == Content.CUT -> "il manque un morceau"
            announced > 0 && size < announced / 2 && (tiny || !episode) -> "${say(size)} au lieu de ${say(announced)}"
            announced <= 0 && tiny -> "tout petit fichier (${say(size)})"
            else -> null
        }
    }

    private fun say(bytes: Long): String =
        if (bytes >= 1024L * 1024 * 1024) String.format(java.util.Locale.FRANCE, "%.1f Go", bytes / 1073741824.0) else "${bytes / 1048576} Mo"

    /** Lit seulement les en-têtes (quelques octets, même pour 50 Go). */
    fun content(f: File): Content = runCatching {
        RandomAccessFile(f, "r").use { r ->
            val len = r.length()
            val head = ByteArray(minOf(len, 64L).toInt()).also { r.readFully(it) }
            when {
                head.size < 12 -> Content.UNKNOWN
                starts(head, 0x1A, 0x45, 0xDF, 0xA3) -> mkv(r, len)
                String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp" -> mp4(r, len)
                String(head, 0, 4, Charsets.ISO_8859_1) == "RIFF" -> {
                    val size = (0..3).fold(0L) { a, i -> a or ((head[4 + i].toLong() and 0xFF) shl (8 * i)) }
                    if (size + 8 > len) Content.CUT else Content.UNKNOWN
                }
                isPlaylist(head) || isText(head) || isArchive(head) -> Content.NOT_VIDEO
                else -> Content.UNKNOWN
            }
        }
    }.getOrDefault(Content.UNKNOWN)

    private fun starts(b: ByteArray, vararg v: Int) = v.indices.all { (b[it].toInt() and 0xFF) == v[it] }

    /** rar, zip, 7z, gz : jamais une vidéo. */
    private fun isArchive(b: ByteArray) = starts(b, 0x52, 0x61, 0x72, 0x21, 0x1A, 0x07) || starts(b, 0x50, 0x4B, 0x03, 0x04) ||
        starts(b, 0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C) || starts(b, 0x1F, 0x8B, 0x08)

    /**
     * 02/01/2027 (Avengers : « 0 Mo au lieu de 8,7 Go », lu par internet) : une liste de lecture ou un fichier qui ne
     * contient qu'une adresse. Le lecteur sait l'ouvrir, mais le film n'est pas sur le disque.
     */
    private fun isPlaylist(b: ByteArray): Boolean {
        val t = String(b, Charsets.ISO_8859_1).removePrefix("\u00EF\u00BB\u00BF").trimStart().lowercase()
        return listOf("#extm3u", "#extinf", "#ext-x-", "[playlist]", "[internetshortcut]", "[reference]", "http://", "https://", "magnet:", "rtsp://").any { t.startsWith(it) }
    }

    /** Règle pure (testée) : moins de 1 Mo et aucun en-tête de vidéo → ce n'est pas un film, même si le serveur dit que c'est tout. */
    fun nothing(size: Long, content: Content): Boolean = content == Content.UNKNOWN && size < 1024L * 1024

    /** Où est vraiment le film d'un enregistrement « terminé » ? */
    enum class Lieu { DISQUE, DISTANT, PAS_UN_FILM, INCONNU }

    /**
     * 02/01/2027 (lot 4, David : « distinction fiable entre véritable enregistrement local et simple accès distant ») :
     * lit le fichier lui-même, sans Internet et sans rien modifier. DISTANT : il ne contient qu'une adresse.
     */
    fun lieu(f: File): Lieu = runCatching {
        if (!f.isFile) return Lieu.INCONNU
        val head = f.inputStream().use { i -> ByteArray(64).let { b -> val n = i.read(b); if (n <= 0) ByteArray(0) else b.copyOf(n) } }
        val c = content(f)
        when {
            isPlaylist(head) -> Lieu.DISTANT
            f.length() == 0L || c == Content.NOT_VIDEO || nothing(f.length(), c) -> Lieu.PAS_UN_FILM
            else -> Lieu.DISQUE
        }
    }.getOrDefault(Lieu.INCONNU)

    private fun isText(b: ByteArray): Boolean {
        val first = b.firstOrNull { it.toInt() !in setOf(9, 10, 13, 32) }?.toInt()?.toChar() ?: return false
        return first in "<{[" && b.all { it.toInt() >= 32 || it.toInt() in setOf(9, 10, 13) || it.toInt() < 0 }
    }

    /** Nombre à longueur variable de Matroska ; -1 = « longueur inconnue » (vidéo faite en direct). */
    private fun vint(r: RandomAccessFile): Long {
        val first = r.readUnsignedByte()
        if (first == 0) throw java.io.IOException("en-tête illisible")
        val n = Integer.numberOfLeadingZeros(first) - 24
        var v = (first and (0xFF shr (n + 1))).toLong()
        var ones = v == (0xFF shr (n + 1)).toLong()
        repeat(n) { val b = r.readUnsignedByte(); if (b != 0xFF) ones = false; v = (v shl 8) or b.toLong() }
        return if (ones) -1 else v
    }

    private fun mkv(r: RandomAccessFile, len: Long): Content {
        r.seek(4)
        val head = vint(r)
        if (head < 0) return Content.UNKNOWN
        r.seek(r.filePointer + head)
        repeat(8) {
            if (r.filePointer + 5 > len) return Content.CUT
            var id = r.readUnsignedByte().toLong()
            repeat(Integer.numberOfLeadingZeros(id.toInt()) - 24) { id = (id shl 8) or r.readUnsignedByte().toLong() }
            val size = vint(r)
            if (id == 0x18538067L) return when { size < 0 -> Content.UNKNOWN; r.filePointer + size > len -> Content.CUT; else -> Content.COMPLETE }
            if (size < 0) return Content.UNKNOWN
            r.seek(r.filePointer + size)
        }
        return Content.UNKNOWN
    }

    private fun mp4(r: RandomAccessFile, len: Long): Content {
        var at = 0L
        var index = false
        repeat(200_000) {
            if (at == len) return if (index) Content.COMPLETE else Content.CUT
            if (at + 8 > len) return Content.CUT
            r.seek(at)
            var size = r.readInt().toLong() and 0xFFFFFFFFL
            val type = ByteArray(4).also { r.readFully(it) }
            if (type.any { it < 32 }) return Content.UNKNOWN
            if (String(type, Charsets.ISO_8859_1) == "moov") index = true
            if (size == 1L) { if (at + 16 > len) return Content.CUT; size = r.readLong() } else if (size == 0L) return Content.UNKNOWN
            if (size < 8) return Content.UNKNOWN
            if (at + size > len) return Content.CUT
            at += size
        }
        return Content.UNKNOWN
    }
}
