package com.expensetracker.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.CategoryType
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY type ASC, parentCategoryId IS NOT NULL ASC, sortOrder ASC, id ASC")
    fun observeAllCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY type ASC, parentCategoryId IS NOT NULL ASC, sortOrder ASC, id ASC")
    suspend fun getAllCategoriesSync(): List<CategoryEntity>

    @Query(
        "SELECT * FROM categories " +
            "WHERE type = 'EXPENSE' AND parentCategoryId IS NULL AND isArchived = 0 AND isPinnedToWidget = 1 " +
            "ORDER BY sortOrder ASC, id ASC LIMIT 4",
    )
    suspend fun getWidgetCategoriesSync(): List<CategoryEntity>

    @Query(
        "SELECT * FROM categories " +
            "WHERE type = :type AND parentCategoryId IS NULL AND isArchived = 0 " +
            "ORDER BY sortOrder ASC, id ASC",
    )
    suspend fun getActiveParentsByType(type: CategoryType): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): CategoryEntity?

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(category: CategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(categories: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllReplace(categories: List<CategoryEntity>)

    @Update
    suspend fun update(category: CategoryEntity)

    @Update
    suspend fun updateAll(categories: List<CategoryEntity>)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM categories WHERE parentCategoryId IS NOT NULL")
    suspend fun deleteAllChildren()

    @Query("DELETE FROM categories WHERE parentCategoryId IS NULL")
    suspend fun deleteAllParents()
}
