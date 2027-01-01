package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test

/** The calm rules that can be checked on a computer: the option grid, the menu, and what is said before Google opens. */
class CalmTest {
  // A phone 411 dp wide shows a settings page 367 dp wide; a small phone 360 dp shows 316 dp. Gap 8, padding 12 each side.
  private val wide = 367f; private val small = 316f; private val gap = 8f; private val pad = 12f
  /** Width of a bold 18 sp label, roughly: 9.6 dp a letter at font scale 1.0. */
  private fun w(word: String, scale: Float = 1f) = word.length * 9.6f * scale
  private fun cols(words: List<String>, width: Float = wide, scale: Float = 1f, lead: Boolean = false) = OptionGrid.columns(words.size, words.maxOf { w(it, scale) }, width, gap, pad, lead)

  private val moods = listOf("Natural", "Sunny", "Calm", "Cheeky", "Dry", "Curious", "Grumpy")
  private val seeds = listOf("Sunflower", "Tulip", "Daisy", "Fern", "Cactus")
  private val wants = listOf("Remembering", "Mail", "What's next", "Waiting for replies", "Looking things up", "Company")

  @Test fun theLongestWordChoosesTheColumns() {
    assertEquals(3, cols(seeds)); assertEquals(2, cols(listOf("Remembering", "Mail", "Company", "Looking up")))
    assertEquals("one long word makes the whole group one column", 1, cols(wants, small))
    assertEquals(3, cols(listOf("a", "b", "c", "d", "e", "f")))
  }
  @Test fun aCountThatFillsEveryRowWins() {
    assertEquals("six of two-or-three-fitting: three by two", 3, cols(listOf("Kite", "Ladle", "Bear", "Owl", "Cup", "Fish")))
    assertEquals("eight: four rows of two rather than three, three and two", 2, cols(List(8) { "12 Dec" }))
    assertEquals("five: three and two beats two, two and one", 3, cols(seeds))
  }
  @Test fun oddCountsAreHandledOnPurpose() {
    // Natural leads on a row of its own; the other six make a full grid
    assertEquals(3, cols(moods, lead = true)); assertEquals(listOf(listOf(0), listOf(1, 2, 3), listOf(4, 5, 6)), OptionGrid.rows(7, 3, lead = true))
    // a short last row keeps its cell width and sits in the middle (the composable centres it); here it is two of three
    assertEquals(listOf(listOf(0, 1, 2), listOf(3, 4)), OptionGrid.rows(5, 3))
    assertEquals(1, OptionGrid.columns(1, 50f, wide, gap, pad))
    assertEquals(2, OptionGrid.columns(2, 50f, wide, gap, pad))
  }
  @Test fun bigFontsStepDownToFewerColumnsNotSmallerWords() {
    assertEquals(3, cols(seeds, scale = 1.0f)); assertEquals(2, cols(seeds, scale = 1.3f)); assertEquals(1, cols(seeds, small, 2.0f))
    assertEquals(3, cols(moods, lead = true, scale = 1.3f)); assertEquals(1, cols(moods, small, 2.0f, lead = true))
    // every chosen count really fits: the longest word plus padding fits the cell
    for (scale in listOf(1f, 1.3f, 2f)) for (width in listOf(wide, small)) for (g in listOf(moods, seeds, wants)) { val c = cols(g, width, scale)
      if (c > 1) assertTrue("$g at $scale in $width", (width - gap * (c - 1)) / c >= g.maxOf { w(it, scale) } + 2 * pad) }
  }
  @Test fun aBarOnlyForTwoOrThreeShortValues() {
    assertTrue(OptionGrid.bar(3, w("Normal"), wide, pad)); assertTrue(OptionGrid.bar(2, w("Open the card"), wide, pad))
    assertFalse("at twice the size the long pair stacks instead of squeezing", OptionGrid.bar(2, w("Open the card", 2f), small, pad))
    assertFalse(OptionGrid.bar(4, 10f, wide, pad)); assertFalse(OptionGrid.bar(1, 10f, wide, pad))
  }

