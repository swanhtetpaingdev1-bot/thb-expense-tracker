package com.expensetracker.app.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.data.repository.CategoryRepository
import com.expensetracker.app.ui.components.InlineCategoryDialog
import com.expensetracker.app.ui.theme.CategoryVisuals
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageCategoriesScreen(
    categories: List<CategoryEntity>,
    onBack: () -> Unit,
    onCreateCategory: (String, CategoryType, Long?, String, String, (Result<CategoryEntity>) -> Unit) -> Unit,
    onUpdateCategory: (Long, String, String, String, (Result<CategoryEntity>) -> Unit) -> Unit,
    onMoveCategory: (Long, Boolean) -> Unit,
    onToggleWidgetPin: (Long, (Result<Boolean>) -> Unit) -> Unit,
    onDeleteCategory: (Long, (Result<Unit>) -> Unit) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var selectedType by remember { mutableStateOf(CategoryType.EXPENSE) }
    var showFormDialog by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var targetParentId by remember { mutableStateOf<Long?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<CategoryEntity?>(null) }

    val groups = remember(categories, selectedType) {
        CategoryRepository.groupByParent(categories, selectedType)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Manage Categories") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingCategory = null
                    targetParentId = null
                    formError = null
                    showFormDialog = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Default.Add, contentDescription = "Add category") }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "type_tabs") {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    CategoryType.entries.forEachIndexed { idx, type ->
                        SegmentedButton(
                            selected = selectedType == type,
                            onClick = { selectedType = type },
                            shape = SegmentedButtonDefaults.itemShape(idx, CategoryType.entries.size),
                        ) { Text(type.label) }
                    }
                }
            }

            itemsIndexed(items = groups, key = { _, g -> g.parent.id }) { idx, group ->
                val parent = group.parent
                val accent = CategoryVisuals.parseColorHex(parent.colorHex)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(36.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(painterResource(CategoryVisuals.iconResFor(parent.iconName)), contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(parent.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                if (parent.isPinnedToWidget) {
                                    Text("Pinned to widget", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            if (selectedType == CategoryType.EXPENSE) {
                                IconButton(
                                    onClick = {
                                        onToggleWidgetPin(parent.id) { res ->
                                            res.onFailure { err ->
                                                scope.launch { snackbarHostState.showSnackbar(err.localizedMessage ?: "Pin failed") }
                                            }
                                        }
                                    },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_pin),
                                        contentDescription = "Pin to widget",
                                        tint = if (parent.isPinnedToWidget) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            IconButton(onClick = { onMoveCategory(parent.id, true) }, enabled = idx > 0, modifier = Modifier.size(34.dp)) {
                                Icon(painterResource(R.drawable.ic_arrow_up), contentDescription = "Up", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onMoveCategory(parent.id, false) }, enabled = idx < groups.lastIndex, modifier = Modifier.size(34.dp)) {
                                Icon(painterResource(R.drawable.ic_arrow_down), contentDescription = "Down", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = {
                                    editingCategory = parent
                                    targetParentId = null
                                    formError = null
                                    showFormDialog = true
                                },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(painterResource(R.drawable.ic_edit), contentDescription = "Edit", modifier = Modifier.size(18.dp))
                            }
                            if (!SeedDefaults.isProtectedFallback(parent)) {
                                IconButton(onClick = { pendingDelete = parent }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        // Sub-categories
                        group.subCategories.forEach { sub ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 36.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("↳ ${sub.name}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                IconButton(
                                    onClick = {
                                        editingCategory = sub
                                        targetParentId = parent.id
                                        formError = null
                                        showFormDialog = true
                                    },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(painterResource(R.drawable.ic_edit), contentDescription = "Edit sub-category", modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { pendingDelete = sub }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete sub-category", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                }
                            }
                        }

                        TextButton(
                            onClick = {
                                editingCategory = null
                                targetParentId = parent.id
                                formError = null
                                showFormDialog = true
                            },
                            modifier = Modifier.padding(start = 28.dp),
                        ) { Text("+ Add Sub-category") }
                    }
                }
            }
        }
    }

    if (showFormDialog) {
        val current = editingCategory
        InlineCategoryDialog(
            title = when {
                current != null -> "Edit ${current.name}"
                targetParentId != null -> "New Sub-category"
                else -> "New ${selectedType.label} Category"
            },
            categoryType = current?.type ?: selectedType,
            parentCategoryName = targetParentId?.let { id -> categories.firstOrNull { it.id == id }?.name },
            editingCategory = current,
            errorMessage = formError,
            onDismiss = {
                showFormDialog = false
                editingCategory = null
                targetParentId = null
                formError = null
            },
            onSave = { name, icon, color ->
                if (current == null) {
                    onCreateCategory(name, selectedType, targetParentId, icon, color) { res ->
                        res.fold(
                            onSuccess = {
                                showFormDialog = false
                                formError = null
                            },
                            onFailure = { formError = it.localizedMessage ?: "Failed" },
                        )
                    }
                } else {
                    onUpdateCategory(current.id, name, icon, color) { res ->
                        res.fold(
                            onSuccess = {
                                showFormDialog = false
                                editingCategory = null
                                formError = null
                            },
                            onFailure = { formError = it.localizedMessage ?: "Failed" },
                        )
                    }
                }
            },
        )
    }

    val del = pendingDelete
    if (del != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete \"${del.name}\"?") },
            text = {
                Text(
                    if (del.parentCategoryId == null) {
                        "Transactions in \"${del.name}\" will be reassigned to the default fallback category so no history is lost."
                    } else {
                        "Transactions using this sub-category will keep their main category."
                    },
                )
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        val id = del.id
                        pendingDelete = null
                        onDeleteCategory(id) { res ->
                            res.onFailure { err ->
                                scope.launch { snackbarHostState.showSnackbar(err.localizedMessage ?: "Delete failed") }
                            }
                        }
                    },
                ) { Text("Delete") }
            },
        )
    }
}
