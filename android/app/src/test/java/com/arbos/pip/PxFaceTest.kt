package com.arbos.pip

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

/** The new look in the app (PxFace.kt): LightFace's frame drawn round in his room, in the sixteen colours only, with
 *  real gravity in every direction (PxBody). */
class PxFaceTest {
  private val dark = FloatArray(COLS * ROWS) { .2f }

  private fun run(f: PxFace.Frame, secs: Float = 1f, lights: FloatArray = dark, face: PxFace = PxFace(), each: (PxFace) -> Unit = {}): PxFace {
    var t = 0f; while (t < secs) { face.step(f, t, lights); each(face); t += 1 / 60f }; return face }
  private fun PxFace.count(c: Int) = out.count { it == c }
  /** The middle of his white eyes and nubs (the amber room has no other white), in this picture's lights. */
  private fun PxFace.body(): Pair<Float, Float> { var x = 0f; var y = 0f; var n = 0
    for (q in out.indices) if (out[q] == PxPalette.CREAM) { x += q % PxFace.W; y += q / PxFace.W; n++ }
    assertTrue("he is in the room", n > 10); return x / n to y / n }
  /** Gravity pointing at [deg] degrees: 0 down (upright), 90 to the left wall, 180 up (upside down), 270 to the right. */
  private fun held(deg: Float, calm: Boolean = false) = PxFace.Frame().apply { val a = deg / 180f * PI.toFloat(); gx = -sin(a); gy = cos(a); this.calm = calm }
  private fun near(a: Float, b: Float) = abs(atan2(sin(a - b), cos(a - b)))
  /** The picture is the frame from edge to edge: beside the casing and outside the frame's round corners stays clear. */
  private fun outside(fc: PxFace, what: String) {
    for (j in 0 until 7) for (i in listOf(0, 1, PxFace.W - 2, PxFace.W - 1)) assertEquals("$what: $i,$j", -1, fc.out[j * PxFace.W + i])
    for (i in listOf(0, PxFace.W - 1)) assertEquals("$what: bottom corner $i", -1, fc.out[(fc.H - 1) * PxFace.W + i]) }

  @Test fun onlyTheSixteenColoursOrClear() {
    val f = PxFace.Frame().apply { sleeping = true; thinking = true; glyph = 1f; glyphRows = listOf("0110", "1111", "0110"); tapAge = .2f; tapX = 36f; tapY = 50f }
    val face = run(f)
    assertTrue(face.out.all { it in -1..15 }); assertTrue(face.lights.all { it == -1 })
    f.covered = true; run(f, 1f, FloatArray(COLS * ROWS) { (it % COLS) / (COLS - 1f) }, face)
    assertTrue(face.lights.all { it in 0..15 }); assertTrue("every old light shows once covered", face.lights.none { it < 0 })
    // and the tallest room too, upside down and asleep
    val tall = run(held(180f).apply { sleeping = true; glyph = 1f; glyphRows = listOf("11", "11") }, 2f, face = PxFace(rows = PxFace.ROWS_MAX))
    assertTrue(tall.out.all { it in -1..15 })
  }

  @Test fun theRoomFloatsOnTheAppsColour() {
    val face = run(PxFace.Frame())
    assertEquals("the corners are clear", -1, face.out[0]); assertEquals(-1, face.out[face.out.size - 1])
    assertTrue("a frame, a wall and a floor", face.count(face.room.theme.frame) > 100 && face.count(face.room.theme.wall) > 500)
    assertTrue("his round face: white eyes", face.count(PxPalette.CREAM) > 10)
  }

  @Test fun theRoomFillsTheBoxItIsGiven() {
    assertEquals(PxFace.ROWS_MIN, PxFace.rowsFor(.5f)); assertEquals(PxFace.ROWS_MAX, PxFace.rowsFor(3f)); assertEquals(91, PxFace.rowsFor(1.3f))
    val short = PxFace(); val tall = PxFace(rows = 100)
    assertEquals(100, tall.H); assertEquals(100 * PxFace.W, tall.out.size)
    assertEquals("only the wall grows: the ceiling stays", short.room.top, tall.room.top)
    assertEquals(21, tall.room.floor - short.room.floor)
    assertTrue("the frame reaches the bottom of the picture", run(PxFace.Frame(), face = tall).out.takeLast(PxFace.W * 3).any { it >= 0 })
  }

