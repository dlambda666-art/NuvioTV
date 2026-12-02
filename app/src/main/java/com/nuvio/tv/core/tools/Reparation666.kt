package com.nuvio.tv.core.tools

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 02/12 (David : « que Frank s'auto-répare ») : étage 2, la boucle de réparation.
 *
 *  1. Le Docteur juge qu'une panne est un vrai bug de Frank → wake() réveille la tâche Claude Code
 *     « Réparateur de Frank » (API /fire, jeton sur les Shield) avec « REPARER » + la panne + le diagnostic.
 *  2. Claude corrige sur la branche reparation-code, fait la compile de contrôle, puis écrit l'état dans
 *     reparation.json (branche « reparation » du dépôt, lu ici : poll()).
 *  3. Réparation prête → la cloche sonne, et David répond dans le Necronomicon (chapitre Docteur Frank).
 *  4. Oui → « PUBLIER <id> » : Claude publie comme d'habitude (mise à jour normale de Frank). Non → « ABANDONNER <id> ».
 * Jamais de publication sans le oui de David.
 */
object Reparation666 {
    private const val PREFS = "666tv_reparation"
    private const val STATE_URL = "https://raw.githubusercontent.com/dlambda666-art/NuvioTV/reparation/reparation.json"

    data class Proposal(val id: String, val title: String, val summary: String)

    /** Règle pure (testée) : pas plus d'un réveil toutes les 6 h, ni plus de 3 par jour. */
    fun mayWake(lastWakeAt: Long, todayCount: Int, now: Long): Boolean =
        now - lastWakeAt >= 6 * 3_600_000L && todayCount < 3

    /** Règle pure (testée) : lit reparation.json ; une proposition seulement si elle est « prete ». */
    fun parseState(json: String): Proposal? = runCatching {
        val o = JSONObject(json)
        if (o.optString("etat") != "prete") return null
        val id = o.optString("id").trim()
        if (!Regex("""^r-[0-9]{8}-[0-9]{4}$""").matches(id)) return null
        Proposal(id, o.optString("titre").take(120), o.optString("resume").take(600))
    }.getOrNull()

    /** Réveille Claude pour réparer (à appeler hors du fil principal). */
    fun wake(context: Context, panne: String, diagnostic: String) {
        if (!Docteur666.hasRoutine(context)) {
            Announce666.log(context, "🔧 C'est un bug de Frank, mais le réparateur n'est pas branché : montre-le à Claude", "Réparateur")
            return
        }
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val day = java.time.LocalDate.now().toString()
        val count = if (p.getString("day", null) == day) p.getInt("count", 0) else 0
        if (!mayWake(p.getLong("wake_at", 0L), count, now)) return
        p.edit().putLong("wake_at", now).putString("day", day).putInt("count", count + 1).apply()
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "?"
        val traces = runCatching {
            context.getSharedPreferences("666tv_exit", Context.MODE_PRIVATE).getString("traces", "").orEmpty()
        }.getOrDefault("")
        val text = Docteur666.scrub(
            "REPARER\nVersion de Frank : $version\nShield : ${android.os.Build.MODEL}\n\nPANNE :\n$panne\n\n" +
                "DIAGNOSTIC DU DOCTEUR :\n$diagnostic\n\nDERNIERS PLANTAGES (lignes du code) :\n" + traces.takeLast(4_000)
        )
        val err = Docteur666.fireRoutine(context, text)
        Announce666.log(
            context,
            if (err == null) "🔧 Demande de réparation envoyée : Claude passe la prendre d'ici 3 h, puis la cloche te demandera si tu veux la réparation"
            else "🔧 Impossible de réveiller le réparateur : $err",
            "Réparateur"
        )
    }

    /** Une réparation prête, pas encore annoncée à David ? (hors du fil principal) */
    fun poll(context: Context): Proposal? {
        if (!Docteur666.hasRoutine(context)) return null
        val json = runCatching {
            val c = (URL(STATE_URL + "?t=" + System.currentTimeMillis() / 60_000L).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000; readTimeout = 8_000; useCaches = false
            }
            try { if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null } finally { c.disconnect() }
        }.getOrNull() ?: return null
        val prop = parseState(json) ?: return null
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.getStringSet("answered", emptySet()).orEmpty().contains(prop.id)) return null
        p.edit().putString("pending_id", prop.id).putString("pending_title", prop.title).putString("pending_summary", prop.summary).apply()
        // la cloche une seule fois par réparation ; elle reste dans le Necronomicon jusqu'à la réponse
        if (p.getString("announced", null) == prop.id) return null
        p.edit().putString("announced", prop.id).apply()
        return prop
    }

    /** La réparation qui attend la réponse de David (pour le Necronomicon). */
    fun pending(context: Context): Proposal? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val id = p.getString("pending_id", null) ?: return null
        if (p.getStringSet("answered", emptySet()).orEmpty().contains(id)) return null
        return Proposal(id, p.getString("pending_title", "").orEmpty(), p.getString("pending_summary", "").orEmpty())
    }

    /** La réponse de David (hors du fil principal). Null si c'est parti, sinon pourquoi pas. */
    fun answer(context: Context, id: String, yes: Boolean): String? {
        val err = Docteur666.fireRoutine(context, (if (yes) "PUBLIER " else "ABANDONNER ") + id)
        if (err == null) {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val set = p.getStringSet("answered", emptySet()).orEmpty().toMutableSet().apply { add(id) }
            p.edit().putStringSet("answered", set).remove("pending_id").apply()
            Announce666.log(
                context,
                if (yes) "🔧 Réparation acceptée : Claude la publie à son prochain passage (d'ici 3 h), puis la mise à jour arrive comme d'habitude"
                else "🔧 Réparation refusée : Claude la range",
                "Réparateur"
            )
        }
        return err
    }
}
