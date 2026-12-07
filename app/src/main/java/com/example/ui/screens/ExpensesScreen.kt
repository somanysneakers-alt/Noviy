package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.ExpenseEntity
import com.example.domain.SavingsCalculator
import com.example.model.ExpenseCategory
import com.example.ui.components.ExpenseItemCard
import com.example.ui.components.MonthSelectorHeader
import com.example.util.FormatUtils
import com.example.viewmodel.MosBudgetUiState

@Composable
fun ExpensesScreen(
    uiState: MosBudgetUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onEditBudget: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onCategoryFilterChange: (ExpenseCategory?) -> Unit,
    onEditExpenseClick: (ExpenseEntity) -> Unit,
    onDeleteExpenseClick: (Long) -> Unit,
    onApplyRecommendedBonus: (ExpenseEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val groupedByDay = remember(uiState.filteredExpenses) {
        uiState.filteredExpenses.groupBy { FormatUtils.dayKey(it.timestamp) }
    }
    val filteredTotal = remember(uiState.filteredExpenses) {
        uiState.filteredExpenses.sumOf { it.amount }
    }
    val filteredSaved = remember(uiState.filteredExpenses) {
        uiState.filteredExpenses.sumOf { it.savedAmount }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Журнал трат",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold
                )
                MonthSelectorHeader(
                    yearMonth = uiState.selectedYearMonth,
                    budgetLimit = uiState.summary.budgetLimit,
                    onPreviousMonth = onPreviousMonth,
                    onNextMonth = onNextMonth,
                    onEditBudget = onEditBudget
                )
            }
        }

        item {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Поиск: ВкусВилл, метро, кофе...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Очистить поиск")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("expenses_search_input")
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = uiState.expenseCategoryFilter == null,
                    onClick = { onCategoryFilterChange(null) },
                    label = { Text("Все") }
                )
                ExpenseCategory.entries.forEach { category ->
                    FilterChip(
                        selected = uiState.expenseCategoryFilter == category,
                        onClick = {
                            onCategoryFilterChange(
                                if (uiState.expenseCategoryFilter == category) null else category
                            )
                        },
                        label = { Text(category.displayName) },
                        leadingIcon = {
                            Icon(
                                imageVector = category.icon,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }
        }

        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Операций: ${uiState.filteredExpenses.size}",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "Сумма: ${FormatUtils.formatRub(filteredTotal)} • Экономия: ${FormatUtils.formatRub(filteredSaved)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (uiState.filteredExpenses.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = if (uiState.expenses.isEmpty()) {
                                "В этом месяце пока нет трат"
                            } else {
                                "Ничего не найдено по фильтру"
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Нажмите «Добавить трату» внизу экрана",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            groupedByDay.forEach { (_, dayExpenses) ->
                val headerTimestamp = dayExpenses.first().timestamp
                item(key = "header_${FormatUtils.dayKey(headerTimestamp)}") {
                    Text(
                        text = FormatUtils.formatDayHeader(headerTimestamp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                    )
                }

                items(
                    items = dayExpenses,
                    key = { it.id }
                ) { expense ->
                    val cat = ExpenseCategory.fromName(expense.categoryName)
                    val rec = if (expense.appliedBonusId == null && expense.savedAmount <= 0.0) {
                        SavingsCalculator.recommendBonusForExpense(
                            amount = expense.amount,
                            title = expense.title,
                            category = cat,
                            enabledPrograms = uiState.enabledPrograms
                        )
                    } else null

                    ExpenseItemCard(
                        expense = expense,
                        recommendedBonus = rec?.bestProgram,
                        estimatedSavingRub = rec?.estimatedSavingRub ?: 0.0,
                        onClick = { onEditExpenseClick(expense) },
                        onApplyRecommendedBonus = { onApplyRecommendedBonus(expense) },
                        onDelete = { onDeleteExpenseClick(expense.id) }
                    )
                }
            }
        }
    }
}
