package com.arbos.pip

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

/** The new look in the app (PxFace.kt): LightFace's frame drawn round in his room, in the sixteen colours only. */
class PxFaceTest {
  private val dark = FloatArray(COLS * ROWS) { .2f }

  private fun run(f: PxFace.Frame, secs: Float = 1f, lights: FloatArray = dark, face: PxFace = PxFace()): PxFace {
    var t = 0f; while (t < secs) { face.step(f, t, lights); t += 1 / 60f }; return face }
  private fun PxFace.count(c: Int) = out.count { it == c }
  /** The middle of his white eyes and nubs (the amber room has no other white), in this picture's lights. */
  private fun PxFace.body(): Pair<Float, Float> { var x = 0f; var y = 0f; var n = 0
    for (q in out.indices) if (out[q] == PxPalette.CREAM) { x += q % PxFace.W; y += q / PxFace.W; n++ }
    assertTrue("he is in the room", n > 10); return x / n to y / n }

  @Test fun onlyTheSixteenColoursOrClear() {
    val f = PxFace.Frame().apply { sleeping = true; thinking = true; glyph = 1f; glyphRows = listOf("0110", "1111", "0110"); tapAge = .2f; tapX = 36f; tapY = 50f }
    val face = run(f)
    assertTrue(face.out.all { it in -1..15 }); assertTrue(face.lights.all { it == -1 })
    f.covered = true; run(f, 1f, FloatArray(COLS * ROWS) { (it % COLS) / (COLS - 1f) }, face)
    assertTrue(face.lights.all { it in 0..15 }); assertTrue("every old light shows once covered", face.lights.none { it < 0 })
  }

  @Test fun theRoomFloatsOnTheAppsColour() {
    val face = run(PxFace.Frame())
    assertEquals("the corners are clear", -1, face.out[0]); assertEquals(-1, face.out[face.out.size - 1])
    assertTrue("a frame, a wall and a floor", face.count(face.room.theme.frame) > 100 && face.count(face.room.theme.wall) > 500)
    assertTrue("his round face: white eyes", face.count(PxPalette.CREAM) > 10)
  }

  @Test fun heSlidesToTheWallTheOldBoxSlidesHimTo() {
    val mid = run(PxFace.Frame()).body().first
    val left = run(PxFace.Frame().apply { slide = -PxFace.WALL }).body().first
    val right = run(PxFace.Frame().apply { slide = PxFace.WALL; gx = .8f; gy = .6f }).body().first
    assertTrue("left of the middle: $left < $mid", left < mid - 12); assertTrue("right: $right > $mid", right > mid + 12)
    // and never through the wall
    val far = run(PxFace.Frame().apply { slide = 3 * PxFace.WALL })
    assertTrue("his round head stays inside", far.pipX + PipStyle().rx * far.scale <= far.room.right)
    for (q in far.out.indices) if (far.out[q] == PxPalette.CREAM) assertTrue(q % PxFace.W < far.room.right)
  }

  @Test fun onHisSideAllOfHimStaysInTheRoom() {
    // a dodge (Touch.kt) moves him 6.5 face units on top of the slide; the alarm pose tilts him
    val poses = listOf(Pose(), Pose(x = -6.5f, tilt = -.1f), Pose(x = 6.5f, tilt = .1f), Pose(y = -3.4f, tilt = .13f))
    for (turn in listOf(-1.57f, -.8f, 0f, .8f, 1.57f, 3.14f)) for (slide in listOf(-3 * PxFace.WALL, 0f, 3 * PxFace.WALL)) for (p in poses) {
      val face = run(PxFace.Frame().apply { this.turn = turn; this.slide = slide; this.face = p.arr() }, .3f)
      // the frame hides his edges if he pokes into it, so look outside it: the clear margin round the room stays clear
      for (j in 0 until PxFace.H) for (i in listOf(0, PxFace.W - 1)) assertEquals("turn $turn, slide $slide, $p: $i,$j", -1, face.out[j * PxFace.W + i])
      for (q in face.out.indices) { val c = face.out[q]; if (c != PxPalette.CREAM && c != PxPalette.MINT) continue
        val i = q % PxFace.W; val j = q / PxFace.W + PxFace.TOP
        assertTrue("turn $turn, slide $slide: his light at $i,$j is inside", i >= face.room.left && i < face.room.right && j < face.room.floor + 2) } }
  }

  @Test fun tiltedAndShakenNothingLeavesTheFrame() {
    for (g in listOf(-1f, -.6f, .6f, 1f)) for (shake in listOf(0f, 1.5f)) {
      val face = run(PxFace.Frame().apply { gx = g; gy = sqrt(1 - g * g); this.shake = shake }, 2f)
      for (j in 0 until PxFace.H) for (i in listOf(0, PxFace.W - 1)) assertEquals("gx $g, shake $shake: $i,$j", -1, face.out[j * PxFace.W + i]) }
  }

  @Test fun lessMovementKeepsTheRoomStillWhenTheTiltChanges() {
    val upright = run(PxFace.Frame().apply { calm = true }, 1.5f).out.copyOf()
    val tilted = run(PxFace.Frame().apply { calm = true; gx = .8f; gy = .6f; shake = 1.5f }, 1.5f).out
    assertArrayEquals("with Movement: Less, the plant, lamp, books and stones do not lean", upright, tilted)
    assertFalse("they do with Full", upright.contentEquals(run(PxFace.Frame().apply { gx = .8f; gy = .6f }, 1.5f).out))
  }

  @Test fun aFingerOnHisEyeIsMeasuredOnHisEye() {
    // slid to the left wall, mid-dodge to the right (his own shift moves his face too)
    val face = run(PxFace.Frame().apply { slide = -PxFace.WALL; this.face = Pose(x = 4f).arr() })
    val (x, y) = face.aim(face.faceX, face.faceY); assertEquals(0f, x, 1e-4f); assertEquals(0f, y, 1e-4f)
    // and faceX is where his face is really drawn: the middle of his white eyes and nubs
    assertEquals(face.body().first + .5f, face.faceX, 1.2f)
    // his eyes' white is 2.5 face units above faceY
    var ey0 = 0f; var n = 0; for (q in face.out.indices) if (face.out[q] == PxPalette.CREAM && q / PxFace.W > face.faceY - 6) { ey0 += q / PxFace.W + .5f; n++ }
    assertEquals(face.faceY - 2.5f * face.scale, ey0 / n, 1.5f)
    // his right eye (5.5 face units right, 2.5 up, at one light a unit): where the old box had it, about .3 across
    val (ex, ey) = face.aim(face.faceX + 5.5f * face.scale, face.faceY - 2.5f * face.scale)
    assertEquals(5.5f / 18f, ex, 1e-3f); assertEquals(-2.5f / 13.5f, ey, 1e-3f)
    // wherever he has slid to
    val mid = run(PxFace.Frame()); assertTrue(face.faceX < mid.faceX - 10)
  }

  @Test fun turningAndSquashingChangeHim() {
    val still = run(PxFace.Frame()).out.copyOf()
    assertFalse(still.contentEquals(run(PxFace.Frame().apply { turn = 1.2f }).out))
    assertFalse(still.contentEquals(run(PxFace.Frame().apply { squash = .8f }).out))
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
    var differ = 0; for (j in 50..66) for (i in 29..45) if (with.out[(j - PxFace.TOP) * PxFace.W + i] != without.out[(j - PxFace.TOP) * PxFace.W + i]) differ++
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
  }
}
