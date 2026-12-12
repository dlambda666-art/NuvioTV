package com.nuvio.tv.core.tools

import android.content.Context
import android.os.Build
import dadb.AdbKeyPair
import dadb.Dadb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 666TVF (12/11) : une Shield à jour installe elle-même la nouvelle version sur l'autre, par le réseau
 * de la maison (« débogage réseau » activé une fois sur l'autre Shield, et la demande acceptée une fois
 * sur sa TV). Rien ne sort de la maison ; l'APK envoyé est celui qui tourne ici (même signature).
 * Jamais pendant un film sur l'autre Shield.
 */
object Maj666 {
    private const val ADB_PORT = 5555
    private const val PREFS = "666tv_maj"

    @Suppress("DEPRECATION")
    fun myCode(context: Context): Long = runCatching {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
    }.getOrDefault(0L)

    fun myName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    /** Règle pure (testée) : faut-il envoyer notre version à l'autre Shield maintenant ? */
    fun shouldPush(mine: Long, theirs: Long, theirPlaying: Boolean, lastTriedCode: Long, lastTriedAt: Long, now: Long): Boolean =
        mine > theirs && !theirPlaying && !(lastTriedCode == mine && now - lastTriedAt < 3 * 3600_000L)

    /** Règle pure (testée) : l'APK qui convient à l'autre Shield (64 bits si elle sait, sinon 32 bits). */
    fun pickAbi(theirAbis: List<String>): String? = when {
        "arm64-v8a" in theirAbis -> "arm64-v8a"
        "armeabi-v7a" in theirAbis -> "armeabi-v7a"
        else -> null
    }

    /** L'APK qui tourne ici : 64 ou 32 bits (d'après ses bibliothèques). */
    fun myAbi(context: Context): String =
        if (context.applicationInfo.nativeLibraryDir.orEmpty().trimEnd('/').endsWith("arm64")) "arm64-v8a" else "armeabi-v7a"

    /** Même version, autre ABI : téléchargée depuis la publication GitHub de 666TV (gardée en cache). */
    private fun download(context: Context, version: String, abi: String): File {
        val name = "666TV-$version-$abi-release.apk"
        val out = File(context.cacheDir, "maj666/$name")
        if (out.exists() && out.length() > 1_000_000L) return out
        out.parentFile?.mkdirs()
        context.cacheDir.resolve("maj666").listFiles()?.filter { it.name != name }?.forEach { it.delete() }
        val url = java.net.URL("https://github.com/dlambda666-art/NuvioTV/releases/download/v$version/$name")
        val c = (url.openConnection() as java.net.HttpURLConnection).apply {
            instanceFollowRedirects = true; connectTimeout = 15_000; readTimeout = 60_000
        }
        try {
            if (c.responseCode !in 200..299) throw java.io.IOException("APK $abi introuvable (HTTP ${c.responseCode})")
            val tmp = File(out.path + ".part")
            c.inputStream.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
            if (!tmp.renameTo(out)) throw java.io.IOException("APK $abi : enregistrement impossible")
        } finally { c.disconnect() }
        return out
    }

    private fun keyPair(context: Context): AdbKeyPair {
        val dir = File(context.filesDir, "adb666").apply { mkdirs() }
        val priv = File(dir, "adbkey"); val pub = File(dir, "adbkey.pub")
        if (!priv.exists() || !pub.exists()) AdbKeyPair.generate(priv, pub)
        return AdbKeyPair.read(priv, pub)
    }

    /**
     * 11/12 (David : « les pubs de lancement de RTL play figent ; vider le cache a fonctionné ; fais-le en auto ») :
     * avant d'ouvrir RTL play (ou TF1+) depuis Stream Cell, Frank parle à SA PROPRE Shield par le débogage réseau
     * (déjà allumé pour les mises à jour) : il arrête l'appli, efface son cache et le cache des applis. La première
     * fois, la TV demande « Autoriser le débogage » : cocher « Toujours autoriser ». Rien ne marche → on ouvre quand même.
     */
    /**
     * 11/12 : une commande sur SA PROPRE Shield par le débogage réseau, avec un délai maximum (si la TV attend
     * encore « Autoriser le débogage », on n'attend pas). Null = pas possible.
     */
    fun selfShell(context: Context, cmd: String, timeoutMs: Long = 6_000L): String? {
        var result: String? = null
        val t = Thread {
            result = runCatching {
                Dadb.create("127.0.0.1", ADB_PORT, keyPair(context)).use { d -> d.shell(cmd).allOutput }
            }.getOrNull()
        }.apply { isDaemon = true; start() }
        t.join(timeoutMs)
        return result
    }

