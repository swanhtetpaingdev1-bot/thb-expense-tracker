package com.expensetracker.app.ui.categories

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import com.expensetracker.app.data.CategoryDefaults
import com.expensetracker.app.data.CategoryEntity
import com.expensetracker.app.ui.theme.CategoryVisuals

@Composable
fun CategoryFormDialog(
    editingCategory: CategoryEntity?,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (name: String, iconKey: String, colorHex: String) -> Unit,
) {
    val isProtectedOther = editingCategory != null && CategoryDefaults.isProtectedOther(editingCategory)
    var nameText by remember(editingCategory) { mutableStateOf(editingCategory?.name ?: "") }
    var selectedIconKey by remember(editingCategory) {
        mutableStateOf(editingCategory?.iconKey ?: CategoryVisuals.iconOptions[4].key)
    }
    var selectedColorHex by remember(editingCategory) {
        mutableStateOf(editingCategory?.colorHex ?: CategoryVisuals.presetColors[4])
    }
    var localError by remember(editingCategory) { mutableStateOf<String?>(null) }
    val activeError = errorMessage ?: localError

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (editingCategory == null) "New Category" else "Edit Category",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = {
                        nameText = it
                        localError = null
                    },
                    enabled = !isProtectedOther,
                    label = { Text("Name") },
                    placeholder = { Text("e.g. Coffee, Bills, Pets") },
                    singleLine = true,
                    isError = activeError != null,
                    supportingText = if (activeError != null) {
                        { Text(activeError) }
                    } else if (isProtectedOther) {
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

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val accent = CategoryVisuals.parseColorHex(selectedColorHex)
                    CategoryVisuals.iconOptions.chunked(4).forEach { rowOptions ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowOptions.forEach { option ->
                                val isSelected = option.key == selectedIconKey
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (isSelected) {
                                                accent.copy(alpha = 0.18f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                            },
                                        )
                                        .border(
                                            width = if (isSelected) 2.dp else 0.dp,
                                            color = if (isSelected) accent else Color.Transparent,
                                            shape = RoundedCornerShape(12.dp),
                                        )
                                        .clickable { selectedIconKey = option.key },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(option.iconRes),
                                        contentDescription = option.label,
                                        tint = if (isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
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
                                val swatchColor = CategoryVisuals.parseColorHex(hex)
                                val isSelected = hex.equals(selectedColorHex, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(swatchColor)
                                        .border(
                                            width = if (isSelected) 2.dp else 0.dp,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                Color.Transparent
                                            },
                                            shape = CircleShape,
                                        )
                                        .clickable { selectedColorHex = hex },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected color",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = nameText.trim()
                    if (trimmed.isEmpty()) {
                        localError = "Enter a category name"
                    } else {
                        onSave(trimmed, selectedIconKey, selectedColorHex)
                    }
                },
            ) {
                Text("Save")
            }
        },
    )
}
