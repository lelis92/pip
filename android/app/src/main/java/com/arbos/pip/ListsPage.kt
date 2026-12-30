package com.arbos.pip

import android.view.HapticFeedbackConstants as Hap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Settings, Our things, Lists: the one calm place to see what Pip keeps for them, tick it, correct it and delete it.
 * Everything here also works by asking. A list opens as one sheet of things to tick; a tracker as its month in his
 * lights and its latest entries. Ticking needs no thinking and no internet. One change can be taken back.
 */
@Composable internal fun ListsPage(s: Skin) { val b = Lists.book; val c = LocalContext.current; var list by remember { mutableStateOf<String?>(null) }; var tracker by remember { mutableStateOf<String?>(null) }
  // empty: his one faint line, cropped to itself (the whole 36 by 27 lights held a lone dot and a gap)
  if (b.empty) { Column(verticalArrangement = Arrangement.spacedBy(Gap.s)) { LightsPicture(ListArt.lines(ListRules.Shelf("", ""), emptySet(), ""), s, Modifier.width(96.dp), ListArt.EMPTY_ROWS, ListArt.EMPTY_COLS); BasicText("Nothing here yet. Tell me \"add milk to the shopping list\", and I'll keep it here.", style = s.line()) } }
  b.lists.forEach { l -> Setting(l.name, s, listLine(l), icon = Glyphs.LIST, open = { list = l.id }) }
  if (b.trackers.isNotEmpty()) { if (b.lists.isNotEmpty()) Section(); b.trackers.forEach { t -> TrackerRow(t, s) { tracker = t.id } } }
  Lists.undoing?.let { w -> Section(); Btn("Undo: $w", s, Modifier.fillMaxWidth()) { Lists.undo() } }
  if (!b.empty) { Section(); Btn("Copy out as text", s, Modifier.fillMaxWidth()) { Lists.share(c) } }
  list?.let { id -> b.lists.firstOrNull { it.id == id }?.let { ListSheet(it) { list = null } } ?: run { list = null } }
  tracker?.let { id -> b.trackers.firstOrNull { it.id == id }?.let { TrackerSheet(it) { tracker = null } } ?: run { tracker = null } } }

/** The short state of a list: what is left, and what is for today. */
internal fun listLine(l: ListRules.Shelf): String { val today = LocalDate.now().let { d -> l.items.count { !it.done && it.due == d } }
  return when { l.items.isEmpty() -> "Empty"; l.open == 0 -> "All done"; else -> "${l.open} to go" + if (today > 0) ", $today for today" else "" } }
/** The short state of a tracker, worked out here: this month, or the latest reading. */
internal fun trackerLine(t: ListRules.Tracker, today: LocalDate = LocalDate.now()): String { val m = t.entries.filter { it.day.year == today.year && it.day.monthValue == today.monthValue }
  if (t.entries.isEmpty()) return "Nothing yet"
  return when (t.kind) {
    ListRules.Kind.YES -> m.map { it.day }.distinct().size.let { n -> if (n == 0) "Not yet this month" else if (n == 1) "1 day this month" else "$n days this month" }
    ListRules.Kind.COUNT -> m.filter { it.day == today }.sumOf { it.value ?: 0.0 }.takeIf { it > 0 }?.let { "${Units.amount(it, t.unit)} today" } ?: if (m.isEmpty()) "Not yet this month" else "${Units.amount(m.sumOf { it.value ?: 0.0 }, t.unit)} this month"
    ListRules.Kind.LEVEL -> t.entries.last().let { e -> "${Units.amount(e.value ?: 0.0, t.unit)} " + if (e.day == today) "today" else e.day.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)) } } }
internal fun fmt(v: Double) = (Math.round(v * 100) / 100.0).let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() }

/** Lights in a box, the way his face draws them: rounded squares on a grid. */
@Composable internal fun LightsPicture(f: ListArt.Frame, s: Skin, m: Modifier, rows: IntRange = 0 until ROWS, cols: IntRange = 0 until COLS) {
  Canvas(m.aspectRatio(cols.count().toFloat() / rows.count()).clearAndSetSemantics { }) { val u = size.width / cols.count()
    for (j in rows) for (i in cols) { val r = u * .9f * f.after[j * COLS + i]; if (r > .3f) drawRoundRect(s.ink, Offset((i - cols.first) * u + (u - r) / 2, (j - rows.first) * u + (u - r) / 2), Size(r, r), CornerRadius(r * .22f)) } } }
/** Only the part of the month picture that holds days. */
private fun monthRows(day: LocalDate) = ListArt.weeks(day).let { w -> w.minOf { it.second.second } until w.maxOf { it.second.second } + 3 }
private val MONTH_COLS = 4 until 31

