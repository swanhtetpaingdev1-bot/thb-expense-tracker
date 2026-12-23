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
import com.expensetracker.app.ui.MainViewModel
import com.expensetracker.app.ui.dashboard.MainScreen
import com.expensetracker.app.ui.settings.SettingsScreen
import com.expensetracker.app.ui.theme.ExpenseTrackerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            ExpenseTrackerTheme {
                val viewModel: MainViewModel = viewModel()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current
                var showSettings by rememberSaveable { mutableStateOf(false) }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.refreshDateBounds()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                BackHandler(enabled = showSettings) {
                    showSettings = false
                }

                if (showSettings) {
                    SettingsScreen(
                        expenseCount = uiState.expenses.size,
                        onBack = { showSettings = false },
                        onExportToUri = viewModel::exportCsvToUri,
                        onBuildShareIntent = viewModel::buildShareCsvIntent,
                    )
                } else {
                    MainScreen(
                        uiState = uiState,
                        onOpenSettings = { showSettings = true },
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
