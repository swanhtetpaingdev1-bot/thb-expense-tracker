package com.expensetracker.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.expensetracker.app.data.local.dao.AccountDao
import com.expensetracker.app.data.local.dao.BudgetDao
import com.expensetracker.app.data.local.dao.CategoryDao
import com.expensetracker.app.data.local.dao.DailyCheckInDao
import com.expensetracker.app.data.local.dao.FxRateDao
import com.expensetracker.app.data.local.dao.LoanDao
import com.expensetracker.app.data.local.dao.RecurringRuleDao
import com.expensetracker.app.data.local.dao.SavingsGoalDao
import com.expensetracker.app.data.local.dao.TagDao
import com.expensetracker.app.data.local.dao.TransactionDao
import com.expensetracker.app.data.local.dao.TripDao
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.BudgetEntity
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.DailyCheckInEntity
import com.expensetracker.app.data.local.entity.FxRateCacheEntity
import com.expensetracker.app.data.local.entity.GoalContributionEntity
import com.expensetracker.app.data.local.entity.LoanEntity
import com.expensetracker.app.data.local.entity.LoanPaymentEntity
import com.expensetracker.app.data.local.entity.RecurringRuleEntity
import com.expensetracker.app.data.local.entity.SavingsGoalEntity
import com.expensetracker.app.data.local.entity.TagEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionSplitEntity
import com.expensetracker.app.data.local.entity.TransactionTagCrossRef
import com.expensetracker.app.data.local.entity.TripEntity

