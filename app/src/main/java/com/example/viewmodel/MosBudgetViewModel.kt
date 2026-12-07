package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.ai.AiAdvisorUiState
import com.example.ai.MoscowAiAdvisor
import com.example.data.local.ExpenseEntity
import com.example.data.repository.MosBudgetRepository
import com.example.domain.SavingsCalculator
import com.example.model.BonusUiItem
import com.example.model.ExpenseCategory
import com.example.model.MonthlySummary
import com.example.model.MoscowBonusProgram
import com.example.util.FormatUtils
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppTab {
    OVERVIEW,
    EXPENSES,
    BONUSES
}

data class MosBudgetUiState(
    val selectedYearMonth: Int = FormatUtils.currentYearMonth(),
    val selectedTab: AppTab = AppTab.OVERVIEW,
    val expenses: List<ExpenseEntity> = emptyList(),
    val filteredExpenses: List<ExpenseEntity> = emptyList(),
    val expenseCategoryFilter: ExpenseCategory? = null,
    val searchQuery: String = "",
    val bonusCategoryFilter: ExpenseCategory? = null,
    val bonusItems: List<BonusUiItem> = emptyList(),
    val enabledPrograms: List<MoscowBonusProgram> = emptyList(),
    val summary: MonthlySummary = MonthlySummary(
        yearMonth = FormatUtils.currentYearMonth(),
        totalSpent = 0.0,
        budgetLimit = MosBudgetRepository.DEFAULT_MONTHLY_BUDGET_RUB,
        totalAlreadySaved = 0.0,
        potentialAdditionalSaving = 0.0,
        subscriptionFees = 0.0,
        netMonthlyBenefit = 0.0,
        yearlyProjectedSaving = 0.0,
        categorySummaries = emptyList(),
        tips = emptyList()
    )
)

