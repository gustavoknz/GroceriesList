package com.kieling.groceries

import com.kieling.groceries.domain.model.GroceryItem
import com.kieling.groceries.model.ItemOrderEntry
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.slf4j.LoggerFactory
import java.io.Closeable
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.sql.Connection
import java.sql.SQLException
import java.sql.SQLTransientConnectionException
import javax.sql.DataSource

interface GroceryStorage {
    fun getItems(userId: String): List<GroceryItem>

    fun getCategories(userId: String): List<String>

    fun reorderCategories(
        userId: String,
        newOrder: List<String>,
    ): List<String>

    fun addCategory(
        userId: String,
        name: String,
    ): List<String>

    fun addItem(
        userId: String,
        name: String,
        group: String,
        addedBy: String,
        createdAt: Long,
    ): List<GroceryItem>

    fun toggleItem(
        userId: String,
        id: Int,
    ): List<GroceryItem>

    fun renameItem(
        userId: String,
        id: Int,
        newName: String,
    ): List<GroceryItem>

    fun deleteItem(
        userId: String,
        id: Int,
    ): List<GroceryItem>

    fun renameGroup(
        userId: String,
        oldName: String,
        newName: String,
    ): List<GroceryItem>

    fun reorderItems(
        userId: String,
        orderEntries: List<ItemOrderEntry>,
    ): List<GroceryItem>
}

data class JdbcConnectionConfig(
    val jdbcUrl: String,
    val username: String? = null,
    val password: String? = null,
    val driverClassName: String,
)

object DatabaseFactory {
    private val logger = LoggerFactory.getLogger(DatabaseFactory::class.java)

    private fun decodeUserInfoPart(raw: String): String = URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8)

    private fun normalizePostgresJdbcUrl(
        jdbcUrl: String,
        pgSslMode: String?,
    ): String {
        val queryStart = jdbcUrl.indexOf('?')
        val baseUrl = if (queryStart >= 0) jdbcUrl.substring(0, queryStart) else jdbcUrl
        val rawQuery = if (queryStart >= 0) jdbcUrl.substring(queryStart + 1) else ""
        val normalizedParams =
            rawQuery
                .split('&')
                .filter { it.isNotEmpty() }
                .map { param ->
                    val eqIdx = param.indexOf('=')
                    if (eqIdx < 0) {
                        param
                    } else {
                        val key = param.substring(0, eqIdx)
                        val value = param.substring(eqIdx + 1)
                        val mappedKey =
                            if (key.equals("channel_binding", ignoreCase = true)) {
                                "channelBinding"
                            } else {
                                key
                            }
                        "$mappedKey=$value"
                    }
                }.toMutableList()

        val hasSslParam =
            normalizedParams.any { param ->
                val key = param.substringBefore('=').lowercase()
                key == "sslmode" || key == "ssl"
            }
        if (!hasSslParam) {
            val resolvedSslMode = pgSslMode?.trim()?.takeIf { it.isNotBlank() } ?: "prefer"
            normalizedParams.add("sslmode=$resolvedSslMode")
        }

        return if (normalizedParams.isEmpty()) {
            baseUrl
        } else {
            "$baseUrl?${normalizedParams.joinToString("&")}"
        }
    }

    fun resolveConfig(
        databaseUrl: String? = System.getenv("DATABASE_URL"),
        databaseUser: String? = System.getenv("DATABASE_USER"),
        databasePassword: String? = System.getenv("DATABASE_PASSWORD"),
        pgSslMode: String? = System.getenv("PGSSLMODE"),
    ): JdbcConnectionConfig {
        val rawUrl = databaseUrl?.trim().orEmpty()
        if (rawUrl.isBlank()) {
            logger.warn(
                "DATABASE_URL is not set; falling back to local H2 database (data will not persist across container restarts).",
            )
            return JdbcConnectionConfig(
                jdbcUrl = "jdbc:h2:file:./data/groceries;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
                username = "sa",
                password = "",
                driverClassName = "org.h2.Driver",
            )
        }

        if (rawUrl.startsWith("jdbc:")) {
            val isH2 = rawUrl.startsWith("jdbc:h2:")
            val driver = if (isH2) "org.h2.Driver" else "org.postgresql.Driver"
            val finalUrl = if (isH2) rawUrl else normalizePostgresJdbcUrl(rawUrl, pgSslMode)
            return JdbcConnectionConfig(
                jdbcUrl = finalUrl,
                username = databaseUser,
                password = databasePassword,
                driverClassName = driver,
            )
        }

        val normalizedScheme =
            if (rawUrl.startsWith("postgres://")) {
                "postgresql://" + rawUrl.removePrefix("postgres://")
            } else {
                rawUrl
            }
        val uri = URI(normalizedScheme)
        val userInfo = uri.rawUserInfo
        var parsedUser: String? = databaseUser
        var parsedPassword: String? = databasePassword
        if (!userInfo.isNullOrBlank()) {
            val parts = userInfo.split(":", limit = 2)
            parsedUser = decodeUserInfoPart(parts[0])
            if (parts.size > 1) {
                parsedPassword = decodeUserInfoPart(parts[1])
            }
        }
        val host = uri.host ?: throw IllegalArgumentException("Invalid DATABASE_URL host")
        val portPart = if (uri.port != -1) ":${uri.port}" else ""
        val pathPart = uri.rawPath.orEmpty()
        val queryPart = uri.rawQuery?.let { "?$it" }.orEmpty()
        val baseJdbcUrl = "jdbc:postgresql://$host$portPart$pathPart$queryPart"
        val jdbcUrl = normalizePostgresJdbcUrl(baseJdbcUrl, pgSslMode)

        return JdbcConnectionConfig(
            jdbcUrl = jdbcUrl,
            username = parsedUser,
            password = parsedPassword,
            driverClassName = "org.postgresql.Driver",
        )
    }

    private fun redactUrlForLog(jdbcUrl: String): String = jdbcUrl.replace(Regex("(?i)(password=)[^&;]*"), "$1***")

    fun createDataSource(config: JdbcConnectionConfig = resolveConfig()): HikariDataSource {
        logger.info(
            "Initializing database connection pool (driver={}, url={})",
            config.driverClassName,
            redactUrlForLog(config.jdbcUrl),
        )
        val hikariConfig =
            HikariConfig().apply {
                poolName = "GroceriesHikariPool"
                jdbcUrl = config.jdbcUrl
                driverClassName = config.driverClassName
                if (!config.username.isNullOrBlank()) {
                    username = config.username
                }
                if (config.password != null) {
                    password = config.password
                }
                maximumPoolSize = 5
                minimumIdle = 0
                connectionTimeout = 30_000
                validationTimeout = 5_000
                idleTimeout = 120_000
                maxLifetime = 240_000
                initializationFailTimeout = 30_000
                isAutoCommit = true
            }
        return HikariDataSource(hikariConfig)
    }
}

