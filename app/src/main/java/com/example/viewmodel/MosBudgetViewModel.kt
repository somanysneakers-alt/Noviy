package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiAdvisorUiState
import com.example.ai.DiscoveredDiscount
import com.example.ai.MoscowAiAdvisor
import com.example.data.repository.MosBudgetRepository
import com.example.domain.SavingsCalculator
import com.example.model.BonusUiItem
import com.example.model.ExpenseCategory
import com.example.model.ExpenseEntity
import com.example.model.MonthlySummary
import com.example.model.MoscowBonusProgram
import com.example.util.FormatUtils
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppTab {
    OVERVIEW,
    EXPENSES,
    BONUSES
}

private sealed interface StreamState<out T> {
    data object Loading : StreamState<Nothing>
    data class Success<T>(val data: T) : StreamState<T>
    data class Error(val message: String) : StreamState<Nothing>
}

data class MosBudgetUiState(
    val selectedYearMonth: Int = FormatUtils.currentYearMonth(),
    val selectedTab: AppTab = AppTab.OVERVIEW,
    val isLoading: Boolean = true,
    val syncError: String? = null,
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
    private val repository: MosBudgetRepository,
    private val currentUserId: String
) : ViewModel() {

    private val selectedYearMonth = MutableStateFlow(FormatUtils.currentYearMonth())
    private val selectedTab = MutableStateFlow(AppTab.OVERVIEW)
    private val expenseCategoryFilter = MutableStateFlow<ExpenseCategory?>(null)
    private val searchQuery = MutableStateFlow("")
    private val bonusCategoryFilter = MutableStateFlow<ExpenseCategory?>(null)
    private val actionError = MutableStateFlow<String?>(null)

    private val aiAdvisor = MoscowAiAdvisor()
    private val _aiState = MutableStateFlow<AiAdvisorUiState>(AiAdvisorUiState.Idle)
    val aiState: StateFlow<AiAdvisorUiState> = _aiState.asStateFlow()
    private val _savedAiDiscountKeys = MutableStateFlow<Set<String>>(emptySet())
    val savedAiDiscountKeys: StateFlow<Set<String>> = _savedAiDiscountKeys.asStateFlow()
    private var aiJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureDefaultBonusesSeeded(currentUserId).onFailure { error ->
                actionError.value = error.localizedMessage ?: "Не удалось инициализировать бонусы."
            }
        }
    }

    private fun <T> Flow<T>.toStreamState(label: String): Flow<StreamState<T>> =
        map<T, StreamState<T>> { StreamState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing $label", rootError)
                emit(StreamState.Error(rootError.localizedMessage ?: "Ошибка загрузки данных"))
            }

    private val expensesFlow: Flow<StreamState<List<ExpenseEntity>>> =
        selectedYearMonth.flatMapLatest { ym ->
            repository.observeExpensesForMonth(currentUserId, ym).toStreamState("expenses")
        }

    private val budgetFlow: Flow<StreamState<Double>> =
        selectedYearMonth.flatMapLatest { ym ->
            repository.observeBudgetForMonth(currentUserId, ym).toStreamState("budget")
        }

    private val bonusesFlow: Flow<StreamState<List<Pair<MoscowBonusProgram, Boolean>>>> =
        repository.observeBonusesWithState(currentUserId).toStreamState("bonuses")

    val uiState: StateFlow<MosBudgetUiState> = combine(
        selectedYearMonth,
        selectedTab,
        expensesFlow,
        budgetFlow,
        bonusesFlow,
        expenseCategoryFilter,
        searchQuery,
        bonusCategoryFilter,
        actionError
    ) { values ->
        val ym = values[0] as Int
        val tab = values[1] as AppTab
        @Suppress("UNCHECKED_CAST")
        val expensesState = values[2] as StreamState<List<ExpenseEntity>>
        @Suppress("UNCHECKED_CAST")
        val budgetState = values[3] as StreamState<Double>
        @Suppress("UNCHECKED_CAST")
        val bonusesState = values[4] as StreamState<List<Pair<MoscowBonusProgram, Boolean>>>
        val expCatFilter = values[5] as ExpenseCategory?
        val query = values[6] as String
        val bonusCatFilter = values[7] as ExpenseCategory?
        val latestActionError = values[8] as String?

        val expenses = (expensesState as? StreamState.Success)?.data ?: emptyList()
        val budget = (budgetState as? StreamState.Success)?.data
            ?: MosBudgetRepository.DEFAULT_MONTHLY_BUDGET_RUB
        val bonusesWithState = (bonusesState as? StreamState.Success)?.data ?: emptyList()

        val streamError = listOfNotNull(
            (expensesState as? StreamState.Error)?.message,
            (budgetState as? StreamState.Error)?.message,
            (bonusesState as? StreamState.Error)?.message
        ).firstOrNull()

        val isLoading = expensesState is StreamState.Loading ||
            budgetState is StreamState.Loading ||
            bonusesState is StreamState.Loading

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
            isLoading = isLoading,
            syncError = latestActionError ?: streamError,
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
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = MosBudgetUiState()
    )

    fun clearSyncError() {
        actionError.value = null
    }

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
        editingId: String?,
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

            val result = if (editingId.isNullOrBlank()) {
                repository.addExpense(
                    userId = currentUserId,
                    title = title,
                    amount = amount,
                    category = category,
                    timestamp = timestamp,
                    yearMonth = ym,
                    appliedBonusId = appliedBonus?.id,
                    appliedBonusTitle = appliedBonus?.title,
                    savedAmount = computedSaved,
                    note = note
                )
            } else {
                val existing = uiState.value.expenses.firstOrNull { it.id == editingId }
                repository.updateExpense(
                    userId = currentUserId,
                    expenseId = editingId,
                    title = title,
                    amount = amount,
                    category = category,
                    timestamp = existing?.timestamp ?: timestamp,
                    yearMonth = existing?.yearMonth ?: ym,
                    appliedBonusId = appliedBonus?.id,
                    appliedBonusTitle = appliedBonus?.title,
                    savedAmount = computedSaved,
                    note = note
                )
            }
            result.onFailure { err ->
                actionError.value = err.localizedMessage ?: "Не удалось сохранить трату."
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
                userId = currentUserId,
                expenseId = expense.id,
                title = expense.title,
                amount = expense.amount,
                category = category,
                timestamp = expense.timestamp,
                yearMonth = expense.yearMonth,
                appliedBonusId = best.id,
                appliedBonusTitle = best.title,
                savedAmount = rec.estimatedSavingRub,
                note = expense.note
            ).onFailure { err ->
                actionError.value = err.localizedMessage ?: "Не удалось применить бонус."
            }
        }
    }

    fun deleteExpense(id: String) {
        viewModelScope.launch {
            repository.deleteExpense(currentUserId, id).onFailure { err ->
                actionError.value = err.localizedMessage ?: "Не удалось удалить трату."
            }
        }
    }

    fun toggleBonus(program: MoscowBonusProgram, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleCatalogOrCustomBonus(currentUserId, program, enabled)
                .onFailure { err ->
                    actionError.value = err.localizedMessage ?: "Не удалось обновить статус бонуса."
                }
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
                userId = currentUserId,
                title = title,
                partner = partner,
                category = category,
                discountPercent = discountPercent,
                maxMonthlySavingRub = maxMonthlySavingRub,
                description = description
            ).onFailure { err ->
                actionError.value = err.localizedMessage ?: "Не удалось добавить бонус."
            }
        }
    }

    fun deleteCustomBonus(id: String) {
        viewModelScope.launch {
            repository.deleteCustomBonus(currentUserId, id).onFailure { err ->
                actionError.value = err.localizedMessage ?: "Не удалось удалить бонус."
            }
        }
    }

    fun updateBudgetLimit(limitRub: Double) {
        viewModelScope.launch {
            repository.updateMonthlyBudget(currentUserId, selectedYearMonth.value, limitRub)
                .onFailure { err ->
                    actionError.value = err.localizedMessage ?: "Не удалось обновить бюджет."
                }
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

    fun saveDiscoveredDiscount(discount: DiscoveredDiscount) {
        if (discount.uniqueKey in _savedAiDiscountKeys.value) return
        viewModelScope.launch {
            repository.addCustomBonus(
                userId = currentUserId,
                title = discount.title,
                partner = discount.partner,
                category = discount.category,
                discountPercent = discount.discountPercent,
                maxMonthlySavingRub = discount.maxMonthlySavingRub,
                description = discount.description
            ).onSuccess {
                _savedAiDiscountKeys.value = _savedAiDiscountKeys.value + discount.uniqueKey
            }.onFailure { err ->
                actionError.value = err.localizedMessage ?: "Не удалось сохранить найденную скидку."
            }
        }
    }

    private companion object {
        const val TAG = "MosBudgetVM"
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
