package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

/** The den as a whole (DenRoom.kt): it stands at rest, falls every way, shakes, and Pip tidies the tower. */
class DenRoomTest {
  private fun run(r: DenRoom, s: Float, gx: Float = 0f, gy: Float = 1f, ax: Float = 0f, ay: Float = 0f) { repeat((s * 60).toInt()) { r.step(1 / 60f, gx, gy, ax, ay) } }
  private fun tilt(r: DenRoom, deg: Float, s: Float) { val a = deg / 180f * PI.toFloat(); run(r, s, sin(a), cos(a)) }
  private fun loose(r: DenRoom) = r.things.filter { it.kind == "stone" || it.kind == "book" || it.kind == "item" }

  @Test fun theRoomAtRestStaysPutAndSleeps() {
    val r = DenRoom(layout = DenLife.State(floor = "teapot", sill = "cup"))
    val start = r.things.map { it.body.x to it.body.y }
    run(r, 5f)
    assertEquals("no stone is off the tower", 0, r.fallen)
    for ((k, th) in r.things.withIndex()) { assertEquals("${th.name} x", start[k].first, th.body.x, .3f); assertEquals("${th.name} y", start[k].second, th.body.y, .3f) }
    assertTrue("everything but Pip sleeps", r.things.all { it.body.asleep })
    // asleep, nothing moves at all: no jitter, and nothing to draw anew
    val frozen = r.things.map { Triple(it.body.x, it.body.y, it.body.a) }; run(r, 2f)
    assertEquals(frozen, r.things.map { Triple(it.body.x, it.body.y, it.body.a) })
  }

  @Test fun aSteadyHandDoesNotToppleTheTowerButARealTiltDoes() {
    val r = DenRoom(); tilt(r, 6f, 3f); assertEquals("6 degrees: it stands", 0, r.fallen)
    val q = DenRoom(); tilt(q, 30f, 3f); assertTrue("30 degrees: it comes down (${q.fallen})", q.fallen >= 3)
  }

  @Test fun gravityEveryWayTakesEverythingToThatSide() {
    for ((deg, side) in listOf(0f to "floor", 90f to "right", 180f to "ceiling", 270f to "left")) {
      val r = DenRoom(layout = DenLife.State(floor = "ball")); val start = r.things.associate { it.name to (it.body.x to it.body.y) }; tilt(r, deg, 4f)
      for (th in loose(r)) { val b = th.body; val (x0, y0) = start.getValue(th.name)
        // to that side, or well on the way there and caught on something (the sill, the shelf, the pot)
        val ok = when (side) { "floor" -> b.y > r.floorY - 75f; "right" -> b.x > r.midX || b.x - x0 > 10f; "ceiling" -> b.y < r.midY || y0 - b.y > 10f; else -> b.x < r.midX || x0 - b.x > 10f }
        assertTrue("$deg degrees: ${th.name} at %.0f, %.0f".format(b.x, b.y), ok) }
      // and nothing ever leaves the room
      for (th in r.things) assertTrue("${th.name} inside", th.body.x in r.left - 1..r.right + 1 && th.body.y in r.ceil - 1..r.floorY + 1)
    }
  }

  @Test fun aShakeRattlesThingsInProportion() {
    fun shaken(g: Float): Float { val r = DenRoom(); run(r, 1f); var e = 0f
      repeat(90) { val s = if ((it / 3) % 2 == 0) g else -g; r.step(1 / 60f, 0f, 1f, s, 0f); e += r.world.energy() }
      return e }
    val none = shaken(0f); val soft = shaken(.4f); val hard = shaken(1.6f)
    assertEquals("held still, nothing moves", 0f, none, 1e-3f)
    assertTrue("a soft shake moves things: $soft", soft > 100f)
    assertTrue("a hard shake much more: $hard against $soft", hard > soft * 3)
  }

  @Test fun whenTheTowerFallsHeIsCrossThenRestacksItStoneByStone() {
    val r = DenRoom(); run(r, 1f)
    r.knockTower()
    var cross = false; var most = 0; var order = ArrayList<Int>(); var t = 0f
    while (t < 90f) { run(r, .5f); t += .5f; if (r.pip.moodFace != null && r.doing?.startsWith("Cross") == true) cross = true
      most = max(most, r.fallen)
      val back = r.stones.indices.filter { !r.stones[it].away }; for (k in back) if (k !in order) order += k
      if (r.fallen == 0 && t > 5f) break }
    assertTrue("it had fallen: $most", most >= 3)
    assertTrue("he was cross first", cross)
    assertEquals("the tower is whole again after ${t}s", 0, r.fallen)
    assertEquals("from the bottom up, one by one", order.sorted(), order)
    // and it stands: it is at rest where it belongs
    run(r, 2f); assertEquals(0, r.fallen)
  }

  @Test fun movementLessKeepsTheRoomStill() {
    val r = DenRoom(); r.calm = true; tilt(r, 120f, 3f); run(r, 2f, 0f, 1f, 2f, 0f)
    assertEquals(0, r.fallen); assertTrue(r.things.all { !it.away })
  }

  @Test fun caughtCarryingHeFreezesLooksAndPutsItDown() {
    val r = DenRoom(); r.caughtCarrying("teapot", "floor")
    var froze = false; var t = 0f
    while (t < 20f) { run(r, .1f); t += .1f; if (r.pip.act == DenPip.Act.FREEZE) froze = true; if (!r.caught && t > 3f) break }
    assertTrue("he froze when seen", froze)
    assertFalse("he finished", r.caught)
    val pot = r.things.first { it.item == "teapot" }; assertEquals("it is in its place", r.FLOOR_X, pot.body.x, 4f); assertFalse(pot.body.held)
  }