  @Test fun heIsBiggerThanIn028() {
    // 0.28 drew him at one light a face unit; now 1.25, so his round head is about 30 lights across
    val face = run(PxFace.Frame()); assertEquals(1.25f, face.scale)
    val head = face.body.reach(1f, 0f) + face.body.reach(-1f, 0f); assertTrue("$head lights across", head in 30f..34f)
  }

  // ---- real gravity in every direction (owner, 2 January 2027)

  @Test fun uprightHeSitsOnTheFloor() {
    val face = run(held(0f), 2f); val b = face.body
    assertEquals("on the floor", b.bottom - b.reach(0f, 1f), b.y, .01f); assertEquals(0f, b.angle, .01f)
    assertEquals("at his spot", b.homeX, b.x, .5f)
    assertTrue("clear of the pebble tower", face.room.pebbles.none { it.free })
  }

  @Test fun upsideDownHeFallsToTheCeilingAndLandsThere() {
    var squashed = 0f; var hit = 0f
    val face = run(held(180f), 2.5f) { squashed = max(squashed, it.body.squash); hit = max(hit, it.body.hits.maxOrNull() ?: 0f); it.body.hits.clear() }
    val b = face.body
    assertEquals("his outline meets the ceiling", b.top + b.reach(0f, -1f), b.y, .05f)
    assertTrue("turned upside down, the right way up for him: ${b.angle}", near(b.angle, PI.toFloat()) < .05f)
    assertTrue("he landed with his squash: $squashed", squashed > .3f); assertTrue("and a bump: $hit", hit > PxBody.LOUD)
    assertEquals("a big turn is a moment of alarm", 1, b.flips)
    // drawn there too: his white is in the top part of the room
    assertTrue(face.body().second + PxFace.TOP < (face.room.top + face.room.floor) / 2)
  }

  @Test fun onHisSideHeEndsUpAgainstThatWall() {
    for ((deg, left) in listOf(90f to true, 270f to false)) {
      val face = run(held(deg), 2.5f); val b = face.body
      if (left) assertEquals("against the left wall", b.left + b.reach(-1f, 0f), b.x, .05f) else assertEquals("against the right wall", b.right - b.reach(1f, 0f), b.x, .05f)
      val want = if (left) PI.toFloat() / 2 else -PI.toFloat() / 2
      assertTrue("$deg: feet to the wall, ${b.angle}", near(b.angle, want) < .05f)
      val (x, _) = face.body(); val mid = PxFace.W / 2f
      assertTrue("$deg: drawn at that side, $x", if (left) x < mid - 8 else x > mid + 8)
    }
  }

  @Test fun backUprightHeFallsBackDown() {
    val face = run(held(180f), 2f); run(held(0f), 2.5f, face = face); val b = face.body
    assertEquals("back on the floor", b.bottom - b.reach(0f, 1f), b.y, .05f); assertTrue("upright again", near(b.angle, 0f) < .05f)
    // and all the way round, in steps
    for (deg in listOf(90f, 180f, 270f, 360f)) run(held(deg), 1.5f, face = face)
    assertEquals(b.bottom - b.reach(0f, 1f), b.y, .05f); assertTrue(near(b.angle, 0f) < .05f)
  }

  @Test fun aGentleSlopeRollsHimAndLevelHoldsHim() {
    val level = run(held(3f), 2f).body; assertEquals("a shaky hand does not roll him", level.homeX, level.x, .5f)
    val slope = run(held(25f), 2f).body; assertEquals("a real slope rolls him to the low wall", slope.left + slope.reach(-1f, 0f), slope.x, .5f)
  }

  @Test fun theLooseThingsFallTheSameWay() {
    val up = run(held(180f), 3f)
    val mid = (up.room.top + up.room.floor) / 2f
    assertTrue("upside down the stones lie on the ceiling", up.room.pebbles.all { it.y < up.room.top + it.ry + 1f && it.y < mid })
    val side = run(held(90f), 3f)
    assertTrue("on the left side they lie against the left wall", side.room.pebbles.all { it.x < side.room.left + it.rx + 1f })
    val flat = run(held(0f), 3f)
    assertTrue("upright the tower stands", flat.room.pebbles.none { it.free })
    assertTrue("the books lean with it", abs(run(held(180f), 1f).room.books[0].a) > .3f)
  }

