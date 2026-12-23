package com.expensetracker.app.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.AccountType
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.CategoryType

object SeedDefaults {
    const val CASH_ACCOUNT_ID = 1L
    const val BANK_ACCOUNT_ID = 2L
    const val CREDIT_CARD_ACCOUNT_ID = 3L

    const val FOOD_CATEGORY_ID = 1L
    const val TRANSPORT_CATEGORY_ID = 2L
    const val SHOPPING_CATEGORY_ID = 3L
    const val OTHER_EXPENSE_CATEGORY_ID = 4L
    const val BILLS_CATEGORY_ID = 5L
    const val HEALTH_CATEGORY_ID = 6L
    const val ENTERTAINMENT_CATEGORY_ID = 7L
    const val EDUCATION_CATEGORY_ID = 8L

    const val SALARY_CATEGORY_ID = 9L
    const val FREELANCE_CATEGORY_ID = 10L
    const val GIFTS_INCOME_CATEGORY_ID = 11L
    const val INVESTMENTS_CATEGORY_ID = 12L
    const val OTHER_INCOME_CATEGORY_ID = 13L

    const val MAX_WIDGET_CATEGORIES = 4

    fun defaultAccounts(): List<AccountEntity> = listOf(
        AccountEntity(
            id = CASH_ACCOUNT_ID,
            name = "Cash",
            type = AccountType.CASH,
            openingBalanceMinor = 0L,
            currencyCode = "THB",
            colorHex = "#16A34A",
            iconName = "wallet",
            sortOrder = 0,
            isArchived = false,
        ),
        AccountEntity(
            id = BANK_ACCOUNT_ID,
            name = "Bank / PromptPay",
            type = AccountType.BANK,
            openingBalanceMinor = 0L,
            currencyCode = "THB",
            colorHex = "#0284C7",
            iconName = "bank",
            sortOrder = 1,
            isArchived = false,
        ),
        AccountEntity(
            id = CREDIT_CARD_ACCOUNT_ID,
            name = "Credit Card",
            type = AccountType.CREDIT_CARD,
            openingBalanceMinor = 0L,
            currencyCode = "THB",
            colorHex = "#7C3AED",
            iconName = "credit_card",
            sortOrder = 2,
            isArchived = false,
        ),
    )

    fun defaultParentCategories(): List<CategoryEntity> = listOf(
        CategoryEntity(FOOD_CATEGORY_ID, "Food & Dining", CategoryType.EXPENSE, null, "food", "#EA580C", 0, false, true),
        CategoryEntity(TRANSPORT_CATEGORY_ID, "Transport", CategoryType.EXPENSE, null, "transport", "#0284C7", 1, false, true),
        CategoryEntity(SHOPPING_CATEGORY_ID, "Shopping", CategoryType.EXPENSE, null, "shopping", "#7C3AED", 2, false, true),
        CategoryEntity(OTHER_EXPENSE_CATEGORY_ID, "Other", CategoryType.EXPENSE, null, "other", "#0F766E", 3, false, true),
        CategoryEntity(BILLS_CATEGORY_ID, "Bills & Utilities", CategoryType.EXPENSE, null, "bills", "#D97706", 4, false, false),
        CategoryEntity(HEALTH_CATEGORY_ID, "Health", CategoryType.EXPENSE, null, "health", "#DC2626", 5, false, false),
        CategoryEntity(ENTERTAINMENT_CATEGORY_ID, "Entertainment", CategoryType.EXPENSE, null, "entertainment", "#DB2777", 6, false, false),
        CategoryEntity(EDUCATION_CATEGORY_ID, "Education", CategoryType.EXPENSE, null, "education", "#2563EB", 7, false, false),
        CategoryEntity(SALARY_CATEGORY_ID, "Salary", CategoryType.INCOME, null, "salary", "#16A34A", 0, false, false),
        CategoryEntity(FREELANCE_CATEGORY_ID, "Freelance", CategoryType.INCOME, null, "freelance", "#0891B2", 1, false, false),
        CategoryEntity(GIFTS_INCOME_CATEGORY_ID, "Gifts & Bonus", CategoryType.INCOME, null, "gift", "#DB2777", 2, false, false),
        CategoryEntity(INVESTMENTS_CATEGORY_ID, "Investments", CategoryType.INCOME, null, "investment", "#4F46E5", 3, false, false),
        CategoryEntity(OTHER_INCOME_CATEGORY_ID, "Other Income", CategoryType.INCOME, null, "other", "#0F766E", 4, false, false),
    )

    fun defaultSubCategories(): List<CategoryEntity> = listOf(
        CategoryEntity(101L, "Street Food", CategoryType.EXPENSE, FOOD_CATEGORY_ID, "food", "#EA580C", 0, false, false),
        CategoryEntity(102L, "Cafe & Coffee", CategoryType.EXPENSE, FOOD_CATEGORY_ID, "coffee", "#D97706", 1, false, false),
        CategoryEntity(103L, "Groceries", CategoryType.EXPENSE, FOOD_CATEGORY_ID, "groceries", "#65A30D", 2, false, false),
        CategoryEntity(104L, "Restaurants", CategoryType.EXPENSE, FOOD_CATEGORY_ID, "food", "#DC2626", 3, false, false),
        CategoryEntity(201L, "BTS / MRT", CategoryType.EXPENSE, TRANSPORT_CATEGORY_ID, "transport", "#0284C7", 0, false, false),
        CategoryEntity(202L, "Grab / Taxi", CategoryType.EXPENSE, TRANSPORT_CATEGORY_ID, "transport", "#16A34A", 1, false, false),
        CategoryEntity(203L, "Fuel", CategoryType.EXPENSE, TRANSPORT_CATEGORY_ID, "bills", "#D97706", 2, false, false),
        CategoryEntity(301L, "Clothing", CategoryType.EXPENSE, SHOPPING_CATEGORY_ID, "shopping", "#7C3AED", 0, false, false),
        CategoryEntity(302L, "Electronics", CategoryType.EXPENSE, SHOPPING_CATEGORY_ID, "work", "#2563EB", 1, false, false),
        CategoryEntity(303L, "Household", CategoryType.EXPENSE, SHOPPING_CATEGORY_ID, "home", "#0891B2", 2, false, false),
        CategoryEntity(501L, "Mobile & Internet", CategoryType.EXPENSE, BILLS_CATEGORY_ID, "ewallet", "#4F46E5", 0, false, false),
        CategoryEntity(502L, "Electricity & Water", CategoryType.EXPENSE, BILLS_CATEGORY_ID, "bills", "#D97706", 1, false, false),
    )

