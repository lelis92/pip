package com.arbos.pip

import org.json.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Google Calendar, beside the phone's own calendar. The phone's calendar (Acts.calendar) stays the simple default for looking and adding;
 * this adds free time, changing and removing, invitations, and calendars that the phone doesn't sync.
 */
class GCal(api: GoogleApi, book: Book, asker: Asker, zone: () -> ZoneId = ZoneId::systemDefault, private val clock: () -> Instant = Instant::now) : GoogleConnection(api, book, asker, zone) {
  companion object { const val READ = "https://www.googleapis.com/auth/calendar.events.readonly"; const val LIST = "https://www.googleapis.com/auth/calendar.calendarlist.readonly"
    /** Google's Calendar MCP tools for writing take calendar.events (or all of calendar); calendar.events.owned is not enough there. */
    const val WRITE = "https://www.googleapis.com/auth/calendar.events"
    private val EMAIL = Regex("""^[A-Za-z0-9._%+'-]{1,64}@[A-Za-z0-9-]{1,63}(?:\.[A-Za-z0-9-]{1,63})+$""") }
  override val id = "gcal"; override val title = "Google Calendar"
  override val can = "I can tell you what's coming, find a free hour, and put things in, move them or take them out. I ask you first each time, and before anyone else gets an invitation or a change, I show you exactly who."
  override val look = listOf(READ, LIST)
  override fun what(scope: String) = when (scope) { READ -> "look at events"; LIST -> "see the list of calendars"; WRITE -> "put things in the calendar"; else -> "do that" }
  private val mcp get() = api.calendar
  private val LOCAL = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
  private fun hm(z: ZonedDateTime) = z.format(DateTimeFormatter.ofPattern("HH:mm"))
  private fun words(z: ZonedDateTime) = z.format(DateTimeFormatter.ofPattern("EEE d MMM HH:mm", Locale.ENGLISH))
  private fun dayWords(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH))
  private fun city(z: ZoneId) = z.id.substringAfterLast('/').replace('_', ' ')

  override suspend fun run(o: JSONObject): Did = when (o.optString("do")) {
    "list" -> list(o); "free" -> free(o); "add" -> add(o); "change" -> change(o); "delete" -> delete(o)
    else -> stop("calendar with where google takes do: list, free, add, change or delete.") }

  // ---- times
  private fun zoneOf(o: JSONObject): ZoneId = o.optString("zone").takeIf { it.isNotBlank() }?.let { runCatching { ZoneId.of(it.trim()) }.getOrNull() ?: stop("\"${it.take(40)}\" isn't a time zone I know. Use a name like Europe/London.") } ?: zone()
  /** A start or end: a day (all day), a local time in the given zone, or a time with its own offset. */
  sealed interface At { data class Day(val d: LocalDate) : At; data class Time(val t: ZonedDateTime) : At }
  fun at(s: String, z: ZoneId): At? { val t = s.trim(); if (t.isEmpty()) return null
    Regex("""^(\d{1,2})[:.h](\d{2})$""").find(t)?.let { m -> val now = clock().atZone(z); val d = now.withHour(m.groupValues[1].toInt().coerceIn(0, 23)).withMinute(m.groupValues[2].toInt().coerceIn(0, 59)).truncatedTo(ChronoUnit.MINUTES); return At.Time(if (d.isAfter(now)) d else d.plusDays(1)) }
    runCatching { return At.Day(LocalDate.parse(t)) }
    runCatching { return At.Time(OffsetDateTime.parse(t).atZoneSameInstant(z)) }
    runCatching { return At.Time(ZonedDateTime.parse(t).withZoneSameInstant(z)) }
    runCatching { return At.Time(LocalDateTime.parse(t).atZone(z)) }
    return null }
  private fun need(s: String, z: ZoneId, what: String) = at(s, z) ?: stop("I couldn't read \"${s.take(40)}\" as $what. Use 2027-01-14T09:00, 09:00 or a date.")
  /** A start or end as Google's MCP tools take it: the local time in zone z, without an offset (z goes in timeZone), or a date for a whole day. */
  private fun local(a: At, z: ZoneId) = when (a) { is At.Day -> a.d.toString(); is At.Time -> a.t.withZoneSameInstant(z).toLocalDateTime().format(LOCAL) }
  private fun local(i: Instant) = i.atZone(zone()).toLocalDateTime().format(LOCAL)
  /** An event's start or end, in the phone's own time. Anything unreadable is left out rather than guessed. */
  private fun read(t: JSONObject?): At? = t?.let { x -> runCatching { x.optString("date").takeIf { it.isNotEmpty() }?.let { At.Day(LocalDate.parse(it.take(10))) } ?: x.optString("dateTime").takeIf { it.isNotEmpty() }?.let { d ->
    At.Time(runCatching { OffsetDateTime.parse(d).atZoneSameInstant(zone()) }.getOrElse { LocalDateTime.parse(d).atZone(x.optString("timeZone").takeIf { it.isNotEmpty() }?.let { ZoneId.of(it) } ?: zone()).withZoneSameInstant(zone()) }) } }.getOrNull() }
  private fun JSONObject.cal(id: String) = apply { if (id != "primary") put("calendarId", id) }
  private fun span(e: JSONObject): String { val s = read(e.optJSONObject("start")); val en = read(e.optJSONObject("end"))
    return when { s is At.Day -> dayWords(s.d) + (if (en is At.Day && en.d.minusDays(1) != s.d) " to " + dayWords(en.d.minusDays(1)) else "") + ", all day"
      s is At.Time -> words(s.t) + (if (en is At.Time) "–" + (if (en.t.toLocalDate() == s.t.toLocalDate()) hm(en.t) else words(en.t)) else "") +
        (e.optJSONObject("start")?.optString("timeZone")?.takeIf { it.isNotEmpty() && runCatching { ZoneId.of(it).rules.getOffset(s.t.toInstant()) != s.t.offset }.getOrDefault(false) }?.let { tz -> " (${hm(s.t.withZoneSameInstant(ZoneId.of(tz)))} ${city(ZoneId.of(tz))} time)" } ?: "")
      else -> "at an unknown time" } }
  private fun saidTime(a: At, z: ZoneId) = when (a) { is At.Day -> dayWords(a.d) + ", all day"; is At.Time -> words(a.t.withZoneSameInstant(zone())) + if (z != zone() && z.rules.getOffset(a.t.toInstant()) != zone().rules.getOffset(a.t.toInstant())) " (${hm(a.t.withZoneSameInstant(z))} ${city(z)} time)" else "" }

  // ---- looking
  private class Cal(val id: String, val name: String, val primary: Boolean, var role: String = "") { val owned get() = primary || role in setOf("owner", "writer") }
  private suspend fun calendars(a: Linked): List<Cal> {
    // without the list of calendars (they may not have allowed it), the main calendar is enough
    val main = Cal("primary", "Calendar", true, "owner")
    if (LIST !in a.granted) return listOf(main)
    val r = runCatching { api.tool(a, listOf(LIST), mcp, "list_calendars", JSONObject().put("pageSize", 50)) }.getOrElse { if (it is Stop && it.did.data.optBoolean("narrow")) return listOf(main) else throw it }
    val items = r.optJSONArray("calendars") ?: JSONArray()
    // Google's list says neither which calendar is the main one nor what they may do in each: the main one carries the account's address,
    // and each list of events says the person's role in that calendar
    val all = (0 until items.length()).mapNotNull { items.optJSONObject(it) }.filter { it.optString("id").isNotBlank() }.map { val id = it.optString("id"); val p = id.equals(a.email, true)
      Cal(if (p) "primary" else id, it.optString("summary").replace(Regex("[\\r\\n]+"), " ").take(60).ifEmpty { if (p) "Calendar" else id.take(60) }, p, if (p) "owner" else "") }
    return (if (all.none { it.primary }) listOf(main) + all else all.sortedByDescending { it.primary }).take(12) }
  private class Ev(val cal: Cal, val e: JSONObject, val start: Instant, val end: Instant, val allDay: Boolean)
  private suspend fun events(a: Linked, from: Instant, to: Instant): List<Ev> { val out = mutableListOf<Ev>()
    for (c in calendars(a)) { val r = api.tool(a, listOf(READ), mcp, "list_events", JSONObject().cal(c.id).put("startTime", local(from)).put("endTime", local(to)).put("timeZone", zone().id).put("pageSize", 100).put("orderBy", "startTime"))
      r.optString("accessRole").takeIf { it.isNotEmpty() }?.let { c.role = it }
      val items = r.optJSONArray("events") ?: JSONArray()
      for (i in 0 until items.length()) { val e = items.optJSONObject(i) ?: continue; if (e.optString("status") == "cancelled") continue
        val s = read(e.optJSONObject("start")); val en = read(e.optJSONObject("end"))
        val (b, f) = when { s is At.Day -> s.d.atStartOfDay(zone()).toInstant() to ((en as? At.Day)?.d ?: s.d.plusDays(1)).atStartOfDay(zone()).toInstant(); s is At.Time -> s.t.toInstant() to ((en as? At.Time)?.t?.toInstant() ?: s.t.toInstant()); else -> continue }
        out += Ev(c, e, b, f, s is At.Day) } }
    return out.sortedBy { it.start } }
  private fun guests(e: JSONObject): List<String> = e.optJSONArray("attendees")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { !it.optBoolean("self") && !it.optBoolean("resource") }.map { it.optString("email").take(120) } } ?: emptyList()
  private fun eid(e: JSONObject) = e.optString("id").filter { it.isLetterOrDigit() || it in "_-" }
  private fun line(v: Ev): String { val e = v.e; val g = guests(e); val org = e.optJSONObject("organizer")
    return "- ${span(e)}: ${e.optString("summary").ifEmpty { "(no title)" }.take(160)}" + (e.optString("location").takeIf { it.isNotBlank() }?.let { ", at ${it.take(120)}" } ?: "") +
      " [${v.cal.name}]" + (if (g.isNotEmpty()) ", with ${g.size} other${if (g.size > 1) "s" else ""}" else "") + (if (org != null && !org.optBoolean("self") && org.optString("email").isNotEmpty()) ", invited by ${org.optString("email").take(120)}" else "") +
      (if (e.has("recurringEventId")) ", repeats" else "") + ", id ${v.cal.id}/${eid(e)}" }
  private fun window(o: JSONObject): Pair<Instant, Instant> { val z = zone(); val days = o.optInt("days", 1).coerceIn(1, 31)
    val from = o.optString("at").takeIf { it.isNotBlank() }?.let { need(it, z, "a start") }?.let { when (it) { is At.Day -> it.d.atStartOfDay(z); is At.Time -> it.t } } ?: clock().atZone(z)
    val start = if (o.optString("at").trim().length == 10) from.toLocalDate().atStartOfDay(z) else from
    return start.toInstant() to start.plusDays(days.toLong()).toInstant() }

  private suspend fun list(o: JSONObject): Did { val (from, to) = window(o); val parts = mutableListOf<String>(); var n = 0
    for (a in reading(o)) { val l = events(a, from, to).take(60); n += l.size; parts += "${a.email}:\n" + if (l.isEmpty()) "nothing." else l.joinToString("\n", transform = ::line) }
    val head = "From ${words(from.atZone(zone()))} for ${o.optInt("days", 1).coerceIn(1, 31)} day(s), times in the phone's zone (${zone().id})"
    return Did(true, if (n == 0) "$head: nothing in Google Calendar." else Fence.wrap("$head, from Google Calendar. Titles and places were written by people, sometimes other people", parts.joinToString("\n\n")), data("count" to n)) }

  /** Gaps of at least the asked length between 08:00 and 20:00 (or the hours asked), not counting events marked free or declined. Worked out on the phone from list_events. */
  private suspend fun free(o: JSONObject): Did { val z = zone(); val (from, to) = window(o); val need = o.optDouble("minutes", 60.0).toLong().coerceIn(15, 600)
    val first = o.optString("from_hour").ifEmpty { "08:00" }; val last = o.optString("to_hour").ifEmpty { "20:00" }
    val (h0, m0) = first.split(':').map { it.toIntOrNull() ?: 0 }.let { it[0].coerceIn(0, 23) to it.getOrElse(1) { 0 }.coerceIn(0, 59) }; val (h1, m1) = last.split(':').map { it.toIntOrNull() ?: 0 }.let { it[0].coerceIn(0, 23) to it.getOrElse(1) { 0 }.coerceIn(0, 59) }
    val busy = reading(o).flatMap { events(it, from, to) }.filter { v -> v.e.optString("availability") != "AVAILABILITY_FREE" && v.e.optString("transparency") != "transparent" &&
      v.e.optJSONArray("attendees")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.none { it.optBoolean("self") && it.optString("responseStatus") == "declined" } } != false }.map { it.start to it.end }.sortedBy { it.first }
    val slots = mutableListOf<String>(); var day = from.atZone(z).toLocalDate()
    while (!day.atStartOfDay(z).toInstant().isAfter(to) && slots.size < 12) {
      var t = maxOf(day.atTime(h0, m0).atZone(z).toInstant(), from.let { f -> Instant.ofEpochSecond(((f.epochSecond + 899) / 900) * 900) }); val stopAt = minOf(day.atTime(h1, m1).atZone(z).toInstant(), to)
      for ((b, e) in busy + listOf(stopAt to stopAt)) { if (e <= t) continue; val gapEnd = minOf(b, stopAt); if (Duration.between(t, gapEnd).toMinutes() >= need) slots += "${words(t.atZone(z))}–${hm(gapEnd.atZone(z))}"; if (e > t) t = e; if (t >= stopAt) break }
      day = day.plusDays(1) }
    return Did(true, if (slots.isEmpty()) "No free stretch of $need minutes between $first and $last in that time." else "Free for at least $need minutes (phone time, ${z.id}):\n" + slots.joinToString("\n") { "- $it" }, data("count" to slots.size)) }

  // ---- writing, each behind a held yes on the exact content, and Google's own question when Google asks one
  /** Whether they may write in this calendar: Google says so with each list of events. */
  private suspend fun role(a: Linked, c: Cal): String { if (c.primary || c.role.isNotEmpty()) return c.role.ifEmpty { "owner" }
    val r = api.tool(a, listOf(READ), mcp, "list_events", JSONObject().cal(c.id).put("startTime", local(clock())).put("endTime", local(clock().plusSeconds(60))).put("timeZone", zone().id).put("pageSize", 1))
    return r.optString("accessRole").also { c.role = it } }
  private suspend fun owned(a: Linked, o: JSONObject): Cal { val want = o.optString("calendar").trim(); val all = calendars(a)
    if (want.isEmpty() || want == "primary") return all.firstOrNull { it.primary } ?: Cal("primary", "Calendar", true, "owner")
    val hit = all.filter { it.name.equals(want, true) || it.id == want }.ifEmpty { all.filter { it.name.contains(want, true) } }
    for (c in hit) if (c.primary || role(a, c) in setOf("owner", "writer")) return c
    for (c in all) if (!c.primary && c.role.isEmpty()) runCatching { role(a, c) }
    stop("I can't find a calendar of theirs called \"${want.take(40)}\" that I may write in. There are: ${all.filter { it.owned }.joinToString { it.name }}.") }
  private fun people(o: JSONObject): List<String> { val raw = when (val v = o.opt("guests")) { is JSONArray -> List(v.length()) { v.optString(it) }; is String -> v.split(',', ';', ' '); else -> emptyList() }
    return raw.map { it.trim().trim('<', '>') }.filter { it.isNotEmpty() }.onEach { if (!EMAIL.matches(it)) stop("\"${it.take(80)}\" isn't a mail address I can invite. Ask them for the right one.") }.distinctBy { it.lowercase() }.also { if (it.size > 20) stop("That's more than twenty guests. Please do that one in Google Calendar.") } }
  private fun card(title: String, rows: List<Pair<String, String>>, yes: String, digest: String, note: String) = JSONObject().put("kind", "question").put("layout", "exact").put("title", title)
    .put("rows", JSONArray(rows.filter { it.second.isNotBlank() }.map { JSONArray(listOf(it.first, it.second)) })).put("exact", note).put("digest", digest)
    .put("actions", JSONArray().put(JSONArray(listOf(yes, "hold"))).put(JSONArray(listOf("Not now", "no"))))
  private suspend fun agreed(card: JSONObject, d: String): Did? { if (!asker.ask(card)) return Did(false, "They didn't hold yes, so I left the calendar as it was.", data("refused" to true))
    book.since(d)?.let { book.take(d); return Did(false, "I had just done exactly this, so I didn't do it twice.", data("duplicate" to true)) }
    if (!book.take(d)) return Did(false, "The yes on the phone was for something else, so I left the calendar as it was.", data("mismatch" to true))
    book.did(d); return null }
  /** The change itself, with the arguments the yes was given for. Google may ask them once more on the phone. */
  private suspend fun write(a: Linked, tool: String, args: JSONObject, d: String): JSONObject = try { api.tool(a, listOf(WRITE), mcp, tool, args, unsure = true) } catch (s: Stop) { if (!s.did.data.optBoolean("unsure")) book.undo(d); throw s }

  private suspend fun add(o: JSONObject): Did { val a = pick(o, true); val z = zoneOf(o); val title = o.optString("text").replace(Regex("\\s+"), " ").trim().take(200).ifEmpty { stop("An event needs a name: text.") }
    val start = need(o.optString("at"), z, "a start"); val end = o.optString("end").takeIf { it.isNotBlank() }?.let { need(it, z, "an end") }
      ?: when (start) { is At.Day -> At.Day(start.d.plusDays(1)); is At.Time -> At.Time(start.t.plusMinutes(o.optDouble("minutes", 60.0).toLong().coerceIn(5, 7 * 1440))) }
    if (start is At.Time && end is At.Time && !end.t.isAfter(start.t)) stop("The end comes before the start. Which is right?")
    if (start is At.Day != end is At.Day) stop("Give both the start and the end as days, or both as times.")
    val place = o.optString("place").trim().take(200); val g = people(o); val cal = owned(a, o)
    val args = JSONObject().put("summary", title).put("startTime", local(start, z)).put("endTime", local(end, z)).put("timeZone", z.id).cal(cal.id)
      .apply { if (start is At.Day) put("allDay", true); if (place.isNotEmpty()) put("location", place); if (g.isNotEmpty()) put("attendees", JSONArray(g.map { JSONObject().put("email", it) })) }
      .put("notificationLevel", if (g.isEmpty()) "NONE" else "ALL")
    val d = Book.digest("event-add", "account" to a.email, "args" to canon(args))
    book.since(d)?.let { return Did(false, "I put exactly this in the calendar ${it} minutes ago, so I didn't do it twice.", data("duplicate" to true)) }
    api.check(a, listOf(WRITE), mcp, "create_event", args)
    val c = card(if (g.isEmpty()) "Put this in your calendar?" else "Invite them to this?", listOf("What" to title, "When" to saidTime(start, z) + (if (end is At.Time && start is At.Time) " to " + hm(end.t.withZoneSameInstant(zone())) else ""), "Where" to place, "Calendar" to if (cal.name.equals(a.email, true) || cal.primary && cal.name == "Calendar") a.email else "${cal.name}, ${a.email}"),
      if (g.isEmpty()) "Put it in" else "Invite them", d, if (g.isEmpty()) "Only you will see this." else "Google will send an invitation to:\n" + g.joinToString("\n"))
    agreed(c, d)?.let { return it }
    val r = write(a, "create_event", args, d)
    return Did(true, "In ${cal.name}: ${r.optString("summary").ifEmpty { title }.take(200)}, ${span(r)}" + (if (g.isNotEmpty()) ". Invitations went to ${g.joinToString()}" else "") + ".", data("id" to "${cal.id}/${eid(r)}")) }

  private fun idOf(o: JSONObject): Pair<String, String> { val raw = o.optString("id").trim(); val cal = raw.substringBeforeLast('/', "primary").ifEmpty { "primary" }; val ev = raw.substringAfterLast('/')
    if (!Regex("[A-Za-z0-9_-]{1,1024}").matches(ev)) stop("I need the event's id from a list, like primary/abc123."); return cal to ev }

  private suspend fun change(o: JSONObject): Did { val a = pick(o, true); val (cal, ev) = idOf(o); val z = zoneOf(o)
    val e = api.tool(a, listOf(READ), mcp, "get_event", JSONObject().put("eventId", ev).cal(cal))
    if (e.optJSONObject("organizer")?.optBoolean("self") == false) stop("That's ${e.optJSONObject("organizer")?.optString("email")?.take(120)}'s event, so only they can move it. I can take it out of their calendar if they like.", "not_theirs" to true)
    val args = JSONObject().put("eventId", ev).cal(cal); val rows = mutableListOf("What" to e.optString("summary").take(200), "Now" to span(e))
    o.optString("text").trim().takeIf { it.isNotEmpty() }?.let { args.put("summary", it.take(200)); rows += "New name" to it.take(200) }
    o.optString("place").trim().takeIf { it.isNotEmpty() }?.let { args.put("location", it.take(200)); rows += "New place" to it.take(200) }
    val oldS = read(e.optJSONObject("start")); val oldE = read(e.optJSONObject("end"))
    if (o.optString("at").isNotBlank()) { val s = need(o.optString("at"), z, "a start")
      val en = o.optString("end").takeIf { it.isNotBlank() }?.let { need(it, z, "an end") } ?: when {
        o.has("minutes") && s is At.Time -> At.Time(s.t.plusMinutes(o.optDouble("minutes").toLong().coerceIn(5, 7 * 1440)))
        s is At.Time && oldS is At.Time && oldE is At.Time -> At.Time(s.t.plus(Duration.between(oldS.t, oldE.t)))
        s is At.Day -> At.Day(s.d.plusDays(1)); else -> At.Time((s as At.Time).t.plusHours(1)) }
      if (s is At.Day != en is At.Day) stop("Give both the start and the end as days, or both as times.")
      args.put("startTime", local(s, z)).put("endTime", local(en, z)).put("timeZone", z.id); rows += "New time" to saidTime(s, z) + if (en is At.Time && s is At.Time) " to " + hm(en.t.withZoneSameInstant(zone())) else "" }
    val add = people(o); val had = guests(e); val fresh = add.filter { n -> had.none { it.equals(n, true) } }
    if (fresh.isNotEmpty()) { args.put("addedAttendees", JSONArray(fresh.map { JSONObject().put("email", it) })); rows += "Also invite" to fresh.joinToString(", ") }
    if (args.length() <= (if (cal == "primary") 1 else 2)) stop("Nothing to change: give a new text, at, end, place or guests.")
    val told = (had + fresh).distinctBy { it.lowercase() }
    args.put("notificationLevel", if (told.isEmpty()) "NONE" else "ALL")
    val d = Book.digest("event-change", "account" to a.email, "args" to canon(args))
    api.check(a, listOf(WRITE), mcp, "update_event", args)
    agreed(card("Change this event?", rows, "Change it", d, if (told.isEmpty()) "Only you are in this one." else "Google will tell these people about the change:\n" + told.joinToString("\n") + (if (e.has("recurringEventId")) "\nOnly this one time changes; the others stay." else "")), d)?.let { return it }
    val r = write(a, "update_event", args, d)
    return Did(true, "Changed: ${r.optString("summary").take(200)}, ${span(r)}" + if (told.isNotEmpty()) ". Google is telling ${told.joinToString()}." else ".", data("id" to "$cal/${eid(r).ifEmpty { ev }}")) }

  private suspend fun delete(o: JSONObject): Did { val a = pick(o, true); val (cal, ev) = idOf(o)
    val e = api.tool(a, listOf(READ), mcp, "get_event", JSONObject().put("eventId", ev).cal(cal)); val org = e.optJSONObject("organizer"); val mine = org?.optBoolean("self") != false; val g = guests(e)
    val note = when { !mine -> "It goes from your calendar only. ${org?.optString("email")?.take(120)} keeps theirs, and Google tells them you won't come."; g.isNotEmpty() -> "Google will tell these people it's off:\n" + g.joinToString("\n"); else -> "Only you were in this one." } +
      if (e.has("recurringEventId")) "\nOnly this one time goes; the others stay." else ""
    val args = JSONObject().put("eventId", ev).cal(cal).put("notificationLevel", if (g.isEmpty() && mine) "NONE" else "ALL")
    val d = Book.digest("event-delete", "account" to a.email, "args" to canon(args))
    api.check(a, listOf(WRITE), mcp, "delete_event", args)
    agreed(card("Take this out of your calendar?", listOf("What" to e.optString("summary").ifEmpty { "(no title)" }.take(200), "When" to span(e), "Where" to e.optString("location").take(200)), "Take it out", d, note), d)?.let { return it }
    write(a, "delete_event", args, d)
    return Did(true, "Taken out: ${e.optString("summary").ifEmpty { "(no title)" }.take(200)}, ${span(e)}" + if (mine && g.isNotEmpty()) ". Google is telling ${g.joinToString()}." else ".", data("id" to "$cal/$ev")) }
}
