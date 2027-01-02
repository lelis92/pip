package com.arbos.pip

import android.app.*
import android.content.*
import android.os.*
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import org.json.*
import java.time.*
import java.time.format.DateTimeFormatter

/** One thing he promised to remind you of. It lives on the phone, so it comes even when the computer is off. */
data class Bell(val id: String, val at: Long, val text: String, val ring: Boolean, val write: Boolean, val repeat: String, val clock: String = "", val dom: Int = 0) {
  fun json() = JSONObject().put("id", id).put("at", at).put("text", text).put("ring", ring).put("write", write).put("repeat", repeat).apply { if (clock.isNotEmpty()) put("clock", clock); if (dom > 0) put("dom", dom) }
  /** The wall-clock time it keeps (Repeats): the one it was set with, or for older reminders the time it shows now. */
  private fun local(z: ZoneId) = runCatching { LocalTime.parse(clock) }.getOrNull() ?: Instant.ofEpochMilli(at).atZone(z).toLocalTime()
  private fun day(z: ZoneId) = if (dom > 0) dom else Instant.ofEpochMilli(at).atZone(z).dayOfMonth
  fun next(now: Long): Bell? { if (!Repeats.repeats(repeat)) return null; val z = ZoneId.systemDefault()
    val t = Repeats.next(repeat, local(z), day(z), Instant.ofEpochMilli(maxOf(at, now)), z) ?: return null; return copy(at = t.toEpochMilli()) }
  /** After the clock or the time zone changed: the same local time where the phone is now. */
  fun realigned(now: Long): Bell { if (!Repeats.repeats(repeat)) return this; val z = ZoneId.systemDefault(); return copy(at = Repeats.realign(repeat, local(z), day(z), Instant.ofEpochMilli(at), Instant.ofEpochMilli(now), z).toEpochMilli()) }
  fun whenWords(lang: String = "en"): String { val d = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()); if (Repeats.repeats(repeat)) return Repeats.words(repeat, d, lang, day(ZoneId.systemDefault()))
    val n = Duration.between(LocalDate.now().atStartOfDay(ZoneId.systemDefault()), d).toDays(); val h = d.format(DateTimeFormatter.ofPattern("HH:mm"))
    return (when { n == 0L -> "Today"; n == 1L -> "Tomorrow"; else -> d.format(DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.ENGLISH)) }) + ", $h" }
  companion object { fun of(o: JSONObject) = Bell(o.getString("id"), o.getLong("at"), o.getString("text"), o.optBoolean("ring"), o.optBoolean("write", true), o.optString("repeat", "none"), o.optString("clock"), o.optInt("dom")) }
}
object Bells {
  var all by mutableStateOf<List<Bell>>(emptyList()); private set
  private val am get() = Store.app.getSystemService(AlarmManager::class.java)
  fun load() { all = runCatching { val a = JSONArray(Store.prefs.getString("bells", "[]")); List(a.length()) { Bell.of(a.getJSONObject(it)) } }.getOrDefault(emptyList()) }
  private fun keep(l: List<Bell>) { all = l.sortedBy { it.at }; Store.prefs.edit().putString("bells", JSONArray(all.map { it.json() }).toString()).commit() }
  private fun go(id: String, what: String = "due") = PendingIntent.getBroadcast(Store.app, (what + id).hashCode(), Intent(Store.app, Ring::class.java).setAction(what).putExtra("id", id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  private fun arm(b: Bell) { if (b.ring) am.setAlarmClock(AlarmManager.AlarmClockInfo(b.at, PendingIntent.getActivity(Store.app, 0, Intent(Store.app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)), go(b.id)) else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, b.at, go(b.id)) }
  fun set(b: Bell) { keep(all.filter { it.id != b.id } + b); arm(b); tell() }
  fun drop(id: String) { am.cancel(go(id)); keep(all.filter { it.id != id }); hush(id); tell() }
  fun wipe() { all.forEach { am.cancel(go(it.id)) }; keep(emptyList()) }
  /** After a restart, an update or a changed clock. Anything that came due meanwhile is told right away, quietly. */
  fun plan() { load(); val now = System.currentTimeMillis(); val moved = all.map { it.realigned(now) }; if (moved != all) keep(moved); all.forEach(::arm) }          // one that is already due goes off at once
  /** The agent hears what really stands on the phone, not what it hopes. */
  /** After Just Pip, the agent hears again what stands on the phone. */
  fun sync() = tell()
  private fun tell() { Widget.refresh(); if (Store.device != null) Link.send(JSONObject().put("k", "alarms").put("items", JSONArray(all.map { it.json() }))) }
  fun due(id: String) { val b = all.firstOrNull { it.id == id } ?: return; val now = System.currentTimeMillis(); val late = now - b.at > 15 * 60_000; if (b.at > now + 5000) return arm(b)
    val n = b.next(now); keep(all.filter { it.id != id } + listOfNotNull(n)); n?.let(::arm); val words = if (late) "This one is late, your phone was off at ${b.whenWords().substringAfter(", ")}. ${b.text}" else b.text
    if (b.ring && !late) { ring(b); if (b.write) Brain.jot(words) } else if (b.write) {
      val raw = JSONObject().put("kind", "reminder").put("layout", "timer").put("title", words).put("until", Instant.ofEpochMilli(b.at).toString()).put("localBell", b.json()).put("actions", JSONArray())
      CardData.gallery().firstOrNull { it.kind == "reminder" }?.raw?.optString("art")?.let { raw.put("art", it) }
      Brain.take("bell-" + Seal.id(), JSONObject().put("k", "card").put("text", words).put("at", now).put("card", raw))
    }; tell() }
  private val nm get() = Store.app.getSystemService(NotificationManager::class.java)
  fun ring(b: Bell) { val c = Store.app; val full = PendingIntent.getActivity(c, b.id.hashCode(), Intent(c, Awake::class.java).putExtra("bell", b.json().toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun act(w: String) = PendingIntent.getBroadcast(c, (w + b.id).hashCode(), Intent(c, Ring::class.java).setAction(w).putExtra("bell", b.json().toString()).putExtra("id", b.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val n = Notification.Builder(c, "pip-alarm").setSmallIcon(R.drawable.ic_note).setColor(Colours.ink()).setContentTitle(b.text).setContentText("Pip").setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(true).setFullScreenIntent(full, true).setContentIntent(full).setTimeoutAfter(10 * 60_000)
      .addAction(Notification.Action.Builder(null, "Done", act("done")).build()).addAction(Notification.Action.Builder(null, "10 more minutes", act("later")).build()).build().apply { flags = flags or Notification.FLAG_INSISTENT }
    nm.notify("ring", b.id.hashCode(), n) }
  fun hush(id: String) = nm.cancel("ring", id.hashCode())
  fun later(b: Bell) { hush(b.id); set(b.copy(id = b.id.substringBefore('~') + "~" + Seal.id().take(4), at = System.currentTimeMillis() + 10 * 60_000, repeat = "none", write = !b.ring)) }
}
class Ring : BroadcastReceiver() {
  override fun onReceive(c: Context, i: Intent) { val id = i.getStringExtra("id") ?: return; val b = i.getStringExtra("bell")?.let { Bell.of(JSONObject(it)) }
    when (i.action) { "due" -> Bells.due(id); "done" -> { Bells.hush(id); Awake.close() }; "later" -> { b?.let(Bells::later); Awake.close() } }
    i.getStringExtra("message")?.let { message -> Brain.log.firstOrNull { it.id == message }?.let(Brain::closeCard) }
    val p = goAsync(); Brain.scope.launchDrain { p.finish() } }
}
/** The screen that lights up when he rings, also over the lock. */
class Awake : ComponentActivity() {
  override fun onCreate(s: Bundle?) { super.onCreate(s); me = this; setShowWhenLocked(true); setTurnScreenOn(true); enableEdgeToEdge(); androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).run { isAppearanceLightStatusBars = !Colours.black; isAppearanceLightNavigationBars = !Colours.black }; val b = Bell.of(JSONObject(intent.getStringExtra("bell")!!)); Motion.start(this, "awake"); if (Brain.ask == null) Brain.feel(Mood.GLAD, 10 * 60_000L, "It's time")
    setContent { val s1 = Colours.skin(app = false); val clock = remember { mutableFloatStateOf(1f) }; val inp = remember { LightInput() }; LaunchedEffect(Unit) { var l = withFrameNanos { it }; while (true) withFrameNanos { clock.floatValue += ((it - l) / 1e9f).coerceAtMost(.05f); l = it } }
      Column(Modifier.fillMaxSize().background(s1.paper).safeDrawingPadding().padding(22.dp)) { BasicText(java.time.LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")), style = s1.t(22, 800)); LightCanvas(Modifier.fillMaxWidth().aspectRatio(COLS / ROWS.toFloat()), { clock.floatValue }, inp, { s1.ink })
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.Center) { BasicText(b.text, Modifier.semantics { heading() }, s1.t(if (b.text.length < 40) 44 else 32, 800, lh = 1.1f)) }
        Btn("Done", s1, Modifier.fillMaxWidth(), fill = true) { Bells.hush(b.id); finish() }; Spacer(Modifier.height(10.dp)); Btn("10 more minutes", s1, Modifier.fillMaxWidth()) { Bells.later(b); finish() } } } }
  override fun onDestroy() { super.onDestroy(); Motion.stop("awake"); if (me === this) me = null; if (Brain.mood == Mood.GLAD) { Brain.mood = Mood.IDLE; Brain.rest() } }
  companion object { private var me: Awake? = null; fun close() { me?.finish() } }
}