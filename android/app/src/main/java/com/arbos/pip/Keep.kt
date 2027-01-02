package com.arbos.pip

import android.app.*
import android.appwidget.*
import android.content.*
import android.graphics.*
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

/** What a card says at a glance, whatever its kind: one big thing, one line under it, and a few rows. */
class Glance(c: CardData, ticks: List<Boolean>?) {
  private val d = moment(c.date); val until = if (c.layout == "timer") moment(c.until)?.toInstant()?.toEpochMilli() else null
  private fun day(): String { val x = d ?: return ""; val n = Duration.between(LocalDate.now().atStartOfDay(ZoneId.systemDefault()), x).toDays(); return when { n < 0 -> "Past"; n == 0L -> "Today"; n == 1L -> "Tomorrow"; else -> "In $n days" } }
  val big = when (c.layout) { "ticket" -> listOf(c.start, c.end).filter { it.isNotEmpty() }.joinToString(" to "); "date" -> d?.let { it.dayOfMonth.toString() + " " + it.format(DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)) } ?: c.date; "number" -> c.number + if (c.unit.length < 4) " " + c.unit else ""; "dial" -> if (c.value == floor(c.value)) c.value.toLong().toString() else c.value.toString(); "receipt" -> c.total; "track" -> c.steps.getOrNull(c.at) ?: c.steps.lastOrNull() ?: ""; "timer" -> if (until == null) c.until else ""; else -> "" }
  val line = when (c.layout) { "ticket" -> listOf(c.startNote, c.endNote.takeIf { it.isNotEmpty() }?.let { "arrives $it" }).filterNotNull().filter { it.isNotEmpty() }.joinToString(" · "); "date" -> listOfNotNull(d?.format(DateTimeFormatter.ofPattern(if (d.hour + d.minute > 0) "EEEE, HH:mm" else "EEEE", Locale.ENGLISH)), day()).joinToString(". "); "number" -> if (c.unit.length < 4) c.subtitle else c.unit; "dial" -> c.unit
    "track" -> if (c.at < c.steps.size) "Step ${c.at + 1} of ${c.steps.size}" + (c.steps.getOrNull(c.at + 1)?.let { ". Next: $it" } ?: "") else "All done"; "timer" -> until?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEEE, HH:mm", Locale.ENGLISH)) } ?: ""; else -> c.subtitle.ifEmpty { plain(c.body).replace('\n', ' ') } }
  /** Rows to read, or to tick off when i is not null. */
  val rows: List<Pair<String, Int?>> = when (c.layout) { "list" -> c.items.mapIndexed { i, x -> x.label to i }.sortedBy { ticks?.getOrNull(it.second) ?: c.items[it.second].on }; "choose" -> emptyList(); else -> c.rows.map { (a, z) -> "$a  $z" to null } }
}