@OptIn(ExperimentalCoroutinesApi::class)
class MosBudgetViewModel(
    private val repository: MosBudgetRepository
) : ViewModel() {

    private val selectedYearMonth = MutableStateFlow(FormatUtils.currentYearMonth())
    private val selectedTab = MutableStateFlow(AppTab.OVERVIEW)
    private val expenseCategoryFilter = MutableStateFlow<ExpenseCategory?>(null)
    private val searchQuery = MutableStateFlow("")
    private val bonusCategoryFilter = MutableStateFlow<ExpenseCategory?>(null)

    private val aiAdvisor = MoscowAiAdvisor()
    private val _aiState = MutableStateFlow<AiAdvisorUiState>(AiAdvisorUiState.Idle)
    val aiState: StateFlow<AiAdvisorUiState> = _aiState.asStateFlow()
    private var aiJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureDefaultBonusesSeeded()
        }
    }

    private val expensesFlow = selectedYearMonth.flatMapLatest { ym ->
        repository.observeExpensesForMonth(ym)
    }

    private val budgetFlow = selectedYearMonth.flatMapLatest { ym ->
        repository.observeBudgetForMonth(ym)
    }

    private val bonusesFlow = repository.observeBonusesWithState()

    val uiState: StateFlow<MosBudgetUiState> = combine(
        selectedYearMonth,
        selectedTab,
        expensesFlow,
        budgetFlow,
        bonusesFlow,
        expenseCategoryFilter,
        searchQuery,
        bonusCategoryFilter
    ) { values ->
        val ym = values[0] as Int
        val tab = values[1] as AppTab
        @Suppress("UNCHECKED_CAST")
        val expenses = values[2] as List<ExpenseEntity>
        val budget = values[3] as Double
        @Suppress("UNCHECKED_CAST")
        val bonusesWithState = values[4] as List<Pair<MoscowBonusProgram, Boolean>>
        val expCatFilter = values[5] as ExpenseCategory?
        val query = values[6] as String
        val bonusCatFilter = values[7] as ExpenseCategory?

        val filtered = expenses.filter { expense ->
            val catOk = expCatFilter == null || expense.categoryName == expCatFilter.name
            val queryOk = query.isBlank() ||
                expense.title.contains(query, ignoreCase = true) ||
                expense.note.contains(query, ignoreCase = true)
            catOk && queryOk
        }

        val summary = SavingsCalculator.calculateMonthlySummary(
            yearMonth = ym,
            expenses = expenses,
            budgetLimit = budget,
            bonusesWithState = bonusesWithState
        )

        val bonusUiItems = SavingsCalculator.calculateBonusUiItems(
            expenses = expenses,
            bonusesWithState = bonusesWithState
        ).filter { bonusCatFilter == null || it.program.category == bonusCatFilter }

        val enabledPrograms = bonusesWithState.filter { it.second }.map { it.first }

        MosBudgetUiState(
            selectedYearMonth = ym,
            selectedTab = tab,
            expenses = expenses,
            filteredExpenses = filtered,
            expenseCategoryFilter = expCatFilter,
            searchQuery = query,
            bonusCategoryFilter = bonusCatFilter,
            bonusItems = bonusUiItems,
            enabledPrograms = enabledPrograms,
            summary = summary
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MosBudgetUiState()
    )

    fun selectTab(tab: AppTab) {
        selectedTab.value = tab
    }

    fun shiftMonth(delta: Int) {
        selectedYearMonth.value = FormatUtils.shiftYearMonth(selectedYearMonth.value, delta)
    }

    fun setExpenseCategoryFilter(category: ExpenseCategory?) {
        expenseCategoryFilter.value = category
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setBonusCategoryFilter(category: ExpenseCategory?) {
        bonusCategoryFilter.value = category
    }

    fun saveExpense(
        editingId: Long?,
        title: String,
        amount: Double,
        category: ExpenseCategory,
        appliedBonus: MoscowBonusProgram?,
        customSavedAmount: Double?,
        note: String
    ) {
        viewModelScope.launch {
            val ym = selectedYearMonth.value
            val timestamp = FormatUtils.timestampForYearMonth(ym)
            val computedSaved = when {
                customSavedAmount != null && customSavedAmount >= 0.0 -> customSavedAmount
                appliedBonus != null -> {
                    val raw = amount * (appliedBonus.discountPercent / 100.0)
                    appliedBonus.maxMonthlySavingRub?.let { minOf(raw, it) } ?: raw
                }
                else -> 0.0
            }

            if (editingId == null || editingId == 0L) {
                repository.addExpense(
                    ExpenseEntity(
                        title = title.trim(),
                        amount = amount,
                        categoryName = category.name,
                        timestamp = timestamp,
                        yearMonth = ym,
                        appliedBonusId = appliedBonus?.id,
                        appliedBonusTitle = appliedBonus?.title,
                        savedAmount = computedSaved,
                        note = note.trim()
                    )
                )
            } else {
                val existing = uiState.value.expenses.firstOrNull { it.id == editingId }
                repository.updateExpense(
                    ExpenseEntity(
                        id = editingId,
                        title = title.trim(),
                        amount = amount,
                        categoryName = category.name,
                        timestamp = existing?.timestamp ?: timestamp,
                        yearMonth = existing?.yearMonth ?: ym,
                        appliedBonusId = appliedBonus?.id,
                        appliedBonusTitle = appliedBonus?.title,
                        savedAmount = computedSaved,
                        note = note.trim()
                    )
                )
            }
        }
    }

    fun applyBestBonusToExpense(expense: ExpenseEntity) {
        viewModelScope.launch {
            val category = ExpenseCategory.fromName(expense.categoryName)
            val rec = SavingsCalculator.recommendBonusForExpense(
                amount = expense.amount,
                title = expense.title,
                category = category,
                enabledPrograms = uiState.value.enabledPrograms
            )
            val best = rec.bestProgram ?: return@launch
            repository.updateExpense(
                expense.copy(
                    appliedBonusId = best.id,
                    appliedBonusTitle = best.title,
                    savedAmount = rec.estimatedSavingRub
                )
            )
        }
    }

    fun deleteExpense(id: Long) {
        viewModelScope.launch {
            repository.deleteExpense(id)
        }
    }

    fun toggleBonus(program: MoscowBonusProgram, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleCatalogOrCustomBonus(program, enabled)
        }
    }

    fun addCustomBonus(
        title: String,
        partner: String,
        category: ExpenseCategory,
        discountPercent: Double,
        maxMonthlySavingRub: Double?,
        description: String
    ) {
        viewModelScope.launch {
            repository.addCustomBonus(
                title = title,
                partner = partner,
                category = category,
                discountPercent = discountPercent,
                maxMonthlySavingRub = maxMonthlySavingRub,
                description = description
            )
        }
    }

    fun deleteCustomBonus(id: String) {
        viewModelScope.launch {
            repository.deleteCustomBonus(id)
        }
    }

    fun updateBudgetLimit(limitRub: Double) {
        viewModelScope.launch {
            repository.updateMonthlyBudget(selectedYearMonth.value, limitRub)
        }
    }

    fun askAiAdvisor(question: String?) {
        aiJob?.cancel()
        val snapshot = uiState.value
        aiJob = viewModelScope.launch {
            aiAdvisor.streamSavingsAdvice(
                summary = snapshot.summary,
                bonusItems = snapshot.bonusItems,
                userQuestion = question,
                onStateChange = { newState -> _aiState.value = newState }
            )
        }
    }
}

class MosBudgetViewModelFactory(
    private val repository: MosBudgetRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MosBudgetViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return MosBudgetViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
