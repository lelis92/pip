package com.arbos.pip

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.*

/**
 * Breathe with me: his light swells while you breathe in and fades while you breathe out. No holding, no counting, no goal.
 * A finger resting on him feels it too, as a soft swell. He remembers the pace they like.
 */
class Breath : Pastime("breathe") {
  companion object {
    /** Seconds in and out. The middle one is where everyone starts. */
    val PACES = listOf(3f to 4.5f, 3.5f to 5f, 4f to 6f, 5f to 7f, 6f to 8f)
    private fun n(f: Float) = if (f == floor(f)) f.toInt().toString() else f.toString()
    fun words(i: Int) = PACES[i.coerceIn(0, PACES.lastIndex)].let { "${n(it.first)} seconds in and ${n(it.second)} out" }
  }
  override val title = "Breathe with me"; override val status = "Breathing with you"; override val melt = Melt.SOFT
  private var pace by mutableIntStateOf(Kept.pace.coerceIn(0, PACES.lastIndex)); private var next = pace
  override val about get() = "A slow light with my face in it, eyes closed. It grows for ${n(PACES[pace].first)} seconds while you breathe in, and shrinks for ${n(PACES[pace].second)} while you breathe out. The words below say which. " + if (Brain.haptics) "Rest a finger on it to feel it as a soft swell." else ""
  private var phase = .999f; private var inhaling: Boolean? = null; private var touching = false; private var breaths = 0; private var start = -1f; private var level = 0f
  private val fb = FloatArray(COLS * ROWS)
  init { line = "Breathe with me." }

  override fun step(t: Float, dt: Float, out: FloatArray, face: Faces): Int {
    if (start < 0) start = t
    val (a, b) = PACES[pace]; val cyc = a + b
    // he settles for a moment first, then the first breath begins from empty
    if (t - start > 1.6f) { phase += dt / cyc; if (phase >= 1f) { phase -= 1f; if (next != pace) { pace = next } } }
    val (a2, b2) = PACES[pace]; val inn = phase < a2 / (a2 + b2); val u = if (inn) phase * (a2 + b2) / a2 else (phase * (a2 + b2) - a2) / b2
    level = if (t - start <= 1.6f) 0f else if (inn) (1 - cos(PI.toFloat() * u)) / 2 else (1 + cos(PI.toFloat() * u)) / 2
    if (t - start > 1.6f && inn != inhaling) { inhaling = inn; if (inn) breaths++
      line = if (inn) (if (breaths == 1) "Breathe in with me…" else "Breathe in…") else "And out…"
      if (touching) feel(inn, if (inn) a2 else b2) }
    val v = level
    face.draw(Pose(hL = .42f, hR = .42f, w = 1.9f, ly = .4f, mw = 3f + .5f * v, curve = 1.6f, open = .2f * v, y = 1.1f - 1.5f * v, tilt = 0f), t, fb)
    val r = 3.2f + 9f * v
    for (j in 0 until ROWS) for (i in 0 until COLS) { val q = j * COLS + i; val d = hypot(i - 17.5f, (j - 13f) * 1.06f)
      val g = smooth(r + 1.8f, r - 2.6f, d) * (.34f + .66f * v) + .05f + .03f * hash(i, j)
      out[q] = (g + fb[q] * (1 - 2 * g) * .95f).coerceIn(0f, 1f) }
    return 1 }
  private fun feel(inn: Boolean, secs: Float) = if (inn) Feel.swell((secs * 1000).toLong(), .03f, .34f) else Feel.swell((secs * 1000).toLong(), .34f, .02f)
  override fun down(x: Float, y: Float) { touching = true; val i = inhaling ?: return; val (a, b) = PACES[pace]; val left = if (i) (a - phase * (a + b)) else (1 - phase) * (a + b)
    if (i) Feel.swell((left * 1000).toLong().coerceAtLeast(200), .34f * level, .34f) else Feel.swell((left * 1000).toLong().coerceAtLeast(200), .34f * level, .02f) }
  override fun up(tap: Boolean) { touching = false; Feel.stop() }
  override fun close() { if (breaths >= 2) Kept.breathed() }
  private fun set(i: Int) { next = i.coerceIn(0, PACES.lastIndex); Kept.pace(next); if (inhaling == null) pace = next }

  @Composable override fun Panel(s: Skin) {
    if (Brain.haptics) BasicText("Rest a finger on me if you like, and feel it too.", style = s.t(17, 500, lh = 1.3f))
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
      Btn("Slower", s, Modifier.weight(1f)) { set(next + 1) }
      BasicText(PACES[next].let { "${n(it.first)} in\n${n(it.second)} out" }, Modifier.width(78.dp).semantics { contentDescription = "Now ${words(next)}" }, s.t(17, 800, lh = 1.2f).copy(textAlign = TextAlign.Center))
      Btn("Quicker", s, Modifier.weight(1f)) { set(next - 1) } }
    BasicText("Stop whenever you like.", style = s.t(15, 500)) }
}
