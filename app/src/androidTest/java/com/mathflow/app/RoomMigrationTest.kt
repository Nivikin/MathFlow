package com.mathflow.app

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mathflow.app.data.CalculationDatabase
import com.mathflow.app.data.CalculationEntity
import com.mathflow.app.data.CalculationRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        CalculationDatabase::class.java
    )

    @Test
    fun calculatorFindsEarlierScalarWithTiedTimestampsAndManyDocuments() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, CalculationDatabase::class.java).build()
        try {
            val dao = db.calculationDao()
            dao.insert(CalculationEntity(expression = "1/3", result = "≈ 0.33", scalarAnswer = "1/3", createdAt = 1))
            repeat(45) {
                dao.insert(CalculationEntity(expression = "matrix$it", result = "[1,2]", createdAt = 1))
            }
            val preview = CalculationRepository(dao).observeCalculatorHistory().first()
            assertEquals(6, preview.recent.size)
            assertEquals("matrix44", preview.recent.first().expression)
            assertEquals("1/3", preview.lastAnswer)
        } finally {
            db.close()
        }
    }

    @Test
    fun migrateAll_1_to_6_preservesHistoryAndCreatesLiveSheets() {
        val dbName = "migration-1-to-6-test.db"
        helper.createDatabase(dbName, 1).apply {
            execSQL(
                "INSERT INTO calculations (expression, result, createdAt, angleMode, isFavorite) " +
                    "VALUES ('2+2', '4', 1700000000000, 'DEG', 1)"
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            dbName,
            6,
            true,
            *CalculationDatabase.ALL_MIGRATIONS
        )

        migrated.query("SELECT expression, result, calculationType, isFavorite, encodedDocument, scalarAnswer FROM calculations").use { cursor ->
            assertTrue("Expected migrated history row", cursor.moveToFirst())
            assertEquals("2+2", cursor.getString(0))
            assertEquals("4", cursor.getString(1))
            assertEquals("NUMERIC", cursor.getString(2))
            assertEquals(1, cursor.getInt(3))
            assertTrue(cursor.isNull(4))
            assertTrue(cursor.isNull(5))
        }

        migrated.execSQL(
            "INSERT INTO live_sheets (title, linesSerialized, isTemplate, updatedAt) " +
                "VALUES ('Ом', 'U = 220\nR = 44', 0, 1700000005000)"
        )
        migrated.query("SELECT title, isTemplate FROM live_sheets").use { cursor ->
            assertTrue("Expected inserted live sheet row", cursor.moveToFirst())
            assertEquals("Ом", cursor.getString(0))
            assertEquals(0, cursor.getInt(1))
        }
        migrated.close()
    }

    @Test
    fun migrate4To5_preservesEncodedDocumentAndAddsLiveSheets() {
        val dbName = "migration-4-to-5-test.db"
        helper.createDatabase(dbName, 4).apply {
            execSQL(
                "INSERT INTO calculations (expression, result, decimalResult, calculationType, createdAt, angleMode, isFavorite, encodedDocument) " +
                    "VALUES ('1/2', '1/2', '0.5', 'NUMERIC', 1700000001000, 'RAD', 0, 'enc_v4')"
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            dbName,
            5,
            true,
            CalculationDatabase.MIGRATION_4_5
        )

        migrated.query("SELECT expression, decimalResult, encodedDocument FROM calculations").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("1/2", cursor.getString(0))
            assertEquals("0.5", cursor.getString(1))
            assertEquals("enc_v4", cursor.getString(2))
        }
        migrated.query("SELECT COUNT(*) FROM live_sheets").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        migrated.close()
    }
}
