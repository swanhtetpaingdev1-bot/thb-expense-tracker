package com.expensetracker.app

import com.expensetracker.app.data.CategoryDao
import com.expensetracker.app.data.CategoryDefaults
import com.expensetracker.app.data.CategoryEntity
import com.expensetracker.app.data.CategoryRepository
import com.expensetracker.app.data.CategorySpendTuple
import com.expensetracker.app.data.ExpenseDao
import com.expensetracker.app.data.ExpenseEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryRepositoryTest {
    private fun newFixture(): Triple<CategoryRepository, FakeCategoryDao, FakeExpenseDao> {
        val categoryDao = FakeCategoryDao()
        val expenseDao = FakeExpenseDao()
        val repo = CategoryRepository(
            categoryDao = categoryDao,
            expenseDao = expenseDao,
            runInTransaction = { block -> block() },
            onWidgetRefresh = { refreshCount += 1 },
        )
        refreshCount = 0
        return Triple(repo, categoryDao, expenseDao)
    }

    private var refreshCount = 0

    @Test
    fun ensureSeeded_createsFourDefaultWidgetCategories() = runTest {
        val (repo, _, _) = newFixture()
        val all = repo.getAllCategoriesSync()
        assertEquals(listOf("Food", "Transport", "Shopping", "Other"), all.map { it.name })
        assertEquals(listOf(0, 1, 2, 3), all.map { it.sortOrder })
        assertTrue(all.all { it.isPinnedToWidget })
    }

    @Test
    fun createCategory_validatesDuplicatesAndRespectsWidgetCap() = runTest {
        val (repo, _, _) = newFixture()
        repo.ensureSeeded()

        val blank = repo.createCategory("   ", "coffee", "#D97706")
        assertTrue(blank.isFailure)

        val duplicate = repo.createCategory("food", "food", "#EA580C")
        assertTrue(duplicate.isFailure)

        val created = repo.createCategory("Coffee", "coffee", "#d97706").getOrThrow()
        assertEquals("Coffee", created.name)
        assertEquals("#D97706", created.colorHex)
        assertEquals(4, created.sortOrder)
        assertFalse(created.isPinnedToWidget)
        assertEquals(1, refreshCount)
    }

    @Test
    fun updateCategory_updatesCustomAndProtectsOtherName() = runTest {
        val (repo, _, _) = newFixture()
        val coffee = repo.createCategory("Coffee", "coffee", "#D97706").getOrThrow()

        val updated = repo.updateCategory(coffee.id, "Cafe", "bills", "#16A34A").getOrThrow()
        assertEquals("Cafe", updated.name)
        assertEquals("bills", updated.iconKey)
        assertEquals("#16A34A", updated.colorHex)

        val renameOther = repo.updateCategory(CategoryDefaults.OTHER_ID, "Misc", "other", "#0F766E")
        assertTrue(renameOther.isFailure)
    }

    @Test
    fun moveCategory_reordersSequentially() = runTest {
        val (repo, _, _) = newFixture()
        repo.ensureSeeded()

        repo.moveCategory(CategoryDefaults.SHOPPING_ID, moveUp = true).getOrThrow()
        val names = repo.getAllCategoriesSync().map { it.name }
        assertEquals(listOf("Food", "Shopping", "Transport", "Other"), names)
        assertEquals(listOf(0, 1, 2, 3), repo.getAllCategoriesSync().map { it.sortOrder })
    }

    @Test
    fun toggleWidgetPin_enforcesMaxFourAndMinOne() = runTest {
        val (repo, _, _) = newFixture()
        val coffee = repo.createCategory("Coffee", "coffee", "#D97706").getOrThrow()

        // Already 4 pinned -> pinning 5th fails
        assertTrue(repo.toggleWidgetPin(coffee.id).isFailure)

        // Unpin Shopping -> pin Coffee succeeds
        assertFalse(repo.toggleWidgetPin(CategoryDefaults.SHOPPING_ID).getOrThrow())
        assertTrue(repo.toggleWidgetPin(coffee.id).getOrThrow())
        assertEquals(4, repo.getWidgetCategoriesSync().size)

        // Unpin until only 1 left -> unpinning the last one fails
        repo.toggleWidgetPin(CategoryDefaults.FOOD_ID).getOrThrow()
        repo.toggleWidgetPin(CategoryDefaults.TRANSPORT_ID).getOrThrow()
        repo.toggleWidgetPin(CategoryDefaults.OTHER_ID).getOrThrow()
        assertEquals(1, repo.getWidgetCategoriesSync().size)
        assertTrue(repo.toggleWidgetPin(coffee.id).isFailure)
    }

    @Test
    fun deleteCategory_reassignsExpensesToOtherAndPromotesUnpinnedForWidget() = runTest {
        val (repo, _, expenseDao) = newFixture()
        val coffee = repo.createCategory("Coffee", "coffee", "#D97706").getOrThrow()
        expenseDao.insert(ExpenseEntity(id = 10L, amountSatang = 9_500L, categoryId = coffee.id, note = "Latte"))
        expenseDao.insert(ExpenseEntity(id = 11L, amountSatang = 12_000L, categoryId = CategoryDefaults.FOOD_ID, note = "Lunch"))

        // Cannot delete Other
        assertTrue(repo.deleteCategory(CategoryDefaults.OTHER_ID).isFailure)

        // Deleting Coffee reassigns Latte to Other without removing any expense
        repo.deleteCategory(coffee.id).getOrThrow()
        val expenses = expenseDao.getAllExpensesForExport()
        assertEquals(2, expenses.size)
        assertEquals(CategoryDefaults.OTHER_ID, expenses.first { it.id == 10L }.categoryId)

        // Deleting a pinned category (Food) moves its expense to Other and promotes an unpinned category if present
        val pets = repo.createCategory("Pets", "pets", "#2563EB").getOrThrow()
        assertFalse(pets.isPinnedToWidget)
        repo.deleteCategory(CategoryDefaults.FOOD_ID).getOrThrow()
        assertEquals(CategoryDefaults.OTHER_ID, expenseDao.getAllExpensesForExport().first { it.id == 11L }.categoryId)
        assertTrue(repo.getWidgetCategoriesSync().any { it.id == pets.id })
    }
}

