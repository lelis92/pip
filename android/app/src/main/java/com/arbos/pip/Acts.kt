package com.arbos.pip

import android.Manifest
import android.app.AlarmManager
import android.app.role.RoleManager
import android.content.*
import android.content.pm.PackageManager
import android.hardware.camera2.*
import android.media.AudioManager
import android.net.Uri
import android.os.*
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import kotlinx.coroutines.*
import org.json.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/** One ability as the settings page and the agent see it. */
class Ability(val title: String, val on: Boolean, val state: String, val need: Need? = null)

/** The plain abilities: apps and links, the clock, the calendar, the torch, volume and battery. */
object Acts {
  private val c get() = Store.app; private val pm get() = c.packageManager
  class App(val label: String, val pkg: String)

  // ---- apps and links
  fun installed(): List<App> = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
    .map { App(it.loadLabel(pm).toString(), it.activityInfo.packageName) }.distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
  private fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
  /** Apps whose name fits what was said, the best first. */
  fun find(name: String): List<App> { val n = key(name); if (n.isEmpty()) return emptyList(); val all = installed()
    all.filter { key(it.label) == n }.let { if (it.isNotEmpty()) return it }
    all.filter { key(it.label).startsWith(n) }.let { if (it.isNotEmpty()) return it }
    all.filter { key(it.label).contains(n) || key(it.label).length >= 4 && n.contains(key(it.label)) }.let { if (it.isNotEmpty()) return it }
    val words = name.lowercase().split(Regex("\\W+")).filter { it.length > 1 }; return all.filter { a -> words.isNotEmpty() && words.all { key(a.label).contains(it) } } }
  fun label(pkg: String?): String = pkg?.let { runCatching { pm.getApplicationLabel(pm.getApplicationInfo(it, 0)).toString() }.getOrNull() } ?: pkg ?: "the app"

  suspend fun open(o: JSONObject): Did { val link = o.optString("link"); val name = o.optString("name")
    if (link.isNotEmpty()) { val u = Uri.parse(link); val s = u.scheme?.lowercase() ?: return Did(false, "\"$link\" isn't a link I understand.")
      if (s in setOf("intent", "file", "content", "javascript", "data", "android-app")) return Did(false, "I don't open $s: links; they can reach into other apps' insides.")
      val i = Intent(Intent.ACTION_VIEW, u); val app = if (name.isNotEmpty()) find(name).firstOrNull() else null; app?.let { i.setPackage(it.pkg) }
      return Hands.show(i, app?.label ?: "that link") ?: settled("Opened $link${app?.let { " in ${it.label}" } ?: ""}.") }
    val hit = find(name); if (hit.isEmpty()) return Did(false, "There's no app called \"$name\" on this phone.", data("missing" to true))
    if (hit.size > 1 && key(hit[0].label) != key(name)) return Did(false, "Several apps fit \"$name\": ${hit.take(8).joinToString { it.label }}. Which one?", data("choices" to JSONArray(hit.take(8).map { it.label })))
    val a = hit[0]; val i = pm.getLaunchIntentForPackage(a.pkg) ?: return Did(false, "${a.label} can't be opened from outside.")
    return Hands.show(i, a.label) ?: settled("Opened ${a.label}.") }
  /** What is on the screen afterwards, when he can see it. */
  private suspend fun settled(t: String): Did { delay(1300); val f = Screen.front(); return Did(true, if (f != null) "$t Now on the screen: ${label(f)}." else t, data("screen_app" to f)) }

  suspend fun apps(o: JSONObject): Did { val q = o.optString("query"); val l = withContext(Dispatchers.IO) { if (q.isEmpty()) installed() else find(q) }.filter { it.pkg != c.packageName }
    if (l.isEmpty()) return Did(true, if (q.isEmpty()) "No apps found." else "No installed app fits \"$q\".")
    return Did(true, "${l.size} app${if (l.size == 1) "" else "s"}:\n" + l.take(250).joinToString("\n") { "${it.label} (${it.pkg})" }) }

