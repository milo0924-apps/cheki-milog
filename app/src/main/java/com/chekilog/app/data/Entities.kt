package com.chekilog.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "groups")
data class GroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int = 0
)

@Entity(
    tableName = "members",
    indices = [Index("groupId"), Index("samePersonId")]
)
data class MemberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val groupId: Long? = null,
    val red: Int = 236,
    val green: Int = 72,
    val blue: Int = 153,
    val imagePath: String? = null,
    val hashtag: String? = null,
    val isFavorite: Boolean = false,
    val favoriteOrder: Int = 0,
    val isHidden: Boolean = false,
    val sortOrder: Int = 0,
    val samePersonId: Int? = null,
    val samePersonOrder: Int = 0,
    val defaultUnitPrice: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val isDefaultTallyTarget: Boolean = true,
    val defaultUnitPrice: Int = 0,
    val sortOrder: Int = 0
)

@Entity(tableName = "events")
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val imagePath: String? = null,
    val lastUsedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "halls")
data class HallEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val address: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val countryCode: String? = null,
    val lastUsedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "cheki_records",
    indices = [Index("dateEpochDay"), Index("memberId"), Index("categoryId"), Index("eventId"), Index("hallId")]
)
data class ChekiRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateEpochDay: Long,
    val memberId: Long,
    val count: Int = 1,
    val unitPrice: Int = 0,
    val extraCost: Int = 0,
    val eventId: Long? = null,
    val categoryId: Long? = null,
    val hallId: Long? = null,
    val memo: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    val totalCost: Int
        get() = (count * unitPrice) + extraCost
}

@Entity(
    tableName = "cheki_photos",
    foreignKeys = [
        ForeignKey(
            entity = ChekiRecordEntity::class,
            parentColumns = ["id"],
            childColumns = ["recordId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("recordId")]
)
data class ChekiPhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordId: Long,
    val imagePath: String,
    val sortOrder: Int = 0
)

@Entity(tableName = "monthly_budgets")
data class MonthlyBudgetEntity(
    @PrimaryKey val yearMonth: String, // e.g. "2026-12"
    val budgetAmount: Int
)

@Entity(
    tableName = "daily_expenses",
    indices = [Index("dateEpochDay")]
)
data class DailyExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateEpochDay: Long,
    val title: String = "門票",
    val amount: Int = 0,
    val receiptImagePaths: String = "",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    val receiptPathList: List<String>
        get() = receiptImagePaths.split("|").map { it.trim() }.filter { it.isNotEmpty() }
}
