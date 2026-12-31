package com.nuvio.tv.core.tools

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

private const val PREFS = "666tv_outils"

/**
 * 666TV : mode léger. Sur une petite Shield (tube, 32 bits / peu de mémoire), on coupe les
 * animations lourdes : GIF des tuiles, effet poussière. « Auto » le décide tout seul.
 */
object Light666 {
    enum class Mode { AUTO, ON, OFF }

    var mode by mutableStateOf(Mode.AUTO)
        private set
    var lowEndDevice by mutableStateOf(false)
        private set

    val active: Boolean get() = mode == Mode.ON || (mode == Mode.AUTO && lowEndDevice)

    fun init(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        mode = runCatching { Mode.valueOf(p.getString("light_mode", Mode.AUTO.name)!!) }.getOrDefault(Mode.AUTO)
        lowEndDevice = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            Build.SUPPORTED_64_BIT_ABIS.isEmpty() || am.isLowRamDevice || mi.totalMem < 2_600L * 1024 * 1024
        }.getOrDefault(false)
    }

    fun setMode(context: Context, value: Mode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("light_mode", value.name).apply()
        mode = value
    }
}

/** 666TV : heure et météo en haut de l'accueil. */
object Clock666 {
    var enabled by mutableStateOf(true)
        private set

    fun init(context: Context) {
        Meteo666.init(context)
        enabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("clock", true)
    }

    fun setEnabled(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("clock", value).apply()
        enabled = value
    }

    data class Weather(val tempC: Int, val icon: String)

    @Volatile private var cached: Weather? = null
    private var cachedAt = 0L

    /** Oublie la météo en mémoire (changement de ville). */
    fun clearWeather() { cached = null }

    /** Météo de ta ville (réglée dans Outils 666). */
    fun weather(): Weather? {
        if (cached != null && System.currentTimeMillis() - cachedAt < 20 * 60_000L) return cached
        return runCatching {
            // 666TVF : ta ville (Outils 666), plus la position approximative de la connexion
            val city = Meteo666.city()
            val lat = city.lat.toString()
            val lon = city.lon.toString()
            val w = Http666.get(
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code,is_day"
            ) ?: return null
            val cur = w.substringAfter("\"current\"", "")
            val t = Regex("\"temperature_2m\"\\s*:\\s*(-?[0-9.]+)").find(cur)?.groupValues?.get(1)?.toDouble() ?: return null
            val code = Regex("\"weather_code\"\\s*:\\s*([0-9]+)").find(cur)?.groupValues?.get(1)?.toInt() ?: 0
            // 666TVF : la nuit, la lune plutôt que le soleil (28/10)
            val day = Regex("\"is_day\"\\s*:\\s*([01])").find(cur)?.groupValues?.get(1) != "0"
            Weather(Math.round(t).toInt(), iconFor(code, day))
        }.getOrNull()?.also { cached = it; cachedAt = System.currentTimeMillis() }
    }

    internal fun iconFor(code: Int, day: Boolean = true): String = when (code) {
        0 -> if (day) "☀" else "🌙"
        1 -> if (day) "⛅" else "🌙"
        2 -> if (day) "⛅" else "☁"
        3 -> "☁"
        45, 48 -> "🌫"
        in 51..67, in 80..82 -> "🌧"
        in 71..77, 85, 86 -> "❄"
        in 95..99 -> "⛈"
        else -> "☁"
    }
}

internal object Http666 {
    /** Code HTTP (ou -1 si injoignable). */
    fun status(url: String, timeoutMs: Int = 8000): Int = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "666TV")
        try { c.responseCode } finally { c.disconnect() }
    }.getOrDefault(-1)

    fun get(url: String, timeoutMs: Int = 8000): String? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.setRequestProperty("User-Agent", "666TV")
        try {
            if (c.responseCode !in 200..299) null else c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }.getOrNull()
}

/**
 * 666TV : sauvegarde complète (réglages, plugins et leurs configs, Mes applis, tombes…), chaque jour.
 * 31/12 (lot 1) : trois emplacements, plusieurs versions datées, chaque copie relue et comparée. Les règles
 * (testées) sont dans [Coffre666]. Une installation neuve ne se sauvegarde pas toute seule pendant 24 h.
 */
object Backup666 {
    const val BASE = "666tv-sauvegarde"
    const val FILE_NAME = "$BASE.zip"
    const val KEEP_DISK = 7
    const val KEEP_DOWNLOADS = 3
    const val KEEP_APP = 1

