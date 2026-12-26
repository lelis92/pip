package com.arbos.pip

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlin.math.*

/** Humming: seven lights to tap a little tune on, in his own soft hum. He hums it back, a touch slower, and keeps it. */
@OptIn(ExperimentalLayoutApi::class)
class Hum : Pastime("hum") {
  companion object {
    /** A major pentatonic scale on his hum: nothing tapped together can sound wrong. */
    val RATES = floatArrayOf(.75f, .844f, .9375f, 1.125f, 1.25f, 1.5f, 1.6875f)
    const val VOL = .5f
    fun note(k: Int) = Sound.play(R.raw.sig_hum, VOL, RATES[k.coerceIn(0, 6)])
    /** He hums an old tune by himself, on the home screen. Quiet if sounds are off. */
    fun hum(t: Kept.Tune) { Brain.scope.launch { var at = 0; for ((k, ms) in spaced(t.notes)) { delay((ms - at).toLong()); at = ms; if (!Brain.front) break; note(k) } } }
    /** The tune as he hums it: a little slower and evened out, never rushed. */
    fun spaced(n: List<Pair<Int, Int>>): List<Pair<Int, Int>> { var at = 0; return n.mapIndexed { i, (k, ms) -> if (i > 0) at += ((ms - n[i - 1].second) * 1.12f).roundToInt().coerceIn(260, 1150); k to at } }
    private fun left(k: Int) = 1 + 5 * k
    private fun height(k: Int) = 3 + (k * 4 + 3) / 6
  }
  override val title = "Humming"; override val bye = "Hm-hm-hmm"; override val melt = Melt.SOFT
  override val about get() = "My face, with seven lights beneath it like little keys, low on the left and high on the right. Tap a few to make a tune, and I'll hum it back. " + if (!Brain.sounds) "Sounds are off, so I hum in lights only." else ""
  private val glow = FloatArray(7); private val notes = mutableListOf<Pair<Int, Int>>(); private var t0 = 0f; private var last = -99f; private var now = 0f
  private var playing: List<Pair<Int, Int>>? = null; private var playAt = 0f; private var played = 0; private var mouth = 0f; private var keepIt = false; private var asked = false
  private val bubbles = ArrayList<FloatArray>(); private var held = -1; private val fb = FloatArray(COLS * ROWS)
  init { line = if (!Brain.sounds) "My sounds are off, so I'll hum in lights." else "Tap a few lights. I'll hum it back." }
  private fun keyAt(x: Float, y: Float): Int { if (y < 17.5f) return -1; val k = ((x + .5f - 1f) / 5f).toInt(); if (k !in 0..6) return -1; val lx = x + .5f - left(k); return if (lx in -.5f..4.5f) k else -1 }
  fun press(k: Int) { if (playing != null) { if (keepIt && Kept.tunes.size < Kept.MAX_TUNES) Kept.tune(notes.toList()); playing = null; notes.clear() }
    if (notes.isEmpty()) t0 = now; notes += k to ((now - t0) * 1000).roundToInt(); last = now; asked = false
    glow[k] = 1f; note(k); Feel.tick(.3f); if (!Brain.calm) bubbles += floatArrayOf(left(k) + 1.5f, 25f - height(k), 0f)
    if (notes.size == 2) line = "Mm-hm…"; if (notes.size >= 14) back() }
  private fun back() { playing = spaced(notes); keepIt = true; playAt = now + .5f; played = 0; line = "Hmm hm hmm…" }
  fun replay(t: Kept.Tune) { notes.clear(); playing = spaced(t.notes); keepIt = false; playAt = now + .3f; played = 0; line = "Our tune from ${Kept.bare(t.at)}." }

