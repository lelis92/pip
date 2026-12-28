package com.arbos.pip

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.json.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * What watching looks like. The idea: a watch is a small board of Pip's own square lights, one light for every look he
 * takes; a price draws itself as a line of lit squares above a dotted row for his limit, and the moment it crosses, that
 * light grows and the lights under the limit fill in. Waiting is one light breathing at the end of the line; a page that
 * failed is three hollow squares where the next lights should be; a finished watch keeps its line, dimmed and still.
 * The morning note is one composed page: the next thing today large in Pip's dotted type, the day as a strip of 24 hour
 * lights, and at most three quiet facts. Reduced motion draws the same pictures, finished, without movement.
 */
object WatchArt {
  /** The chat card for a watch message. Only his words and the compared values travel in it, as for the watch itself. */
  /** [said] is Pip's message: the card's title, so the chat and the notification both say it. */
  fun card(w: WatchRules.Watch, kind: String, said: String): JSONObject = JSONObject().put("kind", "watch").put("layout", "watch").put("title", said).put("actions", JSONArray())
    .put("watch", JSONObject().put("cond", w.cond).putOpt("target", w.target).put("unit", w.unit).put("seen", JSONArray(w.seen)).put("state", w.state).putOpt("value", w.value).putOpt("word", w.word)
      .put("checks", w.checks).put("every", w.every).put("until", w.until).put("moment", kind).put("lang", w.lang).put("search", w.query != null))
  fun morningCard(d: MorningRules.Day, now: ZonedDateTime, lang: String, said: String): JSONObject {
    val sk = lang == "sk"; val next = d.reminders.sortedBy { it.first }.firstOrNull { !it.first.isBefore(now.minusMinutes(5)) } ?: d.reminders.firstOrNull()
    return JSONObject().put("kind", "morning").put("layout", "morning").put("title", said).put("actions", JSONArray())
      .put("morning", JSONObject().put("day", now.format(DateTimeFormatter.ofPattern(if (sk) "EEEE d. MMMM" else "EEEE d MMMM", if (sk) Locale.forLanguageTag("sk") else Locale.ENGLISH)).replaceFirstChar { it.uppercase() })
        .put("now", now.hour).putOpt("time", next?.first?.format(DateTimeFormatter.ofPattern(if (sk) "H:mm" else "HH:mm"))).putOpt("what", next?.second)
        .put("hours", JSONArray(d.reminders.map { it.first.hour }.distinct())).put("more", (d.reminders.size - 1).coerceAtLeast(0))
        .put("watching", d.watches.size).put("calendar", d.calendar != null).put("mail", d.mail != null).put("lang", lang))
  }

  /** The look of the watch board, kept as data so the page, the chat and the Showcase draw the same thing. */
  data class Board(val cond: String, val target: Double?, val unit: String, val seen: List<Double>, val state: String, val value: String?, val word: String?, val checks: Int, val moment: String, val search: Boolean = false) {
    val money get() = cond in setOf("below", "above") || cond == "changes" && unit.isNotEmpty()
    companion object {
      fun of(o: JSONObject) = Board(o.optString("cond"), if (o.has("target")) o.getDouble("target") else null, o.optString("unit"), o.optJSONArray("seen")?.let { a -> List(a.length()) { a.getDouble(it) } } ?: emptyList(),
        o.optString("state", "on"), o.optString("value").ifEmpty { null }, o.optString("word").ifEmpty { null }, o.optInt("checks"), o.optString("moment"), o.optBoolean("search"))
      fun of(w: WatchRules.Watch) = Board(w.cond, w.target, w.unit, w.seen, w.state, w.value, w.word, w.checks, if (w.state == "met") "met" else w.state)
    }
  }

