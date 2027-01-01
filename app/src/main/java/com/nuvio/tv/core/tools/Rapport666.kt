package com.nuvio.tv.core.tools

import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 22/11 : « Rapport pour Claude ». Tout ce qui sert à réparer, en un texte à copier-coller dans
 * la conversation : version, Shield, réglages, cases de cavalier, derniers tests des cavaliers,
 * journal des annonces et des coupures.
 *
 * JAMAIS de clé, de token, de passkey ni de lien de config : tout passe par [clean] (testé).
 * Lisible sur le téléphone (réseau de la maison seulement) : http://<ip de la Shield>:8666/rapport.
 */
object Rapport666 {
    const val PATH = "/rapport"
    /** 23/11 : clin d'œil à The Thing (film préféré de David) : MacReady enregistre son journal. */
    const val MACREADY = "Avant-poste 31, journal de MacReady : je consigne ceci au cas où personne ne s'en sortirait…"

    private val URL_RE = Regex("""(?i)\b(?:https?|stremio|magnet|wss?|ftp)://\S+|magnet:\?\S+""")
    private val KV_RE = Regex("""(?i)\b(api[_-]?key|apikey|passkey|pass|password|token|secret|key|auth|sid|uid|hash)\s*[=:]\s*\S+""")
    private val LONG_RE = Regex("""[A-Za-z0-9_\-+/=]{24,}""")
    private val CARD_RE = Regex("""\b(?:\d[ -]?){13,19}\b""")

    /** Règle pure (testée) : enlève liens, clés, tokens et longues suites qui pourraient en être. */
    fun clean(raw: String): String = raw
        .replace(URL_RE, "[lien masqué]")
        .replace(KV_RE) { "${it.groupValues[1]}=[masqué]" }
        .replace(CARD_RE, "[masqué]")
        .replace(LONG_RE, "[masqué]")

    /** Règle pure (testée) : une ligne de pile « at classe.méthode(Fichier.kt:12) » garde ses noms (longs mais sans secret) ;
     *  toute autre ligne (message d'erreur) est filtrée comme le reste. */
    fun cleanTrace(line: String): String {
        val frame = Regex("""^\s*at [\w$.<>\-]+\([\w$.\- ]*(?::\d+)?\)\s*$""")
        return if (frame.matches(line)) line else clean(line)
    }

    /** Règle pure (testée) : vrai si le texte contient encore un secret possible (garde-fou). */
    fun looksSecret(text: String): Boolean =
        URL_RE.containsMatchIn(text) || KV_RE.containsMatchIn(text.replace("=[masqué]", "")) || LONG_RE.containsMatchIn(text)

    /** Règle pure (testée) : l'adresse de la page du rapport sur le réseau de la maison. */
    fun pageUrl(ip: String?): String? =
        ip?.takeIf { Regex("""\d{1,3}(\.\d{1,3}){3}""").matches(it) }?.let { "http://$it:${Lien666.PORT}$PATH" }

