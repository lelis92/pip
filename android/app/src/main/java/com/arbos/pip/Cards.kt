@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
package com.arbos.pip

import android.view.HapticFeedbackConstants as Hap
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

class Act(val label: String, val style: String)
class Line(val label: String, val detail: String, val note: String, val on: Boolean)
/** A tailored card, as the agent sent it. The add-on has already checked it. */
class CardData(val raw: JSONObject) {
  private fun s(k: String) = raw.optString(k)
  val kind = s("kind"); val layout = s("layout"); val motion = s("motion"); val title = s("title"); val subtitle = s("subtitle"); val body = s("body"); val total = s("total")
  val start = s("start"); val end = s("end"); val startNote = s("start_note"); val endNote = s("end_note"); val number = s("number"); val unit = s("unit"); val date = s("date"); val until = s("until")
  val rows = list("rows").map { (it as JSONArray).run { getString(0) to getString(1) } }
  val items = list("items").map { (it as JSONObject).run { Line(getString("label"), optString("detail"), optString("note"), optBoolean("on")) } }
  val steps = list("steps").map { it.toString() }; val at = raw.optInt("at"); val trend = list("trend").map { (it as Number).toFloat() }
  val low = raw.optDouble("low", 0.0); val high = raw.optDouble("high", 10.0); val step = raw.optDouble("step", 1.0); val value = raw.optDouble("value", 0.0)
  val acts = list("actions").map { (it as JSONArray).run { Act(getString(0), getString(1)) } }.filterNot { CardRules.onlySeen(it.label) }
  val waits get() = acts.isNotEmpty() || layout == "choose"
  /** The title is the whole message, said by him; the board under it lives in the chat only. */
  val spoken get() = layout == "watch" || layout == "morning"
  private val bits = runCatching { android.util.Base64.decode(s("art"), 0) }.getOrNull()?.takeIf { it.size == 72 }
  /** Whether the card has a picture for his lights at all (a watch or the morning note has none: his face stays). */
  val drawn get() = bits != null
  fun lit(x: Int, y: Int): Boolean { if (bits == null || x !in 0..23 || y !in 0..23) return false; val n = y * 24 + x; return (bits[n shr 3].toInt() shr (7 - (n and 7))) and 1 == 1 }
  private fun list(k: String): List<Any> = raw.optJSONArray(k)?.let { a -> List(a.length()) { a.get(it) } } ?: emptyList()
  companion object { private val examples by lazy { runCatching { JSONArray(Store.app.assets.open("gallery.json").bufferedReader().readText()).let { a -> List(a.length()) { CardData(a.getJSONObject(it)) } } }.getOrDefault(emptyList()) }; fun gallery() = examples }
}

/** A card's filled block: round in the old look, stepped in the new one. */
private val cardEdge: Shape get() = if (NewLook.on) Calm.STEP else RoundedCornerShape(9.dp)
private fun Skin.big(size: Int) = TextStyle(color = ink, fontFamily = Doto, fontWeight = FontWeight(900), fontSize = size.sp, lineHeight = (size * 1.0f).sp)
@Composable private fun clockS(): State<Float> = produceState(0f) { val t0 = withFrameNanos { it }; while (true) { withFrameNanos { value = (it - t0) / 1e9f }; if (Brain.calm) delay(120) } }
private fun num(v: Double) = if (v == floor(v)) "%,d".format(v.toLong()) else "%.1f".format(v)
/** The largest size at which the text still fits the line. */
private fun fit(t: String, max: Int, per: Int) = (per / max(1, t.length)).coerceIn(20, max)