  // ---- the phone itself
  suspend fun battery(o: JSONObject): Did { val bm = c.getSystemService(BatteryManager::class.java); val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    val st = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)); val plugged = (st?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0; val charging = bm.isCharging
    val left = if (charging) bm.computeChargeTimeRemaining() else -1L; val saver = c.getSystemService(PowerManager::class.java).isPowerSaveMode
    val t = "Battery at $pct%" + (if (charging) ", charging" + (if (left > 0) ", full in about ${left / 60_000} minutes" else "") else if (plugged) ", plugged in but not charging" else ", not charging") + ". Battery saver is ${if (saver) "on" else "off"}."
    return Did(true, t, data("level" to pct, "charging" to charging, "saver" to saver)) }

  suspend fun torch(o: JSONObject): Did { val cm = c.getSystemService(CameraManager::class.java); val want = o.optString("do") == "on"
    val id = cm.cameraIdList.firstOrNull { runCatching { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }.getOrDefault(false) } ?: return Did(false, "This phone has no torch I can reach.", data("missing" to true))
    val state = CompletableDeferred<Boolean>(); val cb = object : CameraManager.TorchCallback() {
      override fun onTorchModeChanged(cam: String, on: Boolean) { if (cam == id && on == want) state.complete(on) }
      override fun onTorchModeUnavailable(cam: String) { if (cam == id) state.complete(!want) } }
    cm.registerTorchCallback(cb, Handler(Looper.getMainLooper()))
    return try { cm.setTorchMode(id, want); if (withTimeoutOrNull(1500) { state.await() } == want) Did(true, "The torch is ${if (want) "on" else "off"}.") else Did(false, "I asked, but the torch didn't change. The camera may be busy.") }
      catch (e: CameraAccessException) { Did(false, "The torch is busy: another app is using the camera.") } finally { cm.unregisterTorchCallback(cb) } }

  private val streams = linkedMapOf("media" to AudioManager.STREAM_MUSIC, "ring" to AudioManager.STREAM_RING, "alarm" to AudioManager.STREAM_ALARM)
  suspend fun volume(o: JSONObject): Did { val am = c.getSystemService(AudioManager::class.java); fun pct(s: Int) = (am.getStreamVolume(s) * 100f / am.getStreamMaxVolume(s).coerceAtLeast(1)).roundToInt()
    val name = o.optString("stream").ifEmpty { "media" }; val s = streams[name] ?: AudioManager.STREAM_MUSIC
    if (o.optString("do").ifEmpty { "get" } == "get") return Did(true, streams.entries.joinToString(", ") { "${it.key} ${pct(it.value)}%" } + ".", JSONObject().apply { streams.forEach { (k, v) -> put(k, pct(v)) } })
    try { when (o.optString("do")) { "set" -> am.setStreamVolume(s, (o.optInt("level", 50).coerceIn(0, 100) / 100f * am.getStreamMaxVolume(s)).roundToInt(), AudioManager.FLAG_SHOW_UI)
        "up" -> am.adjustStreamVolume(s, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI); else -> am.adjustStreamVolume(s, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) } }
    catch (e: SecurityException) { return Did(false, "Android won't let me change the $name volume while Do Not Disturb is on.") }
    delay(250); return Did(true, "The $name volume is now ${pct(s)}%.", data(name to pct(s))) }

  // ---- the clock
  private val am get() = c.getSystemService(AlarmManager::class.java)
  private fun clockApp(action: String) = pm.resolveActivity(Intent(action), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName?.takeIf { it != "android" }
  private val days = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")
  private fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEEE d MMMM, HH:mm", Locale.ENGLISH))
  private fun next(): String = am.nextAlarmClock?.let { n -> day(n.triggerTime) + (n.showIntent?.creatorPackage?.let { " (from ${label(it)})" } ?: "") } ?: "none"

  suspend fun alarm(o: JSONObject): Did { when (o.optString("do")) {
      "next" -> return Did(true, "The phone's next alarm: ${next()}.")
      "show" -> return Hands.show(Intent(AlarmClock.ACTION_SHOW_ALARMS), "the Clock app") ?: Did(true, "The Clock app is open.") }
    val t = whenOf(o.optString("at")) ?: return Did(false, "I couldn't read \"${o.optString("at")}\" as a time. Use 07:30 or a local ISO time.")
    val rep = (o.optJSONArray("repeat")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList()).mapNotNull { d -> days.indexOf(d.take(3).lowercase()).takeIf { it >= 0 } }.distinct()
    val app = clockApp(AlarmClock.ACTION_SET_ALARM) ?: return Did(false, "There's no clock app on this phone that takes alarms.", data("missing" to true))
    val i = Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, t.hour).putExtra(AlarmClock.EXTRA_MINUTES, t.minute).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    o.optString("text").takeIf { it.isNotEmpty() }?.let { i.putExtra(AlarmClock.EXTRA_MESSAGE, it.take(60)) }
    if (rep.isNotEmpty()) i.putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, ArrayList(rep.map { listOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY)[it] }))
    val before = am.nextAlarmClock?.triggerTime; val hm = "%02d:%02d".format(t.hour, t.minute)
    Hands.show(i, "the Clock app")?.let { return it }
    // the phone's own list shows it only when it is the very next alarm
    var due: Long? = null
    withTimeoutOrNull(3500) { while (due == null) { val n = am.nextAlarmClock?.triggerTime; val z = n?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()) }
      if (n != null && z!!.hour == t.hour && z.minute == t.minute && (n != before || n - System.currentTimeMillis() < 86_400_000L)) due = n else delay(250) } }
    val what = "an alarm for $hm" + (if (rep.isNotEmpty()) " on ${rep.joinToString { days[it] }}" else "") + (o.optString("text").takeIf { it.isNotEmpty() }?.let { ", \"$it\"" } ?: "")
    val seen = due
    return if (seen != null) Did(true, "${label(app)} set $what. It is now the phone's next alarm: ${day(seen)}.", data("confirmed" to true, "app" to label(app)))
    else Did(true, "I handed $what to ${label(app)} and it took it, but I can't see it in the phone's list yet${if (before != null) "; an earlier alarm may come first (next: ${next()})" else ""}. Say it was handed over, not that you saw it set.", data("confirmed" to false, "app" to label(app))) }

  suspend fun timer(o: JSONObject): Did { val secs = (o.optDouble("minutes", 0.0) * 60).roundToInt(); if (secs !in 1..86_400) return Did(false, "A timer needs minutes, between a few seconds and a day.")
    val app = clockApp(AlarmClock.ACTION_SET_TIMER) ?: return Did(false, "There's no clock app on this phone that takes timers.", data("missing" to true))
    val i = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, secs).putExtra(AlarmClock.EXTRA_SKIP_UI, true); o.optString("text").takeIf { it.isNotEmpty() }?.let { i.putExtra(AlarmClock.EXTRA_MESSAGE, it.take(60)) }
    Hands.show(i, "the Clock app")?.let { return it }
    val len = listOfNotNull((secs / 60).takeIf { it > 0 }?.let { "$it min" }, (secs % 60).takeIf { it > 0 }?.let { "$it s" }).joinToString(" ")
    return Did(true, "I handed a timer for $len to ${label(app)}. Timers can't be seen from outside the clock, so I can't watch it run.", data("app" to label(app), "seconds" to secs)) }

  /** "07:30", "2027-01-14T09:00", "2027-01-14", "+0:30": the time on this phone. */
  fun whenOf(t: String): ZonedDateTime? { if (t.isBlank()) return null
    Regex("""^(\d{1,2})[:.h](\d{2})$""").find(t.trim())?.let { m -> val h = m.groupValues[1].toInt(); val mi = m.groupValues[2].toInt(); if (h > 23 || mi > 59) return null
      val now = ZonedDateTime.now(); val d = now.withHour(h).withMinute(mi).withSecond(0).withNano(0); return if (d.isAfter(now)) d else d.plusDays(1) }
    return moment(t.trim()) }

  // ---- the calendar, every calendar the phone syncs
  private val calOk get() = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR).all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
  private fun dayWords(ms: Long, allDay: Boolean) = Instant.ofEpochMilli(ms).atZone(if (allDay) ZoneOffset.UTC else ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(if (allDay) "EEE d MMM" else "EEE d MMM HH:mm", Locale.ENGLISH))
  suspend fun calendar(o: JSONObject): Did { if (!calOk) { Hands.ask(Need.CALENDAR); return Did(false, "I need their yes to see the calendar. I've asked on the phone; try again once they've allowed it.", data("needs" to "calendar")) }
    return withContext(Dispatchers.IO) { if (o.optString("do") == "add") add(o) else list(o) } }
  private fun list(o: JSONObject): Did { val from = (whenOf(o.optString("at")) ?: ZonedDateTime.now()).let { if (o.optString("at").length == 10) it.toLocalDate().atStartOfDay(ZoneId.systemDefault()) else it }
    val days = o.optInt("days", 1).coerceIn(1, 62); val a = from.toInstant().toEpochMilli(); val b = from.plusDays(days.toLong()).toInstant().toEpochMilli()
    val u = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, a); ContentUris.appendId(it, b) }.build(); val out = mutableListOf<String>()
    c.contentResolver.query(u, arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.CALENDAR_DISPLAY_NAME),
      "${CalendarContract.Instances.VISIBLE} = 1", null, "${CalendarContract.Instances.BEGIN} ASC")?.use { q -> while (q.moveToNext() && out.size < 80) { val all = q.getInt(3) == 1
        out += dayWords(q.getLong(1), all) + (if (all) " (all day)" else "–" + Instant.ofEpochMilli(q.getLong(2)).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))) + ": " + (q.getString(0) ?: "(no title)") + (q.getString(4)?.takeIf { it.isNotBlank() }?.let { ", at $it" } ?: "") + " [${q.getString(5)}]" } }
    val span = "from ${dayWords(a, false)} for $days day${if (days > 1) "s" else ""}"
    return Did(true, if (out.isEmpty()) "Nothing in the calendar $span." else "${out.size} in the calendar $span:\n" + out.joinToString("\n"), data("count" to out.size)) }
  private class Cal(val id: Long, val name: String, val primary: Boolean, val google: Boolean)
  private fun add(o: JSONObject): Did { val start = whenOf(o.optString("at")) ?: return Did(false, "I couldn't read \"${o.optString("at")}\" as a start time.")
    val allDay = Regex("""^\d{4}-\d{2}-\d{2}$""").matches(o.optString("at").trim()); val title = o.optString("text").take(200)
    val cals = mutableListOf<Cal>(); c.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.IS_PRIMARY, CalendarContract.Calendars.ACCOUNT_TYPE),
      "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR} AND ${CalendarContract.Calendars.VISIBLE} = 1 AND ${CalendarContract.Calendars.SYNC_EVENTS} = 1", null, null)?.use { q -> while (q.moveToNext()) cals += Cal(q.getLong(0), q.getString(1) ?: "Calendar", q.getInt(2) == 1, q.getString(3) == "com.google") }
    val want = o.optString("name"); val cal = cals.firstOrNull { want.isNotEmpty() && it.name.contains(want, true) } ?: cals.firstOrNull { it.primary } ?: cals.firstOrNull { it.google } ?: cals.firstOrNull() ?: return Did(false, "There's no calendar on this phone I can write to.", data("missing" to true))
    val end = whenOf(o.optString("end"))?.takeIf { it.isAfter(start) } ?: start.plusMinutes(if (allDay) 1440 else o.optDouble("minutes", 60.0).toLong().coerceIn(5, 7 * 1440))
    val utc = { z: ZonedDateTime -> z.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
    val v = ContentValues().apply { put(CalendarContract.Events.CALENDAR_ID, cal.id); put(CalendarContract.Events.TITLE, title); o.optString("place").takeIf { it.isNotEmpty() }?.let { put(CalendarContract.Events.EVENT_LOCATION, it) }
      if (allDay) { put(CalendarContract.Events.ALL_DAY, 1); put(CalendarContract.Events.DTSTART, utc(start)); put(CalendarContract.Events.DTEND, utc(start.plusDays(1))); put(CalendarContract.Events.EVENT_TIMEZONE, "UTC") }
      else { put(CalendarContract.Events.DTSTART, start.toInstant().toEpochMilli()); put(CalendarContract.Events.DTEND, end.toInstant().toEpochMilli()); put(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id) } }
    val id = c.contentResolver.insert(CalendarContract.Events.CONTENT_URI, v)?.let { ContentUris.parseId(it) } ?: return Did(false, "The calendar didn't take it.")
    // read back what really stands there
    val got = c.contentResolver.query(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), arrayOf(CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND), null, null, null)?.use { q -> if (q.moveToFirst()) Triple(q.getString(0), q.getLong(1), q.getLong(2)) else null }
      ?: return Did(false, "I wrote it, but can't find it in the calendar afterwards.")
    return Did(true, "In ${cal.name}: ${got.first}, ${dayWords(got.second, allDay)}" + (if (allDay) " (all day)" else "–" + Instant.ofEpochMilli(got.third).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))) + ".", data("event" to id, "calendar" to cal.name)) }

  // ---- what he can do here, and what is switched off
  val assistant get() = runCatching { c.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT) }.getOrDefault(false)
  private val torch get() = runCatching { val cm = c.getSystemService(CameraManager::class.java); cm.cameraIdList.any { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } }.getOrDefault(false)
  fun abilities(): List<Ability> = listOf(
    Ability("Open apps and links", true, "Any app on this phone, and any link"),
    Ability("Music", Tunes.access, if (Tunes.access) "I can read the player's reports and ask it to play, skip or shuffle; what works depends on the player" else "Switch on notification access so I can ask the player and see whether it listened", Need.MEDIA),
    Ability("Alarms and timers", clockApp(AlarmClock.ACTION_SET_ALARM) != null, clockApp(AlarmClock.ACTION_SET_ALARM)?.let { "In ${label(it)}" } ?: "There's no clock app here that takes alarms"),
    Ability("Calendar", calOk, if (calOk) "Every calendar this phone syncs" else "I can't see it yet", Need.CALENDAR),
    Ability(if (torch) "Torch, volume and battery" else "Volume and battery", true, if (torch) "Always" else "Always. This phone has no torch I can reach"),
    Ability("Using apps for you", Screen.on, if (!Screen.supported) "Not in this version of me" else if (Screen.on) "I tap only when you ask, and Stop ends it at once" else if (Screen.enabled()) "Switched on, waiting for Android" else "I can't touch other apps until you switch this on", if (Screen.supported) Need.SCREEN else null),
    Ability("Call me from anywhere", assistant, if (assistant) "I'm your assistant app: hold the home or power button, and I'm listening" else "Make me your assistant app, then hold the home or power button"))
  fun abilitiesDid(): Did { val l = abilities(); return Did(true, l.joinToString("\n") { "${it.title}: ${if (it.on) "on" else "off"}. ${it.state}." }, JSONObject().apply { l.forEach { put(it.title, it.on) } }) }
  fun granted(n: Need) = when (n) { Need.CALENDAR -> calOk; Need.MEDIA -> Tunes.access; Need.SCREEN -> Screen.on || Screen.enabled() }
  /** The right page for each switch. */
  fun fix(a: android.app.Activity, n: Need) { PermissionReturn.leaving(n); fun go(vararg i: Intent) { for (x in i) if (runCatching { a.startActivity(x) }.isSuccess) return }
    when (n) { Need.CALENDAR -> (a as? MainActivity)?.askCalendar()
      Need.MEDIA -> go(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(a, Ears::class.java).flattenToString()), Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
      Need.SCREEN -> go(Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").putExtra(Intent.EXTRA_COMPONENT_NAME, Screen.component.flattenToString()), Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }
  fun appInfo(a: android.app.Activity) { runCatching { a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}"))) } }
  fun pickAssistant(a: android.app.Activity) { for (x in listOf(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS), Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))) if (runCatching { a.startActivity(x) }.isSuccess) return }
}