package com.expensetracker.app.data.local.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.expensetracker.app.data.local.SeedDefaults
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class HomeLayoutMode(val label: String) {
    BALANCE("Balance"),
    SPENDING_ONLY("Spending Only"),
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
)

private val Context.userSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "user_settings")

class UserPreferencesRepository(private val context: Context) {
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
    }

    val preferencesFlow: Flow<UserPreferences> = context.userSettingsDataStore.data.map { prefs ->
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

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: fallback
}
