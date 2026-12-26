package com.arbos.pip

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.*
import kotlin.random.Random

/** Our sky: one night sky, three screens wide and slowly drifting. Join stars into a shape and name it; every shape stays in the same sky. */
@OptIn(ExperimentalLayoutApi::class)
class Sky : Pastime("sky") {
  companion object {
    const val W = 108f
    class Star(val x: Float, val y: Float, val b: Float, val ph: Float)
    /** The same sky every time: the stars come from a fixed seed. Kept shapes store their own star positions too. */
    val stars: List<Star> by lazy { val r = Random(972); buildList { for (cx in 0 until 27) for (cy in 0 until 7) if (r.nextFloat() < .62f) add(Star(cx * 4f + .6f + r.nextFloat() * 2.8f, cy * 3.75f + .9f + r.nextFloat() * 2.3f, .5f + .5f * r.nextFloat().pow(2), r.nextFloat() * 6.28f)) } }
    fun wrap(d: Float) = d - W * round(d / W)
    /** A shape as a 24 by 24 picture: its lines, and its stars as little crosses. */
    fun picture(s: Kept.Shape): List<String> { val px = mutableListOf(s.stars[0].first); for (k in 1 until s.stars.size) px += px.last() + wrap(s.stars[k].first - s.stars[k - 1].first)
      val ys = s.stars.map { it.second }; val w = max(px.max() - px.min(), ys.max() - ys.min()).coerceAtLeast(1f); val k = min(19f / w, 2.6f); val mx = (px.max() + px.min()) / 2; val my = (ys.max() + ys.min()) / 2
      val g = Array(24) { CharArray(24) { '.' } }; fun dot(x: Float, y: Float) { val i = (11.5f + (x - mx) * k).roundToInt(); val j = (11.5f + (y - my) * k).roundToInt(); if (i in 0..23 && j in 0..23) g[j][i] = '#' }
      for (n in 1 until px.size) { val steps = (hypot(px[n] - px[n - 1], ys[n] - ys[n - 1]) * k * 3).toInt().coerceAtLeast(1); for (q in 0..steps) { val f = q / steps.toFloat(); dot(px[n - 1] + (px[n] - px[n - 1]) * f, ys[n - 1] + (ys[n] - ys[n - 1]) * f) } }
      px.indices.forEach { n -> for ((a, b) in listOf(0 to 0, 1 to 0, -1 to 0, 0 to 1, 0 to -1)) dot(px[n] + a / k, ys[n] + b / k) }
      return g.map { String(it) } }
  }
  override val title = "Our sky"; override val bye = "The stars are still out"; override val melt = Melt.UP
  override val about get() = "A night sky of lights, slowly drifting. Drag from star to star to join them into a shape, then give it a name. " + if (Kept.shapes.isEmpty()) "There are no shapes yet." else "Our shapes are listed below; choose one to find it in the sky."
  private var off = (Kept.shapes.lastOrNull()?.let { centre(it) - 18f } ?: 0f); private var glide: Float? = null; private var off0 = 0f; private var x0 = 0f
  private enum class Mode { NONE, PAN, DRAW }; private var mode = Mode.NONE
  private val chain = mutableListOf<Int>(); private var fx = 0f; private var fy = 0f; private var now = 0f; private var peekAt = -99f; private var bright = -1; private var brightAt = -9f
  var pending by mutableStateOf<List<Pair<Float, Float>>?>(null); private set
  var chosen by mutableStateOf<String?>(null); private set
  private var lastAct = 0f
  init { line = if (Kept.shapes.isEmpty()) "Join stars with your finger to make a shape." else "Our sky. Choose a name below to find it." }
  private fun centre(s: Kept.Shape): Float { var x = s.stars[0].first; var sum = x; for (k in 1 until s.stars.size) { x += wrap(s.stars[k].first - s.stars[k - 1].first); sum += x }; return sum / s.stars.size }
  private fun sx(x: Float) = ((x - off) % W + W) % W
  private fun near(x: Float, y: Float, r: Float): Int { var best = -1; var bd = r; stars.forEachIndexed { n, s -> val d = hypot(sx(s.x).let { if (it > W - 6) it - W else it } - x, s.y - y); if (d < bd) { bd = d; best = n } }; return best }

