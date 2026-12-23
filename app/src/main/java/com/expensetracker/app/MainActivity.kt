package com.expensetracker.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.app.data.CategoryDefaults
import com.expensetracker.app.ui.MainViewModel
import com.expensetracker.app.ui.dashboard.MainScreen
import com.expensetracker.app.ui.settings.ManageCategoriesScreen
import com.expensetracker.app.ui.settings.SettingsScreen
import com.expensetracker.app.ui.theme.ExpenseTrackerTheme

private enum class AppRoute {
    DASHBOARD,
    SETTINGS,
    MANAGE_CATEGORIES,
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            ExpenseTrackerTheme {
                val viewModel: MainViewModel = viewModel()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current
                var route by rememberSaveable { mutableStateOf(AppRoute.DASHBOARD) }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.refreshDateBounds()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                BackHandler(enabled = route != AppRoute.DASHBOARD) {
                    route = when (route) {
                        AppRoute.MANAGE_CATEGORIES -> AppRoute.SETTINGS
                        AppRoute.SETTINGS -> AppRoute.DASHBOARD
                        AppRoute.DASHBOARD -> AppRoute.DASHBOARD
                    }
                }

                when (route) {
                    AppRoute.MANAGE_CATEGORIES -> ManageCategoriesScreen(
                        categories = uiState.categories,
                        onBack = { route = AppRoute.SETTINGS },
                        onCreateCategory = viewModel::createCategory,
                        onUpdateCategory = viewModel::updateCategory,
                        onMoveCategory = viewModel::moveCategory,
                        onToggleWidgetPin = viewModel::toggleWidgetPin,
                        onDeleteCategory = viewModel::deleteCategory,
                    )

                    AppRoute.SETTINGS -> SettingsScreen(
                        expenseCount = uiState.totalSavedExpenseCount,
                        categoryCount = uiState.categories.size,
                        widgetCategoryNames = uiState.categories
                            .filter { it.isPinnedToWidget }
                            .take(CategoryDefaults.MAX_WIDGET_CATEGORIES)
                            .map { it.name },
                        onOpenManageCategories = { route = AppRoute.MANAGE_CATEGORIES },
                        onBack = { route = AppRoute.DASHBOARD },
                        onExportToUri = viewModel::exportCsvToUri,
                        onBuildShareIntent = viewModel::buildShareCsvIntent,
                    )

                    AppRoute.DASHBOARD -> MainScreen(
                        uiState = uiState,
                        onSelectPeriodMode = viewModel::setPeriodMode,
                        onPreviousPeriod = viewModel::previousPeriod,
                        onNextPeriod = viewModel::nextPeriod,
                        onOpenSettings = { route = AppRoute.SETTINGS },
                        onCreateCategory = viewModel::createCategory,
                        onAddExpense = viewModel::addExpense,
                        onUpdateExpense = viewModel::updateExpense,
                        onDeleteExpense = viewModel::deleteExpense,
                        onRestoreExpense = viewModel::restoreExpense,
                    )
                }
            }
        }
    }
}
