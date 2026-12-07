package com.example.data.repository

import com.example.data.MoscowDiscountCatalog
import com.example.data.local.BonusStateEntity
import com.example.data.local.ExpenseEntity
import com.example.data.local.MonthlyBudgetEntity
import com.example.data.local.MosBudgetDao
import com.example.model.BonusKind
import com.example.model.ExpenseCategory
import com.example.model.MoscowBonusProgram
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MosBudgetRepository(private val dao: MosBudgetDao) {

    suspend fun ensureDefaultBonusesSeeded() {
        val defaults = MoscowDiscountCatalog.programs.map { program ->
            BonusStateEntity(
                id = program.id,
                isEnabled = program.defaultEnabled,
                isCustom = false
            )
        }
        dao.insertBonusStatesIfMissing(defaults)
    }

    fun observeExpensesForMonth(yearMonth: Int): Flow<List<ExpenseEntity>> =
        dao.observeExpensesForMonth(yearMonth)

    fun observeBudgetForMonth(yearMonth: Int): Flow<Double> =
        dao.observeBudgetForMonth(yearMonth).map { it?.limitRub ?: DEFAULT_MONTHLY_BUDGET_RUB }

    fun observeBonusesWithState(): Flow<List<Pair<MoscowBonusProgram, Boolean>>> =
        dao.observeBonusStates().map { states ->
            val stateMap = states.associateBy { it.id }
            val catalogItems = MoscowDiscountCatalog.programs.map { program ->
                val enabled = stateMap[program.id]?.isEnabled ?: program.defaultEnabled
                program to enabled
            }
            val customItems = states.filter { it.isCustom }.map { custom ->
                val cat = ExpenseCategory.fromName(custom.categoryName)
                val program = MoscowBonusProgram(
                    id = custom.id,
                    title = custom.title,
                    partner = custom.partner.ifBlank { "Свой бонус" },
                    category = cat,
                    kind = BonusKind.CASHBACK,
                    discountPercent = custom.discountPercent,
                    maxMonthlySavingRub = custom.maxMonthlySavingRub,
                    monthlyFeeRub = custom.monthlyFeeRub,
                    shortBadge = "${formatPercent(custom.discountPercent)}% своя",
                    description = custom.description.ifBlank { "Пользовательская карта или скидка в Москве" },
                    keywords = emptyList(),
                    defaultEnabled = true,
                    isCustom = true
                )
                program to custom.isEnabled
            }
            customItems + catalogItems
        }

    suspend fun addExpense(expense: ExpenseEntity): Long = dao.insertExpense(expense)

    suspend fun updateExpense(expense: ExpenseEntity) = dao.updateExpense(expense)

    suspend fun deleteExpense(id: Long) = dao.deleteExpenseById(id)

    suspend fun setBonusEnabled(programId: String, enabled: Boolean, currentEntity: BonusStateEntity? = null) {
        val updated = currentEntity?.copy(isEnabled = enabled) ?: BonusStateEntity(
            id = programId,
            isEnabled = enabled,
            isCustom = false
        )
        dao.upsertBonusState(updated)
    }

    suspend fun toggleCatalogOrCustomBonus(program: MoscowBonusProgram, enabled: Boolean) {
        val entity = if (program.isCustom) {
            BonusStateEntity(
                id = program.id,
                isEnabled = enabled,
                isCustom = true,
                title = program.title,
                partner = program.partner,
                categoryName = program.category.name,
                discountPercent = program.discountPercent,
                maxMonthlySavingRub = program.maxMonthlySavingRub,
                monthlyFeeRub = program.monthlyFeeRub,
                description = program.description
            )
        } else {
            BonusStateEntity(
                id = program.id,
                isEnabled = enabled,
                isCustom = false
            )
        }
        dao.upsertBonusState(entity)
    }

    suspend fun addCustomBonus(
        title: String,
        partner: String,
        category: ExpenseCategory,
        discountPercent: Double,
        maxMonthlySavingRub: Double?,
        description: String
    ) {
        val id = "custom_${System.currentTimeMillis()}"
        dao.upsertBonusState(
            BonusStateEntity(
                id = id,
                isEnabled = true,
                isCustom = true,
                title = title.trim(),
                partner = partner.trim(),
                categoryName = category.name,
                discountPercent = discountPercent.coerceIn(0.5, 90.0),
                maxMonthlySavingRub = maxMonthlySavingRub,
                monthlyFeeRub = 0.0,
                description = description.trim()
            )
        )
    }

    suspend fun deleteCustomBonus(id: String) = dao.deleteCustomBonus(id)

    suspend fun updateMonthlyBudget(yearMonth: Int, limitRub: Double) {
        dao.upsertMonthlyBudget(MonthlyBudgetEntity(yearMonth = yearMonth, limitRub = limitRub))
    }

    private fun formatPercent(value: Double): String =
        if (value % 1.0 == 0.0) value.toInt().toString() else String.format("%.1f", value)

    companion object {
        const val DEFAULT_MONTHLY_BUDGET_RUB = 60_000.0
    }
}