/** A tracker: its name, how it stands, and its month as a small row of lights under the words. The whole row opens it. */
@Composable private fun TrackerRow(t: ListRules.Tracker, s: Skin, open: () -> Unit) { val today = LocalDate.now(); val f = remember(t) { ListArt.month(t, today, null, "") }
  Column(Modifier.fillMaxWidth()) {
    Setting(t.name, s, trackerLine(t, today), icon = Glyphs.CALENDAR, open = open)
    LightsPicture(f, s, Modifier.padding(start = 40.dp + Gap.s + Gap.xs, bottom = Gap.s).width(132.dp).clickable(onClickLabel = "Open ${t.name}") { open() }, monthRows(today), MONTH_COLS) } }

/** One list: its things to tick, the way to take ticked ones off, and deleting it. Close keeps everything. */
@Composable private fun ListSheet(l: ListRules.Shelf, close: () -> Unit) = Sheet(l.name, close) { s -> var editing by remember { mutableStateOf<String?>(null) }
  BasicText(listLine(l), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, s.line())
  if (l.items.isEmpty()) BasicText("Tell me what to put on it.", style = s.line())
  Column(verticalArrangement = Arrangement.spacedBy(Gap.xs)) { (l.items.filter { !it.done } + l.items.filter { it.done }).forEach { i ->
    if (editing == i.id) EditLine(i.text, "The words", s, { Lists.renameItem(l.id, i.id, it); editing = null }) { editing = null }
    else ItemRow(i, s, { Lists.tick(l.id, i.id, !i.done) }, { editing = i.id }) { Lists.removeItem(l.id, i.id) } } }
  Lists.undoing?.let { w -> Btn("Undo: $w", s, Modifier.fillMaxWidth()) { Lists.undo() } }
  if (l.items.any { it.done }) Btn("Clear ticked", s, Modifier.fillMaxWidth()) { Lists.clearTicked(l.id) }
  Destructive("Delete this list", "Delete ${l.name}?", "Delete", s, listOf("Everything on it goes.", "Undo can bring it back.")) { Lists.deleteList(l.id); close() }
  WayOut(CLOSE, "Close", s) { close() } }

/** One thing: a square to tick, its words, and a small cross to take it off. A long press changes the words. */
@Composable private fun ItemRow(i: ListRules.Item, s: Skin, tick: () -> Unit, edit: () -> Unit, remove: () -> Unit) { val b = buzz()
  Row(Modifier.fillMaxWidth().heightIn(min = Calm.ROW), Arrangement.spacedBy(Gap.s + Gap.xs), Alignment.CenterVertically) {
    Row(Modifier.weight(1f).heightIn(min = Calm.ROW).pointerInput(i.id, i.done) { detectTapGestures(onLongPress = { edit() }) { b(Hap.CONTEXT_CLICK); tick() } }
      .semantics(mergeDescendants = true) { role = Role.Checkbox; stateDescription = if (i.done) "Ticked" else "Not ticked"; onClick(if (i.done) "Untick" else "Tick") { tick(); true }; customActions = listOf(CustomAccessibilityAction("Change the words") { edit(); true }) },
      Arrangement.spacedBy(Gap.s + Gap.xs), Alignment.CenterVertically) {
      Box(Modifier.size(28.dp).border(Calm.BORDER, s.ink, Calm.EDGE).padding(6.dp).then(if (i.done) Modifier.background(s.ink) else Modifier))
      Column(Modifier.weight(1f)) { BasicText(i.text, Modifier.alpha(if (i.done) .5f else 1f), s.title().copy(textDecoration = if (i.done) TextDecoration.LineThrough else null))
        i.due?.let { d -> BasicText(if (d == LocalDate.now()) "For today" else "For " + d.format(DateTimeFormatter.ofPattern("EEEE d MMM", Locale.ENGLISH)), style = s.line()) } } }
    Pixels(CLOSE, "Take ${i.text} off", s.ink) { remove() } } }

/** Words changed in place: the field, Done, and leaving it as it was. */
@Composable private fun EditLine(v0: String, hint: String, s: Skin, done: (String) -> Unit, cancel: () -> Unit) { var v by remember { mutableStateOf(v0) }; val fr = remember { androidx.compose.ui.focus.FocusRequester() }
  LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
  Column(verticalArrangement = Arrangement.spacedBy(Gap.s)) {
    Field(v, { v = it.take(ListRules.WORDS) }, hint, s, Modifier.fillMaxWidth().focusRequester(fr).border(Calm.BORDER, s.ink, Calm.EDGE).padding(horizontal = 14.dp)) { done(v) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap.s)) { Btn("Done", s, Modifier.weight(1f), fill = true) { done(v) }; Btn("Leave it", s, Modifier.weight(1f)) { cancel() } } } }

