package com.mathflow.app.data

import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DatabaseMigrationTest {

    @Test
    fun migrationToSixKeepsFavoritesAndExistingDocuments() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { st ->
                extractInitSqlStatements(4).forEach { st.execute(it) }
                val db = jdbcAsSupportDb(conn)
                CalculationDatabase.MIGRATION_4_5.migrate(db)
                st.execute("INSERT INTO calculations (expression,result,createdAt,angleMode,calculationType,isFavorite,encodedDocument) VALUES ('1/3','≈ 0.33',1,'DEG','BASIC',1,'doc')")
                st.execute("INSERT INTO live_sheets (title,linesSerialized,isTemplate,updatedAt) VALUES ('test','1/3',0,1)")
                CalculationDatabase.MIGRATION_5_6.migrate(db)
                st.executeQuery("SELECT * FROM calculations").use { row ->
                    assertTrue(row.next())
                    assertEquals(1, row.getInt("isFavorite"))
                    assertEquals("doc", row.getString("encodedDocument"))
                    assertEquals("≈ 0.33", row.getString("result"))
                    assertNull(row.getString("scalarAnswer"))
                }
                st.executeQuery("SELECT linesSerialized FROM live_sheets").use { row ->
                    assertTrue(row.next())
                    assertEquals("1/3", row.getString(1))
                }
            }
        }
    }

    private fun resolveSchemaFile(version: Int): File {
        val candidates = listOf(
            File("schemas/com.mathflow.app.data.CalculationDatabase/$version.json"),
            File("app/schemas/com.mathflow.app.data.CalculationDatabase/$version.json")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Exported Room schema $version.json not found in ${candidates.map { it.absolutePath }}")
    }

    private fun extractInitSqlStatements(version: Int): List<String> {
        val raw = resolveSchemaFile(version).readText()
        return Regex(""""createSql"\s*:\s*"((?:\\.|[^"])*)"""")
            .findAll(raw)
            .map { match ->
                match.groupValues[1]
                    .replace("`", "")
                    .replace("\${TABLE_NAME}", "calculations")
                    .replace("\\\"", "\"")
            }
            .toList()
            .also { check(it.isNotEmpty()) { "createSql not found in schema $version.json" } }
    }

    private fun jdbcAsSupportDb(conn: Connection): SupportSQLiteDatabase =
        Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            when (method.name) {
                "execSQL" -> {
                    val sql = args?.firstOrNull() as String
                    conn.createStatement().use { st -> st.execute(sql) }
                    null
                }
                else -> throw UnsupportedOperationException("Unexpected SupportSQLiteDatabase call: ${method.name}")
            }
        } as SupportSQLiteDatabase

    private fun assertSchemaV4Structure(conn: Connection) {
        val cols = linkedMapOf<String, Pair<String, Boolean>>()
        conn.createStatement().use { st ->
            st.executeQuery("PRAGMA table_info('calculations')").use { rs ->
                while (rs.next()) {
                    val name = rs.getString("name")
                    val type = rs.getString("type").uppercase()
                    val notNull = rs.getInt("notnull") == 1
                    cols[name] = type to notNull
                }
            }
        }
        assertEquals(
            listOf(
                "id",
                "expression",
                "result",
                "createdAt",
                "angleMode",
                "isFavorite",
                "decimalResult",
                "calculationType",
                "encodedDocument"
            ).toSet(),
            cols.keys
        )
        assertTrue(cols["expression"]!!.second)
        assertTrue(cols["result"]!!.second)
        assertTrue(cols["createdAt"]!!.second)
        assertTrue(cols["angleMode"]!!.second)
        assertTrue(cols["calculationType"]!!.second)
        assertTrue(cols["isFavorite"]!!.second)
        assertFalse(cols["decimalResult"]!!.second)
        assertFalse(cols["encodedDocument"]!!.second)

        val indexNames = mutableSetOf<String>()
        conn.createStatement().use { st ->
            st.executeQuery("PRAGMA index_list('calculations')").use { rs ->
                while (rs.next()) {
                    indexNames += rs.getString("name")
                }
            }
        }
        assertTrue("index_calculations_createdAt" in indexNames)
        assertTrue("index_calculations_expression_result_calculationType_createdAt" in indexNames)
    }

    @Test
    fun allExportedRoomSchemasExist() {
        for (v in 1..4) {
            val file = resolveSchemaFile(v)
            assertTrue(file.length() > 100L, "Schema $v.json looks empty")
        }
    }

    @Test
    fun migrate1To4PreservesHistoryAndMatchesSchemaV4() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { st ->
                extractInitSqlStatements(1).forEach { st.execute(it) }
                st.execute(
                    "INSERT INTO calculations (id, expression, result, createdAt, angleMode, isFavorite) " +
                        "VALUES (1, '6565÷57', '6565/57', 1700000000000, 'DEG', 1)"
                )
            }
            val db = jdbcAsSupportDb(conn)
            CalculationDatabase.MIGRATION_1_2.migrate(db)
            CalculationDatabase.MIGRATION_2_3.migrate(db)
            CalculationDatabase.MIGRATION_3_4.migrate(db)

            assertSchemaV4Structure(conn)
            conn.createStatement().use { st ->
                st.executeQuery("SELECT * FROM calculations WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("6565÷57", rs.getString("expression"))
                    assertEquals("6565/57", rs.getString("result"))
                    assertNull(rs.getString("decimalResult"))
                    assertEquals("NUMERIC", rs.getString("calculationType"))
                    assertEquals(1, rs.getInt("isFavorite"))
                    assertNull(rs.getString("encodedDocument"))
                }
            }
        }
    }

    @Test
    fun migrate2To4PreservesHistoryAndMatchesSchemaV4() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { st ->
                extractInitSqlStatements(2).forEach { st.execute(it) }
                st.execute(
                    "INSERT INTO calculations (id, expression, result, decimalResult, createdAt, angleMode, calculationType, isFavorite) " +
                        "VALUES (2, '1÷3', '1/3', '0,(3)', 1700000001000, 'RAD', 'NUMERIC', 0)"
                )
            }
            val db = jdbcAsSupportDb(conn)
            CalculationDatabase.MIGRATION_2_3.migrate(db)
            CalculationDatabase.MIGRATION_3_4.migrate(db)

            assertSchemaV4Structure(conn)
            conn.createStatement().use { st ->
                st.executeQuery("SELECT * FROM calculations WHERE id = 2").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("1÷3", rs.getString("expression"))
                    assertEquals("0,(3)", rs.getString("decimalResult"))
                    assertEquals("RAD", rs.getString("angleMode"))
                    assertNull(rs.getString("encodedDocument"))
                }
            }
        }
    }

    @Test
    fun migrate3To4PreservesHistoryAndMatchesSchemaV4() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { st ->
                extractInitSqlStatements(3).forEach { st.execute(it) }
                st.execute(
                    "INSERT INTO calculations (id, expression, result, decimalResult, createdAt, angleMode, calculationType, isFavorite) " +
                        "VALUES (3, 'x^2-4=0', 'x = ±2', NULL, 1700000002000, 'DEG', 'ALGEBRA', 1)"
                )
            }
            val db = jdbcAsSupportDb(conn)
            CalculationDatabase.MIGRATION_3_4.migrate(db)

            assertSchemaV4Structure(conn)
            conn.createStatement().use { st ->
                st.executeQuery("SELECT * FROM calculations WHERE id = 3").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("ALGEBRA", rs.getString("calculationType"))
                    assertEquals("x = ±2", rs.getString("result"))
                    assertNull(rs.getString("encodedDocument"))
                }
            }
        }
    }
}
