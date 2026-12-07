package com.example.util

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object FormatUtils {
    private val ruLocale = Locale("ru", "RU")

    private val rubleFormatter: DecimalFormat by lazy {
        val symbols = DecimalFormatSymbols(ruLocale).apply {
            groupingSeparator = ' '
            decimalSeparator = ','
        }
        DecimalFormat("#,##0", symbols)
    }

    private val rubleDecimalFormatter: DecimalFormat by lazy {
        val symbols = DecimalFormatSymbols(ruLocale).apply {
            groupingSeparator = ' '
            decimalSeparator = ','
        }
        DecimalFormat("#,##0.##", symbols)
    }

    fun formatRub(amount: Double, showDecimalsIfNeeded: Boolean = false): String {
        val formatted = if (showDecimalsIfNeeded && amount % 1.0 != 0.0) {
            rubleDecimalFormatter.format(amount)
        } else {
            rubleFormatter.format(kotlin.math.round(amount))
        }
        return "$formatted ₽"
    }

    fun formatPercent(percent: Double): String {
        return if (percent % 1.0 == 0.0) {
            "${percent.toInt()}%"
        } else {
            String.format(ruLocale, "%.1f%%", percent)
        }
    }

    fun currentYearMonth(): Int {
        val cal = Calendar.getInstance()
        return cal.get(Calendar.YEAR) * 100 + (cal.get(Calendar.MONTH) + 1)
    }

    fun shiftYearMonth(yearMonth: Int, deltaMonths: Int): Int {
        val year = yearMonth / 100
        val monthIndex = (yearMonth % 100) - 1
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthIndex)
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, deltaMonths)
        }
        return cal.get(Calendar.YEAR) * 100 + (cal.get(Calendar.MONTH) + 1)
    }

    fun yearMonthFromTimestamp(timestamp: Long): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
        return cal.get(Calendar.YEAR) * 100 + (cal.get(Calendar.MONTH) + 1)
    }

    fun timestampForYearMonth(yearMonth: Int): Long {
        val now = Calendar.getInstance()
        val currentYm = currentYearMonth()
        if (yearMonth == currentYm) {
            return now.timeInMillis
        }
        val year = yearMonth / 100
        val monthIndex = (yearMonth % 100) - 1
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthIndex)
            val maxDay = getActualMaximum(Calendar.DAY_OF_MONTH)
            set(Calendar.DAY_OF_MONTH, now.get(Calendar.DAY_OF_MONTH).coerceAtMost(maxDay))
        }.timeInMillis
    }

    fun formatMonthTitle(yearMonth: Int): String {
        val months = listOf(
            "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
            "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
        )
        val year = yearMonth / 100
        val month = (yearMonth % 100).coerceIn(1, 12)
        return "${months[month - 1]} $year"
    }

    fun formatDayHeader(timestamp: Long): String {
        val today = Calendar.getInstance()
        val target = Calendar.getInstance().apply { timeInMillis = timestamp }
        val sameYear = today.get(Calendar.YEAR) == target.get(Calendar.YEAR)
        val todayDay = today.get(Calendar.DAY_OF_YEAR)
        val targetDay = target.get(Calendar.DAY_OF_YEAR)

        return when {
            sameYear && todayDay == targetDay -> "Сегодня"
            sameYear && todayDay - 1 == targetDay -> "Вчера"
            else -> {
                val fmt = SimpleDateFormat("d MMMM", ruLocale)
                fmt.format(target.time)
            }
        }
    }

    fun formatShortDate(timestamp: Long): String {
        val fmt = SimpleDateFormat("d MMM", ruLocale)
        return fmt.format(timestamp)
    }

    fun dayKey(timestamp: Long): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
        return cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
    }
}
