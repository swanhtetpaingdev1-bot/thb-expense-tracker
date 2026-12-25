package com.expensetracker.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.finance.PeriodWindowCalculator
import com.expensetracker.app.domain.fx.FxConverter
import com.expensetracker.app.ui.theme.CategoryVisuals

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeableTransactionRow(
    detail: TransactionWithDetails,
    categoriesById: Map<Long, CategoryEntity>,
    accountsById: Map<Long, AccountEntity>,
    formatConfig: MoneyFormatConfig,
    showTransactionTime: Boolean,
    secondaryCurrencyCode: String? = null,
    secondaryCurrencyRate: Double? = null,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                true
            } else {
                false
            }
        },
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        },
    ) {
        TransactionRowCard(
            detail = detail,
            categoriesById = categoriesById,
            accountsById = accountsById,
            formatConfig = formatConfig,
            showTransactionTime = showTransactionTime,
            secondaryCurrencyCode = secondaryCurrencyCode,
            secondaryCurrencyRate = secondaryCurrencyRate,
            onClick = onClick,
        )
    }
}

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
) {
    val tx = detail.transaction
    val cat = when {
        tx.type == TransactionType.REFUND -> categoriesById[tx.refundForCategoryId ?: tx.categoryId]
        else -> categoriesById[tx.categoryId]
    }
    val subCat = categoriesById[tx.subCategoryId]
    val account = accountsById[tx.accountId]

    val toAccount = tx.toAccountId?.let { accountsById[it] }

    val iconRes = when {
        tx.type == TransactionType.TRANSFER -> R.drawable.ic_transfer
        tx.isSplit -> R.drawable.ic_split
        tx.type == TransactionType.REFUND -> R.drawable.ic_refund
        cat != null -> CategoryVisuals.iconResFor(cat.iconName)
        else -> R.drawable.ic_other
    }
    val semantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
    val accent = when {
        tx.type == TransactionType.TRANSFER -> semantic.transfer
        tx.type == TransactionType.INCOME -> semantic.income
        tx.type == TransactionType.REFUND -> semantic.refund
        cat != null -> CategoryVisuals.parseColorHex(cat.colorHex)
        else -> MaterialTheme.colorScheme.primary
    }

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
            .clickable(onClick = onClick),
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