@Composable private fun Rows(rows: List<Pair<String, String>>, s: Skin) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { rows.forEach { (a, z) ->
  val line = with(LocalDensity.current) { (18 * 1.3f).sp.toDp() }
  Row(Modifier.fillMaxWidth().semantics(true) {}, verticalAlignment = Alignment.Top) { BasicText(a, Modifier.widthIn(max = 180.dp), s.t(18, lh = 1.3f))
    Canvas(Modifier.weight(1f).padding(horizontal = 8.dp).height(line)) { if (size.width > 36.dp.toPx()) { var x = 0f; val u = 3.dp.toPx(); while (x < size.width) { drawRect(s.ink, Offset(x, size.height * .78f), Size(u * .6f, u * .6f)); x += u * 2.4f } } }
    BasicText(z, Modifier.widthIn(max = 210.dp), s.t(18, 700, lh = 1.3f).copy(textAlign = TextAlign.End)) } } }
@Composable private fun Rule(s: Skin, dashed: Boolean = false) = Canvas(Modifier.fillMaxWidth().height(2.dp)) { if (!dashed) drawRect(s.ink) else { var x = 0f; val u = 8.dp.toPx(); while (x < size.width) { drawRect(s.ink, Offset(x, 0f), Size(u, size.height)); x += u * 1.8f } } }

/** A ticket's outline: rounded, with a bite taken out of both sides. */
private class TicketShape(val bite: Float) : Shape { override fun createOutline(size: Size, d: LayoutDirection, density: Density): Outline { val r = with(density) { 9.dp.toPx() }; val c = with(density) { 10.dp.toPx() }
  val body = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(r))) }; val y = bite; val holes = Path().apply { addOval(Rect(Offset(0f, y), c)); addOval(Rect(Offset(size.width, y), c)) }
  return Outline.Generic(Path.combine(PathOperation.Difference, body, holes)) } }
/** A till receipt: straight sides, torn along the bottom. */
private object Torn : Shape { override fun createOutline(size: Size, d: LayoutDirection, density: Density): Outline { val n = max(6, (size.width / with(density) { 14.dp.toPx() }).toInt()); val u = size.width / n; val h = u * .6f
  return Outline.Generic(Path().apply { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height - h); for (i in n - 1 downTo 0) { lineTo((i + .5f) * u, size.height); lineTo(i * u, size.height - h) }; close() }) } }

@Composable private fun Ticket(c: CardData, s: Skin) { val t by clockS(); val inv = s.inverse(); val foot = c.rows.isNotEmpty() || c.total.isNotEmpty(); var tear by remember { mutableFloatStateOf(-999f) }
  Column(Modifier.fillMaxWidth().clip(if (foot) TicketShape(tear) else cardEdge).background(s.card).padding(20.dp, 16.dp)) {
    val size = min(fit(c.start, 40, 260), fit(c.end, 40, 260))
    BasicText(c.start, style = inv.t(size, 800, lh = 1.05f)); if (c.startNote.isNotEmpty()) BasicText(c.startNote, style = inv.t(15, 700))
    Canvas(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(12.dp)) { val u = 9.dp.toPx(); val n = (this.size.width / u).toInt(); val head = (t * 7f) % (n + 6)
      for (i in 0..n) { val near = (1 - abs(i - head) / 3f).coerceIn(0f, 1f); val r = u * (.26f + .6f * near); drawRect(inv.ink, Offset(i * u - r / 2 + u / 2, (this.size.height - r) / 2), Size(r, r)) } }
    BasicText(c.end, style = inv.t(size, 800, lh = 1.05f)); if (c.endNote.isNotEmpty()) BasicText(c.endNote, style = inv.t(15, 700))
    if (foot) { Spacer(Modifier.height(14.dp)); Box(Modifier.onPlaced { tear = it.positionInParent().y }) { Rule(inv, true) }; Spacer(Modifier.height(12.dp)); if (c.rows.isNotEmpty()) Rows(c.rows, inv); if (c.total.isNotEmpty()) BasicText(c.total, Modifier.padding(top = 4.dp), inv.big(fit(c.total, 36, 420))) } } }

