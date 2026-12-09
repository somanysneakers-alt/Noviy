package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.MoscowDiscountCatalog
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.model.BonusKind
import com.example.model.BonusStateRecord
import com.example.model.ExpenseCategory
import com.example.model.ExpenseEntity
import com.example.model.MoscowBonusProgram
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale

class MosBudgetRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Требуется вход через Google для работы с базой данных.")
        if (expectedUserId != null) {
            check(uid == expectedUserId) { "Пользователь изменился; операция отменена." }
        }
        return uid
    }

    suspend fun ensureDefaultBonusesSeeded(userId: String): Result<Unit> {
        val collectionPath = "users/$userId/bonus_states"
        return try {
            val uid = requireUserId(userId)
            val bonusCollection = db.collection("users").document(uid).collection("bonus_states")
            val existingSnapshot = bonusCollection.get().await()
            val existingIds = existingSnapshot.documents.map { it.id }.toSet()
            val missingPrograms = MoscowDiscountCatalog.programs.filter { it.id !in existingIds }
            if (missingPrograms.isNotEmpty()) {
                val batch = db.batch()
                missingPrograms.forEach { program ->
                    val docRef = bonusCollection.document(program.id)
                    batch.set(
                        docRef,
                        mapOf(
                            "userId" to uid,
                            "enabled" to program.defaultEnabled,
                            "custom" to false,
                            "title" to "",
                            "partner" to "",
                            "categoryName" to "",
                            "discountPercent" to 0.0,
                            "monthlyFeeRub" to 0.0,
                            "description" to "",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, collectionPath)
            Result.failure(e)
        }
    }

    fun observeExpensesForMonth(userId: String, yearMonth: Int): Flow<List<ExpenseEntity>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/expenses"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("expenses")
                .whereEqualTo("yearMonth", yearMonth.toLong())
                .snapshots()
                .map { snapshot ->
                    snapshot.documents
                        .mapNotNull { doc ->
                            doc.toObject(
                                ExpenseEntity::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                        }
                        .sortedByDescending { it.timestamp }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeBudgetForMonth(userId: String, yearMonth: Int): Flow<Double> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/monthly_budgets/$yearMonth"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("monthly_budgets")
                .document(yearMonth.toString())
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        (snapshot.get("limitRub") as? Number)?.toDouble()
                            ?: DEFAULT_MONTHLY_BUDGET_RUB
                    } else {
                        DEFAULT_MONTHLY_BUDGET_RUB
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeBonusesWithState(userId: String): Flow<List<Pair<MoscowBonusProgram, Boolean>>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/bonus_states"
        emitAll(
            db.collection("users")
                .document(uid)
                .collection("bonus_states")
                .snapshots()
                .map { snapshot ->
                    val states = snapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            BonusStateRecord::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }
                    val stateMap = states.associateBy { it.id }
                    val catalogItems = MoscowDiscountCatalog.programs.map { program ->
                        val enabled = stateMap[program.id]?.enabled ?: program.defaultEnabled
                        program to enabled
                    }
                    val customItems = states.filter { it.custom }.map { custom ->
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
                        program to custom.enabled
                    }
                    customItems + catalogItems
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addExpense(
        userId: String,
        title: String,
        amount: Double,
        category: ExpenseCategory,
        timestamp: Long,
        yearMonth: Int,
        appliedBonusId: String?,
        appliedBonusTitle: String?,
        savedAmount: Double,
        note: String
    ): Result<Unit> {
        var docPath = "users/$userId/expenses"
        return try {
            val uid = requireUserId(userId)
            val cleanTitle = title.trim().take(120)
            require(cleanTitle.isNotEmpty()) { "Название траты не может быть пустым." }
            require(amount > 0.0 && amount <= MAX_AMOUNT_RUB) { "Некорректная сумма траты." }
            require(savedAmount in 0.0..MAX_AMOUNT_RUB) { "Некорректная сумма экономии." }
            require(yearMonth in 200001..299912) { "Некорректный месяц." }
            val cleanNote = note.trim().take(300)
            val cleanBonusId = appliedBonusId?.trim()?.take(100)?.takeIf { it.isNotEmpty() }
            val cleanBonusTitle = appliedBonusTitle?.trim()?.take(150)?.takeIf { it.isNotEmpty() }

            val docRef = db.collection("users").document(uid).collection("expenses").document()
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "amount" to amount,
                "categoryName" to category.name,
                "timestamp" to timestamp.coerceAtLeast(0L),
                "yearMonth" to yearMonth.toLong(),
                "appliedBonusId" to cleanBonusId,
                "appliedBonusTitle" to cleanBonusTitle,
                "savedAmount" to savedAmount,
                "note" to cleanNote,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateExpense(
        userId: String,
        expenseId: String,
        title: String,
        amount: Double,
        category: ExpenseCategory,
        timestamp: Long,
        yearMonth: Int,
        appliedBonusId: String?,
        appliedBonusTitle: String?,
        savedAmount: Double,
        note: String
    ): Result<Unit> {
        val docPath = "users/$userId/expenses/$expenseId"
        return try {
            val uid = requireUserId(userId)
            require(expenseId.isNotBlank()) { "Не указан идентификатор траты." }
            val cleanTitle = title.trim().take(120)
            require(cleanTitle.isNotEmpty()) { "Название траты не может быть пустым." }
            require(amount > 0.0 && amount <= MAX_AMOUNT_RUB) { "Некорректная сумма траты." }
            require(savedAmount in 0.0..MAX_AMOUNT_RUB) { "Некорректная сумма экономии." }
            require(yearMonth in 200001..299912) { "Некорректный месяц." }
            val cleanNote = note.trim().take(300)
            val cleanBonusId = appliedBonusId?.trim()?.take(100)?.takeIf { it.isNotEmpty() }
            val cleanBonusTitle = appliedBonusTitle?.trim()?.take(150)?.takeIf { it.isNotEmpty() }

            val docRef = db.collection("users").document(uid)
                .collection("expenses").document(expenseId)

            val updates = mapOf<String, Any>(
                "title" to cleanTitle,
                "amount" to amount,
                "categoryName" to category.name,
                "timestamp" to timestamp.coerceAtLeast(0L),
                "yearMonth" to yearMonth.toLong(),
                "appliedBonusId" to (cleanBonusId ?: FieldValue.delete()),
                "appliedBonusTitle" to (cleanBonusTitle ?: FieldValue.delete()),
                "savedAmount" to savedAmount,
                "note" to cleanNote,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteExpense(userId: String, expenseId: String): Result<Unit> {
        val docPath = "users/$userId/expenses/$expenseId"
        return try {
            val uid = requireUserId(userId)
            require(expenseId.isNotBlank()) { "Не указан идентификатор траты." }
            db.collection("users").document(uid)
                .collection("expenses").document(expenseId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleCatalogOrCustomBonus(
        userId: String,
        program: MoscowBonusProgram,
        enabled: Boolean
    ): Result<Unit> {
        val docPath = "users/$userId/bonus_states/${program.id}"
        return try {
            val uid = requireUserId(userId)
            require(program.id.isNotBlank()) { "Не указан идентификатор бонуса." }
            val docRef = db.collection("users").document(uid)
                .collection("bonus_states").document(program.id)

            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "enabled" to enabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "enabled" to enabled,
                    "custom" to program.isCustom,
                    "title" to if (program.isCustom) program.title.take(120) else "",
                    "partner" to if (program.isCustom) program.partner.take(120) else "",
                    "categoryName" to if (program.isCustom) program.category.name else "",
                    "discountPercent" to if (program.isCustom) program.discountPercent else 0.0,
                    "maxMonthlySavingRub" to if (program.isCustom) program.maxMonthlySavingRub else null,
                    "monthlyFeeRub" to if (program.isCustom) program.monthlyFeeRub else 0.0,
                    "description" to if (program.isCustom) program.description.take(400) else "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addCustomBonus(
        userId: String,
        title: String,
        partner: String,
        category: ExpenseCategory,
        discountPercent: Double,
        maxMonthlySavingRub: Double?,
        description: String
    ): Result<Unit> {
        val id = "custom_${System.currentTimeMillis()}"
        val docPath = "users/$userId/bonus_states/$id"
        return try {
            val uid = requireUserId(userId)
            val cleanTitle = title.trim().take(120)
            require(cleanTitle.isNotEmpty()) { "Название бонуса не может быть пустым." }
            val cleanPartner = partner.trim().take(120)
            val cleanDescription = description.trim().take(400)
            val cleanDiscount = discountPercent.coerceIn(0.5, 90.0)
            val cleanCap = maxMonthlySavingRub?.coerceIn(0.0, 10_000_000.0)

            val payload = mapOf(
                "userId" to uid,
                "enabled" to true,
                "custom" to true,
                "title" to cleanTitle,
                "partner" to cleanPartner,
                "categoryName" to category.name,
                "discountPercent" to cleanDiscount,
                "maxMonthlySavingRub" to cleanCap,
                "monthlyFeeRub" to 0.0,
                "description" to cleanDescription,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            db.collection("users").document(uid)
                .collection("bonus_states").document(id)
                .set(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCustomBonus(userId: String, id: String): Result<Unit> {
        val docPath = "users/$userId/bonus_states/$id"
        return try {
            val uid = requireUserId(userId)
            require(id.isNotBlank()) { "Не указан идентификатор бонуса." }
            db.collection("users").document(uid)
                .collection("bonus_states").document(id)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateMonthlyBudget(userId: String, yearMonth: Int, limitRub: Double): Result<Unit> {
        val docPath = "users/$userId/monthly_budgets/$yearMonth"
        return try {
            val uid = requireUserId(userId)
            require(yearMonth in 200001..299912) { "Некорректный месяц." }
            require(limitRub > 0.0 && limitRub <= MAX_AMOUNT_RUB) { "Некорректный лимит бюджета." }

            val docRef = db.collection("users").document(uid)
                .collection("monthly_budgets").document(yearMonth.toString())

            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "limitRub" to limitRub,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "yearMonth" to yearMonth.toLong(),
                        "limitRub" to limitRub,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private fun formatPercent(value: Double): String =
        if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)

    companion object {
        const val DEFAULT_MONTHLY_BUDGET_RUB = 60_000.0
        private const val MAX_AMOUNT_RUB = 100_000_000.0
    }
}
