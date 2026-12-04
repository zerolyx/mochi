package com.mochi.ledger.domain

import com.mochi.ledger.data.BuiltInCategoryCatalog
import com.mochi.ledger.data.CategoryEntity
import java.text.Normalizer
import java.util.Locale

/** Shared high-specificity phrases for the quick-entry and file-import suggestions. */
object CategoryLanguageMatcher {
    private data class Phrase(val normalized: String, val boundary: Regex?) {
        fun occursIn(text: String): Boolean = boundary?.containsMatchIn(text) ?: text.contains(normalized)
    }

    private val asciiPhrase = Regex("[a-z0-9][a-z0-9 .+&-]*")
    private val whitespace = Regex("\\s+")
    private val phrasesById by lazy {
        BuiltInCategoryCatalog.aliasesByCategoryId.mapValues { (_, aliases) ->
            aliases.asSequence().map(::normalize).filter { it.length >= 2 }.distinct().map { phrase ->
                val boundary = if (asciiPhrase.matches(phrase)) {
                    Regex("(?<![a-z0-9])${Regex.escape(phrase)}(?![a-z0-9])")
                } else null
                Phrase(phrase, boundary)
            }.toList()
        }
    }

    private class FieldMatch(val category: CategoryEntity?)

    /**
     * Earlier fields carry stronger evidence (for example a marketplace's item before its merchant).
     * Equally specific phrases for different categories stop this layer from picking an arbitrary winner.
     */
    fun find(categories: Iterable<CategoryEntity>, vararg fields: String): CategoryEntity? {
        val candidates = categories.mapNotNull { category ->
            phrasesById[category.id]?.takeIf { !category.archived }?.let { category to it }
        }
        return fields.asSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { matchField(it, candidates) }
            .firstOrNull()
            ?.category
    }

    private fun matchField(
        field: String,
        candidates: List<Pair<CategoryEntity, List<Phrase>>>,
    ): FieldMatch? {
        val text = normalize(field)
        val hits = candidates.mapNotNull { (category, phrases) ->
            phrases.filter { it.occursIn(text) }.maxOfOrNull { it.normalized.length }
                ?.let { category to it }
        }
        val longest = hits.maxOfOrNull { it.second } ?: return null
        return FieldMatch(hits.singleOrNull { it.second == longest }?.first)
    }

    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace(whitespace, " ").trim()
}