  @Test fun theFirstPageHasAtMostFiveGroups() { assertTrue(Menu.groups.size <= 5); assertTrue(Menu.groups.all { it.group })
    for (paired in listOf(true, false)) for (own in listOf(true, false)) Menu.groups.forEach { g -> assertTrue("${g.title} is never more than a short list", Menu.pages(g, paired, own).size <= 5) }
    // Lists join Our things, and only Just Pip has them
    assertTrue(Page.LISTS in Menu.pages(Page.THINGS, true, own = true)); assertFalse(Page.LISTS in Menu.pages(Page.THINGS, true, own = false)) }
  @Test fun everyOldSettingIsStillThereAndTwoTapsDeep() {
    // 0.28: "New look (beta)" joins Look and sound (NewLook.kt)
    // next release: "My days" joins Our things (what he gets up to in his box, Days.kt)
    // 0.26: "Mood" became "Temperament" (moods come by themselves now) and "Keep me steady" went, on the owner's decision (FEELINGS.md)
    val old = listOf("Who answers", "Temperament", "How often I write first", "Quiet hours", "Quiet from", "Quiet until", "Colour", "Follow my phone", "Sounds", "Music", "Vibration", "Send voice messages", "Movement", "Dance to music", "New look (beta)",
      "Put me on the home screen", "Make me your background", "Where I go", "Cards in notifications", "When I tap one", "Things in the way", "Reminders", "Cancel a reminder", "Change a reminder", "Morning note", "Watching", "Stop watching", "Abilities on this phone", "Switch an ability on",
      "Choose me as assistant", "Open my App info", "Gmail", "Google Calendar", "Connect", "Only look or Look and do", "Disconnect", "Add another account", "Connect again", "Cards I can show", "Souvenirs", "Lists", "Tick a thing", "Undo", "Copy out as text", "Delete this list", "Delete this tracker",
      "Our garden", "Our sky", "Our tunes", "My days", "Sand and breathing", "Forget what we made", "Thinking today", "What I remember", "Forget everything", "Name this computer", "Connect another agent",
      "Switch to Just Pip", "Back to my agent", "Look for updates", "Install an update", "What's new", "Meet me again")
    for (o in old) { val p = Menu.index[o]; assertNotNull("$o has a home", p); assertTrue("$o is ${p!!.depth} taps deep", p.depth <= 2 || p == Page.SERVICE && p.parent!!.depth == 1) }
    // the service page is reached from a line in What I can do, whose button already connects: Connect itself is two taps
    assertEquals(Page.CAN, Menu.index["Connect"])
    assertEquals(old.toSet(), Menu.index.keys)
  }
  @Test fun backGoesOneLevelUp() { assertEquals(Page.PIP, Menu.back(Page.LOOK)); assertNull(Menu.back(Page.PIP)); assertEquals(Page.CAN, Menu.back(Page.SERVICE)); assertNull(Menu.back(null))
    Page.entries.filter { !it.group }.forEach { assertTrue(it.parent!!.group) } }

  @Test fun theRiskIsShownBeforeGoogleOpens() { for (own in listOf(true, false)) { val p = Consent.points(own, "the laptop")
    assertTrue(p.contains(Consent.RISK)); assertTrue(Consent.RISK.contains("no check stops every one")); assertTrue(Consent.RISK.contains("accept"))
    assertTrue(p.any { it.contains("own page") }); assertTrue(p.any { it.contains("held yes") }); assertTrue("short enough to read", p.sumOf { it.split(' ').size } < 80)
    assertTrue("the documented screening stays one tap away", Consent.more(own, "the laptop").contains(SCREENING)) }
    assertTrue(Consent.reader(false, "the laptop").contains("your agent on the laptop")); assertTrue(Consent.reader(true, "x").contains("Pip's service")) }
}
