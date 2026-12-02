package com.nuvio.tv.core.tools

import android.content.Context
import org.json.JSONObject
import kotlinx.coroutines.launch

/**
 * 02/12 (David : étage 3, « rendre le moteur intelligent ») : le Juge.
 *
 * Les cavaliers marquent « VF ? » un fichier dont le nom ne dit pas clairement s'il a la VF (groupe de
 * release inconnu, nom tronqué…). Le Juge envoie ces noms-là, et SEULEMENT ceux-là, à Claude (Haiku), en
 * arrière-plan, par paquets : VF, VOSTFR, VO ou « ? ». Le verdict est gardé sur la Shield ; la lecture auto
 * s'en sert dès la fois suivante (reprise, épisode suivant, lien suivant) : un « VF ? » jugé VF passe avec
 * les VF sûres, un « VF ? » jugé VO / VOSTFR passe en dernier. Jamais d'attente pendant une recherche.
 * Coût : quelques centièmes de centime par paquet ; même plafond que le Docteur (3 $ / mois).
 */
object Juge666 {
    private const val PREFS = "666tv_juge"
    private const val MAX_BATCH = 40
    private const val MAX_CALLS_PER_DAY = 20
    private const val MAX_KEPT = 3_000

    val VERDICTS = setOf("VF", "VOSTFR", "VO", "?")

    @Volatile private var app: Context? = null
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val queue = java.util.concurrent.ConcurrentLinkedQueue<String>()
    @Volatile private var scheduled = false
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    fun init(context: Context) {
        app = context.applicationContext
        runCatching {
            val o = JSONObject(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("v", "{}") ?: "{}")
            o.keys().forEach { k -> cache[k] = o.optString(k) }
        }
    }

    /** Règle pure (testée) : la clé d'un nom de fichier (minuscules, séparateurs unifiés, sans extension). */
    fun key(name: String): String =
        name.lowercase().substringBefore('\n').replace(Regex("""\.(mkv|mp4|avi|ts|m2ts)$"""), "")
            .replace(Regex("""[\s._\-\[\]()]+"""), " ").trim()

    /** Verdict connu pour ce nom (VF, VOSTFR, VO, ?) ou null. */
    fun verdict(name: String?): String? = name?.let { cache[key(it)] }

    /** Des noms « VF ? » vus dans une liste de liens : le Juge les examinera plus tard (en arrière-plan). */
    fun note(names: Collection<String>) {
        val ctx = app ?: return
        if (!Docteur666.hasKey(ctx)) return
        names.map { it.trim() }.filter { it.length in 8..300 }.forEach { n ->
            val k = key(n)
            if (!cache.containsKey(k) && queue.none { key(it) == k }) queue.add(n)
        }
        if (queue.isEmpty() || scheduled) return
        scheduled = true
        scope.launch {
            kotlinx.coroutines.delay(8_000L)   // on laisse la recherche finir
            try { judgeNow(ctx) } finally { scheduled = false }
        }
    }

    private val SYSTEM = """
Tu es le Juge de FrankenStream, une appli de films/séries en VF. On te donne des noms de fichiers vidéo
(releases de torrents) dont la langue n'est pas claire. Pour chacun, dis si la piste audio contient du français :
- "VF" : audio français (FRENCH, TRUEFRENCH, VFF, VFQ, VF2, MULTi avec français, ou groupe de release français connu)
- "VOSTFR" : audio original avec sous-titres français seulement
- "VO" : pas de français du tout
- "?" : impossible à dire
Réponds UNIQUEMENT par un objet JSON {"<nom exact>": "VF|VOSTFR|VO|?", ...}, sans rien autour. En cas de doute : "?".
""".trim()

    /** Règle pure (testée) : lit la réponse ; seuls les noms demandés et les verdicts connus sont gardés. */
    fun parseVerdicts(text: String, asked: List<String>): Map<String, String> =
        strictVerdicts(text, asked).ifEmpty { looseVerdicts(text, asked) }

    /** 02/12 : JSON pas tout à fait propre → on lit les paires « "nom": "VF" » une par une. */
    private fun looseVerdicts(text: String, asked: List<String>): Map<String, String> {
        val byKey = asked.associateBy { key(it) }
        val out = HashMap<String, String>()
        Regex(""""([^"\n]{4,300})"\s*:\s*"(VF|VOSTFR|VOST|VO|\?)"""", RegexOption.IGNORE_CASE).findAll(text).forEach { m ->
            val k = key(m.groupValues[1]); val v = m.groupValues[2].uppercase().let { if (it == "VOST") "VOSTFR" else it }
            if (byKey.containsKey(k)) out[k] = v
        }
        return out
    }

    private fun strictVerdicts(text: String, asked: List<String>): Map<String, String> = runCatching {
        val start = text.indexOf('{'); val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return emptyMap()
        val o = JSONObject(text.substring(start, end + 1))
        val byKey = asked.associateBy { key(it) }
        val out = HashMap<String, String>()
        o.keys().forEach { n ->
            val v = o.optString(n).trim().uppercase().let { if (it == "VOST" || it == "VOST-FR") "VOSTFR" else it }
            val k = key(n)
            if (v in VERDICTS && byKey.containsKey(k)) out[k] = v
        }
        out
    }.getOrDefault(emptyMap())

    private fun judgeNow(ctx: Context) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val day = java.time.LocalDate.now().toString()
        val count = if (p.getString("day", null) == day) p.getInt("count", 0) else 0
        if (count >= MAX_CALLS_PER_DAY) { queue.clear(); return }
        val batch = generateSequence { queue.poll() }.take(MAX_BATCH).toList()
        if (batch.isEmpty()) return
        p.edit().putString("day", day).putInt("count", count + 1).apply()
        val user = Docteur666.scrub(batch.joinToString("\n"))
        val call = Docteur666.callClaude(ctx, SYSTEM, user, 1_200)
        if (call !is Docteur666.Call.Done) return
        val verdicts = parseVerdicts(call.text, batch)
        if (verdicts.isEmpty()) return
        cache.putAll(verdicts)
        // on garde les plus récents si le carnet devient trop gros
        if (cache.size > MAX_KEPT) cache.keys.take(cache.size - MAX_KEPT).forEach { cache.remove(it) }
        p.edit().putString("v", JSONObject(cache as Map<*, *>).toString()).apply()
        val vf = verdicts.values.count { it == "VF" }
        Announce666.log(ctx, "⚖️ Le Juge a examiné ${batch.size} lien(s) « VF ? » : $vf en VF, ${verdicts.size - vf} sans VF ou douteux", "Juge")
    }

    fun knownCount(): Int = cache.size
}
