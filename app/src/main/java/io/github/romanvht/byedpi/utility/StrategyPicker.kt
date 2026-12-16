package io.github.romanvht.byedpi.utility

import io.github.romanvht.byedpi.data.StrategyResult

/**
 * Выбор лучшей стратегии по результатам тестера: сначала доля успешных запросов, при равенстве — меньшая
 * средняя задержка (то есть быстрее).
 */
object StrategyPicker {

    /** Ниже этой доли успешных запросов стратегия считается неработающей. */
    const val MIN_SUCCESS_PERCENT = 50

    /** Доля, с которой видео в оригинальном приложении YouTube обычно идёт без зависаний. */
    const val GOOD_SUCCESS_PERCENT = 70

    fun ranked(results: List<StrategyResult>): List<StrategyResult> =
        results
            .filter { it.isCompleted && it.totalRequests > 0 && it.successCount > 0 }
            .sortedWith(
                compareByDescending<StrategyResult> { it.successPercentage }
                    .thenBy { if (it.avgLatencyMs > 0) it.avgLatencyMs else Long.MAX_VALUE }
            )

    fun best(results: List<StrategyResult>): StrategyResult? =
        ranked(results).firstOrNull { it.successPercentage >= MIN_SUCCESS_PERCENT }
}
