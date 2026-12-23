package com.expensetracker.app.ui.settings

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.CategoryDefaults
import com.expensetracker.app.data.CategoryEntity
import com.expensetracker.app.ui.categories.CategoryFormDialog
import com.expensetracker.app.ui.theme.CategoryVisuals
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageCategoriesScreen(
    categories: List<CategoryEntity>,
    onBack: () -> Unit,
    onCreateCategory: (String, String, String, (Result<CategoryEntity>) -> Unit) -> Unit,
    onUpdateCategory: (Long, String, String, String, (Result<CategoryEntity>) -> Unit) -> Unit,
    onMoveCategory: (Long, Boolean, (Result<Unit>) -> Unit) -> Unit,
    onToggleWidgetPin: (Long, (Result<Boolean>) -> Unit) -> Unit,
    onDeleteCategory: (Long, (Result<Unit>) -> Unit) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showFormDialog by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<CategoryEntity?>(null) }

    val pinnedCategories = categories.filter { it.isPinnedToWidget }.take(CategoryDefaults.MAX_WIDGET_CATEGORIES)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Manage Categories", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingCategory = null
                    formError = null
                    showFormDialog = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Add category",
                )
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "widget_preview") {
                WidgetSlotsCard(pinnedCategories = pinnedCategories)
            }

            itemsIndexed(
                items = categories,
                key = { _, category -> category.id },
            ) { index, category ->
                CategoryRowCard(
                    category = category,
                    canMoveUp = index > 0,
                    canMoveDown = index < categories.lastIndex,
                    canDelete = !CategoryDefaults.isProtectedOther(category),
                    onTogglePin = {
                        onToggleWidgetPin(category.id) { result ->
                            result.onFailure { error ->
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        error.localizedMessage ?: "Unable to update widget pin",
                                    )
                                }
                            }
                        }
                    },
                    onMoveUp = { onMoveCategory(category.id, true) {} },
                    onMoveDown = { onMoveCategory(category.id, false) {} },
                    onEdit = {
                        editingCategory = category
                        formError = null
                        showFormDialog = true
                    },
                    onDelete = { pendingDelete = category },
                )
            }
        }
    }

    if (showFormDialog) {
        val current = editingCategory
        CategoryFormDialog(
            editingCategory = current,
            errorMessage = formError,
            onDismiss = {
                showFormDialog = false
                editingCategory = null
                formError = null
            },
            onSave = { name, iconKey, colorHex ->
                if (current == null) {
                    onCreateCategory(name, iconKey, colorHex) { result ->
                        result.fold(
                            onSuccess = {
                                showFormDialog = false
                                editingCategory = null
                                formError = null
                            },
                            onFailure = { error ->
                                formError = error.localizedMessage ?: "Could not create category"
                            },
                        )
                    }
                } else {
                    onUpdateCategory(current.id, name, iconKey, colorHex) { result ->
                        result.fold(
                            onSuccess = {
                                showFormDialog = false
                                editingCategory = null
                                formError = null
                            },
                            onFailure = { error ->
                                formError = error.localizedMessage ?: "Could not update category"
                            },
                        )
                    }
                }
            },
        )
    }

    val deleteTarget = pendingDelete
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete \"${deleteTarget.name}\"?") },
            text = {
                Text(
                    "Any expenses using \"${deleteTarget.name}\" will be reassigned to \"Other\" so nothing is lost.",
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    onClick = {
                        val targetId = deleteTarget.id
                        val targetName = deleteTarget.name
                        pendingDelete = null
                        onDeleteCategory(targetId) { result ->
                            scope.launch {
                                val message = result.fold(
                                    onSuccess = { "Deleted \"$targetName\" (expenses moved to Other)" },
                                    onFailure = { error -> error.localizedMessage ?: "Delete failed" },
                                )
                                snackbarHostState.showSnackbar(message)
                            }
                        }
                    },
                ) {
                    Text("Delete")
                }
            },
        )
    }
}

@Composable
private fun WidgetSlotsCard(pinnedCategories: List<CategoryEntity>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Text(
                text = "Home-Screen Widget Slots (${pinnedCategories.size} / ${CategoryDefaults.MAX_WIDGET_CATEGORIES})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Tap the pin icon on up to 4 categories below. Widget buttons follow your category order.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                pinnedCategories.forEach { category ->
                    val accent = CategoryVisuals.parseColorHex(category.colorHex)
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = accent.copy(alpha = 0.14f),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                painter = painterResource(CategoryVisuals.iconResFor(category.iconKey)),
                                contentDescription = category.name,
                                tint = accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = category.widgetButtonLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryRowCard(
    category: CategoryEntity,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canDelete: Boolean,
    onTogglePin: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val accent = CategoryVisuals.parseColorHex(category.colorHex)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(CategoryVisuals.iconResFor(category.iconKey)),
                    contentDescription = category.name,
                    tint = accent,
                    modifier = Modifier.size(19.dp),
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = category.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (category.isPinnedToWidget) {
                    Text(
                        text = "On widget",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            IconButton(
                onClick = onTogglePin,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_pin),
                    contentDescription = if (category.isPinnedToWidget) "Unpin from widget" else "Pin to widget",
                    tint = if (category.isPinnedToWidget) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    },
                    modifier = Modifier.size(18.dp),
                )
            }

            IconButton(
                onClick = onMoveUp,
                enabled = canMoveUp,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_up),
                    contentDescription = "Move up",
                    modifier = Modifier.size(18.dp),
                )
            }

            IconButton(
                onClick = onMoveDown,
                enabled = canMoveDown,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_down),
                    contentDescription = "Move down",
                    modifier = Modifier.size(18.dp),
                )
            }

            IconButton(
                onClick = onEdit,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_edit),
                    contentDescription = "Edit category",
                    modifier = Modifier.size(18.dp),
                )
            }

            if (canDelete) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete category",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
