package no1.payamax.modules.payamak

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import no1.payamax.db.PayamaxDatabase
import org.junit.Assert.assertEquals
import org.junit.Test

/** Migrations alone must bring every version 1 database to the schema of a new install. */
class SchemaUpgradeTest {

    private val schema = PayamaxDatabase.Schema.synchronous()

    private fun database(vararg statements: String) = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { driver ->
        statements.forEach { driver.execute(null, it, 0) }
    }

    private fun JdbcSqliteDriver.strings(sql: String): List<String> = executeQuery(
        null, sql,
        { cursor -> QueryResult.Value(buildList { while (cursor.next().value) add(cursor.getString(0) ?: "") }) },
        0
    ).value

    /** Every column and index of the app's tables; the order of columns doesn't matter. */
    private fun JdbcSqliteDriver.structure(): List<String> =
        listOf("PayamakEntity", "PayamakReportEntity", "RankedOriginEntity").flatMap { table ->
            strings(
                "SELECT '$table.' || name || ' ' || type || ' notnull=' || \"notnull\" || " +
                    "' default=' || ifnull(dflt_value, '-') || ' pk=' || pk FROM pragma_table_info('$table') ORDER BY name"
            ) + strings("SELECT '$table: ' || name FROM pragma_index_list('$table') ORDER BY name")
        }

    private fun newInstall() = database().also { schema.create(it) }

    @Test
    fun `when a version 1 database has no report table, then it gets the schema of a new install`() {
        // Arrange
        val driver = database(RANKED_ORIGINS)

        // Act
        schema.migrate(driver, 1, schema.version)

        // Assert
        assertEquals(newInstall().structure(), driver.structure())
    }

    @Test
    fun `when a version 1 database has reports and rankings, then both are kept and it gets the schema of a new install`() {
        // Arrange
        val driver = database(
            RANKED_ORIGINS,
            REPORTS,
            "INSERT INTO RankedOriginEntity VALUES (1, 'BANK', 0.5, 'User', 0, 1, NULL)",
            "INSERT INTO PayamakReportEntity VALUES (1, 'SHOP', 'sale', NULL, 'm', '[]', '[]', NULL, 0.1, '[]', 1, 0)",
        )

        // Act
        schema.migrate(driver, 1, schema.version)

        // Assert
        assertEquals(newInstall().structure(), driver.structure())
        assertEquals(listOf("BANK|User"), driver.strings("SELECT origin || '|' || source FROM RankedOriginEntity"))
        assertEquals(listOf("SHOP|sale|0"), driver.strings("SELECT origin || '|' || body || '|' || payamak_id FROM PayamakReportEntity"))
    }

    @Test
    fun `when a version 1 database is from before rankings were renamed, then it gets the schema of a new install`() {
        // Arrange
        val driver = database(RANKED_ORIGINS.replace("RankedOriginEntity", "PredefinedOriginEntity"))

        // Act
        schema.migrate(driver, 1, schema.version)

        // Assert
        assertEquals(newInstall().structure(), driver.structure())
    }

    @Test
    fun `when messages were stored with normalized addresses, then the upgrade has them read again`() {
        // Arrange
        val driver = database(RANKED_ORIGINS)
        schema.migrate(driver, 1, 7)
        driver.execute(
            null,
            "INSERT INTO PayamakEntity (payamak_id, origin, body, received, type, read, usability_class, rate, " +
                "process_results, rules_fingerprint, processed_at) " +
                "VALUES (1, '9123456789', 'hi', 1, 'Sent', 1, 'Usable', 0.8, '[]', '24-abc', 1)",
            0
        )

        // Act
        schema.migrate(driver, 7, schema.version)

        // Assert
        assertEquals(listOf("9123456789||"), driver.strings("SELECT origin || '|' || rules_fingerprint || '|' FROM PayamakEntity"))
    }

    private companion object {
        const val RANKED_ORIGINS = """
            CREATE TABLE RankedOriginEntity(
                id INTEGER PRIMARY KEY NOT NULL, origin TEXT NOT NULL UNIQUE, rank REAL NOT NULL, source TEXT NOT NULL,
                position INTEGER NOT NULL, last_synced INTEGER NOT NULL, global_id TEXT
            )"""

        const val REPORTS = """
            CREATE TABLE PayamakReportEntity(
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, origin TEXT NOT NULL, body TEXT, sha512 TEXT,
                moment TEXT NOT NULL, detected_diagnostics TEXT NOT NULL, expected_diagnostics TEXT NOT NULL,
                reporter_comment TEXT, calced_rank REAL NOT NULL, processors_report TEXT NOT NULL,
                created_at INTEGER NOT NULL, synced INTEGER NOT NULL DEFAULT 0
            )"""
    }
}
