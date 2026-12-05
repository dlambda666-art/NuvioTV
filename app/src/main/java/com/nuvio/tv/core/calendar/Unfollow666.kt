package com.nuvio.tv.core.calendar

import android.content.Context

/**
 * 5/12 (David : « NXT, il continue à me le proposer malgré qu'il n'y ait pas de VF et que je l'ai retiré de la
 * bibliothèque ») : une série que tu retires de la bibliothèque n'est plus suivie (calendrier, cri VF, cloche),
 * même si elle est dans ton historique des 90 derniers jours. Elle revient si tu la remets dans la
 * bibliothèque, ou si tu en regardes un épisode après l'avoir retirée.
 */
object Unfollow666 {
    private const val PREFS = "666tv_suivi"

    /**
     * Compare la bibliothèque d'aujourd'hui à celle de la dernière fois : ce qui a disparu est « abandonné »
     * (avec la date). Bibliothèque vide = pas encore chargée → on ne touche à rien.
     * [recent] (id, nom) : une seule fois, NXT déjà retiré avant cette version est abandonné aussi.
     */
    fun update(context: Context, library: List<Pair<String, String>>, recent: List<Pair<String, String>>): Map<String, Long> {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val dropped = load(p.getString("dropped", "").orEmpty()).toMutableMap()
        if (library.isEmpty()) return dropped
        val now = System.currentTimeMillis()
        val libIds = library.map { key(it.first) }.toSet()
        val seen = p.getStringSet("seen", null)
        val ed = p.edit()
        if (seen != null) {
            nextDropped(seen, libIds, dropped, now)
        } else if (!p.getBoolean("nxt_migre", false)) {
            // première fois : NXT, retiré avant que Frank sache noter les retraits
            recent.filter { (id, name) -> key(id) !in libIds && isNxt(name) }.forEach { dropped.putIfAbsent(key(it.first), now) }
            ed.putBoolean("nxt_migre", true)
        }
        libIds.forEach { dropped.remove(it) }
        ed.putStringSet("seen", libIds).putString("dropped", save(dropped)).apply()
        return dropped
    }

    /** Règle pure (testée) : séries vues dans la bibliothèque la dernière fois et absentes maintenant → abandonnées. */
    fun nextDropped(seen: Set<String>, library: Set<String>, dropped: MutableMap<String, Long>, now: Long) {
        (seen - library).forEach { dropped.putIfAbsent(it, now) }
    }

    /** Règle pure (testée) : abandonnée, sauf si regardée après l'abandon. */
    fun isDropped(dropped: Map<String, Long>, id: String, watchedAt: Long): Boolean {
        val at = dropped[key(id)] ?: return false
        return watchedAt < at
    }

    fun isNxt(name: String): Boolean = Regex("""(?i)\bNXT\b""").containsMatchIn(name)

    private fun key(id: String) = id.substringBefore(':').lowercase()
    private fun load(s: String): Map<String, Long> = s.split(';').mapNotNull {
        val k = it.substringBefore('='); val v = it.substringAfter('=', "").toLongOrNull()
        if (k.isBlank() || v == null) null else k to v
    }.toMap()
    private fun save(m: Map<String, Long>) = m.entries.joinToString(";") { "${it.key}=${it.value}" }
}
