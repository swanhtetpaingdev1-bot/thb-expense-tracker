package com.expensetracker.app.data

import android.content.Context
import androidx.room.withTransaction
import com.expensetracker.app.ui.theme.CategoryVisuals
import com.expensetracker.app.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class CategoryRepository(
    private val categoryDao: CategoryDao,
    private val expenseDao: ExpenseDao,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { block -> block() },
    private val onWidgetRefresh: suspend () -> Unit = {},
) {
    fun observeCategories(): Flow<List<CategoryEntity>> = categoryDao.observeAllCategories()

    suspend fun ensureSeeded() {
        if (categoryDao.count() == 0) {
            categoryDao.insertAllIgnore(CategoryDefaults.defaultCategories())
        }
    }

    suspend fun getAllCategoriesSync(): List<CategoryEntity> {
        ensureSeeded()
        return categoryDao.getAllCategoriesSync()
    }

    suspend fun getWidgetCategoriesSync(): List<CategoryEntity> {
        ensureSeeded()
        return categoryDao.getWidgetCategoriesSync()
            .ifEmpty { categoryDao.getAllCategoriesSync().take(CategoryDefaults.MAX_WIDGET_CATEGORIES) }
    }

    suspend fun createCategory(
        name: String,
        iconKey: String,
        colorHex: String,
    ): Result<CategoryEntity> {
        val result = runCatching {
            ensureSeeded()
            val trimmed = name.trim()
            require(trimmed.isNotEmpty()) { "Category name cannot be empty" }
            val existing = categoryDao.getAllCategoriesSync()
            require(existing.none { it.name.equals(trimmed, ignoreCase = true) }) {
                "Category \"$trimmed\" already exists"
            }
            val nextSort = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
            val shouldPin = existing.count { it.isPinnedToWidget } < CategoryDefaults.MAX_WIDGET_CATEGORIES
            val candidate = CategoryEntity(
                name = trimmed,
                iconKey = iconKey,
                colorHex = CategoryVisuals.normalizeColorHex(colorHex),
                sortOrder = nextSort,
                isPinnedToWidget = shouldPin,
            )
            val id = categoryDao.insert(candidate)
            candidate.copy(id = id)
        }
        if (result.isSuccess) {
            onWidgetRefresh()
        }
        return result
    }

    suspend fun updateCategory(
        id: Long,
        name: String,
        iconKey: String,
        colorHex: String,
    ): Result<CategoryEntity> {
        val result = runCatching {
            ensureSeeded()
            val current = categoryDao.getCategoryById(id)
                ?: throw IllegalArgumentException("Category not found")
            val trimmed = name.trim()
            require(trimmed.isNotEmpty()) { "Category name cannot be empty" }
            if (CategoryDefaults.isProtectedOther(current)) {
                require(trimmed.equals("Other", ignoreCase = true)) {
                    "The default \"Other\" category cannot be renamed"
                }
            }
            val existing = categoryDao.getAllCategoriesSync()
            require(existing.none { it.id != id && it.name.equals(trimmed, ignoreCase = true) }) {
                "Category \"$trimmed\" already exists"
            }
            val updated = current.copy(
                name = if (CategoryDefaults.isProtectedOther(current)) "Other" else trimmed,
                iconKey = iconKey,
                colorHex = CategoryVisuals.normalizeColorHex(colorHex),
            )
            categoryDao.update(updated)
            updated
        }
        if (result.isSuccess) {
            onWidgetRefresh()
        }
        return result
    }

    suspend fun moveCategory(
        id: Long,
        moveUp: Boolean,
    ): Result<Unit> {
        val result = runCatching {
            ensureSeeded()
            val mutable = categoryDao.getAllCategoriesSync().toMutableList()
            val index = mutable.indexOfFirst { it.id == id }
            if (index == -1) return@runCatching
            val targetIndex = if (moveUp) index - 1 else index + 1
            if (targetIndex !in mutable.indices) return@runCatching

            val item = mutable.removeAt(index)
            mutable.add(targetIndex, item)
            val reindexed = mutable.mapIndexed { idx, category ->
                category.copy(sortOrder = idx)
            }
            runInTransaction {
                categoryDao.updateAll(reindexed)
            }
        }
        if (result.isSuccess) {
            onWidgetRefresh()
        }
        return result
    }

    suspend fun toggleWidgetPin(id: Long): Result<Boolean> {
        val result = runCatching {
            ensureSeeded()
            val all = categoryDao.getAllCategoriesSync()
            val target = all.firstOrNull { it.id == id }
                ?: throw IllegalArgumentException("Category not found")
            val pinnedCount = all.count { it.isPinnedToWidget }

            val newPinned = !target.isPinnedToWidget
            if (newPinned && pinnedCount >= CategoryDefaults.MAX_WIDGET_CATEGORIES) {
                throw IllegalStateException("Only 4 categories can be pinned to the widget")
            }
            if (!newPinned && pinnedCount <= 1) {
                throw IllegalStateException("At least 1 category must stay pinned to the widget")
            }
            categoryDao.update(target.copy(isPinnedToWidget = newPinned))
            newPinned
        }
        if (result.isSuccess) {
            onWidgetRefresh()
        }
        return result
    }

    suspend fun deleteCategory(id: Long): Result<Unit> {
        val result = runCatching {
            ensureSeeded()
            val target = categoryDao.getCategoryById(id)
                ?: throw IllegalArgumentException("Category not found")
            if (CategoryDefaults.isProtectedOther(target)) {
                throw IllegalStateException("The default \"Other\" category cannot be deleted")
            }

            runInTransaction {
                val allBefore = categoryDao.getAllCategoriesSync()
                val otherCategory = allBefore.firstOrNull { CategoryDefaults.isProtectedOther(it) }
                    ?: CategoryDefaults.defaultCategories()
                        .first { it.id == CategoryDefaults.OTHER_ID }
                        .also { categoryDao.insert(it) }

                expenseDao.reassignCategory(
                    oldCategoryId = id,
                    newCategoryId = otherCategory.id,
                )
                categoryDao.deleteById(id)

                val remaining = categoryDao.getAllCategoriesSync().toMutableList()
                val pinnedCount = remaining.count { it.isPinnedToWidget }
                if (target.isPinnedToWidget && pinnedCount < CategoryDefaults.MAX_WIDGET_CATEGORIES) {
                    val promoteIdx = remaining.indexOfFirst { !it.isPinnedToWidget }
                    if (promoteIdx != -1) {
                        remaining[promoteIdx] = remaining[promoteIdx].copy(isPinnedToWidget = true)
                    }
                }
                val reindexed = remaining.mapIndexed { idx, category ->
                    category.copy(sortOrder = idx)
                }
                categoryDao.updateAll(reindexed)
            }
        }
        if (result.isSuccess) {
            onWidgetRefresh()
        }
        return result
    }

    companion object {
        @Volatile
        private var instance: CategoryRepository? = null

        fun getInstance(context: Context): CategoryRepository =
            instance ?: synchronized(this) {
                val appContext = context.applicationContext
                val db = ExpenseDatabase.getInstance(appContext)
                instance ?: CategoryRepository(
                    categoryDao = db.categoryDao(),
                    expenseDao = db.expenseDao(),
                    runInTransaction = { block ->
                        withContext(Dispatchers.IO) {
                            db.withTransaction { block() }
                        }
                    },
                    onWidgetRefresh = {
                        WidgetUpdater.refreshAll(appContext)
                    },
                ).also { instance = it }
            }
    }
}
