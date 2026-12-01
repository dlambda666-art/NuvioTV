package com.nuvio.tv.core.tools

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 01/12 (David : « que Frank s'auto-répare ») : le Docteur Frank.
 *
 * Quand la cloche sonne pour une panne (cavalier ou source en panne), Frank envoie le Rapport pour Claude
 * (le même texte filtré que la page /rapport : ni clé, ni token, ni lien de config) à Claude (Haiku), qui
 * répond par un diagnostic en clair et, au plus, UNE action prise dans une liste sûre fixée ici :
 *  - rien
 *  - retester : refaire le test des cavaliers dans 10 minutes
 *  - pause    : mettre un cavalier en pause 24 h (il revient tout seul)
 * Jamais rien d'autre. Le diagnostic va au Necronomicon (journal de bord).
 *
 * La clé API Claude de David reste sur la Shield (saisie depuis le téléphone : http://IP:8666/docteur),
 * jamais montrée ni envoyée ailleurs qu'à api.anthropic.com. Plafond de dépense : 3 $ par mois.
 */
object Docteur666 {
    private const val PREFS = "666tv_docteur"
    const val PATH = "/docteur"
    private const val MODEL = "claude-haiku-5-5"
    private const val API = "https://api.anthropic.com/v1/messages"

    /** Plafond mensuel en micro-dollars (3 $). */
    const val CAP_MICROS = 3_000_000L
    // Haiku 5.5, prompts < 100 000 jetons : 0,10 $ / million en entrée, 0,50 $ / million en sortie
    private const val IN_MICROS_PER_TOKEN = 0.10
    private const val OUT_MICROS_PER_TOKEN = 0.50

    val ACTIONS = setOf("rien", "retester", "pause")

    data class Answer(val diagnostic: String, val action: String, val target: String?)

    // ---------- clé ----------

    fun hasKey(context: Context): Boolean = key(context).isNotBlank()

    private fun key(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("key", "").orEmpty()

    fun setKey(context: Context, key: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("key", key.trim()).apply()
    }

    /** Règle pure (testée) : une clé API Claude plausible (on ne garde pas n'importe quoi). */
    fun looksLikeKey(key: String): Boolean = Regex("""^sk-ant-[A-Za-z0-9_\-]{20,}$""").matches(key.trim())

    // ---------- budget ----------

    private fun monthKey(now: Long): String = java.text.SimpleDateFormat("yyyy-MM", java.util.Locale.ROOT).format(java.util.Date(now))

    fun spentMicros(context: Context, now: Long = System.currentTimeMillis()): Long {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return if (p.getString("month", null) == monthKey(now)) p.getLong("spent", 0L) else 0L
    }

    private fun addSpent(context: Context, micros: Long, now: Long = System.currentTimeMillis()) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val m = monthKey(now)
        val base = if (p.getString("month", null) == m) p.getLong("spent", 0L) else 0L
        p.edit().putString("month", m).putLong("spent", base + micros).apply()
    }

    /** Règle pure (testée) : coût d'un appel en micro-dollars. */
    fun costMicros(inputTokens: Int, outputTokens: Int): Long =
        kotlin.math.ceil(inputTokens * IN_MICROS_PER_TOKEN + outputTokens * OUT_MICROS_PER_TOKEN).toLong()

    // ---------- texte envoyé ----------

    /** Règle pure (testée) : par sécurité, tout ce qui ressemble à une clé ou un lien de config est masqué. */
    fun scrub(text: String): String = text
        .replace(Regex("""sk-ant-[A-Za-z0-9_\-]+"""), "•••")
        .replace(Regex("""https?://\S*(?:manifest\.json|/[A-Za-z0-9_\-]{40,})\S*"""), "[lien masqué]")
        .replace(Regex("""(?<![A-Za-z0-9])[A-Za-z0-9_\-]{32,}(?![A-Za-z0-9])"""), "•••")

    private val SYSTEM = """
Tu es le Docteur Frank, le mécanicien intégré à FrankenStream (« Frank »), l'appli de films/séries en VF de David
sur ses deux Nvidia Shield (en bas : Shield Pro ; en haut : Shield tube). Les liens viennent de « cavaliers »
(plugins : Comet666, StreamFusion666, Lumio666, Wastream666) ; Comet666 interroge des sources (C411, YggReborn,
compte TorBox, AllDebrid). On te donne la panne qui vient de faire sonner la cloche et le Rapport de la Shield.

Réponds UNIQUEMENT par un objet JSON, sans rien autour :
{"diagnostic": "...", "action": "rien|retester|pause", "cible": "id du cavalier ou null"}

- diagnostic : 1 à 3 phrases simples en français, tutoiement, sans jargon : ce qui se passe, si c'est chez
  David (Shield, réseau de la maison) ou chez le service en face, et s'il doit faire quelque chose
  (sinon dis-le). Si c'est un vrai bug de Frank, termine par « → à montrer à Claude ».
- action : « retester » si la panne a l'air passagère (coupure, délai dépassé) ; « pause » seulement si un
  cavalier entier est en panne depuis au moins 2 jours ET le met en retard pour rien (cible = son id) ;
  sinon « rien ». En cas de doute : « rien ».
""".trim()

    /** Règle pure (testée) : lit la réponse de Claude (tolère un bloc ```json). Null si illisible. */
    fun parseAnswer(text: String): Answer? = runCatching {
        val start = text.indexOf('{'); val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val o = JSONObject(text.substring(start, end + 1))
        val diag = o.optString("diagnostic").trim().take(600)
        if (diag.isBlank()) return null
        val action = o.optString("action", "rien").trim().lowercase().takeIf { it in ACTIONS } ?: "rien"
        val target = o.optString("cible", "").trim().takeIf { it.isNotBlank() && it != "null" }
        Answer(diag, if (action == "pause" && target == null) "rien" else action, target)
    }.getOrNull()

    // ---------- l'appel ----------

    sealed class Result {
        data class Ok(val answer: Answer, val costMicros: Long) : Result()
        data class Skipped(val why: String) : Result()
    }

    /** À appeler hors du fil principal. */
    fun diagnose(context: Context, panne: String): Result {
        val k = key(context)
        if (k.isBlank()) return Result.Skipped("pas de clé")
        if (spentMicros(context) >= CAP_MICROS) return Result.Skipped("plafond du mois atteint (3 $)")
        val rapport = runCatching { Rapport666.build(context) }.getOrDefault("(rapport indisponible)")
        val user = scrub("PANNE QUI VIENT DE SONNER :\n$panne\n\nRAPPORT DE LA SHIELD :\n" + rapport.take(60_000))
        val body = JSONObject()
            .put("model", MODEL)
            .put("max_tokens", 500)
            .put("system", SYSTEM)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", user)))
        val conn = (URL(API).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true
            connectTimeout = 15_000; readTimeout = 60_000
            setRequestProperty("content-type", "application/json")
            setRequestProperty("x-api-key", k)
            setRequestProperty("anthropic-version", "2023-06-01")
        }
        return try {
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val why = when (code) {
                    401 -> "clé refusée (à refaire sur /docteur)"
                    402, 403 -> "compte Claude sans crédit"
                    429 -> "trop d'appels, réessai plus tard"
                    else -> "HTTP $code"
                }
                return Result.Skipped(why)
            }
            val resp = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val usage = resp.optJSONObject("usage")
            val cost = costMicros(usage?.optInt("input_tokens") ?: 0, usage?.optInt("output_tokens") ?: 0)
            addSpent(context, cost)
            val text = resp.optJSONArray("content")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.filter { it.optString("type") == "text" }
                    .joinToString("") { it.optString("text") }
            }.orEmpty()
            val answer = parseAnswer(text) ?: return Result.Skipped("réponse illisible")
            Result.Ok(answer, cost)
        } catch (t: Throwable) {
            Result.Skipped("pas de réponse (${t.javaClass.simpleName})")
        } finally {
            conn.disconnect()
        }
    }

    // ---------- pauses de 24 h ----------

    fun notePause(context: Context, scraperId: String, now: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("pause_$scraperId", now + 24 * 3_600_000L).apply()
    }

    /** Cavaliers dont la pause est finie (à remettre en marche). */
    fun duePauses(context: Context, now: Long = System.currentTimeMillis()): List<String> {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val due = p.all.filter { (k, v) -> k.startsWith("pause_") && v is Long && v <= now }.keys.map { it.removePrefix("pause_") }
        if (due.isNotEmpty()) p.edit().apply { due.forEach { remove("pause_$it") } }.apply()
        return due
    }

    // ---------- page du téléphone ----------

    fun page(context: Context, message: String? = null): String {
        val has = hasKey(context)
        val spent = spentMicros(context) / 1_000_000.0
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")
        return """<!doctype html><html lang="fr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Docteur Frank</title><style>body{background:#0b0908;color:#ddd;font-family:sans-serif;padding:18px;max-width:560px;margin:auto}
h1{color:#5be36b}input{width:100%;padding:12px;font-size:16px;background:#1a1410;color:#fff;border:1px solid #444;border-radius:8px;box-sizing:border-box}
button{margin-top:12px;padding:12px 18px;font-size:16px;background:#781010;color:#fff;border:0;border-radius:8px}.ok{color:#5be36b}.ko{color:#e55}</style></head><body>
<h1>🩺 Docteur Frank</h1>
${message?.let { "<p><b>${esc(it)}</b></p>" } ?: ""}
<p>Clé Claude sur cette Shield : ${if (has) "<span class=ok>oui</span>" else "<span class=ko>non</span>"}</p>
<p>Dépensé ce mois-ci : ${String.format(java.util.Locale.FRANCE, "%.3f", spent)} $ (plafond 3 $)</p>
<form method="post" action="$PATH"><p>Colle ta clé API Claude (elle commence par sk-ant-). Elle reste sur la Shield, elle n'est jamais réaffichée ensuite.</p>
<input name="cle" type="text" autocomplete="off" autocorrect="off" autocapitalize="off" spellcheck="false" placeholder="sk-ant-…"><button type="submit">Enregistrer sur les deux Shield</button></form>
</body></html>"""
    }

    /** Envoie la clé à l'autre Shield (même page, POST). */
    fun forwardToPeer(base: String, key: String): Boolean = runCatching {
        val conn = (URL(base + PATH).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 4_000; readTimeout = 6_000
            setRequestProperty("content-type", "application/x-www-form-urlencoded")
        }
        conn.outputStream.use { it.write(("cle=" + java.net.URLEncoder.encode(key, "UTF-8") + "&relais=1").toByteArray()) }
        val ok = conn.responseCode in 200..299
        conn.disconnect(); ok
    }.getOrDefault(false)
}
