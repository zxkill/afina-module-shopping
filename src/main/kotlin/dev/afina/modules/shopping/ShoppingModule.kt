package dev.afina.modules.shopping

import dev.afina.core.integrations.BuiltinModule
import dev.afina.core.integrations.ModuleFactory
import dev.afina.core.integrations.ModuleHost
import dev.afina.core.integrations.ModuleManifest
import dev.afina.core.integrations.ToolCallContext
import dev.afina.core.integrations.ToolCallResult
import dev.afina.core.integrations.ToolManifest
import dev.afina.core.integrations.WidgetAccent
import dev.afina.core.integrations.WidgetAction
import dev.afina.core.integrations.WidgetContext
import dev.afina.core.integrations.WidgetModule
import dev.afina.core.integrations.WidgetPayload
import dev.afina.core.integrations.WidgetProvider
import dev.afina.core.integrations.WidgetSize
import dev.afina.core.model.PermissionDecision
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.util.concurrent.ConcurrentHashMap

class EntryPoint : ModuleFactory {
    override fun create(host: ModuleHost, manifest: ModuleManifest): BuiltinModule =
        ShoppingModule(host, manifest)
}

/**
 * Personal shopping list. The module owns its SQLite file under
 * module-data/shopping/<userId>/shopping.db and never calls the network.
 */
