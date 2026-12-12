package com.nuvio.tv.core.tools

import android.content.Context

/**
 * 12/12 : l'essai du DNS anti-pub (AdGuard) n'a pas empêché les pubs de RTL play de figer → retiré.
 * Il ne reste que le retour au DNS normal, une fois, sur la Shield où il avait été mis.
 */
object AntiPub666 {
    private const val HOST = "dns.adguard-dns.com"

    fun undo(context: Context) {
        val out = Maj666.selfShell(context, "settings get global private_dns_specifier") ?: return
        if (out.trim() != HOST) return
        Maj666.selfShell(context, "settings put global private_dns_mode opportunistic; settings delete global private_dns_specifier")
        runCatching { Announce666.log(context, "🛡 Anti-pub retiré : la Shield a repris son DNS normal", "anti-pub") }
    }
}