@Composable private fun Receipt(c: CardData, s: Skin) { val inv = s.inverse(); val k = remember(c.raw.toString()) { Animatable(if (Brain.calm) 1f else 0f) }; LaunchedEffect(c.raw.toString()) { k.animateTo(1f, tween(900, 250, LinearEasing)) }
  Column(Modifier.fillMaxWidth().drawWithContent { clipRect(bottom = size.height * k.value) { this@drawWithContent.drawContent() } }.clip(Torn).background(s.card).padding(20.dp, 18.dp, 20.dp, 28.dp)) { Rows(c.rows, inv); if (c.total.isNotEmpty()) { Spacer(Modifier.height(12.dp)); Rule(inv, true); BasicText(c.total, Modifier.padding(top = 12.dp), inv.big(fit(c.total, 40, 440))) } } }

@Composable private fun Letter(c: CardData, s: Skin, seen: () -> Unit) { val inv = s.inverse(); val view = LocalCardView.current
  Column(Modifier.fillMaxWidth().clip(cardEdge).background(s.card).padding(20.dp, 16.dp)) { BasicText(rich(c.body), style = inv.t(18, 500, lh = 1.45f))
    Box(Modifier.fillMaxWidth().height(2.dp).onGloballyPositioned { val r = it.boundsInWindow(); if (view == null || (r.bottom <= view.bottom + 2f && r.top >= view.top - 2f)) seen() }) } }

fun moment(t: String): ZonedDateTime? { Regex("""^\+(\d+):(\d+)$""").find(t)?.let { return ZonedDateTime.now().plusHours(it.groupValues[1].toLong()).plusMinutes(it.groupValues[2].toLong()) }
  return runCatching { OffsetDateTime.parse(t).atZoneSameInstant(ZoneId.systemDefault()) }.recoverCatching { LocalDateTime.parse(t).atZone(ZoneId.systemDefault()) }.recoverCatching { LocalDate.parse(t).atStartOfDay(ZoneId.systemDefault()) }.getOrNull() }
@Composable private fun Day(c: CardData, s: Skin) { val d = remember(c) { moment(c.date) }; val inv = s.inverse(); if (d == null) { if (c.date.isNotEmpty()) BasicText(c.date, style = s.t(28, 800)); return }
  Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(14.dp)) { Column(Modifier.clip(cardEdge).background(s.card).padding(18.dp, 10.dp), horizontalAlignment = Alignment.CenterHorizontally) { BasicText(d.format(DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)), style = inv.t(16, 800)); BasicText(d.dayOfMonth.toString(), style = inv.big(76)) }
    Column(Modifier.fillMaxHeight(), Arrangement.Center) { BasicText(d.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)), style = s.t(26, 800, lh = 1.1f)); if (d.hour + d.minute > 0) BasicText(d.format(DateTimeFormatter.ofPattern("HH:mm")), style = s.big(38))
      val n = Duration.between(LocalDate.now().atStartOfDay(ZoneId.systemDefault()), d).toDays(); BasicText(when { n < 0 -> "Already past"; n == 0L -> "Today"; n == 1L -> "Tomorrow"; else -> "In $n days" }, style = s.t(16)) } } }

