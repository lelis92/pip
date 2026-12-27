package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test

class TypingTest {
  private val edits = EditRhythm()
  private fun at(ms: Long) = requireNotNull(edits.current(ms))

  @Test fun followsThenWaitsEvenIfTheSameLengthIsReportedAgain() {
    edits.count(0, 0)
    assertNull(edits.current(800))
    edits.count(1, 900)
    assertEquals(Beat.START, at(900).beat)
    edits.count(2, 1200)
    assertEquals(Beat.FOLLOW, at(1200).beat)
    edits.count(2, 1800)
    assertEquals(Beat.FOLLOW, at(1849).beat)
    assertEquals(Beat.WAIT, at(1850).beat)
    edits.count(3, 2000)
    assertEquals(Beat.START, at(2000).beat)
  }

  @Test fun paceNeedsTwoQuickIntervalsAndGazeContinuesPastOneLine() {
    edits.count(30, 0)
    val x = at(0).gaze
    edits.count(31, 120)
    assertTrue(at(120).gaze > x)
    assertEquals(Beat.FOLLOW, at(120).beat)
    edits.count(32, 285)
    assertEquals(Beat.FAST, at(285).beat)
    edits.count(33, 451)
    assertEquals(Beat.FOLLOW, at(451).beat)
  }

  @Test fun smallDeletionLooksTwiceThenWaits() {
    edits.count(12, 0)
    edits.count(8, 100)
    assertEquals(Beat.BACK, at(100).beat)
    assertFalse(at(100).glanceBack(false))
    assertTrue(at(260).glanceBack(false))
    assertFalse(at(260).glanceBack(true))
    assertFalse(at(430).glanceBack(false))
    assertEquals(Beat.WAIT, at(750).beat)
  }

  @Test fun bulkAndClearSoftenButOnlyRemainingTextGetsAWait() {
    edits.count(6, 0)
    edits.count(1, 50)
    assertEquals(Beat.CLEAR, at(50).beat)
    assertFalse(at(329).settled(false))
    assertTrue(at(330).settled(false))
    assertEquals(Beat.WAIT, at(930).beat)
    edits.count(0, 1000)
    assertEquals(Beat.CLEAR, at(1000).beat)
    assertNull(edits.current(1880))
  }

  @Test fun leavingNeedsADraftAndReturningStartsFresh() {
    edits.count(0, 0)
    edits.count(-1, 50)
    assertNull(edits.current(50))
    edits.count(12, 100)
    edits.count(-1, 150)
    assertEquals(Beat.LEAVE, at(150).beat)
    assertNull(edits.current(870))
    edits.count(12, 900)
    assertEquals(Beat.START, at(900).beat)
  }

  @Test fun sendSurvivesBlurAndVariesBetweenMessages() {
    edits.count(5, 0)
    edits.sent(100)
    edits.count(-1, 101)
    val sent = at(101)
    assertEquals(Beat.SEND, sent.beat)
    assertEquals(sent.side, at(600).side)
    assertNull(edits.current(820))
    edits.count(1, 850)
    edits.sent(900)
    assertEquals(-sent.side, at(900).side)
  }

  @Test fun voiceIgnoresSyllableGapsAndResetsBetweenSessions() {
    val voice = VoiceRhythm()
    val first = voice.hear(.6f, 0)
    assertEquals(Beat.HEAR, voice.hear(.02f, 359).beat)
    assertEquals(Beat.PAUSE, voice.hear(0f, 360).beat)
    assertEquals(-first.side, voice.hear(.5f, 700).side)
    voice.end()
    assertEquals(Beat.HEAR, voice.hear(0f, 5000).beat)
  }

  @Test fun cancellationSettlesAndNewInputCanInterruptIt() {
    edits.voiceCancelled(0)
    assertEquals(Beat.CANCEL, at(0).beat)
    assertFalse(at(0).settled(false))
    assertTrue(at(0).settled(true))
    assertTrue(at(300).settled(false))
    assertNull(edits.current(880))
    edits.voiceCancelled(900)
    edits.count(1, 920)
    assertEquals(Beat.START, at(920).beat)
  }
}
