package com.example.model

enum class BonusKind(val label: String) {
    DISCOUNT("Скидка"),
    CASHBACK("Кешбэк"),
    CITY_POINTS("Городские баллы"),
    SUBSCRIPTION("Подписка")
}

data class MoscowBonusProgram(
    val id: String,
    val title: String,
    val partner: String,
    val category: ExpenseCategory,
    val kind: BonusKind,
    val discountPercent: Double,
    val maxMonthlySavingRub: Double? = null,
    val monthlyFeeRub: Double = 0.0,
    val shortBadge: String,
    val description: String,
    val keywords: List<String> = emptyList(),
    val defaultEnabled: Boolean = true,
    val isCustom: Boolean = false
)

data class BonusUiItem(
    val program: MoscowBonusProgram,
    val isEnabled: Boolean,
    val estimatedMonthlySaving: Double
)

data class CategorySummary(
    val category: ExpenseCategory,
    val spent: Double,
    val alreadySaved: Double,
    val potentialSaving: Double,
    val expenseCount: Int,
    val shareFraction: Float
)

data class SavingsTip(
    val title: String,
    val detail: String,
    val estimatedSavingRub: Double,
    val category: ExpenseCategory
)

data class MonthlySummary(
    val yearMonth: Int,
    val totalSpent: Double,
    val budgetLimit: Double,
    val totalAlreadySaved: Double,
    val potentialAdditionalSaving: Double,
    val subscriptionFees: Double,
    val netMonthlyBenefit: Double,
    val yearlyProjectedSaving: Double,
    val categorySummaries: List<CategorySummary>,
    val tips: List<SavingsTip>
)