    /**
     * 11/12 (Rapports de David : 3 gels sur 3 quand la Shield s'installe elle-même avec la fenêtre de
     * confirmation ; 0 gel quand l'autre Shield l'installe par le débogage réseau) : la Shield s'installe
     * maintenant elle-même par le même chemin que celui qui marche, sans fenêtre. False = pas possible.
     */
    fun selfInstall(context: Context, apk: File, timeoutMs: Long = 180_000L): Boolean {
        // la TV peut d'abord demander « Autoriser le débogage » : 25 s pour accepter, sinon la fenêtre habituelle
        if (selfShell(context, "echo ok", 25_000L)?.contains("ok") != true) return false
        var ok = false
        val t = Thread {
            ok = runCatching { Dadb.create("127.0.0.1", ADB_PORT, keyPair(context)).use { d -> d.install(apk) }; true }.getOrDefault(false)
        }.apply { isDaemon = true; start() }
        t.join(timeoutMs)
        return ok
    }

    /** 11/12 : installe la version [version] publiée (APK de son ABI) sur l'autre Shield, par le débogage réseau. */
    fun installOnPeer(context: Context, peer: Lien666.Peer, version: String): Boolean = runCatching {
        Dadb.create(peer.host, ADB_PORT, keyPair(context)).use { d ->
            val abis = runCatching { d.shell("getprop ro.product.cpu.abilist").output.trim() }.getOrDefault("")
                .split(',').map { it.trim() }.filter { it.isNotEmpty() }
            val want = pickAbi(abis) ?: "armeabi-v7a"
            val apk = if (version == myName(context) && want == myAbi(context)) File(context.applicationInfo.sourceDir)
                else download(context, version, want)
            com.nuvio.tv.core.wake.Maj666.note(context, "j'installe la $version sur l'autre Shield (${peer.name}), à sa demande")
            d.install(apk)
        }
        watchPeerAfterInstall666(context, peer, version)
        true
    }.getOrElse {
        if (it.message?.contains("Broken pipe", true) == true) watchPeerAfterInstall666(context, peer, version)
        com.nuvio.tv.core.wake.Maj666.note(context, "installation de la $version sur l'autre Shield ratée : " + (it.message ?: "?").take(80))
        false
    }

    /**
     * 12/12 (Rapport du bas, 22:01 → 22:10 : après l'installation, plus rien — même pas le signal d'Android
     * « appli remplacée ». C'est la Shield entière qui reste coincée, et la débrancher la remet toujours d'aplomb.)
     * Donc : juste après l'installation, la Shield qui installe redémarre proprement l'autre (comme un
     * débranchement, mais en douceur). Au redémarrage, Frank s'ouvre tout seul ; un enregistrement en cours repart.
     * 2 min plus tard, on vérifie qu'elle répond et que Frank tourne ; tout est noté dans le Rapport.
     */
    private fun watchPeerAfterInstall666(context: Context, peer: Lien666.Peer, version: String) {
        val app = context.applicationContext
        Thread {
            val pkg = app.packageName
            val note = { s: String -> com.nuvio.tv.core.wake.Maj666.note(app, s) }
            Thread.sleep(6_000L)
            runCatching {
                Dadb.create(peer.host, ADB_PORT, keyPair(app)).use { d ->
                    note("la $version est installée sur l'autre Shield (${peer.name}) → je la redémarre (comme un débranchement, en douceur)")
                    runCatching { d.shell("reboot") }
                }
            }.onFailure {
                note("après la $version : impossible de redémarrer l'autre Shield (${peer.name}) : " + (it.message ?: it.javaClass.simpleName).take(60))
            }
            Thread.sleep(120_000L)
            runCatching {
                Dadb.create(peer.host, ADB_PORT, keyPair(app)).use { d ->
                    val running = d.shell("pidof $pkg").output.trim().isNotEmpty()
                    note("2 min après le redémarrage : l'autre Shield répond" + if (running) ", Frank tourne ✓" else ", mais Frank ne tourne pas encore")
                }
            }.onFailure {
                note("2 min après le redémarrage : l'autre Shield ne répond pas encore (" + (it.message ?: it.javaClass.simpleName).take(60) + ")")
            }
        }.start()
    }

    /** 11/12 : demande à l'autre Shield de nous installer [version]. Vrai si elle a dit oui. */
    fun askPeerToInstallMe(version: String): Boolean = runCatching {
        val p = Lien666.peer ?: return false
        val c = (java.net.URL(p.base + "/maj-moi?v=" + version).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 4_000; readTimeout = 6_000
        }
        try { c.responseCode == 200 && c.inputStream.bufferedReader().readText().trim() == "ok" } finally { c.disconnect() }
    }.getOrDefault(false)

