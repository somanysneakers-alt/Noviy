package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MosBudgetDao {
    @Query("SELECT * FROM expenses WHERE yearMonth = :yearMonth ORDER BY timestamp DESC, id DESC")
    fun observeExpensesForMonth(yearMonth: Int): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses ORDER BY timestamp DESC, id DESC")
    fun observeAllExpenses(): Flow<List<ExpenseEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpense(expense: ExpenseEntity): Long

    @Update
    suspend fun updateExpense(expense: ExpenseEntity)

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun deleteExpenseById(id: Long)

    @Query("SELECT * FROM bonus_states")
    fun observeBonusStates(): Flow<List<BonusStateEntity>>

    @Query("SELECT COUNT(*) FROM bonus_states")
    suspend fun getBonusStateCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBonusState(state: BonusStateEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBonusStatesIfMissing(states: List<BonusStateEntity>)

    @Query("DELETE FROM bonus_states WHERE id = :id AND isCustom = 1")
    suspend fun deleteCustomBonus(id: String)

    @Query("SELECT * FROM monthly_budgets WHERE yearMonth = :yearMonth LIMIT 1")
    fun observeBudgetForMonth(yearMonth: Int): Flow<MonthlyBudgetEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMonthlyBudget(budget: MonthlyBudgetEntity)
}
