package com.arbos.pip

import kotlin.math.*
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class FallTest {
  private val screens = listOf(36f to 80.4f, 36f to 48f, 36f to 36f, 64f to 36f, 91f to 36f)
  private class Run(val room: Room = Room(36f, 80f)) {
    val r = Roamer(Random(5)).also { it.place(room, false) }
    val f = r.fall
    val s = Sense()
    var t = 0.0
    fun go(x: Float, y: Float, n: Int = 1, dt: Float = .02f) {
      s.gravity = PaperGravity(x, y)
      repeat(n) {
        t += dt
        r.step(t, dt, s, 0L, 1)
        if (f.active) {
          assertTrue(r.x in f.halfWidth..(r.room.cols - f.halfWidth))
          assertTrue(r.y in f.halfHeight..(r.room.rows - f.halfHeight))
        }
      }
    }
  }

  @Test fun naturalSensorAxesMapToTheDisplay() {
    val down = PaperGravity(0f, 1f)
    val right = PaperGravity(1f, 0f)
    val g = 9.8f
    listOf(0f to g, g to 0f, 0f to -g, -g to 0f).forEachIndexed { rotation, (x, y) ->
      val d = PaperGravity.display(x, y, rotation)
      val r = PaperGravity.display(-y, x, rotation)
      assertEquals(down.x, d.x, 0f); assertEquals(down.y, d.y, 0f)
      assertEquals(right.x, r.x, 0f); assertEquals(right.y, r.y, 0f)
    }
  }

  @Test fun ordinaryHoldFlatAndSmallChangesLeaveRoamingAlone() = with(Run()) {
    for (y in listOf(1f, .8f, .64f, .83f, .05f, 0f)) {
      go(.16f, y, 50)
      assertFalse(f.active)
      assertEquals(room.middle.x, r.x, 0f); assertEquals(room.middle.y, r.y, 0f)
    }
    go(.51f, .62f)
    assertTrue(f.active)
    go(.34f, .65f)
    assertTrue(f.active)
    go(.1f, .8f, 200)
    assertFalse(f.active)
  }

  @Test fun deliberateDownhillPitchFromNormalHoldReachesBottom() = with(Run()) {
    go(0f, .43f, 50)
    go(0f, .97f, 250)
    assertEquals(room.rows - f.halfHeight, r.y, .01f)
    assertFalse(r.moving)
    go(0f, .43f, 200)
    assertFalse(f.active)
    assertEquals(room.yMax, r.y, .01f)
  }

  @Test fun sustainedGravityReachesRealEdgesTurnsAndSleeps() {
    for ((w, h) in screens) for (lock in listOf(true, false)) {
      for ((x, y) in listOf(1f to 0f, -1f to 0f, 0f to -1f, .7f to .7f, -.7f to -.7f)) {
        with(Run(Room(w, h, lock = lock))) {
          go(x, y, 300)
          assertTrue(f.active)
          assertFalse(r.moving)
          assertEquals(0f, f.squash, 0f)
          assertEquals(-atan2(x, y), f.angle, .001f)
          if (x != 0f) assertEquals(if (x < 0) f.halfWidth else w - f.halfWidth, r.x, .01f)
          if (y != 0f) assertEquals(if (y < 0) f.halfHeight else h - f.halfHeight, r.y, .01f)
          val sx = r.x; val sy = r.y
          go(x, y, 400, .09f)
          assertFalse(r.moving)
          assertEquals(sx, r.x, .001f); assertEquals(sy, r.y, .001f)
          go(0f, .85f)
          assertTrue(hypot(r.x - sx, r.y - sy) < 1f)
          go(0f, .85f, 250)
          assertFalse(f.active)
          assertEquals(sx.coerceIn(room.xMin, room.xMax), r.x, .02f)
          assertEquals(sy.coerceIn(room.yMin, room.yMax), r.y, .02f)
          assertEquals(0f, f.angle, .001f)
        }
      }
    }
  }

  @Test fun reversingTiltPreservesMomentumThenBouncesAndQuiets() = with(Run(Room(80f, 36f))) {
    go(1f, 0f, 12)
    val before = r.x
    go(-1f, 0f)
    assertTrue(r.x > before)
    var hit = false; var rebound = false
    repeat(220) {
      go(-1f, 0f)
      if (f.squash > 0) hit = true
      if (hit && r.x > f.halfWidth + .1f) rebound = true
    }
    assertTrue(hit && rebound)
    assertFalse(r.moving)
    repeat(100) {
      go(-1f, .03f)
      assertEquals(0f, f.squash, 0f)
      assertFalse(r.moving)
    }
  }

  @Test fun interruptionsAndAccessibilityCancelMotion() = with(Run()) {
    r.force("PRESS", s)
    go(0f, -1f, 80)
    assertNull(r.act)
    s.busy = true
    go(1f, 0f, 250)
    assertFalse(f.active)
    assertEquals(room.middle.x, r.x, 0f); assertEquals(room.middle.y, r.y, 0f)
    s.busy = false
    go(0f, -1f, 100)
    s.reduced = true
    go(1f, 0f, 100)
    assertFalse(f.active); assertEquals(0f, f.angle, 0f)
    assertTrue(r.y in room.yMin..room.yMax)
    assertFalse(r.moving)
  }

  @Test fun stayMiddleLeansOnlyALittleThenReturns() = with(Run()) {
    s.roam = false
    go(.7f, -.7f, 200)
    assertTrue(r.x > room.middle.x && r.y < room.middle.y)
    assertTrue(hypot(r.x - room.middle.x, r.y - room.middle.y) < 2f)
    assertTrue(abs(f.angle) in .01f.. .15f)
    assertFalse(r.moving)
    go(0f, 1f, 200)
    assertEquals(room.middle.x, r.x, 0f); assertEquals(room.middle.y, r.y, 0f)
    assertFalse(f.active)
  }

  @Test fun resizeDuringFallThenResumeRoamingInTheNewBand() = with(Run()) {
    go(.6f, .8f, 130)
    val next = Room(72f, 36f, lock = true)
    r.place(next, true)
    assertTrue(r.y <= next.rows - f.halfHeight)
    go(-1f, 0f, 180)
    assertEquals(f.halfWidth, r.x, .01f)
    go(0f, 1f, 200)
    assertFalse(f.active)
    assertTrue(r.y in next.yMin..next.yMax)
    go(0f, 1f, 350, .09f)
    assertTrue(r.did.isNotEmpty())
  }

  @Test fun allAnglesAndIrregularFramesStayBounded() {
    val rng = Random(23)
    for ((w, h) in screens) with(Run(Room(w, h))) {
      repeat(1200) {
        val a = it * PI.toFloat() / 180
        go(sin(a), cos(a), dt = rng.nextFloat() * .24f)
        val c = cos(a); val b = sin(a)
        val v = Pose(lx = 5f, ly = -3f, brow = 1f, bR = 1.5f).arr()
        for (edge in listOf(0f, w)) {
          val center = fitFace(edge, w, c, -b, v)
          for (x in listOf(-1.6f, 11.6f)) for (dx in listOf(-2.95f, 2.95f)) for (dy in listOf(-3.85f, 3.85f)) {
            assertTrue(center + c * (x + dx) - b * (dy - 5.5f) in .499f..(w - .499f))
          }
        }
      }
    }
  }
}
