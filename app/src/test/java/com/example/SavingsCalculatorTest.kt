package com.example

import com.example.data.MoscowDiscountCatalog
import com.example.data.local.ExpenseEntity
import com.example.domain.SavingsCalculator
import com.example.model.ExpenseCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavingsCalculatorTest {

    @Test
    fun calculatesMonthlySpendingAndMoscowBonusSavings() {
        val bonuses = MoscowDiscountCatalog.programs.map { it to it.defaultEnabled }
        val expenses = listOf(
            ExpenseEntity(
                id = 1,
                title = "Метро (Тройка)",
                amount = 2000.0,
                categoryName = ExpenseCategory.TRANSPORT.name,
                timestamp = 1700000000000L,
                yearMonth = 202612,
                appliedBonusId = null,
                savedAmount = 0.0
            ),
            ExpenseEntity(
                id = 2,
                title = "ВкусВилл",
                amount = 4000.0,
                categoryName = ExpenseCategory.GROCERIES.name,
                timestamp = 1700000001000L,
                yearMonth = 202612,
                appliedBonusId = "msk_vkusvill_fav",
                appliedBonusTitle = "ВкусВилл — «Любимый продукт» + скидка 10%",
                savedAmount = 600.0
            )
        )

        val summary = SavingsCalculator.calculateMonthlySummary(
            yearMonth = 202612,
            expenses = expenses,
            budgetLimit = 60_000.0,
            bonusesWithState = bonuses
        )

        assertEquals(6000.0, summary.totalSpent, 0.01)
        assertEquals(600.0, summary.totalAlreadySaved, 0.01)
        // Troika is 18.5% on 2000 = 370
        assertEquals(370.0, summary.potentialAdditionalSaving, 0.01)
        assertTrue(summary.yearlyProjectedSaving > 11000.0)
    }
}
