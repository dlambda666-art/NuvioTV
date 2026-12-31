package com.nuvio.tv.core.tools

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * 666TVF (11/11) : la « Mémoire 666 ».
 *  - ce que chaque Shield apprend (groupes VF, fichiers menteurs, titres VF vérifiés) est partagé avec
 *    l'autre, sur le réseau de la maison seulement, toutes les 6 h ;
 *  - une copie part chaque nuit sur la clé USB d'en bas (repart si la Shield est réinitialisée) ;
 *  - la Shield du haut voit et lit les enregistrements d'en bas.
 * Jamais de clé, de jeton debrid ni d'adresse de config : l'adresse d'origine des enregistrements
 * est retirée avant de partir.
 */
object Memoire666 {
    const val FILE = "666tv_memoire.json"

    fun export(context: Context): JSONObject = JSONObject()
        .put("v", 1)
        .put("from", Build.DEVICE)
        .put("at", System.currentTimeMillis())
        .put("groups", Groups666.exportJson())
        .put("nofrench", JSONArray(NoFrench666.exportList(context)))
        .put("vf", VfCheck666.exportVf())
        // 16/12 (Super Frank) : un seul cerveau (génériques appris, heures habituelles, cavaliers qui marchent)
        .put("cerveau", Cerveau666.exportJson(context))

    data class Merge(val groups: Int, val liars: Int, val vf: Int) {
        val text: String get() = "$groups groupe(s), $liars fichier(s) menteur(s), $vf titre(s) VF"
    }

    fun import(context: Context, json: JSONObject): Merge {
        val g = json.optJSONObject("groups")?.let { Groups666.importJson(it) } ?: 0
        val arr = json.optJSONArray("nofrench")
        val l = if (arr == null) 0 else NoFrench666.importList(context, (0 until arr.length()).map { arr.optString(it) })
        val v = json.optJSONObject("vf")?.let { VfCheck666.importVf(it) } ?: 0
        json.optJSONObject("cerveau")?.let { Cerveau666.importJson(context, it) }
        return Merge(g, l, v)
    }

    /**
     * Copie sur la clé USB (Shield du bas). Null si pas de clé, ou si rien n'a été écrit.
     * 31/12 (lot 1) : une installation neuve n'écrase jamais la copie d'avant. Elle la met d'abord à l'abri, la reprend,
     * et n'écrit que si tout ce que la copie savait est bien dans la nouvelle. Écrite à côté, puis remplacée.
     */
    @Synchronized
    fun saveToUsb(context: Context): File? = runCatching {
        val place = Record666.place(context)?.takeIf { it.usb } ?: return null
        val f = File(place.dir, FILE)
        val p = context.getSharedPreferences("666tv_outils", Context.MODE_PRIVATE)
        val old = Registre666.read(f, ::readable).text?.let { JSONObject(it) }
        val fresh = Backup666.isNewInstall(context) && !p.getBoolean("mem_reprise", false)
        if (old != null && fresh) {
            if (!keepAside(f, old)) return null
            import(context, old)
        }
        val now = export(context)
        if (old != null) {
            if (fresh && !covers(now, old)) { Log.w("Memoire666", "copie du disque gardée : reprise incomplète"); return null }
            // une mémoire devenue bien plus petite (réglages perdus) : l'ancienne est mise à l'abri avant
            if (!fresh && knows(now) * 2 < knows(old) && !keepAside(f, old)) return null
        }
        Registre666.write(f, now.toString(), ::readable)
        if (readBack(f) != now.toString()) return null
        if (fresh) p.edit().putBoolean("mem_reprise", true).apply()
        f
    }.getOrNull()

    private fun readBack(f: File): String? = runCatching { f.readText() }.getOrNull()

    /** Règle pure (testée) : une copie de mémoire lisible. */
    fun readable(text: String): Boolean = runCatching { JSONObject(text).has("groups") }.getOrDefault(false)

    private fun keys(o: JSONObject, k: String): Set<String> = o.optJSONObject(k)?.keys()?.asSequence()?.toSet().orEmpty()

    /** Règle pure (testée) : combien de choses apprises. */
    fun knows(o: JSONObject): Int = keys(o, "groups").size + keys(o, "vf").size + (o.optJSONArray("nofrench")?.length() ?: 0) +
        (o.optJSONObject("cerveau")?.optJSONObject("intros")?.length() ?: 0)