    fun isProtectedFallback(category: CategoryEntity): Boolean =
        (category.type == CategoryType.EXPENSE &&
            (category.id == OTHER_EXPENSE_CATEGORY_ID || category.name.equals("Other", ignoreCase = true))) ||
            (category.type == CategoryType.INCOME &&
                (category.id == OTHER_INCOME_CATEGORY_ID || category.name.equals("Other Income", ignoreCase = true)))

    fun seedSql(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            INSERT OR IGNORE INTO `accounts` (`id`, `name`, `type`, `openingBalanceMinor`, `currencyCode`, `colorHex`, `iconName`, `sortOrder`, `isArchived`, `isPot`) VALUES
                (1, 'Cash', 'CASH', 0, 'THB', '#16A34A', 'wallet', 0, 0, 0),
                (2, 'Bank / PromptPay', 'BANK', 0, 'THB', '#0284C7', 'bank', 1, 0, 0),
                (3, 'Credit Card', 'CREDIT_CARD', 0, 'THB', '#7C3AED', 'credit_card', 2, 0, 0)
            """.trimIndent(),
        )
        // Insert parent categories first to satisfy self-referencing FK.
        db.execSQL(
            """
            INSERT OR IGNORE INTO `categories` (`id`, `name`, `type`, `parentCategoryId`, `iconName`, `colorHex`, `sortOrder`, `isArchived`, `isPinnedToWidget`) VALUES
                (1, 'Food & Dining', 'EXPENSE', NULL, 'food', '#EA580C', 0, 0, 1),
                (2, 'Transport', 'EXPENSE', NULL, 'transport', '#0284C7', 1, 0, 1),
                (3, 'Shopping', 'EXPENSE', NULL, 'shopping', '#7C3AED', 2, 0, 1),
                (4, 'Other', 'EXPENSE', NULL, 'other', '#0F766E', 3, 0, 1),
                (5, 'Bills & Utilities', 'EXPENSE', NULL, 'bills', '#D97706', 4, 0, 0),
                (6, 'Health', 'EXPENSE', NULL, 'health', '#DC2626', 5, 0, 0),
                (7, 'Entertainment', 'EXPENSE', NULL, 'entertainment', '#DB2777', 6, 0, 0),
                (8, 'Education', 'EXPENSE', NULL, 'education', '#2563EB', 7, 0, 0),
                (9, 'Salary', 'INCOME', NULL, 'salary', '#16A34A', 0, 0, 0),
                (10, 'Freelance', 'INCOME', NULL, 'freelance', '#0891B2', 1, 0, 0),
                (11, 'Gifts & Bonus', 'INCOME', NULL, 'gift', '#DB2777', 2, 0, 0),
                (12, 'Investments', 'INCOME', NULL, 'investment', '#4F46E5', 3, 0, 0),
                (13, 'Other Income', 'INCOME', NULL, 'other', '#0F766E', 4, 0, 0)
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT OR IGNORE INTO `categories` (`id`, `name`, `type`, `parentCategoryId`, `iconName`, `colorHex`, `sortOrder`, `isArchived`, `isPinnedToWidget`) VALUES
                (101, 'Street Food', 'EXPENSE', 1, 'food', '#EA580C', 0, 0, 0),
                (102, 'Cafe & Coffee', 'EXPENSE', 1, 'coffee', '#D97706', 1, 0, 0),
                (103, 'Groceries', 'EXPENSE', 1, 'groceries', '#65A30D', 2, 0, 0),
                (104, 'Restaurants', 'EXPENSE', 1, 'food', '#DC2626', 3, 0, 0),
                (201, 'BTS / MRT', 'EXPENSE', 2, 'transport', '#0284C7', 0, 0, 0),
                (202, 'Grab / Taxi', 'EXPENSE', 2, 'transport', '#16A34A', 1, 0, 0),
                (203, 'Fuel', 'EXPENSE', 2, 'bills', '#D97706', 2, 0, 0),
                (301, 'Clothing', 'EXPENSE', 3, 'shopping', '#7C3AED', 0, 0, 0),
                (302, 'Electronics', 'EXPENSE', 3, 'work', '#2563EB', 1, 0, 0),
                (303, 'Household', 'EXPENSE', 3, 'home', '#0891B2', 2, 0, 0),
                (501, 'Mobile & Internet', 'EXPENSE', 5, 'ewallet', '#4F46E5', 0, 0, 0),
                (502, 'Electricity & Water', 'EXPENSE', 5, 'bills', '#D97706', 1, 0, 0)
            """.trimIndent(),
        )
    }
}
