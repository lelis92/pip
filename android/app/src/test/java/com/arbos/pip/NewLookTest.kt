package com.arbos.pip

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

  @Test fun itsLineSaysWhatTheChoiceMeansInFewWords() {
    assertNotEquals(NewLook.line(true), NewLook.line(false))
    for (on in listOf(true, false)) { val l = NewLook.line(on)
      assertTrue("'$l' is one short sentence", l.split(' ').size <= 10 && l.count { it == '.' } <= 1) }
  }
}
