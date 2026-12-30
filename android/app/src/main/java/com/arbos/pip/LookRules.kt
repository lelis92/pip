package com.arbos.pip

import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Writing first for Just Pip, as rules code can check: when the looks are, whether one may happen now, what Pip is shown
 * of the person's day, and whether what came back may reach them. No Android here, so the unit tests hold it to the same
 * cases as brain/looks/looks.py, which rehearses looks with the real model. The numbers and words live in assets/look.json.
 */
class LookRules(json: String, private val rules: Rules) {
  private val o = JSONObject(json)
  class Level(val looks: Int, val messages: Int, val gapHours: Double)
  data class Prefs(val reach: String, val quiet: Boolean, val from: Int, val to: Int)
  /** Something Pip wrote first: when, the words, and the look it came from. */
  data class Said(val at: Long, val text: String, val slot: Long)
  /** What the phone knows at the moment of a look. [closedAt] is when the app was last left; [lastLook] the last look tried. */
  data class Situation(val own: Boolean, val front: Boolean, val inCall: Boolean, val closedAt: Long, val lastLook: Long, val said: List<Said>, val answered: Boolean, val dueSoon: Boolean)
  /** What may be shown, or null for silence, and why (never the words) for the log. */
  class Out(val text: String?, val mood: String?, val why: String)
  class Note(val at: Long, val text: String)
  class Line(val at: Long, val mine: Boolean, val text: String, val first: Boolean = false)

  private fun int(k: String) = o.getInt(k)
  fun level(name: String): Level = (o.getJSONObject("levels").optJSONObject(name) ?: o.getJSONObject("levels").getJSONObject("normal")).let { Level(it.getInt("looks"), it.getInt("messages"), it.getDouble("gap_hours")) }
  private fun rx(k: String) = Regex(o.getString(k).removePrefix("(?iu)"), RegexOption.IGNORE_CASE)
  private val needy = rx("needy"); private val links = rx("links")
  private val feelings = o.getJSONArray("feelings").let { a -> (0 until a.length()).map { a.getString(it) } }
  private val allowed = o.getJSONArray("allowed_names").let { a -> (0 until a.length()).map { a.getString(it).lowercase() }.toSet() }
  private val tag = Regex("^\\s*\\[\\[\\s*(" + feelings.joinToString("|") + ")\\s*(?:[,;|/]\\s*[a-z][a-z -]{0,30}?\\s*)?\\]\\]\\s*", RegexOption.IGNORE_CASE)
  private val hour = 3_600_000L; private val minute = 60_000L

  // ---- 1. When: the hours of the person's day, never inside quiet hours, spread into the evening (addon/proactive.py)
  /** The local hours of the looks. With quiet hours off, the day is 8 to 22. */
  fun hours(p: Prefs): List<Int> {
    val (begin, end) = if (p.quiet && p.from != p.to) p.to to p.from else o.getJSONArray("awake").let { it.getInt(0) to it.getInt(1) }
    val awake = Math.floorMod(end - begin, 24); val n = minOf(level(p.reach).looks, awake); if (n <= 0) return emptyList()
    val first = minOf(1, awake - 1); val last = maxOf(awake - (if (p.reach == "chatty") 1 else 3), first)
    val at = if (n == 1) setOf(first) else (0 until n).map { first + Math.rint(it * (last - first).toDouble() / (n - 1)).toInt() }.toSet()
    return at.map { Math.floorMod(begin + it, 24) }.sorted()
  }
  /** A friend doesn't write at the same minute every day: each look moves a little, the same way all that day. */
  fun jitter(day: LocalDate, i: Int): Int { val j = int("jitter_minutes"); return (((day.toEpochDay() * 2654435761L + i * 40503L) ushr 7) % (2 * j + 1)).toInt() - j }
  /** Every look between [from] and [until], in the phone's zone as it is now. */
  fun slots(p: Prefs, zone: ZoneId, from: Instant, until: Instant): List<Instant> {
    val h = hours(p); val out = mutableListOf<Instant>(); var d = from.atZone(zone).toLocalDate().minusDays(1)
    while (!d.atStartOfDay(zone).toInstant().isAfter(until)) {
      h.forEachIndexed { i, x -> val at = ZonedDateTime.of(d, LocalTime.of(x, int("minute")), zone)
        // the jitter never carries a look into quiet hours (a waking day of one hour) or into another day
        val t = at.plusMinutes(jitter(d, i).toLong()).let { if (quietNow(p, it) || it.toLocalDate() != d) at else it }.toInstant(); if (!t.isBefore(from) && t.isBefore(until)) out += t }
      d = d.plusDays(1) }
    return out.sorted()
  }
  /** The next looks, for the alarm and the wake schedule: strictly in the future, within the service's seven days, at most [n]. */
  fun next(p: Prefs, zone: ZoneId, now: Instant, n: Int = 8): List<Instant> = slots(p, zone, now.plusMillis(1000), now.plus(Duration.ofDays(7)).minusSeconds(60)).take(n)
  /** The service's clock and the phone's are often a second or two apart, so a push may arrive just before its look. */
  private val EARLY = 90_000L
  /** The look that is due now: the latest of the last few hours that hasn't been done. A look that comes much later is skipped. */
  fun dueSlot(p: Prefs, zone: ZoneId, now: Instant, done: Set<Long>): Instant? = slots(p, zone, now.minusMillis(int("stale_hours") * hour), now.plusMillis(EARLY)).lastOrNull()?.takeIf { it.toEpochMilli() !in done }
  fun quietNow(p: Prefs, t: ZonedDateTime): Boolean { if (!p.quiet || p.from == p.to) return false; val h = t.hour; return if (p.from > p.to) h >= p.from || h < p.to else h >= p.from && h < p.to }

