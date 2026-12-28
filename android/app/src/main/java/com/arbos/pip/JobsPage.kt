package com.arbos.pip

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.*

/**
 * Settings, Notifications, Reminders: the one calm place where everything Pip does for someone over time stands, and stops.
 * The morning note first, then reminders, then what he watches, each watch drawn as its board of lights. A tap opens one
 * sheet to change or stop it. With an agent, only the reminders (as before).
 */
@Composable internal fun RemindersPage(s: Skin) { val own = Jobs.on; val watches = Jobs.watches; var bell by remember { mutableStateOf<Bell?>(null) }; var watch by remember { mutableStateOf<String?>(null) }
  if (own) MorningSetting(s)
  if (Bells.all.isEmpty() && (!own || watches.isEmpty())) { if (own) Section(); EmptyBoard(s, own) }
  if (Bells.all.isNotEmpty()) { if (own) Section()
    // with an agent the page stays as it was: the agent owns its reminders, and Cancel is the one thing here
    if (!own) Bells.all.forEach { b -> Setting(b.text, s, b.whenWords() + if (b.ring && b.write) ". I'll ring and write" else if (b.ring) ". I'll ring" else ". I'll write", width = null, control = { Btn("Cancel", s) { Bells.drop(b.id) } }) }
    else Bells.all.forEach { b -> Setting(b.text, s, b.whenWords() + if (b.ring && b.write) ". I'll ring and write" else if (b.ring) ". I'll ring" else "", icon = Glyphs.ALARM, open = { bell = b }) } }
  if (own && watches.isNotEmpty()) { Section(); watches.sortedBy { if (it.on) 0 else 1 }.forEach { w -> WatchRow(w, s) { watch = w.id } } }
  bell?.let { b -> ReminderSheet(b) { bell = null } }
  watch?.let { id -> Jobs.watches.firstOrNull { it.id == id }?.let { WatchSheet(it) { watch = null } } ?: run { watch = null } } }

@Composable private fun MorningSetting(s: Skin) { val m = Jobs.morning
  // the time is said once, by the stepper under it
  Toggle("Morning note", m.on, s, if (m.on) "About your day." else "None for now.") { Jobs.morningIs(m.copy(on = it)) }
  if (m.on) Setting("At", s, width = null, control = { Stepper(m.at.toString(), s, "Earlier", "Later", said = "Morning note at ${m.at}", arrows = true, down = { Jobs.morningIs(m.copy(at = m.at.minusMinutes(15))) }) { Jobs.morningIs(m.copy(at = m.at.plusMinutes(15))) } }) }

/** Nothing yet: the board waits, unlit except one light, so the page shows what will be here. */
@Composable private fun EmptyBoard(s: Skin, own: Boolean) { Column(verticalArrangement = Arrangement.spacedBy(Gap.s)) {
  if (own) WatchArt.Line(WatchArt.Board("appears", null, "", emptyList(), "on", null, null, 0, "on"), s, small = true)
  BasicText(if (own) "Nothing planned or watched. Ask me, and I'll keep it here." else "Nothing planned. Tell me what to remind you of, and when.", style = s.line()) } }

/** One watch: his words, the board of lights, and how it stands. The whole row opens it. */
@Composable private fun WatchRow(w: WatchRules.Watch, s: Skin, open: () -> Unit) { val b = WatchArt.Board.of(w)
  // opens like a reminder does, with the same arrow; the board under the words opens it too
  Column(Modifier.fillMaxWidth()) {
    Setting(w.what.replaceFirstChar { it.uppercase() }, s, WatchArt.rowLine(b, w.lang), icon = Glyphs.EYE, open = open)
    // the board sits under the words, in their column, as the row's picture
    WatchArt.Line(b, s, Modifier.padding(start = 40.dp + Gap.s + Gap.xs, end = 13.dp + Gap.s + Gap.xs, bottom = Gap.s).clickable(onClickLabel = "Open ${w.what}") { open() }, small = true) } }

@Composable private fun WatchSheet(w: WatchRules.Watch, close: () -> Unit) = Sheet(w.what.replaceFirstChar { it.uppercase() }, close) { s -> val b = WatchArt.Board.of(w)
  WatchArt.BoardA(b, s)
  if (w.on) { val every = listOf(6, 12, 24); val labels = listOf("6 hours", "12 hours", "Daily")
    // a search looks once a day and nothing else: a choice of one would be no choice
    if (w.query != null) Setting("How often I look", s, "Once a day, because it's a search.")
    else Setting("How often I look", s, wide = true, control = { Options(labels, s, { every[it] == w.every }) { Jobs.change(w.id, every[it], null) } })
    val days = Duration.ofMillis(w.until - w.born).toDays().toInt()
    // steppers hug the right edge, like every control beside its title
    Setting("Until", s, width = null, control = { Stepper(Instant.ofEpochMilli(w.until).atZone(ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH)), s, "Sooner", "Later", said = "Until ${Instant.ofEpochMilli(w.until)}", arrows = true,
      down = { Jobs.change(w.id, null, (days - 7).coerceAtLeast(1)) }) { Jobs.change(w.id, null, (days + 7).coerceAtMost(WatchRules.MAX_DAYS)) } })
    Destructive("Stop watching", "Stop watching ${w.what}?", "Stop", s, listOf("I won't look at it again.", "Nothing else changes.")) { Jobs.stop(w.id); close() } }
  WayOut(CLOSE, "Close", s) { close() } }

/** One reminder: when, how often, and stop. Done keeps the change. */
@Composable private fun ReminderSheet(b0: Bell, close: () -> Unit) = Sheet(b0.text, close) { s -> val z = ZoneId.systemDefault()
  var at by remember { mutableStateOf(Instant.ofEpochMilli(b0.at).atZone(z)) }; var rep by remember { mutableStateOf(if (b0.repeat.startsWith("days:") && b0.repeat.length == 7) "weekly" else b0.repeat) }
  val codes = listOf("none", "daily", "weekdays", "weekly", "monthly"); val labels = listOf("Once", "Every day", "Weekdays", "Weekly", "Monthly")
  Setting("At", s, width = null, control = { Stepper(at.toLocalTime().toString(), s, "Earlier", "Later", said = "At ${at.toLocalTime()}", arrows = true, down = { at = at.minusMinutes(15) }) { at = at.plusMinutes(15) } })
  Setting("Again", s, if (rep.startsWith("days:")) Repeats.words(rep, at, "en").substringBefore(",") else null, wide = true, control = { Options(labels, s, { codes[it] == rep }) { rep = codes[it] } })
  Btn("Done", s, Modifier.fillMaxWidth(), fill = true) {
    val code = if (rep.startsWith("days:")) rep else Repeats.code(rep, emptyList(), at) ?: "none"; val clock = at.toLocalTime().withSecond(0).withNano(0)
    val first = if (Repeats.repeats(code)) Repeats.first(code, clock, at.dayOfMonth, maxOf(at.toInstant(), Instant.now()), z) ?: at.toInstant() else at.toInstant()
    if (first.isAfter(Instant.now())) Bells.set(b0.copy(at = first.toEpochMilli(), repeat = code, clock = if (Repeats.repeats(code)) clock.toString() else "", dom = if (code == "monthly") at.dayOfMonth else 0)); close() }
  Destructive(if (Repeats.repeats(b0.repeat)) "Stop it" else "Cancel it", "Stop \"${b0.text.take(40)}\"?", "Stop", s, listOf("It won't come again.")) { Bells.drop(b0.id); close() }
  WayOut(CLOSE, "Close", s) { close() } }
