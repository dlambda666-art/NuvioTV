package com.nuvio.tv.core.wake

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log

/**
 * 04/12 (David : après une mise à jour, la Shield revient parfois sur l'écran « Appli installée : OK /
 * Ouvrir » au lieu du cinéma) : Frank s'installe maintenant par une « session » Android. Il n'y a plus que
 * la petite fenêtre de confirmation, et plus d'écran de fin qui traîne derrière. Ce récepteur reçoit la
 * réponse d'Android : s'il faut l'accord de David, on affiche la fenêtre de confirmation ; si ça a échoué,
 * on repasse par l'ancienne méthode.
 */
class InstallResult666 : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status0 = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        Maj666.note(context, "réponse d'Android à l'installation : " + when (status0) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> "demande ta confirmation"
            PackageInstaller.STATUS_SUCCESS -> "installée"
            PackageInstaller.STATUS_FAILURE_ABORTED -> "annulée"
            else -> "échec ($status0) " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty().take(80)
        })
        when (val status = status0) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit   // MY_PACKAGE_REPLACED rouvre Frank (WakeBootReceiver)
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Log.w("InstallResult666", "Installation par session refusée ($status) : $msg")
                // l'appareil n'a pas voulu : on repasse par l'ancienne méthode (écran d'installation)
                val apk = intent.getStringExtra(EXTRA_APK) ?: return
                if (status != PackageInstaller.STATUS_FAILURE_ABORTED) fallback?.invoke(context, apk)
                else {
                    // 11/12 : mise à jour refusée → Frank (mis de côté pendant la confirmation) revient
                    Garde666.clearUpdating(context)
                    WakeLaunch666.launchApp(context)
                }
            }
        }
    }

    companion object {
        const val EXTRA_APK = "frank666_apk"
        /** L'ancienne méthode (ACTION_VIEW), fournie par l'installeur de la version « full ». */
        @Volatile var fallback: ((Context, String) -> Unit)? = null
    }
}