    /** Règle pure (testée) : [now] sait tout ce que [old] savait (groupes, titres VF, génériques). */
    fun covers(now: JSONObject, old: JSONObject): Boolean {
        fun brain(o: JSONObject) = o.optJSONObject("cerveau")?.let { keys(it, "intros") }.orEmpty()
        return keys(now, "groups").containsAll(keys(old, "groups")) && keys(now, "vf").containsAll(keys(old, "vf")) && brain(now).containsAll(brain(old))
    }

    /** Garde la copie d'avant dans « 666tv_memoire.ancienne.json ». Une plus riche déjà gardée n'est pas remplacée. */
    private fun keepAside(f: File, old: JSONObject): Boolean {
        val aside = File(f.parentFile, "666tv_memoire.ancienne.json")
        val kept = Registre666.read(aside, ::readable).text?.let { JSONObject(it) }
        if (kept != null && knows(kept) >= knows(old)) return true
        Registre666.write(aside, old.toString(), ::readable)
        return readBack(aside) == old.toString()
    }

    fun usbCopy(context: Context): File? = runCatching {
        Record666.place(context)?.takeIf { it.usb }?.let { File(it.dir, FILE) }?.takeIf { it.exists() }
    }.getOrNull()

    fun restoreFromUsb(context: Context): Merge? = runCatching {
        val f = usbCopy(context) ?: return null
        import(context, JSONObject(Registre666.read(f, ::readable).text ?: return null))
    }.getOrNull()
}

object Lien666 {
    private const val TAG = "Lien666"
    const val PORT = 8666
    const val SERVICE_TYPE = "_six66lien._tcp."
    private const val PREFS = "666tv_lien"

    data class Peer(val name: String, val host: String, val port: Int) {
        val base: String get() = "http://${if (host.contains(':')) "[$host]" else host}:$port"
    }

    /** Un film est en cours sur cette Shield (on n'y installe rien à ce moment-là). */
    @Volatile var playing: Boolean = false

    /**
     * 11/12 (David : « la mise à jour a arrêté le téléfilm de Noël de Madame ») : pour l'autre Shield qui veut nous
     * mettre à jour, « un film tourne » ne se limite plus au lecteur de Frank : n'importe quel son en cours (RTL play,
     * TF1+, YouTube, un enregistrement…) ou un battement récent du lecteur suffit à repousser la mise à jour.
     */
    fun busyWatching666(context: android.content.Context): Boolean {
        if (playing) return true
        val audio = runCatching {
            (context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager).isMusicActive
        }.getOrDefault(false)
        if (audio) return true
        val beat = com.nuvio.tv.core.wake.Rescue666.lastBeat(context)
        return beat > 0 && System.currentTimeMillis() - beat < 30_000L
    }