/** One tracker: its month in his lights, what the phone works out, and its latest entries to correct or remove. */
@Composable private fun TrackerSheet(t: ListRules.Tracker, close: () -> Unit) = Sheet(t.name, close) { s -> val today = LocalDate.now(); var editing by remember { mutableStateOf<String?>(null) }; var shownCount by remember { mutableIntStateOf(8) }
  ListMonth(t, today, s)
  if (t.entries.isNotEmpty()) BasicText(monthWords(t, today), style = s.line())
  val shown = t.entries.reversed().take(shownCount)
  if (t.entries.isEmpty()) BasicText("Nothing logged yet. Tell me when there is.", style = s.line())
  Column(verticalArrangement = Arrangement.spacedBy(Gap.xs)) { shown.forEach { e ->
    if (editing == e.id) EntryEdit(t, e, s) { editing = null }
    else Row(Modifier.fillMaxWidth().heightIn(min = Calm.ROW).clickable(role = Role.Button, onClickLabel = "Change") { editing = e.id }, Arrangement.spacedBy(Gap.s + Gap.xs), Alignment.CenterVertically) {
      Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) { BasicText(entryValue(t, e), style = s.title()); BasicText(day(e.day, today) + (e.note?.let { ", $it" } ?: ""), style = s.line()) }
      Glyph(Glyphs.NEXT, s.ink, Modifier.size(width = 13.dp, height = 18.dp)) } } }
  if (t.entries.size > shownCount) Btn("Older entries", s, Modifier.fillMaxWidth()) { shownCount += 8 }
  Lists.undoing?.let { w -> Btn("Undo: $w", s, Modifier.fillMaxWidth()) { Lists.undo() } }
  Destructive("Delete this tracker", "Delete ${t.name}?", "Delete", s, listOf("All its entries go.", "Undo can bring it back.")) { Lists.deleteTracker(t.id); close() }
  WayOut(CLOSE, "Close", s) { close() } }

private fun day(d: LocalDate, today: LocalDate) = when (d) { today -> "Today"; today.minusDays(1) -> "Yesterday"; else -> d.format(DateTimeFormatter.ofPattern("EEEE d MMM", Locale.ENGLISH)) }
private fun entryValue(t: ListRules.Tracker, e: ListRules.Entry) = if (e.value == null) "Yes" else Units.amount(e.value, t.unit)
/** This month in one sentence, worked out here, the same way he says it. */
internal fun monthWords(t: ListRules.Tracker, today: LocalDate): String { val m = t.entries.filter { it.day.year == today.year && it.day.monthValue == today.monthValue }
  if (m.isEmpty()) return "Nothing logged this month."
  return when (t.kind) {
    ListRules.Kind.YES -> m.map { it.day }.distinct().size.let { n -> "This month: on ${if (n == 1) "1 day" else "$n days"}." }
    ListRules.Kind.COUNT -> m.map { it.day }.distinct().size.let { n -> "This month: ${Units.amount(m.sumOf { it.value ?: 0.0 }, t.unit)}, on ${if (n == 1) "1 day" else "$n days"}." }
    ListRules.Kind.LEVEL -> m.mapNotNull { it.value }.let { v -> if (v.size == 1) "This month: ${Units.amount(v[0], t.unit)}." else "This month: from ${fmt(v.first())} to ${Units.amount(v.last(), t.unit)}." } } }

/** Correcting one entry: its number (none for a yes), its note, Done, and taking it off. */
@Composable private fun EntryEdit(t: ListRules.Tracker, e: ListRules.Entry, s: Skin, done: () -> Unit) { var v by remember { mutableStateOf(e.value?.let(::fmt) ?: "") }; var n by remember { mutableStateOf(e.note ?: "") }
  val bad = t.kind != ListRules.Kind.YES && ListRules.number(v) == null
  Column(verticalArrangement = Arrangement.spacedBy(Gap.s)) {
    BasicText(day(e.day, LocalDate.now()), style = s.title())
    if (t.kind != ListRules.Kind.YES) Field(v, { v = it.take(10) }, t.unit ?: "Number", s, Modifier.fillMaxWidth().border(Calm.BORDER, s.ink, Calm.EDGE).padding(horizontal = 14.dp).semantics { contentDescription = "Number${t.unit?.let { " in $it" } ?: ""}" }) { }
    Field(n, { n = it.take(ListRules.NOTE) }, "A note", s, Modifier.fillMaxWidth().border(Calm.BORDER, s.ink, Calm.EDGE).padding(horizontal = 14.dp)) { }
    if (bad && v.isNotBlank()) BasicText("A number, like 2 or 81.4.", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, s.line())
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap.s)) { Btn("Done", s, Modifier.weight(1f), fill = true) { if (!bad) { Lists.fixEntry(t.id, e.id, ListRules.number(v), n); done() } }; Btn("Take it off", s, Modifier.weight(1f)) { Lists.removeEntry(t.id, e.id); done() } } } }
