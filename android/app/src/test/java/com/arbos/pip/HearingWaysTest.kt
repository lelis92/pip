package com.arbos.pip

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class HearingWaysTest {
  @Test fun regionalEnglishFallsBackToUsThenOrdinary() =
    assertEquals(listOf(Ear(true), Ear(true, "en-US"), Ear(false)), HearingWays.ways(Locale.UK, true, true))
  @Test fun usEnglishAndSlovakAreNotAskedAsUsTwice() {
    assertEquals(listOf(Ear(true), Ear(false)), HearingWays.ways(Locale.US, true, true))
    assertEquals(listOf(Ear(true), Ear(false)), HearingWays.ways(Locale.forLanguageTag("sk-SK"), true, true))
  }
  @Test fun nothingToHearWith() { assertEquals(listOf(Ear(false)), HearingWays.ways(Locale.UK, false, true)); assertEquals(emptyList<Ear>(), HearingWays.ways(Locale.UK, false, false)) }
}