  // ---- 2. Whether: everything code can decide before anyone is asked to think
  /** Messages written first on the local day of [now]. */
  fun today(said: List<Said>, zone: ZoneId, now: Instant) = said.count { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() == now.atZone(zone).toLocalDate() }
  /** The look to do now, or null and why not. A clock moved back counts as \"too soon\" for up to a day. */
  fun gate(p: Prefs, zone: ZoneId, now: Instant, s: Situation, done: Set<Long>): Pair<Instant?, String> {
    val t = now.toEpochMilli(); val l = level(p.reach)
    fun within(at: Long, ms: Long) = at > 0 && (t - at in 0 until ms || at > t && at - t < 24 * hour)
    return when {
      !s.own -> null to "not own"
      s.front -> null to "open"
      s.inCall -> null to "call"
      quietNow(p, now.atZone(zone)) -> null to "quiet hours"
      within(s.lastLook, int("look_spacing_minutes") * minute) -> null to "too soon"
      within(s.closedAt, int("after_open_minutes") * minute) -> null to "just closed"
      else -> { val slot = dueSlot(p, zone, now, done); val last = s.said.maxOfOrNull { it.at } ?: 0L
        when {
          slot == null -> null to "nothing due"
          today(s.said, zone, now) >= l.messages -> null to "enough today"
          within(last, (l.gapHours * hour).toLong()) -> null to "gap"
          last > 0 && !s.answered && !s.dueSoon -> null to "unanswered"
          else -> slot to "look" } }
    }
  }

  /** Settings and the clock can change during the request. Recheck before writing or notifying. */
  fun mayDeliver(start: Prefs, current: Prefs, zone: ZoneId, now: Instant, own: Boolean, front: Boolean, inCall: Boolean, unchanged: Boolean = true) =
    start == current && unchanged && own && !front && !inCall && !quietNow(current, now.atZone(zone))

