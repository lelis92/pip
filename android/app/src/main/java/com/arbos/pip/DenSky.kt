package com.arbos.pip

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.*

/**
 * The den's day: dawn, day, dusk and night from the phone's own clock. Sunrise and sunset come from the phone's time
 * zone alone (no location, so no new permission): a zone names a place (Europe/Copenhagen is at 55.7 N, 12.6 E), and a
 * zone we have no place for is taken at 50 degrees from the equator on its own side, on the meridian of its offset.
 * The sun's times are the NOAA approximation (within a few minutes at the named places). Pure, tested.
 */
object DenSky {
  enum class Phase { NIGHT, DAWN, DAY, DUSK }
  /** Sunrise and sunset in hours of local time (the phone's zone, that day); polar days and nights are clamped. */
  data class Sun(val rise: Float, val set: Float)
  /**
   * The moment: its phase, the next phase and how far the change to it has gone (0..1, over the last 6 minutes of a
   * phase), where the sun is (0 at the horizon, 1 at its highest, negative below), and the moon's age (0 new, .5 full).
   */
  data class Now(val phase: Phase, val next: Phase, val mix: Float, val sun: Float, val hour: Float, val moon: Float, val rise: Float, val set: Float)

  /** Half of dawn and of dusk, in hours, either side of sunrise and sunset. */
  const val TWILIGHT = .75f
  /** The last part of a phase, in hours, in which it dissolves into the next. */
  const val CHANGE = .1f

  private val PLACES = mapOf(
    "Europe/Copenhagen" to (55.68f to 12.57f), "Europe/Oslo" to (59.91f to 10.75f), "Europe/Stockholm" to (59.33f to 18.07f),
    "Europe/Helsinki" to (60.17f to 24.94f), "Europe/Berlin" to (52.52f to 13.40f), "Europe/Prague" to (50.08f to 14.44f),
    "Europe/Bratislava" to (48.15f to 17.11f), "Europe/Vienna" to (48.21f to 16.37f), "Europe/Warsaw" to (52.23f to 21.01f),
    "Europe/Budapest" to (47.50f to 19.04f), "Europe/London" to (51.51f to -.13f), "Europe/Dublin" to (53.35f to -6.26f),
    "Europe/Paris" to (48.86f to 2.35f), "Europe/Amsterdam" to (52.37f to 4.90f), "Europe/Brussels" to (50.85f to 4.35f),
    "Europe/Madrid" to (40.42f to -3.70f), "Europe/Lisbon" to (38.72f to -9.14f), "Europe/Rome" to (41.90f to 12.50f),
    "Europe/Zurich" to (47.37f to 8.54f), "Europe/Athens" to (37.98f to 23.73f), "Europe/Istanbul" to (41.01f to 28.98f),
    "Europe/Kyiv" to (50.45f to 30.52f), "Europe/Moscow" to (55.76f to 37.62f), "Atlantic/Reykjavik" to (64.15f to -21.94f),
    "America/New_York" to (40.71f to -74.01f), "America/Chicago" to (41.88f to -87.63f), "America/Denver" to (39.74f to -104.99f),
    "America/Los_Angeles" to (34.05f to -118.24f), "America/Toronto" to (43.65f to -79.38f), "America/Vancouver" to (49.28f to -123.12f),
    "America/Mexico_City" to (19.43f to -99.13f), "America/Sao_Paulo" to (-23.55f to -46.63f), "America/Argentina/Buenos_Aires" to (-34.60f to -58.38f),
    "Asia/Tokyo" to (35.68f to 139.69f), "Asia/Shanghai" to (31.23f to 121.47f), "Asia/Kolkata" to (28.61f to 77.21f),
    "Asia/Dubai" to (25.20f to 55.27f), "Asia/Singapore" to (1.35f to 103.82f), "Asia/Bangkok" to (13.76f to 100.50f),
    "Australia/Sydney" to (-33.87f to 151.21f), "Australia/Melbourne" to (-37.81f to 144.96f), "Pacific/Auckland" to (-36.85f to 174.76f),
    "Africa/Johannesburg" to (-26.20f to 28.05f), "Africa/Cairo" to (30.04f to 31.24f), "Africa/Lagos" to (6.52f to 3.38f), "UTC" to (51.48f to 0f))
  private val SOUTH = listOf("Australia/", "Pacific/Auckland", "America/Argentina", "America/Sao_Paulo", "America/Santiago", "Africa/Johannesburg", "Antarctica/")

