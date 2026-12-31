package com.arbos.pip

import com.arbos.pip.LifeRules.Kind
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class LifeRulesTest {
  private val zone = ZoneId.of("Europe/Bratislava")
  private fun at(d: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2027, 1, d, h, m, 0, 0, zone)
  private val hour = 3_600_000L
  /** A free afternoon, away for two hours, quiet hours 22 to 8, nothing watched. */
  private fun now(t: ZonedDateTime = at(5, 15), away: Long = 2 * hour, watching: Boolean = false, free: Boolean = true, soft: Boolean = false, quiet: Boolean = true) =
    LifeRules.Now(t, free, soft, quiet, 22, 8, away, watching)
  private val seen = LifeRules.Past(debut = true)

  @Test fun firstQuietOpeningAfterTheUpdateIsAlwaysThePebbles() {
    assertEquals(Kind.PEBBLES, LifeRules.opening(now(away = 0), LifeRules.Past(), roll = .99f))
  }
  @Test fun afterTheDebutPebblesComeOnlyByChance() {
    assertEquals(Kind.PEBBLES, LifeRules.opening(now(), seen, roll = .1f))
    assertNull(LifeRules.opening(now(), seen, roll = .9f))
  }
  @Test fun pebblesNeedTimeAway() {
    assertNull(LifeRules.opening(now(away = 10 * 60_000L), seen, roll = 0f))
  }
  @Test fun pebblesAtMostOnceADay() {
    val p = LifeRules.played(seen, Kind.PEBBLES, at(5, 9))
    assertNull(LifeRules.opening(now(at(5, 15)), p.copy(last = Kind.LENSES), roll = 0f))
    assertEquals(Kind.PEBBLES, LifeRules.opening(now(at(6, 15)), p.copy(last = Kind.LENSES), roll = 0f))
  }
  @Test fun neverTheSameSceneTwiceInARow() {
    val p = LifeRules.played(seen, Kind.PEBBLES, at(3, 9))
    assertNull(LifeRules.opening(now(at(5, 15)), p, roll = 0f))
  }
  @Test fun nothingWhenSomethingNeedsThemOrItIsSad() {
    assertNull(LifeRules.opening(now(free = false), LifeRules.Past(), roll = 0f))
    assertNull(LifeRules.opening(now(soft = true), LifeRules.Past(), roll = 0f))
  }
  @Test fun noAmbientSceneInQuietHours() {
    assertNull(LifeRules.opening(now(at(5, 23)), LifeRules.Past(), roll = 0f))
    assertNull(LifeRules.opening(now(at(5, 3), watching = true), seen, roll = 0f))
  }
  @Test fun withQuietHoursOffTheNightIsStillLeftAlone() {
    assertNull(LifeRules.opening(now(at(5, 2), quiet = false), LifeRules.Past(), roll = 0f))
    assertEquals(Kind.PEBBLES, LifeRules.opening(now(at(5, 23), quiet = false), LifeRules.Past(), roll = 0f))
  }
  @Test fun lensesOnlyWhileSomethingIsReallyWatched() {
    assertEquals(Kind.LENSES, LifeRules.opening(now(watching = true), seen, roll = .9f))
    assertNotEquals(Kind.LENSES, LifeRules.opening(now(watching = false), seen, roll = .9f))
  }
  @Test fun lensesAtMostEveryFourHoursAndNotTwiceInARow() {
    val p = LifeRules.played(seen, Kind.LENSES, at(5, 13))
    assertNull(LifeRules.opening(now(at(5, 15), watching = true), p.copy(last = Kind.PEBBLES), roll = .9f))
    assertEquals(Kind.LENSES, LifeRules.opening(now(at(5, 18), watching = true), p.copy(last = Kind.PEBBLES), roll = .9f))
    assertNotEquals(Kind.LENSES, LifeRules.opening(now(at(5, 18), watching = true), p, roll = .9f))
  }
  @Test fun theDebutWinsOverTheLensesOnce() {
    assertEquals(Kind.PEBBLES, LifeRules.opening(now(watching = true), LifeRules.Past(), roll = .9f))
  }

  @Test fun goodnightInBothLanguagesAndOnlyAsAGoodnight() {
    for (s in listOf("Goodnight", "good night pip", "Night night!", "nite", "gn", "Dobrú noc", "dobru noc, Pip", "Dobrou noc", "Idem spať", "I'm off to bed")) assertTrue(s, LifeRules.goodnight(s))
    for (s in listOf("What a good night that was", "Is the night market open?", "nightly build", "remind me tonight", "noc", "good morning", "")) assertFalse(s, LifeRules.goodnight(s))
  }
  @Test fun aNightCountsFromNoonToNoon() {
    assertEquals(LocalDate.of(2027, 1, 5), LifeRules.nightOf(at(5, 22)))
    assertEquals(LocalDate.of(2027, 1, 5), LifeRules.nightOf(at(6, 1)))
    assertEquals(LocalDate.of(2027, 1, 6), LifeRules.nightOf(at(6, 13)))
  }
  @Test fun goodnightWhenAskedOncePerNight() {
    assertTrue(LifeRules.mayGoodnight(now(at(5, 21)), seen, asked = true))
    val p = LifeRules.played(seen, Kind.GOODNIGHT, at(5, 21))
    assertFalse(LifeRules.mayGoodnight(now(at(5, 23)), p, asked = true))
    assertTrue(LifeRules.mayGoodnight(now(at(6, 22)), p, asked = true))
  }
  @Test fun goodnightByItselfOnlyAroundTheStartOfQuietHours() {
    assertTrue(LifeRules.mayGoodnight(now(at(5, 22, 10)), seen, asked = false))
    assertTrue(LifeRules.mayGoodnight(now(at(5, 21, 50)), seen, asked = false))
    assertFalse(LifeRules.mayGoodnight(now(at(5, 21, 30)), seen, asked = false))
    assertFalse(LifeRules.mayGoodnight(now(at(5, 23, 30)), seen, asked = false))
    assertFalse(LifeRules.mayGoodnight(now(at(5, 22, 10), quiet = false), seen, asked = false))
  }
  @Test fun noGoodnightWhenSomethingNeedsThemOrItIsSad() {
    assertFalse(LifeRules.mayGoodnight(now(at(5, 22, 5), free = false), seen, asked = true))
    assertFalse(LifeRules.mayGoodnight(now(at(5, 22, 5), soft = true), seen, asked = true))
  }

  @Test fun theMorningAfterAGoodnightStartsWithAStretchOnce() {
    val p = LifeRules.played(seen, Kind.GOODNIGHT, at(5, 22))
    assertEquals(Kind.MORNING, LifeRules.opening(now(at(6, 8, 30), away = 9 * hour), p, roll = .9f))
    val q = LifeRules.played(p, Kind.MORNING, at(6, 8, 30))
    assertNotEquals(Kind.MORNING, LifeRules.opening(now(at(6, 10), away = hour), q, roll = .9f))
  }
  @Test fun noStretchBeforeQuietHoursEndOrAfterNoonOrWithoutAGoodnight() {
    val p = LifeRules.played(seen, Kind.GOODNIGHT, at(5, 22))
    assertNull(LifeRules.opening(now(at(6, 6), away = 8 * hour), p, roll = .9f))
    assertNotEquals(Kind.MORNING, LifeRules.opening(now(at(6, 13), away = 8 * hour), p, roll = .9f))
    assertNotEquals(Kind.MORNING, LifeRules.opening(now(at(6, 9), away = 8 * hour), seen, roll = .9f))
    assertNotEquals(Kind.MORNING, LifeRules.opening(now(at(8, 9), away = 8 * hour), p, roll = .9f))
  }
  @Test fun aGoodnightAfterMidnightStillGetsItsMorning() {
    val p = LifeRules.played(seen, Kind.GOODNIGHT, at(6, 0, 40))
    assertEquals(Kind.MORNING, LifeRules.opening(now(at(6, 9), away = 8 * hour), p, roll = .9f))
  }

  @Test fun soundsRespectQuietHoursAndMute() {
    assertTrue(LifeRules.sounds(now(at(5, 15)), muted = false))
    assertFalse(LifeRules.sounds(now(at(5, 15)), muted = true))
    assertFalse(LifeRules.sounds(now(at(5, 22, 5)), muted = false))
  }

  @Test fun oneShortLinePerSceneInEnglishAndSlovakNeverNorwegian() {
    val norsk = Regex("(?i)\\b(god natt|takk|hei|jeg|ikke|morn|ser etter)\\b|[æøå]")
    for (k in Kind.entries) for (l in listOf("en", "sk", "nb", "de")) for (held in listOf(true, false)) {
      val s = LifeRules.line(k, l, held, "the blue lamp", "") ?: continue
      assertTrue("$k $l: $s", s.length <= 40 && s.lines().size == 1)
      assertFalse("$k $l: $s", norsk.containsMatchIn(s))
      if (l == "sk") assertNotEquals(LifeRules.line(k, "en", held, "the blue lamp", ""), s)
    }
    assertEquals("Goodnight, Sam.", LifeRules.line(Kind.GOODNIGHT, "en", true, null, "Sam"))
    assertEquals("Goodnight, you.", LifeRules.line(Kind.GOODNIGHT, "en", true, null, ""))
    assertEquals("Keeping an eye on the blue lamp", LifeRules.line(Kind.LENSES, "en", true, "the blue lamp", ""))
  }
  @Test fun pebblesNeverClaimWork() {
    for (l in listOf("en", "sk")) for (held in listOf(true, false)) { val s = LifeRules.line(Kind.PEBBLES, l, held, null, "")!!
      assertFalse(s, Regex("(?i)checked|watched|found|did|done|work|skontroloval|našiel|urobil").containsMatchIn(s)) }
  }

  // ---- his own days (Days.kt): a step his face hasn't shown yet comes first, and the pebbles slot becomes what he is doing
  private fun rev(t: ZonedDateTime = at(5, 15), away: Long = 2 * hour, free: Boolean = true, soft: Boolean = false) = LifeRules.Now(t, free, soft, true, 22, 8, away, false, reveal = true)
  @Test fun aNewStepOfHisDaysPlaysOnOpening() {
    assertEquals(Kind.DAYS, LifeRules.opening(rev(away = 0), LifeRules.Past(), roll = .99f))
    assertEquals(Kind.DAYS, LifeRules.opening(rev(), seen.copy(last = Kind.DAYS), roll = .99f))
    // never when something needs them, after something sad, or in the night
    assertNull(LifeRules.opening(rev(free = false), seen, roll = 0f)); assertNull(LifeRules.opening(rev(soft = true), seen, roll = 0f)); assertNull(LifeRules.opening(rev(at(5, 23)), seen, roll = 0f))
    // the morning stretch still comes first the morning after a goodnight
    assertEquals(Kind.MORNING, LifeRules.opening(rev(at(6, 9), away = 9 * hour), seen.copy(night = LocalDate.of(2027, 1, 5)), roll = 0f)) }
  @Test fun aNewStepCountsAsTheDebutAndWhatHeIsBusyWithMayShowLaterThatDay() {
    val p = LifeRules.played(LifeRules.Past(), Kind.DAYS, at(5, 9)); assertTrue(p.debut)
    // not when they come straight back, but hours later, by chance, as the pebbles did (someone who opens every hour sees him busy)
    assertNull(LifeRules.opening(now(at(5, 9, 20), away = 10 * 60_000L), p, roll = 0f))
    assertEquals(Kind.PEBBLES, LifeRules.opening(now(at(5, 15)), p, roll = 0f)) }
  @Test fun aNewStepMayShowSilentlyInTheEarlyMorningButNeverInTheNight() {
    assertEquals(Kind.DAYS, LifeRules.opening(rev(at(5, 7)), seen, roll = .9f)); assertNull(LifeRules.opening(rev(at(5, 3)), seen, roll = .9f))
    assertFalse(LifeRules.sounds(rev(at(5, 7)), muted = false)); assertTrue(LifeRules.mayReveal(rev(at(5, 6)))); assertFalse(LifeRules.mayReveal(rev(at(5, 2)))) }
  @Test fun aStepTheOpeningMissedMayPlayOnceThingsAreQuiet() {
    assertTrue(LifeRules.mayReveal(rev())); assertFalse(LifeRules.mayReveal(rev(free = false))); assertFalse(LifeRules.mayReveal(rev(soft = true))); assertFalse(LifeRules.mayReveal(rev(at(5, 23)))) }
}