    @Volatile var peer: Peer? = null
        private set
    @Volatile private var started = false
    private var server: Server? = null
    private var appCtx: Context? = null
    private var nsdManager: NsdManager? = null
    private var regListener: NsdManager.RegistrationListener? = null
    private var discListener: NsdManager.DiscoveryListener? = null

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        appCtx = app
        // dernière adresse connue (si la découverte tarde)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("peer", null)?.split('|')?.takeIf { it.size == 3 }?.let {
            peer = Peer(it[0], it[1], it[2].toIntOrNull() ?: PORT)
        }
        runCatching { server = Server(app).also { it.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true) } }
            .onFailure { Log.w(TAG, "serveur : ${it.message}") }
        runCatching { nsd(app) }.onFailure { Log.w(TAG, "nsd : ${it.message}") }
    }

    /**
     * Modem relancé, wifi coupé : les adresses changent et l'annonce sur le réseau se perd.
     * On réannonce et on recherche l'autre Shield, puis on attend un peu qu'elle réponde.
     */
    private suspend fun rediscover() {
        val app = appCtx ?: return
        val nsd = nsdManager
        if (nsd != null) {
            regListener?.let { runCatching { nsd.unregisterService(it) } }
            discListener?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        }
        runCatching { nsd(app) }
        kotlinx.coroutines.delay(8_000)
    }

    @Suppress("DEPRECATION")
    private fun nsd(app: Context) {
        val nsd = app.getSystemService(Context.NSD_SERVICE) as NsdManager
        nsdManager = nsd
        var own: String? = null
        val reg = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) { own = info.serviceName }
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        regListener = reg
        nsd.registerService(NsdServiceInfo().apply {
            serviceName = "666TV-" + Build.DEVICE
            serviceType = SERVICE_TYPE
            port = PORT
        }, NsdManager.PROTOCOL_DNS_SD, reg)
        val disc = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                if (info.serviceName == own || info.serviceName == "666TV-" + Build.DEVICE) return
                runCatching {
                    nsd.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            val host = info.host?.hostAddress ?: return
                            val p = Peer(info.serviceName, host, info.port)
                            peer = p
                            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("peer", "${p.name}|${p.host}|${p.port}").apply()
                        }
                    })
                }
            }
        }
        discListener = disc
        nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, disc)
    }

    private fun get(url: String, timeoutMs: Int = 8_000): String? = runCatching {
        (URL(url).openConnection() as HttpURLConnection).run {
            connectTimeout = timeoutMs; readTimeout = timeoutMs
            try { if (responseCode == 200) inputStream.bufferedReader().readText() else null } finally { disconnect() }
        }
    }.getOrNull()

    /** Demande à l'autre Shield ; si elle ne répond plus (modem relancé…), on la recherche et on réessaie. */
    private suspend fun fetch(path: String): String? {
        peer?.let { p -> get(p.base + path)?.let { return it } }
        rediscover()
        peer?.let { p -> get(p.base + path)?.let { return it } }
        // 16/11 : Shield du haut passée en WiFi → la recherche automatique (mDNS) ne passe plus entre le
        // WiFi et le câble. On la cherche alors adresse par adresse sur le réseau de la maison.
        scanSubnet() ?: return null
        return peer?.let { p -> get(p.base + path) }
    }

    /** 31/12 : l'autre Shield, en la cherchant si besoin (installation neuve : elle n'est pas encore connue). */
    suspend fun findPeer(): Peer? = withContext(Dispatchers.IO) { fetch("/version"); peer }

    @Volatile private var lastScanAt = 0L

    /**
     * Règle pure (testée) : les adresses à essayer sur le réseau de la maison (même /24 que cette Shield),
     * la dernière adresse connue de l'autre Shield en premier, sans la nôtre.
     */
    fun subnetCandidates(ownIp: String, preferred: String?): List<String> {
        val parts = ownIp.split('.')
        if (parts.size != 4 || parts.any { it.toIntOrNull() == null }) return emptyList()
        val prefix = parts.take(3).joinToString(".")
        val all = (1..254).map { "$prefix.$it" }.filter { it != ownIp }
        val first = preferred?.takeIf { it in all }
        return if (first != null) listOf(first) + (all - first) else all
    }

    /** 22/11 : l'adresse de cette Shield sur le réseau de la maison (pour le QR code du rapport). */
    fun ownIp(context: Context): String? = ownIpv4(context.applicationContext)

    /**
     * 28/11 (David : le Rapport du haut ne s'ouvrait pas, adresse 10.2.0.2) : un VPN resté actif devient le
     * réseau « principal » ; on prenait alors l'adresse du tunnel, injoignable depuis la maison (ni Rapport
     * sur le téléphone, ni l'autre Shield). On prend toujours l'adresse du WiFi / du câble de la maison.
     */
    private fun ownIpv4(app: Context): String? = runCatching {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        fun v4(n: android.net.Network?): String? = cm.getLinkProperties(n)?.linkAddresses
            ?.map { it.address }?.firstOrNull { it is java.net.Inet4Address && !it.isLoopbackAddress }?.hostAddress
        @Suppress("DEPRECATION")
        val home = cm.allNetworks.firstOrNull { n ->
            val caps = cm.getNetworkCapabilities(n) ?: return@firstOrNull false
            !caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) &&
                (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) ||
                    caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) && v4(n) != null
        }
        v4(home) ?: v4(cm.activeNetwork)
    }.getOrNull()

    /** Cherche l'autre Shield FrankenStream sur le réseau (une fois toutes les 2 min au plus). */
    private suspend fun scanSubnet(): Peer? = withContext(Dispatchers.IO) {
        val app = appCtx ?: return@withContext null
        val now = System.currentTimeMillis()
        if (now - lastScanAt < 120_000L) return@withContext null
        lastScanAt = now
        val own = ownIpv4(app) ?: return@withContext null
        val candidates = subnetCandidates(own, peer?.host)
        for (chunk in candidates.chunked(32)) {
            val found = kotlinx.coroutines.coroutineScope {
                chunk.map { ip ->
                    async {
                        val raw = get("http://$ip:$PORT/version", timeoutMs = 800) ?: return@async null
                        runCatching { JSONObject(raw) }.getOrNull()?.takeIf { it.has("code") }?.let { j ->
                            Peer("666TV-" + j.optString("device").ifBlank { "autre" }, ip, PORT)
                        }
                    }
                }.awaitAll().firstOrNull { it != null }
            }
            if (found != null) {
                peer = found
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("peer", "${found.name}|${found.host}|${found.port}").apply()
                Log.i(TAG, "autre Shield retrouvée par balayage : ${found.host}")
                return@withContext found
            }
        }
        null
    }

    /** Échange avec l'autre Shield. Null si elle ne répond pas. */
    suspend fun syncNow(context: Context): Memoire666.Merge? = withContext(Dispatchers.IO) {
        val raw = fetch("/memoire") ?: return@withContext null
        val m = runCatching { Memoire666.import(context, JSONObject(raw)) }.getOrNull() ?: return@withContext null
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("sync_at", System.currentTimeMillis()).putString("sync_text", m.text).putBoolean("silent_alerted", false).apply()
        m
    }

    fun lastSync(context: Context): Pair<Long, String?> = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .let { it.getLong("sync_at", 0L) to it.getString("sync_text", null) }

    /** Règle pure (testée) : plus d'échange depuis 3 jours alors qu'il y en a déjà eu → la cloche, une fois. */
    fun silentTooLong(lastSyncAt: Long, alerted: Boolean, now: Long): Boolean =
        lastSyncAt > 0 && !alerted && now - lastSyncAt > 3 * 24 * 3600_000L

    /** Vrai une seule fois par silence ; réarmé au prochain échange réussi. */
    fun takeSilentAlert(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!silentTooLong(p.getLong("sync_at", 0L), p.getBoolean("silent_alerted", false), now)) return false
        p.edit().putBoolean("silent_alerted", true).apply()
        return true
    }

    data class PeerVersion(val code: Long, val name: String, val playing: Boolean)

    suspend fun peerVersion(): PeerVersion? = withContext(Dispatchers.IO) {
        val raw = fetch("/version") ?: return@withContext null
        runCatching { JSONObject(raw).let { PeerVersion(it.getLong("code"), it.optString("name"), it.optBoolean("playing")) } }.getOrNull()
    }

    /** Les enregistrements prêts de l'autre Shield. Null si elle ne répond pas (26/11 : à distinguer de « rien de prêt »). */
    suspend fun remoteRecs(): List<Record666.Rec>? = withContext(Dispatchers.IO) {
        val raw = fetch("/recs") ?: return@withContext null
        runCatching { Record666.fromJson(JSONArray(raw)) }.getOrNull()
    }

    /** 16/11 : le journal des coupures de l'autre Shield (heures seulement). Null si elle ne répond pas. */
    suspend fun remoteNetLog(): List<Net666.Entry>? = withContext(Dispatchers.IO) {
        val raw = fetch("/netlog") ?: return@withContext null
        Net666.fromJson(raw)
    }

    fun recUrl(id: String): String? = peer?.let { it.base + "/rec/" + java.net.URLEncoder.encode(id, "UTF-8") }

    /** 30/12 : un saut de générique fait ici est aussi appris par l'autre Shield (en arrière-plan). */
    fun sendIntro(series: String, fromS: Double, toS: Double) {
        kotlin.concurrent.thread(isDaemon = true) {
            runCatching {
                kotlinx.coroutines.runBlocking {
                    fetch("/introadd?s=" + java.net.URLEncoder.encode(series, "UTF-8") + "&a=" + fromS + "&b=" + toS)
                }
            }
        }
    }

    /** 29/12 (David) : effacer depuis la Shield du haut un enregistrement terminé du disque d'en bas. */
    suspend fun remoteDelete(id: String): Boolean = withContext(Dispatchers.IO) {
        fetch("/recdel/" + java.net.URLEncoder.encode(id, "UTF-8")) == "ok"
    }

    /** Règle pure (testée) : en-tête Range « bytes=a-b » → (début, fin incluse), ou null. */
    fun range(header: String?, size: Long): Pair<Long, Long>? {
        val m = Regex("""bytes=(\d*)-(\d*)""").find(header ?: return null) ?: return null
        val a = m.groupValues[1]; val b = m.groupValues[2]
        val (start, end) = when {
            a.isEmpty() && b.isNotEmpty() -> (size - b.toLong()).coerceAtLeast(0) to size - 1
            a.isNotEmpty() -> a.toLong() to (b.toLongOrNull()?.coerceAtMost(size - 1) ?: (size - 1))
            else -> return null
        }
        return if (start in 0..end && end < size) start to end else null
    }

    private class Server(private val app: Context) : NanoHTTPD(PORT) {
        override fun serve(session: IHTTPSession): Response = runCatching {
            // 01/12 : la clé du Docteur Frank se colle depuis le téléphone (seul POST accepté)
            if (session.method == Method.POST && session.uri == Docteur666.PATH) {
                val files = HashMap<String, String>()
                runCatching { session.parseBody(files) }
                val key = session.parameters["cle"]?.firstOrNull().orEmpty().trim()
                val relayed = session.parameters["relais"]?.firstOrNull() == "1"
                val gh = session.parameters["gh_token"]?.firstOrNull().orEmpty().trim()
                val msg = when {
                    // 02/12 : la clé GitHub « tickets » du réparateur (étage 2)
                    gh.isNotEmpty() -> when {
                        !Docteur666.looksLikeGithubToken(gh) -> "Ce n'est pas une clé GitHub (elle commence par github_pat_)."
                        else -> {
                            Docteur666.setGithubToken(app, gh)
                            val other = if (!relayed) peer?.let { p -> Docteur666.forwardGithubToPeer(p.base, gh) } else null
                            "Réparateur branché sur cette Shield" + when (other) { true -> " et sur l'autre."; false -> ". L'autre Shield n'a pas répondu : ouvre sa page /docteur."; null -> "." }
                        }
                    }
                    !Docteur666.looksLikeKey(key) -> "Ce n'est pas une clé Claude (elle commence par sk-ant-)."
                    else -> {
                        Docteur666.setKey(app, key)
                        val other = if (!relayed) peer?.let { p -> Docteur666.forwardToPeer(p.base, key) } else null
                        "Clé enregistrée sur cette Shield" + when (other) { true -> " et sur l'autre."; false -> ". L'autre Shield n'a pas répondu : ouvre sa page /docteur."; null -> "." }
                    }
                }
                return@runCatching newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", Docteur666.page(app, msg))
                    .apply { addHeader("Cache-Control", "no-store") }
            }
            // 16/12 (Super Frank) : la Shield du haut dépose sa sauvegarde de la nuit sur le disque d'en bas (seulement elle)
            if (session.method == Method.POST && session.uri == "/sauvegarde") {
                if (!Coffre666.sameHost(peer?.host, session.remoteIpAddress)) return@runCatching notFound()
                val len = session.headers["content-length"]?.toLongOrNull() ?: return@runCatching notFound()
                if (len <= 0 || len > Sauvegarde666.MAX_BYTES) return@runCatching notFound()
                val data = ByteArray(len.toInt())
                var off = 0
                while (off < data.size) { val n = session.inputStream.read(data, off, data.size - off); if (n < 0) break; off += n }
                val done = if (off == data.size) Sauvegarde666.writeOnDisk(app, session.parameters["d"]?.firstOrNull().orEmpty(), data) else Coffre666.Outcome.Failed("reçue en partie")
                // 31/12 : l'empreinte de ce qui a vraiment été relu sur le disque, pas un simple « ok »
                return@runCatching when (done) {
                    null -> newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "non pas de disque branché en bas")
                    is Coffre666.Outcome.Ok -> newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "ok " + Coffre666.sha(data))
                    is Coffre666.Outcome.Failed -> newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "non " + done.why)
                }
            }
            if (session.method != Method.GET) return@runCatching notFound()
            val uri = session.uri
            // 16/12 : la sauvegarde d'une Shield, rendue à elle seule (après une réinitialisation)
            if (uri == "/sauvegarde") {
                if (!Coffre666.sameHost(peer?.host, session.remoteIpAddress)) return@runCatching notFound()
                val f = Sauvegarde666.diskFile(app, session.parameters["d"]?.firstOrNull().orEmpty(), session.parameters["n"]?.firstOrNull())
                    ?: return@runCatching notFound()
                return@runCatching newFixedLengthResponse(Response.Status.OK, "application/zip", FileInputStream(f), f.length())
            }
            // 31/12 : les versions gardées pour cette Shield (dates seulement), rendues à elle seule
            if (uri == "/sauvegardes") {
                if (!Coffre666.sameHost(peer?.host, session.remoteIpAddress)) return@runCatching notFound()
                return@runCatching newFixedLengthResponse(Response.Status.OK, "application/json",
                    Sauvegarde666.listJson(app, session.parameters["d"]?.firstOrNull().orEmpty()).toString())
            }
            when {
                // 12/11 : quelle version tourne ici (et un film est-il en cours ?) — pour Maj666
                // 13/12 : l'autre Shield va s'installer elle-même → on la redémarre en douceur une fois installée
                uri == "/surveille-moi" -> {
                    val c = session.parameters["c"]?.firstOrNull()?.toLongOrNull()
                    val from = session.remoteIpAddress.orEmpty()
                    val p = peer
                    if (p == null || c == null || from.removePrefix("::ffff:") != p.host.removePrefix("::ffff:"))
                        newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "non")
                    else {
                        Maj666.watchPeerSelfInstall(app, p, c)
                        newFixedLengthResponse(Response.Status.OK, "text/plain", "ok")
                    }
                }
                uri == "/version" -> newFixedLengthResponse(Response.Status.OK, "application/json",
                    JSONObject().put("code", Maj666.myCode(app)).put("name", Maj666.myName(app)).put("playing", busyWatching666(app)).put("device", Build.DEVICE).toString())
                // 16/11 : journal des coupures réseau (heures et durées seulement)
                uri == "/netlog" -> newFixedLengthResponse(Response.Status.OK, "application/json", Net666.export(app))
                // 22/11 : le « Rapport pour Claude » (texte filtré : ni clé, ni token, ni lien de config)
                // 27/11 : jamais gardé en cache par le téléphone (le rapport est refait à chaque ouverture)
                // 16/12 (Super Frank) : un seul Rapport : celui de cette Shield + celui de l'autre (demandé en même temps)
                uri == "/rapport.txt" -> newFixedLengthResponse(Response.Status.OK, "text/plain; charset=utf-8", Rapport666.build(app))
                uri == Rapport666.PATH -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", Rapport666.page(bothReports666(app)))
                    .apply {
                        addHeader("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0")
                        addHeader("Pragma", "no-cache")
                        addHeader("Expires", "0")
                    }
                uri == Docteur666.PATH -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", Docteur666.page(app))
                    .apply { addHeader("Cache-Control", "no-store") }
                uri == "/memoire" -> newFixedLengthResponse(Response.Status.OK, "application/json", Memoire666.export(app).toString())
                uri == "/recs" -> {
                    // l'adresse d'origine (lien debrid) et ses en-têtes ne quittent jamais la Shield
                    // 26/11 : serveur démarré sans l'écran de Frank (appli relancée par Android) → la liste doit être chargée
                    if (Record666.enabledHere()) Record666.init(app)
                    val list = if (Record666.enabledHere()) Record666.ready().map { it.copy(url = "", headers = emptyMap()) } else emptyList()
                    newFixedLengthResponse(Response.Status.OK, "application/json", Record666.toJson(list).toString())
                }
                // 30/12 : saut de générique vu sur l'autre Shield
                uri == "/introadd" -> {
                    val q = session.parameters
                    val series = q["s"]?.firstOrNull()
                    val a = q["a"]?.firstOrNull()?.toDoubleOrNull()
                    val b = q["b"]?.firstOrNull()?.toDoubleOrNull()
                    if (series != null && a != null && b != null) Cerveau666.noteIntroSkip(app, series, a, b, relay = false)
                    newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "ok")
                }
                // 29/12 : la Shield du haut efface un enregistrement terminé (jamais un en cours)
                uri.startsWith("/recdel/") -> {
                    val id = java.net.URLDecoder.decode(uri.removePrefix("/recdel/"), "UTF-8")
                    if (Record666.enabledHere()) Record666.init(app)
                    val rec = Record666.ready().firstOrNull { it.id == id } ?: return@runCatching notFound()
                    Record666.delete(app, rec.id)
                    newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, "ok")
                }
                uri.startsWith("/rec/") -> {
                    val id = java.net.URLDecoder.decode(uri.removePrefix("/rec/"), "UTF-8")
                    val rec = Record666.ready().firstOrNull { it.id == id } ?: return@runCatching notFound()
                    file(rec.file, session.headers["range"])
                }
                else -> notFound()
            }
        }.getOrElse { newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "erreur") }

        private fun bothReports666(app: Context): String {
            var other: String? = null
            val p = peer
            val t = p?.let { kotlin.concurrent.thread { other = get(it.base + "/rapport.txt", 45_000) } }
            val mine = Rapport666.build(app)
            runCatching { t?.join(50_000) }
            return Rapport666.joinBoth(mine, other, p != null)
        }

        private fun notFound() = newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")

        private fun file(f: File, rangeHeader: String?): Response {
            val size = f.length()
            val mime = if (f.name.endsWith(".mp4", true)) "video/mp4" else "video/x-matroska"
            val r = range(rangeHeader, size)
            return if (r == null) {
                newFixedLengthResponse(Response.Status.OK, mime, FileInputStream(f), size).apply { addHeader("Accept-Ranges", "bytes") }
            } else {
                val (start, end) = r
                val input = FileInputStream(f).apply { skip(start) }
                newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, mime, input, end - start + 1).apply {
                    addHeader("Accept-Ranges", "bytes")
                    addHeader("Content-Range", "bytes $start-$end/$size")
                }
            }
        }
    }
}

