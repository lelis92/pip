package com.arbos.pip

import java.text.Normalizer
import java.time.*
import java.time.temporal.ChronoUnit

/**
 * When Pip may have a small life of his own (Life.kt), and how often. Pure: no Android, so every rule is tested.
 *
 * Four scenes, each only his face and his lights, and the steps of his own days (Days.kt), which come first. The pebbles'
 * chance below is now the chance of walking in on whatever he is busy with (Days.doing: the pebbles, a tune, his name). They are rare on purpose, so they stay special:
 * - Pebbles: you walk in on him stacking pebbles of light. The first quiet opening after the update always shows it (so it
 *   is seen and can be judged); after that at most once a day, after half an hour away, one opening in three, never
 *   straight after the pebbles themselves.
 * - Lenses: only while a watch is really running. On opening, at most every four hours, never twice in a row.
 * - Reading: whenever he is given a PDF or a text file; it is how a document looks to him now.
 * - Goodnight: when they say goodnight, or when the app is open around the start of their quiet hours. Once a night.
 *   The next morning's first opening is a stretch and a blink, once.
 * Never when something needs them, after something sad or serious, or in the night by itself. Sounds follow mute and
 * quiet hours.
 */
object LifeRules {
  enum class Kind { PEBBLES, LENSES, READING, GOODNIGHT, MORNING, DAYS }
  /** What is true now. [free]: nothing needs them (no question, card, message, typing, voice, game, dance, first
   *  meeting, work). [soft]: something sad or serious lately. Quiet hours [from] to [to]. [away]: ms since the app was closed. */
  data class Now(val at: ZonedDateTime, val free: Boolean, val soft: Boolean, val quiet: Boolean, val from: Int, val to: Int, val away: Long, val watching: Boolean, val reveal: Boolean = false)
  /** What already played: the last scene, and when each kind last did. Kept on the phone, nothing else. */
  data class Past(val last: Kind? = null, val pebblesAt: Long = 0, val lensesAt: Long = 0, val debut: Boolean = false, val night: LocalDate? = null, val morning: LocalDate? = null)

  const val AWAY = 30 * 60_000L; const val LENS_GAP = 4 * 3_600_000L; const val PEBBLE_CHANCE = 1 / 3f

  fun inQuiet(n: Now) = n.quiet && n.from != n.to && n.at.hour.let { if (n.from > n.to) it >= n.from || it < n.to else it in n.from until n.to }
  /** By itself he starts nothing at night: in quiet hours, or between midnight and six when there are none. */
  private fun night(n: Now) = inQuiet(n) || !n.quiet && n.at.hour < 6
  /** The early morning end of quiet hours: from five until they end. */
  private fun early(n: Now) = inQuiet(n) && n.at.hour in 5 until 12
  private fun wake(n: Now) = if (n.quiet && n.from != n.to) n.to else 6

  /** The scene for an opening of the app, if any. [roll] is a random number from 0 to 1. */
  fun opening(n: Now, p: Past, roll: Float): Kind? {
    if (!n.free || n.soft) return null
    val today = n.at.toLocalDate()
    if (p.night != null && p.night.plusDays(1) == today && p.morning != today && n.at.hour in wake(n) until 12 && !inQuiet(n) && n.away >= AWAY) return Kind.MORNING
    // a step of his own days that his face hasn't shown yet (Days.kt): what happened in his box since they last looked.
    // Also in the early morning end of quiet hours (from five), silently, since they are up and looking
    if (n.reveal && (!night(n) || early(n))) return Kind.DAYS
    if (night(n)) return null
    if (!p.debut) return Kind.PEBBLES
    val t = n.at.toInstant().toEpochMilli()
    if (n.watching && t - p.lensesAt >= LENS_GAP && p.last != Kind.LENSES) return Kind.LENSES
    val pebblesDay = if (p.pebblesAt > 0) Instant.ofEpochMilli(p.pebblesAt).atZone(n.at.zone).toLocalDate() else null
    if (n.away >= AWAY && roll < PEBBLE_CHANCE && pebblesDay != today && p.last != Kind.PEBBLES) return Kind.PEBBLES
    return null
  }

