package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test

/** What he looks at, as his lights: fitted to his grid, the ink side lit, a page's lines found, a dark photo noticed. */
class HalftoneTest {
  private fun gradient(w: Int, h: Int) = FloatArray(w * h) { (it % w).toFloat() / (w - 1) }

  @Test fun aWidePictureFillsTheWidthAndLeavesBandsAboveAndBelow() {
    val c = Halftone.cells(gradient(400, 100), 400, 100)
    assertTrue(c[0] < 0) // top row: outside the picture
    val mid = ROWS / 2; assertTrue(c[mid * COLS] in 0f..0.1f); assertTrue(c[mid * COLS + COLS - 1] > .9f)
  }

  @Test fun theInkSideLightsUpWhicheverColourTheInkIs() {
    val c = Halftone.cells(gradient(COLS * 4, ROWS * 4), COLS * 4, ROWS * 4); val mid = ROWS / 2 * COLS
    val onYellow = Halftone.inked(c, inkDark = true); val onBlack = Halftone.inked(c, inkDark = false)
    assertTrue(onYellow[mid] > .9f && onYellow[mid + COLS - 1] == 0f) // dark ink on light paper: dark parts are lit
    assertTrue(onBlack[mid] == 0f && onBlack[mid + COLS - 1] > .9f)
  }

  @Test fun aTextFileBecomesLinesHeReadsOneAtATime() {
    val p = Halftone.inked(Halftone.page("Dear Ms Hart,\nYour water bill is 48.20.\nPlease pay by 2 January.\n\nThank you."), inkDark = true)
    val rows = Halftone.rows(p); assertTrue(rows.size >= 4)
    assertTrue(rows.zipWithNext().all { (a, b) -> b > a })
  }

  @Test fun eachLineOfAPageKeepsItsOwnLengthForTheBook() {
    val p = Halftone.inked(Halftone.page("Dear Ms Hart, your water bill for the winter is here.\nIt is 48.20.\nThank you."), inkDark = true)
    val l = Halftone.lengths(p); assertEquals(Halftone.rows(p).size, l.size); assertEquals(1f, l.max(), 0f)
    assertTrue("the short middle line is short: $l", l.min() < .6f); assertTrue(Halftone.lengths(FloatArray(COLS * ROWS)).isEmpty())
  }

  @Test fun aNearlyBlackPhotoIsNoticedAndAClearOneIsNot() {
    val dark = FloatArray(COLS * ROWS) { .02f + (it % 3) * .003f }
    assertTrue(Halftone.flat(dark)); assertFalse(Halftone.flat(Halftone.cells(gradient(COLS * 4, ROWS * 4), COLS * 4, ROWS * 4)))
  }
}
