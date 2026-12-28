package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test

class PatienceTest {
  @Test fun aShortPauseShowsNothingAndNeverSends() { for (q in 0..1299 step 50) assertNull(Patience.lights(q.toLong(), "I went to the shop")) }
  @Test fun theLightsGoOutOneByOneAndThenItIsSent() {
    val seen = (1300..3300 step 10).map { Patience.lights(it.toLong(), "I went to the shop")!! }
    assertEquals(listOf(6, 5, 4, 3, 2, 1, 0), seen.distinct()); assertEquals(1, Patience.lights(3199, "I went to the shop")); assertEquals(0, Patience.lights(3200, "I went to the shop"))
  }
  @Test fun aHangingSentenceGetsLonger() {
    for (t in listOf("I wanted to ask you because", "so yeah, um", "chcel som ti povedať, že", "bread, milk,", "I went to the")) { assertTrue(t, Patience.wait(t) > 5000); assertTrue(t, Patience.lights(3500, t)!! > 0) }
    assertEquals(3200L, Patience.wait("Remind me at nine")); assertEquals(3200L, Patience.wait("I like Alexandria"))
  }
  @Test fun silenceWithoutWordsNeverSends() = assertNull(Patience.lights(60_000, " "))
}
