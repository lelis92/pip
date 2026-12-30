package com.arbos.pip

import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * What he remembers about his person beyond the note itself (when it was said, the day it is about, what kind of thing it
 * is, whether he asked), and the one thing he may bring up himself. The phone works out every day; the model never does.
 * No Android here, so it is tested as it is. Numbers and patterns: assets/feelings.json "care". FEELINGS.md says why.
 */
class Care(json: String) {
  private val o = JSONObject(json).getJSONObject("care")
  private fun rx(p: String) = Regex(p.removePrefix("(?iu)"), RegexOption.IGNORE_CASE)
  private val d = o.getJSONObject("dates")
  private val today = rx(d.getString("today")); private val tomorrow = rx(d.getString("tomorrow")); private val after = rx(d.getString("after_tomorrow"))
  private val yesterday = rx(d.getString("yesterday")); private val next = rx(d.getString("next"))
  private val weekdays = d.getJSONArray("weekdays").let { a -> List(a.length()) { rx(a.getString(it)) } }
  private val months = d.getJSONArray("months").let { a -> List(a.length()) { a.getString(it) } }
  private val month = months.joinToString("|") { "(?:$it)" }
  private val dayMonth = rx("(?<!\\d)(\\d{1,2})(?:st|nd|rd|th)?\\.?\\s+(?:of\\s+)?($month)\\b"); private val monthDay = rx("\\b($month)\\s+(\\d{1,2})(?:st|nd|rd|th)?(?!\\d)")
  private val numeric = rx("(?<![\\d.])(\\d{1,2})\\.\\s?(\\d{1,2})\\.(?!\\d)")
  private val painful = rx(o.getString("painful")); private val illness = rx(o.getString("illness"))
  private val kinds = o.getJSONArray("kinds").let { a -> List(a.length()) { a.getString(it) } }
  private fun range(k: String) = o.getJSONArray(k).let { it.getLong(0)..it.getLong(1) }
  private val hour = 3_600_000L

  /** When it was said, the day it is about (ISO, or null), what kind of thing it is, when he asked about it, and how often it was offered. */
  data class Meta(val at: Long, val on: String?, val kind: String, val raised: Long = 0, val offers: Int = 0) {
    companion object {
      fun read(s: String?): Map<String, Meta> = runCatching { val j = JSONObject(s!!); j.keys().asSequence().associateWith { k -> j.getJSONObject(k).run { Meta(getLong("at"), optString("on").ifEmpty { null }, getString("kind"), optLong("raised"), optInt("offers")) } } }.getOrDefault(emptyMap())
      /** Only what belongs to a note that is still there: a note removed takes its day and marks with it. */
      fun write(m: Map<String, Meta>, notes: List<String>) = JSONObject().apply { for (n in notes) m[n]?.let { v -> put(n, JSONObject().put("at", v.at).put("on", v.on ?: "").put("kind", v.kind).put("raised", v.raised).put("offers", v.offers)) } }.toString()
    }
  }
  /** What the phone knows of the message in front of it. */
  data class Turn(val careful: Boolean, val sad: Boolean, val detail: Boolean, val sore: Boolean, val words: Int, val file: Boolean)

