package com.example.ai

import android.util.Log
import com.example.model.BonusUiItem
import com.example.model.ExpenseCategory
import com.example.model.MonthlySummary
import com.example.util.FormatUtils
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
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
import org.json.JSONArray
import kotlin.coroutines.resume

private const val TAG = "MoscowAiAdvisor"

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

data class DiscoveredDiscount(
    val title: String,
    val partner: String,
    val category: ExpenseCategory,
    val discountPercent: Double,
    val maxMonthlySavingRub: Double?,
    val description: String
) {
    val uniqueKey: String get() = "${title.trim().lowercase()}|${partner.trim().lowercase()}"
}

data class DiscountSourceLink(
    val title: String,
    val url: String,
    val domain: String
)

sealed interface AiAdvisorUiState {
    data object Idle : AiAdvisorUiState
    data object Loading : AiAdvisorUiState
    data class Streaming(val text: String) : AiAdvisorUiState
    data class Success(
        val text: String,
        val discounts: List<DiscoveredDiscount> = emptyList(),
        val sources: List<DiscountSourceLink> = emptyList(),
        val usedLiveSearch: Boolean = false
    ) : AiAdvisorUiState
    data class Error(val message: String) : AiAdvisorUiState
}

private data class ModelAttemptResult(
    val rawText: String,
    val sources: List<DiscountSourceLink>,
    val usedLiveSearch: Boolean
)

class MoscowAiAdvisor {

