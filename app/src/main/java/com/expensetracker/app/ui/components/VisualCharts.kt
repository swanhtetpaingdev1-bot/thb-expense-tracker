package com.expensetracker.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.expensetracker.app.domain.finance.CategoryBreakdownRow
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.ui.theme.CategoryVisuals

@Composable
fun CategoryDonutChart(
    rows: List<CategoryBreakdownRow>,
    totalNetExpenseMinor: Long,
    formatConfig: MoneyFormatConfig,
    modifier: Modifier = Modifier,
    centerLabel: String = "Net Spend",
    centerValueColor: Color = MaterialTheme.colorScheme.onSurface,
    sliceColorForRow: (index: Int, row: CategoryBreakdownRow) -> Color = { _, row ->
        CategoryVisuals.parseColorHex(row.colorHex)
    },
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val sliceColors = rows.mapIndexed { idx, row -> sliceColorForRow(idx, row) }
    Box(
        modifier = modifier.size(176.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(160.dp)) {
            val strokeWidth = 22.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            val topLeft = Offset(inset, inset)

            if (rows.isEmpty() || totalNetExpenseMinor <= 0L) {
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
                )
            } else {
                var startAngle = -90f
                rows.forEachIndexed { idx, row ->
                    val sweep = (row.share * 360f).coerceAtLeast(2f)
                    drawArc(
                        color = sliceColors[idx],
                        startAngle = startAngle,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
                    )
                    startAngle += sweep
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = MoneyFormatter.format(totalNetExpenseMinor, formatConfig),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = centerValueColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun CategoryStackedBar(
    rows: List<CategoryBreakdownRow>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        rows.forEach { row ->
            if (row.netAmountMinor > 0L) {
                Box(
                    modifier = Modifier
                        .weight(row.share.coerceAtLeast(0.01f))
                        .fillMaxHeight()
                        .background(CategoryVisuals.parseColorHex(row.colorHex)),
                )
            }
        }
    }
}

@Composable
fun CashFlowBars(
    incomeMinor: Long,
    netExpenseMinor: Long,
    formatConfig: MoneyFormatConfig,
    modifier: Modifier = Modifier,
) {
    val maxVal = maxOf(incomeMinor, netExpenseMinor, 1L).toFloat()
    val incomeFraction = (incomeMinor.toFloat() / maxVal).coerceIn(0f, 1f)
    val expenseFraction = (netExpenseMinor.toFloat() / maxVal).coerceIn(0f, 1f)

    val semantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FlowBarRow(
            label = "Income",
            amountText = MoneyFormatter.format(incomeMinor, formatConfig),
            fraction = incomeFraction,
            color = semantic.income,
        )
        FlowBarRow(
            label = "Expenses",
            amountText = MoneyFormatter.format(netExpenseMinor, formatConfig),
            fraction = expenseFraction,
            color = semantic.expense,
        )
    }
}

@Composable
private fun FlowBarRow(
    label: String,
    amountText: String,
    fraction: Float,
    color: Color,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                amountText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction.coerceAtLeast(0.02f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(5.dp))
                        .background(color),
                )
            }
        }
    }
}
