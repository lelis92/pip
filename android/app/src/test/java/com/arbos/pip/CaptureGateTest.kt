package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test

class CaptureGateTest {
  @Test fun queuedResultsAndLevelsAreRejectedAfterCancel() {
    val gate = CaptureGate(); val token = gate.begin()
    assertTrue(gate.accepts(token)); gate.close()
    repeat(20) { assertFalse(gate.accepts(token)) }
  }
  @Test fun restartAcceptsOnlyTheNewRecording() {
    val gate = CaptureGate(); val old = gate.begin(); gate.close(); val fresh = gate.begin()
    assertFalse(gate.accepts(old)); assertTrue(gate.accepts(fresh))
  }
  @Test fun finishingIsAlsoTerminal() {
    val gate = CaptureGate(); val token = gate.begin(); gate.close(); gate.close()
    assertFalse(gate.accepts(token)); assertTrue(gate.accepts(gate.begin()))
  }
}
