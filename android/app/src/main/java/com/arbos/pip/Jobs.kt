package com.arbos.pip

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.*
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import org.json.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Just Pip's standing jobs: repeating reminders, things to watch and the morning note. Asked for in the chat (the remind,
 * watch and morning tools) and seen and stopped on the Reminders page. What wakes them: the service's wordless push (the
 * same schedule as the looks), this phone's own alarm, or the 15-minute safety job; all end in [due]. A watch only reads:
 * it has no way to send, buy, sign in or act, and its thinking gets no tools. The rules are in WatchRules and MorningRules.
 */
object Jobs {
  const val JOB = 8
  /** Prices the service charges (wrangler.jsonc) and what one small model reading costs at most, for the sums he is told. */
  private const val READ = 100; private const val SEARCH = 5000; private const val MODEL = 400
  val on get() = Looks.on
  var watches by mutableStateOf<List<WatchRules.Watch>>(emptyList()); private set
  var morning by mutableStateOf(MorningRules.Prefs(false, LocalTime.of(7, 30))); private set
  private val prefs get() = Store.prefs
  private val zone get() = ZoneId.systemDefault()
  val quiet get() = WatchRules.Quiet(Brain.quiet, Brain.from, Brain.to)
  private val lock = Mutex()
  private val lang get() = Minds.lang ?: Rules.shared.startLanguage()

  fun load() {
    watches = runCatching { JSONArray(prefs.getString("watches", "[]")).let { a -> List(a.length()) { WatchRules.Watch.of(a.getJSONObject(it)) } } }.getOrDefault(emptyList())
    morning = MorningRules.Prefs(prefs.getBoolean("morningOn", false), runCatching { LocalTime.parse(prefs.getString("morningAt", "07:30")) }.getOrDefault(LocalTime.of(7, 30)))
  }
  private fun keep(l: List<WatchRules.Watch>) { watches = l.filter { it.on || System.currentTimeMillis() - it.last < 14 * 86_400_000L || it.last == 0L && System.currentTimeMillis() - it.until < 14 * 86_400_000L }.takeLast(12)
    prefs.edit().putString("watches", JSONArray(watches.map { it.json() }).toString()).commit() }
  private fun put(w: WatchRules.Watch) = keep(watches.filter { it.id != w.id } + w)
  fun morningIs(p: MorningRules.Prefs) { morning = p; prefs.edit().putBoolean("morningOn", p.on).putString("morningAt", p.at.toString()).remove("morningPlace").commit(); plan() }
  fun stop(id: String) { watches.firstOrNull { it.id == id }?.let { put(it.copy(state = "stopped", last = System.currentTimeMillis())) }; plan() }
  fun change(id: String, every: Int?, days: Int?) { val w = watches.firstOrNull { it.id == id && it.on } ?: return
    val e = every?.let { if (w.query != null) 24 else when { it <= 6 -> 6; it <= 12 -> 12; else -> 24 } } ?: w.every
    val until = days?.let { Instant.ofEpochMilli(w.born).atZone(zone).plusDays(it.coerceIn(1, WatchRules.MAX_DAYS).toLong()).toInstant().toEpochMilli() } ?: w.until
    put(w.copy(every = e, until = until, next = minOf(w.next, WatchRules.nextCheck(System.currentTimeMillis(), e, w.copy(until = until), zone, quiet)))); plan() }
  /** Forget everything / back to the agent: watches and the note stop with Just Pip's account. */
  fun forget() { keep(emptyList()); morningIs(MorningRules.Prefs(false, LocalTime.of(7, 30))); prefs.edit().remove("morningDone").remove("glanceAt").apply(); cancelAlarms() }