    fun build(context: Context, now: Long = System.currentTimeMillis()): String {
        val fr = Locale.FRANCE
        val date = SimpleDateFormat("EEEE d MMMM yyyy · HH:mm", fr).format(Date(now))
        val day = SimpleDateFormat("EEE d · HH:mm", fr)
        val out = StringBuilder()
        fun line(s: String = "") { out.append(clean(s)).append('\n') }

        line("RAPPORT POUR CLAUDE — FrankenStream ${runCatching { Maj666.myName(context) }.getOrDefault("?")}")
        // 23/11 : The Thing, le journal de MacReady au magnéto
        line(MACREADY)
        line("Shield du ${Net666.whereAmI()} (${Build.MODEL} · ${Build.DEVICE}) · Android ${Build.VERSION.RELEASE}")
        line(date)
        line()

        line("== Réglages ==")
        line("Toujours revenir : " + if (runCatching { com.nuvio.tv.core.wake.Return666.enabled(context) }.getOrDefault(false)) "activé" else "COUPÉ")
        line("Ouvrir sur l'entrée du cimetière : " + if (runCatching { com.nuvio.tv.core.wake.WakeLaunch666.abattoirOnOpen(context) }.getOrDefault(false)) "activé" else "coupé")
        line("4 connexions en WiFi (appris) : " + if (runCatching { WifiParallel666.learned(context) }.getOrDefault(false)) "oui" else "non")
        // 01/12 : la réserve du lecteur de CETTE Shield (tube 2 Go / Pro 3 Go)
        runCatching {
            val h = com.nuvio.tv.ui.screens.player.NuvioExoPlayerPerformanceHelper
            line("Réserve du lecteur : ${h.getSafeNativeMemoryLimitMb(context)} Mo (Shield ${h.getFriendlyRamLabel(context)}, " +
                "mémoire de Frank ${Runtime.getRuntime().maxMemory() / (1024L * 1024L)} Mo)")
        }
        line("Annonces par-dessus les autres applis : " + if (runCatching { Announce666.canOverlay(context) }.getOrDefault(false)) "autorisées" else "PAS autorisées")
        line()

        // 31/12 (lot 1) : où sont les sauvegardes, et si elles ont été relues
        line("== Sauvegardes ==")
        runCatching { Backup666.lines(context) }.getOrDefault(emptyList()).forEach { line(it) }
        line()

        if (Record666.enabledHere()) {
            line("== Enregistrements ==")
            runCatching { Record666.init(context); Record666.stateLines() }.getOrDefault(emptyList()).forEach { line(it) }
            line()
        }

        line("== Cavaliers ==")
        line("Ordre : " + PluginOrder666.order.joinToString(" → ") { PluginOrder666.labelOf(it) })
        val names = CavalierSlots666.names.value
        val empty = CavalierSlots666.emptySlots.value
        CavalierSlots666.SLOTS.forEach { s ->
            line("Case ${s.number} : " + when {
                s.scraperId in empty -> "libre"
                names[s.internal] != null -> names[s.internal]!!
                else -> "lien collé (nom pas encore lu)"
            })
        }
        val healthPrefs = context.getSharedPreferences("666tv_plugin_health", Context.MODE_PRIVATE)
        val healthAt = healthPrefs.getLong("at", 0L)
        line("Derniers tests" + if (healthAt > 0) " (${day.format(Date(healthAt))}) :" else " : jamais lancés")
        runCatching {
            val json = org.json.JSONObject(healthPrefs.getString("results", "{}") ?: "{}")
            json.keys().forEach { id ->
                val o = json.getJSONObject(id)
                val name = PluginOrder666.displayName(id, o.optString("name"))
                line("  ${if (o.optInt("links") > 0) "✓" else "✗"} $name : ${o.optInt("links")} lien(s) · ${o.optString("detail")}")
            }
        }
        // 01/12 : les sources de Comet666, une par une (panne ou vide 2 jours d'affilée → la cloche)
        runCatching {
            val srcPrefs = context.getSharedPreferences("666tv_plugin_health", Context.MODE_PRIVATE)
            val names = srcPrefs.getString("src_names", "").orEmpty().split(',').filter { it.isNotBlank() }
            if (names.isNotEmpty()) {
                val at = srcPrefs.getLong("src_at", 0L)
                line("Sources de Comet666" + (if (at > 0) " (${day.format(Date(at))})" else "") + " :")
                names.forEach { n ->
                    val st = srcPrefs.getString("src_$n", "").orEmpty()
                    val bad = srcPrefs.getInt("src_bad_$n", 0)
                    line("  ${if (PluginHealth666.isBadSource(st)) "✗" else "✓"} $n : $st" + if (bad >= 2) " · depuis $bad jours" else "")
                }
            }
        }
        line()

        // 01/01 (lot 2) : cavaliers en panne pendant les vérifications (une panne n'est plus « pas de VF »)
        line("== Cavaliers en panne (48 h) ==")
        runCatching { Reponse666.lines(context) }.getOrDefault(emptyList()).ifEmpty { listOf("(aucune)") }.forEach { line(it) }
        line()

        // 26/11 (David : pas de cri pour Raw / NXT) : pourquoi le cri « VF dispo » est venu, ou pas
        line("== Cri VF : dernières vérifications (pourquoi) ==")
        val why = runCatching { com.nuvio.tv.core.calendar.VfWhy666.entries(context) }.getOrDefault(emptyList()).take(8)
        if (why.isEmpty()) line("(aucune vérification notée depuis la mise à jour)")
        why.forEach { e ->
            line("${day.format(Date(e.at))} · ${e.episode} · ${e.verdict}")
            e.lines.forEach { line("   $it") }
        }
        line()

        line("== Annonces (7 jours) ==")
        val annonces = runCatching { Announce666.entries(context, now) }.getOrDefault(emptyList()).take(40)
        if (annonces.isEmpty()) line("(aucune)")
        annonces.forEach { line("${day.format(Date(it.at))} · ${it.text} · ${it.where}") }
        line()

        line("== Blocages / plantages (où, dans le code) ==")
        val traces = runCatching { com.nuvio.tv.core.wake.ExitReason666.traces(context) }.getOrDefault("")
        if (traces.isBlank()) line("(aucun noté)") else traces.lines().forEach { out.append(cleanTrace(it)).append('\n') }
        line()

        // 12/12 : le mouchard (Frank qui ne répond plus pendant 3 s ou plus, et ce qu'il faisait)
        line("== Mouchard : Frank bloqué ≥ 3 s (version " + runCatching { Maj666.myName(context) }.getOrDefault("?") + ") ==")
        val blocs = runCatching { Mouchard666.lines(context) }.getOrDefault(emptyList())
        if (blocs.isEmpty()) line("(aucun)") else blocs.forEach { b -> b.lines().forEach { out.append(cleanTrace(it)).append('\n') }; line() }
        line()

        // 04/12 : fils et mémoire de chaque vie de Frank (Frank qui se ferme sur la Shield du haut)
        line("== Ce que Frank a appris (cerveau) ==")
        runCatching { Cerveau666.lines(context) }.getOrDefault(emptyList()).forEach { line(it) }
        runCatching { Savoir666.lines(context) }.getOrDefault(emptyList()).forEach { line(it) }
        line()
        line("== Lecteur (derniers démarrages, étapes) ==")
        runCatching { Lecteur666.lines(context) }.getOrDefault(emptyList()).take(30).forEach { line(it) }
        line()
        line("== Dernières mises à jour (étapes) ==")
        runCatching { com.nuvio.tv.core.wake.Maj666.lines(context) }.getOrDefault(emptyList()).take(15).forEach { line(it) }
        line()
        line("== Mémoire et fils (chaque vie de Frank) ==")
        runCatching { com.nuvio.tv.core.wake.Mem666.lines(context) }.getOrDefault(emptyList()).forEach { line(it) }
        line()

        // 26/11 (David : pertes de son au début des films, Shield du bas) : les 10 premières minutes de chaque film
        line("== Son (début des derniers films) ==")
        val son = runCatching { Son666.entries(context) }.getOrDefault(emptyList())
        if (son.isEmpty()) line("(rien de noté)") else son.forEach { line(it) }
        line()

        // 01/12 (David : démarrer plus vite) : le chronomètre des derniers démarrages, étape par étape
        line("== Démarrage (secondes depuis le lancement) ==")
        val starts = runCatching { Start666.lines(context) }.getOrDefault(emptyList())
        if (starts.isEmpty()) line("(rien de noté depuis la mise à jour)") else starts.forEach { line(it) }
        line()

        // 16/12 (David : « tomber directement sur le direct en ouvrant RTL play ») : les liens que RTL play accepte
        // (schémas, adresses, écrans ouverts de l'extérieur), lus sur la Shield par le débogage réseau
        line("== RTL play : liens acceptés (pour ouvrir le direct) ==")
        val rtl666 = runCatching {
            Maj666.selfShell(context, "for p in $(pm list packages 2>/dev/null | grep -iE 'rtl' | cut -d: -f2); do " +
                "echo \"paquet \$p\"; cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER \$p 2>/dev/null | tail -n 1; " +
                "dumpsys package \$p 2>/dev/null | grep -E 'Scheme: |Authority: |Path: |PathPrefix: |PathPattern: |Action: \"android.intent.action.VIEW\"|Category: \"android.intent.category.BROWSABLE\"|^ +[0-9a-f]+ '\$p'/' | " +
                "sed 's/^ *//' | awk '!seen[\$0]++' | head -n 70; done", 15_000L)
        }.getOrNull()
        if (rtl666 == null) line("(pas accessible : accepte « Autoriser le débogage » sur la TV, coche « Toujours autoriser »)")
        else if (rtl666.isBlank()) line("(RTL play n'est pas installée sur cette Shield)")
        else rtl666.lines().filter { it.isNotBlank() }.take(80).forEach { line(it.take(160)) }
        line()

        // 11/12 (gels de la Shield après les mises à jour) : ce qu'Android a noté lui-même (débogage réseau de cette
        // Shield : la 1re fois, la TV demande « Autoriser le débogage » → « Toujours autoriser »)
        line("== Gels / redémarrages vus par Android ==")
        val android666 = runCatching {
            Maj666.selfShell(context, "echo boot=$(getprop sys.boot.reason) / $(getprop persist.sys.boot.reason); " +
                "dumpsys dropbox 2>/dev/null | grep -E 'watchdog|SYSTEM_RESTART|SYSTEM_TOMBSTONE|_anr|kernel|panic|KMSG|system_server_crash|system_server_native' | tail -n 15; " +
                // 12/12 (Rapport du bas : 6 « SYSTEM_TOMBSTONE » en 30 s juste après le redémarrage + un ANR) :
                // QUI plante — le programme, le signal et le haut de la pile, sans le reste
                "echo '--- plantages natifs (qui) :'; dumpsys dropbox --print SYSTEM_TOMBSTONE 2>/dev/null | " +
                "grep -E '^(Cmdline|pid: |signal |Abort message)|^ +#0[0-3] ' | tail -n 36; " +
                "echo '--- appli bloquée (ANR) :'; dumpsys dropbox --print system_app_anr 2>/dev/null | grep -E '^(Process|Package|Subject):' | tail -n 6; " +
                "dumpsys dropbox --print data_app_anr 2>/dev/null | grep -E '^(Process|Package|Subject):' | tail -n 6", 15_000L)
        }.getOrNull()
        if (android666 == null) line("(pas accessible : accepte « Autoriser le débogage » sur la TV, coche « Toujours autoriser »)")
        else android666.lines().filter { it.isNotBlank() }.take(70).forEach { line(it.take(160)) }
        line()

        // 12/12 : le dernier plantage de chaque petit processus de Frank (images, gardien)
        context.filesDir.listFiles { f -> f.name.startsWith("plantage_") }?.forEach { f ->
            line("== Plantage du processus « " + f.name.removePrefix("plantage_").removeSuffix(".txt") + " » ==")
            runCatching { f.readText() }.getOrDefault("").lines().take(25).forEach { line(it.take(160)) }
            line()
        }

        line("== Coupures réseau / redémarrages ==")
        val net = runCatching { Net666.entries(context) }.getOrDefault(emptyList()).sortedByDescending { it.start }.take(25)
        if (net.isEmpty()) line("(aucune)")
        net.forEach { line(Net666.line(it, now)) }
        line()
        line("(Aucune clé, aucun token, aucun lien de config dans ce rapport.)")
        return out.toString()
    }

