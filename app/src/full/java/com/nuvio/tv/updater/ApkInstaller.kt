package com.nuvio.tv.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.nuvio.tv.BuildConfig
import java.io.File

object ApkInstaller {

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildUnknownSourcesSettingsIntent(context: Context): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            null
        }
    }

    /**
     * 04/12 (David : la Shield revenait parfois sur l'écran « OK / Ouvrir » de l'installation) : on installe
     * par une session Android (juste la fenêtre de confirmation, plus d'écran de fin qui reste derrière).
     * En cas de souci, on retombe sur l'ancienne méthode. À appeler hors du fil principal.
     */
    fun launchInstall(context: Context, apkFile: File) {
        com.nuvio.tv.core.wake.InstallResult666.fallback = { ctx, path -> launchInstallLegacy(ctx, File(path)) }
        com.nuvio.tv.core.wake.WakeLaunch666.markRelaunchAfterUpdate(context)
        com.nuvio.tv.core.wake.Maj666.note(context, "installation lancée (session Android)")
        // 6/12 (gels de la tube pendant la mise à jour) : le gardien se tient tranquille, et Frank rend un maximum
        // de mémoire avant qu'Android installe et prépare la nouvelle version
        com.nuvio.tv.core.wake.Garde666.markUpdating(context)
        runCatching { coil3.SingletonImageLoader.get(context).memoryCache?.clear() }
        // 11/12 (David : « chaque mise à jour bloque tout, no signal ») : avant la fenêtre de confirmation, Frank
        // se met de côté (accueil Android) : plus d'animation, de neige, de son ni de lecteur qui tournent pendant
        // qu'Android remplace l'appli. Il revient tout seul 20 s après l'installation.
        runCatching {
            context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Thread.sleep(1_500L)
        }
        runCatching { System.gc() }
        // 11/12 (Rapports des deux Shields : installée par elle-même → gel, même par le débogage réseau ; installée
        // par l'autre Shield → jamais de gel) : on demande d'abord à l'autre Shield de nous installer.
        val version666 = runCatching {
            @Suppress("DEPRECATION") context.packageManager.getPackageArchiveInfo(apkFile.path, 0)?.versionName
        }.getOrNull()
        if (version666 != null && com.nuvio.tv.core.tools.Maj666.askPeerToInstallMe(version666)) {
            com.nuvio.tv.core.wake.Maj666.note(context, "l'autre Shield m'installe la $version666")
            return
        }
        // sinon : par le débogage réseau de cette Shield
        com.nuvio.tv.core.wake.Maj666.note(context, "installation par le débogage réseau…")
        if (com.nuvio.tv.core.tools.Maj666.selfInstall(context, apkFile)) return
        com.nuvio.tv.core.wake.Maj666.note(context, "débogage réseau pas possible → fenêtre de confirmation")
        val ok = runCatching {
            val installer = context.packageManager.packageInstaller
            val params = android.content.pm.PackageInstaller.SessionParams(
                android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL
            ).apply {
                setAppPackageName(context.packageName)
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(android.content.pm.PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                session.openWrite("frank.apk", 0, apkFile.length()).use { out ->
                    apkFile.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val result = Intent(context, com.nuvio.tv.core.wake.InstallResult666::class.java)
                    .setPackage(context.packageName)
                    .putExtra(com.nuvio.tv.core.wake.InstallResult666.EXTRA_APK, apkFile.absolutePath)
                val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) android.app.PendingIntent.FLAG_MUTABLE else 0)
                val pending = android.app.PendingIntent.getBroadcast(context, id, result, flags)
                session.commit(pending.intentSender)
            }
        }.isSuccess
        if (!ok) launchInstallLegacy(context, apkFile)
    }

    /** L'ancienne méthode : l'écran d'installation d'Android (laisse « OK / Ouvrir » à la fin). */
    fun launchInstallLegacy(context: Context, apkFile: File) {
        val authority = "${BuildConfig.APPLICATION_ID}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, apkFile)

        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        // 16/11 : après l'installation, FrankenStream se rouvre tout seul (sur l'Abattoir)
        com.nuvio.tv.core.wake.WakeLaunch666.markRelaunchAfterUpdate(context)
        context.startActivity(intent)
    }
}
