package com.expensetracker.app.data.local.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.MoneyBucket
import com.expensetracker.app.domain.theme.ThemeMode
import com.expensetracker.app.domain.theme.ThemeScheduleResolver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class HomeLayoutMode(val label: String) {
    BALANCE("Balance"),
    SPENDING_ONLY("Spending"),
    BUDGET("Budget"),
}

enum class DecimalMode(val label: String) {
    AUTO("Auto"),
    ZERO("0"),
    TWO("2"),
}

enum class TextSizeScale(val label: String, val fontScale: Float) {
    SMALL("Small", 0.90f),
    MEDIUM("Medium", 1.00f),
    LARGE("Large", 1.12f),
}

enum class ThemePalette(val label: String) {
    EMERALD("Emerald"),
    OCEAN("Ocean"),
    SUNSET("Sunset"),
    PLUM("Plum"),
}

enum class AutoLockTimeout(val label: String, val timeoutMillis: Long) {
    IMMEDIATELY("Immediately", 0L),
    ONE_MINUTE("1 min", 60_000L),
    FIVE_MINUTES("5 min", 300_000L),
}

data class MoneyPlanPrefs(
    val needsPct: Int = 50,
    val wantsPct: Int = 30,
    val savingsPct: Int = 20,
    val categoryBucketMap: Map<Long, MoneyBucket> = defaultCategoryBuckets(),
    val safeToSpendEnabled: Boolean = true,
) {
    companion object {
        fun defaultCategoryBuckets(): Map<Long, MoneyBucket> = mapOf(
            SeedDefaults.FOOD_CATEGORY_ID to MoneyBucket.NEEDS,
            SeedDefaults.TRANSPORT_CATEGORY_ID to MoneyBucket.NEEDS,
            SeedDefaults.BILLS_CATEGORY_ID to MoneyBucket.NEEDS,
            SeedDefaults.HEALTH_CATEGORY_ID to MoneyBucket.NEEDS,
            SeedDefaults.EDUCATION_CATEGORY_ID to MoneyBucket.NEEDS,
            SeedDefaults.SHOPPING_CATEGORY_ID to MoneyBucket.WANTS,
            SeedDefaults.ENTERTAINMENT_CATEGORY_ID to MoneyBucket.WANTS,
            SeedDefaults.OTHER_EXPENSE_CATEGORY_ID to MoneyBucket.WANTS,
        )
    }
}

data class UserPreferences(
    val lastUsedAccountId: Long = SeedDefaults.CASH_ACCOUNT_ID,
    val homeLayoutMode: HomeLayoutMode = HomeLayoutMode.BALANCE,
    val carryOverBalance: Boolean = false,
    val hideBalances: Boolean = false,
    val currencyCode: String = "THB",
    val currencySymbol: String = "฿",
    val decimalMode: DecimalMode = DecimalMode.AUTO,
    val textSizeScale: TextSizeScale = TextSizeScale.MEDIUM,
    val themePalette: ThemePalette = ThemePalette.EMERALD,
    val useDynamicColor: Boolean = false,
    val showTransactionTime: Boolean = true,
    val dailyReminderEnabled: Boolean = false,
    val dailyReminderHour: Int = 21,
    val dailyReminderMinute: Int = 0,
    val moneyPlan: MoneyPlanPrefs = MoneyPlanPrefs(),
    val secondaryCurrencyCode: String? = null,
    val duplicateWindowMinutes: Int = 10,
    // Phase 3B streak freezes & FI assumptions (stored in DataStore; no Room schema change)
    val streakFreezeCount: Int = 0,
    val streakFreezeUsedDays: Set<Long> = emptySet(),
    val streakFreezeLastAwardedDay: Long? = null,
    val fiIncludeLoansInNetWorth: Boolean = true,
    val fiExpectedReturnPct: Double = 7.0,
    val fiSafeWithdrawalRatePct: Double = 4.0,
    val fiCurrentAge: Int? = null,
    val fiTargetAge: Int? = null,
    // Phase 4A Security & Privacy (stored in DataStore; zero Room schema changes)
    val appLockEnabled: Boolean = false,
    val pinHashB64: String? = null,
    val pinSaltB64: String? = null,
    val pinLength: Int = 4,
    val biometricUnlockEnabled: Boolean = false,
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.IMMEDIATELY,
    val requireLockForQuickAdd: Boolean = false,
    val hideInAppSwitcher: Boolean = false,
    val pinFailedAttempts: Int = 0,
    val pinLockoutUntilEpochMillis: Long = 0L,
    // Phase 4B Theme, AMOLED & Scheduled Night Mode (stored in DataStore; zero Room schema changes)
    val themeMode: ThemeMode = ThemeMode.DARK,
    val amoledDarkEnabled: Boolean = false,
    val nightScheduleEnabled: Boolean = false,
    val nightStartMinuteOfDay: Int = ThemeScheduleResolver.DEFAULT_NIGHT_START_MINUTE,
    val nightEndMinuteOfDay: Int = ThemeScheduleResolver.DEFAULT_NIGHT_END_MINUTE,
)

