package com.nuvio.tv.core.tools

import android.content.Context
import kotlin.math.pow

/**
 * 6/12 (David : « Frank apprend tout seul quelques trucs… je veux renforcer ça, lui faire apprendre tout ce
 * qu'il peut, dans toutes les orientations » — « Frank, it's alive ! ») : le cerveau de Frank.
 *
 * Un petit carnet, gardé sur CETTE Shield seulement (rien ne part ailleurs), où Frank note ce qui marche et ce
 * qui rate, et s'en sert tout seul :
 *  - les cavaliers : démarrages réussis, temps de démarrage, échecs, coupures → la lecture auto passe d'abord
 *    par ceux qui marchent chez toi (jamais au prix de la VF ni de la qualité : ces règles passent avant) ;
 *  - la mémoire : un Frank mort pendant un film (mémoire, signal, plantage natif) → la réserve du lecteur de
 *    cette Shield baisse d'un cran ; elle remonte toute seule après 5 jours sans souci ;
 *  - tes heures : quand tu lances un film / un épisode → aux heures habituelles, Frank prépare d'avance les
 *    liens du premier titre de la morgue ;
 *  - les génériques : quand tu sautes toi-même le début d'un épisode, Frank retient où ; deux épisodes
 *    d'accord → le bouton « Passer l'intro » apparaît sur les suivants (si aucune base ne le connaît) ;
 *  - les mises à jour : une version qui plante dans les 2 h après son installation est repérée.
 *
 * Tout est visible (Rapport « Ce que Frank a appris », Outils 666 › Docteur) et s'efface d'un bouton.
 */
object Cerveau666 {
    private const val PREFS = "666tv_cerveau"
    private const val DAY = 86_400_000L

    // ------------------------------------------------------------------ règles pures (testées)

    /** Fiabilité d'un cavalier : (réussites + 1) / (essais + 2) — un cavalier inconnu vaut 0,5. */
    fun reliability(ok: Int, fail: Int): Float = (ok + 1f) / (ok + fail + 2f)

    /** Un cavalier est « à éviter » s'il a été essayé au moins 4 fois et rate plus qu'il ne marche. */
    fun isBad(ok: Int, fail: Int): Boolean = ok + fail >= 4 && reliability(ok, fail) < 0.45f

    /** Les compteurs vieillissent : au-delà de 40 essais, on divise tout par deux (le récent compte plus). */
    fun aged(ok: Int, fail: Int, cuts: Int): Triple<Int, Int, Int> =
        if (ok + fail > 40) Triple(ok / 2, fail / 2, cuts / 2) else Triple(ok, fail, cuts)

    /** Coups de mémoire encore « actifs » : un coup s'efface tous les 5 jours sans souci. */
    fun activeStrikes(strikes: Int, daysSinceLast: Long): Int =
        (strikes - (daysSinceLast.coerceAtLeast(0) / 5).toInt()).coerceAtLeast(0)

    /** Réserve du lecteur apprise : -15 % par coup actif, jamais sous la moitié ni sous 80 Mo. */
    fun learnedCapMb(limitMb: Int, active: Int): Int {
        if (active <= 0 || limitMb <= 80) return limitMb
        val factor = 0.85.pow(active).coerceAtLeast(0.5)
        return ((limitMb * factor).toInt() / 5 * 5).coerceAtLeast(80).coerceAtMost(limitMb)
    }

    /** Une heure habituelle : au moins 3 lancements à cette heure-là (ou l'heure d'avant) sur les 28 derniers jours. */
    fun usualHour(startHours: List<Pair<Long, Int>>, now: Long, hourNow: Int): Boolean =
        startHours.count { (at, h) -> now - at in 0..(28 * DAY) && (h == hourNow || (h + 1) % 24 == hourNow) } >= 3

    /** Deux sauts du début d'épisode « d'accord » : même départ et même arrivée à 20 s près. */
    fun introAgree(a: Pair<Double, Double>, b: Pair<Double, Double>): Boolean =
        kotlin.math.abs(a.first - b.first) <= 20.0 && kotlin.math.abs(a.second - b.second) <= 20.0

    /** Un saut fait à la main ressemble-t-il à « passer le générique » ? Début d'épisode, 20 s à 3 min sautées. */
    fun looksLikeIntroSkip(fromS: Double, toS: Double): Boolean {
        val d = toS - fromS
        return fromS <= 15 * 60.0 && d in 20.0..180.0
    }

