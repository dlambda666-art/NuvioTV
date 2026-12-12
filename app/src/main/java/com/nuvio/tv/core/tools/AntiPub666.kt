package com.nuvio.tv.core.tools

import android.content.Context

/**
 * 12/12 (David : « les pubs de RTL play figent à la fin d'un programme », même après le ménage du cache) :
 * la Shield du bas passe par le DNS anti-pub d'AdGuard (« DNS privé » d'Android, pas un VPN). Les pubs ne se
 * chargent plus, donc elles ne peuvent plus figer. Un interrupteur dans Outils → Démarrage et réseau remet le
 * DNS normal si une appli refuse de démarrer sans sa pub. Pas sur la petite Shield.
 */
object AntiPub666 {
    private const val PREFS = "666tv_antipub"
    const val HOST = "dns.adguard-dns.com"

    fun wanted(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("on", !com.nuvio.tv.core.player.StreamAutoPlaySelector.noAv1666)

    fun set(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()
        Thread { apply(context.applicationContext) }.start()
    }

    /** Ce que la Shield utilise vraiment en ce moment (pour le Rapport et l'écran Outils). */
    fun current(context: Context): String? {
        val out = Maj666.selfShell(context, "settings get global private_dns_mode; settings get global private_dns_specifier") ?: return null
        val l = out.lines().map { it.trim() }
        return if (l.getOrNull(0) == "hostname") l.getOrNull(1) else "normal"
    }

    /** Met la Shield dans l'état voulu (seulement si ce n'est pas déjà le cas). */
    fun apply(context: Context) {
        val on = wanted(context)
        val now = current(context) ?: return   // débogage réseau pas dispo : on réessaiera au prochain démarrage
        if (on && now == HOST) return
        if (!on && now != HOST) return
        val cmd = if (on) "settings put global private_dns_specifier $HOST; settings put global private_dns_mode hostname"
            else "settings put global private_dns_mode opportunistic; settings delete global private_dns_specifier"
        Maj666.selfShell(context, cmd)
        runCatching {
            Announce666.log(context, if (on) "🛡 Anti-pub activé : la Shield passe par le DNS AdGuard (pubs de RTL play bloquées)"
                else "🛡 Anti-pub coupé : DNS normal", "anti-pub")
        }
    }
}
