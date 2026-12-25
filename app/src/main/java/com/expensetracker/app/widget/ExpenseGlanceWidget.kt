package com.expensetracker.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.expensetracker.app.MainActivity
import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.preferences.ThemePalette
import com.expensetracker.app.data.repository.AppContainer
import com.expensetracker.app.data.repository.WidgetSpendSummary
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.ui.quickadd.QuickAddActivity
import com.expensetracker.app.ui.theme.CategoryVisuals
import com.expensetracker.app.ui.theme.paletteColorScheme

private data class WidgetUiState(
    val summary: WidgetSpendSummary,
    val categories: List<CategoryEntity>,
    val formatConfig: MoneyFormatConfig,
    val themePalette: ThemePalette,
    val amoledDarkEnabled: Boolean,
)

class ExpenseGlanceWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = AppContainer.getInstance(context)
        suspend fun loadState(): WidgetUiState {
            val prefs = container.preferencesRepository.current()
            return WidgetUiState(
                summary = container.transactionRepository.getWidgetSpendSummarySync(),
                categories = container.categoryRepository.getWidgetCategoriesSync(),
                formatConfig = MoneyFormatConfig(
                    currencySymbol = prefs.currencySymbol,
                    decimalMode = prefs.decimalMode,
                    hideBalances = false,
                ),
                themePalette = prefs.themePalette,
                amoledDarkEnabled = prefs.amoledDarkEnabled,
            )
        }
        val initialState = loadState()

        provideContent {
            val prefs = currentState<Preferences>()
            val refreshToken = prefs[WidgetUpdater.REFRESH_TOKEN_KEY] ?: 0L
            val state by produceState(initialValue = initialState, key1 = refreshToken) {
                value = loadState()
            }

            val widgetColors = ColorProviders(
                light = paletteColorScheme(state.themePalette, darkTheme = false),
                dark = paletteColorScheme(state.themePalette, darkTheme = true, amoledDark = state.amoledDarkEnabled),
            )
            GlanceTheme(colors = widgetColors) {
                ExpenseWidgetContent(context = context, state = state)
            }
        }
    }
}

@Composable
private fun ExpenseWidgetContent(
    context: Context,
    state: WidgetUiState,
) {
    val openAppIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(20.dp)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(actionStartActivity(openAppIntent))
                .padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = "Today",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
                Text(
                    text = MoneyFormatter.format(state.summary.todayNetExpenseMinor, state.formatConfig, forceVisible = true),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }

            Column(
                modifier = GlanceModifier.defaultWeight(),
                horizontalAlignment = Alignment.End,
            ) {
                Text(
                    text = "This Month",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
                Text(
                    text = MoneyFormatter.format(state.summary.monthNetExpenseMinor, state.formatConfig, forceVisible = true),
                    style = TextStyle(
                        color = GlanceTheme.colors.primary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
        }

        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            state.categories.take(SeedDefaults.MAX_WIDGET_CATEGORIES).forEachIndexed { index, category ->
                if (index > 0) {
                    Spacer(modifier = GlanceModifier.width(6.dp))
                }
                val isOther = SeedDefaults.isProtectedFallback(category)
                val bgColor = if (isOther) GlanceTheme.colors.primary else GlanceTheme.colors.secondaryContainer
                val fgColor = if (isOther) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSecondaryContainer

                Column(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .height(48.dp)
                        .background(bgColor)
                        .cornerRadius(12.dp)
                        .clickable(actionStartActivity(QuickAddActivity.createIntent(context, category.id)))
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        provider = ImageProvider(CategoryVisuals.iconResFor(category.iconName)),
                        contentDescription = category.widgetButtonLabel,
                        modifier = GlanceModifier.size(16.dp),
                        colorFilter = ColorFilter.tint(fgColor),
                    )
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = category.widgetButtonLabel,
                        style = TextStyle(
                            color = fgColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
