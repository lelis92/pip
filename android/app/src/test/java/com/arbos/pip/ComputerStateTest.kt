package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test

class ComputerStateTest {
  private val wall = 2_000_000_000_000L
  private fun gap(why: String = "", seen: Long = wall) = ComputerState().apply {
    if (why.isNotEmpty()) bye(why, seen, 100)
    peer(false, seen, wall, 100)
  }
  @Test fun goodbyeThenSilenceStaysCalm() {
    for (why in listOf("sleep", "off", "stop")) {
      val state = gap(why)
      assertEquals(if (why == "sleep") ComputerState.Kind.ASLEEP else ComputerState.Kind.OFF, state.kind(1_000_000))
    }
  }
  @Test fun noGoodbyeWaitsThreeMinutes() { val s = gap()
    assertEquals(ComputerState.Kind.LOOKING, s.kind(180_099))
    assertEquals(ComputerState.Kind.UNREACHABLE, s.kind(180_100))
  }
  @Test fun updateThatNeverReturnsStopsPromising() { val s = gap("update")
    assertEquals(ComputerState.Kind.UPDATING, s.kind(100))
    assertEquals(ComputerState.Kind.UNREACHABLE, s.kind(180_100))
  }
  @Test fun reconnectClearsTheGoodbyeAndStartsAFreshGap() { val s = gap("sleep")
    s.peer(true, 0, wall, 200); assertEquals("", s.why); assertEquals(ComputerState.Kind.HERE, s.kind(200))
    s.peer(false, wall + 100, wall + 100, 300); assertEquals(ComputerState.Kind.LOOKING, s.kind(300))
  }
  @Test fun twelveHoursAddsTimeNotBlame() { val s = gap("off")
    assertFalse(s.longGap(100)); assertTrue(s.longGap(100 + 12 * 3_600_000L))
    assertEquals("Your computer is off", s.line(100 + 12 * 3_600_000L, "unused"))
  }
  @Test fun aJumpingClockDoesNotResetTheWait() { val s = gap()
    s.peer(false, wall, wall - 9_000_000, 180_100)
    assertEquals(ComputerState.Kind.UNREACHABLE, s.kind(180_100))
    s.peer(false, wall, wall + 99_000_000, 180_101)
    assertFalse(s.longGap(180_101))
  }
  @Test fun oldHalfAndFutureClockStillGetAGracePeriod() { val s = gap(seen = wall + 10_000_000)
    assertEquals(ComputerState.Kind.LOOKING, s.kind(100)); assertEquals(ComputerState.Kind.UNREACHABLE, s.kind(180_100))
    assertEquals("", ComputerHelp.tip(""))
  }
  @Test fun staleGoodbyesDoNotExplainANewGap() { val s = ComputerState()
    s.restore("sleep", wall - 120_001); s.peer(false, wall, wall, 0)
    assertEquals(ComputerState.Kind.LOOKING, s.kind(0))
  }
  @Test fun restoredByeAndOldSeenSurviveAnAppRestart() { val s = ComputerState()
    s.restore("off", wall - 50_000_000); s.peer(false, wall - 50_000_000, wall, 0)
    assertEquals(ComputerState.Kind.OFF, s.kind(0)); assertTrue(s.longGap(0))
  }
  @Test fun noRawComputerIds() { assertEquals("your computer", computerName("a0123456789f, Codex")); assertEquals("Desk", computerName("Desk")) }
  @Test fun onlyShortLivedHomesGetATip() {
    for (k in listOf("service", "detached", "")) assertEquals("", ComputerHelp.tip(k))
    for (k in listOf("session", "container", "cloud")) assertTrue(ComputerHelp.tip(k).isNotBlank())
  }
}
