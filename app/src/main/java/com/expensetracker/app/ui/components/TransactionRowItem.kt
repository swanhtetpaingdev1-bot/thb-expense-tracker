package com.expensetracker.app.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.finance.PeriodWindowCalculator
import com.expensetracker.app.domain.fx.FxConverter
import com.expensetracker.app.ui.theme.CategoryVisuals
import com.expensetracker.app.ui.theme.ExpenseTrackerTheme

private fun resolveTransactionDisplayTitle(
    detail: TransactionWithDetails,
    categoriesById: Map<Long, CategoryEntity>,
    accountsById: Map<Long, AccountEntity>,
): Pair<String, String> {
    val tx = detail.transaction
    val cat = when {
        tx.type == TransactionType.REFUND -> categoriesById[tx.refundForCategoryId ?: tx.categoryId]
        else -> categoriesById[tx.categoryId]
    }
    val subCat = categoriesById[tx.subCategoryId]
    val account = accountsById[tx.accountId]
    val toAccount = tx.toAccountId?.let { accountsById[it] }

    val categoryDisplay = when {
        tx.type == TransactionType.TRANSFER -> {
            val fromName = account?.name ?: "Account"
            val toName = toAccount?.name ?: "Account"
            "$fromName → $toName"
        }
        tx.isSplit -> "Split (${detail.splits.size})"
        tx.type == TransactionType.REFUND -> "Refund · ${cat?.name ?: "Expense"}"
        subCat != null && cat != null -> "${cat.name} › ${subCat.name}"
        cat != null -> cat.name
        else -> tx.type.label
    }

    val title = when {
        tx.type == TransactionType.TRANSFER -> tx.note?.takeIf { it.isNotBlank() } ?: categoryDisplay
        else -> tx.payeeName?.takeIf { it.isNotBlank() }
            ?: tx.note?.takeIf { it.isNotBlank() }
            ?: categoryDisplay
    }
    return title to categoryDisplay
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TransactionRowCard(
    detail: TransactionWithDetails,
    categoriesById: Map<Long, CategoryEntity>,
    accountsById: Map<Long, AccountEntity>,
    formatConfig: MoneyFormatConfig,
    showTransactionTime: Boolean,
    secondaryCurrencyCode: String? = null,
    secondaryCurrencyRate: Double? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val tx = detail.transaction
    val cat = when {
        tx.type == TransactionType.REFUND -> categoriesById[tx.refundForCategoryId ?: tx.categoryId]
        else -> categoriesById[tx.categoryId]
    }
    val account = accountsById[tx.accountId]

    val iconRes = when {
        tx.type == TransactionType.TRANSFER -> R.drawable.ic_transfer
        tx.isSplit -> R.drawable.ic_split
        tx.type == TransactionType.REFUND -> R.drawable.ic_refund
        cat != null -> CategoryVisuals.iconResFor(cat.iconName)
        else -> R.drawable.ic_other
    }
    val semantic = ExpenseTrackerTheme.semanticColors
    val accent = when {
        tx.type == TransactionType.TRANSFER -> semantic.transfer
        tx.type == TransactionType.INCOME -> semantic.income
        tx.type == TransactionType.REFUND -> semantic.refund
        cat != null -> CategoryVisuals.parseColorHex(cat.colorHex)
        else -> MaterialTheme.colorScheme.primary
    }

    val (title, categoryDisplay) = resolveTransactionDisplayTitle(detail, categoriesById, accountsById)

    val timestampText = PeriodWindowCalculator.formatTransactionTimestamp(
        timestampMillis = tx.timestampMillis,
        hasTime = tx.hasTime,
        showTimePreference = showTransactionTime,
    )

    val amountPrefix = when (tx.type) {
        TransactionType.INCOME, TransactionType.REFUND -> "+"
        TransactionType.EXPENSE -> "-"
        TransactionType.TRANSFER -> "⇄ "
    }
    val amountColor = when (tx.type) {
        TransactionType.TRANSFER -> semantic.transfer
        TransactionType.INCOME -> semantic.income
        TransactionType.REFUND -> semantic.refund
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    (onLongClick ?: onClick)()
                },
            ),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = categoryDisplay,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(categoryDisplay, account?.name, timestampText).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (detail.tags.isNotEmpty()) {
                    Text(
                        text = detail.tags.joinToString("  ") { "#${it.name}" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "$amountPrefix${MoneyFormatter.format(tx.amountMinor, formatConfig)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = amountColor,
                    maxLines = 1,
                )
                val origCode = tx.originalCurrencyCode
                val origMinor = tx.originalAmountMinor
                if (!origCode.isNullOrBlank() && origMinor != null) {
                    val origConfig = formatConfig.copy(currencySymbol = FxConverter.currencySymbolFor(origCode))
                    Text(
                        text = MoneyFormatter.format(origMinor, origConfig),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                } else if (!secondaryCurrencyCode.isNullOrBlank() && secondaryCurrencyRate != null && secondaryCurrencyRate > 0.0) {
                    Text(
                        text = FxConverter.formatSecondaryEquivalent(
                            primaryAmountMinor = tx.amountMinor,
                            secondaryCurrencyCode = secondaryCurrencyCode,
                            storedBaseToQuoteRate = secondaryCurrencyRate,
                            decimalMode = formatConfig.decimalMode,
                            hideBalances = formatConfig.hideBalances,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (tx.type == TransactionType.REFUND) {
                    Text(
                        text = "Refund",
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.refund,
                    )
                }
            }
        }
    }
}

/**
 * Shared tap / long-press transaction action sheet + delete confirmation dialog.
 * Replaces swipe-to-delete so scrolling never triggers accidental deletes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionActionSheetHost(
    actionTarget: TransactionWithDetails?,
    categoriesById: Map<Long, CategoryEntity>,
    accountsById: Map<Long, AccountEntity>,
    formatConfig: MoneyFormatConfig,
    showTransactionTime: Boolean,
    onDismissActionSheet: () -> Unit,
    onEdit: (TransactionWithDetails) -> Unit,
    onConfirmDelete: (TransactionWithDetails) -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<TransactionWithDetails?>(null) }

    if (actionTarget != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val (title, categoryDisplay) = resolveTransactionDisplayTitle(actionTarget, categoriesById, accountsById)
        val accountName = accountsById[actionTarget.transaction.accountId]?.name
        val timestampText = PeriodWindowCalculator.formatTransactionTimestamp(
            timestampMillis = actionTarget.transaction.timestampMillis,
            hasTime = actionTarget.transaction.hasTime,
            showTimePreference = showTransactionTime,
        )
        val amountFormatted = MoneyFormatter.format(actionTarget.transaction.amountMinor, formatConfig)

        ModalBottomSheet(
            onDismissRequest = onDismissActionSheet,
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = listOfNotNull(categoryDisplay, accountName, timestampText).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = amountFormatted,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            val chosen = actionTarget
                            onDismissActionSheet()
                            onEdit(chosen)
                        }
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_edit),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = "Modify / Edit",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            pendingDelete = actionTarget
                            onDismissActionSheet()
                        }
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = "Delete",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }

    val deleteTarget = pendingDelete
    if (deleteTarget != null) {
        val (title, _) = resolveTransactionDisplayTitle(deleteTarget, categoriesById, accountsById)
        val amountFormatted = MoneyFormatter.format(deleteTarget.transaction.amountMinor, formatConfig, forceVisible = true)
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete this entry?") },
            text = {
                Text("Remove \"$title\" ($amountFormatted)? You can still undo immediately from the snackbar.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    onClick = {
                        pendingDelete = null
                        onConfirmDelete(deleteTarget)
                    },
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}
