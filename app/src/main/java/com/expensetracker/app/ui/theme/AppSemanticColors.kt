package com.expensetracker.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class AppSemanticColors(
    val income: Color,
    val incomeContainer: Color,
    val onIncomeContainer: Color,
    val expense: Color,
    val expenseContainer: Color,
    val onExpenseContainer: Color,
    val transfer: Color,
    val transferContainer: Color,
    val onTransferContainer: Color,
    val refund: Color,
    val refundContainer: Color,
    val onRefundContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val accentOrange: Color,
    val accentCyan: Color,
    val accentPurple: Color,
    val accentPink: Color,
    val subtleDivider: Color,
    val cardBorder: Color,
    val onAccent: Color,
)

val LightAppSemanticColors = AppSemanticColors(
    income = Color(0xFF15803D),
    incomeContainer = Color(0xFFDCFCE7),
    onIncomeContainer = Color(0xFF14532D),
    expense = Color(0xFFDC2626),
    expenseContainer = Color(0xFFFEE2E2),
    onExpenseContainer = Color(0xFF991B1B),
    transfer = Color(0xFF0284C7),
    transferContainer = Color(0xFFE0F2FE),
    onTransferContainer = Color(0xFF0C4A6E),
    refund = Color(0xFF0891B2),
    refundContainer = Color(0xFFCFFAFE),
    onRefundContainer = Color(0xFF155E75),
    warning = Color(0xFFB45309),
    warningContainer = Color(0xFFFEF3C7),
    onWarningContainer = Color(0xFF78350F),
    success = Color(0xFF16A34A),
    successContainer = Color(0xFFDCFCE7),
    onSuccessContainer = Color(0xFF14532D),
    accentOrange = Color(0xFFEA580C),
    accentCyan = Color(0xFF0891B2),
    accentPurple = Color(0xFF7C3AED),
    accentPink = Color(0xFFDB2777),
    subtleDivider = Color(0xFFE2E8F0),
    cardBorder = Color(0xFFCBD5E1),
    onAccent = Color(0xFFFFFFFF),
)

val DarkAppSemanticColors = AppSemanticColors(
    income = Color(0xFF4ADE80),
    incomeContainer = Color(0xFF14532D),
    onIncomeContainer = Color(0xFFDCFCE7),
    expense = Color(0xFFF87171),
    expenseContainer = Color(0xFF7F1D1D),
    onExpenseContainer = Color(0xFFFEE2E2),
    transfer = Color(0xFF38BDF8),
    transferContainer = Color(0xFF0C4A6E),
    onTransferContainer = Color(0xFFE0F2FE),
    refund = Color(0xFF22D3EE),
    refundContainer = Color(0xFF164E63),
    onRefundContainer = Color(0xFFCFFAFE),
    warning = Color(0xFFFBBF24),
    warningContainer = Color(0xFF451A03),
    onWarningContainer = Color(0xFFFEF3C7),
    success = Color(0xFF4ADE80),
    successContainer = Color(0xFF14532D),
    onSuccessContainer = Color(0xFFDCFCE7),
    accentOrange = Color(0xFFFB923C),
    accentCyan = Color(0xFF22D3EE),
    accentPurple = Color(0xFFA78BFA),
    accentPink = Color(0xFFF472B6),
    subtleDivider = Color(0xFF1E293B),
    cardBorder = Color(0xFF334155),
    onAccent = Color(0xFFFFFFFF),
)

val AmoledAppSemanticColors = DarkAppSemanticColors.copy(
    subtleDivider = Color(0xFF1A1F29),
    cardBorder = Color(0xFF262C3A),
    warningContainer = Color(0xFF361904),
    incomeContainer = Color(0xFF0F3D22),
    expenseContainer = Color(0xFF5C1515),
    transferContainer = Color(0xFF0B3552),
    refundContainer = Color(0xFF0F3A4A),
    successContainer = Color(0xFF0F3D22),
)

val LocalAppSemanticColors = staticCompositionLocalOf { DarkAppSemanticColors }
