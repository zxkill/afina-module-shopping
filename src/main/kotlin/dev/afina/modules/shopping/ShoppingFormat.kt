package dev.afina.modules.shopping

/** User-facing Russian text. The same strings are spoken by TTS and shown in chat. */
internal object ShoppingFormat {

    fun list(items: List<ShoppingItem>, counts: ShoppingCounts, includeDone: Boolean): String {
        if (counts.total == 0) {
            return "Список покупок пуст. Скажите: «добавь молоко в список покупок»."
        }
        if (!includeDone && counts.remaining == 0) {
            return "Всё куплено (${counts.total}). Скажите «очисти купленное», чтобы убрать отмеченное."
        }
        val visible = if (includeDone) items else items.filter { !it.done }
        if (visible.isEmpty()) {
            return "В списке нет активных позиций. Скажите «повтори прошлый список» или добавьте товар."
        }
        val header = if (includeDone) {
            "Список покупок (${counts.total}):"
        } else {
            "Осталось купить ${counts.remaining} из ${counts.total}:"
        }
        val body = visible
            .groupBy { it.category }
            .toList()
            .sortedBy { (category, _) ->
                ShoppingCategories.order.indexOf(category).let { if (it < 0) Int.MAX_VALUE else it }
            }
            .joinToString("\n") { (category, group) ->
                "${ShoppingCategories.title(category)}: " +
                    group.joinToString(", ") { itemText(it, withDoneMark = includeDone) }
            }
        return "$header\n$body"
    }

    fun add(results: List<AddResult>, counts: ShoppingCounts): String {
        if (results.isEmpty()) return "Не понял, что добавить."
        val created = results.filter { it.created }
        val updated = results.filter { !it.created }
        val parts = mutableListOf<String>()
        if (created.isNotEmpty()) {
            parts += "Добавил: " + created.joinToString(", ") { named(it.name, it.quantity) } + "."
        }
        if (updated.isNotEmpty()) {
            parts += "Уже в списке: " + updated.joinToString(", ") { named(it.name, it.quantity) } + "."
        }
        parts += "В списке ${counts.total} ${ShoppingText.plural(counts.total, "позиция", "позиции", "позиций")}."
        return parts.joinToString(" ")
    }

    fun check(names: List<String>, done: Boolean, counts: ShoppingCounts): String {
        val list = names.joinToString(", ")
        val prefix = if (done) "Отметил купленным: $list." else "Вернул в список: $list."
        return "$prefix Осталось ${counts.remaining}."
    }

    fun delete(names: List<String>, counts: ShoppingCounts): String =
        "Удалил: ${names.joinToString(", ")}. Осталось ${counts.remaining}."

    fun clear(count: Int, mode: String, counts: ShoppingCounts): String = when {
        count == 0 && mode == "all" -> "Список и так пуст."
        count == 0 -> "Купленного нет."
        mode == "all" -> "Очистил список: $count ${ShoppingText.plural(count, "позиция", "позиции", "позиций")}."
        else -> "Убрал $count ${ShoppingText.plural(count, "купленную позицию", "купленные позиции", "купленных позиций")}. " +
            "Осталось ${counts.remaining}."
    }

    fun repeat(result: RepeatResult): String = when {
        result.source == 0 -> "Нет прошлой закупки. Добавьте товары в список, и я запомню её после очистки."
        result.added == 0 -> "Всё из прошлой закупки уже в списке."
        else -> "Добавил ${result.added} ${ShoppingText.plural(result.added, "позицию", "позиции", "позиций")} из прошлой закупки."
    }

    fun ambiguous(query: String, candidates: List<ShoppingItem>): String =
        "Уточните, что именно «$query»: " +
            candidates.take(5).joinToString(", ") { it.name } + "?"

    fun notFound(query: String): String =
        "В списке нет «$query». Скажите «добавь $query», чтобы добавить."

    fun itemText(item: ShoppingItem, withDoneMark: Boolean): String {
        val mark = if (withDoneMark && item.done) "✓ " else ""
        return mark + named(item.name, item.quantity)
    }

    fun named(name: String, quantity: String?): String =
        if (quantity.isNullOrBlank()) name else "$name ($quantity)"
}
