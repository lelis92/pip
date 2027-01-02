package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

/** The den's rigid bodies (DenPhysics.kt): at rest, under gravity every way, shaken, and the pebble tower. */
class DenPhysicsTest {
  /** A closed box 100 by 130 lights, walls 10 thick, like the den's inside. */
  private fun room(): DenWorld = DenWorld().apply {
    fun wall(cx: Float, cy: Float, hw: Float, hh: Float) = add(DenBody(listOf(DenPoly.box(hw, hh)), 0f, .7f, 0f, "wall").apply { place(cx, cy) })
    wall(50f, 135f, 60f, 5f); wall(50f, -5f, 60f, 5f); wall(-5f, 65f, 5f, 80f); wall(105f, 65f, 5f, 80f)
  }
  private fun stone(w: DenWorld, x: Float, y: Float, rx: Float, ry: Float) = w.add(DenBody(listOf(DenPoly.oval(rx, ry, 12)), 1f, .8f, .12f, "stone").apply { place(x, y) })
  private fun tower(w: DenWorld): List<DenBody> { var y = 130f; return listOf(6f, 5.4f, 4.8f, 4.2f, 3.6f, 3f).map { rx -> val ry = 2.2f; y -= ry; val s = stone(w, 50f, y, rx, ry); y -= ry; s } }
  private fun run(w: DenWorld, seconds: Float) { repeat((seconds / DenWorld.STEP).toInt()) { w.step() } }
  private fun g(w: DenWorld, deg: Float, size: Float = 340f) { val a = deg / 180f * PI.toFloat(); w.gx = sin(a) * size; w.gy = cos(a) * size }

  @Test fun aStackAtRestStaysPutAndSleeps() {
    val w = room(); val t = tower(w); val start = t.map { it.x to it.y }
    run(w, 3f)
    for ((k, s) in t.withIndex()) { assertEquals("stone $k x", start[k].first, s.x, .25f); assertEquals("stone $k y", start[k].second, s.y, .35f) }
    assertTrue("the tower falls asleep", w.allAsleep)
    // asleep, it does not move at all: no jitter
    val before = t.map { Triple(it.x, it.y, it.a) }; run(w, 2f)
    assertEquals(before, t.map { Triple(it.x, it.y, it.a) })
  }

  @Test fun aSmallTiltDoesNotToppleIt() {
    val w = room(); val t = tower(w); run(w, 2f)
    g(w, 4f); run(w, 3f)
    assertTrue("the top stone stays up", t.last().y < 112f)
  }

  @Test fun aRealTiltTopplesIt() {
    val w = room(); val t = tower(w); run(w, 2f)
    g(w, 25f); run(w, 4f)
    assertTrue("the top stone came down: ${t.last().y}", t.last().y > 118f)
  }

  @Test fun gravityEveryWayTakesThingsToThatWall() {
    for ((deg, check) in listOf<Pair<Float, (DenBody) -> Boolean>>(0f to { it.y > 120f }, 90f to { it.x > 90f }, 180f to { it.y < 10f }, 270f to { it.x < 10f })) {
      val w = room(); val b = w.add(DenBody(listOf(DenPoly.box(3f, 5f)), 1f, .5f, .1f, "book").apply { place(50f, 65f) })
      g(w, deg); run(w, 3f)
      assertTrue("gravity at $deg degrees: book at ${b.x}, ${b.y}", check(b))
      assertTrue("it came to rest", hypot(b.vx, b.vy) < 2f)
    }
  }

  @Test fun upsideDownEverythingEndsOnTheCeilingAndBackAgain() {
    val w = room(); val t = tower(w); run(w, 1f)
    g(w, 180f); run(w, 4f)
    assertTrue(t.all { it.y < 20f })
    g(w, 0f); run(w, 4f)
    assertTrue(t.all { it.y > 110f })
  }

  @Test fun nothingLeavesTheRoom() {
    val w = room(); val t = tower(w) + List(6) { stone(w, 20f + it * 10f, 40f, 3f, 2f) }
    for (k in 0 until 40) { g(w, k * 47f, 340f + (k % 5) * 200f); run(w, .25f) }
    for (b in t) assertTrue("${b.x}, ${b.y}", b.x in 0f..100f && b.y in 0f..130f)
  }

  @Test fun aShakeGivesEnergyInProportion() {
    fun shaken(strength: Float): Float { val w = room(); tower(w); run(w, 2f); var e = 0f
      for (k in 0 until 60) { val s = if (k % 2 == 0) strength else -strength; w.gx = s; w.gy = 340f; run(w, 1 / 30f); e += w.energy() }
      return e }
    val none = shaken(0f); val soft = shaken(150f); val hard = shaken(600f)
    assertEquals("held still, nothing moves", 0f, none, 1e-3f)
    assertTrue("a soft shake moves things: $soft", soft > 50f)
    assertTrue("a hard shake moves them much more: $hard vs $soft", hard > soft * 3)
  }

  @Test fun sameInputsSameRoom() {
    fun once(): List<Float> { val w = room(); val t = tower(w); g(w, 30f); run(w, 2f); g(w, -60f); run(w, 2f); return t.flatMap { listOf(it.x, it.y, it.a) } }
    assertEquals(once(), once())
  }

  @Test fun aCompoundShelfHoldsABook() {
    val w = room()
    // an open shelf: a bottom, two sides and a top, with a book standing inside
    val shelf = w.add(DenBody(listOf(DenPoly.box(12f, 1f, 0f, 9f), DenPoly.box(1f, 10f, -11f, 0f), DenPoly.box(1f, 10f, 11f, 0f), DenPoly.box(12f, 1f, 0f, -9f)), .6f, .8f, .05f, "shelf"))
    shelf.place(50f, 120f)
    val book = w.add(DenBody(listOf(DenPoly.box(1.5f, 6f)), 1f, .6f, .05f, "book")); book.place(50f, 121f)
    run(w, 3f)
    assertTrue("the book stays inside: ${book.x}, ${book.y}", abs(book.x - shelf.x) < 11f && abs(book.y - shelf.y) < 9f)
  }
}