  override fun step(t: Float, dt: Float, out: FloatArray, face: Faces): Int { now = t; val calm = Brain.calm
    glide?.let { g -> val d = wrap(g - off); off += d * (1 - exp(-dt * 2.4f)); if (abs(d) < .02f) glide = null }
    if (mode != Mode.PAN && glide == null && !calm) off += dt * .09f
    for (j in 0 until ROWS) for (i in 0 until COLS) { val skyX = off + i; val band = .05f * exp(-((j - 13f - 7f * sin(skyX * .058f)) / 5f).pow(2)); out[j * COLS + i] = .03f + .025f * hash(i + floor(off).toInt(), j) + band }
    val dim = if (pending != null || chosen != null) .6f else 1f; var lit: Kept.Shape? = null
    for (s in Kept.shapes) { if (s.id == chosen) lit = s else line(out, s.stars, .42f * dim) }
    lit?.let { line(out, it.stars, .74f + (if (calm) 0f else .1f * sin(t * 2f))) }
    pending?.let { line(out, it, .62f) }
    if (chain.isNotEmpty()) { val pts = chain.map { stars[it].x to stars[it].y }; line(out, pts, .62f); if (mode == Mode.DRAW) { val l = stars[chain.last()]; var ax = sx(l.x); if (ax > W - 6) ax -= W; seg(out, ax, l.y, fx, fy, .34f) } }
    val inShapes = HashSet<Long>(); Kept.shapes.forEach { s -> s.stars.forEach { inShapes += key(it.first, it.second) } }; pending?.forEach { inShapes += key(it.first, it.second) }
    stars.forEachIndexed { n, s -> var x = sx(s.x); if (x > W - 3) x -= W; if (x > COLS + 2) return@forEachIndexed
      val tw = if (calm) 1f else .84f + .16f * sin(t * 1.3f + s.ph); var b = s.b * tw
      if (n in chain || key(s.x, s.y) in inShapes) b = max(b, if (chosen == null) .95f else .8f); if (lit?.stars?.any { it.first == s.x && it.second == s.y } == true) b = 1f; if (n == bright) b = max(b, 1f - .4f * sat1((t - brightAt - 1f) / 1.5f))
      for (j in floor(s.y).toInt() - 1..ceil(s.y).toInt() + 1) for (i in floor(x).toInt() - 1..ceil(x).toInt() + 1) if (i in 0 until COLS && j in 0 until ROWS) { val d = hypot(i - x, j - s.y); val q = j * COLS + i; out[q] = max(out[q], b * sat1(1.5f - d * 1.15f)) } }
    return if (mode != Mode.NONE || glide != null || t - brightAt < 3f) 2 else if (calm) 0 else 1 }
  private fun key(x: Float, y: Float) = (x * 100).roundToLong() * 100000 + (y * 100).roundToLong()
  private fun line(out: FloatArray, pts: List<Pair<Float, Float>>, b: Float) { if (pts.size < 2) return; var ax = sx(pts[0].first); if (ax > W - 20) ax -= W; var ay = pts[0].second
    for (k in 1 until pts.size) { val bx = ax + wrap(pts[k].first - pts[k - 1].first); val by = pts[k].second; seg(out, ax, ay, bx, by, b); ax = bx; ay = by } }
  private fun seg(out: FloatArray, ax: Float, ay: Float, bx: Float, by: Float, b: Float) { if (max(ax, bx) < -1 || min(ax, bx) > COLS + 1) return
    for (j in max(0, floor(min(ay, by)).toInt() - 1)..min(ROWS - 1, ceil(max(ay, by)).toInt() + 1)) for (i in max(0, floor(min(ax, bx)).toInt() - 1)..min(COLS - 1, ceil(max(ax, bx)).toInt() + 1)) { val q = j * COLS + i; out[q] = max(out[q], b * cover(com.arbos.pip.seg(i.toFloat(), j.toFloat(), ax, ay, bx, by) - .4f)) } }

