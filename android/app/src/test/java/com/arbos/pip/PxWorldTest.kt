package com.arbos.pip

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class PxWorldTest {
  @Test fun sixteenColoursOnly() {
    assertEquals(16, PxPalette.RGB.size); assertEquals(16, PxPalette.RGB.toSet().size)
    val cv = PxCanvas(72, 128); val room = PxRoom(cv)
    for (f in 0 until 240) { val t = f / 60f; val r = if (t > 1f) -.95f else 0f; room.step(t, 1 / 60f, sin(r), cos(r), if (t in 3f..3.5f) 1.5f else 0f); room.pip.step(Touch.dizzy(t).arr(), t); room.draw(t) }
    assertTrue("every light is one of the sixteen", cv.px.all { it in 0..15 })
  }

  @Test fun spritesUsePaletteDigitsOrThemeRoles() {
    val sp = PxSprites.PHONE; for (j in 0 until sp.h) for (i in 0 until sp.w) assertTrue(sp[i, j] in -1..15)
    // every role letter in the room's sprites has a colour in every theme, and that colour is one of the sixteen
    for (s in listOf(PxSprites.LEAVES, PxSprites.POT, PxSprites.LAMP_SHADE) + PxSprites.BOOKS) for (j in 0 until s.h) for (i in 0 until s.w) { val k = s[i, j]; if (k < 0) continue
      for (th in PxTheme.ALL) { assertTrue("${th.name} has '${k.toChar()}'", th.roles.containsKey(k.toChar())); assertTrue(th.role(k) in 0..15) } }
  }

  @Test fun everyThemeStaysInTheSixteen() {
    for (th in PxTheme.ALL) { val cv = PxCanvas(72, 128); val room = PxRoom(cv, theme = th)
      for (f in 0 until 120) { val t = f / 60f; room.step(t, 1 / 60f, sin(-.6f), cos(-.6f), 0f); room.pip.step(Touch.glad(t).arr(), t); room.draw(t) }
      assertTrue("${th.name}: every light is one of the sixteen", cv.px.all { it in 0..15 }) }
  }

  @Test fun eyeWidthMouthWidthAndSmallTiltStillShow() {
    fun draw(p: Pose): IntArray { val cv = PxCanvas(72, 128); val pip = PxPip(); pip.snap(p); pip.draw(cv, 36f, 60f, 2f); return cv.px }
    val base = Pose(); val smile = Pose(mw = 4f, curve = 2f)
    assertFalse("wide eyes are wider", draw(base).contentEquals(draw(Pose(w = 2.9f))))
    assertFalse("a squeezed eye is narrower", draw(base).contentEquals(draw(Pose(w = 1.5f))))
    assertFalse("a wide mouth is longer", draw(base).contentEquals(draw(Pose(mw = 4.8f))))
    assertFalse("a big smile is longer than a smile", draw(smile).contentEquals(draw(Pose(mw = 5.2f, curve = 2f))))
    assertFalse("a small head tilt still shows", draw(base).contentEquals(draw(Pose(tilt = .08f))))
  }

  /** A quarter of an outline is smooth when its horizontal runs only shorten toward the side and its vertical runs only
   *  lengthen toward the middle (no 3-2-3 lump, no step that sticks out). [e]: extent per row, from the end row to the widest. */
  private fun smoothQuarter(e: IntArray): Boolean {
    val d = IntArray(e.size - 1) { e[it + 1] - e[it] }; if (d.any { it < 0 }) return false
    var s = d.size; while (s > 0 && d[s - 1] <= 1) s--
    for (k in 1 until s) if (d[k] > d[k - 1] || d[k] == 0) return false
    val runs = mutableListOf<Int>(); for (k in s until d.size) { if (d[k] == 1) runs += 1 else if (runs.isEmpty()) return false else runs[runs.size - 1]++ }
    for (k in 1 until runs.size) if (runs[k] < runs[k - 1]) return false
    return true }
  /** Every row of [lit] one unbroken run, and all four quarters smooth. */
  private fun smoothOutline(lit: (Int, Int) -> Boolean, w: Int, h: Int): String? {
    val rows = (0 until h).mapNotNull { j -> val xs = (0 until w).filter { lit(it, j) }; if (xs.isEmpty()) null else Triple(j, xs.first(), xs.last()) }
    for ((j, a, b) in rows) if ((a..b).any { !lit(it, j) }) return "row $j has a gap"
    for (side in 0..1) { val e = rows.map { if (side == 0) it.third + 1 else -it.second }.toIntArray()
      val best = e.max(); val same = e.indices.filter { e[it] == best }; val m = same[same.size / 2]
      if (!smoothQuarter(e.sliceArray(0..m))) return "side $side, upper quarter lumpy: ${e.sliceArray(0..m).toList()}"
      if (!smoothQuarter(e.sliceArray(m until e.size).reversedArray())) return "side $side, lower quarter lumpy: ${e.sliceArray(m until e.size).toList()}" }
    return null }

  @Test fun roundHeadOutlineIsSmoothAtEverySizeAndTurn() {
    // his whole silhouette, drawn with no nubs, at the room's, the breathing demo's and the close-up's sizes, upright,
    // tipped, lying on his side and squashed by a landing
    val ink = PipInk(PxPalette.YELLOW, PxPalette.MINT, PxPalette.CREAM, PxPalette.NIGHT, PxPalette.ORANGE, PxPalette.EMBER)
    for (scale in listOf(.75f, 1.5f, 1.65f, 2f)) for (angle in listOf(0f, .07f, .5f, .95f, 1.57f)) for (squash in listOf(0f, .6f)) {
      val cv = PxCanvas(72, 128); cv.fill(PxPalette.INK); val pip = PxPip(); pip.snap(Pose())
      pip.draw(cv, 36.3f, 60.6f, scale, angle, squash, ink, st = PipStyle(nubs = false))
      smoothOutline({ i, j -> cv[i, j] != PxPalette.INK }, 72, 128)?.let { fail("scale $scale, angle $angle, squash $squash: $it") } }
  }

  @Test fun theSmoothCheckCatchesALump() {
    // a raw sampled ellipse has lumps at some sizes; the evened one at the same size has none (so the check can fail)
    var rawLumpy = 0
    for (r in 6..40) { val rx = r * .61f; val ry = r * .59f
      val raw = { i: Int, j: Int -> val dx = i + .5f - 36; val dy = j + .5f - 64; (dx / rx).pow(2) + (dy / ry).pow(2) <= 1f }
      if (smoothOutline(raw, 72, 128) != null) rawLumpy++
      val sp = PxEllipse.spans(36, 64, rx, ry); assertNull("evened r $r", smoothOutline({ i, j -> sp.inside(i, j) }, 72, 128)) }
    assertTrue("some raw ellipses are lumpy ($rawLumpy)", rawLumpy > 0)
  }

  @Test fun roundHeadHasNubsShadowAndTheFirstCutFace() {
    // upright at 2 lights a face unit, face centre (36, 60): head 12.2 by 11.8 units about (36, 59.2)
    val cv = PxCanvas(72, 128); val pip = PxPip(); pip.snap(Pose()); pip.draw(cv, 36f, 60f, 2f)
    assertEquals("body", PxPalette.YELLOW, cv[36, 50]); assertEquals("shadow low on the left", PxPalette.MINT, cv[14, 66])
    assertEquals("no shadow on the upper right", PxPalette.YELLOW, cv[55, 52])
    assertEquals("a nub above the left side", PxPalette.CREAM, cv[27, 35]); assertEquals("and the right", PxPalette.CREAM, cv[45, 35])
    assertEquals("nothing between the nubs", 0, cv[36, 33])
    assertEquals("a tall white eye", PxPalette.CREAM, cv[25, 55]); assertEquals("white, two units up", PxPalette.CREAM, cv[25, 51])
    assertEquals("the small mouth", PxPalette.NIGHT, cv[36, 71]); assertEquals("a cheek", PxPalette.ORANGE, cv[20, 65])
    assertEquals("round: no corner", 0, cv[14, 40]); assertEquals("nor below", 0, cv[14, 80])
  }

  @Test fun tippedRoomSendsHimToTheLowSideAndBackHome() {
    val room = PxRoom(PxCanvas(72, 128)); var t = 0f
    repeat(180) { room.step(t, 1 / 60f, sin(-.95f), cos(-.95f), 0f); t += 1 / 60f }
    assertTrue("he slid to the left wall: ${room.px}", room.px < room.homeX - 8f)
    assertTrue("and turned with gravity: ${room.fall.angle}", room.fall.angle > .5f)
    repeat(240) { room.step(t, 1 / 60f, 0f, 1f, 0f); t += 1 / 60f }
    assertEquals("back on his spot", room.homeX, room.px, .3f); assertEquals(0f, room.fall.angle, .05f)
  }

  @Test fun threeHardSwingsAreAShake() {
    val s = Shake(); var fired = 0
    // (the first 2.6 s after start count as just after a shake, as on the phone)
    for (ms in 5000L..5900L step 20L) { val x = 16f * sin(ms / 1000f * 2f * PI.toFloat() * 5.5f); if (s.feed(x, 0f, 0f, ms)) fired++ }
    assertEquals(1, fired)
    val calm = Shake(); assertFalse((5000L..5900L step 20L).any { calm.feed(6f * sin(it / 80f), 0f, 0f, it) })
  }

  @Test fun keepingAnEyeOutShowsLensesWithPupils() {
    fun draw(p: Pose): PxCanvas { val cv = PxCanvas(72, 128); val pip = PxPip(); pip.snap(p); pip.draw(cv, 36f, 60f, 2f); return cv }
    val plain = draw(Pose()); val lens = draw(Pose(lens = 1f, px = 1.5f))
    // his left eye's centre: white in a plain eye, a dark pupil near the middle of a lens
    val ex = (36 - 5.5f * 2).toInt(); val ey = (60 - 2.5f * 2).toInt()
    assertEquals(PxPalette.CREAM, plain[ex, ey])
    assertTrue("a dark pupil appears in the lens", (-2..4).any { d -> lens[ex + d, ey] == PxPalette.NIGHT })
  }

  @Test fun captionsFitTheScreen() { for (c in listOf("BREATHE IN", "WITH ME", "SURPRISED", "SHAKE")) assertTrue(PxFont.width(c) <= 68) }
}