@Composable private fun Track(c: CardData, s: Skin) { val t by clockS(); Column { c.steps.forEachIndexed { i, x -> val done = i < c.at; val here = i == c.at
  Row(Modifier.height(IntrinsicSize.Min).semantics(true) { stateDescription = if (done) "Done" else if (here) "Now" else "Later" }) { Canvas(Modifier.width(34.dp).fillMaxHeight()) { val u = 20.dp.toPx(); val y = 6.dp.toPx(); val x0 = 1.dp.toPx(); val r = CornerRadius(u * .2f)
      if (done) drawRoundRect(s.ink, Offset(x0, y), Size(u, u), r) else drawRoundRect(s.ink, Offset(x0 + 1.dp.toPx(), y + 1.dp.toPx()), Size(u - 2.dp.toPx(), u - 2.dp.toPx()), r, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
      if (here) { val k = u * (.42f + .16f * sin(t * 4f)); drawRoundRect(s.ink, Offset(x0 + (u - k) / 2, y + (u - k) / 2), Size(k, k), CornerRadius(k * .2f)) }
      if (i < c.steps.lastIndex) { var q = y + u + 4.dp.toPx(); val w = 4.dp.toPx(); var n = 0; while (q < size.height + 2.dp.toPx()) { val moving = here && !Brain.calm && ((t * 5).toInt() - n).mod(5) == 0; if (done || moving || n % 2 == 0) drawRect(s.ink, Offset(x0 + (u - w) / 2, q), Size(w, w)); q += w * 1.7f; n++ } } }
    BasicText(x, Modifier.padding(top = 2.dp, bottom = 24.dp), s.t(if (here) 22 else 19, if (here) 800 else 500)) } } } }

@Composable private fun Number(c: CardData, s: Skin) { val key = c.raw.toString(); val k = remember(key) { Animatable(if (Brain.calm) 1f else 0f) }; LaunchedEffect(key) { k.animateTo(1f, tween(1100, 300, Ease)) }
  // counts up to the figure when it is a plain one
  val goal = c.number.replace(",", "").toDoubleOrNull(); val shown = if (goal == null || k.value >= 1f) c.number else { val dec = c.number.substringAfter('.', "").length; "%,.${dec}f".format(Locale.ENGLISH, goal * k.value) }
  // the unit is never split: when it does not fit beside the figure it takes its own line
  FlowRow(Modifier.fillMaxWidth().semantics(true) { contentDescription = "${c.number} ${c.unit}" }, Arrangement.spacedBy(10.dp), Arrangement.spacedBy(0.dp), itemVerticalAlignment = Alignment.Bottom) { BasicText(shown, style = s.big(fit(c.number, 96, 540)), maxLines = 1, softWrap = false); if (c.unit.isNotEmpty()) BasicText(c.unit, Modifier.padding(bottom = 6.dp), s.t(20, 700, lh = 1.2f)) }
  if (c.trend.size > 1) { val lo = c.trend.min(); val hi = c.trend.max()
    Canvas(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp).height(84.dp)) { val n = c.trend.size; val u = min(size.width / n / 2.2f, 12.dp.toPx()).coerceAtLeast(3f); val col = size.width / n; val rows = (size.height / u).toInt()
      c.trend.forEachIndexed { i, v -> val last = i == n - 1; val h = (1 + (rows - 1) * (v - lo) / (hi - lo).coerceAtLeast(.0001f) * (k.value * 1.6f - i / n.toFloat() * .6f).coerceIn(0f, 1f)).roundToInt(); val across = max(1, (col * .78f / u).toInt()); val q = if (last) .84f else .5f
        for (y in 0 until h) for (x in 0 until across) drawRect(s.ink, Offset(i * col + x * u + u * (.84f - q) / 2, size.height - (y + 1) * u + u * (.84f - q) / 2), Size(u * q, u * q)) } }
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.SpaceBetween) { BasicText("Earlier", style = s.t(14)); BasicText("Now", style = s.t(14, 800)) } } }

