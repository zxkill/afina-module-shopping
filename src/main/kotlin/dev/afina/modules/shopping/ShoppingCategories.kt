package dev.afina.modules.shopping

/**
 * Lightweight Russian grocery categorizer. It is deliberately local and
 * deterministic: no network, no LLM, no user data leaves the phone.
 */
internal object ShoppingCategories {
    const val PRODUCE = "produce"
    const val DAIRY = "dairy"
    const val BAKERY = "bakery"
    const val MEAT = "meat"
    const val GROCERY = "grocery"
    const val FROZEN = "frozen"
    const val DRINKS = "drinks"
    const val HOUSEHOLD = "household"
    const val PHARMACY = "pharmacy"
    const val OTHER = "other"

    val order = listOf(PRODUCE, DAIRY, BAKERY, MEAT, GROCERY, FROZEN, DRINKS, HOUSEHOLD, PHARMACY, OTHER)

    private val titles = mapOf(
        PRODUCE to "Овощи и фрукты",
        DAIRY to "Молочное",
        BAKERY to "Хлеб и выпечка",
        MEAT to "Мясо и рыба",
        GROCERY to "Бакалея",
        FROZEN to "Заморозка",
        DRINKS to "Напитки",
        HOUSEHOLD to "Бытовое",
        PHARMACY to "Аптека",
        OTHER to "Другое",
    )

    fun title(category: String): String = titles[category] ?: titles.getValue(OTHER)

    fun detect(name: String): String {
        val text = ShoppingText.normalize(name)
        if (text.isBlank()) return OTHER

        // Phrases win over single words: "растительное масло" is not dairy,
        // "зубная паста" is not a tomato product.
        for ((phrase, category) in phrases) {
            if (text.contains(phrase)) return category
        }
        for (word in text.split(' ')) {
            words[word]?.let { return it }
            for ((stem, category) in stems) {
                if (word.startsWith(stem)) return category
            }
        }
        return OTHER
    }

    private val phrases = listOf(
        "растительное масло" to GROCERY,
        "оливковое масло" to GROCERY,
        "подсолнечное масло" to GROCERY,
        "сливочное масло" to DAIRY,
        "томатная паста" to GROCERY,
        "зубная паста" to HOUSEHOLD,
        "туалетная бумага" to HOUSEHOLD,
        "стиральный порошок" to HOUSEHOLD,
        "замороженные овощи" to FROZEN,
        "замороженные ягоды" to FROZEN,
        "куриное филе" to MEAT,
        "куриная грудка" to MEAT,
        "черный перец" to GROCERY,
        "молотый перец" to GROCERY,
        "морская капуста" to GROCERY,
    )

    private val words: Map<String, String> = buildMap {
        listOf(
            "яблоко", "яблоки", "яблок", "банан", "бананы", "бананов",
            "апельсин", "апельсины", "мандарин", "мандарины", "лимон", "лимоны",
            "картофель", "картошка", "картошку", "картошки", "морковь", "морковка",
            "лук", "луковица", "чеснок", "помидор", "помидоры", "томат", "томаты",
            "огурец", "огурцы", "перец", "капуста", "свекла", "кабачок", "кабачки",
            "баклажан", "баклажаны", "тыква", "зелень", "петрушка", "укроп",
            "салат", "шпинат", "виноград", "груша", "груши", "слива", "сливы",
            "персик", "персики", "нектарин", "абрикос", "абрикосы", "вишня",
            "черешня", "клубника", "малина", "голубика", "черника", "арбуз",
            "дыня", "авокадо", "брокколи", "грибы", "шампиньоны",
        ).forEach { put(it, PRODUCE) }

        listOf(
            "молоко", "молока", "кефир", "ряженка", "йогурт", "йогурты",
            "сметана", "творог", "сыр", "сыры", "масло", "сливки",
            "простокваша", "айран", "брынза", "моцарелла", "пармезан",
            "яйцо", "яйца", "яиц",
        ).forEach { put(it, DAIRY) }

        listOf(
            "хлеб", "хлеба", "батон", "булка", "булки", "багет", "лаваш",
            "пирог", "пирожок", "пирожки", "печенье", "вафли", "пряники",
            "сушки", "сухари", "хлебцы", "тортилья",
        ).forEach { put(it, BAKERY) }

        listOf(
            "мясо", "курица", "курицу", "индейка", "свинина", "говядина",
            "баранина", "фарш", "сосиски", "колбаса", "сардельки", "ветчина",
            "бекон", "котлеты", "рыба", "лосось", "семга", "треска", "минтай",
            "сельдь", "тунец", "креветки", "кальмар", "морепродукты",
        ).forEach { put(it, MEAT) }

        listOf(
            "рис", "гречка", "греча", "макароны", "спагетти", "мука", "сахар",
            "соль", "специи", "приправа", "уксус", "соус", "кетчуп", "майонез",
            "горчица", "мед", "варенье", "джем", "шоколад", "конфеты", "какао",
            "кофе", "чай", "орехи", "изюм", "курага", "чернослив", "финики",
            "сухофрукты", "горошек", "кукуруза", "фасоль", "чечевица", "бульон",
            "суп", "каша", "овсянка", "хлопья", "мюсли",
        ).forEach { put(it, GROCERY) }

        listOf(
            "заморозка", "мороженое", "пельмени", "вареники", "блинчики", "наггетсы",
        ).forEach { put(it, FROZEN) }

        listOf(
            "вода", "сок", "соки", "напиток", "газировка", "лимонад", "кола",
            "квас", "пиво", "вино", "шампанское", "коньяк", "виски", "водка",
            "энергетик",
        ).forEach { put(it, DRINKS) }

        listOf(
            "мыло", "шампунь", "гель", "щетка", "порошок", "губка", "тряпка",
            "салфетки", "бумага", "полотенца", "мешки", "пакеты", "фольга",
            "пленка", "батарейки", "лампочка", "свечи",
        ).forEach { put(it, HOUSEHOLD) }

        listOf(
            "лекарство", "таблетки", "витамины", "бинт", "пластырь", "антисептик",
            "маска", "градусник", "аспирин", "парацетамол", "ибупрофен", "капли",
            "крем", "мазь",
        ).forEach { put(it, PHARMACY) }
    }

