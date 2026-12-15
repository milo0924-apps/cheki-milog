package com.chekilog.app.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ChekiDao {

    // --- Groups ---
    @Query("SELECT * FROM groups ORDER BY sortOrder ASC, id ASC")
    fun observeGroups(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM groups ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllGroups(): List<GroupEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroup(group: GroupEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroups(groups: List<GroupEntity>)

    @Update
    suspend fun updateGroup(group: GroupEntity)

    @Delete
    suspend fun deleteGroup(group: GroupEntity)

    @Query("DELETE FROM groups")
    suspend fun clearGroups()

    // --- Members ---
    @Query("SELECT * FROM members ORDER BY isFavorite DESC, favoriteOrder ASC, sortOrder ASC, id ASC")
    fun observeMembers(): Flow<List<MemberEntity>>

    @Query("SELECT * FROM members ORDER BY id ASC")
    suspend fun getAllMembers(): List<MemberEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMember(member: MemberEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMembers(members: List<MemberEntity>)

    @Update
    suspend fun updateMember(member: MemberEntity)

    @Update
    suspend fun updateMembers(members: List<MemberEntity>)

    @Delete
    suspend fun deleteMember(member: MemberEntity)

    @Query("UPDATE members SET samePersonId = :samePersonId, samePersonOrder = :order WHERE id = :memberId")
    suspend fun updateMemberSamePerson(memberId: Long, samePersonId: Int?, order: Int)

    @Query("SELECT COALESCE(MAX(samePersonId), 0) FROM members")
    suspend fun getMaxSamePersonId(): Int

    @Query("DELETE FROM members")
    suspend fun clearMembers()

    // --- Categories ---
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, id ASC")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllCategories(): List<CategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: CategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<CategoryEntity>)

    @Update
    suspend fun updateCategory(category: CategoryEntity)

    @Delete
    suspend fun deleteCategory(category: CategoryEntity)

    @Query("DELETE FROM categories")
    suspend fun clearCategories()

    // --- Events ---
    @Query("SELECT * FROM events ORDER BY lastUsedAt DESC, id DESC")
    fun observeEvents(): Flow<List<EventEntity>>

    @Query("SELECT * FROM events ORDER BY id ASC")
    suspend fun getAllEvents(): List<EventEntity>

    @Query("SELECT * FROM events WHERE name = :name LIMIT 1")
    suspend fun findEventByName(name: String): EventEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: EventEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvents(events: List<EventEntity>)

    @Query("UPDATE events SET lastUsedAt = :ts WHERE id = :id")
    suspend fun touchEvent(id: Long, ts: Long)

    @Delete
    suspend fun deleteEvent(event: EventEntity)

    @Query("UPDATE cheki_records SET eventId = NULL WHERE eventId = :eventId")
    suspend fun clearEventFromRecords(eventId: Long)

    @Query("DELETE FROM events")
    suspend fun clearEvents()

    // --- Halls ---
    @Query("SELECT * FROM halls ORDER BY lastUsedAt DESC, id DESC")
    fun observeHalls(): Flow<List<HallEntity>>

    @Query("SELECT * FROM halls ORDER BY id ASC")
    suspend fun getAllHalls(): List<HallEntity>

    @Query("SELECT * FROM halls WHERE name = :name LIMIT 1")
    suspend fun findHallByName(name: String): HallEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHall(hall: HallEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHalls(halls: List<HallEntity>)

    @Query("UPDATE halls SET lastUsedAt = :ts WHERE id = :id")
    suspend fun touchHall(id: Long, ts: Long)

    @Delete
    suspend fun deleteHall(hall: HallEntity)

    @Query("UPDATE cheki_records SET hallId = NULL WHERE hallId = :hallId")
    suspend fun clearHallFromRecords(hallId: Long)

    @Query("DELETE FROM halls")
    suspend fun clearHalls()

    // --- Cheki Records ---
    @Query("SELECT * FROM cheki_records ORDER BY dateEpochDay DESC, id DESC")
    fun observeRecords(): Flow<List<ChekiRecordEntity>>

    @Query("SELECT * FROM cheki_records ORDER BY dateEpochDay DESC, id DESC")
    suspend fun getAllRecords(): List<ChekiRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecord(record: ChekiRecordEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecords(records: List<ChekiRecordEntity>)

    @Update
    suspend fun updateRecord(record: ChekiRecordEntity)

    @Delete
    suspend fun deleteRecord(record: ChekiRecordEntity)

    @Query("DELETE FROM cheki_records WHERE memberId = :memberId")
    suspend fun deleteRecordsForMember(memberId: Long)

    @Query("UPDATE cheki_records SET unitPrice = :price WHERE categoryId = :categoryId AND unitPrice = 0")
    suspend fun backfillCategoryUnitPrice(categoryId: Long, price: Int): Int

    @Query("UPDATE cheki_records SET unitPrice = :price WHERE categoryId = :categoryId")
    suspend fun overwriteCategoryUnitPrice(categoryId: Long, price: Int): Int

    @Query("DELETE FROM cheki_records")
    suspend fun clearRecords()

    // --- Photos ---
    @Query("SELECT * FROM cheki_photos ORDER BY recordId ASC, sortOrder ASC, id ASC")
    fun observePhotos(): Flow<List<ChekiPhotoEntity>>

    @Query("SELECT * FROM cheki_photos ORDER BY id ASC")
    suspend fun getAllPhotos(): List<ChekiPhotoEntity>

    @Query("SELECT * FROM cheki_photos WHERE recordId = :recordId ORDER BY sortOrder ASC, id ASC")
    suspend fun getPhotosForRecord(recordId: Long): List<ChekiPhotoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhoto(photo: ChekiPhotoEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhotos(photos: List<ChekiPhotoEntity>)

    @Query("DELETE FROM cheki_photos WHERE recordId = :recordId")
    suspend fun deletePhotosForRecord(recordId: Long)

    @Query("DELETE FROM cheki_photos")
    suspend fun clearPhotos()

    // --- Monthly Budgets ---
    @Query("SELECT * FROM monthly_budgets ORDER BY yearMonth DESC")
    fun observeBudgets(): Flow<List<MonthlyBudgetEntity>>

    @Query("SELECT * FROM monthly_budgets")
    suspend fun getAllBudgets(): List<MonthlyBudgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(budget: MonthlyBudgetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudgets(budgets: List<MonthlyBudgetEntity>)

    @Query("DELETE FROM monthly_budgets WHERE yearMonth = :yearMonth")
    suspend fun deleteBudget(yearMonth: String)

    @Query("DELETE FROM monthly_budgets")
    suspend fun clearBudgets()

    // --- Daily Expenses (Tickets & Transfer Receipts) ---
    @Query("SELECT * FROM daily_expenses ORDER BY dateEpochDay DESC, id DESC")
    fun observeDailyExpenses(): Flow<List<DailyExpenseEntity>>

    @Query("SELECT * FROM daily_expenses ORDER BY dateEpochDay DESC, id DESC")
    suspend fun getAllDailyExpenses(): List<DailyExpenseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDailyExpense(expense: DailyExpenseEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDailyExpenses(expenses: List<DailyExpenseEntity>)

    @Update
    suspend fun updateDailyExpense(expense: DailyExpenseEntity)

    @Delete
    suspend fun deleteDailyExpense(expense: DailyExpenseEntity)

    @Query("DELETE FROM daily_expenses")
    suspend fun clearDailyExpenses()

    @Transaction
    suspend fun replaceAllData(
        groups: List<GroupEntity>,
        members: List<MemberEntity>,
        categories: List<CategoryEntity>,
        events: List<EventEntity>,
        halls: List<HallEntity>,
        records: List<ChekiRecordEntity>,
        photos: List<ChekiPhotoEntity>,
        budgets: List<MonthlyBudgetEntity> = emptyList(),
        dailyExpenses: List<DailyExpenseEntity> = emptyList()
    ) {
        clearPhotos()
        clearRecords()
        clearDailyExpenses()
        clearMembers()
        clearGroups()
        clearCategories()
        clearEvents()
        clearHalls()
        if (budgets.isNotEmpty()) clearBudgets()

        insertGroups(groups)
        insertCategories(categories)
        insertEvents(events)
        insertHalls(halls)
        insertMembers(members)
        insertRecords(records)
        insertPhotos(photos)
        if (dailyExpenses.isNotEmpty()) insertDailyExpenses(dailyExpenses)
        if (budgets.isNotEmpty()) upsertBudgets(budgets)
    }
}