@Composable private fun Dial(c: CardData, s: Skin, v: Double, set: (Double) -> Unit) { val b = buzz(); val now by rememberUpdatedState(v)
  fun snap(x: Double): Double { return (c.low + ((x - c.low) / c.step).roundToLong() * c.step).coerceIn(c.low, c.high) }
  fun go(x: Double) { val n = snap(x); if (n != now) { b(Hap.CLOCK_TICK); Sound.play(R.raw.sig_key, .8f, (.7f + ((n - c.low) / (c.high - c.low)).toFloat() * .9f)); set(n) } }
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Btn("Less", s) { go(now - c.step) }; Row(Modifier.weight(1f), Arrangement.Center, Alignment.Bottom) { BasicText(num(v), style = s.big(fit(num(v), 76, 300)), maxLines = 1) }; Btn("More", s) { go(now + c.step) } }
  BasicText(c.unit, Modifier.fillMaxWidth(), s.t(18, 700).copy(textAlign = TextAlign.Center))
  Canvas(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(56.dp).semantics { contentDescription = c.title; progressBarRangeInfo = ProgressBarRangeInfo(v.toFloat(), c.low.toFloat()..c.high.toFloat()); setProgress { go(it.toDouble()); true } }
    .pointerInput(c) { awaitEachGesture { val d = awaitFirstDown(); d.consume(); go(c.low + d.position.x / size.width * (c.high - c.low)); while (true) { val e = awaitPointerEvent().changes[0]; if (!e.pressed) break; e.consume(); go(c.low + e.position.x / size.width * (c.high - c.low)) } } }) {
    val n = 30; val col = size.width / n; val f = ((v - c.low) / (c.high - c.low)).toFloat(); for (i in 0 until n) { val on = (i + .5f) / n <= f || i == 0; val h = size.height * (.22f + .78f * i / n); val u = col * .62f; val k = max(1, (h / (u * 1.25f)).toInt()); for (y in 0 until k) { val q = if (on) u else u * .34f; drawRect(s.ink, Offset(i * col + (col - q) / 2, size.height - (y + 1) * u * 1.25f + (u - q) / 2), Size(q, q)) } } } }

@Composable private fun Timer(c: CardData, s: Skin, since: Long, m0: Long = since) { val end = remember(c.raw.toString(), m0) { CardRules.time(c, m0)?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()) } ?: moment(c.until) }; if (end == null) { BasicText(c.until, style = s.t(28, 800)); return }; val t1 = end.toInstant().toEpochMilli(); val t0 = min(since, t1 - 60_000)
  val left by produceState(max(0, t1 - System.currentTimeMillis()), c.raw.toString(), t1) { while (true) { value = max(0, t1 - System.currentTimeMillis()); delay(250) } }; val q = left / 1000
  val face = if (q >= 86400 * 2) "${q / 86400} days" else if (q >= 3600) "%d:%02d:%02d".format(q / 3600, q / 60 % 60, q % 60) else "%02d:%02d".format(q / 60, q % 60)
  BasicText(if (q == 0L) "Now" else face, style = s.big(fit(face, 84, 540)), maxLines = 1); BasicText(end.format(DateTimeFormatter.ofPattern("EEEE d MMMM, HH:mm", Locale.ENGLISH)), style = s.t(17, 700))
  Canvas(Modifier.fillMaxWidth().padding(vertical = 12.dp).height(44.dp)) { val u = 11.dp.toPx(); val nx = (size.width / u).toInt(); val ny = (size.height / u).toInt(); val all = nx * ny; val on = (all * (left.toFloat() / (t1 - t0).toFloat()).coerceIn(0f, 1f)); for (i in 0 until all) { val r = u * if (i < on.toInt()) .8f else if (i == on.toInt()) .25f + .55f * ((left % 1000) / 1000f) else .2f; val x = (i / ny) * u + (u - r) / 2; val y = (i % ny) * u + (u - r) / 2; drawRect(s.ink, Offset(x, y), Size(r, r)) } } }

@Composable private fun Sheet(c: CardData, s: Skin) { if (c.rows.isEmpty()) return; val inv = s.inverse(); val fold = 26.dp
  Column(Modifier.fillMaxWidth().clip(CutCornerShape(topEnd = fold)).background(s.card).padding(20.dp, 20.dp)) { Rows(c.rows, inv) } }
@Composable private fun Face(c: CardData, s: Skin) { if (c.rows.isEmpty()) return; val inv = s.inverse()
  Column(Modifier.fillMaxWidth().clip(cardEdge).background(s.card).padding(20.dp, 18.dp)) { Rows(c.rows, inv) } }

