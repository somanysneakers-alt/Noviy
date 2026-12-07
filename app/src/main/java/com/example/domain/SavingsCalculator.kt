package com.example.domain

import com.example.data.local.ExpenseEntity
import com.example.model.BonusUiItem
import com.example.model.CategorySummary
import com.example.model.ExpenseCategory
import com.example.model.MonthlySummary
import com.example.model.MoscowBonusProgram
import com.example.model.SavingsTip
import kotlin.math.min

object SavingsCalculator {

    data class DraftRecommendation(
        val bestProgram: MoscowBonusProgram?,
        val estimatedSavingRub: Double
    )

    fun recommendBonusForExpense(
        amount: Double,
        title: String,
        category: ExpenseCategory,
        enabledPrograms: List<MoscowBonusProgram>
    ): DraftRecommendation {
        if (amount <= 0.0 || enabledPrograms.isEmpty()) {
            return DraftRecommendation(null, 0.0)
        }
        val normalizedTitle = title.lowercase()
        val categoryMatches = enabledPrograms.filter { it.category == category }
        val keywordMatch = categoryMatches
            .filter { prog -> prog.keywords.any { kw -> normalizedTitle.contains(kw) } }
            .maxByOrNull { it.discountPercent }

        val bestProgram = keywordMatch
            ?: categoryMatches.maxByOrNull { it.discountPercent }
            ?: enabledPrograms.firstOrNull { it.category == ExpenseCategory.OTHER }

        val rawSaving = if (bestProgram != null) {
            val uncapped = amount * (bestProgram.discountPercent / 100.0)
            bestProgram.maxMonthlySavingRub?.let { min(uncapped, it) } ?: uncapped
        } else {
            0.0
        }
        return DraftRecommendation(bestProgram, rawSaving)
    }

    fun calculateMonthlySummary(
        yearMonth: Int,
        expenses: List<ExpenseEntity>,
        budgetLimit: Double,
        bonusesWithState: List<Pair<MoscowBonusProgram, Boolean>>
    ): MonthlySummary {
        val enabledPrograms = bonusesWithState.filter { it.second }.map { it.first }
        val totalSpent = expenses.sumOf { it.amount }
        val totalAlreadySaved = expenses.sumOf { it.savedAmount }

        val capRemainingByProgram = enabledPrograms
            .associate { it.id to (it.maxMonthlySavingRub ?: Double.MAX_VALUE) }
            .toMutableMap()

        // Deduct already used caps where an applied bonus matches
        for (expense in expenses) {
            val appliedId = expense.appliedBonusId ?: continue
            if (capRemainingByProgram.containsKey(appliedId)) {
                val rem = capRemainingByProgram[appliedId] ?: 0.0
                capRemainingByProgram[appliedId] = (rem - expense.savedAmount).coerceAtLeast(0.0)
            }
        }

        val potentialByCategory = mutableMapOf<ExpenseCategory, Double>()
        val spentByCategory = mutableMapOf<ExpenseCategory, Double>()
        val savedByCategory = mutableMapOf<ExpenseCategory, Double>()
        val countByCategory = mutableMapOf<ExpenseCategory, Int>()
        val savingByProgramId = mutableMapOf<String, Double>()

        for (expense in expenses) {
            val category = ExpenseCategory.fromName(expense.categoryName)
            spentByCategory[category] = (spentByCategory[category] ?: 0.0) + expense.amount
            savedByCategory[category] = (savedByCategory[category] ?: 0.0) + expense.savedAmount
            countByCategory[category] = (countByCategory[category] ?: 0) + 1

            if (expense.appliedBonusId == null && expense.savedAmount <= 0.0) {
                val rec = recommendBonusForExpense(
                    amount = expense.amount,
                    title = expense.title,
                    category = category,
                    enabledPrograms = enabledPrograms
                )
                val program = rec.bestProgram
                if (program != null && rec.estimatedSavingRub > 0.0) {
                    val capLeft = capRemainingByProgram[program.id] ?: Double.MAX_VALUE
                    val allowedSaving = min(rec.estimatedSavingRub, capLeft)
                    if (allowedSaving > 0.0) {
                        capRemainingByProgram[program.id] = capLeft - allowedSaving
                        potentialByCategory[category] =
                            (potentialByCategory[category] ?: 0.0) + allowedSaving
                        savingByProgramId[program.id] =
                            (savingByProgramId[program.id] ?: 0.0) + allowedSaving
                    }
                }
            } else if (expense.appliedBonusId != null) {
                savingByProgramId[expense.appliedBonusId] =
                    (savingByProgramId[expense.appliedBonusId] ?: 0.0) + expense.savedAmount
            }
        }

        val potentialAdditionalSaving = potentialByCategory.values.sum()
        val subscriptionFees = enabledPrograms.sumOf { it.monthlyFeeRub }
        val grossBenefit = totalAlreadySaved + potentialAdditionalSaving
        val netMonthlyBenefit = (grossBenefit - subscriptionFees).coerceAtLeast(0.0)

        val categorySummaries = ExpenseCategory.entries.mapNotNull { cat ->
            val spent = spentByCategory[cat] ?: 0.0
            val saved = savedByCategory[cat] ?: 0.0
            val potential = potentialByCategory[cat] ?: 0.0
            val count = countByCategory[cat] ?: 0
            if (count == 0 && spent == 0.0) {
                null
            } else {
                CategorySummary(
                    category = cat,
                    spent = spent,
                    alreadySaved = saved,
                    potentialSaving = potential,
                    expenseCount = count,
                    shareFraction = if (totalSpent > 0.0) (spent / totalSpent).toFloat() else 0f
                )
            }
        }.sortedByDescending { it.spent }

        val tips = buildMoscowTips(
            expenses = expenses,
            spentByCategory = spentByCategory,
            potentialByCategory = potentialByCategory,
            bonusesWithState = bonusesWithState
        )

        return MonthlySummary(
            yearMonth = yearMonth,
            totalSpent = totalSpent,
            budgetLimit = budgetLimit,
            totalAlreadySaved = totalAlreadySaved,
            potentialAdditionalSaving = potentialAdditionalSaving,
            subscriptionFees = subscriptionFees,
            netMonthlyBenefit = netMonthlyBenefit,
            yearlyProjectedSaving = netMonthlyBenefit * 12.0,
            categorySummaries = categorySummaries,
            tips = tips
        )
    }

