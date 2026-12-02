package com.nuvio.tv.core.tools

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.launch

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

    /** 02/12 : la fausse panne du bouton « Simuler une panne » (le Docteur sait que c'est un exercice). */
    const val EXERCICE = "EXERCICE demandé par David (fausse panne, aucune action ne sera faite) : le cavalier Lumio666 " +
        "ne renvoie plus aucun lien depuis 2 jours, son serveur répond HTTP 502. Diagnostique comme si c'était vrai."

    data class Answer(val diagnostic: String, val action: String, val target: String?, val bug: Boolean = false)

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
{"diagnostic": "...", "action": "rien|retester|pause", "cible": "id du cavalier ou null", "bug": true|false}

- diagnostic : 1 à 3 phrases simples en français, tutoiement, sans jargon : ce qui se passe, si c'est chez
  David (Shield, réseau de la maison) ou chez le service en face, et s'il doit faire quelque chose
  (sinon dis-le). Si c'est un vrai bug de Frank, termine par « → à montrer à Claude ».
- action : « retester » si la panne a l'air passagère (coupure, délai dépassé) ; « pause » seulement si un
  cavalier entier est en panne depuis au moins 2 jours ET le met en retard pour rien (cible = son id) ;
  sinon « rien ». En cas de doute : « rien ».