private val TICK = setOf("todo", "shopping", "packing", "chores", "routine", "pet", "plant", "groceries", "workout")
private val TIMEFIRST = Regex("""^(\d{1,2}[:.]\d{2})\s+(.+)$""")
/** "Hold to buy it": the wording says it is a hold and what it does. An odd label keeps the plain form. */
fun holdWords(label: String): String { val first = label.trim().substringBefore(' ').lowercase().trimEnd(',', '.', '!'); return if (first in setOf("yes", "ok", "okay", "sure", "i", "i'm", "i've", "that's", "please", "go")) "Hold: $label" else "Hold to " + label.trim().replaceFirstChar { it.lowercase() } }

@Composable private fun Items(m: Msg, c: CardData, s: Skin, ticks: androidx.compose.runtime.snapshots.SnapshotStateList<Boolean>, open: Boolean) { val b = buzz()
  val mode = when { c.items.isNotEmpty() && c.items.all { TIMEFIRST.matches(it.label) } -> 1; c.kind in TICK -> 0; c.kind in setOf("plan", "recipe") || open -> 2; else -> 3 }
  Column { c.items.forEachIndexed { i, x -> val on = ticks.getOrElse(i) { false }
    if (mode == 0) Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox) { b(Hap.CONTEXT_CLICK); ticks[i] = it; Brain.tick(m, ticks.toList()) }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) { val k by animateFloatAsState(if (on) 1f else 0f, tween(260))
      Canvas(Modifier.size(26.dp)) { drawRoundRect(s.ink, Offset(1.dp.toPx(), 1.dp.toPx()), Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()), CornerRadius(5.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx())); val r = size.width * k; drawRoundRect(s.ink, Offset((size.width - r) / 2, (size.height - r) / 2), Size(r, r), CornerRadius(5.dp.toPx())) }
      BasicText(x.label, Modifier.weight(1f).padding(horizontal = 14.dp), s.t(19, 700).copy(textDecoration = if (on) TextDecoration.LineThrough else null)); if (x.note.isNotEmpty()) BasicText(x.note, style = s.t(16)) }
    else Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 4.dp).semantics(true) {}, verticalAlignment = Alignment.CenterVertically) {
      val t = TIMEFIRST.matchEntire(x.label)
      when (mode) { 1 -> BasicText(t!!.groupValues[1], Modifier.width(96.dp), s.big(30)); 2 -> BasicText("${i + 1}", Modifier.width(44.dp), s.big(30)); else -> Box(Modifier.padding(end = 18.dp, start = 4.dp).size(9.dp).background(s.ink)) }
      BasicText(if (mode == 1) t!!.groupValues[2] else x.label, Modifier.weight(1f), s.t(19, 700)); if (x.note.isNotEmpty()) BasicText(x.note, style = s.t(16)) } } } }

