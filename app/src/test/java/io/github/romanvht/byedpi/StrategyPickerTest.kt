package io.github.romanvht.byedpi

import io.github.romanvht.byedpi.data.StrategyResult
import io.github.romanvht.byedpi.utility.StrategyPicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StrategyPickerTest {

    private fun result(command: String, success: Int, total: Int, latencyMs: Long, done: Boolean = true) =
        StrategyResult(
            command = command,
            successCount = success,
            totalRequests = total,
            isCompleted = done,
            totalLatencyMs = latencyMs * success,
        )

    @Test
    fun fasterStrategyWinsWhenSuccessIsEqual() {
        val slow = result("slow", 9, 10, 900)
        val fast = result("fast", 9, 10, 300)
        assertEquals("fast", StrategyPicker.best(listOf(slow, fast))?.command)
    }

    @Test
    fun higherSuccessBeatsLowerLatency() {
        val fastButFlaky = result("flaky", 6, 10, 100)
        val steady = result("steady", 10, 10, 800)
        assertEquals("steady", StrategyPicker.best(listOf(fastButFlaky, steady))?.command)
    }

    @Test
    fun belowThresholdIsRejected() {
        assertNull(StrategyPicker.best(listOf(result("bad", 4, 10, 100))))
    }

    @Test
    fun unfinishedStrategiesAreIgnored() {
        assertNull(StrategyPicker.best(listOf(result("running", 10, 10, 100, done = false))))
    }
}