    fun cleanAppCache(context: Context, pkg: String, stopApp: Boolean = true): Boolean = runCatching {
        require(pkg.matches(Regex("[A-Za-z0-9._]+")))
        Dadb.create("127.0.0.1", ADB_PORT, keyPair(context)).use { d ->
            // 12/12 (Shield du haut : écran gris, image figée puis arrêt après le ménage) : sur la petite Shield, on ne
            // vide plus le cache de TOUTES les applis, seulement celui de l'appli ouverte
            val small = com.nuvio.tv.core.player.StreamAutoPlaySelector.noAv1666
            d.shell((if (stopApp) "am force-stop $pkg; " else "") + "rm -rf /sdcard/Android/data/$pkg/cache/*" +
                (if (small) "" else "; pm trim-caches 999G"))
        }
        true
    }.getOrDefault(false)

    /**
     * Si l'autre Shield a une version plus ancienne : on lui installe la nôtre.
     * Renvoie une ligne pour « Dernières annonces » (null = rien à faire).
     */
    private val busy666 = java.util.concurrent.atomic.AtomicBoolean(false)

    // 666TVF (14/11) : vérifié chaque minute (avant : toutes les 20 min) ; une seule installation à la fois
    suspend fun pushIfNewer(context: Context): String? {
        if (!busy666.compareAndSet(false, true)) return null
        return try { pushIfNewerLocked(context) } finally { busy666.set(false) }
    }

    private suspend fun pushIfNewerLocked(context: Context): String? = withContext(Dispatchers.IO) {
        val peer = Lien666.peer ?: return@withContext null
        val theirs = Lien666.peerVersion() ?: return@withContext null
        val mine = myCode(context)
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!shouldPush(mine, theirs.code, theirs.playing, p.getLong("code", 0L), p.getLong("at", 0L), now)) return@withContext null
        p.edit().putLong("code", mine).putLong("at", now).apply()
        val result = runCatching {
            Dadb.create(peer.host, ADB_PORT, keyPair(context)).use { d ->
                // 14/11 : la Shield du haut (tube) ne prend que l'APK 32 bits (armeabi-v7a) — l'APK d'ici
                // (64 bits) était refusé (INSTALL_FAILED_NO_MATCHING_ABIS). On envoie celui qui lui va.
                val theirAbis = runCatching { d.shell("getprop ro.product.cpu.abilist").output.trim() }.getOrDefault("")
                    .split(',').map { it.trim() }.filter { it.isNotEmpty() }
                val want = pickAbi(theirAbis) ?: myAbi(context)
                val apk = if (want == myAbi(context)) File(context.applicationInfo.sourceDir)
                    else download(context, myName(context), want)
                d.install(apk)
            }
        }
        val name = myName(context)
        // 12/12 (Rapports : « Broken pipe » alors que l'autre Shield s'ouvrait bien sur la nouvelle version) : la
        // connexion casse souvent à la toute fin, installation faite. Dans les deux cas on va vérifier.
        val brokenPipe = result.exceptionOrNull()?.message?.contains("Broken pipe", true) == true
        if (result.isSuccess || brokenPipe) watchPeerAfterInstall666(context, peer, name)
        if (result.isSuccess) {
            p.edit().putString("last", "$name installée sur ${peer.name}").apply()
            "⬆ Mise à jour $name installée sur l'autre Shield (${peer.name})"
        } else {
            // 14/11 : la vraie raison (connexion refusée = débogage réseau éteint ; délai = demande pas acceptée…)
            val e = result.exceptionOrNull()
            val detail = (e?.javaClass?.simpleName.orEmpty() + " " + e?.message.orEmpty()).replace(Regex("\\s+"), " ").trim().take(120)
            val hint = when {
                detail.contains("refused", true) || detail.contains("ECONNREFUSED") -> "le débogage réseau est éteint sur l'autre Shield (il se coupe parfois au redémarrage) : rallume-le"
                detail.contains("timeout", true) || detail.contains("timed out", true) -> "pas de réponse : accepte la demande sur la TV de l'autre Shield (coche « Toujours autoriser »)"
                detail.contains("INSTALL_FAILED", true) -> "l'autre Shield a refusé l'installation"
                else -> "active « Débogage réseau » sur l'autre Shield et accepte la demande sur sa TV"
            }
            val why = "Mise à jour de l'autre Shield impossible : $hint [$detail]"
            // échec : on réessaie dans 15 min (pas 3 h) — le temps de rallumer le débogage ou d'accepter
            p.edit().putString("last", why).putLong("at", now - 3 * 3600_000L + 15 * 60_000L).apply()
            "⚠ $why"
        }
    }

    fun lastStatus(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("last", null)
}
