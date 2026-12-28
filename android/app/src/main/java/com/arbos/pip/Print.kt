package com.arbos.pip

import android.view.HapticFeedbackConstants as Hap
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlin.math.*

private val CROSS = listOf("1000001", "0100010", "0010100", "0001000", "0010100", "0100010", "1000001")
private val UP = SEND
private val PLAY = listOf("1000000", "1110000", "1111100", "1111111", "1111100", "1110000", "1000000"); private val STOP = List(7) { "1111111" }
private fun clock(s: Int) = "%d:%02d".format(s / 60, s % 60)
@Composable private fun frames(on: Boolean): () -> Float { val t = remember { mutableFloatStateOf(0f) }; LaunchedEffect(on) { if (on) { var l = withFrameNanos { it }; while (true) withFrameNanos { t.floatValue += (it - l) / 1e9f; l = it } } }; return { t.floatValue } }

/** One bar made of square pixels around a middle line. Silence is a single small pixel. */
private fun DrawScope.bar(c: Color, x: Float, mid: Float, l: Float, u: Float, rows: Int) { val h = l * rows; val d = u * .84f
  val m = d * (.5f + .5f * (h * 2).coerceIn(0f, 1f)); drawRect(c, Offset(x + (u - m) / 2, mid - m / 2), Size(m, m))
  for (k in 1..rows) { val r = (h - k + 1).coerceIn(0f, 1f) * d; if (r < .6f) break; for (g in intArrayOf(-1, 1)) drawRect(c, Offset(x + (u - r) / 2, mid + g * k * u - r / 2), Size(r, r)) } }

@Composable private fun Glyph(rows: List<String>, label: String, c: Color, m: Modifier, f: () -> Unit) { val b = buzz()
  Canvas(m.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); f() }.semantics { contentDescription = label }) { val u = 2.6.dp.toPx(); val x0 = (size.width - u * rows[0].length) / 2; val y0 = (size.height - u * rows.size) / 2
    rows.forEachIndexed { j, r -> r.forEachIndexed { i, x -> if (x == '1') drawRect(c, Offset(x0 + i * u, y0 + j * u), Size(u * .88f, u * .88f)) } } } }

/** While he listens: big pixels spread from the microphone over the place where you would type, and the voice runs across them.
 *  open goes from 0 to 1 and back. The ground reaches past its own box to the edges of the screen. */
@Composable fun Listening(open: () -> Float, on: Boolean, s: Skin, m: Modifier) { val now = frames(true); val calm = Brain.calm
  androidx.activity.compose.BackHandler(enabled = on) { Voice.cancel() }
  val view = androidx.compose.ui.platform.LocalView.current; DisposableEffect(on) { view.keepScreenOn = on; onDispose { view.keepScreenOn = false } }
  Box(m) {
    // A sibling shield, not an ancestor: a parent consuming movement cancels its children's clicks.
    // The topmost button owns its whole gesture; blank space hits this shield, never the composer below.
    if (on) Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } })
    Canvas(Modifier.fillMaxSize()) { val k = open(); if (k <= 0f) return@Canvas; val t = now(); val edge = 22.dp.toPx(); val below = 90.dp.toPx(); val w = size.width + edge * 2; val u = w / ceil(w / 24.dp.toPx()); val rows = ceil((size.height + below) / u).toInt()
      val from = Offset(size.width - 12.dp.toPx(), size.height - 27.dp.toPx()); val far = hypot(from.x + edge, size.height)
      for (j in 0 until rows) for (i in 0 until (w / u).roundToInt()) { val cx = -edge + (i + .5f) * u; val cy = (j + .5f) * u; val d = hypot(cx - from.x, cy - from.y) / far; val n = sin(i * 12.9898f + j * 78.233f) * 43758.547f
        var r = ((k * 1.5f - d - (n - floor(n)) * .12f) / .3f).coerceIn(0f, 1f)
        if (j == 0) r *= if (calm) .5f else (.42f + .22f * sin(t * 1.1f + i * .8f) + .4f * Brain.level * (.5f + .5f * sin(t * 2.3f + i * 1.9f))).coerceIn(.12f, 1f)          // the upper edge breathes
        if (r > .01f) { val z = if (r > .995f) u + .6f else u * r; drawRect(s.ink, Offset(cx - z / 2, cy - z / 2), Size(z, z)) } }
      val a = ((k - .55f) / .45f).coerceIn(0f, 1f); if (a <= 0f) return@Canvas
      val c = s.paper.copy(alpha = a); val b = 6.dp.toPx(); val step = 8.dp.toPx(); val mid = u + (size.height - u - 62.dp.toPx()) / 2; val high = ((mid - u) / b - 1f).toInt().coerceAtLeast(2); val tr = Voice.trace; val go = ((System.currentTimeMillis() - Voice.stepAt) / Voice.STEP.toFloat()).coerceIn(0f, 1f); val cols = (size.width / step).toInt()
      // the newest bar stands at the right and still moves with the voice; the others drift away to the left
      bar(c, size.width - b, mid, Brain.level, b, high)
      for (q in 0 until cols) { val x = size.width - b - (q + go) * step; if (x < 0) break; val l = tr.getOrNull(tr.size - 1 - q) ?: 0f; bar(s.paper.copy(alpha = a * min(1f, x / (step * 5) + .15f)), x, mid, l, b, high) } }
    if (on) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.systemGestures.only(WindowInsetsSides.Horizontal)).padding(horizontal = 8.dp).height(54.dp).graphicsLayer { alpha = ((open() - .55f) / .45f).coerceIn(0f, 1f) }, verticalAlignment = Alignment.CenterVertically) {
      val secs by produceState(0) { while (true) { value = Voice.secs; delay(200) } }
      if (Voice.holding) { BasicText("Let go to send", Modifier.weight(1f), s.t(18, 700, s.paper)); BasicText(clock(secs), style = s.t(18, 700, s.paper)) }
      else { Glyph(CROSS, "Throw it away", s.paper, Modifier.size(54.dp)) { Voice.cancel() }; BasicText(clock(secs), Modifier.weight(1f), s.t(18, 700, s.paper)); Fuse(s); Glyph(UP, "Send", s.ink, Modifier.background(s.paper, RoundedCornerShape(8.dp)).size(64.dp, 54.dp)) { Voice.end() } } } } }

