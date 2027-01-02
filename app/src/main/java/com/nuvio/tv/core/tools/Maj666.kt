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

    /**
     * 02/01/2027 (lot 4, David : « le déploiement automatique entre les deux Shield doit être bloqué avant tout essai ») —
     * règle pure : cette version est-elle officiellement publiée ? [code] et [body] = réponse de GitHub pour sa publication.
     * false : essai (« prerelease »), brouillon ou introuvable. null : GitHub n'a pas répondu, on ne sait pas.
     * On n'envoie que sur un oui.
     */
    fun official(code: Int, body: String?): Boolean? = when (code) {
        200 -> runCatching { org.json.JSONObject(body.orEmpty()).let { !it.getBoolean("draft") && !it.getBoolean("prerelease") } }.getOrNull()
        404 -> false
        else -> null
    }

    /** Règle pure (testée) : un enregistrement est-il en cours là-bas ? (« dumpsys activity services » du service d'enregistrement) */
    fun recording(dumpsys: String): Boolean = Regex("""ServiceRecord\{[^}]*Record666Service""").containsMatchIn(dumpsys)

    private const val ASK_MS = 10 * 60_000L

    /** Règle pure (testée) : redemander à GitHub ? Tout de suite pour une autre version, sinon au plus toutes les 10 min. */
    fun askAgain(mine: Long, askedFor: Long, askedAt: Long, now: Long): Boolean = askedFor != mine || now - askedAt !in 0 until ASK_MS

    /** Un oui est retenu pour cette version. Null : pas de réponse (ou question déjà posée il y a peu) → on ne fait rien. */
    private fun officialHere(context: Context, p: android.content.SharedPreferences, mine: Long, now: Long): Boolean? {
        if (p.getLong("official", 0L) == mine) return true
        if (!askAgain(mine, p.getLong("asked_for", 0L), p.getLong("asked_at", 0L), now)) return null
        p.edit().putLong("asked_for", mine).putLong("asked_at", now).apply()
        val answer = runCatching {
            val url = java.net.URL("https://api.github.com/repos/${com.nuvio.tv.BuildConfig.GITHUB_OWNER}/${com.nuvio.tv.BuildConfig.GITHUB_REPO}/releases/tags/v${myName(context)}")
            (url.openConnection() as java.net.HttpURLConnection).run {
                connectTimeout = 15_000; readTimeout = 15_000
                try { official(responseCode, if (responseCode == 200) inputStream.bufferedReader().readText() else null) } finally { disconnect() }
            }
        }.getOrNull()
        if (answer == true) p.edit().putLong("official", mine).apply()
        return answer
    }

    /** Dit une seule fois par version et par raison (le journal serait rempli chaque minute). */
    private fun once(p: android.content.SharedPreferences, mine: Long, line: String): String? {
        if (p.getString("held", null) == "$mine|$line") return null
        p.edit().putString("held", "$mine|$line").putString("last", line).apply()
        return line
    }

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

    /**
     * 13/12 (Rapport du haut, 2.0.122 : « installation lancée (session Android) » → confirmation → plus rien jusqu'au
     * débranchement ; la version était pourtant bien installée). La Shield qui s'installe elle-même se fige juste après ;
     * celle que l'autre redémarre en douceur ne se fige jamais. Donc : avant de s'installer, la Shield prévient l'autre,
     * qui guette (par le débogage réseau) que la nouvelle version soit en place, puis la redémarre en douceur.
     */
    fun askPeerToWatchMe(context: Context): Boolean = runCatching {
        val p = Lien666.peer ?: return false
        val c = (java.net.URL(p.base + "/surveille-moi?c=" + myCode(context)).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 4_000; readTimeout = 6_000
        }
        try { c.responseCode == 200 && c.inputStream.bufferedReader().readText().trim() == "ok" } finally { c.disconnect() }
    }.getOrDefault(false)

    /** Règle pure (testée) : le numéro de version lu dans « dumpsys package » (0 si absent). */
    fun parseVersionCode(dumpsys: String): Long =
        Regex("""versionCode=(\d+)""").find(dumpsys)?.groupValues?.get(1)?.toLongOrNull() ?: 0L

    private val watching666 = java.util.concurrent.atomic.AtomicBoolean(false)

    /** L'autre Shield s'installe elle-même (version actuelle [oldCode]) : on attend la nouvelle, puis on la redémarre. */
    fun watchPeerSelfInstall(context: Context, peer: Lien666.Peer, oldCode: Long) {
        if (!watching666.compareAndSet(false, true)) return
        val app = context.applicationContext
        Thread {
            try {
                val note = { s: String -> com.nuvio.tv.core.wake.Maj666.note(app, s) }
                note("l'autre Shield (${peer.name}) s'installe elle-même → je guette la fin pour la redémarrer en douceur")
                val until = System.currentTimeMillis() + 10 * 60_000L
                var done = false
                while (!done && System.currentTimeMillis() < until) {
                    Thread.sleep(10_000L)
                    val code = runCatching {
                        Dadb.create(peer.host, ADB_PORT, keyPair(app)).use { d ->
                            parseVersionCode(d.shell("dumpsys package ${app.packageName} | grep versionCode").output)
                        }
                    }.getOrDefault(0L)
                    if (code > oldCode) done = true
                }
                if (done) watchPeerAfterInstall666(app, peer, "nouvelle version")
                else note("l'autre Shield (${peer.name}) : pas de nouvelle version en 10 min (installation refusée ?) → je ne touche à rien")
            } finally { watching666.set(false) }
        }.apply { isDaemon = true }.start()
    }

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
        // version d'essai : jamais envoyée toute seule à l'autre Shield
        when (officialHere(context, p, mine, now)) {
            true -> Unit
            false -> return@withContext once(p, mine, "⏸ La ${myName(context)} n'est pas encore officielle : pas envoyée à l'autre Shield")
            null -> return@withContext null
        }
        var busyRecording = false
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
                // 02/01/2027 : un enregistrement en cours là-bas n'est jamais interrompu (vérifié juste avant d'installer)
                busyRecording = recording(d.shell("dumpsys activity services ${context.packageName}/com.nuvio.tv.core.tools.Record666Service").output)
                if (!busyRecording) d.install(apk)
            }
        }
        if (busyRecording) {
            p.edit().putLong("at", now - 3 * 3600_000L + 5 * 60_000L).apply()   // de nouveau dans 5 min
            return@withContext once(p, mine, "⏸ L'autre Shield enregistre : la ${myName(context)} attend la fin")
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
