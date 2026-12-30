package com.arbos.pip

import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * The lists and trackers as Pip's own square lights, COLS by ROWS like his face. No Android here, so it can be tried
 * on a computer. A list is lines of lights, the way words sit on a page: bright while still to get, faint once ticked.
 * A tracker is its month, a square of lights for each day: filled as far as that day went, a faint dot for a day with
 * nothing logged (unknown, never zero) and nothing at all for days to come. What just changed is drawn in last.
 */
object ListArt {
  /** before and after the change, each light 0 to 1; order says when a light that changed turns (0 to 1), -1 if it doesn't. */
  class Frame(val before: FloatArray, val after: FloatArray, val order: FloatArray)
  private fun frame() = Frame(FloatArray(COLS * ROWS), FloatArray(COLS * ROWS), FloatArray(COLS * ROWS) { -1f })
  private fun Frame.set(i: Int, j: Int, b: Float, a: Float, o: Float = -1f) { if (i !in 0 until COLS || j !in 0 until ROWS) return; val k = j * COLS + i; before[k] = b; after[k] = a; order[k] = if (b == a) -1f else o }

  /** What his face becomes after one change. [did] is the tool's do word: add, tick, log... */
  fun face(b: ListRules.Book, s: ListRules.Show, did: String): Frame? {
    s.list?.let { id -> val l = b.lists.firstOrNull { it.id == id } ?: return null; return lines(l, s.items, did) }
    s.tracker?.let { id -> val t = b.trackers.firstOrNull { it.id == id } ?: return null; return month(t, s.day ?: t.entries.lastOrNull()?.day ?: LocalDate.now(), s.day, did) }
    return null }