private val Context.userSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "user_settings")

class UserPreferencesRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val LAST_USED_ACCOUNT_ID = longPreferencesKey("last_used_account_id")
        val HOME_LAYOUT_MODE = stringPreferencesKey("home_layout_mode")
        val CARRY_OVER_BALANCE = booleanPreferencesKey("carry_over_balance")
        val HIDE_BALANCES = booleanPreferencesKey("hide_balances")
        val CURRENCY_CODE = stringPreferencesKey("currency_code")
        val CURRENCY_SYMBOL = stringPreferencesKey("currency_symbol")
        val DECIMAL_MODE = stringPreferencesKey("decimal_mode")
        val TEXT_SIZE_SCALE = stringPreferencesKey("text_size_scale")
        val THEME_PALETTE = stringPreferencesKey("theme_palette")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val SHOW_TRANSACTION_TIME = booleanPreferencesKey("show_transaction_time")
        val DAILY_REMINDER_ENABLED = booleanPreferencesKey("daily_reminder_enabled")
        val DAILY_REMINDER_HOUR = intPreferencesKey("daily_reminder_hour")
        val DAILY_REMINDER_MINUTE = intPreferencesKey("daily_reminder_minute")
        val PLAN_NEEDS_PCT = intPreferencesKey("plan_needs_pct")
        val PLAN_WANTS_PCT = intPreferencesKey("plan_wants_pct")
        val PLAN_SAVINGS_PCT = intPreferencesKey("plan_savings_pct")
        val PLAN_CATEGORY_BUCKETS_JSON = stringPreferencesKey("plan_category_buckets_json")
        val PLAN_SAFE_TO_SPEND_ENABLED = booleanPreferencesKey("plan_safe_to_spend_enabled")
        val LAST_RECURRING_NOTIF_DAY = longPreferencesKey("last_recurring_notif_day")
        val SECONDARY_CURRENCY_CODE = stringPreferencesKey("secondary_currency_code")
        val DUPLICATE_WINDOW_MINUTES = intPreferencesKey("duplicate_window_minutes")
        val STREAK_FREEZE_COUNT = intPreferencesKey("streak_freeze_count")
        val STREAK_FREEZE_USED_DAYS = stringPreferencesKey("streak_freeze_used_days")
        val STREAK_FREEZE_LAST_AWARDED_DAY = longPreferencesKey("streak_freeze_last_awarded_day")
        val FI_INCLUDE_LOANS = booleanPreferencesKey("fi_include_loans_in_net_worth")
        val FI_EXPECTED_RETURN_PCT = doublePreferencesKey("fi_expected_return_pct")
        val FI_SWR_PCT = doublePreferencesKey("fi_safe_withdrawal_rate_pct")
        val FI_CURRENT_AGE = intPreferencesKey("fi_current_age")
        val FI_TARGET_AGE = intPreferencesKey("fi_target_age")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val PIN_HASH_B64 = stringPreferencesKey("pin_hash_b64")
        val PIN_SALT_B64 = stringPreferencesKey("pin_salt_b64")
        val PIN_LENGTH = intPreferencesKey("pin_length")
        val BIOMETRIC_UNLOCK_ENABLED = booleanPreferencesKey("biometric_unlock_enabled")
        val AUTO_LOCK_TIMEOUT = stringPreferencesKey("auto_lock_timeout")
        val REQUIRE_LOCK_FOR_QUICK_ADD = booleanPreferencesKey("require_lock_for_quick_add")
        val HIDE_IN_APP_SWITCHER = booleanPreferencesKey("hide_in_app_switcher")
        val PIN_FAILED_ATTEMPTS = intPreferencesKey("pin_failed_attempts")
        val PIN_LOCKOUT_UNTIL_MS = longPreferencesKey("pin_lockout_until_ms")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AMOLED_DARK_ENABLED = booleanPreferencesKey("amoled_dark_enabled")
        val NIGHT_SCHEDULE_ENABLED = booleanPreferencesKey("night_schedule_enabled")
        val NIGHT_START_MINUTE = intPreferencesKey("night_start_minute")
        val NIGHT_END_MINUTE = intPreferencesKey("night_end_minute")
    }

    val preferencesFlow: Flow<UserPreferences> = context.userSettingsDataStore.data.map { prefs ->
        val rawBuckets = prefs[Keys.PLAN_CATEGORY_BUCKETS_JSON]
        val bucketMap = decodeBucketMap(rawBuckets)
        val usedDays = prefs[Keys.STREAK_FREEZE_USED_DAYS]
            ?.split(",")
            ?.mapNotNull { it.trim().toLongOrNull() }
            ?.toSet()
            .orEmpty()
        UserPreferences(
            lastUsedAccountId = prefs[Keys.LAST_USED_ACCOUNT_ID] ?: SeedDefaults.CASH_ACCOUNT_ID,
            homeLayoutMode = enumOrDefault(prefs[Keys.HOME_LAYOUT_MODE], HomeLayoutMode.BALANCE),
            carryOverBalance = prefs[Keys.CARRY_OVER_BALANCE] ?: false,
            hideBalances = prefs[Keys.HIDE_BALANCES] ?: false,
            currencyCode = prefs[Keys.CURRENCY_CODE] ?: "THB",
            currencySymbol = prefs[Keys.CURRENCY_SYMBOL] ?: "฿",
            decimalMode = enumOrDefault(prefs[Keys.DECIMAL_MODE], DecimalMode.AUTO),
            textSizeScale = enumOrDefault(prefs[Keys.TEXT_SIZE_SCALE], TextSizeScale.MEDIUM),
            themePalette = enumOrDefault(prefs[Keys.THEME_PALETTE], ThemePalette.EMERALD),
            useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: false,
            showTransactionTime = prefs[Keys.SHOW_TRANSACTION_TIME] ?: true,
            dailyReminderEnabled = prefs[Keys.DAILY_REMINDER_ENABLED] ?: false,
            dailyReminderHour = prefs[Keys.DAILY_REMINDER_HOUR] ?: 21,
            dailyReminderMinute = prefs[Keys.DAILY_REMINDER_MINUTE] ?: 0,
            moneyPlan = MoneyPlanPrefs(
                needsPct = prefs[Keys.PLAN_NEEDS_PCT] ?: 50,
                wantsPct = prefs[Keys.PLAN_WANTS_PCT] ?: 30,
                savingsPct = prefs[Keys.PLAN_SAVINGS_PCT] ?: 20,
                categoryBucketMap = bucketMap,
                safeToSpendEnabled = prefs[Keys.PLAN_SAFE_TO_SPEND_ENABLED] ?: true,
            ),
            secondaryCurrencyCode = prefs[Keys.SECONDARY_CURRENCY_CODE]?.takeIf { it.isNotBlank() },
            duplicateWindowMinutes = (prefs[Keys.DUPLICATE_WINDOW_MINUTES] ?: 10).coerceIn(1, 120),
            streakFreezeCount = (prefs[Keys.STREAK_FREEZE_COUNT] ?: 0).coerceIn(0, 3),
            streakFreezeUsedDays = usedDays,
            streakFreezeLastAwardedDay = prefs[Keys.STREAK_FREEZE_LAST_AWARDED_DAY],
            fiIncludeLoansInNetWorth = prefs[Keys.FI_INCLUDE_LOANS] ?: true,
            fiExpectedReturnPct = prefs[Keys.FI_EXPECTED_RETURN_PCT] ?: 7.0,
            fiSafeWithdrawalRatePct = prefs[Keys.FI_SWR_PCT] ?: 4.0,
            fiCurrentAge = prefs[Keys.FI_CURRENT_AGE],
            fiTargetAge = prefs[Keys.FI_TARGET_AGE],
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            pinHashB64 = prefs[Keys.PIN_HASH_B64]?.takeIf { it.isNotBlank() },
            pinSaltB64 = prefs[Keys.PIN_SALT_B64]?.takeIf { it.isNotBlank() },
            pinLength = (prefs[Keys.PIN_LENGTH] ?: 4).coerceIn(4, 6),
            biometricUnlockEnabled = prefs[Keys.BIOMETRIC_UNLOCK_ENABLED] ?: false,
            autoLockTimeout = enumOrDefault(prefs[Keys.AUTO_LOCK_TIMEOUT], AutoLockTimeout.IMMEDIATELY),
            requireLockForQuickAdd = prefs[Keys.REQUIRE_LOCK_FOR_QUICK_ADD] ?: false,
            hideInAppSwitcher = prefs[Keys.HIDE_IN_APP_SWITCHER] ?: false,
            pinFailedAttempts = (prefs[Keys.PIN_FAILED_ATTEMPTS] ?: 0).coerceAtLeast(0),
            pinLockoutUntilEpochMillis = (prefs[Keys.PIN_LOCKOUT_UNTIL_MS] ?: 0L).coerceAtLeast(0L),
            themeMode = enumOrDefault(prefs[Keys.THEME_MODE], ThemeMode.DARK),
            amoledDarkEnabled = prefs[Keys.AMOLED_DARK_ENABLED] ?: false,
            nightScheduleEnabled = prefs[Keys.NIGHT_SCHEDULE_ENABLED] ?: false,
            nightStartMinuteOfDay = ThemeScheduleResolver.clampMinuteOfDay(
                prefs[Keys.NIGHT_START_MINUTE] ?: ThemeScheduleResolver.DEFAULT_NIGHT_START_MINUTE,
            ),
            nightEndMinuteOfDay = ThemeScheduleResolver.clampMinuteOfDay(
                prefs[Keys.NIGHT_END_MINUTE] ?: ThemeScheduleResolver.DEFAULT_NIGHT_END_MINUTE,
            ),
        )
    }

    suspend fun current(): UserPreferences = preferencesFlow.first()

    suspend fun setLastUsedAccountId(id: Long) {
        context.userSettingsDataStore.edit { it[Keys.LAST_USED_ACCOUNT_ID] = id }
    }

    suspend fun setHomeLayoutMode(mode: HomeLayoutMode) {
        context.userSettingsDataStore.edit { it[Keys.HOME_LAYOUT_MODE] = mode.name }
    }

    suspend fun setCarryOverBalance(enabled: Boolean) {
        context.userSettingsDataStore.edit { it[Keys.CARRY_OVER_BALANCE] = enabled }
    }

    suspend fun toggleHideBalances() {
        context.userSettingsDataStore.edit { prefs ->
            prefs[Keys.HIDE_BALANCES] = !(prefs[Keys.HIDE_BALANCES] ?: false)
        }
    }

    suspend fun setCurrency(code: String, symbol: String) {
        val cleanCode = code.trim().uppercase().ifBlank { "THB" }
        val cleanSymbol = symbol.trim().ifBlank { "฿" }
        context.userSettingsDataStore.edit { prefs ->
            prefs[Keys.CURRENCY_CODE] = cleanCode
            prefs[Keys.CURRENCY_SYMBOL] = cleanSymbol
        }
    }

    suspend fun setDecimalMode(mode: DecimalMode) {
        context.userSettingsDataStore.edit { it[Keys.DECIMAL_MODE] = mode.name }
    }

    suspend fun setTextSizeScale(scale: TextSizeScale) {
        context.userSettingsDataStore.edit { it[Keys.TEXT_SIZE_SCALE] = scale.name }
    }

    suspend fun setThemePalette(palette: ThemePalette) {
        context.userSettingsDataStore.edit { it[Keys.THEME_PALETTE] = palette.name }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        context.userSettingsDataStore.edit { it[Keys.USE_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setShowTransactionTime(show: Boolean) {
        context.userSettingsDataStore.edit { it[Keys.SHOW_TRANSACTION_TIME] = show }
    }

    suspend fun setDailyReminder(enabled: Boolean, hour: Int, minute: Int) {
        context.userSettingsDataStore.edit { prefs ->
            prefs[Keys.DAILY_REMINDER_ENABLED] = enabled
            prefs[Keys.DAILY_REMINDER_HOUR] = hour.coerceIn(0, 23)
            prefs[Keys.DAILY_REMINDER_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    suspend fun setMoneyPlanSplit(needsPct: Int, wantsPct: Int, savingsPct: Int) {
        val n = needsPct.coerceIn(0, 100)
        val w = wantsPct.coerceIn(0, 100)
        val s = savingsPct.coerceIn(0, 100)
        context.userSettingsDataStore.edit { prefs ->
            prefs[Keys.PLAN_NEEDS_PCT] = n
            prefs[Keys.PLAN_WANTS_PCT] = w
            prefs[Keys.PLAN_SAVINGS_PCT] = s
        }
    }

    suspend fun setCategoryBucket(categoryId: Long, bucket: MoneyBucket) {
        context.userSettingsDataStore.edit { prefs ->
            val currentMap = decodeBucketMap(prefs[Keys.PLAN_CATEGORY_BUCKETS_JSON]).toMutableMap()
            currentMap[categoryId] = bucket
            val serialized = currentMap.entries.associate { it.key.toString() to it.value.name }
            prefs[Keys.PLAN_CATEGORY_BUCKETS_JSON] = json.encodeToString(serialized)
        }
    }

    suspend fun setSafeToSpendEnabled(enabled: Boolean) {
        context.userSettingsDataStore.edit { it[Keys.PLAN_SAFE_TO_SPEND_ENABLED] = enabled }
    }

    suspend fun getLastRecurringNotifEpochDay(): Long? =
        context.userSettingsDataStore.data.first()[Keys.LAST_RECURRING_NOTIF_DAY]

    suspend fun setLastRecurringNotifEpochDay(epochDay: Long) {
        context.userSettingsDataStore.edit { it[Keys.LAST_RECURRING_NOTIF_DAY] = epochDay }
    }

    suspend fun setSecondaryCurrencyCode(code: String?) {
        val clean = code?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        context.userSettingsDataStore.edit { prefs ->
            if (clean == null) {
                prefs.remove(Keys.SECONDARY_CURRENCY_CODE)
            } else {
                prefs[Keys.SECONDARY_CURRENCY_CODE] = clean
            }
        }
    }

    suspend fun setDuplicateWindowMinutes(minutes: Int) {
        context.userSettingsDataStore.edit { it[Keys.DUPLICATE_WINDOW_MINUTES] = minutes.coerceIn(1, 120) }
    }

    suspend fun updateStreakFreezeState(
        availableCount: Int,
        usedDays: Set<Long>,
        lastAwardedDay: Long?,
    ) {
        val trimmedUsed = usedDays.sorted().takeLast(90).joinToString(",")
        context.userSettingsDataStore.edit { prefs ->
            prefs[Keys.STREAK_FREEZE_COUNT] = availableCount.coerceIn(0, 3)
            if (trimmedUsed.isEmpty()) {
                prefs.remove(Keys.STREAK_FREEZE_USED_DAYS)
            } else {
                prefs[Keys.STREAK_FREEZE_USED_DAYS] = trimmedUsed
            }
            if (lastAwardedDay == null) {
                prefs.remove(Keys.STREAK_FREEZE_LAST_AWARDED_DAY)
            } else {
                prefs[Keys.STREAK_FREEZE_LAST_AWARDED_DAY] = lastAwardedDay
            }
        }
    }

    suspend fun setFiIncludeLoansInNetWorth(include: Boolean) {
        context.userSettingsDataStore.edit { it[Keys.FI_INCLUDE_LOANS] = include }
    }

    suspend fun setFiAssumptions(
        expectedReturnPct: Double,
        safeWithdrawalRatePct: Double,
        currentAge: Int?,
        targetAge: Int?,
    ) {
        context.userSettingsDataStore.edit { prefs ->
            prefs[Keys.FI_EXPECTED_RETURN_PCT] = expectedReturnPct.coerceIn(-20.0, 30.0)
            prefs[Keys.FI_SWR_PCT] = safeWithdrawalRatePct.coerceIn(0.5, 20.0)
            if (currentAge == null) {
                prefs.remove(Keys.FI_CURRENT_AGE)
            } else {
                prefs[Keys.FI_CURRENT_AGE] = currentAge.coerceIn(1, 120)
            }
            if (targetAge == null) {
                prefs.remove(Keys.FI_TARGET_AGE)
            } else {
                prefs[Keys.FI_TARGET_AGE] = targetAge.coerceIn(1, 120)
            }
        }
    }

    suspend fun setPinLock(hashB64: String, saltB64: String, pinLength: Int) {
        context.userSettingsDataStore.edit { prefs ->
            prefs[Keys.APP_LOCK_ENABLED] = true
            prefs[Keys.PIN_HASH_B64] = hashB64
            prefs[Keys.PIN_SALT_B64] = saltB64
            prefs[Keys.PIN_LENGTH] = pinLength.coerceIn(4, 6)
            prefs[Keys.PIN_FAILED_ATTEMPTS] = 0
            prefs[Keys.PIN_LOCKOUT_UNTIL_MS] = 0L
        }
    }

    suspend fun disablePinLock() {
        context.userSettingsDataStore.edit { prefs ->
            prefs[Keys.APP_LOCK_ENABLED] = false
            prefs[Keys.BIOMETRIC_UNLOCK_ENABLED] = false
            prefs.remove(Keys.PIN_HASH_B64)
            prefs.remove(Keys.PIN_SALT_B64)
            prefs[Keys.PIN_FAILED_ATTEMPTS] = 0
            prefs[Keys.PIN_LOCKOUT_UNTIL_MS] = 0L
        }
    }

    suspend fun setBiometricUnlockEnabled(enabled: Boolean) {
        context.userSettingsDataStore.edit { it[Keys.BIOMETRIC_UNLOCK_ENABLED] = enabled }
    }

    suspend fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        context.userSettingsDataStore.edit { it[Keys.AUTO_LOCK_TIMEOUT] = timeout.name }
    }

    suspend fun setRequireLockForQuickAdd(enabled: Boolean) {
        context.userSettingsDataStore.edit { it[Keys.REQUIRE_LOCK_FOR_QUICK_ADD] = enabled }
    }

    suspend fun setHideInAppSwitcher(enabled: Boolean) {
        context.userSettingsDataStore.edit { it[Keys.HIDE_IN_APP_SWITCHER] = enabled }
    }

    suspend fun updatePinAttemptState(failedAttempts: Int, lockoutUntilEpochMillis: Long) {
        context.userSettingsDataStore.edit { prefs ->
            prefs[Keys.PIN_FAILED_ATTEMPTS] = failedAttempts.coerceAtLeast(0)
            prefs[Keys.PIN_LOCKOUT_UNTIL_MS] = lockoutUntilEpochMillis.coerceAtLeast(0L)
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.userSettingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAmoledDarkEnabled(enabled: Boolean) {
        context.userSettingsDataStore.edit { it[Keys.AMOLED_DARK_ENABLED] = enabled }
    }

    suspend fun setNightScheduleEnabled(enabled: Boolean) {
        context.userSettingsDataStore.edit { it[Keys.NIGHT_SCHEDULE_ENABLED] = enabled }
    }

    suspend fun setNightScheduleWindow(startMinuteOfDay: Int, endMinuteOfDay: Int) {
        context.userSettingsDataStore.edit { prefs ->
            prefs[Keys.NIGHT_START_MINUTE] = ThemeScheduleResolver.clampMinuteOfDay(startMinuteOfDay)
            prefs[Keys.NIGHT_END_MINUTE] = ThemeScheduleResolver.clampMinuteOfDay(endMinuteOfDay)
        }
    }

    private fun decodeBucketMap(raw: String?): Map<Long, MoneyBucket> {
        if (raw.isNullOrBlank()) return MoneyPlanPrefs.defaultCategoryBuckets()
        return runCatching {
            val decoded = json.decodeFromString<Map<String, String>>(raw)
            val result = MoneyPlanPrefs.defaultCategoryBuckets().toMutableMap()
            decoded.forEach { (k, v) ->
                val id = k.toLongOrNull() ?: return@forEach
                val bucket = MoneyBucket.entries.firstOrNull { it.name.equals(v, ignoreCase = true) } ?: return@forEach
                result[id] = bucket
            }
            result.toMap()
        }.getOrElse { MoneyPlanPrefs.defaultCategoryBuckets() }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: fallback
}
