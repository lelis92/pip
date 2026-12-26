package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test

class WelcomeRulesTest {
  @Test fun anAcknowledgementIsNotAQuestion() {
    assertTrue(CardRules.onlySeen("Done reading")); assertTrue(CardRules.onlySeen("Got it!"))
    assertFalse(CardRules.onlySeen("Send it")); assertFalse(CardRules.onlySeen("Buy them")); assertFalse(CardRules.onlySeen("Done"))
  }
  @Test fun drawingUsesHardThinkingInEnglishAndSlovak() {
    for (s in listOf("Draw me a cat", "A pixel picture please", "Nakresli mačku", "Nakreslíš mi obrázok?")) assertEquals(s, "hard", Drawing.tier(s))
    assertEquals("everyday", Drawing.tier("What is next today?"))
    assertEquals("everyday", Drawing.tier("Čo mám dnes urobiť?"))
  }
  @Test fun artIsExactlyTwentyFourSquareLights() {
    val blank = List(24) { ".".repeat(24) }
    assertArrayEquals(ByteArray(72), java.util.Base64.getDecoder().decode(Drawing.encode(blank)))
    assertArrayEquals(ByteArray(72) { -1 }, java.util.Base64.getDecoder().decode(Drawing.encode(List(24) { "#".repeat(24) })))
    val topLeft = blank.toMutableList().apply { set(0, "#" + ".".repeat(23)) }
    val packed = java.util.Base64.getDecoder().decode(Drawing.encode(topLeft))
    assertEquals(128, packed[0].toInt() and 255); assertTrue(packed.drop(1).all { it == 0.toByte() })
    for (bad in listOf(blank.drop(1), List(24) { "#".repeat(23) }, List(24) { "x".repeat(24) })) {
      try { Drawing.encode(bad); fail("Bad art accepted") } catch (_: IllegalArgumentException) { }
    }
  }
  @Test fun daytimeChoiceSurvivesDarknessAndFollowingIsOptIn() {
    for (i in 0..6) {
      assertEquals(i, Colours.index(i, false, false)); assertEquals(i, Colours.index(i, false, true))
      assertEquals(i, Colours.index(i, true, false)); assertEquals(6, Colours.index(i, true, true))
    }
  }
}