    /** L'intro apprise : la plus récente observation qui est d'accord avec une autre (moyenne des deux). */
    fun learnedIntro(seen: List<Pair<Double, Double>>): Pair<Double, Double>? {
        for (i in seen.indices.reversed()) for (j in (i - 1) downTo 0) {
            if (introAgree(seen[i], seen[j])) {
                return ((seen[i].first + seen[j].first) / 2) to ((seen[i].second + seen[j].second) / 2)
            }
        }
        return null
    }

    /**
     * 14/12 (David : La Quatrième Dimension, il saute ~2 min chaque soir et rien n'est appris) : chaque épisode a
     * une introduction de longueur différente avant le générique, donc le départ change. On retient la DURÉE
     * sautée : deux sauts de même longueur (à 20 s près) → (début de la fenêtre, fin de la fenêtre, durée).
     */
    fun learnedIntroByDuration(seen: List<Pair<Double, Double>>): Triple<Double, Double, Double>? {
        for (i in seen.indices.reversed()) for (j in (i - 1) downTo 0) {
            val a = seen[i]; val b = seen[j]
            if (kotlin.math.abs((a.second - a.first) - (b.second - b.first)) <= 20.0) {
                val starts = seen.map { it.first }
                val dur = ((a.second - a.first) + (b.second - b.first)) / 2
                return Triple((starts.min() - 30.0).coerceAtLeast(0.0), starts.max() + 60.0, dur)
            }
        }
        return null
    }

    // ------------------------------------------------------------------ carnet

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Cavaliers à éviter (lus par la lecture auto, sans toucher au disque). */
    @Volatile private var badCavaliers: Set<String> = emptySet()

    fun init(context: Context) = runCatching { refreshBad(context) }

    private fun refreshBad(context: Context) {
        val p = prefs(context)
        badCavaliers = cavaliers(context).filter { (name, s) -> isBad(s.first, s.second) && name.isNotBlank() }
            .keys.toSet().also { p.edit().putStringSet("bad", it).apply() }
    }

    /** 0 = cavalier qui marche (ou pas encore jugé), 1 = cavalier qui rate souvent chez toi. */
    fun cavalierRank(cavalier: String?): Int = if (cavalier != null && cavalier in badCavaliers) 1 else 0

    private fun cavaliers(context: Context): Map<String, Triple<Int, Int, Int>> =
        prefs(context).all.keys.filter { it.startsWith("src_ok_") }.map { it.removePrefix("src_ok_") }
            .associateWith { n ->
                val p = prefs(context)
                Triple(p.getInt("src_ok_$n", 0), p.getInt("src_fail_$n", 0), p.getInt("src_cut_$n", 0))
            }

    private fun bumpSource(context: Context, cavalier: String?, ok: Int, fail: Int, cut: Int, startMs: Long = 0L) {
        val n = cavalier?.takeIf { it.isNotBlank() }?.take(40) ?: return
        runCatching {
            val p = prefs(context)
            val (o, f, c) = aged(p.getInt("src_ok_$n", 0) + ok, p.getInt("src_fail_$n", 0) + fail, p.getInt("src_cut_$n", 0) + cut)
            val ed = p.edit().putInt("src_ok_$n", o).putInt("src_fail_$n", f).putInt("src_cut_$n", c)
            if (startMs > 0) {
                // temps de démarrage : moyenne glissante
                val avg = p.getLong("src_ms_$n", 0L)
                ed.putLong("src_ms_$n", if (avg <= 0) startMs else (avg * 3 + startMs) / 4)
            }
            ed.apply()
            refreshBad(context)
        }
    }

    fun sourceOk(context: Context, cavalier: String?, startMs: Long) = bumpSource(context, cavalier, 1, 0, 0, startMs)
    fun sourceFail(context: Context, cavalier: String?) = bumpSource(context, cavalier, 0, 1, 0)
    fun sourceCut(context: Context, cavalier: String?) = bumpSource(context, cavalier, 0, 0, 1)

    // --- mémoire de cette Shield

    fun memoryStrike(context: Context, why: String, now: Long = System.currentTimeMillis()) = runCatching {
        val p = prefs(context)
        val active = activeStrikes(p.getInt("mem_strikes", 0), (now - p.getLong("mem_last", 0L)) / DAY)
        p.edit().putInt("mem_strikes", active + 1).putLong("mem_last", now).putString("mem_why", why.take(80)).apply()
        Announce666.log(context, "🧠 Frank a appris : la réserve du lecteur était trop grande pour cette Shield ($why) → un cran plus bas", "cerveau")
    }

