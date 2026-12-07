package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ExpenseEntity::class,
        BonusStateEntity::class,
        MonthlyBudgetEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MosBudgetDatabase : RoomDatabase() {
    abstract fun mosBudgetDao(): MosBudgetDao

    companion object {
        @Volatile
        private var INSTANCE: MosBudgetDatabase? = null

        fun getInstance(context: Context): MosBudgetDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MosBudgetDatabase::class.java,
                    "mos_budget.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
