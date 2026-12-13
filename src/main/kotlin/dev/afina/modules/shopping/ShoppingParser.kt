package dev.afina.modules.shopping

/** One product parsed from a voice or text command. */
internal data class ParsedItem(
    val name: String,
    val quantity: String? = null,
)

/**
 * Deterministic command parser. The module deliberately does not need an LLM
 * for the common phrases: it strips the trigger/command words and keeps the
 * product names. Free-form dialog can still call the same tools with args.
 */
internal object ShoppingParser {
    private val addPhrases = listOf(
        "в список покупок",
        "в список продуктов",
        "в покупки",
        "в список",
    )
    private val addWords = setOf(
        "добавь", "добавить", "запиши", "записать", "внеси", "внести",
        "купи", "купить", "положи", "мне", "пожалуйста", "еще", "ещё",
    )

    private val checkWords = setOf(
        "отметь", "отметить", "как", "уже", "я", "купил", "купила",
        "приобрел", "приобрела", "пожалуйста", "это",
    )
    private val uncheckWords = setOf(
        "верни", "вернуть", "не", "в", "список", "пожалуйста",
    )
    private val deletePhrases = listOf(
        "из списка покупок",
        "из покупок",
        "из списка",
    )
    private val deleteWords = setOf(
        "удали", "удалить", "убери", "убрать", "пожалуйста",
    )

    private val numberWords = mapOf(
        "один" to "1", "одна" to "1", "два" to "2", "две" to "2",
        "три" to "3", "четыре" to "4", "пять" to "5", "шесть" to "6",
        "семь" to "7", "восемь" to "8", "девять" to "9", "десять" to "10",
    )

    private val unitAlternatives =
        "литр[а-я]*|килограмм[а-я]*|грамм[а-я]*|штук[а-я]*|пачк[а-я]*|" +
            "бутылк[а-я]*|банк[а-я]*|упаковк[а-я]*|кг|шт|л|г"

    private val leadingQuantity = Regex(
        "^(\\d+(?:[.,]\\d+)?|один|одна|два|две|три|четыре|пять|шесть|семь|восемь|девять|десять)" +
            "\\s*($unitAlternatives)\\s+(.+)$",
    )
    private val trailingQuantity = Regex(
        "^(.+?)\\s+(\\d+(?:[.,]\\d+)?|один|одна|два|две|три|четыре|пять|шесть|семь|восемь|девять|десять)" +
            "\\s*($unitAlternatives)$",
    )

    fun parseAdd(raw: String): List<ParsedItem> {
        // Split on the raw text first: commas separate products, but normalize()
        // removes punctuation and would merge "молоко, хлеб" into one name.
        val base = raw.lowercase(ShoppingText.locale).replace('ё', 'е')
        return ShoppingText.splitItems(base)
            .map { part ->
                var text = ShoppingText.normalize(part)
                text = removePhrases(text, addPhrases)
                text = removeWords(text, addWords)
                text
            }
            .mapNotNull { parseOne(it) }
            .filter { it.name.isNotBlank() }
    }

    /**
     * Extracts product names from "отметь молоко купленным", "удали хлеб из
     * списка" and similar commands. Quantity is not needed for matching.
     */
    fun parseItemNames(raw: String, uncheck: Boolean = false): List<String> {
        val base = raw.lowercase(ShoppingText.locale).replace('ё', 'е')
        val words = if (uncheck) uncheckWords + deleteWords else checkWords + deleteWords
        return ShoppingText.splitItems(base)
            .map { part ->
                var text = ShoppingText.normalize(part)
                text = removePhrases(text, deletePhrases)
                text = removeWords(text, words, dropPrefixes = listOf("куплен"))
                text
            }
            .mapNotNull { parseOne(it)?.name }
            .filter { it.isNotBlank() && it != "Все" }
    }

    fun splitArgs(raw: String): List<String> =
        ShoppingText.splitItems(ShoppingText.normalize(raw))
            .map { ShoppingText.displayName(it) }
            .filter { it.isNotBlank() }

    private fun removePhrases(text: String, phrases: List<String>): String {
        var out = text
        for (phrase in phrases.sortedByDescending { it.length }) {
            out = out.replace(phrase, " ")
        }
        return out.replace(Regex("\\s+"), " ").trim()
    }

    private fun removeWords(
        text: String,
        words: Set<String>,
        dropPrefixes: List<String> = emptyList(),
    ): String =
        text.split(' ')
            .filterNot { token ->
                token in words || dropPrefixes.any { token.startsWith(it) }
            }
            .joinToString(" ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun parseOne(raw: String): ParsedItem? {
        var text = raw.trim()
            .trim('"', '«', '»', '.', ',', '!', '?', ';', ':')
            .replace(Regex("\\s+"), " ")
            .trim()
        if (text.isBlank()) return null

        var quantity: String? = null
        leadingQuantity.matchEntire(text)?.let { match ->
            quantity = formatQuantity(match.groupValues[1], match.groupValues[2])
            text = match.groupValues[3]
        }
        if (quantity == null) {
            trailingQuantity.matchEntire(text)?.let { match ->
                text = match.groupValues[1]
                quantity = formatQuantity(match.groupValues[2], match.groupValues[3])
            }
        }

        text = text.trim()
            .removePrefix("и ")
            .removeSuffix(" и")
            .replace(Regex("\\s+"), " ")
            .trim()
        val name = ShoppingText.displayName(text)
        if (name.length < 2) return null
        return ParsedItem(name = name, quantity = quantity)
    }

    private fun formatQuantity(number: String, unit: String): String {
        val digits = numberWords[number] ?: number.replace(',', '.')
        return "$digits ${unitShort(unit)}"
    }

    private fun unitShort(raw: String): String = when {
        raw.startsWith("литр") || raw == "л" -> "л"
        raw.startsWith("килограмм") || raw == "кг" -> "кг"
        raw.startsWith("грамм") || raw == "г" -> "г"
        raw.startsWith("штук") || raw == "шт" -> "шт"
        // Package words keep their spoken inflection: "2 упаковки", not
        // "2 упаковка". The invariant short units above are safe for any count.
        else -> raw
    }
}