    fun calculateBonusUiItems(
        expenses: List<ExpenseEntity>,
        bonusesWithState: List<Pair<MoscowBonusProgram, Boolean>>
    ): List<BonusUiItem> {
        val spentByCategory = expenses.groupBy { ExpenseCategory.fromName(it.categoryName) }
            .mapValues { entry -> entry.value.sumOf { it.amount } }
        val totalAll = expenses.sumOf { it.amount }

        return bonusesWithState.map { (program, enabled) ->
            val relevantSpend = if (program.category == ExpenseCategory.OTHER) {
                totalAll
            } else {
                spentByCategory[program.category] ?: 0.0
            }
            val rawEstimate = relevantSpend * (program.discountPercent / 100.0)
            val capped = program.maxMonthlySavingRub?.let { min(rawEstimate, it) } ?: rawEstimate
            BonusUiItem(
                program = program,
                isEnabled = enabled,
                estimatedMonthlySaving = capped
            )
        }
    }

    private fun buildMoscowTips(
        expenses: List<ExpenseEntity>,
        spentByCategory: Map<ExpenseCategory, Double>,
        potentialByCategory: Map<ExpenseCategory, Double>,
        bonusesWithState: List<Pair<MoscowBonusProgram, Boolean>>
    ): List<SavingsTip> {
        val tips = mutableListOf<SavingsTip>()

        // 1. Biggest category potential savings
        val topCategoryEntry = potentialByCategory.maxByOrNull { it.value }
        if (topCategoryEntry != null && topCategoryEntry.value >= 50.0) {
            val cat = topCategoryEntry.key
            val bestProgram = bonusesWithState
                .filter { it.second && it.first.category == cat }
                .maxByOrNull { it.first.discountPercent }
                ?.first
            if (bestProgram != null) {
                tips.add(
                    SavingsTip(
                        title = "Больше всего экономии: ${cat.displayName}",
                        detail = "Применяйте «${bestProgram.title}» для покупок без скидки — это вернёт ещё до ${kotlin.math.round(topCategoryEntry.value).toInt()} ₽ за месяц.",
                        estimatedSavingRub = topCategoryEntry.value,
                        category = cat
                    )
                )
            }
        }

        // 2. Check disabled high-impact Moscow programs where user has actual spending
        for ((program, enabled) in bonusesWithState) {
            if (!enabled) {
                val spendInCat = spentByCategory[program.category] ?: 0.0
                if (spendInCat > 0.0) {
                    val potential = (spendInCat * program.discountPercent / 100.0)
                        .let { program.maxMonthlySavingRub?.let { cap -> min(it, cap) } ?: it }
                    val net = potential - program.monthlyFeeRub
                    if (net > 100.0) {
                        tips.add(
                            SavingsTip(
                                title = "Подключите «${program.title}»",
                                detail = if (program.monthlyFeeRub > 0.0) {
                                    "При ваших тратах в категории «${program.category.displayName}» чистая выгода после подписки составит ~${kotlin.math.round(net).toInt()} ₽/мес."
                                } else {
                                    "Бесплатная программа для Москвы даст ~${kotlin.math.round(net).toInt()} ₽ выгоды в этом месяце."
                                },
                                estimatedSavingRub = net,
                                category = program.category
                            )
                        )
                    }
                }
            }
        }

        // 3. Transport Troika tip if transport spending exists
        val transportSpent = spentByCategory[ExpenseCategory.TRANSPORT] ?: 0.0
        if (transportSpent >= 2800.0 && expenses.any { ExpenseCategory.fromName(it.categoryName) == ExpenseCategory.TRANSPORT }) {
            tips.add(
                SavingsTip(
                    title = "Проверьте безлимит «Единый 30 дней»",
                    detail = "При тратах на транспорт от 3 000 ₽/мес абонемент на Тройке может быть выгоднее разовых списаний (особенно при ≥54 поездках).",
                    estimatedSavingRub = (transportSpent * 0.12),
                    category = ExpenseCategory.TRANSPORT
                )
            )
        }

        return tips.take(3)
    }
}