- bug : true SEULEMENT si la panne vient clairement du code de Frank lui-même (plantage avec des lignes de code
  com.nuvio…, comportement absurde de l'appli), pas d'un service en face, du réseau ou d'un lien mort. Sinon false.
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
        Answer(diag, if (action == "pause" && target == null) "rien" else action, target, o.optBoolean("bug", false))
    }.getOrNull()

    // ---------- l'appel ----------

    sealed class Result {
        data class Ok(val answer: Answer, val costMicros: Long) : Result()
        data class Skipped(val why: String) : Result()
    }

    /** À appeler hors du fil principal. */
    fun diagnose(context: Context, panne: String): Result {
        val rapport = runCatching { Rapport666.build(context) }.getOrDefault("(rapport indisponible)")
        val user = scrub("PANNE QUI VIENT DE SONNER :\n$panne\n\nRAPPORT DE LA SHIELD :\n" + rapport.take(60_000))
        return when (val c = callClaude(context, SYSTEM, user, 500)) {
            is Call.Failed -> Result.Skipped(c.why)
            is Call.Done -> parseAnswer(c.text)?.let { Result.Ok(it, c.costMicros) } ?: Result.Skipped("réponse illisible")
        }
    }

    sealed class Call {
        data class Done(val text: String, val costMicros: Long) : Call()
        data class Failed(val why: String) : Call()
    }

    /** 02/12 : un appel à Claude (Haiku), partagé par le Docteur et le Juge ; compte la dépense, respecte le plafond. */
    fun callClaude(context: Context, system: String, user: String, maxTokens: Int): Call {
        val k = key(context)
        if (k.isBlank()) return Call.Failed("pas de clé")
        if (spentMicros(context) >= CAP_MICROS) return Call.Failed("plafond du mois atteint (3 $)")
        val body = JSONObject()
            .put("model", MODEL)
            .put("max_tokens", maxTokens)
            .put("system", system)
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
                return Call.Failed(when (code) {
                    401 -> "clé refusée (à refaire sur /docteur)"
                    402, 403 -> "compte Claude sans crédit"
                    429 -> "trop d'appels, réessai plus tard"
                    else -> "HTTP $code"
                })
            }
            val resp = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val usage = resp.optJSONObject("usage")
            val cost = costMicros(usage?.optInt("input_tokens") ?: 0, usage?.optInt("output_tokens") ?: 0)
            addSpent(context, cost)
            val text = resp.optJSONArray("content")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.filter { it.optString("type") == "text" }
                    .joinToString("") { it.optString("text") }
            }.orEmpty()
            Call.Done(text, cost)
        } catch (t: Throwable) {
            Call.Failed("pas de réponse (${t.javaClass.simpleName})")
        } finally {
            conn.disconnect()
        }
    }

    // ---------- 02/12 : toutes les pannes (lecteur, plantages, coupures), pas seulement les cavaliers ----------

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    /** Règle pure (testée) : peut-on appeler le Docteur pour ce genre de panne ? (30 min entre deux du même genre, 12 par jour) */
    fun mayReport(lastSameKindAt: Long, todayCount: Int, now: Long): Boolean =
        now - lastSameKindAt >= 30 * 60_000L && todayCount < 12

    /**
     * Une panne vue ailleurs que dans le test des cavaliers : diagnostic au journal de bord (aucune action),
     * et si c'est un vrai bug de Frank, Claude est réveillé pour le réparer (étage 2, voir Reparation666).
     */
    fun report(context: Context, kind: String, panne: String) {
        val app = context.applicationContext
        if (!hasKey(app)) return
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val day = java.time.LocalDate.now().toString()
        val count = if (p.getString("rep_day", null) == day) p.getInt("rep_count", 0) else 0
        if (!mayReport(p.getLong("rep_$kind", 0L), count, now)) return
        p.edit().putLong("rep_$kind", now).putString("rep_day", day).putInt("rep_count", count + 1).apply()
        scope.launch {
            when (val r = diagnose(app, panne)) {
                is Result.Skipped -> Announce666.log(app, "🩺 Docteur Frank n'a pas pu examiner la panne : ${r.why}", "Docteur Frank")
                is Result.Ok -> {
                    Announce666.log(app, "🩺 Docteur Frank : ${r.answer.diagnostic}", "Docteur Frank")
                    if (r.answer.bug) Reparation666.wake(app, panne, r.answer.diagnostic)
                }
            }
        }
    }

    // ---------- 02/12 : le réparateur (étage 2) : la tâche Claude Code « Réparateur de Frank » ----------

    fun routineUrl(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("routine_url", "").orEmpty()
    fun routineToken(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("routine_token", "").orEmpty()
    fun hasRoutine(context: Context): Boolean = routineUrl(context).isNotBlank() && routineToken(context).isNotBlank()

    /** Règle pure (testée) : l'adresse d'une tâche Claude Code déclenchable (…/routines/trig_…/fire). */
    fun looksLikeRoutineUrl(url: String): Boolean =
        Regex("""^https://api\.anthropic\.com/v1/claude_code/routines/trig_[A-Za-z0-9]+/fire$""").matches(url.trim())

    fun setRoutine(context: Context, url: String, token: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("routine_url", url.trim()).putString("routine_token", token.trim()).apply()
    }

    /** Réveille la tâche « Réparateur de Frank » avec ce texte. Null si c'est parti, sinon pourquoi pas. */
    fun fireRoutine(context: Context, text: String): String? {
        if (!hasRoutine(context)) return "pas de réparateur branché"
        val conn = (URL(routineUrl(context)).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 15_000; readTimeout = 30_000
            setRequestProperty("Authorization", "Bearer " + routineToken(context))
            setRequestProperty("anthropic-beta", "experimental-cc-routine-2026-04-01")
            setRequestProperty("anthropic-version", "2023-06-01")
            setRequestProperty("Content-Type", "application/json")
        }
        return try {
            conn.outputStream.use { it.write(JSONObject().put("text", text).toString().toByteArray()) }
            when (val code = conn.responseCode) {
                in 200..299 -> null
                401 -> "jeton du réparateur refusé (à refaire sur /docteur)"
                429 -> "trop de réveils cette heure-ci"
                else -> "HTTP $code"
            }
        } catch (t: Throwable) {
            "pas de réponse (${t.javaClass.simpleName})"
        } finally { conn.disconnect() }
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
<h2 style="color:#5be36b;margin-top:32px">🔧 Réparateur (étage 2)</h2>
<p>Réparateur branché : ${if (hasRoutine(context)) "<span class=ok>oui</span>" else "<span class=ko>non</span>"}</p>
<form method="post" action="$PATH"><p>L'adresse de la tâche « Réparateur de Frank » (elle finit par /fire) et son jeton.</p>
<input name="routine_url" type="text" autocomplete="off" autocorrect="off" autocapitalize="off" spellcheck="false" placeholder="https://api.anthropic.com/v1/claude_code/routines/trig_…/fire">
<input name="routine_token" type="text" autocomplete="off" autocorrect="off" autocapitalize="off" spellcheck="false" placeholder="sk-ant-oat01-…" style="margin-top:10px">
<button type="submit">Brancher sur les deux Shield</button></form>
</body></html>"""
    }

    /** 02/12 : envoie l'adresse et le jeton du réparateur à l'autre Shield. */
    fun forwardRoutineToPeer(base: String, url: String, token: String): Boolean = runCatching {
        val conn = (URL(base + PATH).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 4_000; readTimeout = 6_000
            setRequestProperty("content-type", "application/x-www-form-urlencoded")
        }
        val e = { v: String -> java.net.URLEncoder.encode(v, "UTF-8") }
        conn.outputStream.use { it.write(("routine_url=" + e(url) + "&routine_token=" + e(token) + "&relais=1").toByteArray()) }
        val ok = conn.responseCode in 200..299
        conn.disconnect(); ok
    }.getOrDefault(false)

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