/**
 * 16/12 (Super Frank, David) : la sauvegarde de chaque nuit (réglages, cerveau, mémoire, plugins) part aussi sur le
 * disque de 4 To de la Shield du bas, dans « Sauvegardes ». Celle du haut lui envoie la sienne par le réseau de la
 * maison. Si une Shield est réinitialisée, « Restaurer la dernière sauvegarde » la retrouve là. Rien ne sort de la maison.
 * 31/12 (lot 1) : 7 versions par Shield, chacune relue après écriture ; la réponse de l'autre Shield est vérifiée.
 * Reste compatible avec une autre Shield pas encore à jour (un seul fichier « frank-<Shield>.zip »).
 */
object Sauvegarde666 {
    const val MAX_BYTES = 40L * 1024 * 1024
    private const val DIR = "Sauvegardes"

    /** Règle pure (testée) : début du nom des fichiers d'une Shield. */
    fun baseName(device: String): String? =
        device.replace(Regex("[^A-Za-z0-9_-]"), "").take(40).takeIf { it.isNotBlank() }?.let { "frank-$it" }

    /** Règle pure (testée) : nom de fichier sûr pour une Shield (ancien nom, sans date). */
    fun fileName(device: String): String? = baseName(device)?.let { "$it.zip" }

    private fun dir(context: Context): File? = Record666.place(context)?.takeIf { it.usb }?.let { File(it.dir, DIR) }

