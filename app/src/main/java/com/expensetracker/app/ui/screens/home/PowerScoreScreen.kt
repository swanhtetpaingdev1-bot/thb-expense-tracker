package com.expensetracker.app.ui.screens.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.domain.finance.PowerBadge
import com.expensetracker.app.domain.finance.PowerBadgeId
import com.expensetracker.app.ui.AppUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PowerScoreScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onOpenCatchUpWeek: () -> Unit,
) {
    val summary = uiState.powerScoreSummary
    val unlockedCount = summary.badges.count { it.isUnlocked }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Power Score & Streaks", style = MaterialTheme.typography.titleLarge) },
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Score & Level Hero Card
            item(key = "score_hero") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = "Consistency Score",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                                Text(
                                    text = "${summary.score} / 100",
                                    style = MaterialTheme.typography.headlineLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primary,
                            ) {
                                Text(
                                    text = summary.level.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        }

                        LinearProgressIndicator(
                            progress = { summary.levelProgressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )

                        Text(
                            text = summary.nextLevel?.let { next ->
                                "${summary.pointsToNextLevel} pts to ${next.label} · Measures daily check-ins only, never spend amount."
                            } ?: "Top level reached! Keep logging consistently.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ScoreMiniMetric("Current", "${summary.currentStreakDays}d", Modifier.weight(1f))
                            ScoreMiniMetric("Longest", "${summary.longestStreakDays}d", Modifier.weight(1f))
                            ScoreMiniMetric("Last 30d", "${summary.activeDaysInLast30}/30", Modifier.weight(1f))
                        }
                    }
                }
            }

            // 2. Streak Freezes Card
            item(key = "freezes") {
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
                            Text("Streak Freezes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "${summary.freezesAvailable} / ${summary.maxFreezes}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = semantic.accentCyan,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (slot in 0 until summary.maxFreezes) {
                                val filled = slot < summary.freezesAvailable
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (filled) semantic.accentCyan.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    border = if (filled) BorderStroke(1.dp, semantic.accentCyan) else null,
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            text = if (filled) "❄" else "○",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = if (filled) semantic.accentCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = if (filled) "Ready" else "Empty",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (filled) semantic.accentCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                        if (summary.autoAppliedFreezeYesterday) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = semantic.refundContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "❄ A streak freeze automatically protected yesterday so your streak stayed intact.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.onRefundContainer,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                        Text(
                            text = "Earn 1 freeze every 7 consecutive days logged or marked \"Nothing spent\" (max 3). Missing exactly 1 day automatically consumes a freeze.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 3. Catch-up Week shortcut
            item(key = "catchup_link") {
                val linkSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(onClick = onOpenCatchUpWeek),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(linkSemantic.accentOrange.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_calendar),
                                contentDescription = null,
                                tint = linkSemantic.accentOrange,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Catch-up Week", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (uiState.unloggedRecentDaysCount > 0) {
                                    "${uiState.unloggedRecentDaysCount} unlogged day(s) in the past week"
                                } else {
                                    "All 7 recent days checked in"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_right),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 4. Local Milestone Badges (2-column grid)
            item(key = "badges_header") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Local Milestone Badges", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "$unlockedCount / ${summary.badges.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            val badgeRows = summary.badges.chunked(2)
            badgeRows.forEachIndexed { rowIdx, pair ->
                item(key = "badge_row_$rowIdx") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        pair.forEach { badge ->
                            BadgeCard(badge = badge, modifier = Modifier.weight(1f))
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreMiniMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun BadgeCard(
    badge: PowerBadge,
    modifier: Modifier = Modifier,
) {
    val semantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
    val accent = when (badge.id) {
        PowerBadgeId.FIRST_ENTRY -> semantic.success
        PowerBadgeId.STREAK_7 -> semantic.accentOrange
        PowerBadgeId.STREAK_30 -> semantic.expense
        PowerBadgeId.ENTRIES_50 -> semantic.transfer
        PowerBadgeId.ENTRIES_100 -> semantic.accentPurple
        PowerBadgeId.FIRST_BUDGET -> MaterialTheme.colorScheme.primary
        PowerBadgeId.FIRST_GOAL -> semantic.warning
        PowerBadgeId.FIRST_RECEIPT -> semantic.accentPink
    }
    val iconRes = when (badge.id) {
        PowerBadgeId.FIRST_ENTRY, PowerBadgeId.ENTRIES_50, PowerBadgeId.ENTRIES_100 -> R.drawable.ic_list
        PowerBadgeId.STREAK_7, PowerBadgeId.STREAK_30 -> R.drawable.ic_streak
        PowerBadgeId.FIRST_BUDGET -> R.drawable.ic_plan
        PowerBadgeId.FIRST_GOAL -> R.drawable.ic_goal
        PowerBadgeId.FIRST_RECEIPT -> R.drawable.ic_receipt
    }

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (badge.isUnlocked) accent.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surface,
        ),
        border = if (badge.isUnlocked) BorderStroke(1.dp, accent.copy(alpha = 0.5f)) else null,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(
                            if (badge.isUnlocked) accent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = if (badge.isUnlocked) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = if (badge.isUnlocked) "Unlocked" else badge.progressText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (badge.isUnlocked) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = badge.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = badge.description,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