  /** Where the zone is, as latitude and longitude in degrees. */
  fun place(zone: ZoneId, on: LocalDate = LocalDate.now(zone)): Pair<Float, Float> = PLACES[zone.id] ?: run {
    val off = zone.rules.getStandardOffset(on.atStartOfDay(zone).toInstant()).totalSeconds / 3600f
    (if (SOUTH.any { zone.id.startsWith(it) }) -50f else 50f) to off * 15f }

  /** Sunrise and sunset on [day] where the zone is, in its local hours. */
  fun sun(day: LocalDate, zone: ZoneId): Sun {
    val (lat, lon) = place(zone, day)
    val n = day.dayOfYear; val g = 2 * PI * (n - 1) / 365.0
    val eq = 229.18 * (.000075 + .001868 * cos(g) - .032077 * sin(g) - .014615 * cos(2 * g) - .040849 * sin(2 * g))
    val decl = .006918 - .399912 * cos(g) + .070257 * sin(g) - .006758 * cos(2 * g) + .000907 * sin(2 * g) - .002697 * cos(3 * g) + .00148 * sin(3 * g)
    val la = lat * PI / 180
    val arg = cos(90.833 * PI / 180) / (cos(la) * cos(decl)) - tan(la) * tan(decl)
    val offset = zone.rules.getOffset(day.atTime(12, 0).atZone(zone).toInstant()).totalSeconds / 3600.0
    val noon = (720 - 4 * lon - eq) / 60 + offset
    if (arg >= 1) return Sun((noon - .5).toFloat(), (noon + .5).toFloat())   // the sun stays down: a short grey noon
    if (arg <= -1) return Sun(0f, 24f)                                          // it stays up
    val ha = acos(arg) * 180 / PI
    return Sun((noon - 4 * ha / 60).toFloat(), (noon + 4 * ha / 60).toFloat()) }

  /** The moment [t], with [sun] for that day (or worked out). */
  fun at(t: ZonedDateTime, sun: Sun = sun(t.toLocalDate(), t.zone)): Now {
    val h = t.hour + t.minute / 60f + t.second / 3600f
    val r = sun.rise; val s = sun.set
    // the boundaries between phases, in hours
    val dawn0 = r - TWILIGHT; val day0 = r + TWILIGHT; val dusk0 = s - TWILIGHT; val night0 = s + TWILIGHT
    val (phase, end) = when {
      s - r >= 23.9f -> Phase.DAY to 99f
      h < dawn0 -> Phase.NIGHT to dawn0
      h < day0 -> Phase.DAWN to day0
      h < dusk0 -> Phase.DAY to dusk0
      h < night0 -> Phase.DUSK to night0
      else -> Phase.NIGHT to dawn0 + 24 }
    val next = Phase.entries[(phase.ordinal + 1) % 4]
    val mix = (1 - (end - h) / CHANGE).coerceIn(0f, 1f)
    // the sun's height, as a sine over the day between rise and set
    val up = if (h in r..s) sin(PI.toFloat() * (h - r) / (s - r)) else -min(abs(h - r), abs(h - s)).coerceAtMost(3f) / 3f
    // the moon's age from a known new moon (6 January 2000, 18:14 UTC), 29.53 days a month
    val days = (t.toInstant().epochSecond - 947182440L) / 86400.0
    val moon = ((days / 29.530588).let { it - floor(it) }).toFloat()
    return Now(phase, next, mix, up, h, moon, r, s) }
}
