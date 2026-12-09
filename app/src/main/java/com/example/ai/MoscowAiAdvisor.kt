package com.example.ai

import android.util.Log
import com.example.model.BonusUiItem
import com.example.model.MonthlySummary
import com.example.util.FormatUtils
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume

private const val TAG = "MoscowAiAdvisor"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

sealed interface AiAdvisorUiState {
    data object Idle : AiAdvisorUiState
    data object Loading : AiAdvisorUiState
    data class Streaming(val text: String) : AiAdvisorUiState
    data class Success(val text: String) : AiAdvisorUiState
    data class Error(val message: String) : AiAdvisorUiState
}

class MoscowAiAdvisor {

    private val systemPrompt = content {
        text(
            """
            Ты — практичный финансовый советник по личным расходам и экономии в Москве.
            Отвечай кратко, структурировано и по делу на русском языке (используй маркированные списки, без воды).
            Учитывай московские программы: карта «Тройка», абонементы «Единый», СБП и биометрия в метро и МЦД,
            «Активный гражданин» и «Миллион призов», Московская музейная неделя, Карта москвича,
            программы сетей (ВкусВилл, Х5 Клуб / Пакет, СберПрайм, Яндекс Плюс, Ozon/WB кошельки) и банковский кешбэк.
            Опирайся на фактические цифры пользователя, переданные в запросе. Не придумывай несуществующие траты.
            """.trimIndent()
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = systemPrompt
        )

    private val primaryModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun streamSavingsAdvice(
        summary: MonthlySummary,
        bonusItems: List<BonusUiItem>,
        userQuestion: String?,
        onStateChange: (AiAdvisorUiState) -> Unit
    ) {
        val prompt = buildPrompt(summary, bonusItems, userQuestion)
        try {
            val fullText = runWithFallback { model ->
                onStateChange(AiAdvisorUiState.Loading)
                val accumulated = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onStateChange(AiAdvisorUiState.Streaming(accumulated.toString()))
                    }
                }
                accumulated.toString()
            }
            if (fullText.isNotBlank()) {
                onStateChange(AiAdvisorUiState.Success(fullText))
            } else {
                onStateChange(AiAdvisorUiState.Error("ИИ вернул пустой ответ. Попробуйте ещё раз."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI advice timed out after fallback attempt", e)
            onStateChange(
                AiAdvisorUiState.Error("Превышено время ожидания ответа от ИИ. Попробуйте снова.")
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI advice generation failed", e)
            val raw = listOfNotNull(e.localizedMessage, e.cause?.localizedMessage)
                .distinct()
                .joinToString(" | ")
            val hint = when {
                raw.contains("Default FirebaseApp is not initialized", ignoreCase = true) ->
                    "Firebase не инициализирован: отсутствует app/google-services.json."
                raw.contains("location", ignoreCase = true) || raw.contains("region", ignoreCase = true) || raw.contains("country", ignoreCase = true) ->
                    "Сервис Gemini недоступен для текущего региона/IP (проверьте VPN)."
                raw.contains("App Check", ignoreCase = true) || raw.contains("403") ->
                    "Ошибка доступа или App Check (HTTP 403)."
                else -> "Не удалось получить ответ от Gemini AI."
            }
            val appCheckProbe = probeAppCheckStatus()
            val debugSecret = AppCheckDiagnostics.readLocalDebugSecret()
            val details = buildString {
                append(hint)
                if (raw.isNotBlank()) {
                    append("\n\nДетали: ")
                    append(raw)
                }
                append("\nAppCheck: ")
                append(AppCheckDiagnostics.status)
                append(" | ")
                append(appCheckProbe)
                AppCheckDiagnostics.firstProbe?.let { first ->
                    append("\nFirstProbe: ")
                    append(first)
                }
                if (debugSecret != null) {
                    append("\n\nDebug-токен этого телефона (вставьте в Firebase Console → App Check → Apps → ⋮ → Manage debug tokens):\n")
                    append(debugSecret)
                }
            }
            onStateChange(AiAdvisorUiState.Error(details))
        }
    }

    private suspend fun probeAppCheckStatus(): String =
        suspendCancellableCoroutine { cont ->
            try {
                FirebaseAppCheck.getInstance().getAppCheckToken(false)
                    .addOnSuccessListener { token ->
                        if (cont.isActive) {
                            cont.resume("token_ok(len=${token.token.length})")
                        }
                    }
                    .addOnFailureListener { err ->
                        if (cont.isActive) {
                            cont.resume("token_err(${err.javaClass.simpleName}: ${err.message})")
                        }
                    }
            } catch (t: Throwable) {
                if (cont.isActive) {
                    cont.resume("probe_err(${t.message})")
                }
            }
        }

    private fun buildPrompt(
        summary: MonthlySummary,
        bonusItems: List<BonusUiItem>,
        userQuestion: String?
    ): String {
        val monthTitle = FormatUtils.formatMonthTitle(summary.yearMonth)
        val categoriesBlock = if (summary.categorySummaries.isEmpty()) {
            "Траты за этот месяц ещё не добавлены."
        } else {
            summary.categorySummaries.joinToString("\n") { cat ->
                "- ${cat.category.displayName}: потрачено ${FormatUtils.formatRub(cat.spent)}, " +
                    "уже сэкономлено ${FormatUtils.formatRub(cat.alreadySaved)}, " +
                    "расчётный потенциал ${FormatUtils.formatRub(cat.potentialSaving)}"
            }
        }
        val activeBonuses = bonusItems.filter { it.isEnabled }
            .joinToString(", ") { it.program.title }
            .ifBlank { "нет активных программ" }

        val question = userQuestion?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Проанализируй мои траты за месяц в Москве и дай 3–5 конкретных рекомендаций, как сэкономить больше с помощью московских скидок, бонусов, «Тройки», городских баллов и банковского кешбэка."

        return """
            Месяц: $monthTitle
            Лимит бюджета: ${FormatUtils.formatRub(summary.budgetLimit)}
            Потрачено: ${FormatUtils.formatRub(summary.totalSpent)}
            Уже сэкономлено: ${FormatUtils.formatRub(summary.totalAlreadySaved)}
            Потенциал доп. экономии по активным бонусам: ${FormatUtils.formatRub(summary.potentialAdditionalSaving)}
            Включённые программы Москвы: $activeBonuses

            Разбивка по категориям:
            $categoriesBlock

            Запрос пользователя: $question
        """.trimIndent()
    }
}
