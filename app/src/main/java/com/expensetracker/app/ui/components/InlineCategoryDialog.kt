package com.expensetracker.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.ui.theme.CategoryVisuals

@Composable
fun InlineCategoryDialog(
    title: String,
    categoryType: CategoryType,
    parentCategoryName: String? = null,
    editingCategory: CategoryEntity? = null,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onSave: (name: String, iconName: String, colorHex: String) -> Unit,
) {
    val isProtected = editingCategory != null && SeedDefaults.isProtectedFallback(editingCategory)
    var nameText by remember(editingCategory) { mutableStateOf(editingCategory?.name ?: "") }
    var selectedIcon by remember(editingCategory, categoryType) {
        mutableStateOf(
            editingCategory?.iconName
                ?: if (categoryType == CategoryType.INCOME) "salary" else "coffee",
        )
    }
    var selectedColor by remember(editingCategory) {
        mutableStateOf(editingCategory?.colorHex ?: CategoryVisuals.presetColors[4])
    }
    var localError by remember(editingCategory) { mutableStateOf<String?>(null) }
    val activeError = errorMessage ?: localError

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge)
                if (parentCategoryName != null) {
                    Text(
                        text = "Under $parentCategoryName",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = {
                        nameText = it
                        localError = null
                    },
                    enabled = !isProtected,
                    label = { Text("Name") },
                    singleLine = true,
                    isError = activeError != null,
                    supportingText = if (activeError != null) {
                        { Text(activeError) }
                    } else if (isProtected) {
                        { Text("Default fallback category name is fixed") }
                    } else {
                        null
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "Icon",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                val accent = CategoryVisuals.parseColorHex(selectedColor)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CategoryVisuals.iconOptions.chunked(5).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            row.forEach { option ->
                                val selected = option.key == selectedIcon
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) {
                                                accent.copy(alpha = 0.18f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                            },
                                        )
                                        .border(
                                            width = if (selected) 2.dp else 0.dp,
                                            color = if (selected) accent else Color.Transparent,
                                            shape = RoundedCornerShape(10.dp),
                                        )
                                        .clickable { selectedIcon = option.key },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(option.iconRes),
                                        contentDescription = option.label,
                                        tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "Color",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CategoryVisuals.presetColors.chunked(6).forEach { colorRow ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            colorRow.forEach { hex ->
                                val swatch = CategoryVisuals.parseColorHex(hex)
                                val selected = hex.equals(selectedColor, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .border(
                                            width = if (selected) 2.dp else 0.dp,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                            shape = CircleShape,
                                        )
                                        .clickable { selectedColor = hex },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors.onAccent,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = nameText.trim()
                    if (trimmed.isEmpty()) {
                        localError = "Enter a category name"
                    } else {
                        onSave(trimmed, selectedIcon, selectedColor)
                    }
                },
            ) { Text("Save") }
        },
    )
}