  @Test fun hisOwnRoutinesNeverKnockTheFurnitureOver() {
    for (ph in DenSky.Phase.entries) for (what in listOf("water", "pot", "shelf", "lamp", "window", "floor")) {
      val r = DenRoom(layout = DenLife.State(floor = "stool")); r.sky = DenSky.Now(ph, ph, 0f, .2f, 8f, .3f, 8.6f, 15.8f); r.free = true
      when (what) { "water" -> r.wilt = 1f; "pot" -> r.tap(r.pot.body.x, r.pot.body.y); "shelf" -> r.tap(r.shelf.body.x, r.shelf.body.y)
        "lamp" -> r.tap(r.lampX, r.lampY + 4f); "window" -> r.tap(100f, 60f); else -> r.tap(r.FLOOR_X, r.floorY - 4f) }
      val potX = r.pot.body.x; val shelfX = r.shelf.body.x
      // and with the lamp to switch and the curtain to draw, whatever the hour
      r.lampOn = if (ph == DenSky.Phase.DAY) 1f else 0f
      run(r, 25f)
      assertEquals("$ph $what: the pot where it was", potX, r.pot.body.x, 1f); assertEquals("$ph $what: the shelf where it was", shelfX, r.shelf.body.x, 1f)
      assertEquals("$ph $what: the pot upright", 0f, r.pot.body.a, .12f); assertEquals("$ph $what: the shelf upright", 0f, r.shelf.body.a, .12f)
      assertEquals("$ph $what: the tower stands", 0, r.fallen) }
  }

  @Test fun withMusicHeDancesFacingYouEvenWhenNotFree() {
    val r = DenRoom(); run(r, 1f); r.free = false; r.tap(100f, 60f); run(r, 1f)
    r.beat = 0f; repeat(120) { r.beat += 2f / 60f; r.step(1 / 60f, 0f, 1f) }
    assertEquals(DenPip.Act.DANCE, r.pip.act); assertEquals("facing you", 1f, cos(r.pip.view), .05f)
    r.beat = -1f; run(r, .5f); assertNotEquals(DenPip.Act.DANCE, r.pip.act)
  }

  @Test fun afterAnyTurnHeGetsEverythingHomeWithinAMinute() {
    for (deg in listOf(45f, 90f, 180f, 270f)) {
      val r = DenRoom(layout = DenLife.State(floor = "teapot", sill = "cup")); tilt(r, deg, 4f); tilt(r, 0f, 1f)
      var t = 0f; while (t < 75f && (r.tidying || r.things.any { it.away })) { run(r, .5f); t += .5f }
      assertTrue("$deg degrees: still out after ${t}s: " + r.things.filter { it.away }.joinToString { it.name }, r.things.none { it.away })
      assertFalse("$deg degrees: done tidying", r.tidying); assertTrue("$deg degrees: within a minute and a bit ($t s)", t <= 70f) }
  }

  @Test fun heNeverWalksOnTheSpot() {
    // the curtain, the window and the lamp from where he sits: each reached (or given up at once) in a few seconds
    for ((x, y) in listOf(100f to 60f, 80f to 50f)) { val r = DenRoom(); run(r, 1f); val was = r.curtainGoal
      r.tap(x, y); var t = 0f; while (t < 6f && r.pip.busy) { run(r, .1f); t += .1f }
      assertTrue("tap at $x,$y: done in ${t}s", t < 4f)
      if (x == 100f) assertNotEquals("the curtain drawn", was, r.curtainGoal) }
  }

  @Test fun aBrokenSavedRoomStillOpens() {
    val s = DenLife.read("g=NaN;d=20455|stone0,200,-400,0;stone1,NaN,3,0")
    assertEquals(.6f, s.growth, 0f)
    val r = DenRoom(layout = s); r.growth = Float.NaN; r.wilt = Float.POSITIVE_INFINITY; run(r, 1f); r.draw()
    assertEquals("the stones at home", 0, r.fallen); assertTrue(r.growth.isFinite() && r.wilt.isFinite())
  }

  @Test fun theRoomIsKeptWhereThingsLie() {
    val r = DenRoom(); tilt(r, 40f, 3f); val snap = r.snapshot()
    val q = DenRoom(layout = DenLife.State(placed = snap))
    for (p in snap) { val th = q.things.first { it.name == p.name }; assertEquals(p.name, p.x, th.body.x, .01f); assertEquals(p.name, p.y, th.body.y, .01f) }
  }

  @Test fun sameInputsSameRoom() {
    fun once(): List<Float> { val r = DenRoom(); tilt(r, 35f, 2f); tilt(r, -50f, 2f); run(r, 1f, 0f, 1f, 1f, 0f); return r.things.flatMap { listOf(it.body.x, it.body.y) } }
    assertEquals(once(), once())
  }

  @Test fun theFrameIsTheReferencesAndFitsTallPhones() {
    val f = DenFrame(); assertEquals(124, DenFrame.W); assertEquals(166, f.h)
    // the room is a rounded box inside the bezel, the pill and the knob below it
    assertTrue(f.inRoom(62, 80)); assertFalse(f.inRoom(2, 80)); assertFalse(f.inRoom(62, 150))
    assertFalse("the corners are round", f.inRoom(12, 10))
    val tall = DenFrame(30); assertEquals(196, tall.h); assertEquals(f.pillY0 + 30, tall.pillY0)
    assertEquals(0, denGrow(166f / 124f)); assertEquals(30, denGrow(196f / 124f))
  }
}