    private val stems = listOf(
        "молок" to DAIRY, "кефир" to DAIRY, "ряжен" to DAIRY, "йогурт" to DAIRY,
        "сметан" to DAIRY, "творог" to DAIRY, "сыр" to DAIRY, "сливк" to DAIRY,
        "яйц" to DAIRY, "простокваш" to DAIRY, "брынз" to DAIRY,

        "хлеб" to BAKERY, "батон" to BAKERY, "булк" to BAKERY, "багет" to BAKERY,
        "лаваш" to BAKERY, "пирог" to BAKERY, "пирож" to BAKERY, "печен" to BAKERY,
        "вафл" to BAKERY, "пряник" to BAKERY, "сушк" to BAKERY, "сухар" to BAKERY,

        "мяс" to MEAT, "куриц" to MEAT, "курин" to MEAT, "индейк" to MEAT,
        "свинин" to MEAT, "говядин" to MEAT, "баранин" to MEAT, "фарш" to MEAT,
        "сосиск" to MEAT, "колбас" to MEAT, "сардельк" to MEAT, "ветчин" to MEAT,
        "бекон" to MEAT, "котлет" to MEAT, "рыб" to MEAT, "лосос" to MEAT,
        "семг" to MEAT, "треск" to MEAT, "минтай" to MEAT, "сельд" to MEAT,
        "тунец" to MEAT, "кревет" to MEAT, "кальмар" to MEAT,

        "яблок" to PRODUCE, "банан" to PRODUCE, "апельсин" to PRODUCE,
        "мандарин" to PRODUCE, "лимон" to PRODUCE, "картоф" to PRODUCE,
        "картош" to PRODUCE, "морков" to PRODUCE, "помидор" to PRODUCE,
        "томат" to PRODUCE, "огурц" to PRODUCE, "капуст" to PRODUCE,
        "свекл" to PRODUCE, "кабач" to PRODUCE, "баклаж" to PRODUCE,
        "тыкв" to PRODUCE, "петрушк" to PRODUCE, "укроп" to PRODUCE,
        "виноград" to PRODUCE, "груш" to PRODUCE, "слив" to PRODUCE,
        "персик" to PRODUCE, "абрикос" to PRODUCE, "вишн" to PRODUCE,
        "черешн" to PRODUCE, "клубник" to PRODUCE, "малин" to PRODUCE,
        "голубик" to PRODUCE, "черник" to PRODUCE, "арбуз" to PRODUCE,
        "дын" to PRODUCE, "гриб" to PRODUCE, "шампиньон" to PRODUCE,

        "рис" to GROCERY, "греч" to GROCERY, "макарон" to GROCERY,
        "спагетт" to GROCERY, "мук" to GROCERY, "сахар" to GROCERY,
        "соль" to GROCERY, "специ" to GROCERY, "приправ" to GROCERY,
        "уксус" to GROCERY, "соус" to GROCERY, "кетчуп" to GROCERY,
        "майонез" to GROCERY, "горчиц" to GROCERY, "мед" to GROCERY,
        "варень" to GROCERY, "джем" to GROCERY, "шоколад" to GROCERY,
        "конфет" to GROCERY, "какао" to GROCERY, "кофе" to GROCERY,
        "чай" to GROCERY, "орех" to GROCERY, "изюм" to GROCERY,
        "кураг" to GROCERY, "чернослив" to GROCERY, "финик" to GROCERY,
        "сухофрукт" to GROCERY, "горош" to GROCERY, "кукуруз" to GROCERY,
        "фасол" to GROCERY, "чечевиц" to GROCERY, "бульон" to GROCERY,
        "овсян" to GROCERY, "хлопья" to GROCERY, "мюсли" to GROCERY,

        "замороз" to FROZEN, "морожен" to FROZEN, "пельмен" to FROZEN,
        "вареник" to FROZEN, "блинчик" to FROZEN, "наггетс" to FROZEN,

        "вод" to DRINKS, "сок" to DRINKS, "напиток" to DRINKS,
        "газиров" to DRINKS, "лимонад" to DRINKS, "квас" to DRINKS,
        "пиво" to DRINKS, "вино" to DRINKS, "шампанск" to DRINKS,
        "коньяк" to DRINKS, "виски" to DRINKS, "водк" to DRINKS,

        "мыл" to HOUSEHOLD, "шампун" to HOUSEHOLD, "губк" to HOUSEHOLD,
        "тряпк" to HOUSEHOLD, "салфет" to HOUSEHOLD, "полотенц" to HOUSEHOLD,
        "батарейк" to HOUSEHOLD, "лампочк" to HOUSEHOLD,

        "лекарств" to PHARMACY, "таблетк" to PHARMACY, "витамин" to PHARMACY,
        "бинт" to PHARMACY, "пластыр" to PHARMACY, "антисептик" to PHARMACY,
        "градусник" to PHARMACY, "аспирин" to PHARMACY,
        "парацетамол" to PHARMACY, "ибупрофен" to PHARMACY,
        "мазь" to PHARMACY,
    )
}
