package com.arbos.pip

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A tracker's month on its page: the same little glass of nine lights per day as his face shows, Monday first, each with
 * its date under it, and today's date bold and underlined. No score, no streak, no heading and no legend: the dates say
 * what a square is. A day with nothing logged is an empty glass (unknown, never zero); days to come are one faint light.
 */
@Composable internal fun ListMonth(t: ListRules.Tracker, today: LocalDate, s: Skin) {
  val first = today.withDayOfMonth(1); val lead = first.dayOfWeek.value - 1
  val days = (0 until lead).map { null } + (1..today.lengthOfMonth()).map { first.withDayOfMonth(it) }
  val month = t.entries.filter { it.day.year == today.year && it.day.month == today.month }
  val small = s.t(16, 500).copy(textAlign = TextAlign.Center)
  Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Gap.s)) {
    Row(Modifier.fillMaxWidth()) { listOf("M", "T", "W", "T", "F", "S", "S").forEach { BasicText(it, Modifier.weight(1f).clearAndSetSemantics { }, small) } }
    days.chunked(7).forEach { week -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
      (week + List(7 - week.size) { null }).forEach { d ->
        if (d == null) Spacer(Modifier.weight(1f)) else {
          val es = month.filter { it.day == d }; val n = ListArt.fill(t, month, d, month); val now = d == today
          val words = if (d.isAfter(today)) "Not yet" else if (es.isEmpty()) "Nothing logged" else if (t.kind == ListRules.Kind.YES) "Yes" else Units.amount(if (t.kind == ListRules.Kind.COUNT) es.sumOf { it.value ?: 0.0 } else es.last().value ?: 0.0, t.unit)
          Column(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = (if (now) "Today, " else "") + d.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)) + ": " + words }, horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(20.dp).clearAndSetSemantics { }) { val step = size.width / 3
              for (y in 0..2) for (x in 0..2) { val k = (2 - y) * 3 + x
                val a = if (d.isAfter(today)) (if (x == 1 && y == 1) ListArt.TO_COME else 0f) else if (k < n) 1f else ListArt.EMPTY
                val r = step * .9f * a
                if (r > 0) drawRoundRect(s.ink, Offset(x * step + (step - r) / 2, y * step + (step - r) / 2), Size(r, r), CornerRadius(r * .22f)) }
            }
            BasicText(d.dayOfMonth.toString(), Modifier.clearAndSetSemantics { }, if (now) small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight(800)) else small)
            Canvas(Modifier.width(22.dp).height(3.dp).clearAndSetSemantics { }) { if (now) drawRect(s.ink) }
          }
        }
      }
    } }
  }
}