  /** A step of his days that no opening showed (it came during the first minute, or something was going on) may play
   *  once nothing needs them, nothing sad happened, and it is not the night. */
  fun mayReveal(n: Now) = n.free && !n.soft && (!night(n) || early(n))

  fun played(p: Past, k: Kind, at: ZonedDateTime): Past { val t = at.toInstant().toEpochMilli()
    return when (k) {
      Kind.PEBBLES -> p.copy(last = k, pebblesAt = t, debut = true)
      Kind.LENSES -> p.copy(last = k, lensesAt = t)
      Kind.GOODNIGHT -> p.copy(last = k, night = nightOf(at))
      Kind.MORNING -> p.copy(last = k, morning = at.toLocalDate())
      Kind.DAYS -> p.copy(last = k, debut = true)
      // a document always looks like this, so it neither counts nor breaks a run
      Kind.READING -> p } }

  private val GOODNIGHT = Regex("""^(?:(?:ok(?:ay)?|well|so|right|i'?m|i am|im|time to|ja|tak)\s+)?(?:good ?night|g'?night|night,? night|nighty night|nite|gn|sleep (?:well|tight)|off to bed|going to (?:bed|sleep)|bedtime|dobru ?noc|dobrou noc|idem spat|idem spinkat|ides spat|dobrej noci)\b[\s,!.]*(?:[\p{L}]+)?[\s,!.:)]*$""")
  /** Whether a message they sent is a goodnight, in English or Slovak (and Czech): short, and meant as one. */
  fun goodnight(text: String): Boolean {
    val s = Normalizer.normalize(text.trim().lowercase().replace('\u2019', '\''), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("[\\p{So}\\p{Cs}]+"), " ").trim().replace(Regex("\\s+"), " ")
    return s.isNotEmpty() && s.length <= 40 && GOODNIGHT.matches(s) }
  /** The night a moment belongs to: from noon to noon, so a goodnight after midnight is still last night's. */
  fun nightOf(t: ZonedDateTime): LocalDate = t.minusHours(12).toLocalDate()

  /** Whether he may say goodnight now: [asked] when they said it, otherwise only around the start of quiet hours. */
  fun mayGoodnight(n: Now, p: Past, asked: Boolean): Boolean {
    if (!n.free || n.soft || p.night == nightOf(n.at)) return false
    if (asked) return true
    if (!n.quiet || n.from == n.to) return false
    val start = n.at.truncatedTo(ChronoUnit.DAYS).withHour(n.from); val d = listOf(start.minusDays(1), start, start.plusDays(1)).minOf { Math.abs(Duration.between(it, n.at).toMinutes()) }
    val sign = listOf(start.minusDays(1), start, start.plusDays(1)).minBy { Math.abs(Duration.between(it, n.at).toMinutes()) }.let { if (n.at.isBefore(it)) -1 else 1 }
    return (sign * d) in -15 until 60 }

  /** His scene sounds: never when muted, never in quiet hours. */
  fun sounds(n: Now, muted: Boolean) = !muted && !inQuiet(n)

  /** The one short line of a scene, in the app's languages (English, Slovak). [held]: the pebbles held. [what]: the
   *  thing being watched, in their words. [name]: what he calls them, or empty. */
  fun line(k: Kind, lang: String, held: Boolean, what: String?, name: String): String? { val sk = lang == "sk"; val w = what?.trim()?.let { if (it.length > 24) it.take(23).trimEnd() + "…" else it }?.ifEmpty { null }
    return when (k) {
      Kind.PEBBLES -> if (sk) (if (held) "Drží!" else "Ups.") else if (held) "It held!" else "Oops."
      Kind.LENSES -> if (sk) (if (w != null) "Sledujem: $w" else "Dávam pozor") else if (w != null) "Keeping an eye on $w" else "Keeping an eye out"
      Kind.READING -> if (sk) "Čítam…" else "Reading…"
      Kind.GOODNIGHT -> (if (sk) "Dobrú noc" else "Goodnight") + if (name.isBlank()) (if (sk) "." else ", you.") else ", ${name.trim()}."
      Kind.MORNING -> (if (sk) "Dobré ráno" else "Morning") + if (name.isBlank()) "." else ", ${name.trim()}."
      Kind.DAYS -> null } }
}
