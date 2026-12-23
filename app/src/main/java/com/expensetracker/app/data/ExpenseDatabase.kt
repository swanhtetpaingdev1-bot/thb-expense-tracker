package com.expensetracker.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ExpenseEntity::class, CategoryEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class ExpenseDatabase : RoomDatabase() {
    abstract fun expenseDao(): ExpenseDao
    abstract fun categoryDao(): CategoryDao

    companion object {
        private const val DATABASE_NAME = "thb_expenses.db"

        @Volatile
        private var instance: ExpenseDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `categories` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `iconKey` TEXT NOT NULL,
                        `colorHex` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `isPinnedToWidget` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                seedDefaultCategoriesSql(db)

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `expenses_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `amountSatang` INTEGER NOT NULL,
                        `categoryId` INTEGER NOT NULL,
                        `note` TEXT NOT NULL,
                        `timestampMillis` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO `expenses_new` (`id`, `amountSatang`, `categoryId`, `note`, `timestampMillis`)
                    SELECT
                        `id`,
                        `amountSatang`,
                        CASE UPPER(TRIM(`category`))
                            WHEN 'FOOD' THEN 1
                            WHEN 'TRANSPORT' THEN 2
                            WHEN 'SHOPPING' THEN 3
                            ELSE 4
                        END,
                        `note`,
                        `timestampMillis`
                    FROM `expenses`
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE `expenses`")
                db.execSQL("ALTER TABLE `expenses_new` RENAME TO `expenses`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_expenses_timestampMillis` ON `expenses` (`timestampMillis`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_expenses_categoryId` ON `expenses` (`categoryId`)",
                )
            }
        }

        private fun seedDefaultCategoriesSql(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                INSERT OR IGNORE INTO `categories` (`id`, `name`, `iconKey`, `colorHex`, `sortOrder`, `isPinnedToWidget`) VALUES
                    (1, 'Food', 'food', '#EA580C', 0, 1),
                    (2, 'Transport', 'transport', '#0284C7', 1, 1),
                    (3, 'Shopping', 'shopping', '#7C3AED', 2, 1),
                    (4, 'Other', 'other', '#0F766E', 3, 1)
                """.trimIndent(),
            )
        }

        fun getInstance(context: Context): ExpenseDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ExpenseDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(MIGRATION_1_2)
                    .addCallback(
                        object : Callback() {
                            override fun onCreate(db: SupportSQLiteDatabase) {
                                super.onCreate(db)
                                seedDefaultCategoriesSql(db)
                            }
                        },
                    )
                    .build()
                    .also { instance = it }
            }
    }
}