    enum class Place(val id: String, val label: String) {
        DISK("disque", "Disque de la Shield du bas"),
        DOWNLOADS("telechargements", "Téléchargements"),
        APP("appli", "Dossier de l'appli")
    }

    enum class State { OK, ABSENT, FAILED }
    data class Etat(val place: Place, val state: State, val at: Long, val detail: String)
    data class Result(val files: Int, val skipped: Int, val etats: List<Etat>) {
        val okCount: Int get() = etats.count { it.state == State.OK }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun lastBackupAt(context: Context): Long = prefs(context).getLong("last_backup", 0L)

    /** Note, une seule fois, si cette installation est neuve, et lui donne son nom. */
    @Synchronized
    private fun line(context: Context, now: Long = System.currentTimeMillis()): String {
        val p = prefs(context)
        val known = p.getString("bk_line", null)
        val line = known ?: if (p.getLong("last_backup", 0L) > 0L) Coffre666.OLD_LINE else java.util.UUID.randomUUID().toString().take(8)
        val e = p.edit()
        if (known == null) e.putString("bk_line", line)
        // l'heure de la première ouverture, seulement quand l'horloge de la Shield est réglée
        val born = p.getLong("bk_born", 0L)
        if (line != Coffre666.OLD_LINE && now >= Coffre666.CLOCK_OK_MS && (born == 0L || born > now + Coffre666.DAY_MS)) e.putLong("bk_born", now)
        e.apply()
        return line
    }

    /** Vrai pour une installation faite depuis cette version et jamais restaurée depuis une plus ancienne. */
    fun isNewInstall(context: Context): Boolean = line(context) != Coffre666.OLD_LINE

    private fun bornAt(context: Context): Long = prefs(context).getLong("bk_born", 0L)

    fun autoBackupIfDue(context: Context) {
        val now = System.currentTimeMillis()
        line(context, now)
        val p = prefs(context)
        val diskFailed = etat(context, Place.DISK)?.state.let { it != null && it != State.OK }
        when (Coffre666.due(now, p.getLong("last_backup", 0L), bornAt(context), p.getLong("bk_try", 0L), diskFailed)) {
            Coffre666.Due.NO -> return
            Coffre666.Due.ALL -> runCatching { backup(context) }
            Coffre666.Due.DISK_ONLY -> runCatching { backup(context, listOf(Place.DISK)) }
        }
    }

    private fun roots(context: Context): List<Pair<String, File>> {
        val data = context.filesDir.parentFile ?: context.filesDir
        return listOf(
            "datastore" to File(context.filesDir, "datastore"),
            "shared_prefs" to File(data, "shared_prefs"),
            "nobackup" to context.noBackupFilesDir
        )
    }

    /** Crée la sauvegarde et la range partout. La date n'avance que si au moins une copie est vérifiée. */
    @Synchronized
    fun backup(context: Context, places: List<Place> = Place.entries): Result {
        val now = System.currentTimeMillis()
        val line = line(context, now)
        prefs(context).edit().putLong("bk_try", now).apply()
        val built = Coffre666.build(
            sources = roots(context).map { (tag, dir) ->
                Coffre666.Source(tag, dir) { f -> tag != "nobackup" || f.name.startsWith("plugin_settings_666") }
            },
            at = now, device = Build.DEVICE, app = runCatching { Maj666.myName(context) }.getOrDefault(""),
            fresh = Coffre666.isFresh(now, bornAt(context)), line = line,
            // 31/12 (problème 8) : la liste des enregistrements, sans aucun lien
            extra = runCatching { Record666.exportSafe(context) }.getOrNull()?.let { mapOf(Record666.IN_BACKUP to it) }.orEmpty()
        )
        val etats = places.map { place ->
            val (state, detail) = runCatching {
                when (place) {
                    Place.APP -> shelfApp(context)?.let { of(Coffre666.store(it, BASE, built.data, KEEP_APP, now)) } ?: (State.ABSENT to "pas de stockage")
                    Place.DOWNLOADS -> shelfDownloads(context)?.let { of(Coffre666.store(it, BASE, built.data, KEEP_DOWNLOADS, now)) } ?: (State.ABSENT to "pas possible sur cet Android")
                    Place.DISK -> Sauvegarde666.afterBackup(context, built.data, now)
                }
            }.getOrElse { State.FAILED to (it.message ?: "erreur") }
            Etat(place, state, now, detail)
        }
        val e = prefs(context).edit()
        etats.forEach { e.putString("bk_etat_" + it.place.id, "${it.state.name}|${it.at}|${it.detail}") }
        e.putInt("bk_sautes", built.meta.skipped)
        if (places.size == Place.entries.size && etats.any { it.state == State.OK }) e.putLong("last_backup", now)
        etats.firstOrNull { it.place == Place.DISK }?.let { d ->
            if (d.state == State.OK) e.putLong("bk_disque_ok", now).putBoolean("bk_alerte", false)
            else if (prefs(context).getLong("bk_disque_ok", 0L) == 0L) e.putLong("bk_disque_ok", now) // début du compte des 3 jours
        }
        e.apply()
        return Result(built.meta.files, built.meta.skipped, etats)
    }

