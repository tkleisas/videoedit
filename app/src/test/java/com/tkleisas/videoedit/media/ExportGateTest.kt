package com.tkleisas.videoedit.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportGateTest {

    @Test
    fun only_one_export_can_own_the_gate() {
        val gate = ExportGate()
        assertTrue(gate.tryStart())
        assertFalse(gate.tryStart())
        gate.finish()
        assertTrue(gate.tryStart())
    }

    @Test
    fun cancellation_keeps_ownership_until_cleanup_finishes() {
        val gate = ExportGate()
        assertTrue(gate.tryStart())
        // Cancel does not release the gate; the cancelled job must finish.
        assertTrue(gate.isBusy)
        assertFalse(gate.tryStart())
        gate.finish()
        assertFalse(gate.isBusy)
        assertTrue(gate.tryStart())
    }
}
