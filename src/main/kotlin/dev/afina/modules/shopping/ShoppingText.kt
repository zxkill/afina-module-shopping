package dev.afina.modules.shopping

import java.util.Locale

/** Text helpers shared by the parser, the database and the widget. */
internal object ShoppingText {
    internal val locale: Locale = Locale.forLanguageTag("ru-RU")
    private val punctuation = Regex("[^\\p{L}\\p{N}]+")
    private val spaces = Regex("\\s+")
    private val itemSeparator = Regex("\\s*[,;\\n]+\\s*|\\s+и\\s+")

    /** Lowercase, ё→е, punctuation removed; used for matching, never for display. */
    fun normalize(raw: String): String =
        raw.lowercase(locale)
            .replace('ё', 'е')
            .replace(punctuation, " ")
            .replace(spaces, " ")
            .trim()

    /** Human-facing name: trimmed, no surrounding quotes, first letter upper. */
    fun displayName(raw: String): String {
        val clean = raw.trim()
            .trim('"', '«', '»', '.', ',', '!', '?', ';', ':')
            .replace(spaces, " ")
            .trim()
        if (clean.isBlank()) return ""
        return clean.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    fun splitItems(raw: String): List<String> =
        raw.split(itemSeparator)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

    /** Russian plural: 1 позиция, 2 позиции, 5 позиций. */
    fun plural(count: Int, one: String, few: String, many: String): String {
        val n = kotlin.math.abs(count) % 100
        val last = n % 10
        return when {
            n in 11..14 -> many
            last == 1 -> one
            last in 2..4 -> few
            else -> many
        }
    }

    /** Bounded Levenshtein distance; enough for short product names. */
    fun distance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(
                    current[j - 1] + 1,
                    previous[j] + 1,
                    previous[j - 1] + cost,
                )
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }
}