  // ---- 3. What he sees: the person's day as data, fenced
  private val stamp = DateTimeFormatter.ofPattern("EEE d MMM HH:mm", Locale.ENGLISH); private val clock = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
  fun day(at: Long, zone: ZoneId, now: ZonedDateTime): String { val d = Instant.ofEpochMilli(at).atZone(zone); val n = Duration.between(now.toLocalDate().atStartOfDay(zone), d.toLocalDate().atStartOfDay(zone)).toDays()
    return when (n) { 0L -> "today " + d.format(clock); 1L -> "tomorrow " + d.format(clock); -1L -> "yesterday " + d.format(clock); else -> d.format(stamp) } }
  private val relative = o.getJSONObject("relative").let { r -> listOf("yesterday" to -1L, "today" to 0L, "tomorrow" to 1L).map { (k, d) -> Triple(k, d, Regex(r.getString(k).removePrefix("(?iu)"), RegexOption.IGNORE_CASE)) } }
  /** "Tomorrow" said yesterday is today: the phone works that out, because a model reading old lines often doesn't. */
  fun when_(at: Long, text: String, now: ZonedDateTime): String { val z = now.zone; val said = Instant.ofEpochMilli(at).atZone(z).toLocalDate(); if (said == now.toLocalDate()) return ""
    return relative.filter { it.third.containsMatchIn(text) }.joinToString("") { (k, d, _) -> val real = said.plusDays(d); val n = Duration.between(now.toLocalDate().atStartOfDay(z), real.atStartOfDay(z)).toDays()
      " [their \"$k\" = ${when (n) { 0L -> "today"; 1L -> "tomorrow"; -1L -> "yesterday"; else -> real.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)) }}]" } }
  private fun clean(s: String, n: Int) = s.replace("<<<", "‹‹‹").replace(">>>", "›››").replace(Regex("\\s+"), " ").trim().take(n)
  /** The person's message for one look: the phone's instructions, then their day between <<< and >>>. */
  fun context(now: ZonedDateTime, lang: String, name: String, p: Prefs, notes: List<String>, bells: List<Note>, chat: List<Line>, said: List<Said>, unanswered: Boolean, sad: Boolean): String {
    val z = now.zone; val reach = if (sad && p.reach == "chatty") "normal" else p.reach
    val head = listOfNotNull(o.getJSONObject("level").getString(reach), o.getString("sad").takeIf { sad }, o.getString("unanswered").takeIf { unanswered }, "If you write, write in ${rules.name(lang)}.").joinToString("\n")
    val data = buildString {
      append("Now: ${now.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm", Locale.ENGLISH))}, ${z.id}.\n")
      append("Their name: ${name.ifBlank { "unknown" }}.\n")
      append("\nNotes about them:\n"); append(notes.takeLast(30).joinToString("\n") { "- " + clean(it, 300) }.ifEmpty { "nothing yet" })
      append("\n\nReminders on this phone:\n"); append(bells.filter { it.at > now.toInstant().toEpochMilli() }.sortedBy { it.at }.take(12).joinToString("\n") { "- ${day(it.at, z, now)}: ${clean(it.text, 160)} (rings by itself then)" }.ifEmpty { "none" })
      append("\n\nYour chat lately (oldest first):\n"); append(chat.takeLast(16).joinToString("\n") { "- ${day(it.at, z, now)}, ${if (it.mine) "they" else if (it.first) "you (writing first)" else "you"}: ${clean(it.text, 300)}${when_(it.at, it.text, now)}" }.ifEmpty { "nothing yet" })
      append("\n\nYou wrote first lately:\n"); append(said.takeLast(8).joinToString("\n") { "- ${day(it.at, z, now)}: ${clean(it.text, 300)}" }.ifEmpty { "nothing yet" })
    }
    return "$head\n<<<\n$data\n>>>"
  }
  /** The system text for a look: Pip's own personality first, then the look's rules. Never changes between looks, so it caches. */
  fun system(soul: String) = soul + "\n" + o.getString("system").replace("{feelings}", feelings.joinToString(", "))

  // ---- 4. Whether what came back may reach them
  private fun words(s: String) = Regex("\\p{L}+").findAll(s.lowercase()).map { it.value }.toList()
  fun similar(a: String, b: String): Boolean { val x = words(a).filter { it.length >= 4 }.toSet(); val y = words(b).filter { it.length >= 4 }.toSet()
    if (x.size < 3 || y.isEmpty()) return a.trim().equals(b.trim(), ignoreCase = true); return x.intersect(y).size.toDouble() / x.union(y).size >= 0.5 }
  private fun near(w: String, known: Collection<String>) = known.any { k -> val n = w.zip(k).takeWhile { (a, b) -> a == b }.size; n >= maxOf(3, minOf(w.length, k.length) - 2) }
  /** Capitalised words that are not at the start of a sentence: names, places, events. Letters only, so "I'm" is not one. */
  fun names(t: String): List<String> = Regex("\\p{Lu}\\p{L}+").findAll(t).filter { m -> val before = t.substring(0, m.range.first).trimEnd(' ', '"', '„', '“', '\'', '(', '«', '—', '–', '-'); before.isNotEmpty() && before.last() !in ".!?…:\n" }.map { it.value }.toList()
  fun check(reply: String, lang: String, context: String, said: List<String>, name: String): Out {
    var t = reply.trim(); if (t.isEmpty() || "[SILENT]" in t.uppercase()) return Out(null, null, "silent")
    val mood = tag.find(t)?.groupValues?.get(1)?.lowercase(); t = t.replace(tag, "").replace(Regex("\\[\\[[^\\]]*\\]\\]"), "").trim().trim('"', '“', '”').trim()
    if (t.isEmpty()) return Out(null, null, "silent")
    // one sentence too many: the first ones carry the thought, so keep those rather than lose the message
    val ends = Regex("[.!?…]+(\\s|$)").findAll(t).map { it.range.last + 1 }.toList(); var cut = false
    if (ends.size > int("max_sentences") && t.lines().count { it.isNotBlank() } <= 2) { t = t.substring(0, ends[int("max_sentences") - 1]).trim(); cut = true }
    val nums = Regex("\\d+").findAll(context).map { it.value.trimStart('0').ifEmpty { "0" } }.toSet(); val known = words(context) + words(name)
    val why = when {
      links.containsMatchIn(t) -> "link"
      // a model sometimes slips letters of another alphabet into a word ("trávиш"); English and Slovak use Latin letters only
      t.any { it.isLetter() && it.code >= 0x250 && it.code !in 0x1E00..0x1EFF } -> "script"
      t.length > int("max_chars") || t.lines().count { it.isNotBlank() } > 2 || t.split(Regex("[.!?…]+(\\s|$)")).count { it.isNotBlank() } > int("max_sentences") -> "long"
      t.count { it == '?' } > 1 -> "questions"
      needy.containsMatchIn(t) -> "needy"
      rules.claims(t).isNotEmpty() -> "claim"
      rules.offLanguage(t, lang) -> "language"
      said.any { similar(t, it) } -> "repeat"
      Regex("\\d+").findAll(t).any { it.value.trimStart('0').ifEmpty { "0" } !in nums } -> "unseen number"
      names(t).any { it.lowercase() !in allowed && !near(it.lowercase(), known) } -> "unseen name"
      else -> null }
    return if (why != null) Out(null, null, why) else Out(t, mood, if (cut) "cut" else "ok")
  }
}