  /** The one day these words are about, or null for none or more than one. Relative words count from [said]. */
  fun dayOf(text: String, said: ZonedDateTime): LocalDate? { val base = said.toLocalDate(); val found = mutableSetOf<LocalDate>()
    if (after.containsMatchIn(text)) found += base.plusDays(2)
    val rest = after.replace(text, " ")
    if (today.containsMatchIn(rest)) found += base; if (tomorrow.containsMatchIn(rest)) found += base.plusDays(1); if (yesterday.containsMatchIn(rest)) found += base.minusDays(1)
    weekdays.forEachIndexed { i, w -> w.findAll(rest).forEach { m -> val gap = Math.floorMod(i + 1 - base.dayOfWeek.value, 7)
      found += base.plusDays(if (next.containsMatchIn(rest.substring(0, m.range.first))) (if (gap == 0) 7 else gap).toLong() else gap.toLong()) } }
    fun add(day: Int, m: Int) { runCatching { var x = LocalDate.of(base.year, m, day); if (x.isBefore(base.minusDays(60))) x = x.plusYears(1); found += x } }  // 31.2. or a time such as 10.30. is no day
    fun monthOf(w: String) = months.indexOfFirst { Regex("^(?:$it)$", RegexOption.IGNORE_CASE).matches(w) } + 1
    dayMonth.findAll(rest).forEach { add(it.groupValues[1].toInt(), monthOf(it.groupValues[2])) }
    monthDay.findAll(rest).forEach { add(it.groupValues[2].toInt(), monthOf(it.groupValues[1])) }
    numeric.findAll(rest).forEach { add(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
    return found.singleOrNull() }

  /** Death and break-ups are painful, never raised by him; someone being ill is illness, asked about gently once. Whatever the
   *  model called it. An unknown kind is a plain fact. */
  fun kind(note: String, given: String?) = when { painful.containsMatchIn(note) -> "painful"; illness.containsMatchIn(note) -> "illness"; else -> given?.trim()?.lowercase()?.takeIf { it in kinds } ?: "fact" }
  private fun fromWords(k: String, said: String) = when { k == "painful" || painful.containsMatchIn(said) -> "painful"; k == "illness" || illness.containsMatchIn(said) -> "illness"; else -> k }
  private val dated = setOf("plan", "worry", "illness", "painful")
  /** A new note. Its day comes only from what the person said this turn, and only if that names exactly one: the note's own
   *  words are the model's, and a model works dates out wrong ("od včera (nedeľa 27. 12.)"). Their kind can still mark it painful. */
  fun meta(note: String, given: String?, said: String, now: ZonedDateTime): Meta { val k = fromWords(kind(note, given), said)
    val on = if (k in dated) dayOf(said, now) else null
    return Meta(now.toInstant().toEpochMilli(), on?.toString(), k) }
  /** A note they changed in What I remember: still said when it was, its day and kind worked out again from the new words. */
  fun edited(m: Meta, text: String, now: ZonedDateTime): Meta { val said = Instant.ofEpochMilli(if (m.at > 0) m.at else now.toInstant().toEpochMilli()).atZone(now.zone); val k = kind(text, m.kind)
    return m.copy(on = if (k in dated) dayOf(text, said)?.toString() else null, kind = k) }

  /** When a conversation began: a quiet while of [conversation_minutes] starts a new one. */
  fun conversation(lastTurn: Long, start: Long, now: Long) = if (lastTurn <= 0 || now - lastTurn > o.getLong("conversation_minutes") * 60_000) now else start

  /** The note he may ask about now, or null. One per conversation, rarely, never on a hard or busy message. */
  fun pick(notes: List<Pair<String, Meta>>, now: ZonedDateTime, t: Turn, start: Long, lastOffer: Long): String? {
    val ms = now.toInstant().toEpochMilli()
    if (t.careful || t.sad || t.detail || t.sore || t.file || t.words > o.getInt("max_words")) return null
    if (lastOffer > 0 && (lastOffer >= start || ms - lastOffer < o.getLong("offer_gap_hours") * hour)) return null
    fun age(m: Meta) = ChronoUnit.DAYS.between(Instant.ofEpochMilli(m.at).atZone(now.zone).toLocalDate(), now.toLocalDate())
    val open = notes.filter { (_, m) -> m.at > 0 && m.raised == 0L && m.offers < o.getInt("max_offers") && m.kind != "painful" && m.kind != "fact" }
    // a plan's day has passed; or it is that evening, and it was told on an earlier day ("dentist tomorrow at 10", asked about at seven)
    val evening = now.hour >= o.getInt("same_day_from_hour")
    val passed = open.filter { it.second.on != null }.map { it to ChronoUnit.DAYS.between(LocalDate.parse(it.second.on), now.toLocalDate()) }.filter { it.second in range("plan_days") || it.second == 0L && evening && age(it.first.second) > 0 }.sortedBy { it.second }.map { it.first }
    val undated = open.filter { it.second.on == null }
    // someone close is ill: asked about gently, once, a day or more after they said, while it is still open
    val ill = open.filter { it.second.kind == "illness" && age(it.second) in range("illness_days") }
    val worries = undated.filter { it.second.kind in listOf("worry", "plan") && age(it.second) in range("worry_days") }
    val people = undated.filter { it.second.kind in listOf("person", "pet") && age(it.second) in range("person_days") }
    return (passed.filter { it.second.kind != "illness" } + ill + worries + people).firstOrNull()?.first }

  private val long = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
  private fun rel(n: Long) = when { n == 0L -> "today"; n == 1L -> "tomorrow"; n == -1L -> "yesterday"; n > 1 -> "in $n days"; else -> "${-n} days ago" }
  private fun fence(s: String) = s.replace("<<<", "‹‹‹").replace(">>>", "›››").replace(Regex("\\s+"), " ").trim().take(240)
  /** The phone's line offering it, with the real day worked out here. */
  fun offer(note: String, m: Meta, now: ZonedDateTime): String { val day = m.on?.takeIf { m.kind != "illness" }?.let(LocalDate::parse)
    val whenWords = if (day != null) "the phone's day for it: ${rel(ChronoUnit.DAYS.between(now.toLocalDate(), day))}, ${day.format(long)}" + (if (day == now.toLocalDate()) "; ask only if it has surely happened by now" else "")
      else ChronoUnit.DAYS.between(Instant.ofEpochMilli(m.at).atZone(now.zone).toLocalDate(), now.toLocalDate()).let { if (it == 1L) "they told you yesterday" else "they told you $it days ago" }
    return o.getString(if (m.kind == "illness") "offer_gentle" else "offer").replace("{note}", fence(note)).replace("{when}", whenWords) }
  /** A note as the model reads it: with the phone's day and how it stands, and a mark for what is painful. [asked] adds whether he
   *  already asked about it, for writing first only: in the chat that would change the memory text mid-conversation and lose the
   *  provider's cache, and the phone never offers it again anyway. */
  fun annotate(note: String, m: Meta?, now: ZonedDateTime, asked: Boolean = false): String { if (m == null) return note
    val day = m.on?.let(LocalDate::parse)?.let { " [the phone: ${it.format(long)}, ${rel(ChronoUnit.DAYS.between(now.toLocalDate(), it))}]" } ?: ""
    return note + day + (if (m.kind == "painful") " [painful]" else if (m.kind == "illness") " [illness]" else "") + (if (asked && m.raised > 0) " [you already asked]" else "") }
  /** The short line under a note in What I remember. */
  fun shown(m: Meta?, now: ZonedDateTime): String { if (m == null) return ""; if (m.kind == "painful") return "I'll leave this to you."; if (m.kind == "illness" && m.raised == 0L) return "I may ask gently, once."
    val day = m.on?.let(LocalDate::parse)?.format(long); return listOfNotNull(day, if (m.raised > 0) (if (day != null) "I asked how it went" else "I asked about it") else null).joinToString(". ") + if (m.raised > 0) "." else "" }

  private val plain = setOf("today", "tonight", "tomorrow", "yesterday", "morning", "evening", "afternoon", "zajtra", "pozajtra", "dnes", "včera", "zítra", "ráno", "večer", "that", "this", "with", "have", "about", "their", "there", "will", "from", "went", "going", "they", "them", "next", "budúci", "worried", "nervous") +
    listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
  private fun topics(s: String) = Regex("\\p{L}+").findAll(s.lowercase()).map { it.value }.filter { it.length >= 4 && it !in plain }.toList()
  /** Whether a reply is about the note: a shared word, allowing for Slovak endings (zubár, zubára). */
  fun mentioned(reply: String, note: String): Boolean { val a = topics(note); return topics(reply).any { w -> a.any { n -> val k = w.zip(n).takeWhile { (x, y) -> x == y }.size; k >= 4 && k >= minOf(w.length, n.length) - 2 } } }

}