  @Test fun flatOnATableTheTowerStands() {
    // flat, gravity on the screen is about nothing: no way is down, so nothing falls (Nemesis, 2 January 2027)
    val flat = run(PxFace.Frame().apply { gx = .01f; gy = .02f }, 4f)
    assertTrue("the tower still stands", flat.room.pebbles.none { it.free })
    // and stones that did come loose stop spinning once they lie somewhere
    val up = run(held(180f), 2f); run(PxFace.Frame().apply { gx = 0f; gy = .02f }, 5f, face = up)
    assertTrue("they settle", up.room.pebbles.all { abs(it.av) < .5f })
  }

  @Test fun upsideDownTheBooksHangStillInAShakyHand() {
    // a real phone held upside down is never exactly straight: the books hang one way and stay
    val face = PxFace(); val f = held(180f); var t = 0f; val rnd = java.util.Random(4); var flips = 0; var last = 0f
    while (t < 8f) { f.gx = (rnd.nextFloat() - .5f) * .01f; face.step(f, t, dark); val a = face.room.books[0].a
      if (t > 2f && a * last < 0f) flips++; last = a; t += 1 / 60f }
    assertEquals("the books changed side $flips times", 0, flips)
    // but a clear lean the other way does swing them over
    f.gx = .3f; f.gy = -.9f; run(f, 2f, face = face); val right = face.room.books[0].a
    f.gx = -.3f; run(f, 2f, face = face); assertTrue(right * face.room.books[0].a < 0f)
  }

  @Test fun aBrokenSensorReadingDoesNotLoseHim() {
    val b = PxBody(5f, 67f, 42f, 96f, PxFace.SCALE); b.step(1 / 60f, Float.NaN, 1f, 0f); b.step(1 / 60f, 0f, Float.POSITIVE_INFINITY, 0f)
    assertTrue(b.x.isFinite() && b.y.isFinite() && b.angle.isFinite())
    repeat(60) { b.step(1 / 60f, 0f, 1f, 0f) }; assertEquals(b.bottom - b.reach(0f, 1f), b.y, .05f)
  }

  @Test fun lessMovementKeepsHimOnHisFloorWhateverTheTurn() {
    val upright = run(held(0f, calm = true), 1.5f).out.copyOf()
    for (deg in listOf(90f, 180f, 270f)) {
      val face = run(held(deg, calm = true).apply { shake = 1.5f }, 1.5f)
      assertArrayEquals("with Movement: Less, $deg: he, the plant, lamp, books and stones stay put", upright, face.out)
      assertEquals(0f, face.body.angle, 0f) }
    assertFalse("they do move with Full", upright.contentEquals(run(held(180f), 1.5f).out))
  }

  @Test fun inEveryDirectionAllOfHimStaysInTheRoom() {
    // a dodge (Touch.kt) moves him 6.5 face units; the alarm pose tilts him; a hard landing squashes him
    val poses = listOf(Pose(), Pose(x = -6.5f, tilt = -.1f), Pose(x = 6.5f, tilt = .1f), Pose(y = -3.4f, tilt = .13f), Pose(y = 3.4f))
    for (deg in listOf(0f, 45f, 90f, 135f, 180f, 225f, 270f, 315f)) for (p in poses) {
      val f = held(deg).apply { face = p.arr() }
      run(f, 1.6f) { fc ->
        // the clear margin round the frame stays clear, and his white and shadow stay inside the room
        outside(fc, "$deg, $p")
        for (q in fc.out.indices) { val c = fc.out[q]; if (c != PxPalette.CREAM && c != PxPalette.MINT) continue
          val i = q % PxFace.W + PxFace.X0; val j = q / PxFace.W + PxFace.TOP
          assertTrue("$deg, $p: his light at $i,$j is inside", i >= fc.room.left && i < fc.room.right && j >= fc.room.top && j < fc.room.floor + 1) } } }
  }

  @Test fun tiltedAndShakenNothingLeavesTheFrame() {
    for (deg in listOf(0f, 60f, 120f, 180f, 240f, 300f)) for (shake in listOf(0f, 1.5f)) {
      val face = run(held(deg).apply { this.shake = shake }, 2f)
      outside(face, "$deg, shake $shake")
      assertTrue(face.body.x in face.body.left..face.body.right && face.body.y in face.body.top..face.body.bottom) }
  }

