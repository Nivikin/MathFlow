package com.mathflow.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [CalculationEntity::class, LiveSheetEntity::class],
    version = 6,
    exportSchema = true
)
abstract class CalculationDatabase : RoomDatabase() {
    abstract fun calculationDao(): CalculationDao
    abstract fun liveSheetDao(): LiveSheetDao

    companion object {
        @Volatile
        private var INSTANCE: CalculationDatabase? = null

        fun getInstance(context: Context): CalculationDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CalculationDatabase::class.java,
                    "mathflow.db"
                ).addMigrations(*ALL_MIGRATIONS).build().also { INSTANCE = it }
            }

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE calculations ADD COLUMN decimalResult TEXT")
                db.execSQL("ALTER TABLE calculations ADD COLUMN calculationType TEXT NOT NULL DEFAULT 'NUMERIC'")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_calculations_createdAt ON calculations (createdAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_calculations_expression_result_calculationType_createdAt ON calculations (expression, result, calculationType, createdAt)")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE calculations ADD COLUMN encodedDocument TEXT")
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `live_sheets` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`linesSerialized` TEXT NOT NULL, " +
                        "`isTemplate` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)"
                )
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE calculations ADD COLUMN scalarAnswer TEXT")
            }
        }

        val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
    }
}