  // ---- when
  /** The next times anything here needs the phone: for the service's wake schedule, merged with the looks there. */
  fun times(now: Long = System.currentTimeMillis()): List<Long> { if (!on) return emptyList()
    return (watches.filter { it.on }.map { maxOf(it.next, now + 60_000) } + listOfNotNull(MorningRules.next(morning, Instant.ofEpochMilli(now), zone)?.toEpochMilli())).filter { it < now + 7 * 86_400_000L - 60_000 }.sorted() }
  private fun alarm(what: String) = PendingIntent.getBroadcast(Store.app, ("jobs-$what").hashCode(), Intent(Store.app, JobAlarm::class.java).setAction(what), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  fun cancelAlarms() { val am = Store.app.getSystemService(AlarmManager::class.java); am.cancel(alarm("watch")); am.cancel(alarm("morning")) }
  /** The phone's own clock: inexact for watches (Android may delay it), exact for the morning note he chose a time for. */
  fun plan() { if (!on) { cancelAlarms(); return }
    val am = Store.app.getSystemService(AlarmManager::class.java); val now = System.currentTimeMillis()
    watches.filter { it.on }.minOfOrNull { it.next }?.let { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(it, now + 60_000), alarm("watch")) } ?: am.cancel(alarm("watch"))
    MorningRules.next(morning, Instant.ofEpochMilli(now), zone)?.let { runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it.toEpochMilli(), alarm("morning")) }.onFailure { _ -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it.toEpochMilli(), alarm("morning")) } } ?: am.cancel(alarm("morning"))
    Looks.plan() }
  fun woken(why: String) { if (!on) return; android.util.Log.i("PipJobs", "woken $why")
    val js = Store.app.getSystemService(JobScheduler::class.java); val c = ComponentName(Store.app, Check::class.java)
    val ok = runCatching { js.schedule(JobInfo.Builder(JOB, c).setExpedited(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build()) == JobScheduler.RESULT_SUCCESS }.getOrDefault(false)
    if (!ok) runCatching { js.schedule(JobInfo.Builder(JOB, c).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setOverrideDeadline(30 * 60_000L).build()) } }

  // ---- doing
  /** What is due now: the morning note, then each watch whose time has come. Every failure is quiet; nothing runs twice. */
  suspend fun due(why: String) { if (!on || !lock.tryLock()) return
    try {
      val now = Instant.now()
      MorningRules.due(morning, now, zone, prefs.getString("morningDone", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() })?.let { d ->
        prefs.edit().putString("morningDone", d.toString()).commit(); runCatching { morningNote(now) }.onFailure { android.util.Log.i("PipJobs", "morning failed ${it.javaClass.simpleName}") } }
      val t = now.toEpochMilli()
      if (!quiet.now(now.atZone(zone))) for (w in watches.filter { it.on && it.next <= t + 90_000 }) {
        val end = WatchRules.ending(w, t); if (end.say != null) { put(end.watch); tell(end.watch, end.say); continue }
        // the time is taken first: a second wake for it finds nothing due, even if this look never ends
        put(w.copy(next = WatchRules.nextCheck(t, w.every, w, zone, quiet)))
        val (r, fail) = look(w); val s = WatchRules.decide(w, r, fail, t, zone, quiet)
        android.util.Log.i("PipJobs", "$why ${w.id}: ${fail ?: r?.fail ?: "read"} -> ${s.say ?: "quiet"}")
        put(s.watch.copy(models = s.watch.models + if (lastAsked) 1 else 0)); s.say?.let { tell(s.watch, it) }
      }
    } finally { lock.unlock(); withContext(Dispatchers.Main) { plan() } }
  }
  private var lastAsked = false
  /** One look: read the page (or search), on the phone; ask the small model only when the phone can't tell. */
  suspend fun look(w: WatchRules.Watch): Pair<WatchRules.Reading?, String?> { lastAsked = false
    val text = try { if (w.link != null) Web.post("read", JSONObject().put("url", w.link).put("purpose", "watch")).optString("text")
      else Web.post("search", JSONObject().put("query", w.query).put("purpose", "watch").apply { if (w.lang in setOf("en", "sk")) put("lang", w.lang) }).optJSONArray("results")?.let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.joinToString("\n") { it.optString("title") + ": " + it.optString("text").ifEmpty { it.optString("snippet") } } }.orEmpty()
    } catch (e: CancellationException) { throw e } catch (e: Web.WebFailure) { return null to e.reason } catch (e: ThinkingService.Failure) { return null to e.reason } catch (e: java.io.IOException) { return null to "offline" } catch (e: Exception) { return null to "fetch_failed" }
    val r = WatchRules.read(w, text); if (!r.ask) return r to null
    lastAsked = true
    val words = WatchRules.question(w) + "\n<<<\n" + text.replace("<<<", "‹‹‹").replace(">>>", "›››").take(6000) + "\n>>>"
    return try { WatchRules.fromModel(w, OwnMind.service.look(WatchRules.SYSTEM, words, "watch"), text) to null }
      catch (e: CancellationException) { throw e } catch (e: ThinkingService.Failure) { null to e.reason } catch (e: java.io.IOException) { null to "offline" } catch (e: Exception) { null to "unclear" }
  }
  /** One message from a watch: his words and the compared value only, in the chat, the model's history and a notification. */
  private suspend fun tell(w: WatchRules.Watch, kind: String) {
    val text = WatchRules.message(kind, w, w.lang); val card = WatchArt.card(w, kind, text)
    withContext(Dispatchers.Main) {
      Brain.wrote(Msg("watch-${w.id}-$kind-${w.checks}", false, text, card = CardData(card), links = w.link?.let { listOf(Source(Web.host(it), it)) }, mood = if (kind == "met" || kind == "changed") "excited" else if (kind == "stuck") "concerned" else "calm"))
      if (Brain.front && kind == "met") cheer(w.lang)
    }
    OwnMind.alone { OwnMind.wroteFirst(text, ZonedDateTime.now(), "a watch they asked for found this; you wrote it") }
  }

  // ---- the morning note
  private suspend fun morningNote(now: Instant) {
    val z = now.atZone(zone); val today = z.toLocalDate(); val l = lang
    val rem = Bells.all.mapNotNull { b -> val t = Instant.ofEpochMilli(b.at).atZone(zone); if (t.toLocalDate() == today && !t.toInstant().isBefore(now.minusSeconds(3600))) t to b.text else null }.sortedBy { it.first }
    val cal = withTimeoutOrNull(20_000) { calendarToday(today) }
    val mail = if (Connected.ready && Connected.accounts.all().any { it.service == "gmail" && !it.lost }) withTimeoutOrNull(20_000) { runCatching { Connected.acts()["mail"]?.invoke(JSONObject().put("do", "new").put("days", 1)) }.getOrNull() }?.takeIf { it.ok }?.text?.take(900) else null
    val day = MorningRules.Day(Brain.you, rem, cal, mail, watches.filter { it.on }.map { WatchRules.summary(it, l, zone) + (it.value?.let { v -> ", now $v" } ?: "") }, ListRules.due(Lists.book, today))
    val words = MorningRules.context(day, z, l)
    val soul = Store.app.assets.open("soul.md").bufferedReader().use { it.readText() }
    val written = runCatching { OwnMind.service.look(soul + "\n" + MorningRules.SYSTEM, words, "watch") }.getOrNull()
    val out = written?.let { Looks.rules.check(it, l, words, emptyList(), Brain.you) }
    val text = out?.text ?: MorningRules.plain(day, l)
    android.util.Log.i("PipJobs", "morning ${out?.why ?: "plain"}")
    withContext(Dispatchers.Main) { Brain.wrote(Msg("morning-$today", false, text, card = CardData(WatchArt.morningCard(day, z, l, text)), mood = out?.mood ?: "happy")) }
    OwnMind.alone { OwnMind.wroteFirst(text, ZonedDateTime.now(), "the morning note they asked for; you wrote it") }
  }
  /** Today's events from the phone's own calendar, only when that permission was already given. */
  private fun calendarToday(d: LocalDate): String? { val c = Store.app
    if (c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != android.content.pm.PackageManager.PERMISSION_GRANTED) return null
    val a = d.atStartOfDay(zone).toInstant().toEpochMilli(); val b = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val uri = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon().also { android.content.ContentUris.appendId(it, a); android.content.ContentUris.appendId(it, b) }.build()
    val out = mutableListOf<String>()
    runCatching { c.contentResolver.query(uri, arrayOf(android.provider.CalendarContract.Instances.BEGIN, android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.ALL_DAY), null, null, android.provider.CalendarContract.Instances.BEGIN)?.use { q ->
      while (q.moveToNext() && out.size < 8) out += (if (q.getInt(2) == 1) "all day" else Instant.ofEpochMilli(q.getLong(0)).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))) + " " + q.getString(1).orEmpty().take(100) } }
    return out.joinToString("\n").ifEmpty { null } }

  /** The found moment in his face: glad, once he has said what he found (a feeling can't cut into his speaking). */
  private fun cheer(lang: String?) = Brain.scope.launch { delay(900); withTimeoutOrNull(30_000) { while (Brain.mood == Mood.SPEAK || Brain.words < 9999) delay(200) }; delay(300)
    if (Brain.front) Brain.feel(Mood.GLAD, 3200, if (lang == "sk") "Našiel som to!" else "Found it!") }
  /** Rarely and gently, when he opens the app and something is being watched: Pip glances aside for a moment. */
  fun glance() { if (!on) return; val now = System.currentTimeMillis()
    // he found something while the app was closed: the moment is still his, once, when it opens
    Brain.log.lastOrNull { !it.mine }?.takeIf { it.id.startsWith("watch-") && "-met-" in it.id && prefs.getString("cheered", "") != it.id && now - it.at < 86_400_000L }?.let { m ->
      prefs.edit().putString("cheered", m.id).apply(); cheer(Minds.lang); return }
    val w = watches.firstOrNull { it.on } ?: return
    if (now - prefs.getLong("glanceAt", 0) < 4 * 3_600_000L) return; prefs.edit().putLong("glanceAt", now).apply()
    Brain.scope.launch { delay(2400); if (Brain.mood == Mood.IDLE && Brain.front) Brain.feel(Mood.PEEK, 2800, if (w.lang == "sk") "Sledujem: ${w.what}" else "Keeping an eye on ${w.what}") } }

  // ---- asked for in the chat
  private fun tool(name: String, description: String, props: JSONObject, required: List<String>) = JSONObject().put("name", name).put("description", description)
    .put("parameters", JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(required)).put("additionalProperties", false))
  private fun str() = JSONObject().put("type", "string"); private fun num() = JSONObject().put("type", "number")
  private fun pick(vararg v: String) = JSONObject().put("type", "string").put("enum", JSONArray(v.toList()))
  val tools: List<JSONObject> get() = listOf(
    tool("remind", "Reminders on this phone. set: when (ISO 8601 local time with the offset from the phone block; for a repeat, the first time), text, and repeat only if they want it again: daily, weekdays, weekly (that weekday), monthly (that date) or days with days (e.g. [\"monday\",\"thursday\"]). " +
      "list: what is set, with ids. change: id, then any of when, text, repeat, days. stop: id. Say the time back in the phone's words.",
      JSONObject().put("do", pick("set", "list", "change", "stop")).put("when", str()).put("text", str()).put("repeat", pick("none", "daily", "weekdays", "weekly", "monthly", "days")).put("days", JSONObject().put("type", "array").put("items", str())).put("id", str()), listOf("do")),
    tool("watch", "Watch one web page (or a search) for them and write only when it matters. add: what (a short name of the thing in their words, like \"the blue lamp\" or \"Lumo tickets\"), link (the page's https address; find it with web first if needed) or query (only when there is no single page; then condition appears or gone with word), " +
      "condition below or above with value (a number) and unit (EUR, USD...), appears or gone with word (words on the page, like Sold out), or changes; every 6, 12 or 24 hours; days until it ends (default 30, at most 90). " +
      "At most 5. A watch only reads; it can never buy, send or sign in. list; change (id, every, days); stop (id). Say back what the phone says.",
      JSONObject().put("do", pick("add", "list", "change", "stop")).put("what", str()).put("link", str()).put("query", str()).put("condition", pick("below", "above", "appears", "gone", "changes"))
        .put("value", num()).put("unit", str()).put("word", str()).put("every", num()).put("days", num()).put("id", str()), listOf("do")),
    tool("morning", "A short morning note at a time they choose, from what they have today: reminders, calendar and mail when connected, and watches. It has no weather. set: at (HH:MM). stop.",
      JSONObject().put("do", pick("set", "stop")).put("at", str()), listOf("do")))

  /** Runs one of the three tools for the chat. The result is what the phone really did, in plain words for the model. */
  suspend fun act(name: String, a: JSONObject): Pair<String, Boolean> = withContext(Dispatchers.Main) { when (name) { "remind" -> remind(a); "watch" -> watchAsync(a); else -> morningTool(a) } }
  private fun days(a: JSONObject) = a.optJSONArray("days")?.let { d -> List(d.length()) { d.optString(it) } } ?: emptyList()
  /** When it comes, as a phrase that fits inside a sentence: "every Monday at 09:00". */
  private fun phrase(b: Bell, l: String) = b.whenWords(l).let { w -> if (l == "sk") w.replaceFirstChar { it.lowercase() }.replace(", ", " o ") else w.replaceFirstChar { it.lowercase() }.replace(Regex("^(today|tomorrow)"), "$1").replace(", ", " at ") }
  private fun said(b: Bell) = Repeats.repeats(b.repeat).let { r -> val w = phrase(b, "en") + if (lang == "sk") " (po slovensky: ${phrase(b, "sk")})" else ""
    if (r) "$w, first on ${Instant.ofEpochMilli(b.at).atZone(zone).format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH))}" else w }
  private fun remind(a: JSONObject): Pair<String, Boolean> {
    val now = System.currentTimeMillis()
    when (a.optString("do")) {
      "list" -> return (if (Bells.all.isEmpty()) "No reminders on this phone." else "Reminders on this phone:\n" + Bells.all.joinToString("\n") { "- id ${it.id}: ${said(it)}: ${it.text}" }) to true
      "stop" -> { val b = Bells.all.firstOrNull { it.id == a.optString("id") } ?: return "No reminder has that id; list them first. Nothing changed." to false
        Bells.drop(b.id); return "Stopped on this phone: \"${b.text}\". It won't come again." to true }
    }
    val old = if (a.optString("do") == "change") Bells.all.firstOrNull { it.id == a.optString("id") } ?: return "No reminder has that id; list them first. Nothing changed." to false else null
    if (a.optString("do") !in setOf("set", "change")) return "remind takes do: set, list, change or stop." to false
    val text = a.optString("text").trim().ifEmpty { old?.text.orEmpty() }; if (text.isEmpty() || text.length > 2000) return "Not set: text is missing." to false
    val at = a.optString("when").takeIf { it.isNotBlank() }?.let { runCatching { OffsetDateTime.parse(it).atZoneSameInstant(zone) }.getOrNull() ?: return "Not set: when must be ISO 8601 with the offset, like 2027-01-04T09:00:00+01:00." to false }
      ?: old?.let { Instant.ofEpochMilli(it.at).atZone(zone) } ?: return "Not set: when is missing." to false
    val code = if (a.has("repeat") || a.has("days")) Repeats.code(a.optString("repeat").ifEmpty { if (days(a).isNotEmpty()) "days" else "none" }, days(a), at) ?: return "Not set: repeat is none, daily, weekdays, weekly, monthly, or days with real day names." to false else old?.repeat ?: "none"
    val clock = at.toLocalTime().withSecond(0).withNano(0); val dom = at.dayOfMonth
    val first = if (Repeats.repeats(code)) Repeats.first(code, clock, dom, maxOf(at.toInstant(), Instant.ofEpochMilli(now)), zone)!! else at.toInstant()
    if (first.toEpochMilli() <= now) return "Not set: that time has passed. Ask when they mean." to false
    val b = Bell(old?.id ?: Seal.id(), first.toEpochMilli(), text, old?.ring ?: false, old?.write ?: true, code, if (Repeats.repeats(code)) clock.toString() else "", if (code == "monthly") dom else 0)
    Bells.set(b)
    return ((if (old != null) "Changed on this phone" else "Set on this phone") + ": \"$text\", ${said(b)}. Say it back in your own short words, keeping the days and the time exactly." + if (Repeats.repeats(code)) " It comes again by itself until they stop it." else "") to true
  }
  private suspend fun watchAsync(a: JSONObject): Pair<String, Boolean> {
    val now = System.currentTimeMillis()
    when (a.optString("do")) {
      "list" -> return (watches.filter { it.on }.ifEmpty { null }?.joinToString("\n", "Watching on this phone:\n") { "- id ${it.id}: ${WatchRules.summary(it, lang, zone)}${it.value?.let { v -> "; last seen $v" } ?: ""}" } ?: "Nothing is being watched.") to true
      "stop" -> { val w = watches.firstOrNull { it.id == a.optString("id") && it.on } ?: return "No watch has that id; list them first. Nothing changed." to false; stop(w.id); return "Stopped watching: ${w.what}." to true }
      "change" -> { val w = watches.firstOrNull { it.id == a.optString("id") && it.on } ?: return "No watch has that id; list them first. Nothing changed." to false
        change(w.id, a.optDouble("every").takeIf { !it.isNaN() }?.toInt(), a.optDouble("days").takeIf { !it.isNaN() }?.toInt())
        return "Changed: ${WatchRules.summary(watches.first { it.id == w.id }, lang, zone)}." to true }
      "add" -> {}
      else -> return "watch takes do: add, list, change or stop." to false
    }
    if (!on) return "Watching needs Just Pip's thinking on this phone." to false
    val ask = WatchRules.Ask(a.optString("what"), a.optString("link").ifBlank { null }, a.optString("query").ifBlank { null }, a.optString("condition"), a.optDouble("value").takeIf { !it.isNaN() },
      a.optString("word").ifBlank { null }, a.optString("unit"), a.optDouble("every", 6.0).toInt(), a.optDouble("days").takeIf { !it.isNaN() }?.toInt())
    val made = WatchRules.make(ask, lang, now, zone, quiet, watches); val w = made.watch ?: return "Not watching: ${made.error}" to false
    // the first look now: it shows the page can be read, and gives the value to say back
    val (r, fail) = withContext(Dispatchers.IO) { look(w) }
    if (fail != null || r?.value == null) return "Not watching: ${if (fail != null && fail in WatchRules.PASSING) "the service couldn't look just now ($fail)" else if (fail != null) "that page didn't open for me ($fail)" else "I couldn't find that on the page"}. Nothing was set." to false
    val s = WatchRules.decide(w, r, null, now, zone, quiet)
    if (s.say == "met") return "Not watching, because it is already true now: ${WatchRules.message("met", s.watch, "en")} Tell them so." to true
    val kept = s.watch.copy(models = if (lastAsked) 1 else 0); put(kept); plan()
    val c = WatchRules.monthly(kept, READ, SEARCH, MODEL)
    return ("Watching on this phone: ${WatchRules.summary(kept, lang, zone)}. Right now: ${kept.value}. I write only when it happens, or once when the watch ends. " +
      "At most about $%.2f a month (${c.checks} looks). Say back what, the condition, how often and the end date.".format(Locale.ENGLISH, c.worstMicro / 1e6)) to true
  }
  private fun morningTool(a: JSONObject): Pair<String, Boolean> {
    if (a.optString("do") == "stop") { morningIs(morning.copy(on = false)); return "The morning note is off." to true }
    if (!on) return "The morning note needs Just Pip's thinking on this phone." to false
    val at = a.optString("at").takeIf { it.isNotBlank() }?.let { runCatching { LocalTime.parse(it.trim().padStart(5, '0')) }.getOrNull() ?: return "Not set: at is HH:MM, like 07:30." to false } ?: morning.at
    morningIs(MorningRules.Prefs(true, at.withSecond(0).withNano(0)))
    return "Morning note set: every day at ${at.format(DateTimeFormatter.ofPattern("HH:mm"))}. It is short, and made only of what they have that day. It has no weather; if they asked for it, say so." to true
  }
}

/** This phone's own clock for watches and the morning note. */
class JobAlarm : BroadcastReceiver() {
  override fun onReceive(c: Context, i: Intent) { Jobs.woken(i.action ?: "alarm"); Jobs.plan() }
}
