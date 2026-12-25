package com.expensetracker.app.ui.screens.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.expensetracker.app.domain.finance.CatchUpDayStatus
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.ui.AppUiState
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatchUpWeekScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onAddForDate: (LocalDate) -> Unit,
    onToggleNothingSpent: (LocalDate, (Boolean) -> Unit) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val days = uiState.catchUpWeek
    val unloggedCount = days.count { it.isUnlogged }
    val dayNameFmt = remember { DateTimeFormatter.ofPattern("EEE", Locale.US) }
    val shortDateFmt = remember { DateTimeFormatter.ofPattern("MMM d", Locale.US) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Catch-up Week", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Side-by-side 7-day status overview strip
            item(key = "strip") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val semantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Last 7 Days",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (unloggedCount == 0) {
                                    "All caught up!"
                                } else {
                                    "$unloggedCount unlogged"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (unloggedCount == 0) semantic.success else semantic.warning,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            days.forEach { day ->
                                val dotColor = when {
                                    day.entryCount > 0 -> semantic.success
                                    day.nothingSpent -> semantic.transfer
                                    day.isFrozen -> semantic.accentCyan
                                    else -> semantic.warning
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = day.date.format(dayNameFmt).take(2),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (day.isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(dotColor.copy(alpha = if (day.isUnlogged) 0.18f else 0.9f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "${day.date.dayOfMonth}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (day.isUnlogged) dotColor else MaterialTheme.colorScheme.surface,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = when {
                                            day.entryCount > 0 -> "${day.entryCount}"
                                            day.nothingSpent -> "0฿"
                                            day.isFrozen -> "❄"
                                            else -> "?"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = dotColor,
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Streak ${uiState.powerScoreSummary.currentStreakDays}d · Power ${uiState.powerScoreSummary.score} (${uiState.powerScoreSummary.level.label})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 2-column side-by-side grid of the 7 day cards
            val rows = days.chunked(2)
            rows.forEachIndexed { rowIdx, pair ->
                item(key = "grid_row_$rowIdx") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        pair.forEach { day ->
                            CatchUpDayCard(
                                day = day,
                                dayLabel = if (day.isToday) "Today" else day.date.format(dayNameFmt),
                                dateLabel = day.date.format(shortDateFmt),
                                spendText = MoneyFormatter.format(day.totalSpendMinor, uiState.formatConfig),
                                onAdd = { onAddForDate(day.date) },
                                onToggleNothingSpent = {
                                    onToggleNothingSpent(day.date) { toggled ->
                                        if (!toggled) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Entries already exist on ${day.date.format(shortDateFmt)}")
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatchUpDayCard(
    day: CatchUpDayStatus,
    dayLabel: String,
    dateLabel: String,
    spendText: String,
    onAdd: () -> Unit,
    onToggleNothingSpent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
    val highlightColor = when {
        day.entryCount > 0 -> semantic.success
        day.nothingSpent -> semantic.transfer
        day.isFrozen -> semantic.accentCyan
        else -> semantic.warning
    }

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (day.isUnlogged) {
                highlightColor.copy(alpha = 0.08f)
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        border = if (day.isUnlogged) BorderStroke(1.dp, highlightColor.copy(alpha = 0.45f)) else null,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "$dayLabel, $dateLabel",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val statusText = when {
                        day.entryCount > 0 -> "${day.entryCount} entry(s)"
                        day.nothingSpent -> "Nothing spent"
                        day.isFrozen -> "Freeze applied"
                        else -> "Unlogged"
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = highlightColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = if (day.entryCount > 0) spendText else "—",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Button(
                onClick = onAdd,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add", style = MaterialTheme.typography.labelMedium)
            }

            if (day.entryCount == 0) {
                if (day.nothingSpent) {
                    FilledTonalButton(
                        onClick = onToggleNothingSpent,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Undo 0 spent", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                } else {
                    OutlinedButton(
                        onClick = onToggleNothingSpent,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Nothing spent", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
    }
}