@Database(
    entities = [
        AccountEntity::class,
        CategoryEntity::class,
        TransactionEntity::class,
        TransactionSplitEntity::class,
        TagEntity::class,
        TransactionTagCrossRef::class,
        DailyCheckInEntity::class,
        BudgetEntity::class,
        RecurringRuleEntity::class,
        SavingsGoalEntity::class,
        GoalContributionEntity::class,
        LoanEntity::class,
        LoanPaymentEntity::class,
        TripEntity::class,
        FxRateCacheEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
@TypeConverters(RoomConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun transactionDao(): TransactionDao
    abstract fun tagDao(): TagDao
    abstract fun dailyCheckInDao(): DailyCheckInDao
    abstract fun budgetDao(): BudgetDao
    abstract fun recurringRuleDao(): RecurringRuleDao
    abstract fun savingsGoalDao(): SavingsGoalDao
    abstract fun loanDao(): LoanDao
    abstract fun tripDao(): TripDao
    abstract fun fxRateDao(): FxRateDao

    companion object {
        private const val DATABASE_NAME = "thb_expenses.db"

        @Volatile
        private var instance: AppDatabase? = null

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `accounts` ADD COLUMN `isPot` INTEGER NOT NULL DEFAULT 0")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `budgets` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `categoryId` INTEGER,
                        `subCategoryId` INTEGER,
                        `periodType` TEXT NOT NULL,
                        `limitMinor` INTEGER NOT NULL,
                        `monthlyOverridesJson` TEXT,
                        `rolloverEnabled` INTEGER NOT NULL,
                        `startDayOfMonth` INTEGER NOT NULL,
                        `isArchived` INTEGER NOT NULL,
                        `alert80LastPeriodKey` TEXT,
                        `alert100LastPeriodKey` TEXT
                    )
                    """.trimIndent(),
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_categoryId` ON `budgets` (`categoryId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_subCategoryId` ON `budgets` (`subCategoryId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_isArchived` ON `budgets` (`isArchived`)")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `recurring_rules` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `type` TEXT NOT NULL,
                        `amountMinor` INTEGER NOT NULL,
                        `accountId` INTEGER NOT NULL,
                        `toAccountId` INTEGER,
                        `categoryId` INTEGER,
                        `subCategoryId` INTEGER,
                        `payeeName` TEXT,
                        `note` TEXT,
                        `frequency` TEXT NOT NULL,
                        `intervalCount` INTEGER NOT NULL,
                        `nextDueEpochDay` INTEGER NOT NULL,
                        `endEpochDay` INTEGER,
                        `isSubscription` INTEGER NOT NULL,
                        `reminderDaysBefore` INTEGER NOT NULL,
                        `isPaused` INTEGER NOT NULL,
                        `autoLog` INTEGER NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `lastGeneratedEpochDay` INTEGER
                    )
                    """.trimIndent(),
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_rules_nextDueEpochDay` ON `recurring_rules` (`nextDueEpochDay`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_rules_isPaused` ON `recurring_rules` (`isPaused`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_rules_isSubscription` ON `recurring_rules` (`isSubscription`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_rules_accountId` ON `recurring_rules` (`accountId`)")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `savings_goals` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `targetMinor` INTEGER NOT NULL,
                        `savedMinor` INTEGER NOT NULL,
                        `targetEpochDay` INTEGER,
                        `linkedAccountId` INTEGER,
                        `colorHex` TEXT NOT NULL,
                        `iconName` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `isArchived` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_savings_goals_isArchived` ON `savings_goals` (`isArchived`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_savings_goals_linkedAccountId` ON `savings_goals` (`linkedAccountId`)")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `goal_contributions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `goalId` INTEGER NOT NULL,
                        `amountMinor` INTEGER NOT NULL,
                        `note` TEXT,
                        `timestampMillis` INTEGER NOT NULL,
                        FOREIGN KEY(`goalId`) REFERENCES `savings_goals`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_contributions_goalId` ON `goal_contributions` (`goalId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_contributions_timestampMillis` ON `goal_contributions` (`timestampMillis`)")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `loans` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `counterpartyName` TEXT NOT NULL,
                        `principalMinor` INTEGER NOT NULL,
                        `interestRateAnnualPct` REAL,
                        `monthlyPaymentMinor` INTEGER,
                        `dueDayOfMonth` INTEGER,
                        `dueEpochDay` INTEGER,
                        `startEpochDay` INTEGER NOT NULL,
                        `isClosed` INTEGER NOT NULL,
                        `note` TEXT,
                        `reminderEnabled` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_loans_kind` ON `loans` (`kind`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_loans_isClosed` ON `loans` (`isClosed`)")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `loan_payments` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `loanId` INTEGER NOT NULL,
                        `amountMinor` INTEGER NOT NULL,
                        `principalPortionMinor` INTEGER NOT NULL,
                        `interestPortionMinor` INTEGER NOT NULL,
                        `transactionId` INTEGER,
                        `timestampMillis` INTEGER NOT NULL,
                        `note` TEXT,
                        FOREIGN KEY(`loanId`) REFERENCES `loans`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_loan_payments_loanId` ON `loan_payments` (`loanId`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_loan_payments_timestampMillis` ON `loan_payments` (`timestampMillis`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_loan_payments_transactionId` ON `loan_payments` (`transactionId`)")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `trips` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `currencyCode` TEXT NOT NULL,
                        `startEpochDay` INTEGER NOT NULL,
                        `endEpochDay` INTEGER NOT NULL,
                        `budgetMinor` INTEGER,
                        `isActive` INTEGER NOT NULL,
                        `note` TEXT
                    )
                    """.trimIndent(),
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_trips_isActive` ON `trips` (`isActive`)")
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_trips_startEpochDay` ON `trips` (`startEpochDay`)")

                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `fx_rate_cache` (
                        `pairKey` TEXT NOT NULL,
                        `baseCurrency` TEXT NOT NULL,
                        `quoteCurrency` TEXT NOT NULL,
                        `rate` REAL NOT NULL,
                        `asOfDate` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        `isManualOverride` INTEGER NOT NULL,
                        PRIMARY KEY(`pairKey`)
                    )
                    """.trimIndent(),
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_fx_rate_cache_baseCurrency_quoteCurrency` ON `fx_rate_cache` (`baseCurrency`, `quoteCurrency`)",
                )
            }
        }

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(MIGRATION_3_4)
                    .addCallback(
                        object : Callback() {
                            override fun onCreate(db: SupportSQLiteDatabase) {
                                super.onCreate(db)
                                SeedDefaults.seedSql(db)
                            }
                        },
                    )
                    .build()
                    .also { instance = it }
            }
    }
}
