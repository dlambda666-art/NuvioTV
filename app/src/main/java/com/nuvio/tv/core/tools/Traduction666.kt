package com.nuvio.tv.core.tools

import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 20/12 (David : « le résumé ne l'est pas, lui » — Soy, film tout récent) : quand TMDB n'a pas encore de résumé
 * français, Frank le traduit lui-même, sur la Shield, avec le traducteur hors ligne de Google (ML Kit : un petit
 * fichier par langue, téléchargé une seule fois). « (traduit) » au bout : ce n'est pas un vrai résumé français.
 */
object Traduction666 {
    const val MARK = " (traduit)"

    private val WORDS = mapOf(
        "fr" to setOf("le", "la", "les", "des", "une", "un", "et", "est", "dans", "pour", "qui", "que", "sur", "avec", "son", "sa", "ses", "du", "au", "aux", "pas", "ne", "se", "il", "elle", "leur"),
        "en" to setOf("the", "and", "of", "to", "is", "his", "her", "their", "with", "who", "in", "a", "an", "when", "after", "but", "they", "he", "she", "from", "that", "this", "on", "for"),
        "es" to setOf("el", "los", "las", "y", "de", "que", "en", "un", "una", "por", "con", "su", "sus", "es", "del", "al", "para", "cuando", "pero", "se"),
        "it" to setOf("il", "lo", "gli", "di", "che", "e", "un", "una", "per", "con", "suo", "sua", "nel", "della", "quando", "ma", "si", "sono"),
        "de" to setOf("der", "die", "das", "und", "ist", "ein", "eine", "mit", "sich", "nicht", "auf", "den", "dem", "von", "zu", "sein", "ihre", "wird"),
        "pt" to setOf("o", "os", "as", "e", "de", "que", "em", "um", "uma", "por", "com", "seu", "sua", "do", "da", "para", "quando", "mas", "se", "não")
    )

    /** Règle pure (testée) : la langue la plus probable d'un résumé (fr, en, es, it, de, pt), null si trop court. */
    fun language(text: String?): String? {
        val words = text.orEmpty().lowercase().split(Regex("""[^\p{L}']+""")).filter { it.isNotBlank() }
        if (words.size < 6) return null
        val scores = WORDS.mapValues { (_, set) -> words.count { it in set } }
        val best = scores.maxByOrNull { it.value } ?: return null
        if (best.value < 2) return null
        // à égalité, le français gagne : on ne traduit jamais un texte qui pourrait déjà être en français
        return if (scores["fr"] == best.value) "fr" else best.key
    }

    private val cache = LruCache<String, String>(200)

    /** La traduction française (avec « (traduit) »), ou null si le texte est déjà en français / pas traduisible. */
    suspend fun toFrench(text: String?): String? {
        val t = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (t.endsWith(MARK)) return null
        cache.get(t)?.let { return it }
        val src = when (language(t)) {
            "en" -> TranslateLanguage.ENGLISH
            "es" -> TranslateLanguage.SPANISH
            "it" -> TranslateLanguage.ITALIAN
            "de" -> TranslateLanguage.GERMAN
            "pt" -> TranslateLanguage.PORTUGUESE
            else -> return null
        }
        val translator = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(TranslateLanguage.FRENCH).build())
        return try {
            withTimeoutOrNull(60_000) {
                val ready = suspendCancellableCoroutine<Boolean> { c ->
                    translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
                        .addOnSuccessListener { c.resume(true) }.addOnFailureListener { c.resume(false) }
                }
                if (!ready) return@withTimeoutOrNull null
                suspendCancellableCoroutine<String?> { c ->
                    translator.translate(t).addOnSuccessListener { c.resume(it) }.addOnFailureListener { c.resume(null) }
                }
            }?.takeIf { it.isNotBlank() }?.let { (it.trim() + MARK).also { out -> cache.put(t, out) } }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { translator.close() }
        }
    }
}

/** Le résumé tel quel, remplacé par sa traduction française dès qu'elle est prête (s'il n'était pas en français). */
@Composable
fun rememberFrench666(text: String?): String? {
    var out by remember(text) { mutableStateOf(text) }
    LaunchedEffect(text) { Traduction666.toFrench(text)?.let { out = it } }
    return out
}