/** Any card, kept in view outside the app: as a widget on the home screen, or as a quiet notice on the lock screen. */
object Keep {
  private val awm get() = AppWidgetManager.getInstance(Store.app); private val me get() = ComponentName(Store.app, CardWidget::class.java)
  val canHome get() = runCatching { awm.isRequestPinAppWidgetSupported }.getOrDefault(false)
  fun alive(m: Msg): Boolean { val c = m.card ?: return false; val t = moment(if (c.layout == "timer") c.until else if (c.layout == "date") c.date else ""); return m.done == null && (t == null || t.isAfter(ZonedDateTime.now().minusHours(12))) }
  /** The next reminder, as a card of its own. */
  private fun bell(): Msg? { val b = Bells.all.firstOrNull { it.at - System.currentTimeMillis() < 12 * 3_600_000L } ?: return null; val art = CardData.gallery().firstOrNull { it.kind == if (b.ring) "alarm" else "reminder" }?.raw?.optString("art")
    return Msg("bell", false, "", card = CardData(org.json.JSONObject().put("kind", "reminder").put("layout", "timer").put("title", b.text).put("art", art).put("until", Instant.ofEpochMilli(b.at).toString()))) }
  /** Without a card of its own, a widget shows the newest one that still matters. */
  fun card(id: Int): Msg? = Store.prefs.getString("w_$id", null)?.let { k -> Brain.log.firstOrNull { it.id == k && alive(it) } } ?: Tunes.card() ?: bell() ?: Brain.log.lastOrNull { alive(it) }
  fun home(m: Msg) { awm.requestPinAppWidget(me, Bundle().apply { putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, view(Store.app, m, 0, 400)) }, PendingIntent.getBroadcast(Store.app, m.id.hashCode(), Intent(Store.app, CardWidget::class.java).setAction("placed").putExtra("card", m.id), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)) }
  fun refresh() { awm.getAppWidgetIds(me).forEach { put(it) }; locked().forEach { id -> val m = Brain.log.firstOrNull { it.id == id }; if (m == null || !alive(m)) unlock(id) else show(m) } }
  fun put(id: Int) = awm.updateAppWidget(id, view(Store.app, card(id), id, awm.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 200).let { if (it <= 0) 200 else it }))
  private fun click(c: Context, m: Msg, what: String, v: String, l: String, n: Int) = PendingIntent.getBroadcast(c, m.id.hashCode() * 31 + n, Intent(c, CardWidget::class.java).setAction(what).putExtra("card", m.id).putExtra("v", v).putExtra("l", l), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  fun art(c: CardData, ink: Int, u: Int = 6): Bitmap { val b = Bitmap.createBitmap(24 * u, 24 * u, Bitmap.Config.ARGB_8888); val g = Canvas(b); val p = Paint().apply { color = ink }; for (y in 0..23) for (x in 0..23) if (c.lit(x, y)) g.drawRect(x * u.toFloat(), y * u.toFloat(), x * u + u * .9f, y * u + u * .9f, p); return b }
  private fun big(t: String, ink: Int): Bitmap { val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Store.app.resources.getFont(R.font.doto); fontVariationSettings = "'wght' 900"; textSize = 120f; color = ink }; val w = p.measureText(t).coerceAtLeast(1f); val b = Bitmap.createBitmap(ceil(w).toInt() + 4, 128, Bitmap.Config.ARGB_8888); Canvas(b).drawText(t, 0f, 104f, p); return b }
  /** The drawing part of a card in one strip: the steps of a journey, or the bars of a trend. */
  private fun strip(c: CardData, ink: Int): Bitmap? { val b = Bitmap.createBitmap(600, 66, Bitmap.Config.ARGB_8888); val g = Canvas(b); val p = Paint().apply { color = ink }
    if (c.layout == "track" && c.steps.isNotEmpty()) { val n = c.steps.size; val w = 600f / n; for (i in 0 until n) { val k = if (i <= c.at) 1f else .3f; var x = i * w; while (x < (i + 1) * w - 14) { val r = 13f * k; g.drawRect(x + (13 - r) / 2, 26 + (13 - r) / 2, x + (13 + r) / 2, 26 + (13 + r) / 2, p); x += 16f } }; return b }
    if (c.trend.size > 1) { val lo = c.trend.min(); val hi = c.trend.max(); val w = 600f / c.trend.size; c.trend.forEachIndexed { i, v -> val h = 1 + (6 * (v - lo) / (hi - lo).coerceAtLeast(.0001f)).roundToInt(); for (y in 0 until h) g.drawRect(i * w, 66f - (y + 1) * 9.4f, i * w + w * .72f, 66f - y * 9.4f - 1.6f, p) }; return b }; return null }

  fun view(c: Context, m: Msg?, id: Int, high: Int, notice: Boolean = false): RemoteViews { val v = RemoteViews(c.packageName, R.layout.card); val k = m?.card; val ask = k?.waits == true; val skin = Colours.skin(if (ask && Colours.black) Colours.Place.QUESTION else if (ask) Colours.Place.ASKING else Colours.Place.NORMAL, app = false); val hue = skin.ink.toArgb(); val ground = skin.paper.toArgb(); val ink = skin.ink.toArgb()
    v.setInt(R.id.ground, "setBackgroundColor", ground); v.setTextColor(R.id.title, ink); v.setTextColor(R.id.sub, ink); v.setTextColor(R.id.time, ink); v.removeAllViews(R.id.rows); v.removeAllViews(R.id.acts); v.removeAllViews(R.id.picks)
    if (m == null || k == null) { v.setTextViewText(R.id.title, "Nothing to keep an eye on"); v.setTextViewText(R.id.sub, "The next card I make shows up here."); for (x in intArrayOf(R.id.art, R.id.big, R.id.time, R.id.strip)) v.setViewVisibility(x, View.GONE); v.setOnClickPendingIntent(R.id.ground, openApp(c)); return v }
    val g = Glance(k, m.ticks); var room = high - 24 - 48
    fun shown(x: Int, on: Boolean) { v.setViewVisibility(x, if (on) View.VISIBLE else View.GONE) }
    v.setImageViewBitmap(R.id.art, art(k, ink)); shown(R.id.art, true); v.setTextViewText(R.id.title, k.title); v.setOnClickPendingIntent(R.id.ground, openApp(c, m.id)); v.setContentDescription(R.id.ground, "Card from Pip: ${k.title}")
    val t = g.until; val live = t != null && t > System.currentTimeMillis() && t - System.currentTimeMillis() < 100 * 3_600_000L; shown(R.id.time, live); if (live) { v.setChronometer(R.id.time, SystemClock.elapsedRealtime() + t!! - System.currentTimeMillis(), null, true); v.setChronometerCountDown(R.id.time, true); room -= 44 }
    val words = if (t != null && !live) (if (t <= System.currentTimeMillis()) "Now" else "${(t - System.currentTimeMillis()) / 86_400_000L} days") else g.big; val b = words.isNotEmpty() && room > 40; shown(R.id.big, b); if (b) { v.setImageViewBitmap(R.id.big, big(words.take(22), ink)); room -= 46 }
    val st = if (room > 60) strip(k, ink) else null; shown(R.id.strip, st != null); if (st != null) { v.setImageViewBitmap(R.id.strip, st); room -= 26 }
    shown(R.id.sub, g.line.isNotEmpty() && room > 18); if (g.line.isNotEmpty()) { v.setTextViewText(R.id.sub, g.line); v.setInt(R.id.sub, "setMaxLines", if (g.rows.isEmpty() && room > 110) 5 else 2); room -= if (g.rows.isEmpty()) 40 else 20 }
    // a tap may do what is safe; whatever needs a held press opens the card instead
    val acts = if (notice) emptyList() else if (k.layout == "choose") k.items.take(3).map { Act(it.label, "main") } else k.acts.take(2); val foot = if (acts.isEmpty()) 0 else if (k.layout == "choose") 38 * acts.size else 42; val fit = max(0, (room - foot) / 30)
    g.rows.take(min(fit, 6)).forEach { (l, i) -> v.addView(R.id.rows, RemoteViews(c.packageName, R.layout.card_row).apply { val on = i != null && (m.ticks?.getOrNull(i) ?: k.items[i].on); setTextViewText(R.id.row, (if (i == null) "" else if (on) "\u25A0  " else "\u25A1  ") + l); setTextColor(R.id.row, ink); if (i != null && !notice) setOnClickPendingIntent(R.id.row, click(c, m, "tick", "$i", "", 40 + i)) }) }
    if (room >= foot - 10) acts.forEachIndexed { i, a -> v.addView(if (k.layout == "choose") R.id.picks else R.id.acts, RemoteViews(c.packageName, if (k.layout == "choose") R.layout.card_choice else R.layout.card_act).apply { setTextViewText(R.id.act, a.label); setTextColor(R.id.act, if (a.style == "main") ground else ink); setInt(R.id.act, "setBackgroundResource", if (a.style == "main") (if (ask) R.drawable.act_light else R.drawable.act_dark) else (if (ask) R.drawable.act_line_light else R.drawable.act_line_dark))
      if (a.style == "main") setColorStateList(R.id.act, "setBackgroundTintList", android.content.res.ColorStateList.valueOf(hue)); if (a.style != "main") setColorStateList(R.id.act, "setBackgroundTintList", android.content.res.ColorStateList.valueOf(hue))
      setOnClickPendingIntent(R.id.act, if (a.style == "hold" || k.layout in listOf("dial", "list")) openApp(c, m.id) else click(c, m, "act", a.style, a.label, 60 + i)) }) }
    return v }

  // ---- the lock screen
  private val nm get() = Store.app.getSystemService(NotificationManager::class.java)
  private fun locked() = Store.prefs.getStringSet("lock", emptySet())!!
  fun onLock(m: Msg) = m.id in locked()
  fun lock(m: Msg) { Store.prefs.edit().putStringSet("lock", (locked().toList().takeLast(2) + m.id).toSet()).apply(); show(m) }
  fun unlock(id: String) { Store.prefs.edit().putStringSet("lock", locked() - id).apply(); nm.cancel("keep", id.hashCode()) }
  private fun show(m: Msg) { val c = Store.app; val k = m.card ?: return; val g = Glance(k, m.ticks); val left = g.rows.filter { it.second != null }.count { m.ticks?.getOrNull(it.second!!) != true }
    val b = Notification.Builder(c, "pip-keep").setSmallIcon(R.drawable.ic_note).setLargeIcon(Icon.createWithBitmap(art(k, Colours.ink(k.waits)).let { a -> Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888).also { x -> Canvas(x).apply { drawColor(Colours.ground(k.waits)); drawBitmap(a, 24f, 24f, null) } } })).setColor(Colours.ink()).setContentTitle(k.title)
      .setContentText(listOf(if (k.layout == "list") "$left left" else g.big, g.line).filter { it.isNotEmpty() }.joinToString(". ")).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PUBLIC).setCategory(Notification.CATEGORY_STATUS).setContentIntent(openApp(c, m.id)).setShowWhen(false)
      .addAction(Notification.Action.Builder(null, "Take it down", click(c, m, "down", "", "", 90)).build())
    if (g.rows.isNotEmpty()) b.setStyle(Notification.BigTextStyle().bigText(listOf(g.line).filter { it.isNotEmpty() }.plus(g.rows.take(8).map { (l, i) -> (if (i == null) "" else if (m.ticks?.getOrNull(i) ?: k.items[i].on) "\u25A0 " else "\u25A1 ") + l }).joinToString("\n")))
    g.until?.let { b.setWhen(it).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true) }
    if (android.os.Build.VERSION.SDK_INT >= 36) { b.setExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) }); if (g.big.isNotEmpty() && g.big.length < 8) b.setShortCriticalText(g.big) }
    runCatching { nm.notify("keep", m.id.hashCode(), b.build()) } }
}
class CardWidget : AppWidgetProvider() {
  override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = ids.forEach { Keep.put(it) }
  override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) = Keep.put(id)
  override fun onDeleted(c: Context, ids: IntArray) = Store.prefs.edit().apply { ids.forEach { remove("w_$it") } }.apply()
  override fun onReceive(c: Context, i: Intent) { val m = i.getStringExtra("card")?.let { k -> Brain.log.firstOrNull { it.id == k } }
    when (i.action) { "placed" -> { val id = i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0); if (m != null && id != 0) { Store.prefs.edit().putString("w_$id", m.id).commit(); Keep.put(id) } }
      "down" -> i.getStringExtra("card")?.let(Keep::unlock)
      "tick" -> if (m != null) { val n = i.getStringExtra("v")!!.toInt(); val l = (m.ticks ?: m.card!!.items.map { it.on }).toMutableList(); l[n] = !l[n]; Brain.tick(m, l); Keep.refresh() }
      "act" -> if (m != null && Keep.alive(m)) { Brain.act(m, i.getStringExtra("l")!!, i.getStringExtra("v")!!, null, null); val p = goAsync(); Brain.scope.launchDrain { p.finish() } }
      else -> super.onReceive(c, i) } }
}