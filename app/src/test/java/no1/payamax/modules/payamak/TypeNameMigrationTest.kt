package no1.payamax.modules.payamak

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import no1.payamax.db.PayamaxDatabase
import org.junit.Assert.assertEquals
import org.junit.Test

class TypeNameMigrationTest {

    private fun JdbcSqliteDriver.strings(sql: String): List<String> = executeQuery(
        null, sql,
        { cursor -> QueryResult.Value(buildList { while (cursor.next().value) add(cursor.getString(0) ?: "") }) },
        0
    ).value

    @Test
    fun `when a version 6 database is migrated, then message types become names and the rest is kept`() {
        // Arrange
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.execute(
            null,
            """
            CREATE TABLE PayamakEntity(
                payamak_id INTEGER PRIMARY KEY NOT NULL, origin TEXT NOT NULL, body TEXT NOT NULL,
                received INTEGER NOT NULL, type INTEGER NOT NULL, read INTEGER NOT NULL,
                usability_class TEXT NOT NULL, rate REAL NOT NULL, process_results TEXT NOT NULL,
                rules_fingerprint TEXT NOT NULL, processed_at INTEGER NOT NULL,
                sim_id INTEGER, sim_name TEXT, sim_number TEXT, queryable TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
            0
        )
        for ((id, type) in listOf(1 to 1, 2 to 2, 3 to 5, 4 to 9)) {
            driver.execute(
                null,
                "INSERT INTO PayamakEntity VALUES ($id, 'BANK', 'body $id', $id, $type, 1, 'Usable', 0.8, '[]', 'v1', 1, 2, 'Irancell', NULL, 'body $id')",
                0
            )
        }

        // Act
        PayamaxDatabase.Schema.synchronous().migrate(driver, 6, 7)
        val types = driver.strings("SELECT type FROM PayamakEntity ORDER BY payamak_id")
        val declared = driver.strings("SELECT type FROM pragma_table_info('PayamakEntity') WHERE name = 'type'")
        val kept = driver.strings("SELECT body || '|' || sim_name || '|' || queryable FROM PayamakEntity WHERE payamak_id = 3")
        val indexes = driver.strings("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'PayamakEntity' ORDER BY name")

        // Assert
        assertEquals(listOf("Inbox", "Sent", "Failed", "Other"), types)
        assertEquals(listOf("TEXT"), declared)
        assertEquals(listOf("body 3|Irancell|body 3"), kept)
        assertEquals(listOf("PayamakEntity_origin", "PayamakEntity_received"), indexes)
    }
}
