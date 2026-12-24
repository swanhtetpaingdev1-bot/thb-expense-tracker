package com.expensetracker.app.data.local

import androidx.room.TypeConverter
import com.expensetracker.app.data.local.entity.AccountType
import com.expensetracker.app.data.local.entity.AutoLogAction
import com.expensetracker.app.data.local.entity.BudgetPeriodType
import com.expensetracker.app.data.local.entity.CaptureSource
import com.expensetracker.app.data.local.entity.CaptureStatus
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.data.local.entity.InvestmentKind
import com.expensetracker.app.data.local.entity.LoanKind
import com.expensetracker.app.data.local.entity.RecurringFrequency
import com.expensetracker.app.data.local.entity.TransactionType

class RoomConverters {
    @TypeConverter
    fun fromAccountType(type: AccountType): String = type.name

    @TypeConverter
    fun toAccountType(value: String): AccountType =
        AccountType.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: AccountType.CASH

    @TypeConverter
    fun fromCategoryType(type: CategoryType): String = type.name

    @TypeConverter
    fun toCategoryType(value: String): CategoryType =
        CategoryType.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: CategoryType.EXPENSE

    @TypeConverter
    fun fromTransactionType(type: TransactionType): String = type.name

    @TypeConverter
    fun toTransactionType(value: String): TransactionType =
        TransactionType.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: TransactionType.EXPENSE

    @TypeConverter
    fun fromBudgetPeriodType(type: BudgetPeriodType): String = type.name

    @TypeConverter
    fun toBudgetPeriodType(value: String): BudgetPeriodType =
        BudgetPeriodType.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: BudgetPeriodType.MONTHLY

    @TypeConverter
    fun fromRecurringFrequency(freq: RecurringFrequency): String = freq.name

    @TypeConverter
    fun toRecurringFrequency(value: String): RecurringFrequency =
        RecurringFrequency.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: RecurringFrequency.MONTHLY

    @TypeConverter
    fun fromLoanKind(kind: LoanKind): String = kind.name

    @TypeConverter
    fun toLoanKind(value: String): LoanKind =
        LoanKind.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: LoanKind.LEND

    @TypeConverter
    fun fromAutoLogAction(action: AutoLogAction): String = action.name

    @TypeConverter
    fun toAutoLogAction(value: String): AutoLogAction =
        AutoLogAction.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: AutoLogAction.QUEUE_DRAFT

    @TypeConverter
    fun fromCaptureSource(source: CaptureSource): String = source.name

    @TypeConverter
    fun toCaptureSource(value: String): CaptureSource =
        CaptureSource.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: CaptureSource.PASTE

    @TypeConverter
    fun fromCaptureStatus(status: CaptureStatus): String = status.name

    @TypeConverter
    fun toCaptureStatus(value: String): CaptureStatus =
        CaptureStatus.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: CaptureStatus.PENDING

    @TypeConverter
    fun fromInvestmentKind(kind: InvestmentKind): String = kind.name

    @TypeConverter
    fun toInvestmentKind(value: String): InvestmentKind =
        InvestmentKind.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: InvestmentKind.OTHER
}
