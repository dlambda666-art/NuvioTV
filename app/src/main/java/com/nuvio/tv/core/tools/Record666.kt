package com.nuvio.tv.core.tools

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.Looper
import android.os.StatFs
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 666TVF : enregistrer un film ou un épisode pour le regarder sans internet.
 *  - Shield du bas seulement (la tube n'en a pas besoin) ;
 *  - sur la clé USB (stockage amovible) si elle est branchée, sinon dans la mémoire de la Shield
 *    en gardant toujours de la place libre ;
 *  - clé en FAT32 → 4 Go max par fichier (vérifié avant de lancer) ;
 *  - se met en pause tout seul pendant un film (le film passe avant), reprend où il en était.
 */
object Record666 {
    private const val TAG = "Record666"
    private const val INDEX = "enregistrements666.json"
    const val FAT_MAX_BYTES = 4L * 1024 * 1024 * 1024 - 1
    const val MARGIN_INTERNAL = 2L * 1024 * 1024 * 1024
    const val MARGIN_USB = 200L * 1024 * 1024

    enum class Status { QUEUED, RUNNING, DONE, FAILED }

    data class Rec(
        val id: String,
        val title: String,
        val contentName: String,
        val contentId: String?,
        val contentType: String?,
        val videoId: String?,
        val season: Int?,
        val episode: Int?,
        val episodeTitle: String?,
        val year: String?,
        val quality: String,
        val url: String,
        val headers: Map<String, String>,
        val path: String,
        val posterUrl: String?,
        val backdropUrl: String?,
        val logoUrl: String?,
        val total: Long,
        val status: Status,
        val error: String?,
        val addedAt: Long,
        val usb: Boolean,
        /** Quand tu l'as regardé (0 = pas encore). */
        val watchedAt: Long = 0,
        /** « Garder » : jamais effacé tout seul. */
        val keep: Boolean = false,
        /** Lancé tout seul par la cloche (nouvel épisode VF). */
        val auto: Boolean = false,
        /** 31/12 (lot 1) : taille annoncée par le serveur pour CE lien (0 = pas encore connue). */
        val serverTotal: Long = 0,
        /** 31/12 (lot 1) : le morceau sur le disque vient d'un autre lien → à jeter avant de commencer (survit à une coupure). */
        val fromZero: Boolean = false,
        /** 31/12 (lot 1) : octets que le disque a confirmé avoir écrits (-1 = enregistrement d'une version d'avant). */
        val safeBytes: Long = -1,
        /** 01/01 (lot 2) : taille annoncée par le lien choisi dans la liste (0 = inconnue). */
        val announced: Long = 0,
        /** 01/01 (lot 2) : pourquoi ce fichier est « à vérifier » (null = rien à signaler). Jamais effacé tout seul. */
        val doubt: String? = null,
        /** 01/01 (lot 2) : le contenu du fichier a été contrôlé. */
        val checked: Boolean = false,
        /** 02/01/2027 : nom d'origine du fichier et cavalier (jamais de lien ni de clé). */
        val origin: String? = null,
        /** 02/01/2027 : le nom du fichier n'est pas un nom connu du film → « à vérifier » une fois fini. */
        val nameDoubt: String? = null
    ) {
        val file: File get() = File(path)
        val partFile: File get() = File("$path.part")
        val posterFile: File get() = File(File(path).parentFile, ".img/${id}_poster.jpg")
        val backdropFile: File get() = File(File(path).parentFile, ".img/${id}_fond.jpg")
        val label: String get() = if (season != null && episode != null) "$contentName · S${season}E$episode" else contentName
    }

    /** Ce qui bouge pendant l'enregistrement (pas sauvegardé). */
    data class Live(val bytes: Long, val total: Long, val bytesPerSec: Long, val note: String?)

    private val _items = MutableStateFlow<List<Rec>>(emptyList())
    val items: StateFlow<List<Rec>> = _items
    private val _live = MutableStateFlow<Map<String, Live>>(emptyMap())
    val live: StateFlow<Map<String, Live>> = _live

    @Volatile private var loaded = false

    // ---------- Où ? ----------

    /** La tube (« sif ») n'enregistre pas ; la Shield du bas (Pro) oui. */
    fun enabledHere(): Boolean = isEnabledDevice(Build.DEVICE)

    fun isEnabledDevice(device: String?): Boolean = !device.orEmpty().trim().equals("sif", ignoreCase = true)

    data class Place(val dir: File, val usb: Boolean, val free: Long, val totalSpace: Long, val maxFile: Long) {
        val margin: Long get() = if (usb) MARGIN_USB else MARGIN_INTERNAL
        val usable: Long get() = (free - margin).coerceAtLeast(0)
        val label: String get() = if (usb) "Clé USB" else "Mémoire de la Shield"
    }

    fun place(context: Context): Place? = runCatching {
        val dirs = context.getExternalFilesDirs(null).toList()
        val usbDir = dirs.drop(1).firstOrNull { d ->
            d != null && runCatching { Environment.getExternalStorageState(d) == Environment.MEDIA_MOUNTED }.getOrDefault(false)
        }
        val base = usbDir ?: dirs.firstOrNull() ?: context.filesDir
        val dir = File(base, "666TVF").apply { mkdirs() }
        val st = StatFs(dir.absolutePath)
        val mounts = runCatching { File("/proc/mounts").readText() }.getOrDefault("")
        Place(
            dir = dir,
            usb = usbDir != null,
            free = st.availableBytes,
            totalSpace = st.totalBytes,
            maxFile = if (usbDir != null) maxFileFor(mounts, dir.absolutePath) else Long.MAX_VALUE
        )
    }.getOrNull()

    /**
     * Règle pure (testée) : taille max d'un fichier selon le système de fichiers de la clé.
     * Sur Android 11 la clé apparaît en « fuse » sous /storage/XXXX-XXXX ; le vrai format est
     * lisible sur /mnt/media_rw/XXXX-XXXX. vfat (FAT32) → 4 Go ; exfat, ntfs, ext4… → pas de limite.
     */
    fun maxFileFor(mounts: String, path: String): Long {
        val uuid = Regex("^/storage/([^/]+)").find(path)?.groupValues?.get(1)
        val lines = mounts.lines().mapNotNull { l ->
            val p = l.trim().split(Regex("\\s+"))
            if (p.size >= 3) p[1] to p[2].lowercase() else null
        }
        val type = (uuid?.let { u -> lines.firstOrNull { (mp, t) -> mp.endsWith("/$u") && t != "fuse" && !t.startsWith("sdcardfs") }?.second }
            ?: lines.filter { (mp, _) -> path.startsWith(mp) }.maxByOrNull { it.first.length }?.second)
            ?: return Long.MAX_VALUE
        return if (type == "vfat" || type == "fat" || type == "msdos" || type == "fat32") FAT_MAX_BYTES else Long.MAX_VALUE
    }

    sealed class Fit {
        data object Ok : Fit()
        data object Unknown : Fit()
        data object TooBigForKey : Fit()
        data object NoRoom : Fit()
    }

    /** Règle pure (testée) : le lien tient-il ? Taille inconnue → on tente, on revérifie au téléchargement. */
    fun fit(size: Long?, usable: Long, maxFile: Long, alreadyQueued: Long = 0): Fit = when {
        size == null || size <= 0 -> Fit.Unknown
        size > maxFile -> Fit.TooBigForKey
        size > usable - alreadyQueued -> Fit.NoRoom
        else -> Fit.Ok
    }

    fun fitText(fit: Fit, place: Place): String = when (fit) {
        Fit.Ok -> "✓ Tient sur ${if (place.usb) "la clé USB" else "la Shield"} (${gb(place.usable)} libres)"
        Fit.Unknown -> "Taille inconnue · ${gb(place.usable)} libres ${if (place.usb) "sur la clé" else "sur la Shield"}"
        Fit.TooBigForKey -> "Trop gros : ta clé est en FAT32, 4 Go max par fichier (formatée en exFAT, plus de limite)"
        Fit.NoRoom -> "Pas assez de place (${gb(place.usable)} libres)"
    }

    fun gb(bytes: Long): String {
        val g = bytes / (1024.0 * 1024 * 1024)
        return if (g >= 10) "${g.toLong()} Go" else String.format(java.util.Locale.FRANCE, "%.1f Go", g)
    }

    // ---------- Liste ----------

    @Synchronized
    fun init(context: Context) {
        if (loaded) return
        loaded = true
        // 31/12 (lot 1) : la liste, sinon la version d'avant ; ensuite, en arrière-plan, ce qui est sur le disque
        val f = File(context.filesDir, INDEX)
        val read = Registre666.read(f)
        val list = read.text?.let { t ->
            val arr = JSONArray(t)
            fromJson(arr).also { if (it.size < arr.length() && f.isFile) Registre666.setAside(f, copy = true) }
        }
        lost666 = list == null
        origin666 = read.origin
        _items.value = list.orEmpty()
        val app = context.applicationContext
        diskScope.launch {
            // le disque peut mettre un moment à être branché après un démarrage
            for (wait in longArrayOf(0L, 15_000L, 60_000L, 300_000L, 900_000L, 1_800_000L)) {
                delay(wait)
                if (runCatching { mirror(app) }.getOrDefault(false)) break
            }
        }
    }

    // ---------- 31/12 (lot 1) : la copie de la liste à côté des films ----------

    /** Fiches venues d'une sauvegarde restaurée, en attendant de voir ce qui est vraiment sur le disque. */
    const val RESTORED = "enregistrements666.restaure.json"
    /** Nom de la liste dans la sauvegarde (sans aucun lien). */
    const val IN_BACKUP = "enregistrements/liste.json"
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val diskScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val saveLock = Any()
    private val dirty = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var lost666 = false
    @Volatile private var origin666 = Registre666.Origin.MAIN
    @Volatile private var saveError666: String? = null
    private val seenDirs = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
    /** Fichiers en train d'être effacés en arrière-plan. */
    private val erasing = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    /** La liste pour la sauvegarde : ni lien debrid, ni en-têtes. Null s'il n'y a rien à garder. */
    fun exportSafe(context: Context): ByteArray? {
        if (!enabledHere()) return null
        init(context)
        return _items.value.takeIf { it.isNotEmpty() }?.let { l -> toJson(l.map { Registre666.safe(it) }).toString().toByteArray() }
    }

    /**
     * Compare d'abord la liste avec le dossier (une seule fois par dossier), PUIS y copie la liste. Dans cet ordre :
     * une liste vide n'écrase jamais la bonne copie du disque. Vrai quand le disque est à jour.
     */
    private fun mirror(context: Context): Boolean {
        val p = place(context) ?: return false
        val copy = File(p.dir, INDEX)
        if (p.dir.path !in seenDirs) {
            val files = p.dir.listFiles() ?: return false
            files.filter { it.isFile && Reprise666.isTrash(it.name) }.forEach { runCatching { it.delete() } }
            val restored = File(context.filesDir, RESTORED)
            fun recs(f: File) = Registre666.read(f).text?.let { fromJson(JSONArray(it)) }.orEmpty()
            val known = (if (copy.exists() || File(copy.path + ".avant").exists()) recs(copy) else emptyList()) + (if (restored.isFile) recs(restored) else emptyList())
            fun merged(l: List<Rec>) = Registre666.merge(l, known, p.dir, p.usb,
                files.filter { it.isFile }.map { Registre666.Disk(it.name, it.length(), it.lastModified()) }, lost666, erasing.toSet())
            var added = 0
            if (merged(_items.value).size != _items.value.size) update(context) { l -> merged(l).also { added = it.size - l.size } }
            seenDirs.add(p.dir.path)
            if (p.usb && saveError666 == null) restored.delete()
            checkDone(context, p.dir)
            checkOld(context, p.dir)
            if (added > 0) Announce666.log(context, "💾 $added enregistrement(s) retrouvé(s) sur ${p.label.lowercase()}", "enregistrement")
        }
        if (!p.usb) return false
        dirty.set(false)
        Registre666.write(copy, toJson(_items.value.map { Registre666.safe(it) }).toString())
        return true
    }

    /** Un « terminé » dont le fichier n'est pas entier (coupure de courant) ne reste jamais « terminé ». */
    private fun checkDone(context: Context, dir: File) {
        _items.value.filter { it.status == Status.DONE && it.serverTotal > 0 && it.file.parentFile == dir && it.path !in erasing }.forEach { r ->
            fun size(f: File) = if (f.isFile) f.length() else -1L
            val health = Reprise666.health(r.serverTotal, r.safeBytes, size(r.file), size(r.partFile))
            if (health == Reprise666.Health.OK || (health == Reprise666.Health.RENAME && r.partFile.renameTo(r.file))) return@forEach
            update(context) { l -> l.map { if (it.id == r.id) it.copy(status = Status.FAILED, error = Registre666.INCOMPLETE, fromZero = r.file.isFile) else it } }
            Announce666.log(context, "⚠ Fichier incomplet après une coupure : ${r.label}", "enregistrement")
        }
    }

    /**
     * 01/01 (lot 2) : les enregistrements d'avant la 2.0.184 n'ont jamais été contrôlés. Une seule fois, en lecture
     * seule (les en-têtes) : un fichier louche est signalé « à vérifier », rien n'est modifié ni effacé.
     */
    private fun checkOld(context: Context, dir: File) {
        val found = HashMap<String, String?>()
        _items.value.filter { it.status == Status.DONE && !it.checked && it.file.parentFile == dir && it.path !in erasing && it.file.isFile }.forEach { r ->
            val size = r.file.length()
            // avant, « total » devenait la taille du fichier reçu : elle ne prouve alors rien (un petit clip passerait)
            val announced = if (r.announced > 0) r.announced else r.total.takeIf { it > size } ?: 0L
            found[r.id] = Entier666.doubt(size, announced, r.episode != null, Entier666.content(r.file))
        }
        if (found.isEmpty()) return
        update(context) { l -> l.map { if (it.id in found && it.status == Status.DONE) it.copy(checked = true, doubt = found[it.id]) else it } }
        found.values.count { it != null }.takeIf { it > 0 }?.let {
            Announce666.log(context, "⚠ $it enregistrement(s) à vérifier (rien n'est effacé)", "enregistrement")
        }
    }

    /** « C'est bon » : David a vérifié, l'alerte disparaît. */
    fun clearDoubt(context: Context, id: String) =
        update(context) { list -> list.map { if (it.id == id) it.copy(doubt = null, checked = true) else it } }

    /** Pour le Rapport. */
    fun stateLines(): List<String> = listOfNotNull(
        "Liste : ${_items.value.size} · " + when (origin666) {
            Registre666.Origin.MAIN -> "lue normalement"
            Registre666.Origin.PREVIOUS -> "reprise de la version d'avant (la dernière était illisible)"
            Registre666.Origin.NONE -> "absente ou illisible au démarrage, refaite depuis le disque"
        },
        _items.value.filter { it.doubt != null }.takeIf { it.isNotEmpty() }?.joinToString(" · ", "⚠ À vérifier : ") { "${it.label} (${it.doubt})" },
        if (seenDirs.isEmpty()) "Copie à côté des films : pas encore faite" else null,
        saveError666?.let { "✗ dernière écriture de la liste ratée : $it" }
    )

    fun ready(): List<Rec> = _items.value.filter { it.status == Status.DONE && it.file.exists() && (it.serverTotal <= 0 || it.file.length() == it.serverTotal) }

    fun queuedBytes(): Long = _items.value.filter { it.status == Status.QUEUED || it.status == Status.RUNNING }
        .sumOf { (it.total - it.partFile.length()).coerceAtLeast(0) }

    /** Un réseau est branché (ne garantit pas que la box sort sur internet). */
    fun online(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)

    /** Internet répond vraiment (petite requête, 4 s max). À appeler hors du fil principal. */
    fun reachable(context: Context): Boolean {
        if (!online(context)) return false
        val quick = client.newBuilder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).callTimeout(5, TimeUnit.SECONDS).build()
        return listOf("https://www.google.com/generate_204", "https://cloudflare.com/cdn-cgi/trace").any { u ->
            runCatching { quick.newCall(Request.Builder().url(u).head().build()).execute().use { it.code in 200..399 } }.getOrDefault(false)
        }
    }

    data class Request666(
        val title: String,
        val contentName: String,
        val contentId: String?,
        val contentType: String?,
        val videoId: String?,
        val season: Int?,
        val episode: Int?,
        val episodeTitle: String?,
        val year: String?,
        val quality: String,
        val url: String,
        val headers: Map<String, String>,
        val filename: String?,
        val size: Long?,
        val poster: String?,
        val backdrop: String?,
        val logo: String?,
        val origin: String? = null,
        val nameDoubt: String? = null
    )

    /** Ajoute à la file et démarre. Renvoie un message à afficher. */
    fun enqueue(context: Context, r: Request666, auto: Boolean = false): String {
        init(context)
        val place = place(context) ?: return "Pas de stockage disponible"
        val id = idFor(r.contentId, r.videoId, r.season, r.episode)
        // 01/01 (lot 2) : le fichier « à vérifier » reste à sa place ; un nouvel essai (lancé à la main) s'enregistre à côté
        // 02/01/2027 : un nouvel essai automatique d'un film n'écrase pas non plus un ancien fichier, même incomplet
        val held = if (auto) _items.value.firstOrNull { it.id == id && it.status == Status.FAILED && r.season == null && it.file.isFile }
            else _items.value.firstOrNull { it.id == id && it.status == Status.DONE && it.doubt != null && it.file.exists() }
        _items.value.firstOrNull { it.id == id && it.status != Status.FAILED && it !== held }?.let {
            return if (it.status == Status.DONE) "Déjà enregistré" else "Déjà en cours d'enregistrement"
        }
        when (fit(r.size, place.usable, place.maxFile, queuedBytes())) {
            Fit.TooBigForKey -> return "Trop gros pour la clé (4 Go max par fichier)"
            Fit.NoRoom -> return "Pas assez de place (${gb(place.usable)} libres)"
            else -> Unit
        }
        val name = safeName(r.contentName, r.season, r.episode, r.year) + "." + extensionFor(r.filename, r.url)
        // 31/12 (lot 1) : ce nom de fichier est déjà pris ? La même œuvre : déjà enregistré. Une autre du même nom : les deux sont gardées.
        val vf = context.getSharedPreferences("666tv_vfcheck", Context.MODE_PRIVATE)
        val key = Oeuvre666.key(r.contentId, r.videoId)
        var replaced: Rec? = null
        val path = fileNames(name, key).map { File(place.dir, it).absolutePath }.first { p ->
            val here = _items.value.filter { (it.id != id || it.id == held?.id) && it.path == p && (it.status != Status.DONE || it.file.exists()) }
            val twin = here.firstOrNull { o ->
                !(auto && r.season == null && o.status == Status.FAILED && o.file.isFile) && (auto || o.doubt == null) && Oeuvre666.decide(Oeuvre666.same(key, Oeuvre666.key(o.contentId, o.videoId)) { vf.getString("imdb:$it", null)?.takeIf { v -> v.startsWith("tt") } }, r.season != null, r.year)
            }
            if (twin != null && twin.status == Status.DONE) {
                if (twin.id.startsWith(Registre666.FOUND_ID)) adopt(context, twin, id, r)
                return "Déjà enregistré"
            }
            if (twin != null && twin.status != Status.FAILED) return "Déjà en cours d'enregistrement"
            replaced = twin
            twin != null || (here.isEmpty() && (p in erasing || !File(p).exists() || (held == null && _items.value.any { it.id == id && it.path == p })))
        }
        val old = _items.value.firstOrNull { it.id == id && held == null }
        val same = Reprise666.keepsPart(old, r.url, path)
        val rec = Rec(
            id = id, title = r.title, contentName = r.contentName, contentId = r.contentId, contentType = r.contentType,
            videoId = r.videoId, season = r.season, episode = r.episode, episodeTitle = r.episodeTitle, year = r.year,
            quality = r.quality, url = r.url, headers = r.headers, path = path,
            posterUrl = r.poster, backdropUrl = r.backdrop, logoUrl = r.logo, total = r.size ?: -1,
            status = Status.QUEUED, error = null, addedAt = System.currentTimeMillis(), usb = place.usb, auto = auto,
            serverTotal = if (same) old?.serverTotal ?: 0L else 0L, fromZero = !same, safeBytes = if (same) old?.safeBytes ?: 0L else 0L,
            announced = r.size?.coerceAtLeast(0) ?: 0L, origin = r.origin?.ifBlank { null }, nameDoubt = r.nameDoubt
        )
        if (old != null && old.path != path) eraseLater(listOf(old.partFile))   // autre extension : l'ancien morceau ne sert plus
        update(context) { list ->
            list.map { if (held != null && it.id == id) it.copy(id = "${id}${Reessai666.ASIDE}${it.addedAt}") else it }.filterNot { it.id == id || it.id == replaced?.id } + rec
        }
        Record666Service.start(context)
        return "⬇ Enregistrement lancé · menu Enregistrements"
    }

    /** Règle pure (testée) : les noms possibles, dans l'ordre : normal, puis avec le numéro de fiche, puis (2), (3)… */
    fun fileNames(name: String, key: String?): Sequence<String> {
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.')
        return sequenceOf(name) + listOfNotNull(Oeuvre666.tag(key)).map { "$base$it.$ext" } + generateSequence(2) { it + 1 }.map { "$base ($it).$ext" }
    }

    /** Un film retrouvé sur le disque reçoit sa vraie fiche (sa page le retrouve alors) ; le fichier n'est pas touché. */
    private fun adopt(context: Context, found: Rec, id: String, r: Request666) = update(context) { l ->
        l.filterNot { it.id == id }.map {
            if (it.id != found.id) it else it.copy(
                id = id, title = r.title, contentName = r.contentName, contentId = r.contentId, contentType = r.contentType, videoId = r.videoId,
                season = r.season, episode = r.episode, episodeTitle = r.episodeTitle, year = r.year, posterUrl = r.poster, backdropUrl = r.backdrop, logoUrl = r.logo
            )
        }
    }

    fun delete(context: Context, id: String) {
        val rec = _items.value.firstOrNull { it.id == id } ?: return
        cancelled.add(id)
        val files = filesOf(rec)
        files.forEach { erasing.add(it.path) }   // avant de quitter la liste : sinon il pourrait être « retrouvé » sur le disque
        update(context) { list -> list.filterNot { it.id == id } }
        _live.value = _live.value - id
        // 16/12 : effacer un enregistrement de plusieurs Go (surtout sur clé USB) peut prendre plusieurs secondes ;
        // fait sur le fil de l'écran (touche « Supprimer » de la télécommande), Frank se figeait et Android le fermait.
        // On efface donc les fichiers en arrière-plan : la liste se met à jour tout de suite.
        eraseLater(files)
    }

    private fun eraseLater(files: List<File>) {
        files.forEach { erasing.add(it.path) }
        eraseScope.launch { try { eraseFiles(files) } finally { files.forEach { erasing.remove(it.path) } } }
    }

    /** Tous les fichiers d'un enregistrement (vidéo, morceau en cours, affiche, fond). */
    fun filesOf(rec: Rec): List<File> = listOf(rec.file, rec.partFile, rec.posterFile, rec.backdropFile)

    /** Efface ces fichiers (à appeler hors du fil de l'écran). Un fichier qui résiste n'empêche pas les autres. */
    fun eraseFiles(files: List<File>) {
        files.forEach { f -> runCatching { Reprise666.discard(f) } }
    }

    private val eraseScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun retry(context: Context, id: String) {
        update(context) { list -> list.map { if (it.id == id) it.copy(status = Status.QUEUED, error = null) else it } }
        Record666Service.start(context)
    }

    // 13/12 (David : « on peut réduire le temps pour ceux visionnés, le lendemain par exemple ») : 1 jour
    const val AUTO_DELETE_AFTER_MS = 1L * 24 * 3600 * 1000

    /** Règle pure (testée) : vu depuis plus de 3 jours, pas gardé → effacé tout seul. « À vérifier » : jamais. */
    fun shouldAutoDelete(r: Rec, now: Long): Boolean =
        r.status == Status.DONE && !r.keep && r.doubt == null && r.watchedAt > 0 && now - r.watchedAt >= AUTO_DELETE_AFTER_MS

    /** 13/12 : l'enregistrement lu (fichier sur cette Shield) a été regardé jusqu'au bout → « Vu ». */
    fun markWatchedByUrl(context: Context, url: String) {
        if (!url.startsWith("file:")) return
        val path = runCatching { android.net.Uri.parse(url).path }.getOrNull() ?: return
        init(context)
        val r = items.value.firstOrNull { it.path == path } ?: return
        markWatched(context, r.id, System.currentTimeMillis())
    }

    fun markWatched(context: Context, id: String, at: Long) =
        update(context) { list -> list.map { if (it.id == id && it.watchedAt == 0L) it.copy(watchedAt = at) else it } }

    fun setKeep(context: Context, id: String, keep: Boolean) =
        update(context) { list -> list.map { if (it.id == id) it.copy(keep = keep) else it } }

    fun idFor(contentId: String?, videoId: String?, season: Int?, episode: Int?): String {
        val base = (contentId ?: videoId ?: "x").replace(Regex("[^A-Za-z0-9]"), "")
        return if (season != null && episode != null) "${base}_s${season}e$episode" else base
    }

    fun safeName(name: String, season: Int?, episode: Int?, year: String?): String {
        val clean = name.replace(Regex("[\\\\/:*?\"<>|]"), " ").replace(Regex("\\s+"), " ").trim().take(80).ifBlank { "video" }
        return when {
            season != null && episode != null -> clean + " " + String.format(java.util.Locale.ROOT, "S%02dE%02d", season, episode)
            !year.isNullOrBlank() -> "$clean ($year)"
            else -> clean
        }
    }

    fun extensionFor(filename: String?, url: String): String {
        val candidates = listOfNotNull(filename, url.substringBefore('?'))
        for (c in candidates) {
            val ext = c.substringAfterLast('.', "").lowercase()
            if (ext in setOf("mkv", "mp4", "avi", "m4v", "ts", "webm", "mov")) return ext
        }
        return "mkv"
    }

    /** Règle pure (testée) : que faire d'une réponse HTTP. */
    enum class HttpVerdict { RESUME, RESTART, EXPIRED, RETRY, COMPLETE }

    fun verdict(code: Int, requestedFrom: Long): HttpVerdict = when {
        code == 206 -> HttpVerdict.RESUME
        code == 200 -> if (requestedFrom > 0) HttpVerdict.RESTART else HttpVerdict.RESUME
        code == 416 -> HttpVerdict.COMPLETE
        code == 401 || code == 403 || code == 404 || code == 410 -> HttpVerdict.EXPIRED
        else -> HttpVerdict.RETRY
    }

    // ---------- Moteur ----------

    private val cancelled = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** Fait tourner la file jusqu'au bout. Renvoie quand il n'y a plus rien à faire. */
    suspend fun runQueue(context: Context) {
        init(context)
        // Un enregistrement coupé net (Shield éteinte) repart.
        update(context) { list -> list.map { if (it.status == Status.RUNNING) it.copy(status = Status.QUEUED) else it } }
        while (true) {
            val next = _items.value.firstOrNull { it.status == Status.QUEUED } ?: break
            cancelled.remove(next.id)
            setStatus(context, next.id, Status.RUNNING, null)
            val (status, error) = runCatching { download(context, next) }.getOrElse { e ->
                Log.w(TAG, "échec ${next.label}", e)
                Status.FAILED to (e.message ?: "erreur")
            }
            if (cancelled.remove(next.id)) continue
            if (status == Status.QUEUED && error == DEFER_666) {
                // 28/12 : remis en fin de file (la place est gardée, il reprendra après les autres)
                update(context) { l -> l.filter { it.id != next.id } + l.filter { it.id == next.id }.map { it.copy(status = Status.QUEUED, error = null) } }
                _live.value = _live.value + (next.id to Live(0, 0, 0, "Lien mort : on réessaie après les autres"))
                continue
            }
            if (status == Status.DONE || status == Status.FAILED) deferred666.remove(next.id)
            setStatus(context, next.id, status, error)
            _live.value = _live.value - next.id
            if (status == Status.DONE) {
                val doubt = _items.value.firstOrNull { it.id == next.id }?.doubt
                Announce666.log(context, if (doubt == null) "⬇ Enregistré : ${next.label}" else "⚠ Enregistré, à vérifier : ${next.label} ($doubt)", "enregistrement")
            }
        }
    }

    /**
     * 666TVF (14/11) : un lien mort (expiré, pas en cache, ne répond plus) → on va chercher tout seul un
     * lien neuf (1080p VF sûre, en cache ⚡), au lieu de demander de relancer à la main. Branché par
     * l'enregistrement auto au démarrage. Renvoie l'url et les en-têtes, ou null.
     */
    class Lien(val url: String, val headers: Map<String, String>, val origin: String? = null, val nameDoubt: String? = null)
    @Volatile var relinker: (suspend (Rec) -> Lien?)? = null
    private const val MAX_RELINKS = 3
    private const val RELINK_TIMEOUT_MS = 240_000L
    private const val MAX_DEFERS = 3
    private const val DEFER_666 = "defer666"
    private val deferred666 = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /**
     * 16/11 — règle pure (testée) : un enregistrement qui avance (plus de 1 Mo reçu) efface les essais ratés
     * d'avant. Avant : deux redémarrages de la box dans la journée s'additionnaient jusqu'à l'échec.
     */
    fun attemptsAfterProgress(attempts: Int, receivedBytes: Long): Int = if (receivedBytes > 1_000_000L) 0 else attempts

    /** Règle pure (testée) : faut-il chercher un lien neuf ? (rien reçu après quelques essais, ou trop d'essais) */
    fun shouldRelink(bytesSoFar: Long, attempts: Int, expired: Boolean, relinks: Int): Boolean =
        relinks < MAX_RELINKS && (expired || attempts > 40 || (bytesSoFar == 0L && attempts > 6))

    private suspend fun download(context: Context, rec0: Rec): Pair<Status, String?> {
        var rec = rec0
        var relinks = 0
        // 31/12 (lot 1) : supprimé puis relancé aussitôt → on laisse finir l'effacement de l'ancien
        while (filesOf(rec).any { it.path in erasing }) delay(200)
        rec.file.parentFile?.mkdirs()
        app666 = context.applicationContext
        if (rec.fromZero) rec = fromZero(context, rec) ?: return Status.FAILED to OLD_PART
        // coupure juste après la fin du téléchargement : le fichier est entier (vérifié), il ne manquait que la ligne
        else if (alreadyWhole(rec)) return Status.DONE to null
        fetchImages(rec)
        var attempts = 0
        var strangers = 0
        var endedAt = -1L   // fin reçue sans que le serveur ait jamais dit la taille : à confirmer
        var total = rec.total
        while (true) {
            if (cancelled.contains(rec.id)) return Status.FAILED to "annulé"
            // Le film passe avant : pause pendant la lecture.
            if (Announce666.inPlayer()) {
                note(rec.id, rec.partFile.length(), total, "⏸ En pause pendant le film")
                delay(5_000)
                continue
            }
            if (!online(context)) {
                note(rec.id, rec.partFile.length(), total, "En attente d'internet…")
                delay(15_000)
                continue
            }
            // on ne repart que de ce que le disque a confirmé ; la suite (peut-être abîmée par une coupure) est refaite
            val from = Reprise666.resumeAt(rec.partFile.length(), rec.safeBytes)
            if (from == 0L) { if (rec.partFile.exists() || rec.safeBytes != 0L) rec = fromZero(context, rec) ?: return Status.FAILED to OLD_PART }
            else if (rec.partFile.length() != from && !Reprise666.cutTo(rec.partFile, from)) rec = fromZero(context, rec)?.also { attempts++ } ?: return Status.FAILED to OLD_PART
            if (rec.partFile.length() != from) continue
            var expired = false
            var netDown = false
            var stranger = false
            val outcome: Pair<Status, String?>? = if (rec.url.isBlank()) {
                // fiche retrouvée sans son lien (il n'est jamais copié hors de la Shield) : comme un lien mort
                expired = true
                Status.FAILED to Registre666.RELAUNCH
            } else try {
                val req = Request.Builder().url(rec.url).apply {
                    rec.headers.forEach { (k, v) -> if (!k.equals("Range", true)) header(k, v) }
                    if (rec.headers.keys.none { it.equals("User-Agent", true) }) header("User-Agent", "Mozilla/5.0 666TVF")
                    if (from > 0) header("Range", "bytes=$from-")
                }.build()
                client.newCall(req).execute().use { resp ->
                    val range = Reprise666.contentRange(resp.header("Content-Range"))
                    when (verdict(resp.code, from)) {
                        HttpVerdict.EXPIRED -> { expired = true; Status.FAILED to "Lien expiré : relance depuis la liste des liens" }
                        HttpVerdict.COMPLETE -> if (Reprise666.complete(from, range, rec.serverTotal)) finish(context, rec, confirmed = true) else { stranger = true; null }
                        HttpVerdict.RETRY -> { attempts++; null }
                        HttpVerdict.RESTART, HttpVerdict.RESUME -> {
                            if (resp.code == 206 && !Reprise666.continues(from, range, rec.serverTotal)) { stranger = true; return@use null }
                            val restart = verdict(resp.code, from) == HttpVerdict.RESTART
                            // il ne sait pas reprendre, et n'a jamais dit la taille : impossible de prouver que le fichier est entier
                            if (restart && endedAt == from) { expired = true; return@use (Status.FAILED to UNPROVEN) }
                            if (restart) rec = fromZero(context, rec) ?: return@use (Status.FAILED to OLD_PART)
                            val body = resp.body ?: return@use (Status.FAILED to "réponse vide")
                            val len = body.contentLength()
                            val start = if (restart) 0L else from
                            val told = (if (resp.code == 206) range.total else null) ?: if (len > 0) start + len else 0L
                            if (told > 0) total = told
                            if (total > 0) {
                                val place = place(context)
                                if (place != null) {
                                    if (total > place.maxFile) return@use (Status.FAILED to "Trop gros pour la clé (4 Go max par fichier)")
                                    if (total - start > place.free - place.margin + 0) return@use (Status.FAILED to "Pas assez de place sur ${place.label.lowercase()}")
                                }
                                if (rec.total != total || (told > 0 && rec.serverTotal != told)) {
                                    rec = rec.copy(total = total, serverTotal = if (told > 0) told else rec.serverTotal)
                                    val r = rec
                                    update(context) { l -> l.map { if (it.id == r.id) it.copy(total = r.total, serverTotal = r.serverTotal) else it } }
                                }
                            }
                            val paused = try { copyStream(rec, body.byteStream(), start, total) { n -> rec = markSafe(context, rec, n) } }
                                finally { rec = rec.copy(safeBytes = _items.value.firstOrNull { it.id == rec.id && it.addedAt == rec.addedAt }?.safeBytes ?: rec.safeBytes) }
                            if (paused) null else finish(context, rec, confirmed = false) ?: run {
                                // deux fois la même fin sans aucune preuve : on ne tourne pas en rond, et ce n'est pas « terminé »
                                val end = rec.partFile.length()
                                if (end == endedAt && end == rec.safeBytes) { expired = true; Status.FAILED to UNPROVEN } else { endedAt = end; null }
                            }
                        }
                    }
                }
            } catch (e: IOException) {
                val msg = e.message.orEmpty()
                when {
                    msg.contains("EFBIG") || msg.contains("too large", true) -> Status.FAILED to "Trop gros pour la clé (4 Go max par fichier)"
                    msg.contains("ENOSPC") || msg.contains("No space", true) -> Status.FAILED to "Plus de place sur le stockage"
                    rec.file.parentFile?.exists() != true -> Status.FAILED to "Clé USB débranchée"
                    // 16/11 : box qui redémarre (câble branché mais plus d'internet) → on attend, sans
                    // compter d'essai (avant : deux redémarrages de la box pouvaient faire échouer l'enregistrement)
                    !online(context) || !reachable(context) -> { netDown = true; null }
                    else -> { attempts++; null }
                }
            }
            // vidéo coupée à la source, ou page d'erreur à la place du film → comme un lien mort (lien neuf cherché)
            if (outcome != null && (outcome.second == CUT_VIDEO || outcome.second == NOT_VIDEO)) expired = true
            // 31/12 (lot 1) : le serveur donne un autre fichier que celui du morceau → de zéro, jamais collé à la suite
            var changing: Pair<Status, String?>? = null
            if (stranger) {
                strangers++
                if (strangers <= 3) {
                    rec = fromZero(context, rec.copy(fromZero = true)) ?: return Status.FAILED to OLD_PART
                    total = 0L
                    note(rec.id, 0, 0, "Le fichier a changé sur le serveur : on repart de zéro")
                    delay(1_000)
                    continue
                }
                expired = true
                changing = Status.FAILED to "Le serveur change de fichier à chaque essai : prends un autre lien"
            }
            // 16/11 : ça a avancé (plus de 1 Mo reçu) → les essais ratés d'avant ne comptent plus
            attempts = attemptsAfterProgress(attempts, rec.safeBytes - from)
            if (netDown) {
                note(rec.id, rec.partFile.length(), total, "En attente d'internet…")
                delay(15_000)
                continue
            }
            if ((outcome == null || expired) && shouldRelink(rec.partFile.length(), attempts, expired, relinks)) {
                relinks++
                note(rec.id, rec.partFile.length(), total, "Lien mort : recherche d'un lien neuf…")
                // 28/12 (David : Yellowjackets bloqué 2 jours sur « Lien mort : recherche… », Ghost Soldier coincé
                // derrière) : la recherche d'un lien neuf ne peut plus durer plus de 4 min
                val fresh = runCatching { withTimeoutOrNull(RELINK_TIMEOUT_MS) { relinker?.invoke(rec) } }.getOrNull()
                if (fresh == null && _items.value.any { it.status == Status.QUEUED && it.id != rec.id } &&
                    (deferred666[rec.id] ?: 0) < MAX_DEFERS) {
                    // pas de lien neuf tout de suite → il passe derrière les autres, qui ne restent plus bloqués
                    deferred666[rec.id] = (deferred666[rec.id] ?: 0) + 1
                    return Status.QUEUED to DEFER_666
                }
                if (fresh == null) note(rec.id, rec.partFile.length(), total, "Pas de lien neuf pour l'instant : nouvel essai…")
                if (fresh != null && fresh.url != rec.url) {
                    val newRec = rec.copy(url = fresh.url, headers = fresh.headers, total = 0L, serverTotal = 0L, fromZero = true, safeBytes = 0L, announced = 0L, origin = fresh.origin, nameDoubt = fresh.nameDoubt)
                    update(context) { l -> l.map { if (it.id == newRec.id) it.copy(url = newRec.url, headers = newRec.headers, total = 0L, serverTotal = 0L, fromZero = true, announced = 0L, origin = newRec.origin, nameDoubt = newRec.nameDoubt) else it } }
                    // autre fichier : on repart de zéro
                    rec = fromZero(context, newRec) ?: return Status.FAILED to OLD_PART
                    total = 0L
                    attempts = 0
                    strangers = 0
                    endedAt = -1L
                    continue
                }
            }
            if (changing != null) return changing
            if (outcome != null) return outcome
            if (attempts > 40) return Status.FAILED to "Aucun lien qui répond (3 liens neufs essayés) : réessaie plus tard"
            if (attempts > 0) delay((attempts * 5_000L).coerceAtMost(60_000))
        }
    }

    private const val OLD_PART = "L'ancien morceau ne s'efface pas : débranche et rebranche le disque, puis réessaie"

    /**
     * Jette le morceau d'un autre lien, puis seulement note que c'est fait : coupé entre les deux, on recommence
     * (jamais une suite collée au mauvais début). Null si le morceau ne veut pas partir.
     */
    private fun fromZero(context: Context, rec: Rec): Rec? {
        if (!Reprise666.discard(rec.partFile)) return null
        update(context) { l -> l.map { if (it.id == rec.id) it.copy(serverTotal = 0L, fromZero = false, safeBytes = 0L) else it } }
        return rec.copy(serverTotal = 0L, fromZero = false, safeBytes = 0L)
    }

    /** Le disque a confirmé [n] octets : retenu tout de suite (survit à une coupure de courant). */
    private fun markSafe(context: Context, rec: Rec, n: Long): Rec {
        update(context) { l -> l.map { if (it.id == rec.id && it.addedAt == rec.addedAt) it.copy(safeBytes = n) else it } }
        return rec.copy(safeBytes = n)
    }

    private const val CUT_VIDEO = "Vidéo incomplète à la source : prends un autre lien"
    private const val NOT_VIDEO = "Ce lien ne donne pas une vidéo : prends un autre lien"
    private const val UNPROVEN = "Impossible de vérifier que ce fichier est entier : prends un autre lien"

    /** Copie le flux ; renvoie true si on s'est arrêté pour laisser passer un film. */
    /**
     * 11/12 (David : « RTL play fige » puis « y'a toujours un truc qui tourne en journée ») : pendant un film de
     * Frank, pause comme avant. Quand une AUTRE appli joue (son en cours, RTL play / TF1+ / Auvio devant),
     * l'enregistrement continue mais au ralenti (≈ 1,5 Mo/s, 12 Mbit/s) pour laisser la place à l'autre appli.
     * 16/12 : plus de ralenti, pause complète (ça figeait encore au passage aux pubs de RTL play).
     */
    private fun otherWatching666(context: Context?): Boolean {
        val c = context ?: return false
        if (runCatching { (c.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager).isMusicActive }.getOrDefault(false)) return true
        return com.nuvio.tv.core.wake.Rescue666.isOrange(c, com.nuvio.tv.core.wake.Return666.foreground666)
    }
    @Volatile private var app666: Context? = null
    const val SLOW_BYTES_PER_SEC = 1_500_000L

    private fun copyStream(rec: Rec, input: java.io.InputStream, start: Long, total: Long, safe: (Long) -> Unit): Boolean {
        var done = start
        var synced = start
        var syncedAt = System.currentTimeMillis()
        var lastTick = System.currentTimeMillis()
        var lastBytes = done
        var speed = 0L
        var slow = otherWatching666(app666)
        // le morceau a changé de taille depuis la demande : on ne colle rien, on redemande
        if (start > 0 && rec.partFile.length() != start) throw IOException("morceau changé")
        FileOutputStream(rec.partFile, start > 0).use { out ->
            val buf = ByteArray(256 * 1024)
            // en sortant (pause, coupure réseau, fin) : tout est forcé sur le disque ; sinon on repartira du dernier point sûr
            try { input.use { inp ->
                while (true) {
                    if (cancelled.contains(rec.id)) return true
                    val n = inp.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    if (done - synced >= Reprise666.SYNC_BYTES || System.currentTimeMillis() - syncedAt >= Reprise666.SYNC_MS) {
                        out.fd.sync()
                        safe(done); synced = done; syncedAt = System.currentTimeMillis()
                    }
                    // 16/12 (David : RTL fige sur la Shield au passage aux pubs, pas sur une box neutre) : quand une
                    // autre appli regarde, plus de ralenti : PAUSE complète, la ligne est toute à elle. Reprise ensuite
                    // (si le serveur a coupé entre-temps, l'enregistrement repart d'où il en était).
                    while (slow && !cancelled.contains(rec.id)) {
                        note(rec.id, done, total, "⏸ En pause : la TV en direct passe avant", 0L)
                        Thread.sleep(3_000L)
                        slow = otherWatching666(app666)
                        if (Announce666.inPlayer()) return true
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastTick >= 1_000) {
                        speed = (done - lastBytes) * 1000 / (now - lastTick)
                        lastTick = now; lastBytes = done
                        note(rec.id, done, total, null, speed)
                        if (Announce666.inPlayer()) return true
                        slow = otherWatching666(app666)
                    }
                }
            } } finally { if (done > synced && !cancelled.contains(rec.id)) runCatching { out.fd.sync(); safe(done) } }
        }
        if (total > 0 && done < total) throw IOException("coupé à $done/$total")
        return false
    }

    /** Le fichier final est là, de la taille annoncée, et le disque l'avait confirmé en entier. */
    private fun alreadyWhole(rec: Rec): Boolean =
        !rec.partFile.exists() && rec.serverTotal > 0 && rec.safeBytes == rec.serverTotal && rec.file.length() == rec.serverTotal

    /**
     * 31/12 (lot 1) : « terminé » seulement si c'est prouvé ([Entier666]) et entièrement confirmé par le disque.
     * Null : pas encore prouvé, on redemande au serveur.
     */
    private fun finish(context: Context, rec: Rec, confirmed: Boolean): Pair<Status, String?>? {
        if (alreadyWhole(rec)) return Status.DONE to null
        val size = rec.partFile.length()
        if (rec.safeBytes != size) return null
        val content = Entier666.content(rec.partFile)
        when (Entier666.verdict(size, rec.serverTotal, confirmed, content)) {
            Entier666.Verdict.INCOMPLETE, Entier666.Verdict.CONFIRM -> return null
            Entier666.Verdict.CUT -> return Status.FAILED to CUT_VIDEO
            Entier666.Verdict.NOT_VIDEO -> return Status.FAILED to NOT_VIDEO
            Entier666.Verdict.DONE -> if (Entier666.nothing(size, content)) return Status.FAILED to NOT_VIDEO
        }
        // 01/01 (lot 2) : entier mais louche (petit clip à la place du film…) → gardé, signalé « à vérifier »
        val doubt = listOfNotNull(Entier666.doubt(size, rec.announced, rec.episode != null, content), rec.nameDoubt).joinToString(" ; ").ifBlank { null }
        // la taille est retenue avant de renommer : au démarrage suivant, le fichier est recontrôlé
        update(context) { l -> l.map { if (it.id == rec.id && it.addedAt == rec.addedAt) it.copy(serverTotal = size, total = size, safeBytes = size, doubt = doubt, checked = true) else it } }
        return if (rec.partFile.renameTo(rec.file)) Status.DONE to null else Status.FAILED to "Impossible de finir le fichier"
    }

    private fun fetchImages(rec: Rec) {
        listOf(rec.posterUrl to rec.posterFile, rec.backdropUrl to rec.backdropFile).forEach { (url, f) ->
            if (url.isNullOrBlank() || f.exists() || !url.startsWith("http")) return@forEach
            runCatching {
                f.parentFile?.mkdirs()
                client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (r.isSuccessful) r.body?.byteStream()?.use { i -> FileOutputStream(f).use { o -> i.copyTo(o) } }
                }
            }
        }
    }

    private fun note(id: String, bytes: Long, total: Long, note: String?, speed: Long = 0) {
        _live.value = _live.value + (id to Live(bytes, total, speed, note))
    }

    private fun setStatus(context: Context, id: String, s: Status, error: String?) =
        update(context) { list -> list.map { if (it.id == id) it.copy(status = s, error = error) else it } }

    private fun update(context: Context, f: (List<Rec>) -> List<Rec>) {
        synchronized(this) { _items.value = f(_items.value) }
        // 31/12 (lot 1) : écriture sûre (forcée jusqu'au stockage), donc jamais sur le fil de l'écran
        if (Looper.myLooper() == Looper.getMainLooper()) eraseScope.launch { save(context) } else save(context)
    }

    /** Écrit toujours la liste la plus récente, une écriture à la fois ; la copie du disque suit en arrière-plan. */
    private fun save(context: Context) {
        synchronized(saveLock) {
            saveError666 = runCatching { Registre666.write(File(context.filesDir, INDEX), toJson(_items.value).toString()) }
                .exceptionOrNull()?.let { Log.w(TAG, "liste pas écrite", it); it.message ?: "erreur" }
        }
        if (dirty.compareAndSet(false, true)) diskScope.launch { if (runCatching { mirror(context) }.getOrDefault(false).not()) dirty.set(false) }
    }

    // ---------- JSON ----------

    fun toJson(list: List<Rec>): JSONArray = JSONArray().apply {
        list.forEach { r ->
            put(JSONObject().apply {
                put("id", r.id); put("title", r.title); put("contentName", r.contentName)
                put("contentId", r.contentId); put("contentType", r.contentType); put("videoId", r.videoId)
                r.season?.let { put("season", it) }; r.episode?.let { put("episode", it) }
                put("episodeTitle", r.episodeTitle); put("year", r.year); put("quality", r.quality)
                put("url", r.url); put("headers", JSONObject(r.headers)); put("path", r.path)
                put("posterUrl", r.posterUrl); put("backdropUrl", r.backdropUrl); put("logoUrl", r.logoUrl)
                put("total", r.total); put("status", r.status.name); put("error", r.error)
                put("addedAt", r.addedAt); put("usb", r.usb)
                put("watchedAt", r.watchedAt); put("keep", r.keep); put("auto", r.auto)
                if (r.serverTotal > 0) put("serverTotal", r.serverTotal)
                if (r.fromZero) put("fromZero", true)
                if (r.safeBytes >= 0) put("safeBytes", r.safeBytes)
                if (r.announced > 0) put("announced", r.announced)
                r.doubt?.let { put("doubt", it) }
                if (r.checked) put("checked", true)
                r.origin?.let { put("origin", it) }; r.nameDoubt?.let { put("nameDoubt", it) }
            })
        }
    }

    fun fromJson(arr: JSONArray): List<Rec> = (0 until arr.length()).mapNotNull { i ->
        runCatching {
            val o = arr.getJSONObject(i)
            fun s(k: String): String? = if (o.isNull(k)) null else o.optString(k).ifBlank { null }
            val h = o.optJSONObject("headers")
            Rec(
                id = o.getString("id"), title = s("title") ?: "", contentName = s("contentName") ?: "",
                contentId = s("contentId"), contentType = s("contentType"), videoId = s("videoId"),
                season = if (o.has("season")) o.getInt("season") else null,
                episode = if (o.has("episode")) o.getInt("episode") else null,
                episodeTitle = s("episodeTitle"), year = s("year"), quality = s("quality") ?: "",
                url = o.getString("url"),
                headers = h?.keys()?.asSequence()?.associateWith { h.getString(it) } ?: emptyMap(),
                path = o.getString("path"), posterUrl = s("posterUrl"), backdropUrl = s("backdropUrl"), logoUrl = s("logoUrl"),
                total = o.optLong("total", -1), status = runCatching { Status.valueOf(o.getString("status")) }.getOrDefault(Status.FAILED),
                error = s("error"), addedAt = o.optLong("addedAt"), usb = o.optBoolean("usb"),
                watchedAt = o.optLong("watchedAt"), keep = o.optBoolean("keep"), auto = o.optBoolean("auto"),
                serverTotal = o.optLong("serverTotal"), fromZero = o.optBoolean("fromZero"),
                safeBytes = o.optLong("safeBytes", -1),
                announced = o.optLong("announced"), doubt = s("doubt"), checked = o.optBoolean("checked"),
                origin = s("origin"), nameDoubt = s("nameDoubt")
            )
        }.getOrNull()
    }

    /** Qualité courte lue dans le nom du lien (pour l'affichage). */
    fun qualityOf(text: String): String {
        val t = text.lowercase()
        val res = when {
            "2160" in t || "4k" in t || "uhd" in t -> "4K"
            "1080" in t -> "1080p"
            "720" in t -> "720p"
            else -> ""
        }
        val vf = when {
            "vfq" in t -> "VFQ"
            "vff" in t || "truefrench" in t -> "VFF"
            "vf" in t || "french" in t || "multi" in t || "🇫🇷" in text -> "VF"
            else -> ""
        }
        return listOf(res, vf).filter { it.isNotBlank() }.joinToString(" · ")
    }
}

class Record666Service : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm?.createNotificationChannel(NotificationChannel(CHANNEL, "FrankenStream enregistrements", NotificationManager.IMPORTANCE_LOW))
        }
        val n = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL)
            else @Suppress("DEPRECATION") Notification.Builder(this))
            .setContentTitle("FrankenStream")
            .setContentText("Enregistrement en cours")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .build()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(ID, n)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (job?.isActive != true) {
            job = scope.launch {
                runCatching { Record666.runQueue(applicationContext) }
                if (isActive) stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        job?.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "666tv_rec"
        private const val ID = 6661

        fun start(context: Context) {
            val i = Intent(context, Record666Service::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i) else context.startService(i)
            }.onFailure { Log.w("Record666", "service non démarré", it) }
        }
    }
}
