package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test

class ServiceIconsTest {
  @Test fun installedEnabledAppSuppliesItsOwnIcon() {
    val original = Any()
    assertSame(original, ServiceIcons.load("gmail", { it == "com.google.android.gm" }, { original }))
    assertSame(original, ServiceIcons.load("gcal", { it == "com.google.android.calendar" }, { original }))
  }
  @Test fun disabledAppsAreNotLoaded() {
    assertNull(ServiceIcons.load("gmail", { false }, { error("must not load") }))
    assertEquals(Glyphs.MAIL, ServiceIcons.glyph("gmail"))
    assertEquals(Glyphs.CALENDAR, ServiceIcons.glyph("gcal"))
  }
  @Test fun absentOrUnreadableAppsUseThePlainGlyph() {
    assertNull(ServiceIcons.load("gcal", { throw IllegalStateException("missing") }, { Any() }))
    assertNull(ServiceIcons.load("gmail", { true }, { throw IllegalStateException("unreadable") }))
    assertNull(ServiceIcons.load("unknown", { error("no package") }, { Any() }))
  }
}
