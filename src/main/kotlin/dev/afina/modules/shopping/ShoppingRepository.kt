package dev.afina.modules.shopping

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.util.UUID

internal data class ShoppingItem(
    val id: String,
    val name: String,
    val normalized: String,
    val quantity: String?,
    val category: String,
    val done: Boolean,
    val createdAt: Long,
    val doneAt: Long?,
    val archivedAt: Long?,
)

internal data class ShoppingCounts(
    val total: Int,
    val remaining: Int,
    val done: Int,
    val canRepeat: Boolean,
)

internal data class AddResult(
    val name: String,
    val quantity: String?,
    val created: Boolean,
    val quantityUpdated: Boolean,
)

internal data class RepeatResult(
    val source: Int,
    val added: Int,
)

/**
 * Module-owned SQLite list. It opens the database per operation: the list is
 * tiny, and this keeps the widget provider and tool calls independent without
 * sharing a helper across threads.
 */
internal class ShoppingRepository(private val file: File) {

    fun active(): List<ShoppingItem> = withDb { db ->
        db.rawQuery(
            "SELECT id,name,normalized,quantity,category,done,created_at,done_at,archived_at " +
                "FROM shopping_items WHERE archived_at IS NULL",
            null,
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toItem())
            }
        }
    }.sortedWith(
        compareBy(
            { ShoppingCategories.order.indexOf(it.category).let { index -> if (index < 0) Int.MAX_VALUE else index } },
            { it.createdAt },
        ),
    )

    fun counts(): ShoppingCounts = withDb { db ->
        var total = 0
        var done = 0
        db.rawQuery(
            "SELECT COUNT(*), COALESCE(SUM(done),0) FROM shopping_items WHERE archived_at IS NULL",
            null,
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                total = cursor.getInt(0)
                done = cursor.getInt(1)
            }
        }
        val archived = db.rawQuery(
            "SELECT COUNT(*) FROM shopping_items WHERE archived_at IS NOT NULL",
            null,
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
        ShoppingCounts(
            total = total,
            remaining = (total - done).coerceAtLeast(0),
            done = done,
            canRepeat = archived > 0 || done > 0,
        )
    }

    fun find(query: String): List<ShoppingItem> {
        val q = ShoppingText.normalize(query)
        if (q.isBlank()) return emptyList()
        val items = active()
        val exact = items.filter { it.normalized == q }
        if (exact.isNotEmpty()) return exact

        if (q.length >= 3) {
            val starts = items.filter {
                it.normalized.length >= 3 &&
                    (it.normalized.startsWith(q) || q.startsWith(it.normalized))
            }
            if (starts.isNotEmpty()) return starts

            val contains = items.filter {
                it.normalized.length >= 3 &&
                    (it.normalized.contains(q) || q.contains(it.normalized))
            }
            if (contains.isNotEmpty()) return contains

            // Short words get a tighter threshold: "сыр" must not match "сок".
            val maxDistance = if (q.length <= 4) 1 else 2
            return items.filter {
                it.normalized.length >= 3 && ShoppingText.distance(it.normalized, q) <= maxDistance
            }
        }
        return emptyList()
    }

    fun add(name: String, quantity: String?, category: String): AddResult? {
        val display = ShoppingText.displayName(name)
        val normalized = ShoppingText.normalize(display)
        if (display.isBlank() || normalized.isBlank()) return null

        val existing = active().firstOrNull { item ->
            item.normalized == normalized ||
                (item.normalized.length >= 3 && normalized.length >= 3 &&
                    ShoppingText.distance(item.normalized, normalized) <= 1)
        }
        if (existing != null) {
            withDb { db ->
                val values = ContentValues()
                if (!quantity.isNullOrBlank()) values.put("quantity", quantity.trim())
                values.put("done", 0)
                values.putNull("done_at")
                values.putNull("archived_at")
                db.update("shopping_items", values, "id=?", arrayOf(existing.id))
            }
            return AddResult(
                name = existing.name,
                quantity = quantity?.takeIf { it.isNotBlank() } ?: existing.quantity,
                created = false,
                quantityUpdated = !quantity.isNullOrBlank(),
            )
        }

        val now = System.currentTimeMillis()
        val id = "shop_" + UUID.randomUUID().toString().replace("-", "").take(20)
        withDb { db ->
            val values = ContentValues().apply {
                put("id", id)
                put("name", display)
                put("normalized", normalized)
                put("quantity", quantity?.takeIf { it.isNotBlank() }?.trim())
                put("category", category)
                put("done", 0)
                put("created_at", now)
                putNull("done_at")
                putNull("archived_at")
            }
            db.insertOrThrow("shopping_items", null, values)
        }
        return AddResult(display, quantity?.takeIf { it.isNotBlank() }?.trim(), created = true, quantityUpdated = false)
    }

    fun setDone(ids: Collection<String>, done: Boolean): Int {
        if (ids.isEmpty()) return 0
        val now = System.currentTimeMillis()
        var updated = 0
        withDb { db ->
            for (id in ids) {
                val values = ContentValues().apply {
                    put("done", if (done) 1 else 0)
                    if (done) put("done_at", now) else putNull("done_at")
                }
                updated += db.update("shopping_items", values, "id=?", arrayOf(id))
            }
        }
        return updated
    }

    fun delete(ids: Collection<String>): Int {
        if (ids.isEmpty()) return 0
        val placeholders = ids.joinToString(",") { "?" }
        return withDb { db ->
            db.delete("shopping_items", "id IN ($placeholders)", ids.toTypedArray())
        }
    }

    fun clear(mode: String): Int = withDb { db ->
        if (mode == "all") {
            db.delete("shopping_items", "archived_at IS NULL", null)
        } else {
            val values = ContentValues().apply { put("archived_at", System.currentTimeMillis()) }
            db.update("shopping_items", values, "archived_at IS NULL AND done=1", null)
        }
    }

    fun repeat(): RepeatResult {
        val activeItems = active()
        val latest = withDb { db ->
            db.rawQuery(
                "SELECT MAX(archived_at) FROM shopping_items WHERE archived_at IS NOT NULL",
                null,
            ).use { cursor -> if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null }
        }
        val source = if (latest != null) {
            withDb { db ->
                db.rawQuery(
                    "SELECT id,name,normalized,quantity,category,done,created_at,done_at,archived_at " +
                        "FROM shopping_items WHERE archived_at=?",
                    arrayOf(latest.toString()),
                ).use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) add(cursor.toItem())
                    }
                }
            }
        } else {
            activeItems.filter { it.done }
        }
        if (source.isEmpty()) return RepeatResult(0, 0)
        var added = 0
        for (item in source) {
            val result = add(item.name, item.quantity, item.category)
            if (result?.created == true) added++
        }
        return RepeatResult(source.size, added)
    }

    private inline fun <T> withDb(block: (SQLiteDatabase) -> T): T {
        file.parentFile?.mkdirs()
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        return try {
            ensureSchema(db)
            block(db)
        } finally {
            db.close()
        }
    }

    private fun ensureSchema(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS shopping_items(" +
                "id TEXT PRIMARY KEY," +
                "name TEXT NOT NULL," +
                "normalized TEXT NOT NULL," +
                "quantity TEXT," +
                "category TEXT NOT NULL," +
                "done INTEGER NOT NULL DEFAULT 0," +
                "created_at INTEGER NOT NULL," +
                "done_at INTEGER," +
                "archived_at INTEGER)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_shopping_active " +
                "ON shopping_items(archived_at, done, created_at)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_shopping_archived " +
                "ON shopping_items(archived_at, created_at)",
        )
    }

    private fun Cursor.toItem(): ShoppingItem = ShoppingItem(
        id = getString(getColumnIndexOrThrow("id")),
        name = getString(getColumnIndexOrThrow("name")),
        normalized = getString(getColumnIndexOrThrow("normalized")),
        quantity = getColumnIndexOrThrow("quantity").let { if (isNull(it)) null else getString(it) },
        category = getString(getColumnIndexOrThrow("category")),
        done = getInt(getColumnIndexOrThrow("done")) != 0,
        createdAt = getLong(getColumnIndexOrThrow("created_at")),
        doneAt = getColumnIndexOrThrow("done_at").let { if (isNull(it)) null else getLong(it) },
        archivedAt = getColumnIndexOrThrow("archived_at").let { if (isNull(it)) null else getLong(it) },
    )
}