class SqlGroceryStorage(
    private val dataSource: DataSource,
) : GroceryStorage,
    Closeable {
    private val logger = LoggerFactory.getLogger(SqlGroceryStorage::class.java)

    init {
        initializeSchema()
    }

    private fun isTransientConnectionFailure(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            if (current is SQLTransientConnectionException) return true
            if (current is SQLException && current.sqlState?.startsWith("08") == true) return true
            current = current.cause
        }
        return false
    }

    private inline fun <T> withConnectionRetry(block: (Connection) -> T): T {
        var attempt = 0
        while (true) {
            try {
                return dataSource.connection.use(block)
            } catch (e: SQLException) {
                if (attempt == 0 && isTransientConnectionFailure(e)) {
                    attempt++
                    logger.warn("Transient database connection failure (sqlState={}); retrying once", e.sqlState)
                    Thread.sleep(250L)
                    continue
                }
                throw e
            }
        }
    }

    private fun initializeSchema() {
        withConnectionRetry { conn ->
            conn.createStatement().use { stmt ->
                stmt.execute(
                    """
                    CREATE TABLE IF NOT EXISTS grocery_categories (
                        user_id VARCHAR(128) NOT NULL,
                        name VARCHAR(255) NOT NULL,
                        position INT NOT NULL,
                        PRIMARY KEY (user_id, name)
                    )
                    """.trimIndent(),
                )
                stmt.execute(
                    """
                    CREATE TABLE IF NOT EXISTS grocery_items (
                        id SERIAL PRIMARY KEY,
                        user_id VARCHAR(128) NOT NULL,
                        name VARCHAR(255) NOT NULL,
                        is_checked BOOLEAN NOT NULL DEFAULT FALSE,
                        group_name VARCHAR(255) NOT NULL DEFAULT 'General',
                        added_by VARCHAR(255) NOT NULL DEFAULT '',
                        created_at BIGINT NOT NULL DEFAULT 0,
                        position INT NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
                stmt.execute(
                    """
                    CREATE INDEX IF NOT EXISTS idx_grocery_items_user_pos
                    ON grocery_items (user_id, position, id)
                    """.trimIndent(),
                )
                stmt.execute(
                    """
                    CREATE INDEX IF NOT EXISTS idx_grocery_categories_user_pos
                    ON grocery_categories (user_id, position)
                    """.trimIndent(),
                )
            }
        }
    }

    private inline fun <T> inTransaction(block: (Connection) -> T): T =
        withConnectionRetry { conn ->
            val previousAutoCommit = conn.autoCommit
            conn.autoCommit = false
            try {
                val result = block(conn)
                conn.commit()
                result
            } catch (e: Exception) {
                runCatching { conn.rollback() }
                throw e
            } finally {
                runCatching { conn.autoCommit = previousAutoCommit }
            }
        }

    override fun getItems(userId: String): List<GroceryItem> =
        withConnectionRetry { conn ->
            fetchItems(conn, userId)
        }

    override fun getCategories(userId: String): List<String> =
        withConnectionRetry { conn ->
            fetchCategories(conn, userId)
        }

    override fun reorderCategories(
        userId: String,
        newOrder: List<String>,
    ): List<String> =
        inTransaction { conn ->
            val cleaned = newOrder.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            conn.prepareStatement("DELETE FROM grocery_categories WHERE user_id = ?").use { stmt ->
                stmt.setString(1, userId)
                stmt.executeUpdate()
            }
            conn
                .prepareStatement(
                    "INSERT INTO grocery_categories (user_id, name, position) VALUES (?, ?, ?)",
                ).use { stmt ->
                    cleaned.forEachIndexed { index, name ->
                        stmt.setString(1, userId)
                        stmt.setString(2, name)
                        stmt.setInt(3, index)
                        stmt.addBatch()
                    }
                    stmt.executeBatch()
                }
            fetchCategories(conn, userId)
        }

    override fun addCategory(
        userId: String,
        name: String,
    ): List<String> =
        inTransaction { conn ->
            val trimmed = name.trim().ifBlank { "General" }
            ensureCategoryExists(conn, userId, trimmed)
            fetchCategories(conn, userId)
        }

    override fun addItem(
        userId: String,
        name: String,
        group: String,
        addedBy: String,
        createdAt: Long,
    ): List<GroceryItem> =
        inTransaction { conn ->
            val trimmedName = name.trim()
            if (trimmedName.isBlank()) {
                return@inTransaction fetchItems(conn, userId)
            }
            val normalizedName = trimmedName.lowercase()
            val targetGroup = group.trim().ifBlank { "General" }
            ensureCategoryExists(conn, userId, targetGroup)

            val existingId =
                conn
                    .prepareStatement(
                        """
                        SELECT id FROM grocery_items
                        WHERE user_id = ? AND LOWER(TRIM(name)) = ? AND group_name = ?
                        LIMIT 1
                        """.trimIndent(),
                    ).use { stmt ->
                        stmt.setString(1, userId)
                        stmt.setString(2, normalizedName)
                        stmt.setString(3, targetGroup)
                        stmt.executeQuery().use { rs ->
                            if (rs.next()) rs.getInt("id") else null
                        }
                    }

            if (existingId != null) {
                conn
                    .prepareStatement(
                        """
                        UPDATE grocery_items
                        SET name = ?, is_checked = FALSE, added_by = ?
                        WHERE id = ? AND user_id = ?
                        """.trimIndent(),
                    ).use { stmt ->
                        stmt.setString(1, trimmedName)
                        stmt.setString(2, addedBy)
                        stmt.setInt(3, existingId)
                        stmt.setString(4, userId)
                        stmt.executeUpdate()
                    }
            } else {
                val nextPos = nextItemPosition(conn, userId)
                conn
                    .prepareStatement(
                        """
                        INSERT INTO grocery_items (user_id, name, is_checked, group_name, added_by, created_at, position)
                        VALUES (?, ?, FALSE, ?, ?, ?, ?)
                        """.trimIndent(),
                    ).use { stmt ->
                        stmt.setString(1, userId)
                        stmt.setString(2, trimmedName)
                        stmt.setString(3, targetGroup)
                        stmt.setString(4, addedBy)
                        stmt.setLong(5, createdAt)
                        stmt.setInt(6, nextPos)
                        stmt.executeUpdate()
                    }
            }

            fetchItems(conn, userId)
        }

    override fun toggleItem(
        userId: String,
        id: Int,
    ): List<GroceryItem> =
        inTransaction { conn ->
            conn
                .prepareStatement(
                    "UPDATE grocery_items SET is_checked = NOT is_checked WHERE id = ? AND user_id = ?",
                ).use { stmt ->
                    stmt.setInt(1, id)
                    stmt.setString(2, userId)
                    stmt.executeUpdate()
                }
            fetchItems(conn, userId)
        }

    override fun renameItem(
        userId: String,
        id: Int,
        newName: String,
    ): List<GroceryItem> =
        inTransaction { conn ->
            val trimmed = newName.trim()
            if (trimmed.isNotBlank()) {
                conn
                    .prepareStatement(
                        "UPDATE grocery_items SET name = ? WHERE id = ? AND user_id = ?",
                    ).use { stmt ->
                        stmt.setString(1, trimmed)
                        stmt.setInt(2, id)
                        stmt.setString(3, userId)
                        stmt.executeUpdate()
                    }
            }
            fetchItems(conn, userId)
        }

    override fun deleteItem(
        userId: String,
        id: Int,
    ): List<GroceryItem> =
        inTransaction { conn ->
            conn
                .prepareStatement(
                    "DELETE FROM grocery_items WHERE id = ? AND user_id = ?",
                ).use { stmt ->
                    stmt.setInt(1, id)
                    stmt.setString(2, userId)
                    stmt.executeUpdate()
                }
            fetchItems(conn, userId)
        }

    override fun renameGroup(
        userId: String,
        oldName: String,
        newName: String,
    ): List<GroceryItem> =
        inTransaction { conn ->
            val trimmedNew = newName.trim()
            if (trimmedNew.isBlank() || trimmedNew == oldName) {
                return@inTransaction fetchItems(conn, userId)
            }

            val oldExists = categoryExists(conn, userId, oldName)
            val newExists = categoryExists(conn, userId, trimmedNew)

            when {
                oldExists && !newExists -> {
                    conn
                        .prepareStatement(
                            "UPDATE grocery_categories SET name = ? WHERE user_id = ? AND name = ?",
                        ).use { stmt ->
                            stmt.setString(1, trimmedNew)
                            stmt.setString(2, userId)
                            stmt.setString(3, oldName)
                            stmt.executeUpdate()
                        }
                }
                oldExists && newExists -> {
                    conn
                        .prepareStatement(
                            "DELETE FROM grocery_categories WHERE user_id = ? AND name = ?",
                        ).use { stmt ->
                            stmt.setString(1, userId)
                            stmt.setString(2, oldName)
                            stmt.executeUpdate()
                        }
                }
                !oldExists && !newExists -> {
                    ensureCategoryExists(conn, userId, trimmedNew)
                }
            }

            conn
                .prepareStatement(
                    "UPDATE grocery_items SET group_name = ? WHERE user_id = ? AND group_name = ?",
                ).use { stmt ->
                    stmt.setString(1, trimmedNew)
                    stmt.setString(2, userId)
                    stmt.setString(3, oldName)
                    stmt.executeUpdate()
                }

            fetchItems(conn, userId)
        }

    override fun reorderItems(
        userId: String,
        orderEntries: List<ItemOrderEntry>,
    ): List<GroceryItem> =
        inTransaction { conn ->
            val currentItems = fetchItems(conn, userId)
            val byId = currentItems.associateBy { it.id }
            val reordered = mutableListOf<Pair<Int, String>>()
            val seen = mutableSetOf<Int>()

            orderEntries.forEach { entry ->
                val existing = byId[entry.id]
                if (existing != null && seen.add(entry.id)) {
                    val targetGroup = entry.group.trim().ifBlank { "General" }
                    ensureCategoryExists(conn, userId, targetGroup)
                    reordered.add(entry.id to targetGroup)
                }
            }

            currentItems.forEach { item ->
                if (seen.add(item.id)) {
                    reordered.add(item.id to item.group)
                }
            }

            conn
                .prepareStatement(
                    "UPDATE grocery_items SET group_name = ?, position = ? WHERE id = ? AND user_id = ?",
                ).use { stmt ->
                    reordered.forEachIndexed { index, (id, groupName) ->
                        stmt.setString(1, groupName)
                        stmt.setInt(2, index)
                        stmt.setInt(3, id)
                        stmt.setString(4, userId)
                        stmt.addBatch()
                    }
                    stmt.executeBatch()
                }

            fetchItems(conn, userId)
        }

    private fun fetchItems(
        conn: Connection,
        userId: String,
    ): List<GroceryItem> =
        conn
            .prepareStatement(
                """
                SELECT id, name, is_checked, group_name, added_by, created_at
                FROM grocery_items
                WHERE user_id = ?
                ORDER BY position ASC, id ASC
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, userId)
                stmt.executeQuery().use { rs ->
                    val items = mutableListOf<GroceryItem>()
                    while (rs.next()) {
                        items.add(
                            GroceryItem(
                                id = rs.getInt("id"),
                                name = rs.getString("name"),
                                isChecked = rs.getBoolean("is_checked"),
                                group = rs.getString("group_name"),
                                addedBy = rs.getString("added_by"),
                                createdAt = rs.getLong("created_at"),
                            ),
                        )
                    }
                    items
                }
            }

    private fun fetchCategories(
        conn: Connection,
        userId: String,
    ): List<String> =
        conn
            .prepareStatement(
                """
                SELECT name
                FROM grocery_categories
                WHERE user_id = ?
                ORDER BY position ASC
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, userId)
                stmt.executeQuery().use { rs ->
                    val categories = mutableListOf<String>()
                    while (rs.next()) {
                        categories.add(rs.getString("name"))
                    }
                    categories
                }
            }

    private fun categoryExists(
        conn: Connection,
        userId: String,
        name: String,
    ): Boolean =
        conn
            .prepareStatement(
                "SELECT 1 FROM grocery_categories WHERE user_id = ? AND name = ? LIMIT 1",
            ).use { stmt ->
                stmt.setString(1, userId)
                stmt.setString(2, name)
                stmt.executeQuery().use { rs -> rs.next() }
            }

    private fun ensureCategoryExists(
        conn: Connection,
        userId: String,
        name: String,
    ) {
        if (name.isBlank() || categoryExists(conn, userId, name)) return
        val nextPos =
            conn
                .prepareStatement(
                    "SELECT COALESCE(MAX(position), -1) + 1 AS next_pos FROM grocery_categories WHERE user_id = ?",
                ).use { stmt ->
                    stmt.setString(1, userId)
                    stmt.executeQuery().use { rs ->
                        if (rs.next()) rs.getInt("next_pos") else 0
                    }
                }
        val isPostgres = conn.metaData.databaseProductName.equals("PostgreSQL", ignoreCase = true)
        if (isPostgres) {
            conn
                .prepareStatement(
                    """
                    INSERT INTO grocery_categories (user_id, name, position)
                    VALUES (?, ?, ?)
                    ON CONFLICT (user_id, name) DO NOTHING
                    """.trimIndent(),
                ).use { stmt ->
                    stmt.setString(1, userId)
                    stmt.setString(2, name)
                    stmt.setInt(3, nextPos)
                    stmt.executeUpdate()
                }
        } else {
            val savepoint = conn.setSavepoint()
            try {
                conn
                    .prepareStatement(
                        "INSERT INTO grocery_categories (user_id, name, position) VALUES (?, ?, ?)",
                    ).use { stmt ->
                        stmt.setString(1, userId)
                        stmt.setString(2, name)
                        stmt.setInt(3, nextPos)
                        stmt.executeUpdate()
                    }
                conn.releaseSavepoint(savepoint)
            } catch (e: SQLException) {
                if (e.sqlState == "23505") {
                    conn.rollback(savepoint)
                } else {
                    throw e
                }
            }
        }
    }

    private fun nextItemPosition(
        conn: Connection,
        userId: String,
    ): Int =
        conn
            .prepareStatement(
                "SELECT COALESCE(MAX(position), -1) + 1 AS next_pos FROM grocery_items WHERE user_id = ?",
            ).use { stmt ->
                stmt.setString(1, userId)
                stmt.executeQuery().use { rs ->
                    if (rs.next()) rs.getInt("next_pos") else 0
                }
            }

    override fun close() {
        (dataSource as? Closeable)?.close()
    }
}
