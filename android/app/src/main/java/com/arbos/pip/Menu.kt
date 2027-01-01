package com.arbos.pip

/**
 * Settings, as a menu of five groups, each a short list of pages. Every setting is at most two taps from the first page:
 * a group, then a page. A new feature joins a group; it never gets its own line on the first page (DESIGN.md).
 */
internal enum class Page(val title: String, val icon: List<String>, val parent: Page? = null) {
  PIP("Pip", Glyphs.SMILE), NOTICES("Notifications", Glyphs.BELL), CAN("What I can do", Glyphs.HAND), THINGS("Our things", Glyphs.HEART), THINK("How I think", Glyphs.BULB),
  CHARACTER("Character", Glyphs.SMILE, PIP), FIRST("Writing first", Glyphs.CHAT, PIP), LOOK("Look and sound", Glyphs.SWATCH, PIP), BACKGROUND("Background", Glyphs.IMAGE, PIP),
  REACH("How they arrive", Glyphs.BELL, NOTICES), BELLS("Reminders", Glyphs.ALARM, NOTICES),
  HANDS("On this phone", Glyphs.PHONE, CAN), SERVICE("", Glyphs.MAIL, CAN),
  KEPT("Souvenirs", Glyphs.HEART, THINGS), MADE("What we made", Glyphs.SPARKLES, THINGS), LISTS("Lists", Glyphs.LIST, THINGS),
  COMPUTER("My agent", Glyphs.LAPTOP, THINK), UPDATES("Updates", Glyphs.DOWNLOAD, THINK);
  val group get() = parent == null
  /** How many taps from the first page. */
  val depth: Int get() = 1 + (parent?.depth ?: 0)
}

internal object Menu {
  val groups = listOf(Page.PIP, Page.NOTICES, Page.CAN, Page.THINGS, Page.THINK)
  /** Pages that only make sense with someone to think: an agent or Just Pip. */
  val needsMind = setOf(Page.CHARACTER, Page.FIRST, Page.REACH, Page.HANDS, Page.SERVICE)
  /** Lists are Just Pip's own: with an agent, its own lists live with it. */
  fun pages(g: Page, paired: Boolean, own: Boolean = false) = Page.entries.filter { it.parent == g && it != Page.SERVICE && (paired || it !in needsMind) && (own || it != Page.LISTS) }
  /** Where back goes: one level up, and from a group to the first page. */
  fun back(p: Page?) = p?.parent
  /**
   * Every setting people had in 0.13, and the page it lives on now. The tests check each is still there and at most two
   * taps deep. When a setting moves, move it here too; when one is added, add it.
   */
  val index: Map<String, Page> = mapOf(
    "Who answers" to Page.CHARACTER, "Temperament" to Page.CHARACTER,
    "How often I write first" to Page.FIRST, "Quiet hours" to Page.FIRST, "Quiet from" to Page.FIRST, "Quiet until" to Page.FIRST,
    "Colour" to Page.LOOK, "Follow my phone" to Page.LOOK, "Sounds" to Page.LOOK, "Music" to Page.LOOK, "Vibration" to Page.LOOK, "Send voice messages" to Page.LOOK, "Movement" to Page.LOOK, "Dance to music" to Page.LOOK, "New look (beta)" to Page.LOOK,
    "Put me on the home screen" to Page.BACKGROUND, "Make me your background" to Page.BACKGROUND, "Where I go" to Page.BACKGROUND,
    "Cards in notifications" to Page.REACH, "When I tap one" to Page.REACH, "Things in the way" to Page.REACH,
    "Reminders" to Page.BELLS, "Cancel a reminder" to Page.BELLS, "Change a reminder" to Page.BELLS, "Morning note" to Page.BELLS, "Watching" to Page.BELLS, "Stop watching" to Page.BELLS,
    "Abilities on this phone" to Page.HANDS, "Switch an ability on" to Page.HANDS, "Choose me as assistant" to Page.HANDS, "Open my App info" to Page.HANDS,
    "Gmail" to Page.CAN, "Google Calendar" to Page.CAN, "Connect" to Page.CAN, "Only look or Look and do" to Page.SERVICE, "Disconnect" to Page.SERVICE, "Add another account" to Page.SERVICE, "Connect again" to Page.SERVICE,
    "Cards I can show" to Page.CAN,
    "Souvenirs" to Page.KEPT, "My days" to Page.KEPT, "Lists" to Page.LISTS, "Tick a thing" to Page.LISTS, "Undo" to Page.LISTS, "Copy out as text" to Page.LISTS, "Delete this list" to Page.LISTS, "Delete this tracker" to Page.LISTS, "Our garden" to Page.MADE, "Our sky" to Page.MADE, "Our tunes" to Page.MADE, "Sand and breathing" to Page.MADE, "Forget what we made" to Page.MADE,
    "Thinking today" to Page.COMPUTER, "What I remember" to Page.COMPUTER, "Forget everything" to Page.COMPUTER, "Name this computer" to Page.COMPUTER, "Connect another agent" to Page.COMPUTER, "Switch to Just Pip" to Page.COMPUTER, "Back to my agent" to Page.COMPUTER,
    "Look for updates" to Page.UPDATES, "Install an update" to Page.UPDATES, "What's new" to Page.THINK, "Meet me again" to Page.THINK)
}