    private fun buildSystemPrompt(enableGoogleSearch: Boolean) = content {
        val searchLine = if (enableGoogleSearch) {
            "Всегда используй доступный поиск Google (Google Search), чтобы находить актуальные скидки, акции, повышенный кешбэк банков, промокоды, подписки и программы лояльности:"
        } else {
            "Подбери и предложи ВСЕ актуальные программы лояльности, категории повышенного кешбэка банков, подписки, городские бонусы и способы экономии (не выдумывай одноразовые промокоды, если не уверен в их сроке действия):"
        }
        text(
            """
            Ты — ИИ-поисковик скидок и финансовый советник по личным расходам и экономии в Москве и РФ.
            $searchLine
            — транспорт Москвы («Тройка», СБП/биометрия в метро и МЦД, Яндекс Go/Плюс, каршеринг),
            — супермаркеты и доставка (ВкусВилл, Пятёрочка/Перекрёсток Х5 Клуб и Пакет, Самокат, Купер, Лента, Магнит, Ашан),
            — банки и кешбэк (Т-Банк, Альфа-Банк, Сбер/СберПрайм, ВТБ, Яндекс Пэй, Ozon Банк),
            — маркетплейсы (Ozon, Wildberries, Яндекс Маркет), аптеки (Горздрав, Столички, 36,6, ЕАптека),
            — кафе/кофейни, развлечения/музеи и городские программы («Миллион призов», Активный гражданин, Карта москвича).

            Правила ответа:
            1. Отвечай кратко, структурировано и по делу на русском языке (маркированные списки с процентами, лимитами и условиями).
            2. Предлагай и ищи ВСЕ подходящие скидки (и те, что подходят под траты пользователя, и новые выгодные акции, которых у него ещё нет).
            3. В самом конце ответа ОБЯЗАТЕЛЬНО добавь блок для импорта в приложение в точном формате:
               <discounts>[{"title":"...","partner":"...","category":"GROCERIES","discountPercent":10,"maxMonthlySavingRub":2000,"description":"..."}]</discounts>
               где category — строго одно из: TRANSPORT, GROCERIES, CAFES, PHARMACY, ENTERTAINMENT, UTILITIES, SHOPPING, OTHER;
               discountPercent — число от 0.5 до 90; maxMonthlySavingRub — число или null; предложи 4–8 конкретных скидок.
            """.trimIndent()
        )
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        enableGoogleSearch: Boolean
    ): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
                maxOutputTokens = 4096
            },
            tools = if (enableGoogleSearch) listOf(Tool.googleSearch()) else null,
            systemInstruction = buildSystemPrompt(enableGoogleSearch)
        )

    private val primarySearchModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW, enableGoogleSearch = true)
    }

    private val fallbackSearchModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL, enableGoogleSearch = true)
    }

    private val primaryNoSearchModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW, enableGoogleSearch = false)
    }

    private val fallbackNoSearchModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL, enableGoogleSearch = false)
    }

    private fun isQuotaFailure(e: Exception): Boolean {
        if (e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || Regex("\\b(?:401|403)\\b").containsMatchIn(msg)) return false
            return Regex("\\b429\\b").containsMatchIn(msg) ||
                "quota" in msg ||
                "resource exhausted" in msg ||
                "resource_exhausted" in msg ||
                "rate limit" in msg ||
                "too many requests" in msg
        }
        return false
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

    private fun isSearchToolUnsupported(e: Exception): Boolean {
        if (e !is ServerException) return false
        val msg = e.message.orEmpty().lowercase()
        if ("app check" in msg || Regex("\\b(?:401|403)\\b").containsMatchIn(msg)) return false
        return Regex("\\b400\\b").containsMatchIn(msg) &&
            ("google_search" in msg || "googlesearch" in msg || "search" in msg || "tool" in msg || "grounding" in msg)
    }

    private suspend fun runNoSearchFailover(
        block: suspend (GenerativeModel, Boolean) -> ModelAttemptResult
    ): ModelAttemptResult {
        try {
            return withTimeout(22_000L) { block(primaryNoSearchModel, false) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary non-search model timed out; falling back to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary non-search model failed transiently; falling back to flash-lite", e)
        }
        return withTimeout(25_000L) { block(fallbackNoSearchModel, false) }
    }

    private suspend fun runWithFallback(
        block: suspend (GenerativeModel, Boolean) -> ModelAttemptResult
    ): ModelAttemptResult {
        try {
            return withTimeout(18_000L) { block(primarySearchModel, true) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary search model timed out after 18000ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isSearchToolUnsupported(e) || isQuotaFailure(e)) {
                Log.w(TAG, "Google Search grounding unavailable or quota-limited; falling back to standard Gemini models", e)
                return runNoSearchFailover(block)
            }
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary search model hit transient error; falling back", e)
        }

        return try {
            withTimeout(20_000L) { block(fallbackSearchModel, true) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isSearchToolUnsupported(e) || isQuotaFailure(e)) {
                Log.w(TAG, "Fallback search model unavailable/quota-limited; falling back to non-search flash-lite", e)
                withTimeout(20_000L) { block(fallbackNoSearchModel, false) }
            } else {
                throw e
            }
        }
    }

    suspend fun streamSavingsAdvice(
        summary: MonthlySummary,
        bonusItems: List<BonusUiItem>,
        userQuestion: String?,
        onStateChange: (AiAdvisorUiState) -> Unit
    ) {
        val prompt = buildPrompt(summary, bonusItems, userQuestion)
        try {
            val result = runWithFallback { model, isLiveSearch ->
                onStateChange(AiAdvisorUiState.Loading)
                val accumulated = StringBuilder()
                val sourceMap = LinkedHashMap<String, DiscountSourceLink>()
                model.generateContentStream(prompt).collect { chunk ->
                    chunk.candidates.firstOrNull()?.groundingMetadata?.groundingChunks?.forEach { gChunk ->
                        val web = gChunk.web
                        val rawUrl = web?.uri?.trim().orEmpty()
                        if ((rawUrl.startsWith("https://") || rawUrl.startsWith("http://")) &&
                            !sourceMap.containsKey(rawUrl)
                        ) {
                            sourceMap[rawUrl] = DiscountSourceLink(
                                title = web?.title?.trim()?.takeIf { it.isNotEmpty() }
                                    ?: web?.domain?.trim()?.takeIf { it.isNotEmpty() }
                                    ?: "Источник",
                                url = rawUrl,
                                domain = web?.domain?.trim().orEmpty()
                            )
                        }
                    }
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        val visible = stripDiscountsBlockForStreaming(accumulated.toString())
                        if (visible.isNotBlank()) {
                            onStateChange(AiAdvisorUiState.Streaming(visible))
                        }
                    }
                }
                ModelAttemptResult(
                    rawText = accumulated.toString(),
                    sources = sourceMap.values.take(8).toList(),
                    usedLiveSearch = isLiveSearch
                )
            }

            val rawFullText = result.rawText
            val sources = result.sources
            val parsedDiscounts = parseDiscoveredDiscounts(rawFullText)
            val cleanText = stripDiscountsBlockFinal(rawFullText)

            if (cleanText.isNotBlank() || parsedDiscounts.isNotEmpty()) {
                onStateChange(
                    AiAdvisorUiState.Success(
                        text = cleanText.ifBlank { "Найдены актуальные скидки и акции ниже:" },
                        discounts = parsedDiscounts,
                        sources = sources,
                        usedLiveSearch = result.usedLiveSearch
                    )
                )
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
                e is QuotaExceededException || raw.contains("quota", ignoreCase = true) || raw.contains("429") ->
                    "Превышена бесплатная квота Gemini API в проекте Firebase. Подождите 1 минуту или проверьте лимиты и биллинг в Google AI Studio (https://ai.dev/rate-limit)."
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
                if (debugSecret != null && !appCheckProbe.startsWith("token_ok")) {
                    append("\n\nDebug-токен этого телефона (вставьте в Firebase Console → App Check → Apps → ⋮ → Manage debug tokens, затем полностью перезапустите приложение):\n")
                    append(debugSecret)
                }
            }
            onStateChange(AiAdvisorUiState.Error(details))
        }
    }

    private fun stripDiscountsBlockForStreaming(raw: String): String {
        val tagIndex = raw.indexOf("<discounts>", ignoreCase = true)
        val withoutFullOrOpenTag = if (tagIndex >= 0) raw.substring(0, tagIndex) else raw
        // Also hide partial opening tag like "<disc" at the very tail while streaming
        val lastLt = withoutFullOrOpenTag.lastIndexOf('<')
        val clean = if (lastLt >= 0 && "<discounts>".startsWith(withoutFullOrOpenTag.substring(lastLt), ignoreCase = true)) {
            withoutFullOrOpenTag.substring(0, lastLt)
        } else {
            withoutFullOrOpenTag
        }
        return clean.trimEnd()
    }

    private fun stripDiscountsBlockFinal(raw: String): String {
        val regex = Regex("<discounts>[\\s\\S]*?(?:</discounts>|$)", RegexOption.IGNORE_CASE)
        return raw.replace(regex, "").trim()
    }

    private fun parseDiscoveredDiscounts(raw: String): List<DiscoveredDiscount> {
        val match = Regex("<discounts>([\\s\\S]*?)</discounts>", RegexOption.IGNORE_CASE).find(raw)
            ?: return emptyList()
        var jsonPayload = match.groupValues[1].trim()
        if (jsonPayload.startsWith("```")) {
            jsonPayload = jsonPayload
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        }
        val arrayStart = jsonPayload.indexOf('[')
        val arrayEnd = jsonPayload.lastIndexOf(']')
        if (arrayStart < 0 || arrayEnd <= arrayStart) return emptyList()
        val arrayText = jsonPayload.substring(arrayStart, arrayEnd + 1)

        return try {
            val arr = JSONArray(arrayText)
            val list = mutableListOf<DiscoveredDiscount>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title", "").trim().take(120)
                if (title.isEmpty()) continue
                val partner = obj.optString("partner", "").trim().take(120)
                val catName = obj.optString("category", ExpenseCategory.OTHER.name).trim().uppercase()
                val category = ExpenseCategory.fromName(catName)
                val percent = obj.optDouble("discountPercent", 5.0)
                    .takeIf { !it.isNaN() && !it.isInfinite() }
                    ?.coerceIn(0.5, 90.0) ?: 5.0
                val maxSaving = if (obj.isNull("maxMonthlySavingRub")) {
                    null
                } else {
                    obj.optDouble("maxMonthlySavingRub", -1.0)
                        .takeIf { !it.isNaN() && !it.isInfinite() && it > 0.0 }
                        ?.coerceAtMost(10_000_000.0)
                }
                val description = obj.optString("description", "").trim().take(400)
                list.add(
                    DiscoveredDiscount(
                        title = title,
                        partner = partner.ifBlank { "Выгодное предложение" },
                        category = category,
                        discountPercent = percent,
                        maxMonthlySavingRub = maxSaving,
                        description = description
                    )
                )
            }
            list.distinctBy { it.uniqueKey }.take(10)
        } catch (e: Exception) {
            Log.w(TAG, "Could not parse <discounts> JSON block", e)
            emptyList()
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
            ?: "Найди через поиск и предложи ВСЕ актуальные скидки, акции, кешбэк-категории банков, промокоды супермаркетов, маркетплейсов, транспорта, кафе, аптек и городских программ в Москве на $monthTitle. Отметь лучшие варианты под мои траты и новые выгодные акции, которых у меня ещё нет."

        return """
            Текущий месяц: $monthTitle
            Лимит бюджета: ${FormatUtils.formatRub(summary.budgetLimit)}
            Потрачено: ${FormatUtils.formatRub(summary.totalSpent)}
            Уже сэкономлено: ${FormatUtils.formatRub(summary.totalAlreadySaved)}
            Потенциал доп. экономии по активным бонусам: ${FormatUtils.formatRub(summary.potentialAdditionalSaving)}
            Уже подключённые программы пользователя: $activeBonuses

            Разбивка трат по категориям:
            $categoriesBlock

            Задача пользователя: $question
        """.trimIndent()
    }
}