  override fun step(t: Float, dt: Float, out: FloatArray, face: Faces): Int { now = t
    if (playing == null && notes.size >= 2 && t - last > 1.8f) back()
    if (playing == null && notes.size == 1 && t - last > 2.6f && !asked) { asked = true; line = "A few more?" }
    playing?.let { p -> while (played < p.size && t - playAt >= p[played].second / 1000f) { val k = p[played].first; glow[k] = max(glow[k], .85f); note(k); mouth = 1f; played++ }
      if (played >= p.size && t - playAt > p.last().second / 1000f + .9f) { playing = null
        if (keepIt) { if (Kept.tunes.size < Kept.MAX_TUNES) { Kept.tune(notes.toList()); line = "I'll keep that one." } else line = "That's lovely. I'll just hum it." }
        else line = "Mm. I like that one."; notes.clear() } }
    for (k in 0..6) glow[k] *= exp(-dt * 2.6f); mouth *= exp(-dt * 4.5f)
    bubbles.removeAll { b -> b[2] += dt; b[1] -= dt * 6.5f; b[2] > 1.1f }
    val humming = playing != null
    val lookX = if (last > 0 && t - last < 2f) ((notes.lastOrNull()?.first ?: 3) - 3) * 1.1f else 0f
    val p = if (humming) Pose(y = -4.4f, joy = .9f, mw = 1.7f + .6f * mouth, curve = .3f, open = .3f + 1.3f * mouth, tilt = .05f * sin(t * 1.8f))
      else Pose(y = -4.4f, ly = 2.6f, lx = lookX, hL = 3.3f, hR = 3.3f, mw = 3f, curve = 1.4f, open = if (t - last < .25f) .5f else 0f)
    face.draw(p, t, fb)
    for (j in 0 until ROWS) for (i in 0 until COLS) { var v = .04f + .02f * hash(i, j)
      for (k in 0..6) { val x0 = left(k); val top = 25 - height(k) + 1; if (i in x0..x0 + 3 && j in top..25) v = (if (j == top) .5f else .32f) + .62f * glow[k] }
      out[j * COLS + i] = max(v, fb[j * COLS + i]) }
    for (b in bubbles) { val a = sin(PI.toFloat() * sat1(b[2] / 1.1f)); for (j in floor(b[1]).toInt() - 1..ceil(b[1]).toInt() + 1) for (i in floor(b[0]).toInt() - 1..ceil(b[0]).toInt() + 1) if (i in 0 until COLS && j in 0 until ROWS) { val q = j * COLS + i; out[q] = max(out[q], .8f * a * sat1(1.1f - hypot(i - b[0], j - b[1]))) } }
    return if (humming || bubbles.isNotEmpty() || glow.any { it > .01f } || mouth > .01f || t - last < 1f) 2 else if (Brain.calm) 0 else 1 }
  override fun down(x: Float, y: Float) { val k = keyAt(x, y); held = k; if (k >= 0) press(k) }
  override fun move(x: Float, y: Float) { val k = keyAt(x, y); if (k >= 0 && k != held) { held = k; press(k) } }
  override fun up(tap: Boolean) { held = -1 }

  @Composable override fun Panel(s: Skin) { val l = Kept.tunes
    if (l.isNotEmpty()) { BasicText("Our tunes", style = s.t(15, 700))
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { l.asReversed().take(8).forEach { t -> Chip("From ${Kept.bare(t.at)}", false, s, Modifier.semantics { contentDescription = "Hum our tune from ${Kept.bare(t.at)}" }) { replay(t) } } }
      if (l.size > 8) BasicText("and ${l.size - 8} older ones, kept too", style = s.t(15)) }
    BasicText("Low on the left, high on the right. Slide along them, too.", style = s.t(16, 500, lh = 1.3f)) }
  /** For screen readers, each key is a button of its own. */
  @Composable override fun BoxScope.Overlay(cell: Dp, ox: Dp, oy: Dp) { for (k in 0..6) { val top = 25 - height(k) + 1
    Box(Modifier.offset(ox + cell * left(k), oy + cell * top).size(cell * 4f, cell * (height(k).toFloat())).semantics { contentDescription = "Note ${k + 1} of 7" + if (k == 0) ", lowest" else if (k == 6) ", highest" else ""; role = Role.Button; onClick { press(k); true } }) } }
}