    private fun of(o: Coffre666.Outcome): Pair<State, String> = when (o) {
        is Coffre666.Outcome.Ok -> State.OK to o.name
        is Coffre666.Outcome.Failed -> State.FAILED to o.why
    }

    /** Résultat de la dernière copie à cet endroit (null si jamais essayé depuis cette version). */
    fun etat(context: Context, place: Place): Etat? = runCatching {
        val v = prefs(context).getString("bk_etat_" + place.id, null)?.split('|', limit = 3) ?: return null
        Etat(place, State.valueOf(v[0]), v[1].toLong(), v[2])
    }.getOrNull()

    fun etats(context: Context): List<Etat> = Place.entries.mapNotNull { etat(context, it) }

    /** Une ligne lisible par emplacement (écran Sauvegarde et Rapport). */
    fun lines(context: Context): List<String> {
        val day = java.text.SimpleDateFormat("EEE d MMM 'à' HH:mm", java.util.Locale.FRANCE)
        val out = Place.entries.map { p ->
            val e = etat(context, p)
            when (e?.state) {
                null -> "– ${p.label} : pas encore essayé"
                State.OK -> "✓ ${p.label} : copie vérifiée, ${day.format(java.util.Date(e.at))}"
                State.ABSENT -> "– ${p.label} : ${e.detail}"
                State.FAILED -> "✗ ${p.label} : ${e.detail} (${day.format(java.util.Date(e.at))})"
            }
        }
        val skipped = prefs(context).getInt("bk_sautes", 0)
        return if (skipped > 0) out + "⚠ $skipped fichier(s) trop gros ou illisibles, pas sauvegardés" else out
    }

    /** Vrai une seule fois : 3 jours sans copie vérifiée sur le disque ; réarmé à la prochaine réussie. */
    fun takeDiskAlert(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val p = prefs(context)
        if (!Coffre666.alertDue(now, p.getLong("bk_disque_ok", 0L), p.getBoolean("bk_alerte", false))) return false
        p.edit().putBoolean("bk_alerte", true).apply()
        return true
    }

    // ---------- Emplacements ----------

    private fun shelfApp(context: Context): Coffre666.Shelf? =
        context.getExternalFilesDir(null)?.let { Coffre666.FolderShelf(Place.APP.label, it, BASE) }

    private fun shelfDownloads(context: Context): Coffre666.Shelf? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) null else Downloads(context)