  // ---- lines and the month
  /** How long an item's line is: by its words, so a list looks like the list it is. */
  fun length(text: String) = (text.length * .8f + 3f).toInt().coerceIn(4, 24)
  /** At most this many lines; more show as three dots under them. Each line is two lights tall, a page you can read across a room. */
  const val SHOWN = 8
  const val OPEN_BOX = .45f; const val TICKED_BAR = .25f
  /** Where an empty list's one waiting line sits: a box and a short line, nine lights by two. */
  val EMPTY_ROWS = ROWS / 2 - 1..ROWS / 2; val EMPTY_COLS = (COLS - 9) / 2 until (COLS - 9) / 2 + 9
  fun lines(l: ListRules.Shelf, changed: Set<String>, did: String): Frame { val f = frame()
    val room = if (l.items.size > SHOWN) SHOWN - 1 else SHOWN
    val keep = (l.items.filter { it.id in changed } + l.items).distinct().take(room).toSet(); val shown = l.items.filter { it in keep }; val more = l.items.size > shown.size
    // empty: one faint line, the page waiting
    if (shown.isEmpty()) { for (y in EMPTY_ROWS) { for (x in EMPTY_COLS.first..EMPTY_COLS.first + 1) f.set(x, y, OPEN_BOX, OPEN_BOX); for (x in EMPTY_COLS.first + 3..EMPTY_COLS.last) f.set(x, y, OPEN_BOX, OPEN_BOX) }; return f }
    val n = shown.size + if (more) 1 else 0; val y0 = (ROWS - (3 * n - 1)) / 2
    val x0 = ((COLS - 3 - shown.maxOf { length(it.text) }) / 2).coerceAtLeast(2)
    shown.forEachIndexed { k, it -> val y = y0 + 3 * k; val len = length(it.text); val fresh = it.id in changed
      val box = if (it.done) 1f else OPEN_BOX; val bar = if (it.done) TICKED_BAR else 1f
      // before: an added line isn't there yet; a ticked one was still bright; an unticked one was faint
      val wasBox = if (!fresh) box else if (did == "add") 0f else if (it.done) OPEN_BOX else 1f; val wasBar = if (!fresh) bar else if (did == "add") 0f else if (it.done) 1f else TICKED_BAR
      // a new line: its box first, then the words written left to right; a tick: the words fade, then the box fills
      for (dy in 0..1) { for (dx in 0..1) f.set(x0 + dx, y + dy, wasBox, box, if (did == "add") 0f else 1f)
        for (x in x0 + 3 until x0 + 3 + len) f.set(x, y + dy, wasBar, bar, (if (did == "add") .1f else 0f) + .85f * (x - x0 - 3f) / max(1, len)) }
    }
    if (more) { val y = y0 + 3 * shown.size; for (x in listOf(x0 + 3, x0 + 5, x0 + 7)) f.set(x, y, .6f, .6f) }
    return f }
  /** The weeks of the month of [day], Monday first: each day's first light at (x, y). */
  fun weeks(day: LocalDate): List<Pair<LocalDate, Pair<Int, Int>>> { val first = day.withDayOfMonth(1); val lead = first.dayOfWeek.value - DayOfWeek.MONDAY.value
    val rows = (lead + day.lengthOfMonth() + 6) / 7; val y0 = (ROWS - (rows * 4 - 1)) / 2
    return (0 until day.lengthOfMonth()).map { d -> val c = lead + d; first.plusDays(d.toLong()) to ((4 + (c % 7) * 4) to (y0 + (c / 7) * 4)) } }
  /** How many of a day's nine lights are lit: by its share of the month's biggest day, or of the month's range for a reading. */
  fun fill(t: ListRules.Tracker, es: List<ListRules.Entry>, day: LocalDate, month: List<ListRules.Entry>): Int { val mine = es.filter { it.day == day }; if (mine.isEmpty()) return 0
    return when (t.kind) { ListRules.Kind.YES -> 9
      ListRules.Kind.COUNT -> { val top = month.groupBy { it.day }.values.maxOf { d -> d.sumOf { it.value ?: 0.0 } }; val v = mine.sumOf { it.value ?: 0.0 }; if (top <= 0) 1 else ceil(9 * v / top).toInt().coerceIn(1, 9) }
      ListRules.Kind.LEVEL -> { val vs = month.mapNotNull { it.value }; val lo = vs.min(); val hi = vs.max(); val v = mine.last().value ?: lo; if (hi - lo < 1e-9) 6 else (3 + 6 * (v - lo) / (hi - lo)).toInt().coerceIn(3, 9) } } }
  /** The nine lights of a day, filled from the bottom, left to right: a little glass. */
  private val GLASS = listOf(0 to 2, 1 to 2, 2 to 2, 0 to 1, 1 to 1, 2 to 1, 0 to 0, 1 to 0, 2 to 0)
  /** A day's glass: its empty part is faint, so every past day is a small square and the month reads as a calendar. */
  const val EMPTY = .3f; const val TO_COME = .3f; const val TODAY = .8f
  /**
   * The month of [day] as a calendar, Monday first, one small glass of nine lights per day: as full as that day went
   * (all of it for a yes), faint and empty when nothing was logged (unknown, never zero), a single faint light for days
   * to come, and today underlined, so the month, and where today is in it, reads without a word.
   */
  fun month(t: ListRules.Tracker, day: LocalDate, changed: LocalDate?, did: String, today: LocalDate = LocalDate.now()): Frame { val f = frame()
    val inMonth = t.entries.filter { it.day.year == day.year && it.day.monthValue == day.monthValue }
    // before a log the day had one entry less: the newest of that day, which is the last one there
    val newest = if (did == "log" && changed != null) inMonth.lastOrNull { it.day == changed } else null; val before = if (newest != null) inMonth - newest else inMonth
    for ((d, at) in weeks(day)) { val (x, y) = at
      if (d.isAfter(today)) { f.set(x + 1, y + 1, TO_COME, TO_COME); continue }
      val now = fill(t, inMonth, d, inMonth); val was = if (d == changed) fill(t, before, d, before) else now
      GLASS.forEachIndexed { k, (dx, dy) -> f.set(x + dx, y + dy, if (k < was) 1f else EMPTY, if (k < now) 1f else EMPTY, k / 9f) }
      if (d == today) for (dx in 0..2) f.set(x + dx, y + 3, TODAY, TODAY) }
    return f }
}
