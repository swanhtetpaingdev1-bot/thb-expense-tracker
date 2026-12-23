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
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.expensetracker.app.MainActivity
import com.expensetracker.app.data.CategoryDefaults
import com.expensetracker.app.data.CategoryEntity
import com.expensetracker.app.data.CategoryRepository
import com.expensetracker.app.data.ExpenseRepository
import com.expensetracker.app.data.SpendSummary
import com.expensetracker.app.ui.quickadd.QuickAddActivity
import com.expensetracker.app.ui.theme.CategoryVisuals
import com.expensetracker.app.util.CurrencyFormatter

private data class WidgetUiState(
    val summary: SpendSummary,
    val categories: List<CategoryEntity>,
)

class ExpenseGlanceWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val expenseRepository = ExpenseRepository.getInstance(context)
        val categoryRepository = CategoryRepository.getInstance(context)
        val initialState = WidgetUiState(
            summary = expenseRepository.getSpendSummarySync(),
            categories = categoryRepository.getWidgetCategoriesSync(),
        )

        provideContent {
            val prefs = currentState<Preferences>()
            val refreshToken = prefs[WidgetUpdater.REFRESH_TOKEN_KEY] ?: 0L
            val state by produceState(initialValue = initialState, key1 = refreshToken) {
                value = WidgetUiState(
                    summary = expenseRepository.getSpendSummarySync(),
                    categories = categoryRepository.getWidgetCategoriesSync(),
                )
            }

            GlanceTheme {
                ExpenseWidgetContent(
                    context = context,
                    state = state,
                )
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
                    text = CurrencyFormatter.formatThb(state.summary.todaySatang),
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
                    text = CurrencyFormatter.formatThb(state.summary.monthSatang),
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
            state.categories.take(CategoryDefaults.MAX_WIDGET_CATEGORIES).forEachIndexed { index, category ->
                if (index > 0) {
                    Spacer(modifier = GlanceModifier.width(6.dp))
                }
                val isOther = CategoryDefaults.isProtectedOther(category)
                val bgColor = if (isOther) {
                    GlanceTheme.colors.primary
                } else {
                    GlanceTheme.colors.secondaryContainer
                }
                val fgColor = if (isOther) {
                    GlanceTheme.colors.onPrimary
                } else {
                    GlanceTheme.colors.onSecondaryContainer
                }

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
                        provider = ImageProvider(CategoryVisuals.iconResFor(category.iconKey)),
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