  @Test fun aFingerOnHisEyeIsMeasuredOnHisEye() {
    // against the left wall, mid-dodge (his own shift moves his face too)
    val face = run(held(90f).apply { this.face = Pose(x = 4f).arr() }, 2f)
    val (x, y) = face.aim(face.faceX, face.faceY); assertEquals(0f, x, 1e-4f); assertEquals(0f, y, 1e-4f)
    // his right eye, where the old box had it
    val (ex, ey) = face.aim(face.faceX + 5.5f * face.scale, face.faceY - 2.5f * face.scale)
    assertEquals(5.5f / 18f, ex, 1e-3f); assertEquals(-2.5f / 13.5f, ey, 1e-3f)
    // and faceX follows him: upright he is in the middle, and his face is where his white is drawn
    val mid = run(PxFace.Frame(), 1f); assertTrue(face.faceX < mid.faceX - 10)
    assertEquals(mid.body().first + .5f, mid.faceX, 1.5f)
  }

  @Test fun turningAndSquashingChangeHim() {
    val still = run(PxFace.Frame()).out.copyOf()
    assertFalse(still.contentEquals(run(held(90f), 1f).out))
    assertFalse("his own walk to the edge moves him", still.contentEquals(run(PxFace.Frame().apply { slide = PxFace.WALL }).out))
  }

  @Test fun heWearsTheFaceHeIsGiven() {
    val base = run(PxFace.Frame()).out.copyOf()
    assertFalse("a dizzy face shows", base.contentEquals(run(PxFace.Frame().apply { face = Touch.dizzy(1f).arr() }).out))
    assertFalse("a purr shows", base.contentEquals(run(PxFace.Frame().apply { face = Touch.purr(1f).arr() }).out))
    assertFalse("a blink shows", base.contentEquals(run(PxFace.Frame().apply { blink = 0f }).out))
  }

  @Test fun aCardsPictureShowsInHisWindow() {
    val f = PxFace.Frame().apply { art = 1f; pic = { x, y -> (x + y) % 2 == 0 } }
    val with = run(f); val without = run(PxFace.Frame())
    // the window's middle (world 37, 58) is the picture's middle
    var differ = 0; for (j in 50..66) for (i in 29..45) { val q = (j - PxFace.TOP) * PxFace.W + i - PxFace.X0; if (with.out[q] != without.out[q]) differ++ }
    assertTrue("$differ lights of the window changed", differ > 100)
  }

  @Test fun coveredHeGivesWayToHisOldLightsLightByLight() {
    val f = PxFace.Frame().apply { covered = true }; val face = PxFace(); face.step(f, 0f, dark)
    assertTrue("it swaps gradually, not in one frame", face.covered in .01f..0.9f)
    run(f, 1f, dark, face); assertEquals(1f, face.covered)
    f.covered = false; run(f, 1f, dark, face); assertEquals(0f, face.covered); assertTrue(face.lights.all { it == -1 })
  }

  @Test fun brightLightsAreWhiteAndTheAirStaysDark() {
    val face = PxFace()
    assertEquals(PxPalette.CREAM, face.ramp(1f, 3, 3)); assertEquals(PxPalette.NIGHT, face.ramp(0f, 3, 3))
    var dim = 0; for (i in 0 until 8) for (j in 0 until 8) if (face.ramp(.2f, i, j) in listOf(PxPalette.NIGHT, PxPalette.UMBER)) dim++
    assertEquals("his air is night or umber", 64, dim)
  }

  @Test fun aStillRoomDoesNotAskToBeDrawnAgain() {
    val face = PxFace(); val f = PxFace.Frame().apply { calm = true }; var t = 0f
    repeat(30) { face.step(f, t, dark); t += 1 / 60f }
    val v = face.version; face.step(f, t, dark)
    // stars twinkle slowly, so allow the odd change, but not every frame for a second
    var changes = 0; repeat(60) { val before = face.version; t += 1 / 60f; face.step(f, t, dark); if (face.version != before) changes++ }
    assertTrue("$changes redraws in a still second", changes < 40); assertTrue(v > 0)
    // and upright, at rest, with Full movement: he settles, so the room settles too
    val full = PxFace(); val g = PxFace.Frame(); t = 0f; repeat(120) { full.step(g, t, dark); t += 1 / 60f }
    changes = 0; repeat(60) { val before = full.version; t += 1 / 60f; full.step(g, t, dark); if (full.version != before) changes++ }
    assertTrue("$changes redraws upright at rest", changes < 40)
  }
}
