package dev.arnv.bluke.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HidReportDiagnosticsTest {
    @Test
    fun throttlesSuccessAndCountsWindowAttempts() {
        val diagnostics = HidReportDiagnostics()
        assertEquals("accepted=true attempts=1 failures=0", diagnostics.record(2, true, 0))
        assertNull(diagnostics.record(2, true, 8))
        assertEquals("accepted=true attempts=2 failures=0", diagnostics.record(2, true, 1000))
    }

    @Test
    fun logsFailureAndRecoveryImmediatelyButThrottlesRepeatedFailures() {
        val diagnostics = HidReportDiagnostics()
        diagnostics.record(2, true, 0)
        assertEquals("accepted=false attempts=1 failures=1", diagnostics.record(2, false, 8))
        assertNull(diagnostics.record(2, false, 16))
        assertEquals("accepted=true attempts=2 failures=1", diagnostics.record(2, true, 24))
    }

    @Test
    fun reportIdsHaveIndependentWindows() {
        val diagnostics = HidReportDiagnostics()
        diagnostics.record(2, true, 0)
        assertEquals("accepted=true attempts=1 failures=0", diagnostics.record(4, true, 8))
    }
}