    /** La réserve du lecteur, corrigée par ce que Frank a appris sur cette Shield. */
    fun memCapMb(context: Context, limitMb: Int, now: Long = System.currentTimeMillis()): Int = runCatching {
        val p = prefs(context)
        learnedCapMb(limitMb, activeStrikes(p.getInt("mem_strikes", 0), (now - p.getLong("mem_last", 0L)) / DAY))
    }.getOrDefault(limitMb)

    // --- heures habituelles

    private fun starts(context: Context): List<Pair<Long, Int>> =
        prefs(context).getString("starts", "").orEmpty().split(';').mapNotNull {
            val (a, h) = it.split(',').takeIf { l -> l.size == 2 } ?: return@mapNotNull null
            (a.toLongOrNull() ?: return@mapNotNull null) to (h.toIntOrNull() ?: return@mapNotNull null)
        }

    fun playStarted(context: Context, now: Long = System.currentTimeMillis()) = runCatching {
        val h = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).hour
        val list = (starts(context).filter { now - it.first < 28 * DAY } + (now to h)).takeLast(80)
        // au plus un lancement par heure (un zapping ne compte qu'une fois)
        val dedup = list.distinctBy { it.first / 3_600_000L }
        prefs(context).edit().putString("starts", dedup.joinToString(";") { "${it.first},${it.second}" }).apply()
    }

    fun isUsualHour(context: Context, now: Long = System.currentTimeMillis()): Boolean = runCatching {
        usualHour(starts(context), now, java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).hour)
    }.getOrDefault(false)

    // --- génériques appris

    private fun introSeen(context: Context, series: String): List<Pair<Double, Double>> =
        prefs(context).getString("intro_$series", "").orEmpty().split(';').mapNotNull {
            val (a, b) = it.split(',').takeIf { l -> l.size == 2 } ?: return@mapNotNull null
            (a.toDoubleOrNull() ?: return@mapNotNull null) to (b.toDoubleOrNull() ?: return@mapNotNull null)
        }

    fun noteIntroSkip(context: Context, series: String?, fromS: Double, toS: Double, relay: Boolean = true) = runCatching {
        if (series.isNullOrBlank()) return@runCatching
        fun t(x: Double) = "%d:%02d".format((x / 60).toInt(), (x % 60).toInt())
        // 30/12 : chaque saut est noté dans le Rapport (pris ou ignoré, et pourquoi)
        if (!looksLikeIntroSkip(fromS, toS)) {
            if (relay && fromS <= 15 * 60.0) Announce666.log(context, "🧠 Saut ignoré ${t(fromS)} → ${t(toS)} (${(toS - fromS).toInt()} s : un générique fait 20 s à 3 min)", "cerveau")
            return@runCatching
        }
        // 30/12 : les deux Shields apprennent ensemble (le saut est aussi envoyé à l'autre)
        if (relay) Lien666.sendIntro(series, fromS, toS)
        val had = learnedIntro(introSeen(context, series)) != null || learnedIntroByDuration(introSeen(context, series)) != null
        val list = (introSeen(context, series) + (fromS to toS)).takeLast(4)
        if (!had) Announce666.log(context, "🧠 Saut du générique noté ${t(fromS)} → ${t(toS)}" + (if (relay) "" else " (vu sur l'autre Shield)") + " · ${list.size}/2 pour apprendre", "cerveau")
        prefs(context).edit().putString("intro_$series", list.joinToString(";") { "%.1f,%.1f".format(java.util.Locale.US, it.first, it.second) }).apply()
        if (!had && (learnedIntro(list) != null || learnedIntroByDuration(list) != null)) {
            Announce666.log(context, "🧠 Frank a appris le générique de cette série → bouton « Passer l'intro » (ou saut tout seul s'il est toujours au même endroit) sur les prochains épisodes", "cerveau")
        }
    }

    fun learnedIntro(context: Context, series: String?): Pair<Double, Double>? =
        series?.takeIf { it.isNotBlank() }?.let { runCatching { learnedIntro(introSeen(context, it)) }.getOrNull() }

    fun learnedIntroByDuration(context: Context, series: String?): Triple<Double, Double, Double>? =
        series?.takeIf { it.isNotBlank() }?.let { runCatching { learnedIntroByDuration(introSeen(context, it)) }.getOrNull() }

    // --- versions qui plantent

    fun versionOpened(context: Context, version: String?, now: Long = System.currentTimeMillis()) = runCatching {
        prefs(context).edit().putString("ver_name", version).putLong("ver_at", now).putInt("ver_deaths", 0).apply()
    }

    /** Frank est mort : si c'est dans les 2 h après une mise à jour, la version est suspecte. */
    fun deathAfterUpdate(context: Context, at: Long) = runCatching {
        val p = prefs(context)
        val v = p.getString("ver_name", null) ?: return@runCatching
        if (at - p.getLong("ver_at", 0L) !in 0..(2 * 3_600_000L)) return@runCatching
        val n = p.getInt("ver_deaths", 0) + 1
        p.edit().putInt("ver_deaths", n).apply()
        if (n == 2) {
            p.edit().putString("ver_bad", v).apply()
            Announce666.log(context, "🧠 La version $v a planté 2 fois dans les 2 h après son installation (le Docteur est prévenu)", "cerveau")
            Docteur666.report(context, "mise à jour", "La version $v de Frank a planté 2 fois dans les 2 heures qui ont suivi son installation.")
        }
    }

    // ------------------------------------------------------------------ ce que Frank a appris

    fun lines(context: Context, now: Long = System.currentTimeMillis()): List<String> = runCatching {
        val p = prefs(context)
        val out = mutableListOf<String>()
        cavaliers(context).entries.sortedByDescending { it.value.first + it.value.second }.forEach { (n, s) ->
            val ms = p.getLong("src_ms_$n", 0L)
            out += "Cavalier $n : ${s.first} démarrage(s) réussi(s), ${s.second} raté(s), ${s.third} coupure(s)" +
                (if (ms > 0) ", démarre en ~${ms / 1000} s" else "") +
                (if (isBad(s.first, s.second)) " → passe en dernier" else "")
        }
        val active = activeStrikes(p.getInt("mem_strikes", 0), (now - p.getLong("mem_last", 0L)) / DAY)
        out += if (active > 0) "Mémoire : réserve du lecteur baissée de $active cran(s) (dernier souci : ${p.getString("mem_why", "?")})"
        else "Mémoire : aucun souci appris sur cette Shield"
        val hours = starts(context).filter { now - it.first < 28 * DAY }.groupingBy { it.second }.eachCount()
            .filter { it.value >= 3 }.keys.sorted()
        out += if (hours.isEmpty()) "Heures habituelles : pas encore assez de soirées pour savoir"
        else "Heures habituelles : " + hours.joinToString(", ") { "${it}h" } + " (liens de la morgue préparés d'avance)"
        val introKeys = p.all.keys.filter { it.startsWith("intro_") }
        val intros = introKeys.count { k -> introSeen(context, k.removePrefix("intro_")).let { learnedIntro(it) != null || learnedIntroByDuration(it) != null } }
        out += "Génériques appris : $intros série(s)"
        // 14/12 : les sauts vus, pour comprendre ce que Frank retient
        introKeys.forEach { k ->
            val seen = introSeen(context, k.removePrefix("intro_"))
            if (seen.isNotEmpty()) out += "  sauts vus ${k.removePrefix("intro_")} : " +
                seen.joinToString(" · ") { "%d:%02d → %d:%02d".format((it.first / 60).toInt(), (it.first % 60).toInt(), (it.second / 60).toInt(), (it.second % 60).toInt()) }
        }
        p.getString("ver_bad", null)?.let { out += "Version qui a planté après installation : $it" }
        out
    }.getOrDefault(emptyList())

    // ------------------------------------------------------------------ 16/12 : un seul cerveau pour les deux Shields

    /** Règle pure (testée) : les sauts vus des deux Shields, sans doublon (à 2 s près), les 4 derniers. */
    fun mergeIntros(mine: List<Pair<Double, Double>>, theirs: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
        val out = mine.toMutableList()
        theirs.forEach { t -> if (out.none { kotlin.math.abs(it.first - t.first) < 2 && kotlin.math.abs(it.second - t.second) < 2 }) out += t }
        return out.takeLast(4)
    }

    /** Règle pure (testée) : les lancements des deux Shields (28 jours, un par heure au plus). */
    fun mergeStarts(mine: List<Pair<Long, Int>>, theirs: List<Pair<Long, Int>>, now: Long): List<Pair<Long, Int>> =
        (mine + theirs).filter { now - it.first < 28 * DAY }.sortedBy { it.first }.distinctBy { it.first / 3_600_000L }.takeLast(80)

    /** Ce que cette Shield a appris (génériques, heures, cavaliers), pour l'autre. Rien de secret. */
    fun exportJson(context: Context): org.json.JSONObject = runCatching {
        val p = prefs(context)
        val o = org.json.JSONObject()
        val intros = org.json.JSONObject()
        p.all.keys.filter { it.startsWith("intro_") }.forEach { k -> intros.put(k.removePrefix("intro_"), p.getString(k, "")) }
        o.put("intros", intros)
        o.put("starts", p.getString("starts", ""))
        val cav = org.json.JSONObject()
        cavaliers(context).forEach { (n, t) -> cav.put(n, org.json.JSONArray(listOf(t.first, t.second, t.third, p.getLong("src_ms_$n", 0L)))) }
        o.put("cavaliers", cav)
        // 18/12 : ce que Frank a appris de l'usage (Savoir666) voyage aussi
        o.put("savoir", Savoir666.exportJson(context))
        o
    }.getOrDefault(org.json.JSONObject())

    /** Fusionne le cerveau de l'autre Shield dans celui-ci (rien n'est effacé). Renvoie le nombre de séries apprises en plus. */
    fun importJson(context: Context, o: org.json.JSONObject, now: Long = System.currentTimeMillis()): Int = runCatching {
        val p = prefs(context)
        val ed = p.edit()
        var newSeries = 0
        o.optJSONObject("intros")?.let { intros ->
            intros.keys().forEach { series ->
                val theirs = intros.optString(series).split(';').mapNotNull {
                    val (a, b) = it.split(',').takeIf { l -> l.size == 2 } ?: return@mapNotNull null
                    (a.toDoubleOrNull() ?: return@mapNotNull null) to (b.toDoubleOrNull() ?: return@mapNotNull null)
                }
                val mine = introSeen(context, series)
                val merged = mergeIntros(mine, theirs)
                if (merged != mine) {
                    val knewBefore = learnedIntro(mine) != null || learnedIntroByDuration(mine) != null
                    if (!knewBefore && (learnedIntro(merged) != null || learnedIntroByDuration(merged) != null)) newSeries++
                    ed.putString("intro_$series", merged.joinToString(";") { "%.1f,%.1f".format(java.util.Locale.US, it.first, it.second) })
                }
            }
        }
        val theirStarts = o.optString("starts").split(';').mapNotNull {
            val (a, h) = it.split(',').takeIf { l -> l.size == 2 } ?: return@mapNotNull null
            (a.toLongOrNull() ?: return@mapNotNull null) to (h.toIntOrNull() ?: return@mapNotNull null)
        }
        if (theirStarts.isNotEmpty()) ed.putString("starts", mergeStarts(starts(context), theirStarts, now).joinToString(";") { "${it.first},${it.second}" })
        o.optJSONObject("cavaliers")?.let { cav ->
            cav.keys().forEach { n ->
                val a = cav.optJSONArray(n) ?: return@forEach
                // le plus grand des deux compteurs (les ajouter compterait deux fois à chaque échange)
                ed.putInt("src_ok_$n", maxOf(p.getInt("src_ok_$n", 0), a.optInt(0)))
                ed.putInt("src_fail_$n", maxOf(p.getInt("src_fail_$n", 0), a.optInt(1)))
                ed.putInt("src_cut_$n", maxOf(p.getInt("src_cut_$n", 0), a.optInt(2)))
                if (p.getLong("src_ms_$n", 0L) <= 0L && a.optLong(3) > 0L) ed.putLong("src_ms_$n", a.optLong(3))
            }
        }
        ed.apply()
        refreshBad(context)
        o.optJSONObject("savoir")?.let { runCatching { Savoir666.importJson(context, it) } }
        if (newSeries > 0) Announce666.log(context, "🧠 Un seul cerveau : Frank connaît maintenant le générique de $newSeries série(s) apprise(s) sur l'autre Shield", "cerveau")
        newSeries
    }.getOrDefault(0)

    /** Tout oublier (le bouton d'Outils 666). */
    fun forget(context: Context) = runCatching {
        prefs(context).edit().clear().apply()
        context.deleteSharedPreferences("666tv_moteur")   // 14/12 : la mémoire du lecteur n'existe plus
        badCavaliers = emptySet()
        Announce666.log(context, "🧠 Frank a tout oublié (carnet d'apprentissage effacé)", "cerveau")
    }
}