    private fun shelf(context: Context, device: String): Coffre666.Shelf? {
        val d = dir(context) ?: return null
        return Coffre666.FolderShelf("Disque", d, baseName(device) ?: return null)
    }

    /** Le fichier demandé, ou la meilleure copie de cette Shield. */
    fun diskFile(context: Context, device: String, name: String? = null): File? {
        val s = shelf(context, device) ?: return null
        val n = name?.takeIf { w -> s.list().any { it.name == w } }
            ?: (if (name == null) Coffre666.best(s.copies(), System.currentTimeMillis())?.name else null) ?: return null
        return File(dir(context) ?: return null, n).takeIf { it.isFile }
    }

    fun listJson(context: Context, device: String): JSONArray = JSONArray().apply {
        shelf(context, device)?.copies().orEmpty().forEach { c ->
            put(Coffre666.toJson(c.meta).put("n", c.name).put("t", c.slot.time).put("size", c.slot.size))
        }
    }

    /** Null = pas de disque branché ici. */
    @Synchronized
    fun writeOnDisk(context: Context, device: String, data: ByteArray, now: Long = System.currentTimeMillis()): Coffre666.Outcome? {
        val s = shelf(context, device) ?: return null
        return Coffre666.store(s, baseName(device)!!, data, Backup666.KEEP_DISK, now)
    }

