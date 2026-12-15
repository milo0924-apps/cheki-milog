package com.chekilog.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        GroupEntity::class,
        MemberEntity::class,
        CategoryEntity::class,
        EventEntity::class,
        HallEntity::class,
        ChekiRecordEntity::class,
        ChekiPhotoEntity::class,
        MonthlyBudgetEntity::class,
        DailyExpenseEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class ChekiDatabase : RoomDatabase() {
    abstract fun dao(): ChekiDao

    companion object {
        @Volatile
        private var INSTANCE: ChekiDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_expenses` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `dateEpochDay` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `amount` INTEGER NOT NULL,
                        `receiptImagePaths` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_daily_expenses_dateEpochDay` ON `daily_expenses` (`dateEpochDay`)"
                )
            }
        }

        fun getInstance(context: Context): ChekiDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    ChekiDatabase::class.java,
                    "chekilog.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
