package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.ExpenseEntity
import com.example.domain.SavingsCalculator
import com.example.model.ExpenseCategory
import com.example.model.MoscowBonusProgram
import com.example.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExpenseEditorSheet(
    editingExpense: ExpenseEntity?,
    enabledPrograms: List<MoscowBonusProgram>,
    onDismiss: () -> Unit,
    onSave: (
        editingId: Long?,
        title: String,
        amount: Double,
        category: ExpenseCategory,
        appliedBonus: MoscowBonusProgram?,
        customSavedAmount: Double?,
        note: String
    ) -> Unit,
    onDelete: ((Long) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedCategory by remember(editingExpense) {
        mutableStateOf(
            editingExpense?.let { ExpenseCategory.fromName(it.categoryName) }
                ?: ExpenseCategory.GROCERIES
        )
    }
    var title by remember(editingExpense) { mutableStateOf(editingExpense?.title ?: "") }
    var amountText by remember(editingExpense) {
        mutableStateOf(
            editingExpense?.amount?.let {
                if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
            } ?: ""
        )
    }
    var note by remember(editingExpense) { mutableStateOf(editingExpense?.note ?: "") }
    var alreadyAppliedBonus by remember(editingExpense) {
        mutableStateOf(editingExpense?.appliedBonusId != null || (editingExpense?.savedAmount ?: 0.0) > 0.0)
    }
    var selectedAppliedBonus by remember(editingExpense, enabledPrograms) {
        mutableStateOf(
            enabledPrograms.firstOrNull { it.id == editingExpense?.appliedBonusId }
        )
    }
    var customSavedText by remember(editingExpense) {
        mutableStateOf(
            if (editingExpense != null && editingExpense.savedAmount > 0.0 && editingExpense.appliedBonusId == null) {
                editingExpense.savedAmount.toInt().toString()
            } else {
                ""
            }
        )
    }

    val parsedAmount = amountText.replace(',', '.').toDoubleOrNull() ?: 0.0
    val liveRecommendation = remember(parsedAmount, title, selectedCategory, enabledPrograms) {
        SavingsCalculator.recommendBonusForExpense(
            amount = parsedAmount,
            title = title,
            category = selectedCategory,
            enabledPrograms = enabledPrograms
        )
    }
    val categoryBonuses = remember(selectedCategory, enabledPrograms) {
        enabledPrograms.filter { it.category == selectedCategory || it.category == ExpenseCategory.OTHER }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (editingExpense == null) "Новая трата" else "Редактировать трату",
                    style = MaterialTheme.typography.headlineSmall
                )
                if (editingExpense != null && onDelete != null) {
                    IconButton(
                        onClick = {
                            onDelete(editingExpense.id)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("sheet_delete_expense_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Удалить трату",
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }

            // Category selector
            Text(
                text = "Категория",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExpenseCategory.entries.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = {
                            selectedCategory = category
                            selectedAppliedBonus = null
                        },
                        label = { Text(category.displayName) },
                        leadingIcon = {
                            Icon(
                                imageVector = category.icon,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier.testTag("cat_chip_${category.name}")
                    )
                }
            }

            // Quick Moscow merchant suggestions
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                selectedCategory.quickMerchants.forEach { merchant ->
                    AssistChip(
                        onClick = { title = merchant },
                        label = { Text(merchant, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Где или на что потратили") },
                placeholder = { Text("Например: ВкусВилл, Метро, Cofix") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("expense_title_input")
            )

            OutlinedTextField(
                value = amountText,
                onValueChange = { input ->
                    val filtered = input.filter { it.isDigit() || it == '.' || it == ',' }
                    if (filtered.length <= 10) amountText = filtered
                },
                label = { Text("Сумма (₽)") },
                placeholder = { Text("0") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                trailingIcon = {
                    Text(
                        text = "₽",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("expense_amount_input")
            )

            // Quick amount add buttons
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(100, 500, 1000, 3000).forEach { delta ->
                    AssistChip(
                        onClick = {
                            val current = amountText.replace(',', '.').toDoubleOrNull() ?: 0.0
                            val updated = (current + delta).toInt()
                            amountText = updated.toString()
                        },
                        label = { Text("+$delta ₽") }
                    )
                }
            }

            // Live Moscow Bonus Preview
            if (parsedAmount > 0.0 && liveRecommendation.bestProgram != null && !alreadyAppliedBonus) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Экономия в Москве: ~${FormatUtils.formatRub(liveRecommendation.estimatedSavingRub)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Лучший вариант: ${liveRecommendation.bestProgram.title}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }

            // Toggle: Did you already apply a bonus?
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable {
                        alreadyAppliedBonus = !alreadyAppliedBonus
                        if (alreadyAppliedBonus && selectedAppliedBonus == null) {
                            selectedAppliedBonus = liveRecommendation.bestProgram
                        }
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Бонус или скидка уже применены",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Зачтём в уже сэкономленные деньги",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = alreadyAppliedBonus,
                        onCheckedChange = { checked ->
                            alreadyAppliedBonus = checked
                            if (checked && selectedAppliedBonus == null) {
                                selectedAppliedBonus = liveRecommendation.bestProgram
                            }
                        },
                        modifier = Modifier.testTag("already_applied_bonus_switch")
                    )
                }
            }

            AnimatedVisibility(visible = alreadyAppliedBonus) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        categoryBonuses.forEach { prog ->
                            FilterChip(
                                selected = selectedAppliedBonus?.id == prog.id,
                                onClick = {
                                    selectedAppliedBonus = prog
                                    customSavedText = ""
                                },
                                label = { Text("${prog.title} (${prog.shortBadge})") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customSavedText,
                        onValueChange = { input ->
                            val filtered = input.filter { it.isDigit() || it == '.' || it == ',' }
                            if (filtered.length <= 8) {
                                customSavedText = filtered
                                if (filtered.isNotBlank()) selectedAppliedBonus = null
                            }
                        },
                        label = { Text("Или введите сэкономленную сумму вручную (₽)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Заметка (необязательно)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(4.dp))

            val canSave = parsedAmount > 0.0
            Button(
                onClick = {
                    val effectiveTitle = title.trim().ifBlank { selectedCategory.displayName }
                    val appliedProg = if (alreadyAppliedBonus) selectedAppliedBonus else null
                    val customSaved = if (alreadyAppliedBonus && appliedProg == null) {
                        customSavedText.replace(',', '.').toDoubleOrNull() ?: 0.0
                    } else null
                    onSave(
                        editingExpense?.id,
                        effectiveTitle,
                        parsedAmount,
                        selectedCategory,
                        appliedProg,
                        customSaved,
                        note
                    )
                    onDismiss()
                },
                enabled = canSave,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_expense_button")
            ) {
                Text(
                    text = if (editingExpense == null) "Добавить трату" else "Сохранить изменения",
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}