  override fun down(x: Float, y: Float) { lastAct = now; if (pending != null) { mode = Mode.NONE; return }
    val n = near(x, y, 1.9f); if (n >= 0) { mode = Mode.DRAW; chain.clear(); chain += n; fx = x; fy = y; Feel.tick(.4f); Sound.play(R.raw.sig_tap, .45f, 1f); chosen = null; glide = null } else { mode = Mode.PAN; x0 = x; off0 = off; glide = null } }
  override fun move(x: Float, y: Float) { when (mode) {
    Mode.DRAW -> { fx = x; fy = y; val n = near(x, y, 1.35f); if (n >= 0 && n != chain.last() && (chain.size < 2 || n != chain[chain.size - 2]) && chain.size < 12) { chain += n; Feel.tick(.45f); Sound.play(R.raw.sig_tap, .45f, (1f + .07f * chain.size).coerceAtMost(1.8f)); if (chain.size == 2) line = "And another…" } }
    Mode.PAN -> off = off0 - (x - x0); else -> {} } }
  override fun up(tap: Boolean) { val was = mode; mode = Mode.NONE; if (was != Mode.DRAW) return
    if (chain.size >= 3) { pending = chain.map { stars[it].x to stars[it].y }; line = "What shall we call it?"; Sound.play(R.raw.sig_shy, .45f); Feel.tap(.4f) }
    else if (chain.size == 1) { bright = chain[0]; brightAt = now; line = "That one's bright." } else line = "Three stars or more make a shape."
    chain.clear() }
  /** For anyone who can't draw it: a shape from the stars nearest the middle. */
  private fun auto() { val c = near(18f, 13f, 30f).takeIf { it >= 0 } ?: return; val pick = mutableListOf(c)
    repeat(4) { val l = stars[pick.last()]; stars.indices.filter { it !in pick }.minByOrNull { hypot(wrap(stars[it].x - l.x), stars[it].y - l.y) }?.let { pick += it } }
    pending = pick.map { stars[it].x to stars[it].y }; line = "What shall we call it?" }
  private fun keep(name: String) { val p = pending ?: return; if (Kept.shapes.size >= Kept.MAX_SHAPES) { line = "Our sky is full of shapes."; pending = null; return }
    val s = Kept.shape(name, p); pending = null; chosen = s.id; line = if (s.name.isBlank()) "I'll keep it in our sky." else "${s.name}. I'll keep it in our sky."; peekAt = now + .5f; Sound.play(R.raw.sig_heart, .4f); Feel.tick(.5f) }
  private fun find(s: Kept.Shape) { chosen = s.id; glide = centre(s) - 18f; line = "${s.name.ifBlank { "This one" }}, from ${Kept.bare(s.at)}." }
  override fun peek(t: Float): Pose? { val q = t - peekAt; if (q !in 0f..4f) return null; val k = smooth(0f, 1f, q) * (1 - smooth(3f, 4f, q))
    return Pose(y = 25.5f - 8f * k, ly = -3.4f, hL = 3.7f, hR = 3.7f, w = 2.5f, lx = 0f) }

  @Composable override fun Panel(s: Skin) { var name by remember { mutableStateOf("") }; var edit by remember { mutableStateOf<String?>(null) }; var sure by remember { mutableStateOf(false) }
    val p = pending; val c = Kept.shapes.firstOrNull { it.id == chosen }
    if (p != null) { LaunchedEffect(p) { name = "" }
      Box(Modifier.fillMaxWidth().border(2.dp, s.ink, RoundedCornerShape(8.dp)).padding(horizontal = 14.dp)) { Field(name, { name = it.take(40) }, "A name for it", s, Modifier.fillMaxWidth()) { keep(name) } }
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Btn("Keep it", s, Modifier.weight(1f), fill = true) { keep(name) }; Btn("Let it go", s, Modifier.weight(1f)) { pending = null; line = "Back to the stars it goes." } }
      return }
    if (c != null && edit != null) { val save = { val was = c.name; Kept.rename(c.id, edit!!); edit = null; val n = Kept.shapes.first { it.id == c.id }.name; line = if (n.isBlank()) "No name for now, then." else if (was.isBlank()) "$n. That suits it." else "$was is $n now." }
      Box(Modifier.fillMaxWidth().border(2.dp, s.ink, RoundedCornerShape(8.dp)).padding(horizontal = 14.dp)) { Field(edit!!, { edit = it.take(40) }, "A name for it", s, Modifier.fillMaxWidth()) { save() } }
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Btn("Save", s, Modifier.weight(1f), fill = true) { save() }; Btn("Cancel", s, Modifier.weight(1f)) { edit = null } }
      return }
    if (c != null && sure) { BasicText("Take ${c.name.ifBlank { "this shape" }} out of our sky?", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, s.t(20, 800, lh = 1.22f))
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Btn("Yes, take it out", s, Modifier.weight(1f), fill = true) { Kept.unshape(c.id); chosen = null; sure = false; line = "It's just stars again." }; Btn("Keep it", s, Modifier.weight(1f)) { sure = false } }
      return }
    if (c != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Btn("Rename", s, Modifier.weight(1f)) { edit = c.name }; Btn("Take it out", s, Modifier.weight(1f)) { sure = true } }
    if (Kept.shapes.isNotEmpty()) { BasicText("Our shapes", style = s.t(15, 700))
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { Kept.shapes.asReversed().forEach { x -> Chip(x.name.ifBlank { "No name yet" }, x.id == chosen, s) { find(x) } } } }
    BasicText("Join some stars for me", Modifier.clickable(role = Role.Button) { auto() }.heightIn(min = 48.dp).wrapContentHeight(), s.t(16, 700)) }
}