    /** La page HTML servie au téléphone : le texte + un bouton pour tout copier. */
    /**
     * 27/11 (David : « le rapport ne s'actualise pas, c'est toujours celui du 23 novembre ») : le texte était
     * dans une zone de saisie (textarea) ; le navigateur du téléphone y remet tout seul l'ancien contenu
     * quand on rouvre / actualise la page. Le texte est maintenant affiché tel quel (jamais retenu par le
     * navigateur), la page n'est jamais gardée en cache, et l'heure du rapport est écrite en titre.
     */
    /** Règle pure (testée) — 16/12 (Super Frank) : un seul Rapport pour les deux Shields. */
    fun joinBoth(mine: String, other: String?, peerKnown: Boolean): String =
        mine.trimEnd() + "\n\n" + "═════════════ L'AUTRE SHIELD ═════════════\n\n" +
            (other?.trim()?.takeIf { it.isNotBlank() } ?: if (peerKnown) "(l'autre Shield ne répond pas : éteinte, ou Frank fermé)" else "(l'autre Shield n'a pas encore été trouvée sur le réseau)")

    fun page(text: String, now: Long = System.currentTimeMillis()): String {
        val esc = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val stamp = SimpleDateFormat("EEEE d MMMM · HH:mm:ss", Locale.FRANCE).format(Date(now))
        return """<!doctype html><html lang="fr"><head><meta charset="utf-8">
<meta http-equiv="Cache-Control" content="no-store"><meta http-equiv="Pragma" content="no-cache">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Rapport pour Claude</title>
<style>body{margin:0;background:#141214;color:#eee;font-family:system-ui,sans-serif;padding:16px}
h1{color:#78e66e;font-size:20px}button{background:#7a3fd9;color:#fff;border:0;border-radius:24px;padding:14px 22px;font-size:17px;width:100%}
pre{white-space:pre-wrap;word-break:break-word;margin-top:12px;background:#1f1c21;color:#eee;border:1px solid #7a3fd9;border-radius:8px;font:13px monospace;padding:8px}
p{color:#bbb;font-size:14px}</style></head><body>
<h1>Rapport pour Claude</h1><p><b style="color:#c9a3ff">Fait le $stamp</b> · <i>Avant-poste 31 · journal de MacReady</i></p><p>Appuie sur le bouton, puis colle le texte dans la conversation avec Claude.</p>
<button onclick="var s=document.getElementById('r').textContent;var t=document.createElement('textarea');t.value=s;t.setAttribute('readonly','');t.style.position='fixed';t.style.top='-1000px';document.body.appendChild(t);t.select();t.setSelectionRange(0,999999);var ok=false;try{ok=document.execCommand('copy')}catch(e){}document.body.removeChild(t);if(!ok&&navigator.clipboard){navigator.clipboard.writeText(s)}this.textContent='Copié ✓'">Tout copier</button>
<pre id="r">$esc</pre></body></html>"""
    }
}
