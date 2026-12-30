package com.nuvio.tv.core.tools

import android.content.Context
import com.nuvio.tv.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 30/12 (Cat Cam) : où un film est proposé légalement EN VF EN BELGIQUE, en séparant streaming, achat et
 * location. Il faut les deux preuves, sinon rien ne s'affiche :
 *  1. la VF vérifiée à la main sur la boutique belge ([VERIFIED]) : TMDB ne donne pas la langue audio ;
 *  2. l'offre toujours présente en Belgique chez TMDB (données JustWatch), pour ce mode précis.
 *
 * Indépendant de VfCheck666, du guetteur, des trackers et des cavaliers : n'écrit rien chez eux, ne lance
 * aucune recherche de liens et ne change ni le badge « VF » ni les listes VF. Le titre du film n'est jamais
 * analysé (on compare des identifiants) : le « Cam » de « Cat Cam » ne peut pas être pris pour une copie cinéma.
 */
object LegalVf666 {
    enum class Mode(val label: String, val tmdbKeys: List<String>) {
        STREAMING("Streaming", listOf("flatrate", "free", "ads")),
        LOCATION("Location", listOf("rent")),
        ACHAT("Achat", listOf("buy"))
    }

    /** VF constatée en Belgique sur une plateforme, pour ces modes seulement. */
    data class Proof(
        val imdbId: String,
        val tmdbId: Int,
        val providerId: Int,
        val providerName: String,
        val modes: Set<Mode>,
        val checkedOn: String,
        val source: String
    )

    data class Offer(val mode: Mode, val providerName: String)

    /** N'ajouter une ligne qu'après avoir vu la piste française sur l'offre BELGE (pas la française). */
    val VERIFIED: List<Proof> = listOf(
        // Cat Cam (2026) : audio français vu sur tv.apple.com/be et sur JustWatch Belgique
        Proof("tt37070274", 1546530, 2, "Apple TV", setOf(Mode.LOCATION, Mode.ACHAT), "2026-12-30", "https://www.justwatch.com/be/film/cat-cam")
    )

    private const val PREFS = "666tv_legalvf"
    private const val TTL_MS = 24L * 3600 * 1000

    /** Règle pure (testée) : les preuves de CE film (« tt… » ou « tmdb:… »). */
    fun proofsFor(id: String?, proofs: List<Proof> = VERIFIED): List<Proof> {
        val clean = id?.trim()?.lowercase().orEmpty()
        return when {
            clean.startsWith("tt") -> proofs.filter { it.imdbId == clean.substringBefore(':') }
            clean.startsWith("tmdb:") -> {
                val n = clean.removePrefix("tmdb:").substringBefore(':').toIntOrNull()
                proofs.filter { it.tmdbId == n }
            }
            else -> emptyList()
        }
    }

    /** Règle pure (testée) : preuve de VF ET offre présente en Belgique, mode par mode. [results] = watch/providers. */
    fun offers(proofs: List<Proof>, results: JSONObject?): List<Offer> {
        val be = results?.optJSONObject("BE") ?: return emptyList()
        return Mode.entries.flatMap { mode ->
            val present = mode.tmdbKeys.flatMap { k ->
                val arr = be.optJSONArray(k)
                (0 until (arr?.length() ?: 0)).mapNotNull { arr?.optJSONObject(it)?.optInt("provider_id") }
            }.toSet()
            proofs.filter { mode in it.modes && it.providerId in present }.map { Offer(mode, it.providerName) }
        }.distinct()
    }

    /** Règle pure (testée) : le texte de la fiche, ou null s'il n'y a rien de vérifié. */
    fun label(offers: List<Offer>): String? {
        if (offers.isEmpty()) return null
        return "VF en Belgique · " + Mode.entries.mapNotNull { mode ->
            offers.filter { it.mode == mode }.takeIf { it.isNotEmpty() }
                ?.let { list -> "${mode.label} : " + list.joinToString(", ") { it.providerName } }
        }.joinToString(" · ") + " (source JustWatch)"
    }

    /** [id] d'un FILM. Null si rien de vérifié, ou si TMDB ne répond pas (jamais d'offre supposée). */
    suspend fun forMovie(context: Context, id: String?): String? = withContext(Dispatchers.IO) {
        val proofs = proofsFor(id)
        val tmdbId = proofs.firstOrNull()?.tmdbId ?: return@withContext null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cached = prefs.getString("be:$tmdbId", null)
        val fresh = cached?.takeIf { System.currentTimeMillis() - (it.substringBefore('|').toLongOrNull() ?: 0L) in 0 until TTL_MS }
        val raw = fresh?.substringAfter('|') ?: run {
            val key = BuildConfig.TMDB_API_KEY.takeIf { it.isNotBlank() } ?: return@withContext null
            Http666.get("https://api.themoviedb.org/3/movie/$tmdbId/watch/providers?api_key=$key", 10_000) ?: return@withContext null
        }
        val results = runCatching { JSONObject(raw).optJSONObject("results") }.getOrNull() ?: return@withContext null
        if (fresh == null) prefs.edit().putString("be:$tmdbId", "${System.currentTimeMillis()}|$raw").apply()
        label(offers(proofs, results))
    }
}
