package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "expenses")
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val amount: Double,
    val categoryName: String,
    val timestamp: Long,
    val yearMonth: Int,
    val appliedBonusId: String? = null,
    val appliedBonusTitle: String? = null,
    val savedAmount: Double = 0.0,
    val note: String = ""
)

@Entity(tableName = "bonus_states")
data class BonusStateEntity(
    @PrimaryKey val id: String,
    val isEnabled: Boolean,
    val isCustom: Boolean = false,
    val title: String = "",
    val partner: String = "",
    val categoryName: String = "",
    val discountPercent: Double = 0.0,
    val maxMonthlySavingRub: Double? = null,
    val monthlyFeeRub: Double = 0.0,
    val description: String = ""
)

@Entity(tableName = "monthly_budgets")
data class MonthlyBudgetEntity(
    @PrimaryKey val yearMonth: Int,
    val limitRub: Double
)
