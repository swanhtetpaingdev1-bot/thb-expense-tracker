package com.expensetracker.app.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.expensetracker.app.ui.CategoryBreakdownItem
import com.expensetracker.app.ui.theme.categoryColor
import com.expensetracker.app.util.CurrencyFormatter
import kotlin.math.roundToInt

@Composable
fun CategoryBreakdownBar(
    items: List<CategoryBreakdownItem>,
    monthTotalSatang: Long,
    modifier: Modifier = Modifier,
) {
    val isDark = isSystemInDarkTheme()
    val nonZeroItems = items.filter { it.totalSatang > 0L }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (monthTotalSatang > 0L && nonZeroItems.isNotEmpty()) {
                nonZeroItems.forEach { item ->
                    Box(
                        modifier = Modifier
                            .weight(item.share.coerceAtLeast(0.01f))
                            .fillMaxHeight()
                            .background(categoryColor(item.category, isDark)),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        val rows = items.chunked(2)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    pair.forEach { item ->
                        CategoryLegendCell(
                            item = item,
                            isDark = isDark,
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

@Composable
private fun CategoryLegendCell(
    item: CategoryBreakdownItem,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val percent = (item.share * 100f).roundToInt()
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(categoryColor(item.category, isDark)),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${item.category.displayName} · $percent%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = CurrencyFormatter.formatThb(item.totalSatang),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}