/** One tailored card. Every layout is a different object; the picture itself lives in Pip's lights. */
@Composable fun Tailored(m: Msg, c: CardData, s: Skin) { val b = buzz(); val ticks = remember(m.id) { mutableStateListOf<Boolean>().apply { addAll(m.ticks ?: c.items.map { it.on }) } }; var v by remember(m.id) { mutableDoubleStateOf(c.value) }; val open = c.waits && m.done == null
  var readEnd by remember(m.id) { mutableStateOf(c.layout != "letter") }; val view = LocalCardView.current; val sc = rememberCoroutineScope()
  LaunchedEffect(m.id, open) { if (open && Brain.demo == null) Lapse.at(m)?.let { t -> delay((t - System.currentTimeMillis()).coerceAtLeast(0)); Brain.lapse(m.id) } }
  fun answer(a: Act) { if (a.style != "no") b(Hap.CONFIRM); Brain.act(m, a.label, a.style, if (c.layout == "dial") v else null, if (c.layout == "list") c.items.filterIndexed { i, _ -> ticks.getOrElse(i) { false } }.map { it.label } else null) }
  key(m.id, c.raw.toString()) { Column(Modifier.fillMaxWidth()) {
    if (Brain.demo == null && m.done == null && Brain.log.any { it.id == m.id }) PinCard(m, s)
    BasicText(c.title, Modifier.semantics { heading(); liveRegion = if (open) LiveRegionMode.Assertive else LiveRegionMode.Polite }, s.t(if (c.title.length < 22) 36 else if (c.title.length < 48) 30 else 24, 700, lh = 1.08f)); if (c.subtitle.isNotEmpty()) BasicText(c.subtitle, Modifier.padding(top = 4.dp), s.t(17, 700)); Spacer(Modifier.height(if (c.layout in setOf("choose", "letter", "note")) 10.dp else 16.dp))
    if (c.body.isNotEmpty() && c.layout != "letter") { BasicText(rich(c.body), style = s.t(22, 700, lh = 1.22f)); Spacer(Modifier.height(14.dp)) }
    when (c.layout) { "ticket" -> Ticket(c, s); "receipt" -> Receipt(c, s); "letter" -> Letter(c, s) { readEnd = true }; "date" -> Day(c, s); "track" -> Track(c, s); "number" -> Number(c, s); "dial" -> Dial(c, s, v) { v = it }; "timer" -> Timer(c, s, m.at); "file" -> Sheet(c, s); "person" -> Face(c, s); "exact" -> ExactCard(c, s); "watch" -> WatchArt.CardView(c, s); "morning" -> c.raw.optJSONObject("morning")?.let { WatchArt.Morning(it, s) }
      "list" -> Items(m, c, s, ticks, open)
      "choose" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { c.items.forEach { x -> Row(Modifier.fillMaxWidth().clip(Calm.corner(9.dp)).border(2.dp, s.line, Calm.corner(9.dp)).clickable(open, role = Role.Button) { answer(Act(x.label, "main")) }.heightIn(min = 60.dp).padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { BasicText(x.label, style = s.t(20, 800, lh = 1.15f)); if (x.detail.isNotEmpty()) BasicText(x.detail, style = s.t(15)) }; if (x.note.isNotEmpty()) BasicText(x.note, Modifier.padding(start = 10.dp), s.big(24)) } } } }
    if (c.rows.isNotEmpty() && c.layout !in listOf("ticket", "receipt", "file", "person", "exact")) { Spacer(Modifier.height(14.dp)); Rows(c.rows, s) }
    if (Brain.demo == null) ReminderTruth(m, c, s)
    if (m.done == "Passed") BasicText("This one has passed. Nobody answered it, and nothing happened.", Modifier.padding(top = 14.dp), s.t(18, 700))
    else if (m.done != null && m.done != "Seen") BasicText("You answered: ${m.done}", Modifier.padding(top = 14.dp), s.t(17, 700))
    if (open) { Spacer(Modifier.height(18.dp)); Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { c.acts.forEach { a -> if (a.style == "hold") {
        if (!readEnd) Btn("Read to the end first", s, Modifier.fillMaxWidth().semantics { stateDescription = "Locked until the whole letter has been read. Double tap to go to the end." }) { view?.let { vw -> sc.launch { vw.scroll.animateScrollTo(vw.scroll.maxValue) } } }
        else HoldBtn(holdWords(a.label), s, Modifier.fillMaxWidth(), fill = true) { answer(a) } } else Btn(a.label, s, Modifier.fillMaxWidth(), fill = a.style == "main") { answer(a) } }
      BasicText(if (Brain.demo != null) "Back to cards" else "Ask me later", Modifier.clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); Brain.later(m) }.heightIn(min = 48.dp).wrapContentHeight().padding(end = 24.dp), s.t(17, 700)) } }
    if (open && Brain.demo == null) BasicText("The question stays here. Nothing happens now.", Modifier.padding(bottom = 8.dp), s.t(15))
    if (!open) { Spacer(Modifier.height(18.dp)); Btn("Got it", s, Modifier.fillMaxWidth(), fill = true) { if (Brain.demo != null) Brain.later(m) else Brain.closeCard(m) } } } } }

