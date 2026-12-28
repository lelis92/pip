package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import java.time.*

/** Repeating reminders for Just Pip: what was asked, when it comes next, and how it is said back. */
class RepeatsTest {
  private val ba = ZoneId.of("Europe/Bratislava"); private val ny = ZoneId.of("America/New_York")
  private fun z(s: String, zone: ZoneId = ba) = LocalDateTime.parse(s).atZone(zone)
  private fun i(s: String, zone: ZoneId = ba) = z(s, zone).toInstant()
  private val nine = LocalTime.of(9, 0)

  @Test fun everyWayOfAskingBecomesOneStoredCode() {
    val mon = z("2027-01-04T09:00") // a Monday
    assertEquals("none", Repeats.code(null, emptyList(), mon)); assertEquals("none", Repeats.code("once", emptyList(), mon))
    assertEquals("daily", Repeats.code("daily", emptyList(), mon)); assertEquals("daily", Repeats.code("every day", emptyList(), mon))
    assertEquals("weekdays", Repeats.code("weekdays", emptyList(), mon))
    assertEquals("days:MO", Repeats.code("weekly", emptyList(), mon))
    assertEquals("days:MO,TH", Repeats.code("days", listOf("thursday", "Mon"), mon))
    assertEquals("days:WE,SU", Repeats.code("days", listOf("streda", "nedeľa"), mon))
    assertEquals("Monday to Friday is weekdays", "weekdays", Repeats.code("days", listOf("mo", "tu", "we", "th", "fr"), mon))
    assertEquals("seven chosen days is every day", "daily", Repeats.code("days", listOf("mo", "tu", "we", "th", "fr", "sa", "su"), mon))
    assertEquals("monthly", Repeats.code("monthly", emptyList(), mon))
    assertNull("an unknown repeat is refused, not guessed", Repeats.code("fortnightly", emptyList(), mon))
    assertNull("chosen days need at least one real day", Repeats.code("days", listOf("someday"), mon))
  }

  @Test fun theNextTimeKeepsTheWallClockThroughDaylightSaving() {
    // Bratislava moves its clocks forward on 28 March 2027: nine stays nine
    assertEquals(i("2027-03-28T09:00"), Repeats.next("daily", nine, 0, i("2027-03-27T09:00"), ba))
    assertEquals(i("2027-10-31T09:00"), Repeats.next("daily", nine, 0, i("2027-10-30T09:00"), ba))
    // a time that does not exist that night (02:30) comes at the first minute that does
    assertEquals(i("2027-03-28T03:30"), Repeats.next("daily", LocalTime.of(2, 30), 0, i("2027-03-27T02:30"), ba))
  }

  @Test fun weekdaysChosenDaysAndWeekly() {
    val fri = i("2027-01-08T09:00")
    assertEquals(i("2027-01-11T09:00"), Repeats.next("weekdays", nine, 0, fri, ba))
    assertEquals(i("2027-01-07T09:00"), Repeats.next("days:MO,TH", nine, 0, i("2027-01-04T09:00"), ba))
    assertEquals(i("2027-01-11T09:00"), Repeats.next("days:MO,TH", nine, 0, i("2027-01-07T09:00"), ba))
    assertEquals(i("2027-01-11T09:00"), Repeats.next("days:MO", nine, 0, i("2027-01-04T09:00"), ba))
    // the agent's older codes still work: weekly is the same weekday again
    assertEquals(i("2027-01-11T09:00"), Repeats.next("weekly", nine, 0, i("2027-01-04T09:00"), ba))
    assertNull(Repeats.next("none", nine, 0, i("2027-01-04T09:00"), ba))
  }

  @Test fun monthlyOnTheThirtyFirstFallsOnTheLastDayOfShortMonths() {
    var t = i("2027-01-31T09:00"); val seen = mutableListOf<LocalDate>()
    repeat(4) { t = Repeats.next("monthly", nine, 31, t, ba)!!; seen += t.atZone(ba).toLocalDate() }
    assertEquals(listOf(LocalDate.of(2027, 2, 28), LocalDate.of(2027, 3, 31), LocalDate.of(2027, 4, 30), LocalDate.of(2027, 5, 31)), seen)
  }

  @Test fun theFirstTimeCanBeTodayWhenItIsStillAhead() {
    assertEquals(i("2027-01-04T09:00"), Repeats.first("days:MO", nine, 0, i("2027-01-04T08:00"), ba))
    assertEquals(i("2027-01-11T09:00"), Repeats.first("days:MO", nine, 0, i("2027-01-04T09:30"), ba))
    assertEquals(i("2027-02-01T09:00"), Repeats.first("monthly", nine, 1, i("2027-01-04T09:30"), ba))
  }

  @Test fun aNewTimeZoneKeepsTheSameLocalTimeAndDay() {
    // set in Bratislava for Monday 4 January at nine, then the phone lands in New York on Saturday
    val at = i("2027-01-04T09:00"); val now = i("2027-01-02T15:00", ny)
    assertEquals(i("2027-01-04T09:00", ny), Repeats.realign("days:MO", nine, 0, at, now, ny))
    // one that was missed while the phone was off is left as it is, so it still comes, late
    assertEquals(at, Repeats.realign("days:MO", nine, 0, at, i("2027-01-04T12:00"), ba))
  }

  @Test fun itIsSaidBackPlainlyInEnglishAndSlovak() {
    val mon = z("2027-01-04T09:00")
    assertEquals("Every Monday, 09:00", Repeats.words("days:MO", mon, "en"))
    assertEquals("Mondays and Thursdays, 09:00", Repeats.words("days:MO,TH", mon, "en"))
    assertEquals("Every day, 09:00", Repeats.words("daily", mon, "en"))
    assertEquals("Weekdays, 09:00", Repeats.words("weekdays", mon, "en"))
    assertEquals("Every month on the 31st, 09:00", Repeats.words("monthly", mon, "en", dom = 31))
    assertEquals("Every month on the 1st, 09:00", Repeats.words("monthly", mon, "en", dom = 1))
    assertEquals("Every Monday, 09:00", Repeats.words("weekly", mon, "en"))
    assertEquals("Každý pondelok, 9:00", Repeats.words("days:MO", mon, "sk"))
    assertEquals("Každú stredu, 9:00", Repeats.words("days:WE", mon, "sk"))
    assertEquals("Každý deň, 9:00", Repeats.words("daily", mon, "sk"))
    assertEquals("Pracovné dni, 9:00", Repeats.words("weekdays", mon, "sk"))
    assertEquals("Pondelok a štvrtok, 9:00", Repeats.words("days:MO,TH", mon, "sk"))
    assertEquals("Každý mesiac 2., 9:00", Repeats.words("monthly", mon, "sk", dom = 2))
  }
}