private class FakeCategoryDao : CategoryDao {
    private val items = MutableStateFlow<List<CategoryEntity>>(emptyList())
    private var nextId = 1L

    override fun observeAllCategories(): Flow<List<CategoryEntity>> =
        items.map { list -> list.sortedWith(compareBy<CategoryEntity> { it.sortOrder }.thenBy { it.id }) }

    override suspend fun getAllCategoriesSync(): List<CategoryEntity> =
        items.value.sortedWith(compareBy<CategoryEntity> { it.sortOrder }.thenBy { it.id })

    override suspend fun getWidgetCategoriesSync(): List<CategoryEntity> =
        getAllCategoriesSync().filter { it.isPinnedToWidget }.take(CategoryDefaults.MAX_WIDGET_CATEGORIES)

    override suspend fun getCategoryById(id: Long): CategoryEntity? = items.value.firstOrNull { it.id == id }

    override suspend fun count(): Int = items.value.size

    override suspend fun insert(category: CategoryEntity): Long {
        val id = if (category.id > 0L) category.id else nextId++
        if (id >= nextId) nextId = id + 1
        val stored = category.copy(id = id)
        items.value = items.value.filterNot { it.id == id } + stored
        return id
    }

    override suspend fun insertAllIgnore(categories: List<CategoryEntity>) {
        val existingIds = items.value.map { it.id }.toSet()
        val added = categories.filterNot { it.id in existingIds }
        added.forEach { if (it.id >= nextId) nextId = it.id + 1 }
        items.value = items.value + added
    }

    override suspend fun update(category: CategoryEntity) {
        items.value = items.value.map { if (it.id == category.id) category else it }
    }

    override suspend fun updateAll(categories: List<CategoryEntity>) {
        val byId = categories.associateBy { it.id }
        items.value = items.value.map { byId[it.id] ?: it }
    }

    override suspend fun deleteById(id: Long) {
        items.value = items.value.filterNot { it.id == id }
    }
}

private class FakeExpenseDao : ExpenseDao {
    private val items = MutableStateFlow<List<ExpenseEntity>>(emptyList())
    private var nextId = 1L

    override fun observeAllExpenses(): Flow<List<ExpenseEntity>> = items

    override fun observeExpensesBetween(startInclusive: Long, endExclusive: Long): Flow<List<ExpenseEntity>> =
        items.map { list -> list.filter { it.timestampMillis in startInclusive until endExclusive } }

    override fun observeTotalExpenseCount(): Flow<Int> = items.map { it.size }

    override suspend fun getAllExpensesForExport(): List<ExpenseEntity> = items.value

    override fun observeTotalBetween(startInclusive: Long, endExclusive: Long): Flow<Long> =
        items.map { list ->
            list.filter { it.timestampMillis in startInclusive until endExclusive }.sumOf { it.amountSatang }
        }

    override suspend fun getTotalBetweenSync(startInclusive: Long, endExclusive: Long): Long =
        items.value.filter { it.timestampMillis in startInclusive until endExclusive }.sumOf { it.amountSatang }

    override fun observeCategoryTotalsBetween(
        startInclusive: Long,
        endExclusive: Long,
    ): Flow<List<CategorySpendTuple>> =
        items.map { list ->
            list.filter { it.timestampMillis in startInclusive until endExclusive }
                .groupBy { it.categoryId }
                .map { (catId, rows) -> CategorySpendTuple(catId, rows.sumOf { it.amountSatang }) }
        }

    override suspend fun reassignCategory(oldCategoryId: Long, newCategoryId: Long) {
        items.value = items.value.map {
            if (it.categoryId == oldCategoryId) it.copy(categoryId = newCategoryId) else it
        }
    }

    override suspend fun insert(expense: ExpenseEntity): Long {
        val id = if (expense.id > 0L) expense.id else nextId++
        if (id >= nextId) nextId = id + 1
        items.value = items.value.filterNot { it.id == id } + expense.copy(id = id)
        return id
    }

    override suspend fun update(expense: ExpenseEntity) {
        items.value = items.value.map { if (it.id == expense.id) expense else it }
    }

    override suspend fun delete(expense: ExpenseEntity) {
        items.value = items.value.filterNot { it.id == expense.id }
    }
}