/** Pinning is about where a card lives, never an answer to its question. */
@Composable private fun PinCard(m: Msg, s: Skin) {
  var showing by remember(m.id) { mutableStateOf(false) }; var locked by remember(m.id) { mutableStateOf(Keep.onLock(m)) }
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { Row(Modifier.heightIn(min = 48.dp).widthIn(min = 72.dp).clip(Calm.corner(24.dp)).then(if (s.px) Modifier.border(Calm.BORDER, s.line, Calm.EDGE) else Modifier.border(1.5.dp, s.ink.copy(alpha = .7f), RoundedCornerShape(24.dp))).clickable(role = Role.Button, onClickLabel = "Pin this card") { showing = true }.padding(horizontal = 16.dp), Arrangement.Center, Alignment.CenterVertically) {
    Canvas(Modifier.padding(end = 8.dp).size(12.dp)) { val u = size.width / 3; drawRect(s.ink, Offset(u, 0f), Size(u, u * 2)); drawRect(s.ink, Offset(0f, u * 2), Size(u * 3, u * .8f)); drawRect(s.ink, Offset(u, u * 2.6f), Size(u, u * .4f)) }
    BasicText("Pin", style = s.t(16, 700)) } }
  if (showing) androidx.compose.ui.window.Dialog({ showing = false }) {
    val paper = Colours.skin(Colours.Place.SHEET)
    Column(Modifier.fillMaxWidth().background(paper.paper, Calm.corner(10.dp)).then(if (paper.px) Modifier.border(Calm.BORDER, paper.line, Calm.EDGE) else Modifier.border(1.dp, paper.ink, RoundedCornerShape(10.dp))).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
      BasicText("Pin this card", Modifier.semantics { heading() }, if (paper.px) paper.dots(30) else paper.t(30, 800))
      if (Keep.canHome) { Btn("Home screen", paper, Modifier.fillMaxWidth()) { Tips.used("keep"); Keep.home(m) }; BasicText("A small card beside your apps. It stays there until you take it away.", style = paper.t(17)) }
      Btn(if (locked) "Remove from lock screen" else "Lock screen", paper, Modifier.fillMaxWidth()) { Tips.used("keep"); if (locked) Keep.unlock(m.id) else Keep.lock(m); locked = !locked }
      BasicText("A quiet card on your lock screen. Anyone who picks up your phone can read it.", style = paper.t(17))
      WayOut(CLOSE, "Close", paper) { showing = false }
    }
  }
}

@Composable fun Picture(c: CardData, ink: Color, m: Modifier) = Canvas(m) { val u = size.width / 24; for (y in 0..23) for (x in 0..23) if (c.lit(x, y)) drawRect(ink, Offset(x * u, y * u), Size(u * .9f, u * .9f)) }
@Composable fun Gallery(s: Skin, back: () -> Unit) { val b = buzz(); val all = remember { CardData.gallery() }; Column(Modifier.fillMaxSize()) {
  BasicText("${all.size} cards", Modifier.semantics { heading() }, s.t(32, 700, lh = 1.1f)); BasicText(if (Minds.isOwn) "Examples. These aren't real tasks." else "Examples. Your agent fills them in, and can draw new ones.", Modifier.padding(top = 4.dp, bottom = 10.dp), s.t(16))
  LazyVerticalGrid(GridCells.Fixed(3), Modifier.weight(1f), Brain.shelf, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { items(all.size) { i -> val c = all[i]; Column(Modifier.clip(Calm.corner(9.dp)).border(2.dp, s.line, Calm.corner(9.dp)).clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); Brain.tryOut(c) }.padding(4.dp, 14.dp, 4.dp, 10.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Picture(c, s.ink, Modifier.size(54.dp)); BasicText(c.kind.replace('-', ' ').replaceFirstChar { it.uppercase() }, Modifier.padding(top = 8.dp), s.t(14, 700, lh = 1.15f).copy(textAlign = TextAlign.Center), maxLines = 2) } } }
  Spacer(Modifier.height(10.dp)); Btn("Done", s, Modifier.fillMaxWidth(), fill = true, onClick = back) } }