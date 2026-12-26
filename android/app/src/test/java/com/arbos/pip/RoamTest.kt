package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

/** Where he goes on the background, how often he does something at the glass, and that he keeps out of the way. */
class RoamTest {
  private val moods = listOf("pip", "sunny", "calm", "cheeky", "dry", "curious", "grumpy", "tender")
  /** Phones and tablets, upright and on their side, in lights: (columns, rows). */
  private val screens = listOf(36f to 80f, 36f to 64f, 36f to 57f, 36f to 48f, 80f to 36f, 64f to 36f, 57f to 36f)

  private class Run(val r: Roamer, val s: Sense, var t: Double = 0.0, var wall: Long = 1_800_000_000_000L) {
    fun day() = (wall / 86_400_000L).toInt()
    fun go(secs: Double, dt: Float = .25f, each: (Roamer) -> Unit = {}) { val end = t + secs; while (t < end) { t += dt; wall += (dt * 1000).toLong(); r.step(t, dt, s, wall, day()); each(r) } }
  }
  private fun run(seed: Int, room: Room, ledger: Ledger = MemLedger(), mood: String = "pip") =
    Run(Roamer(Random(seed), ledger).also { it.place(room, false) }, Sense().apply { lean = mood; passing = mood })

  @Test fun restingPlacesKeepToTheBandOnEveryScreen() {
    for ((c, r) in screens) for (lock in listOf(false, true)) { val room = Room(c, r, 2f, 3f, lock); val x = run(c.toInt() * 7 + r.toInt() + if (lock) 1 else 0, room); var rests = 0
      for (m in moods) { x.s.lean = m; x.s.passing = m; x.s.energy = if (m == "calm") -.5f else .2f
        x.go(3 * 3600.0) { run {
          assertTrue("$c x $r lock=$lock: ${it.x},${it.y} outside", it.y >= room.yMin - .01f && it.y <= room.yMax + .01f && it.x >= -.01f && it.x <= c + .01f)
          if (lock) { assertTrue("clock covered at ${it.y} on $c x $r", it.y - Room.UP >= r * Room.CLOCK - .01f || room.yMin == room.yMax); assertTrue("shortcuts covered", it.y + Room.DOWN <= r * (1 - Room.CONTROLS) + .01f || room.yMin == room.yMax) }
          else { assertTrue("dock covered at ${it.y} on $c x $r", it.y + Room.DOWN <= r * (1 - Room.DOCK) + .01f || room.yMin == room.yMax); assertTrue("glance covered at ${it.y} on $c x $r", it.y - Room.UP >= r * Room.GLANCE - .01f || room.yMin == room.yMax) }
          if (it.phase == Roamer.Phase.REST) rests++ } } }
      assertTrue(rests > 0)
      val kinds = x.r.did.toSet(); assertTrue("$c x $r lock=$lock never moved: $kinds", kinds.size >= 4) } }

  @Test fun turningThePhoneKeepsHimInside() { val x = run(3, Room(36f, 80f)); x.go(4 * 3600.0)
    for ((c, r) in screens) { val room = Room(c, r, 2f, 3f, true); x.r.place(room, true); x.go(30.0); assertTrue(x.r.y in room.yMin - .01f..room.yMax + .01f && x.r.x in -.01f..c + .01f) } }

  @Test fun theGlassIsRareAndNeverTheSameTwiceInARow() { val book = MemLedger(); val x = run(11, Room(36f, 80f), book)
    val seen = ArrayList<Triple<Int, Long, Glass.Act>>(); var was: Glass.Act? = null
    // three days, every mood, seen all day long: far more than anybody looks at a phone
    repeat(3 * 24) { h -> x.s.lean = moods[h % moods.size]; x.s.passing = moods[(h / 3) % moods.size]; x.s.hour = h % 24
      x.go(3600.0, .5f) { r -> val a = r.act; if (a != null && a !== was) seen.add(Triple(x.day(), x.wall, a)); was = a } }
    assertTrue("he did something at the glass at all", seen.isNotEmpty())
    for (i in 1 until seen.size) assertNotEquals("same act twice in a row: $seen", seen[i - 1].third, seen[i].third)
    for ((day, l) in seen.groupBy { it.first }) { val loud = l.filter { it.third.loud }; val quiet = l.filter { !it.third.loud }
      assertTrue("day $day: ${loud.size} noticeable", loud.size <= Glass.LOUD_A_DAY); assertTrue("day $day: ${quiet.size} quiet", quiet.size <= Glass.QUIET_A_DAY)
      for (i in 1 until loud.size) assertTrue("noticeable ones well apart", loud[i].second - loud[i - 1].second >= Glass.LOUD_GAP - 60_000) } }

  @Test fun dailyLimitsAndGaps() { var b = GlassBook(); val day = 20000; var now = 0L; var loud = 0; var quiet = 0
    repeat(24 * 60) { now += 60_000L; for (a in Glass.Act.entries) if (Glass.allowed(b, a, now, day)) { b = Glass.did(b, a, now, day); if (a.loud) loud++ else quiet++ } }
    assertEquals(Glass.LOUD_A_DAY, loud); assertEquals(Glass.QUIET_A_DAY, quiet)
    assertTrue("a new day starts afresh", Glass.allowed(b.copy(last = ""), Glass.Act.WAVE, now + Glass.LOUD_GAP, day + 1))
    val c = Glass.did(GlassBook(), Glass.Act.WAVE, 0, day); assertFalse(Glass.allowed(c, Glass.Act.PRESS, Glass.LOUD_GAP - 1, day)); assertFalse(Glass.allowed(c, Glass.Act.WAVE, Glass.LOUD_GAP * 3, day)); assertTrue(Glass.allowed(c, Glass.Act.PRESS, Glass.LOUD_GAP, day)) }