/** The quiet before he sends it: his lights go out one by one, and a word lights them all again. */
@Composable private fun Fuse(s: Skin) { val n = Voice.lights ?: return
  Canvas(Modifier.padding(end = 14.dp).size(68.dp, 8.dp).semantics { contentDescription = "Sending in a moment" }) { val u = 8.dp.toPx(); val step = 12.dp.toPx()
    repeat(Patience.LIGHTS) { i -> val lit = i >= Patience.LIGHTS - n; val z = if (lit) u else u * .32f; drawRect(s.paper, Offset(i * step + (u - z) / 2, (u - z) / 2), Size(z, z)) } } }

/** Something said aloud, as it stays in the chat: the shape of the voice, and under it the words. */
@Composable fun Spoken(m: Msg, s: Skin, big: Boolean = false) { val on = Voice.playing == m.id; val wait = m.text.isEmpty() && Brain.mood == Mood.THINK && Brain.log.lastOrNull { it.mine }?.id == m.id; val now = frames(on || wait && !Brain.calm); val b = buzz(); val shape = m.print ?: "0".repeat(36)
  Column(Modifier.padding(bottom = 10.dp).fillMaxWidth().border(2.dp, s.ink, RoundedCornerShape(8.dp)).padding(14.dp, 10.dp)) {
    Row(Modifier.fillMaxWidth().then(if (m.file != null) Modifier.clickable(role = Role.Button, onClickLabel = if (on) "Stop" else "Play") { b(Hap.CONTEXT_CLICK); Voice.replay(m) } else Modifier).heightIn(min = 40.dp).semantics(true) { contentDescription = "Voice message" + if (m.secs > 0) ", ${m.secs} seconds" else "" }, verticalAlignment = Alignment.CenterVertically) {
      if (m.file != null) Canvas(Modifier.padding(end = 14.dp).size(17.dp)) { val u = size.width / 7; (if (on) STOP else PLAY).forEachIndexed { y, r -> r.forEachIndexed { x, p -> if (p == '1') drawRect(s.ink, Offset(x * u, y * u), Size(u * .88f, u * .88f)) } } }
      Canvas(Modifier.weight(1f).height(34.dp)) { val t = now(); val step = size.width / shape.length; val u = min(step * .8f, 5.dp.toPx()); val rows = ((size.height / 2 - u / 2) / u).toInt(); val at = if (on) Voice.heardOf * shape.length else -1f; val sweep = (t * .55f).mod(1.4f) * shape.length - 3
        shape.forEachIndexed { i, x -> val l = (x - '0') / 9f; val glow = if (on) (if (i <= at) 1f else .35f) else if (wait) .35f + .65f * (1 - abs(i - sweep) / 5f).coerceIn(0f, 1f) else 1f; bar(s.ink.copy(alpha = glow), i * step + (step - u) / 2, size.height / 2, l, u, rows) } }
      if (m.secs > 0) BasicText(clock(m.secs), Modifier.padding(start = 14.dp), s.t(16, 700)) }
    if (m.text.isNotEmpty()) { val e = remember(m.text) { Speech.beats(m.text) }; var n by remember(m.id, m.text) { mutableIntStateOf(if (Brain.justHeard == m.id && !Brain.calm) 0 else e.size) }
      LaunchedEffect(m.id, m.text) { if (n < e.size) { val gap = (1400L / e.size).coerceIn(12, 55); while (n < e.size) { n++; delay(gap) } }; if (Brain.justHeard == m.id) Brain.justHeard = null }
      BasicText(if (n < e.size) unfolding(androidx.compose.ui.text.AnnotatedString(m.text), n, s.ink) else androidx.compose.ui.text.AnnotatedString(m.text), Modifier.padding(top = 6.dp), s.t(20, 700, lh = 1.25f), maxLines = if (big) Int.MAX_VALUE else 7, overflow = TextOverflow.Ellipsis) } } }
