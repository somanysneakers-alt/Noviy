package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class ExpenseEntity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val amount: Double = 0.0,
    val categoryName: String = ExpenseCategory.OTHER.name,
    val timestamp: Long = 0L,
    val yearMonth: Int = 0,
    val appliedBonusId: String? = null,
    val appliedBonusTitle: String? = null,
    val savedAmount: Double = 0.0,
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BonusStateRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val enabled: Boolean = true,
    val custom: Boolean = false,
    val title: String = "",
    val partner: String = "",
    val categoryName: String = "",
    val discountPercent: Double = 0.0,
    val maxMonthlySavingRub: Double? = null,
    val monthlyFeeRub: Double = 0.0,
    val description: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MonthlyBudgetRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val yearMonth: Int = 0,
    val limitRub: Double = 60_000.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