  @Test fun eachMoodHasItsOwnWayWithTheGlass() {
    // each mood's own act comes first: curious presses, cheeky knocks or pushes, sunny waves, calm leans, dry inspects, grumpy bumps
    for ((m, a) in listOf("curious" to Glass.Act.PRESS, "cheeky" to Glass.Act.KNOCK, "sunny" to Glass.Act.WAVE, "calm" to Glass.Act.LEAN, "dry" to Glass.Act.INSPECT, "grumpy" to Glass.Act.BUMP)) {
      val l = Glass.choices(m, m, 0f, true); assertEquals(m, a, l.first()); assertTrue("$m needs a second, or it could only happen once", l.size >= 2) }
    assertTrue(Glass.Act.PUSH in Glass.choices("cheeky", "cheeky", 0f, true))
    assertEquals(listOf(Glass.Act.DOZE, Glass.Act.LEAN), Glass.choices("sunny", "sunny", -.6f, true))
    assertTrue("a good day shows through a grumpy temperament", Glass.Act.WAVE in Glass.choices("grumpy", "sunny", 0f, true))
    assertTrue("something sad: he keeps still", Glass.choices("tender", "tender", 0f, true).isEmpty() && Glass.choices("cheeky", "tender", 0f, true).isEmpty())
    assertTrue("in the middle there is no edge to lean on", Glass.choices("calm", "calm", 0f, false).isEmpty() && Glass.choices("pip", "pip", 0f, false).none { it.edge })
    assertFalse("no sound or buzz is part of any act: they are only poses and light", Glass.Act.entries.any { it.name.contains("SOUND") })
    // every act starts and ends as his own face, so nothing jumps
    for (a in Glass.Act.entries) for (e in listOf(0f, a.secs)) { val g = Pose().arr(); val o = g.copyOf(); Glass.pose(a, e, 1, 1f, g); assertArrayEquals("$a at $e", o, g, 1e-4f) } }

  @Test fun aQuestionBringsHimToTheMiddleAndHeStays() { val x = run(5, Room(36f, 80f), mood = "cheeky"); x.go(2 * 3600.0)
    x.s.busy = true; x.go(3.0); val m = x.r.room.middle; assertEquals(m.x, x.r.x, .01f); assertEquals(m.y, x.r.y, .01f)
    x.go(1800.0) { assertEquals(m.x, it.x, .01f); assertEquals(m.y, it.y, .01f); assertNull(it.act) }
    val lock = Room(36f, 80f, 2f, 3f, true); x.r.place(lock, true); x.go(3.0); assertEquals(lock.middle.y, x.r.y, .01f); assertTrue(lock.middle.y - Room.UP >= 80 * Room.CLOCK) }

  @Test fun stayNearTheMiddleMeansIt() { val x = run(8, Room(36f, 80f), mood = "cheeky"); x.go(1800.0); x.s.roam = false; x.go(40.0); val m = x.r.room.middle
    x.go(6 * 3600.0) { assertEquals(m.x, it.x + 0f, .01f); assertEquals(m.y, it.y, .01f); assertTrue(it.act?.edge != true) } }

  @Test fun lessMovementFadesInsteadOfWalking() { val x = run(9, Room(36f, 80f), mood = "sunny"); x.s.reduced = true; var faded = false
    x.go(6 * 3600.0) { assertNotEquals(Roamer.Phase.GO, it.phase); assertNotEquals(Roamer.Phase.LOOK, it.phase); assertNull(it.act); if (it.phase == Roamer.Phase.FADE) faded = true }
    assertTrue(faded) }

  @Test fun moodSetsThePace() { fun moves(m: String, soft: Float = 0f): Int { val x = run(21, Room(36f, 80f), mood = m); x.s.soft = soft; x.go(12 * 3600.0); return x.r.did.size }
    val sunny = moves("sunny"); val calm = moves("calm"); val sad = moves("sunny", 1f)
    assertTrue("sunny $sunny should move more than calm $calm", sunny > calm); assertTrue("sad news slows him: $sad < $sunny", sad * 2 < sunny) }

  @Test fun restsAreLong() { val x = run(4, Room(36f, 80f)); var moving = 0; var all = 0; x.go(6 * 3600.0) { all++; if (it.phase != Roamer.Phase.REST) moving++ }
    assertTrue("he should rest most of the time, moving ${moving * 100 / all}%", moving * 10 < all) }

  @Test fun aTapThatMissesIsLookedAt() { val x = run(6, Room(36f, 80f), mood = "curious"); x.go(30.0); while (x.r.phase != Roamer.Phase.REST) x.go(1.0)
    val before = x.r.lookX; val dir = if (x.r.x > 18f) -1 else 1; x.r.tap(x.r.x + dir * 12f, x.r.y, x.t, x.s); x.go(.5); assertTrue((x.r.lookX - before) * dir > 1f && x.r.moving) }

  @Test fun afterAWhileAwayHeMayBeSomewhereElse() { var moved = 0
    repeat(40) { seed -> val x = run(seed, Room(36f, 80f)); x.go(5.0); val a = x.r.x to x.r.y; x.r.hidden(x.t); x.t += 3600; x.r.shown(x.t, x.s); if (x.r.x to x.r.y != a) moved++
      assertTrue(x.r.room.fits(Spot("", x.r.x, x.r.y))) }
    assertTrue("sometimes, not always: $moved of 40", moved in 8..32) }
}
