package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** The den between visits (DenLife.kt): kept on the phone, the plant, and what he moves while the app is closed. */
class DenLifeTest {
  private val z = ZoneId.of("Europe/Copenhagen")
  private fun ms(d: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2027, 1, d, h, m, 0, 0, z).toInstant().toEpochMilli()
  private val H = 3_600_000L

  @Test fun theRoomIsKeptAndRestoredExactly() {
    val s = DenLife.State(.73f, 20455, 9, "teapot", "cup", true, true, 111L, 222L, 333L, listOf(DenLife.Placed("stone3", 90.5f, 120.25f, -1.5f), DenLife.Placed("floor", 50f, 130f, 0f)))
    assertEquals(s, DenLife.read(DenLife.write(s)))
    // nonsense or an older line gives a fresh room, never a crash
    for (bad in listOf(null, "", "garbage", "g=x;d=?|stone,1", "f=spaceship;s=elephant")) { val r = DenLife.read(bad); assertNull(r.floor); assertNull(r.sill) }
  }

  @Test fun thePlantGrowsOncePerVisitedDay() {
    var s = DenLife.open(DenLife.State(), ms(2, 9), z).state
    val g0 = s.growth
    s = DenLife.open(s, ms(2, 18), z).state; assertEquals("the same day: no growth", g0, s.growth, 0f)
    s = DenLife.open(s, ms(3, 9), z).state; assertEquals(g0 + .02f, s.growth, 1e-5f)
    var x = s; repeat(60) { x = DenLife.open(x, ms(3, 9) + (it + 1) * 24 * H, z).state }; assertEquals("it stops at full size", 1f, x.growth, 0f)
  }

  @Test fun itDroopsOnlyAfterFiveDaysAwayAndNothingIsSaid() {
    val s = DenLife.open(DenLife.State(), ms(2, 9), z).state
    assertEquals(0f, DenLife.open(s, ms(6, 9), z).wilt, 0f)
    assertTrue(DenLife.open(s, ms(8, 9), z).wilt > 0f)
    // the room's plan waters it on the next visit (DenRoom.life); the wilt never reaches past 1
    assertEquals(1f, DenLife.open(s, ms(30, 9), z).wilt, 0f)
  }

  @Test fun heMovesThingsOnlyAfterHalfAnHourAndAtMostOnceIn20Hours() {
    val s = DenLife.open(DenLife.State(), ms(2, 9), z).state
    assertEquals(DenLife.Change.NONE, DenLife.open(s, ms(2, 9, 20), z).change)
    val o = DenLife.open(s, ms(2, 10), z); assertNotEquals(DenLife.Change.NONE, o.change)
    assertEquals("not again so soon", DenLife.Change.NONE, DenLife.open(o.state, ms(2, 20), z).change)
    assertNotEquals(DenLife.Change.NONE, DenLife.open(o.state, ms(3, 10), z).change)
  }

  @Test fun everyChangeIsOneOfTheRoomsOwnAndFits() {
    var s = DenLife.open(DenLife.State(), ms(2, 9), z).state; val seen = HashSet<DenLife.Change>(); var caught = 0
    for (k in 1..200) { val o = DenLife.open(s, s.seenAt + 21 * H, z, seed = k.toLong()); seen += o.change; if (o.caught) caught++
      s = o.state
      s.floor?.let { assertTrue("$it fits the floor", it in DenLife.FLOOR) }; s.sill?.let { assertTrue("$it fits the sill", it in DenLife.SILL) }
      assertTrue("no thing twice", s.floor == null || s.floor != s.sill)
      if (o.caught) { assertTrue(o.change == DenLife.Change.BRING || o.change == DenLife.Change.SWAP); assertNotNull(o.item); assertEquals(o.before.floor == s.floor && o.before.sill == s.sill, false) } }
    assertTrue("he does all sorts: $seen", seen.containsAll(listOf(DenLife.Change.BRING, DenLife.Change.TAKE, DenLife.Change.SWAP, DenLife.Change.SIDES)))
    assertTrue("caught sometimes, not always: $caught of 200", caught in 15..110)
    for (id in DenLife.FLOOR + DenLife.SILL) assertNotNull(id, DenItems.of(id))
  }

  @Test fun aShortAbsenceLeavesTheRoomAsItWas() {
    val s = DenLife.open(DenLife.State(), ms(2, 9), z).state.copy(placed = listOf(DenLife.Placed("stone7", 60f, 130f, 1f)))
    assertTrue(DenLife.open(s, ms(2, 9, 5), z).let { it.asLeft && it.state.placed.isNotEmpty() })
    assertTrue("longer, he has tidied", DenLife.open(s, ms(2, 9, 40), z).state.placed.isEmpty())
  }

  @Test fun theSeasonsByTheCalendar() {
    assertEquals(0, DenLife.season(1)); assertEquals(1, DenLife.season(4)); assertEquals(2, DenLife.season(7)); assertEquals(3, DenLife.season(10))
    assertEquals("January is summer in the south", 2, DenLife.season(1, south = true))
    for (s in 0..3) assertEquals(s, DenItems.season(s).season)
  }
}