    /** Téléchargements : le fichier reste « en attente » (invisible) tant qu'il n'est pas entièrement écrit. */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private class Downloads(private val context: Context) : Coffre666.Shelf {
        override val label = Place.DOWNLOADS.label
        private val resolver = context.contentResolver
        private val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI

        private fun rows(): List<Pair<Long, Coffre666.Slot>> {
            val out = mutableListOf<Pair<Long, Coffre666.Slot>>()
            resolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.SIZE),
                "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?", arrayOf("$BASE%"), null
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    if (Coffre666.isMine(BASE, name)) out += c.getLong(0) to Coffre666.Slot(name, c.getLong(2) * 1000, c.getLong(3))
                }
            }
            return out
        }

        private fun uri(name: String): Uri? = rows().firstOrNull { it.second.name == name }
            ?.let { android.content.ContentUris.withAppendedId(collection, it.first) }

        override fun list(): List<Coffre666.Slot> = rows().map { it.second }
        override fun read(name: String): ByteArray? = runCatching {
            uri(name)?.let { u -> resolver.openInputStream(u)?.use { it.readBytes() } }
        }.getOrNull()

        override fun write(name: String, data: ByteArray): Boolean {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: return false
            val ok = runCatching {
                val fd = resolver.openFileDescriptor(uri, "w") ?: return@runCatching false
                android.os.ParcelFileDescriptor.AutoCloseOutputStream(fd).use { it.write(data); it.fd.sync() }
                val same = resolver.openInputStream(uri)?.use { it.readBytes() }?.contentEquals(data) == true
                same && resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) > 0
            }.getOrDefault(false)
            if (!ok) runCatching { resolver.delete(uri, null, null) }
            return ok
        }

        override fun delete(name: String) { uri(name)?.let { resolver.delete(it, null, null) } }
    }

    // ---------- Retrouver et restaurer ----------

    /** Une sauvegarde valide, et tous les endroits où elle est. */
    data class Found(val copy: Coffre666.Copy, val where: List<Pair<Place, String>>) {
        val places: List<Place> get() = where.map { it.first }.distinct()
    }

    /** Toutes les copies valides, la plus récente d'abord. Lit le disque et le réseau : jamais sur le fil de l'écran. */
    fun versions(context: Context): List<Found> {
        val all = Place.entries.flatMap { p -> runCatching { copiesAt(context, p) }.getOrDefault(emptyList()).map { p to it } }
        return all.groupBy { (_, c) -> if (c.meta.device.isBlank()) "${c.name}|${c.meta.at}|${c.meta.bytes}" else "${c.meta.line}|${c.meta.at}" }
            .values.map { g -> Found(g.first().second, g.map { (p, c) -> p to c.name }) }
            .sortedByDescending { it.copy.meta.at }
    }

    private fun copiesAt(context: Context, place: Place): List<Coffre666.Copy> = when (place) {
        Place.APP -> shelfApp(context)?.copies().orEmpty()
        Place.DOWNLOADS -> shelfDownloads(context)?.copies().orEmpty()
        Place.DISK -> Sauvegarde666.copies(context)
    }

    private fun readAt(context: Context, place: Place, name: String): ByteArray? = when (place) {
        Place.APP -> shelfApp(context)?.read(name)
        Place.DOWNLOADS -> shelfDownloads(context)?.read(name)
        Place.DISK -> Sauvegarde666.read(context, name)
    }

    /** La meilleure copie, tous endroits confondus (jamais celle d'une installation neuve s'il y en a une autre). */
    fun best(context: Context): Found? {
        val v = versions(context)
        return Coffre666.best(v.map { it.copy }, System.currentTimeMillis())?.let { b -> v.first { it.copy === b } }
    }

    /** Restaure cette version ; si un emplacement ne répond plus, essaie le suivant. */
    fun restore(context: Context, found: Found): Boolean =
        found.where.any { (p, name) -> readAt(context, p, name)?.let { restore(context, Coffre666.asStream(it)) } == true }

    /** 31/12 : une sauvegarde d'avant existe alors que cette installation est neuve → à proposer (jamais lancée seule). */
    suspend fun toOffer(context: Context): Found? {
        val now = System.currentTimeMillis()
        val mine = line(context, now)
        if (mine == Coffre666.OLD_LINE) return null
        val born = bornAt(context)
        if (born > 0 && !Coffre666.isFresh(now, born)) return null
        // le disque et l'autre Shield mettent un moment à être trouvés au premier démarrage
        repeat(4) { i ->
            if (i > 0) kotlinx.coroutines.delay(15_000)
            runCatching { if (Sauvegarde666.needsPeer(context)) Lien666.findPeer() }
            val old = versions(context).filter { it.copy.meta.line != mine }
            val diskSeen = old.any { Place.DISK in it.places }
            if (old.isNotEmpty() && (diskSeen || i == 3))
                return Coffre666.best(old.map { it.copy }, System.currentTimeMillis())?.let { b -> old.first { it.copy === b } }
        }
        return null
    }

    /** Remet les fichiers en place puis redémarre 666TV. Renvoie false (rien de changé) si la sauvegarde est abîmée. */
    @Synchronized
    fun restore(context: Context, input: InputStream): Boolean {
        val (_, entries) = Coffre666.open(input.readBytes(), 0L) ?: return false
        val files = Coffre666.targets(entries, roots(context).toMap())
        if (files.isEmpty()) return false
        // la liste des enregistrements est mise à part : elle complètera celle d'ici selon ce qui est vraiment sur le disque
        val recs = if (Record666.enabledHere()) entries[Record666.IN_BACKUP]?.let { mapOf(File(context.filesDir, Record666.RESTORED) to it) }.orEmpty() else emptyMap()
        if (!Coffre666.restoreFiles(files + recs)) return false
        restart(context)
        return true
    }

    private fun restart(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: context.packageManager.getLeanbackLaunchIntentForPackage(context.packageName)
        launch?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (launch != null) runCatching {
            val pi = android.app.PendingIntent.getActivity(
                context, 666, launch,
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_CANCEL_CURRENT
            )
            val am = context.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
            am.set(android.app.AlarmManager.RTC, System.currentTimeMillis() + 800, pi)
        }
        Runtime.getRuntime().exit(0)
    }
}