internal class ShoppingModule(
    private val host: ModuleHost,
    override val manifest: ModuleManifest,
) : BuiltinModule, WidgetModule {

    private val repositories = ConcurrentHashMap<String, ShoppingRepository>()

    override suspend fun authorize(context: ToolCallContext, tool: ToolManifest): PermissionDecision? {
        if (context.userId == null) {
            return PermissionDecision(false, reason = "user_required")
        }
        return null
    }

    override suspend fun execute(context: ToolCallContext, tool: ToolManifest): ToolCallResult {
        val userId = context.userId
            ?: return ToolCallResult.failure("unauthorized", "Список покупок доступен только владельцу.")
        val repository = repository(userId)
        return try {
            when (tool.name) {
                "shopping_add" -> add(context, repository)
                "shopping_list" -> list(context, repository)
                "shopping_check" -> check(context, repository)
                "shopping_delete" -> delete(context, repository)
                "shopping_clear" -> clear(context, repository)
                "shopping_repeat" -> repeat(repository)
                else -> ToolCallResult.failure("unknown_tool", "Неизвестный инструмент списка покупок.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            android.util.Log.e("AfinaShopping", "tool ${tool.name} failed: ${e.javaClass.simpleName}", e)
            ToolCallResult.failure("module_error", "Не удалось прочитать список покупок. Попробуйте ещё раз.")
        }
    }

    override fun confirmationPrompt(context: ToolCallContext, tool: ToolManifest): String = when (tool.name) {
        "shopping_clear" -> if (context.args.string("mode") == "all") {
            "Очистить весь список покупок?"
        } else {
            "Убрать купленные позиции из списка?"
        }
        "shopping_delete" -> "Удалить товар из списка покупок?"
        else -> super.confirmationPrompt(context, tool)
    }

    override suspend fun health(): ToolCallResult = ToolCallResult(true, "ok")

    override fun widgetProvider(widgetId: String): WidgetProvider? =
        if (widgetId != "shopping.list") {
            null
        } else {
            WidgetProvider { context -> renderWidget(context) }
        }

    private fun repository(userId: String): ShoppingRepository =
        repositories.getOrPut(userId) {
            ShoppingRepository(host.storage(manifest.id, userId).file("shopping.db"))
        }

    private fun add(context: ToolCallContext, repository: ShoppingRepository): ToolCallResult {
        val rawArg = context.args.string("item").orEmpty().trim()
        val quantity = context.args.string("quantity")?.trim()?.takeIf { it.isNotBlank() }
        val parsed = if (rawArg.isNotBlank()) {
            ShoppingParser.parseAdd(rawArg)
        } else {
            ShoppingParser.parseAdd(context.request?.content.orEmpty())
        }.distinctBy { it.name.lowercase() }

        if (parsed.isEmpty()) {
            return ToolCallResult.failure(
                "invalid_args",
                "Не понял, что добавить. Скажите: «добавь молоко в список покупок».",
            )
        }
        val results = parsed.mapNotNull { item ->
            val itemQuantity = if (parsed.size == 1) quantity ?: item.quantity else item.quantity
            repository.add(item.name, itemQuantity, ShoppingCategories.detect(item.name))
        }
        if (results.isEmpty()) {
            return ToolCallResult.failure("invalid_args", "Не понял, что добавить.")
        }
        val counts = repository.counts()
        return ToolCallResult(
            ok = true,
            text = ShoppingFormat.add(results, counts),
            data = buildJsonObject {
                put("total", counts.total)
                put("remaining", counts.remaining)
                put("done", counts.done)
                putJsonArray("items") {
                    results.forEach { result ->
                        addJsonObject {
                            put("name", result.name)
                            put("quantity", result.quantity)
                            put("created", result.created)
                        }
                    }
                }
            },
        )
    }

    private fun list(context: ToolCallContext, repository: ShoppingRepository): ToolCallResult {
        val includeDone = context.args.bool("includeDone") ?: false
        val items = repository.active()
        val counts = repository.counts()
        return ToolCallResult(
            ok = true,
            text = ShoppingFormat.list(items, counts, includeDone),
            data = buildJsonObject {
                put("total", counts.total)
                put("remaining", counts.remaining)
                put("done", counts.done)
                putJsonArray("items") {
                    items.filter { includeDone || !it.done }.forEach { addJsonObject { putItem(it) } }
                }
            },
        )
    }

    private fun check(context: ToolCallContext, repository: ShoppingRepository): ToolCallResult {
        val done = context.args.bool("done") ?: (context.intent != "shopping.uncheck")
        val raw = context.args.string("item")?.takeIf { it.isNotBlank() }
            ?: context.request?.content.orEmpty()
        val queries = ShoppingParser.parseItemNames(raw, uncheck = !done)
        if (queries.isEmpty()) {
            return ToolCallResult.failure(
                "invalid_args",
                if (done) "Не понял, какой товар отметить купленным." else "Не понял, какой товар вернуть в список.",
            )
        }
        return applySelection(repository, queries) { selected, missing ->
            repository.setDone(selected.map { it.id }, done)
            val counts = repository.counts()
            val text = buildString {
                append(ShoppingFormat.check(selected.map { it.name }, done, counts))
                if (missing.isNotEmpty()) {
                    append(' ')
                    append(missing.joinToString(" ") { ShoppingFormat.notFound(it) })
                }
            }
            ToolCallResult(
                ok = true,
                text = text,
                data = buildJsonObject {
                    put("done", done)
                    put("changed", selected.size)
                    put("remaining", counts.remaining)
                    putJsonArray("items") { selected.forEach { addJsonObject { putItem(it) } } }
                    putJsonArray("missing") { missing.forEach { add(JsonPrimitive(it)) } }
                },
            )
        }
    }

    private fun delete(context: ToolCallContext, repository: ShoppingRepository): ToolCallResult {
        val raw = context.args.string("item")?.takeIf { it.isNotBlank() }
            ?: context.request?.content.orEmpty()
        val queries = ShoppingParser.parseItemNames(raw)
        if (queries.isEmpty()) {
            return ToolCallResult.failure("invalid_args", "Не понял, какой товар удалить.")
        }
        return applySelection(repository, queries) { selected, missing ->
            repository.delete(selected.map { it.id })
            val counts = repository.counts()
            val text = buildString {
                append(ShoppingFormat.delete(selected.map { it.name }, counts))
                if (missing.isNotEmpty()) {
                    append(' ')
                    append(missing.joinToString(" ") { ShoppingFormat.notFound(it) })
                }
            }
            ToolCallResult(
                ok = true,
                text = text,
                data = buildJsonObject {
                    put("deleted", selected.size)
                    put("remaining", counts.remaining)
                    putJsonArray("items") { selected.forEach { addJsonObject { putItem(it) } } }
                    putJsonArray("missing") { missing.forEach { add(JsonPrimitive(it)) } }
                },
            )
        }
    }

    private fun clear(context: ToolCallContext, repository: ShoppingRepository): ToolCallResult {
        val mode = context.args.string("mode")
            ?.takeIf { it == "all" || it == "bought" }
            ?: if (context.intent == "shopping.clear") "all" else "bought"
        val count = repository.clear(mode)
        val counts = repository.counts()
        return ToolCallResult(
            ok = true,
            text = ShoppingFormat.clear(count, mode, counts),
            data = buildJsonObject {
                put("mode", mode)
                put("cleared", count)
                put("remaining", counts.remaining)
            },
        )
    }

    private fun repeat(repository: ShoppingRepository): ToolCallResult {
        val result = repository.repeat()
        val counts = repository.counts()
        return ToolCallResult(
            ok = true,
            text = ShoppingFormat.repeat(result),
            data = buildJsonObject {
                put("source", result.source)
                put("added", result.added)
                put("remaining", counts.remaining)
            },
        )
    }

    /**
     * Resolves every query first. If any query is ambiguous, nothing changes and
     * the module asks for a more specific name. Partial changes are allowed only
     * when some names matched and others are missing.
     */
    private fun applySelection(
        repository: ShoppingRepository,
        queries: List<String>,
        block: (selected: List<ShoppingItem>, missing: List<String>) -> ToolCallResult,
    ): ToolCallResult {
        val selected = mutableListOf<ShoppingItem>()
        val missing = mutableListOf<String>()
        for (query in queries) {
            val matches = repository.find(query)
            when {
                matches.isEmpty() -> missing += query
                matches.size == 1 -> selected += matches.first()
                else -> return ambiguousResult(query, matches)
            }
        }
        if (selected.isEmpty()) {
            return ToolCallResult(
                ok = true,
                text = missing.joinToString(" ") { ShoppingFormat.notFound(it) },
                data = buildJsonObject {
                    put("changed", 0)
                    putJsonArray("missing") { missing.forEach { add(JsonPrimitive(it)) } }
                },
            )
        }
        return block(selected, missing)
    }

    private fun ambiguousResult(query: String, candidates: List<ShoppingItem>): ToolCallResult =
        ToolCallResult(
            ok = true,
            text = ShoppingFormat.ambiguous(query, candidates),
            data = buildJsonObject {
                put("changed", 0)
                putJsonArray("candidates") { candidates.forEach { addJsonObject { putItem(it) } } }
            },
        )

    private suspend fun renderWidget(context: WidgetContext): WidgetPayload {
        val repository = ShoppingRepository(context.storage.file("shopping.db"))
        val items = repository.active()
        val counts = repository.counts()
        val now = System.currentTimeMillis()
        val maxLines = if (context.size == WidgetSize.LARGE) 8 else 4

        if (counts.total == 0) {
            val actions = buildList {
                if (counts.canRepeat) {
                    add(WidgetAction("repeat", "Повторить", tool = "shopping_repeat"))
                }
                add(WidgetAction("add", "Добавить", openPage = "chat"))
            }
            return WidgetPayload.Card(
                title = "Покупки",
                value = "0",
                subtitle = "Список пуст",
                lines = listOf("Скажите: «добавь молоко в список покупок»"),
                accent = WidgetAccent.NEUTRAL,
                actions = actions,
                updatedAt = now,
            )
        }

        val remaining = items.filter { !it.done }
        val done = items.filter { it.done }
        if (remaining.isEmpty()) {
            return WidgetPayload.Card(
                title = "Покупки",
                value = "0",
                subtitle = "Всё куплено · ${counts.total}",
                lines = done.take(maxLines).map { "✓ " + ShoppingFormat.named(it.name, it.quantity) },
                progress = 1f,
                accent = WidgetAccent.MINT,
                actions = listOf(
                    WidgetAction("repeat", "Повторить", tool = "shopping_repeat"),
                    WidgetAction(
                        "clear", "Очистить", tool = "shopping_clear",
                        args = buildJsonObject { put("mode", "bought") },
                    ),
                    WidgetAction("add", "Добавить", openPage = "chat"),
                ),
                updatedAt = now,
            )
        }

        val first = remaining.first()
        val actions = buildList {
            add(
                WidgetAction(
                    "check_${first.id}",
                    "✓ ${first.name.take(14)}",
                    tool = "shopping_check",
                    args = buildJsonObject { put("item", first.name) },
                ),
            )
            add(WidgetAction("list", "Список", tool = "shopping_list"))
            if (counts.done > 0) {
                add(
                    WidgetAction(
                        "clear", "Очистить", tool = "shopping_clear",
                        args = buildJsonObject { put("mode", "bought") },
                    ),
                )
            } else {
                add(WidgetAction("add", "Добавить", openPage = "chat"))
            }
        }
        return WidgetPayload.Card(
            title = "Покупки",
            value = counts.remaining.toString(),
            subtitle = "из ${counts.total} · куплено ${counts.done}",
            lines = remaining.take(maxLines).map { ShoppingFormat.named(it.name, it.quantity) },
            progress = (counts.done.toFloat() / counts.total).coerceIn(0f, 1f),
            accent = WidgetAccent.AMBER,
            actions = actions,
            updatedAt = now,
        )
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putItem(item: ShoppingItem) {
        put("id", item.id)
        put("name", item.name)
        put("quantity", item.quantity)
        put("category", item.category)
        put("done", item.done)
    }

    private fun JsonObject.string(name: String): String? =
        (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: (this[name] as? JsonPrimitive)?.content

    private fun JsonObject.bool(name: String): Boolean? =
        (this[name] as? JsonPrimitive)?.booleanOrNull
            ?: (this[name] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()
}
