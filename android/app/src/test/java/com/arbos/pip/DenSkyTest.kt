package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** The den's day from the phone's clock and time zone alone (DenSky.kt): no location, no permission. */
class DenSkyTest {
  private val cph = ZoneId.of("Europe/Copenhagen")
  private fun at(zone: ZoneId, y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) = DenSky.at(ZonedDateTime.of(y, mo, d, h, mi, 0, 0, zone))

  @Test fun sunriseAndSunsetFromTheZoneAlone() {
    // Copenhagen, 2 January: about 08:37 and 15:47 (almanac); 21 June: about 04:25 and 21:57
    val w = DenSky.sun(LocalDate.of(2027, 1, 2), cph); assertEquals(8.62f, w.rise, .15f); assertEquals(15.78f, w.set, .15f)
    val s = DenSky.sun(LocalDate.of(2027, 6, 21), cph); assertEquals(4.42f, s.rise, .2f); assertEquals(21.95f, s.set, .2f)
    // summer time is in the zone's own hours
    val ny = DenSky.sun(LocalDate.of(2027, 7, 1), ZoneId.of("America/New_York")); assertEquals(5.5f, ny.rise, .25f); assertEquals(20.5f, ny.set, .25f)
    // the south has its summer in January
    val syd = DenSky.sun(LocalDate.of(2027, 1, 2), ZoneId.of("Australia/Sydney")); assertTrue("a long Sydney day in January", syd.set - syd.rise > 14f)
  }

  @Test fun aZoneWeDoNotKnowStillHasASensibleDay() {
    val z = ZoneId.of("Asia/Yekaterinburg"); val s = DenSky.sun(LocalDate.of(2027, 3, 20), z)
    assertTrue("equinox: about twelve hours", s.set - s.rise in 11.5f..12.8f); assertTrue("morning sunrise ${s.rise}", s.rise in 5f..9f)
  }

  @Test fun theFourPhasesByTheClock() {
    assertEquals(DenSky.Phase.NIGHT, at(cph, 2027, 1, 2, 3).phase)
    assertEquals(DenSky.Phase.DAWN, at(cph, 2027, 1, 2, 8, 30).phase)
    assertEquals(DenSky.Phase.DAY, at(cph, 2027, 1, 2, 12).phase)
    assertEquals(DenSky.Phase.DUSK, at(cph, 2027, 1, 2, 15, 50).phase)
    assertEquals(DenSky.Phase.NIGHT, at(cph, 2027, 1, 2, 21).phase)
    // in June the same hour of the evening is still day
    assertEquals(DenSky.Phase.DAY, at(cph, 2027, 6, 21, 20).phase)
  }

  @Test fun phasesDissolveIntoEachOtherOnlyAtTheirEnd() {
    val noon = at(cph, 2027, 1, 2, 12); assertEquals(0f, noon.mix, 0f)
    // the last minutes of the day turn toward dusk
    val sun = DenSky.sun(LocalDate.of(2027, 1, 2), cph); val end = sun.set - DenSky.TWILIGHT
    val h = (end - .03f); val t = ZonedDateTime.of(2027, 1, 2, h.toInt(), ((h % 1) * 60).toInt(), 0, 0, cph)
    val n = DenSky.at(t); assertEquals(DenSky.Phase.DAY, n.phase); assertEquals(DenSky.Phase.DUSK, n.next); assertTrue("mixing ${n.mix}", n.mix in .5f..1f)
  }

  @Test fun theSunIsUpByDayAndDownAtNight() {
    assertTrue(at(cph, 2027, 1, 2, 12).sun > .5f); assertTrue(at(cph, 2027, 1, 2, 23).sun < 0f)
  }

  @Test fun theMoonHasItsAge() {
    // full moon 3 January 2026 ~10:03 UTC; new moon 18 January 2026 ~19:52 UTC
    assertEquals(.5f, DenSky.at(ZonedDateTime.of(2026, 1, 3, 11, 0, 0, 0, ZoneId.of("UTC"))).moon, .04f)
    val nw = DenSky.at(ZonedDateTime.of(2026, 1, 18, 20, 0, 0, 0, ZoneId.of("UTC"))).moon; assertTrue("new: $nw", nw < .04f || nw > .96f)
  }

  @Test fun theRoomsLightFollowsThePhase() {
    // the reference is night, lamp-lit: level 2 at night draws each letter as itself
    for (m in 0 until 6) assertEquals(m, DenLight.colour(DenMat.LIT + m, 2, DenSky.Phase.NIGHT))
    // black never changes and cream never changes, in any light
    for (p in DenSky.Phase.entries) for (l in 0..3) { assertEquals(DenPal.BLACK, DenLight.colour(DenMat.K, l, p)); assertEquals(DenPal.CREAM, DenLight.colour(DenMat.C, l, p)) }
    // day lifts the shadows to teal; the unlit wall at night is dark teal; dusk's unlit wall is rust
    assertEquals(DenPal.TEAL, DenLight.colour(DenMat.D, 3, DenSky.Phase.DAY))
    assertEquals(DenPal.DARK_TEAL, DenLight.colour(DenMat.A, 0, DenSky.Phase.NIGHT))
    assertEquals(DenPal.RUST, DenLight.colour(DenMat.A, 0, DenSky.Phase.DUSK))
  }

  @Test fun theRoomLooksDifferentAtEachTimeOfDay() {
    fun pic(p: DenSky.Phase): IntArray { val r = DenRoom(); r.sky = DenSky.Now(p, p, 0f, if (p == DenSky.Phase.DAY) .8f else 0f, 12f, .3f, 7f, 17f)
      r.lampOn = if (p == DenSky.Phase.DAY || p == DenSky.Phase.DAWN) 0f else 1f; r.draw(); return r.out.copyOf() }
    val all = DenSky.Phase.entries.map { it to pic(it) }
    for ((a, pa) in all) for ((b, pb) in all) if (a != b) assertTrue("$a and $b differ", pa.indices.count { pa[it] != pb[it] } > 800)
    // and only the den's own colours are ever drawn
    for ((_, p) in all) for (c in p) assertTrue(c in -1 until DenPal.RGB.size)
  }
}
