package com.arbos.pip

import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * How a reminder comes back, as one stored code: none, daily, weekdays, monthly or days:MO,TH (weekly is one chosen day).
 * The agent's older codes (daily, weekdays, weekly) still read the same. A repeat keeps its wall-clock time, so nine stays
 * nine over daylight saving and in another time zone. No Android here, so the rules are tested on a computer.
 */
object Repeats {
  private val TWO = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
  /** Day names as people and models write them, in English and Slovak, to the day they mean. */
  private val NAMES: Map<String, DayOfWeek> = buildMap {
    DayOfWeek.entries.forEach { d -> val en = d.name.lowercase(); put(en, d); put(en.take(3), d); put(en.take(2), d); put(en + "s", d) }
    listOf("pondelok", "utorok", "streda", "štvrtok", "piatok", "sobota", "nedeľa").forEachIndexed { i, n -> put(n, DayOfWeek.of(i + 1)) }
    mapOf("po" to 1, "ut" to 2, "st" to 3, "št" to 4, "stvrtok" to 4, "pi" to 5, "so" to 6, "ne" to 7, "nedela" to 7, "stredu" to 3, "sobotu" to 6, "nedeľu" to 7).forEach { (k, v) -> put(k, DayOfWeek.of(v)) }
  }
  private fun daysOf(code: String): Set<DayOfWeek> = when {
    code == "daily" -> DayOfWeek.entries.toSet()
    code == "weekdays" -> DayOfWeek.entries.filter { it <= DayOfWeek.FRIDAY }.toSet()
    code.startsWith("days:") -> code.removePrefix("days:").split(',').mapNotNull { t -> TWO.indexOf(t).takeIf { it >= 0 }?.let { DayOfWeek.of(it + 1) } }.toSet()
    else -> emptySet() }
  private fun codeOf(days: Set<DayOfWeek>) = when (days.size) { 7 -> "daily"; else -> if (days == daysOf("weekdays")) "weekdays" else "days:" + days.sorted().joinToString(",") { TWO[it.value - 1] } }

  /** What was asked, as a stored code, or null when it can't be read (then nothing is set, and the person is asked). */
  fun code(repeat: String?, days: List<String>, first: ZonedDateTime): String? {
    val r = repeat?.trim()?.lowercase().orEmpty()
    return when (r) {
      "", "none", "once", "no", "never" -> "none"
      "daily", "every day", "everyday" -> "daily"
      "weekdays", "workdays", "every weekday" -> "weekdays"
      "weekly", "every week" -> codeOf(setOf(first.dayOfWeek))
      "monthly", "every month" -> "monthly"
      "days", "chosen days", "weekly on" -> days.mapNotNull { NAMES[it.trim().lowercase()] }.toSet().takeIf { it.isNotEmpty() && it.size == days.size }?.let(::codeOf)
      else -> null }
  }
  /** Whether the code repeats at all. */
  fun repeats(code: String) = code != "none" && code.isNotBlank()
  /** The occurrence on [d], or null when the code doesn't come that day. Monthly on the 31st comes on the last day of shorter months. */
  private fun on(code: String, clock: LocalTime, dom: Int, d: LocalDate, zone: ZoneId, weekly: DayOfWeek?): ZonedDateTime? {
    val hit = when {
      code == "monthly" -> d.dayOfMonth == minOf(dom.coerceIn(1, 31), d.lengthOfMonth())
      code == "weekly" -> d.dayOfWeek == weekly
      else -> d.dayOfWeek in daysOf(code) }
    // ZonedDateTime.of moves a time inside the spring gap forward by the gap, and takes the earlier one in autumn
    return if (hit) ZonedDateTime.of(d, clock, zone) else null
  }
  /** The first occurrence strictly after [after]. */
  fun next(code: String, clock: LocalTime, dom: Int, after: Instant, zone: ZoneId): Instant? = search(code, clock, dom, after, zone, false)
  /** The first occurrence at or after [from]: today's still counts when it is ahead. */
  fun first(code: String, clock: LocalTime, dom: Int, from: Instant, zone: ZoneId): Instant? = search(code, clock, dom, from, zone, true)
  private fun search(code: String, clock: LocalTime, dom: Int, t: Instant, zone: ZoneId, same: Boolean): Instant? {
    if (!repeats(code)) return null
    val weekly = if (code == "weekly") t.atZone(zone).dayOfWeek else null
    var d = t.atZone(zone).toLocalDate()
    repeat(400) { on(code, clock, dom, d, zone, weekly)?.toInstant()?.let { x -> if (x.isAfter(t) || same && x == t) return x }; d = d.plusDays(1) }
    return null
  }
  /**
   * After the clock or the time zone changed: the same local day and time in the zone the phone is in now. One that
   * already passed is left alone, so it still comes, late. A zone change moves things by about a day at most.
   */
  fun realign(code: String, clock: LocalTime, dom: Int, at: Instant, now: Instant, zone: ZoneId): Instant {
    if (!repeats(code) || at.isBefore(now)) return at
    val from = maxOf(now, at.minus(Duration.ofHours(30)))
    val c = if (code == "weekly") codeOf(setOf(at.atZone(zone).dayOfWeek)) else code
    return first(c, clock, dom, from, zone) ?: at
  }

  // ---- how it is said: the same words on the Reminders page and in what Pip is told to say back
  private val SK = listOf("pondelok", "utorok", "streda", "štvrtok", "piatok", "sobota", "nedeľa")
  private val SK_EVERY = listOf("Každý pondelok", "Každý utorok", "Každú stredu", "Každý štvrtok", "Každý piatok", "Každú sobotu", "Každú nedeľu")
  private fun en(d: DayOfWeek) = d.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
  private fun nth(n: Int) = n.toString() + if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
  fun words(code: String, at: ZonedDateTime, lang: String, dom: Int = at.dayOfMonth): String {
    val sk = lang == "sk"; val h = if (sk) at.format(DateTimeFormatter.ofPattern("H:mm")) else at.format(DateTimeFormatter.ofPattern("HH:mm"))
    val days = if (code == "weekly") setOf(at.dayOfWeek) else daysOf(code)
    val what = when {
      code == "daily" -> if (sk) "Každý deň" else "Every day"
      code == "weekdays" -> if (sk) "Pracovné dni" else "Weekdays"
      code == "monthly" -> if (sk) "Každý mesiac $dom." else "Every month on the ${nth(dom)}"
      days.size == 1 -> days.first().let { if (sk) SK_EVERY[it.value - 1] else "Every " + en(it) }
      days.isNotEmpty() -> days.sorted().let { l -> if (sk) l.map { SK[it.value - 1] }.let { n -> (n.dropLast(1).joinToString(", ") + " a " + n.last()).replaceFirstChar { it.uppercase() } }
        else l.map { en(it) + "s" }.let { n -> n.dropLast(1).joinToString(", ") + " and " + n.last() } }
      else -> "" }
    return "$what, $h"
  }
}
