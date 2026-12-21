package no1.payamax.modules.payamak

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import no1.payamax.db.PayamaxDatabase
import org.junit.Assert.assertEquals
import org.junit.Test

class QueryableMigrationTest {

    @Test
    fun `when a version 4 database is migrated, then existing messages get their queryable text`() {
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
                sim_id INTEGER, sim_name TEXT, sim_number TEXT
            )
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            "INSERT INTO PayamakEntity VALUES (1, 'BANK', 'علي كريمي می\u200Cخواهد', 1, 1, 1, 'Usable', 0.8, '[]', 'v1', 1, NULL, NULL, NULL)",
            0
        )

        // Act
        PayamaxDatabase.Schema.synchronous().migrate(driver, 4, 5)
        val queryable = driver.executeQuery(
            null,
            "SELECT queryable FROM PayamakEntity WHERE payamak_id = 1",
            { cursor -> cursor.next(); app.cash.sqldelight.db.QueryResult.Value(cursor.getString(0)) },
            0
        ).value

        // Assert
        assertEquals("علی کریمی می خواهد", queryable)
    }
}
