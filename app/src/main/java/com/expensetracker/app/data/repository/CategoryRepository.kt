package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.dao.CategoryDao
import com.expensetracker.app.data.local.dao.TransactionDao
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.ui.theme.CategoryVisuals
import kotlinx.coroutines.flow.Flow

data class CategoryGroup(
    val parent: CategoryEntity,
    val subCategories: List<CategoryEntity>,
)

class CategoryRepository(
    private val categoryDao: CategoryDao,
    private val transactionDao: TransactionDao,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { block -> block() },
    private val onWidgetRefresh: suspend () -> Unit = {},
) {
    fun observeCategories(): Flow<List<CategoryEntity>> = categoryDao.observeAllCategories()

    suspend fun ensureSeeded() {
        if (categoryDao.count() == 0) {
            categoryDao.insertAllIgnore(SeedDefaults.defaultParentCategories())
            categoryDao.insertAllIgnore(SeedDefaults.defaultSubCategories())
        }
    }

    suspend fun getAllCategoriesSync(): List<CategoryEntity> {
        ensureSeeded()
        return categoryDao.getAllCategoriesSync()
    }

    suspend fun getWidgetCategoriesSync(): List<CategoryEntity> {
        ensureSeeded()
        return categoryDao.getWidgetCategoriesSync()
            .ifEmpty {
                categoryDao.getActiveParentsByType(CategoryType.EXPENSE)
                    .take(SeedDefaults.MAX_WIDGET_CATEGORIES)
            }
    }

    suspend fun createCategory(
        name: String,
        type: CategoryType,
        parentCategoryId: Long?,
        iconName: String,
        colorHex: String,
    ): Result<CategoryEntity> {
        val result = runCatching {
            ensureSeeded()
            val trimmed = name.trim()
            require(trimmed.isNotEmpty()) { "Category name cannot be empty" }
            val all = categoryDao.getAllCategoriesSync()
            if (parentCategoryId != null) {
                val parent = all.firstOrNull { it.id == parentCategoryId }
                    ?: error("Parent category not found")
                require(parent.parentCategoryId == null) { "Only one sub-category level is supported" }
            }
            require(
                all.none {
                    it.type == type &&
                        it.parentCategoryId == parentCategoryId &&
                        !it.isArchived &&
                        it.name.equals(trimmed, ignoreCase = true)
                },
            ) { "Category \"$trimmed\" already exists" }

            val siblings = all.filter { it.type == type && it.parentCategoryId == parentCategoryId }
            val nextSort = (siblings.maxOfOrNull { it.sortOrder } ?: -1) + 1
            val pinnedCount = all.count {
                it.type == CategoryType.EXPENSE && it.parentCategoryId == null && !it.isArchived && it.isPinnedToWidget
            }
            val autoPin = type == CategoryType.EXPENSE &&
                parentCategoryId == null &&
                pinnedCount < SeedDefaults.MAX_WIDGET_CATEGORIES

            val entity = CategoryEntity(
                name = trimmed,
                type = type,
                parentCategoryId = parentCategoryId,
                iconName = iconName,
                colorHex = CategoryVisuals.normalizeColorHex(colorHex),
                sortOrder = nextSort,
                isArchived = false,
                isPinnedToWidget = autoPin,
            )
            val id = categoryDao.insert(entity)
            entity.copy(id = id)
        }
        if (result.isSuccess) onWidgetRefresh()
        return result
    }

    suspend fun updateCategory(
        id: Long,
        name: String,
        iconName: String,
        colorHex: String,
    ): Result<CategoryEntity> {
        val result = runCatching {
            ensureSeeded()
            val all = categoryDao.getAllCategoriesSync()
            val current = all.firstOrNull { it.id == id } ?: error("Category not found")
            val trimmed = name.trim()
            require(trimmed.isNotEmpty()) { "Category name cannot be empty" }
            val isProtected = SeedDefaults.isProtectedFallback(current)
            if (isProtected) {
                require(trimmed.equals(current.name, ignoreCase = true)) {
                    "The default \"${current.name}\" category cannot be renamed"
                }
            }
            require(
                all.none {
                    it.id != id &&
                        it.type == current.type &&
                        it.parentCategoryId == current.parentCategoryId &&
                        it.name.equals(trimmed, ignoreCase = true)
                },
            ) { "Category \"$trimmed\" already exists" }

            val updated = current.copy(
                name = if (isProtected) current.name else trimmed,
                iconName = iconName,
                colorHex = CategoryVisuals.normalizeColorHex(colorHex),
            )
            categoryDao.update(updated)
            updated
        }
        if (result.isSuccess) onWidgetRefresh()
        return result
    }

    suspend fun moveCategory(id: Long, moveUp: Boolean): Result<Unit> {
        val result = runCatching {
            ensureSeeded()
            val all = categoryDao.getAllCategoriesSync()
            val target = all.firstOrNull { it.id == id } ?: return@runCatching
            val siblings = all
                .filter { it.type == target.type && it.parentCategoryId == target.parentCategoryId && !it.isArchived }
                .sortedWith(compareBy<CategoryEntity> { it.sortOrder }.thenBy { it.id })
                .toMutableList()
            val idx = siblings.indexOfFirst { it.id == id }
            if (idx == -1) return@runCatching
            val nextIdx = if (moveUp) idx - 1 else idx + 1
            if (nextIdx !in siblings.indices) return@runCatching

            val moved = siblings.removeAt(idx)
            siblings.add(nextIdx, moved)
            val reindexed = siblings.mapIndexed { order, item -> item.copy(sortOrder = order) }
            runInTransaction { categoryDao.updateAll(reindexed) }
        }
        if (result.isSuccess) onWidgetRefresh()
        return result
    }

    suspend fun toggleWidgetPin(id: Long): Result<Boolean> {
        val result = runCatching {
            ensureSeeded()
            val all = categoryDao.getAllCategoriesSync()
            val target = all.firstOrNull { it.id == id } ?: error("Category not found")
            require(target.type == CategoryType.EXPENSE && target.parentCategoryId == null && !target.isArchived) {
                "Only active main Expense categories can be pinned to the widget"
            }
            val pinnedCount = all.count {
                it.type == CategoryType.EXPENSE && it.parentCategoryId == null && !it.isArchived && it.isPinnedToWidget
            }
            val newPinned = !target.isPinnedToWidget
            if (newPinned && pinnedCount >= SeedDefaults.MAX_WIDGET_CATEGORIES) {
                throw IllegalStateException("Only 4 categories can be pinned to the widget")
            }
            if (!newPinned && pinnedCount <= 1) {
                throw IllegalStateException("At least 1 category must stay pinned to the widget")
            }
            categoryDao.update(target.copy(isPinnedToWidget = newPinned))
            newPinned
        }
        if (result.isSuccess) onWidgetRefresh()
        return result
    }

    suspend fun setArchived(id: Long, archived: Boolean): Result<Unit> {
        val result = runCatching {
            val current = categoryDao.getById(id) ?: error("Category not found")
            if (archived && SeedDefaults.isProtectedFallback(current)) {
                throw IllegalStateException("The default \"${current.name}\" category cannot be archived")
            }
            categoryDao.update(current.copy(isArchived = archived, isPinnedToWidget = if (archived) false else current.isPinnedToWidget))
        }
        if (result.isSuccess) onWidgetRefresh()
        return result
    }

    suspend fun deleteCategory(id: Long): Result<Unit> {
        val result = runCatching {
            ensureSeeded()
            val all = categoryDao.getAllCategoriesSync()
            val target = all.firstOrNull { it.id == id } ?: error("Category not found")
            if (SeedDefaults.isProtectedFallback(target)) {
                throw IllegalStateException("The default \"${target.name}\" category cannot be deleted")
            }

            runInTransaction {
                if (target.parentCategoryId != null) {
                    transactionDao.clearSubCategoryOnTransactions(target.id)
                    transactionDao.clearSubCategoryOnSplits(target.id)
                    categoryDao.deleteById(target.id)
                } else {
                    val fallbackId = if (target.type == CategoryType.EXPENSE) {
                        SeedDefaults.OTHER_EXPENSE_CATEGORY_ID
                    } else {
                        SeedDefaults.OTHER_INCOME_CATEGORY_ID
                    }
                    val childIds = all.filter { it.parentCategoryId == target.id }.map { it.id }
                    childIds.forEach { childId ->
                        transactionDao.clearSubCategoryOnTransactions(childId)
                        transactionDao.clearSubCategoryOnSplits(childId)
                    }
                    transactionDao.reassignParentCategoryOnTransactions(target.id, fallbackId)
                    transactionDao.reassignRefundCategoryOnTransactions(target.id, fallbackId)
                    transactionDao.reassignParentCategoryOnSplits(target.id, fallbackId)
                    categoryDao.deleteById(target.id)

                    if (target.type == CategoryType.EXPENSE && target.isPinnedToWidget) {
                        val remaining = categoryDao.getActiveParentsByType(CategoryType.EXPENSE)
                        if (remaining.count { it.isPinnedToWidget } < SeedDefaults.MAX_WIDGET_CATEGORIES) {
                            val candidate = remaining.firstOrNull { !it.isPinnedToWidget }
                            if (candidate != null) {
                                categoryDao.update(candidate.copy(isPinnedToWidget = true))
                            }
                        }
                    }
                }
            }
        }
        if (result.isSuccess) onWidgetRefresh()
        return result
    }

    companion object {
        fun groupByParent(categories: List<CategoryEntity>, type: CategoryType): List<CategoryGroup> {
            val active = categories.filter { it.type == type && !it.isArchived }
            val parents = active
                .filter { it.parentCategoryId == null }
                .sortedWith(compareBy<CategoryEntity> { it.sortOrder }.thenBy { it.id })
            val childrenByParent = active
                .filter { it.parentCategoryId != null }
                .groupBy { it.parentCategoryId!! }
            return parents.map { parent ->
                CategoryGroup(
                    parent = parent,
                    subCategories = childrenByParent[parent.id].orEmpty()
                        .sortedWith(compareBy<CategoryEntity> { it.sortOrder }.thenBy { it.id }),
                )
            }
        }
    }
}
