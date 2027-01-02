package com.arbos.pip

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** The beta switch for the new look: off for everyone until they switch it on, kept, and where DESIGN.md wants it. */
class NewLookTest {
  private val kept = mutableMapOf<String, Boolean>()
  private var writes = 0

  @Before fun fake() { kept.clear(); writes = 0
    NewLook.read = { kept[NewLook.KEY] }; NewLook.write = { kept[NewLook.KEY] = it; writes++ }; NewLook.reload() }
  @After fun done() = NewLook.reload()

  @Test fun offForEveryoneWhoHasNotChosen() {
    assertFalse("nothing kept yet: the old look", NewLook.on)
    assertFalse(NewLook.DEFAULT)
    assertEquals("reading the default writes nothing", 0, writes)
  }

  @Test fun switchingOnAndOffIsKeptAcrossARestart() {
    NewLook.on = true
    assertTrue(NewLook.on); assertEquals(true, kept[NewLook.KEY])
    NewLook.reload(); assertTrue("still on after a fresh start", NewLook.on)
    NewLook.on = false
    NewLook.reload(); assertFalse("and off again after another", NewLook.on)
    assertEquals(2, writes)
  }

  @Test fun anOldChoiceOfOffStaysOff() { kept[NewLook.KEY] = false; NewLook.reload(); assertFalse(NewLook.on) }

  @Test fun itLivesOnLookAndSoundTwoTapsDeep() {
    assertEquals("New look (beta)", NewLook.TITLE)
    val p = Menu.index[NewLook.TITLE]; assertEquals(Page.LOOK, p); assertEquals(2, p!!.depth)
    assertEquals(Page.PIP, p.parent)
    assertTrue("the first page still has five groups at most", Menu.groups.size <= 5)
  }

  // ---- the whole app in the new look (owner, 2 January 2027: "make the whole app match in style the new Pip")

  private fun lum(c: androidx.compose.ui.graphics.Color): Double { fun ch(v: Float) = if (v <= .04045f) v / 12.92 else Math.pow((v + .055) / 1.055, 2.4)
    return .2126 * ch(c.red) + .7152 * ch(c.green) + .0722 * ch(c.blue) }
  private fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Double { val x = lum(a); val y = lum(b); return (maxOf(x, y) + .05) / (minOf(x, y) + .05) }

  @Test fun theThemeSwitchesLiveBothWays() {
    NewLook.on = true
    for (p in Colours.Place.values()) { val s = Colours.skin(p); assertTrue("$p: the new look's skin", s.px); assertSame(Colours.Room.of(p), s) }
    assertEquals("the main screen is the night his room floats in", Colours.Room.NIGHT, Colours.skin().paper)
    assertEquals("a stepped corner", Calm.STEP, Calm.EDGE)
    // outside the app (the widget, the background, notices) the old colours stay, even with the new look on
    assertFalse(Colours.skin(app = false).px)
    NewLook.on = false
    for (p in Colours.Place.values()) assertFalse("$p: the old look again at once, no restart", Colours.skin(p).px)
    assertNotEquals(Calm.STEP, Calm.EDGE)
  }

  @Test fun theOldLookIsUntouched() {
    // a skin of two colours draws as it always did: every new part falls back to its ink or paper
    val old = Skin(androidx.compose.ui.graphics.Color.Black, androidx.compose.ui.graphics.Color.Yellow)
    assertEquals(old.ink, old.accent); assertEquals(old.paper, old.onAccent); assertEquals(old.ink, old.line); assertEquals(old.ink, old.card); assertEquals(old.paper, old.onCard); assertFalse(old.px)
    val inv = old.inverse(); assertEquals(old.paper, inv.ink); assertEquals(old.ink, inv.paper); assertFalse(inv.px)
    NewLook.on = false; assertEquals(androidx.compose.foundation.shape.RoundedCornerShape(8.dp), Calm.EDGE)
    assertEquals(androidx.compose.foundation.shape.RoundedCornerShape(9.dp), Calm.corner(9.dp))
    assertEquals(androidx.compose.ui.graphics.Color(0x99000000), Calm.scrim)
    NewLook.on = true; assertEquals(Calm.STEP, Calm.corner(24.dp)); assertTrue("the dim is his night", Calm.scrim.copy(alpha = 1f) == Colours.Room.NIGHT)
  }

  @Test fun everyPairInTheNewLookReadsWell() {
    for (p in Colours.Place.values()) { val s = Colours.Room.of(p)
      assertTrue("$p words ${contrast(s.ink, s.paper)}", contrast(s.ink, s.paper) >= 4.5)
      assertTrue("$p chosen ${contrast(s.onAccent, s.accent)}", contrast(s.onAccent, s.accent) >= 4.5)
      assertTrue("$p a chosen cell stands out ${contrast(s.accent, s.paper)}", contrast(s.accent, s.paper) >= 3.0)
      assertTrue("$p lines ${contrast(s.line, s.paper)}", contrast(s.line, s.paper) >= 3.0)
      assertTrue("$p cards ${contrast(s.onCard, s.card)}", contrast(s.onCard, s.card) >= 4.5)
      assertTrue("$p a card stands out ${contrast(s.card, s.paper)}", contrast(s.card, s.paper) >= 3.0)
      val inv = s.inverse(); assertTrue("$p card words", contrast(inv.ink, inv.paper) >= 4.5) }
    // and they are the room's own colours, nothing else (the den's, since 0.30)
    val room = DenPal.RGB.map { 0xFF000000.toInt() or it }.toSet()
    for (p in Colours.Place.values()) { val s = Colours.Room.of(p)
      for (c in listOf(s.ink, s.paper, s.accent, s.onAccent, s.line, s.card, s.onCard)) assertTrue("$p: ${Integer.toHexString(c.toArgb())}", c.toArgb() in room) }
  }

  @Test fun itsLineSaysWhatTheChoiceMeansInFewWords() {
    assertNotEquals(NewLook.line(true), NewLook.line(false))
    for (on in listOf(true, false)) { val l = NewLook.line(on)
      assertTrue("'$l' is one short sentence", l.split(' ').size <= 10 && l.count { it == '.' } <= 1) }
  }
}