    fun needsPeer(context: Context): Boolean = dir(context) == null

    private fun url(p: Lien666.Peer, path: String, extra: String = "") =
        URL(p.base + path + "?d=" + java.net.URLEncoder.encode(Build.DEVICE, "UTF-8") + extra)

    /** Après la sauvegarde de la nuit : sur le disque (en bas) ou envoyée à la Shield du bas (en haut). */
    fun afterBackup(context: Context, data: ByteArray, now: Long): Pair<Backup666.State, String> {
        when (val o = writeOnDisk(context, Build.DEVICE, data, now)) {
            is Coffre666.Outcome.Ok -> return Backup666.State.OK to o.name
            is Coffre666.Outcome.Failed -> return Backup666.State.FAILED to o.why
            null -> Unit
        }
        if (data.size > MAX_BYTES) return Backup666.State.FAILED to "trop grosse pour être envoyée"
        val p = Lien666.peer ?: return Backup666.State.ABSENT to "pas de disque ici, autre Shield pas trouvée"
        return runCatching { send(p, data) }.getOrElse { Backup666.State.FAILED to "l'autre Shield n'a pas répondu ou a coupé" }
    }

    private fun send(p: Lien666.Peer, data: ByteArray): Pair<Backup666.State, String> {
        val c = url(p, "/sauvegarde").openConnection() as HttpURLConnection
        val (code, text) = try {
            c.connectTimeout = 8_000; c.readTimeout = 60_000
            c.requestMethod = "POST"; c.doOutput = true
            c.setFixedLengthStreamingMode(data.size)
            c.setRequestProperty("Content-Type", "application/zip")
            c.outputStream.use { it.write(data) }
            val code = c.responseCode
            code to runCatching { (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty().trim()
        } finally { c.disconnect() }
        val sha = Coffre666.sha(data)
        return when {
            code == 200 && text == "ok $sha" -> Backup666.State.OK to "vérifiée par l'autre Shield"
            // autre Shield pas encore à jour : elle dit seulement « ok » → on relit ce qu'elle a gardé
            code == 200 && text == "ok" ->
                if (download(url(p, "/sauvegarde"))?.let { Coffre666.sha(it) } == sha) Backup666.State.OK to "relue sur l'autre Shield"
                else Backup666.State.FAILED to "copie relue différente"
            code == 404 -> Backup666.State.FAILED to "refusée par l'autre Shield"
            text.startsWith("non ") -> Backup666.State.FAILED to text.removePrefix("non ").take(80)
            else -> Backup666.State.FAILED to "refusée par l'autre Shield (code $code)"
        }
    }

    private fun download(u: URL): ByteArray? = runCatching {
        val c = u.openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000; c.readTimeout = 60_000
            if (c.responseCode != 200) null else c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }.getOrNull()

    /** Les copies de cette Shield gardées sur le disque d'en bas (ici, ou par le réseau). */
    fun copies(context: Context): List<Coffre666.Copy> {
        shelf(context, Build.DEVICE)?.let { return it.copies() }
        val p = Lien666.peer ?: return emptyList()
        download(url(p, "/sauvegardes"))?.let { raw ->
            runCatching {
                val a = JSONArray(String(raw))
                (0 until a.length()).map { i ->
                    val o = a.getJSONObject(i)
                    Coffre666.Copy(Coffre666.Slot(o.getString("n"), o.optLong("t"), o.optLong("size")), Coffre666.metaFromJson(o))
                }
            }.getOrNull()?.let { return it }
        }
        // autre Shield pas encore à jour : une seule copie, sans date connue
        val name = fileName(Build.DEVICE) ?: return emptyList()
        val data = download(url(p, "/sauvegarde")) ?: return emptyList()
        return listOfNotNull(Coffre666.inspect(data, 0L)?.let { Coffre666.Copy(Coffre666.Slot(name, it.at, data.size.toLong()), it) })
    }

    fun read(context: Context, name: String): ByteArray? {
        shelf(context, Build.DEVICE)?.let { return it.read(name) }
        val p = Lien666.peer ?: return null
        // une Shield pas à jour ignore « n » et rend sa seule copie
        return download(url(p, "/sauvegarde", "&n=" + java.net.URLEncoder.encode(name, "UTF-8")))
    }
}
