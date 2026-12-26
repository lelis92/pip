package com.arbos.pip

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.*

/** The window rectangle a card scrolls in, so a card can tell whether a part of it has been on screen. */
class CardView(val scroll: ScrollState) { var top by mutableFloatStateOf(0f); var bottom by mutableFloatStateOf(0f) }
val LocalCardView = compositionLocalOf<CardView?> { null }

/** How tall the card is, so the lights above it can use the rest of the room. */
object CardRoom { var content by mutableIntStateOf(0)
  fun fraction(maxHeight: androidx.compose.ui.unit.Dp, d: androidx.compose.ui.unit.Density): Float { if (content <= 0) return .27f; val room = maxHeight - with(d) { content.toDp() } - 100.dp; return (room / maxHeight).coerceIn(.2f, .46f) } }

/** The whole card scrolls as one. A cue says when there is more below. */
@Composable fun CardScroll(s: Skin, content: @Composable () -> Unit) {
  val st = rememberScrollState(); val v = remember(st) { CardView(st) }; val sc = rememberCoroutineScope()
  Box(Modifier.fillMaxSize().onGloballyPositioned { val r = it.boundsInWindow(); v.top = r.top; v.bottom = r.bottom }) {
    Box(Modifier.fillMaxSize().verticalScroll(st), Alignment.BottomStart) { Box(Modifier.onSizeChanged { CardRoom.content = it.height }) { CompositionLocalProvider(LocalCardView provides v) { content() } } }
    if (st.maxValue - st.value > with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.toPx() }) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(s.ink).clickable(role = Role.Button, onClickLabel = "Scroll down") { sc.launch { st.animateScrollTo(st.maxValue) } }.padding(horizontal = 20.dp).semantics { contentDescription = "Read the rest. More of this card is below." }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      BasicText("Read the rest", style = s.t(16, 800, s.paper)); androidx.compose.foundation.Canvas(Modifier.size(12.dp)) { val u = size.width / 5; for (i in 0..4) for (j in 0..(2 - kotlin.math.abs(i - 2))) drawRect(s.paper, Offset(i * u, j * u + u), Size(u * .8f, u * .8f)) } } }
}

/** A question about something that has already happened can no longer be answered. It closes itself; nobody is answered for. */
object Lapse {
  private val after = setOf("done", "taken", "stop")
  fun at(m: Msg): Long? { val c = m.card ?: return null; if (m.done != null || !c.waits || c.layout !in setOf("timer", "date")) return null
    if (c.acts.any { it.label.trim().lowercase().trimEnd('.', '!') in after }) return null   // "Done" and "Taken" are still true after the time
    val w = c.until.ifEmpty { c.date }; if (w.isEmpty()) return null; val z = ZoneId.systemDefault()
    Regex("^\\+(\\d+):(\\d+)$").find(w)?.let { return m.at + it.groupValues[1].toLong() * 3_600_000 + it.groupValues[2].toLong() * 60_000 }
    runCatching { return OffsetDateTime.parse(w).toInstant().toEpochMilli() }; runCatching { return LocalDateTime.parse(w).atZone(z).toInstant().toEpochMilli() }
    // a date with no time passes at the end of that day, in this phone's zone
    runCatching { return LocalDate.parse(w).plusDays(1).atStartOfDay(z).toInstant().toEpochMilli() }
    return null }
  fun sweep() { val now = System.currentTimeMillis(); Brain.log.toList().filter { at(it)?.let { t -> t <= now } == true }.forEach { Brain.lapse(it.id) } }
}