  // ---- version A, kept: the line of lights
  private const val COLS = 24; private const val ROWS = 7
  /** One light: a square with a small gap, like his face. */
  private fun DrawScope.light(x: Int, y: Int, u: Float, k: Float, ink: androidx.compose.ui.graphics.Color, a: Float = 1f, top: Float) {
    val q = u * k; drawRect(ink.copy(alpha = a * ink.alpha), Offset(x * u + (u - q) / 2, top + (ROWS - 1 - y) * u + (u - q) / 2), Size(q, q)) }
  @Composable fun Line(b: Board, s: Skin, m: Modifier = Modifier, small: Boolean = false) {
    val found = b.moment == "met" || b.moment == "changed"; val waiting = b.state == "on" && !found
    val grow = remember(b) { Animatable(if (Brain.calm || !found) 1f else 0f) }; LaunchedEffect(b) { if (grow.value < 1f) grow.animateTo(1f, tween(1100, 250, FastOutSlowInEasing)) }
    val breath = if (waiting && !Brain.calm) rememberInfiniteTransition(label = "watch").animateFloat(.35f, 1f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath").value else 1f
    val faded = if (b.state in setOf("ended", "stopped")) .55f else 1f
    Canvas(m.fillMaxWidth().height(if (small) 46.dp else 112.dp).semantics { contentDescription = describe(b) }) {
      val u = minOf(size.width / COLS, size.height / ROWS); val top = (size.height - u * ROWS) / 2; val ink = s.ink.copy(alpha = faded)
      // the board: every light there, unlit
      for (x in 0 until COLS) for (y in 0 until ROWS) light(x, y, u, .26f, ink, .22f, top)
      val n = if (b.money) b.seen.size.coerceAtMost(COLS) else b.checks.coerceIn(0, COLS); val shown = (n * grow.value).toInt().coerceAtLeast(if (grow.value >= 1f) n else 0)
      if (b.money && b.seen.isNotEmpty()) { val v = b.seen.takeLast(COLS); val all = v + listOfNotNull(b.target); val lo = all.min(); val hi = all.max(); val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        fun row(x: Double) = (((x - lo) / span) * (ROWS - 2) + .5).toInt().coerceIn(0, ROWS - 1)
        val t = b.target?.let(::row)
        if (t != null) for (x in 0 until COLS step 2) light(x, t, u, .46f, ink, .75f, top)
        var last = -1
        v.take(shown).forEachIndexed { i, x -> val r = row(x); if (last >= 0) for (y in minOf(last, r) + 1 until maxOf(last, r)) light(i, y, u, .62f, ink, 1f, top); last = r
          val end = i == v.lastIndex; light(i, r, u, if (end && found) 1f else .84f, ink, if (end && waiting) breath else 1f, top)
          // found: the lights between the line and the limit fill in, the one picture that says "this is it"
          if (end && found && t != null) for (y in minOf(r, t) + 1 until maxOf(r, t)) light(i, y, u, .84f, ink, 1f, top) }
        if (found && shown == n && n > 0) { val r = row(v.last()); val x = (n - 1) * u + u / 2; val y = top + (ROWS - 1 - r) * u + u / 2; val q = u * 1.9f * grow.value
          drawRect(ink, Offset(x - q / 2, y - q / 2), Size(q, q), style = Stroke(u * .18f)) }
        if (b.state == "stuck") for (k in 0 until 3) { val x = minOf(n + k, COLS - 1); drawRect(ink, Offset(x * u + u * .2f, top + (ROWS - 1 - row(v.last())) * u + u * .2f), Size(u * .6f, u * .6f), style = Stroke(u * .12f)) }
      } else { // words on a page: one light per look along the middle; the look that found it is the big one
        val mid = ROWS / 2
        for (i in 0 until shown) { val end = i == n - 1; light(i, mid, u, if (end && found) 1f else .5f, ink, if (end && found) 1f else if (end && waiting) breath else .8f, top) }
        if (n == 0 && waiting) light(0, mid, u, .84f, ink, breath, top)
        // the look that found the words gets the same frame a price does
        if (found && shown == n && n > 0) { val x = (n - 1) * u + u / 2; val y = top + (ROWS - 1 - mid) * u + u / 2; val q = u * 1.9f * grow.value
          drawRect(ink, Offset(x - q / 2, y - q / 2), Size(q, q), style = Stroke(u * .18f)) }
        if (b.state == "stuck") for (k in 0 until 3) { val x = minOf(n + k, COLS - 1); drawRect(ink, Offset(x * u + u * .2f, top + (ROWS - 1 - mid) * u + u * .2f), Size(u * .6f, u * .6f), style = Stroke(u * .12f)) }
      }
    }
  }
  private fun money(v: Double?, b: Board, sk: Boolean = false): String { v ?: return ""; val n = WatchRules.shown(v).let { if (sk) it.replace('.', ',') else it }
    return when { b.unit.isEmpty() -> n; !sk && b.unit in setOf("€", "£", "$") -> b.unit + n; else -> "$n ${b.unit}" } }
  private fun looked(n: Int) = if (n == 1) "Looked once. " else "Looked $n times. "
  fun describe(b: Board): String = when {
    b.money -> looked(b.seen.size) + (b.value?.toDoubleOrNull()?.let { "Now ${money(it, b)}. " } ?: "") + (b.target?.let { "Limit ${money(it, b)}." } ?: "")
    else -> looked(b.checks) + if (b.value == "yes") "It's there." else "Not yet." }
  /** The words beside the board: the value large, the limit small. One line each. */
  fun headline(b: Board, lang: String): Pair<String, String> { val sk = lang == "sk"
    val v = b.value?.toDoubleOrNull()?.let { money(it, b, sk) } ?: b.value?.let { if (b.money) it else if (b.cond == "changes") it else null }
    val big = when { v == null && b.cond in setOf("appears", "gone") -> if (b.state == "met") (if (sk) "„${b.word}“" else "“${b.word}”") else if (sk) "Ešte nie" else "Not yet"; b.cond in setOf("appears", "gone") -> if (b.state == "met") (if (sk) "„${b.word}“" else "“${b.word}”") else if (sk) "Ešte nie" else "Not yet"; else -> v ?: "…" }
    val small = when (b.state) {
      "met" -> if (sk) "Našiel som to" else "Found it"
      "ended" -> if (sk) "Skončené" else "Finished"
      "stopped" -> if (sk) "Zastavené" else "Stopped"
      "stuck" -> if (sk) "Stránka sa trikrát neotvorila" else "The page failed three times"
      else -> if (b.moment == "changed") (if (sk) "Zmenilo sa" else "Changed") else when (b.cond) { "below" -> (if (sk) "čakám pod " else "waiting for under ") + money(b.target, b, sk); "above" -> (if (sk) "čakám nad " else "waiting for over ") + money(b.target, b, sk)
        "appears" -> (if (sk) "čakám na " else "waiting for ") + "“${b.word}”"; "gone" -> (if (sk) "čakám, kým zmizne " else "waiting for “${b.word}” to go").let { if (sk) "$it„${b.word}“" else it }; else -> if (sk) "čakám na zmenu" else "waiting for a change" } }
    return big to small }
  private fun Skin.dots(size: Int) = TextStyle(color = ink, fontFamily = Doto, fontWeight = FontWeight(900), fontSize = size.sp, lineHeight = size.sp)
  /** Version A: the board is the picture; the value sits under it, large, with the limit beside it. */
  @Composable fun BoardA(b: Board, s: Skin, lang: String = "en") { val (big, small) = headline(b, lang)
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap.s)) { Line(b, s)
      // a value is shown in Pip's dotted type; words from the page stay in the plain type, whole
      if (b.money || b.cond == "changes" && b.value == null) Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.Bottom) {
        BasicText(big, Modifier.padding(end = Gap.m), s.dots(if (big.length <= 7) 60 else 40), maxLines = 1); BasicText(small, Modifier.padding(bottom = 10.dp), s.t(17, 700, lh = 1.2f)) }
      else Column(Modifier.semantics(mergeDescendants = true) { }) { BasicText(big, style = s.t(28, 800, lh = 1.15f)); BasicText(small, style = s.t(17, 700, lh = 1.2f)) } } }
  /** The one line under a watch on the Reminders page. */
  fun rowLine(b: Board, lang: String): String { val (big, small) = headline(b, lang); val sk = lang == "sk"
    return when (b.state) { "met" -> (if (sk) "Našiel som to: " else "Found it: ") + big; "stuck" -> if (sk) "Zastavené: stránka sa trikrát neotvorila" else "Stopped: the page failed three times"
      "ended" -> (if (sk) "Skončené" else "Finished") + (b.value?.let { if (b.money) (if (sk) ", naposledy " else ", last ") + big else "" } ?: ""); "stopped" -> if (sk) "Zastavené" else "Stopped"
      else -> if (b.moment == "changed") "$small: $big" else if (b.value != null && b.money) (if (sk) "$big teraz, $small" else "$big now, $small") else small.replaceFirstChar { it.uppercase() } } }

  // ---- version B, rejected: the value large, with a single row of lights for how far it still is
  @Composable fun BoardB(b: Board, s: Skin, lang: String = "en") { val (big, small) = headline(b, lang)
    val v = b.value?.toDoubleOrNull(); val start = b.seen.firstOrNull(); val t = b.target
    val near = if (v != null && start != null && t != null && start != t) ((start - v) / (start - t)).coerceIn(0.0, 1.0).toFloat() else if (b.moment == "met") 1f else 0f
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap.s)) {
      BasicText(big, style = s.dots(72), maxLines = 1)
      Canvas(Modifier.fillMaxWidth().height(22.dp)) { val n = 20; val u = size.width / n; for (i in 0 until n) { val lit = i < (near * n).toInt(); val q = u * (if (lit) .8f else .3f); drawRect(s.ink.copy(alpha = if (lit) 1f else .25f), Offset(i * u + (u - q) / 2, (size.height - q) / 2), Size(q, q)) } }
      BasicText(small, style = s.t(17, 700)) } }

  @Composable fun CardView(c: CardData, s: Skin) { val o = c.raw.optJSONObject("watch") ?: return; BoardA(Board.of(o), s, o.optString("lang", "en")) }

  // ---- the morning note: one page, one focus
  @Composable fun Morning(o: JSONObject, s: Skin) { val sk = o.optString("lang") == "sk"
    val time = o.optString("time").ifEmpty { null }; val what = o.optString("what").ifEmpty { null }
    val hours = o.optJSONArray("hours")?.let { a -> List(a.length()) { a.getInt(it) } }.orEmpty().toSet(); val now = o.optInt("now", 7)
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap.s)) {
      BasicText(o.optString("day"), style = s.t(17, 700))
      // the focus: the next thing today, or a free day
      when { time != null -> { BasicText(time, Modifier.padding(top = Gap.s), s.dots(84)); BasicText(what.orEmpty(), style = s.t(26, 800, lh = 1.15f)) }
        // a free day: the one word says it; his note above already says the rest
        else -> BasicText(if (sk) "Voľno" else "Free", Modifier.padding(top = Gap.s).semantics { contentDescription = if (sk) "Voľno, nič naplánované" else "Free, nothing planned" }, s.dots(84)) }
      // the day as 24 hour lights: what is planned is lit, this hour is the big one
      Canvas(Modifier.fillMaxWidth().padding(vertical = Gap.m).height(26.dp).semantics { contentDescription = if (sk) "Deň v svetlách" else "The day in lights" }) { val u = size.width / 24
        for (h in 0 until 24) { val lit = h in hours; val here = h == now; val q = u * (if (here) .9f else if (lit) .7f else .28f); drawRect(s.ink.copy(alpha = if (lit || here) 1f else .3f), Offset(h * u + (u - q) / 2, (size.height - q) / 2), Size(q, q), style = if (here && !lit) Stroke(u * .14f) else androidx.compose.ui.graphics.drawscope.Fill) } }
      val facts = listOfNotNull(o.optInt("more").takeIf { it > 0 }?.let { if (sk) "Ešte $it dnes" else "$it more today" },
        o.optInt("watching").takeIf { it > 0 }?.let { if (sk) "Sledujem $it" else if (it == 1) "Watching 1 thing" else "Watching $it things" })
      facts.take(3).forEach { f -> Row(verticalAlignment = Alignment.CenterVertically) { Canvas(Modifier.size(10.dp)) { drawRect(s.ink) }; Spacer(Modifier.width(Gap.s + Gap.xs)); BasicText(f, style = s.t(19, 700)) } } } }
}
