package com.arbos.pip

import com.arbos.pip.LifeRules.Kind
import kotlin.math.*

/*
 * His four scenes, made only of his face and his square lights (Life.kt plays them, LifeRules.kt says when).
 * What each should feel like:
 * - Pebbles: you walk in on a small private game; he is caught, a little embarrassed, and glad you came.
 * - Lenses: quiet diligence; his own eyes become lenses and he scans for the thing he is watching for you.
 * - Reading: absorbed and cosy; he peeks over an open book and the lines light up as his eyes pass along them.
 * - Goodnight: a soft wind-down; he yawns, his eyes grow heavy and close, the lights dim, one small Z.
 *   The morning after: lights come up, a big stretch and a double blink, glad to see you.
 * Every scene is a function of the seconds since it began, so it can be tested, paused and drawn as a strip.
 * One thing moves at a time; each has anticipation, weight, follow-through and an ending. Reduced motion shows one
 * chosen frame of it, still, and leaves without moving.
 */

/** A sound at a moment of a scene: one of his own short beeps, by name (Life.kt plays it). */
data class Cue(val at: Float, val sound: String, val vol: Float = 1f, val rate: Float = 1f)

private fun sat(v: Float) = v.coerceIn(0f, 1f)
private fun seg(s: Float, a: Float, b: Float) = sat((s - a) / (b - a))
private fun smooth(u: Float) = u * u * (3 - 2 * u)
private fun outCubic(u: Float) = 1 - (1 - u).pow(3)
private fun inCubic(u: Float) = u * u * u
private fun outBack(u: Float) = 1 + 2.4f * (u - 1).pow(3) + 1.4f * (u - 1).pow(2)
/** His own dissolve: the lights of a picture come and go one by one, in a fixed random order [r]. */
private fun dissolve(k: Float, r: Float) = sat(k * 1.7f - r * .7f)
/** A face at [s] from timed key faces: each held until the next one's time, then eased over [blend] seconds. */
private fun keys(s: Float, vararg k: Pair<Float, Pose>, blend: Float = .25f): Pose {
  var p = k[0].second
  for (n in 1 until k.size) { val (t, q) = k[n]; if (s <= t - blend) break; p = p.toward(q, smooth(seg(s, t - blend, t))) }
  return p }
/** A rounded box of half size [w] by [h] centred at 0 (corners of radius [r]): its coverage of a light, 0 to 1. */
private fun box(x: Float, y: Float, w: Float, h: Float, r: Float): Float {
  val dx = abs(x) - w + r; val dy = abs(y) - h + r
  return sat(.55f - (hypot(max(dx, 0f), max(dy, 0f)) + min(max(dx, dy), 0f) - r)) }

abstract class Scene(val kind: Kind, val calm: Boolean) {
  /** Seconds it lasts by itself; infinite for one that lasts until something ends it. */
  abstract val length: Float
  /** When its one line shows. */
  open val lineAt = 0f
  /** Seconds it takes to leave once something ends it: under half a second, and at once in reduced motion. */
  open val exit get() = if (calm) .05f else .4f
  /** You walk in on him already doing it: his face starts at the first pose instead of moving there. */
  open val snap = false
  open val cues: List<Cue> get() = emptyList()
  /** The face to aim for at [s] seconds, or null to give him back his own. */
  abstract fun pose(s: Float): Pose?
  /** Called once a frame before [light]. */
  open fun frame(s: Float) {}
  /** One light at (i, j): [f] is his face there, [r] a fixed random number of that light. */
  open fun light(i: Int, j: Int, s: Float, f: Float, r: Float): Float = f
  /** Whether [light] draws anything of its own just now. */
  open fun draws(s: Float) = false
  /** How bright all his lights are, 0 to 1. */
  open fun dim(s: Float) = 1f
  /** Set by [light]: how much of his background air may show at that light (1 all, 0 none). */
  var airHere = 1f; protected set
  /** Whether his background air should rest while it plays (the thinking row and the like). */
  open val hush = false
  var endAt = -1f; private set
  /** Something the person did, or the work, ends it now. */
  fun end(s: Float) { if (endAt < 0) endAt = s }
  fun leaving(s: Float) = if (endAt < 0) 0f else if (s >= endAt + exit) 1f else sat((s - endAt) / exit)
  fun over(s: Float) = endAt >= 0 && s >= endAt + exit || s >= length
  /** One frame to show still in reduced motion. */
  protected fun still(s: Float, at: Float) = if (calm) at else s
}

/** Stacking pebbles of light: four separate stones, each smaller than the one below, with a little dark around each.
 *  He places them one at a time, his eyes on the one he is lowering; it settles with weight and the pile gives a little.
 *  Then he notices you, the top stone wobbles, and it holds ([held]) or tips off and tumbles out of his lights. The pile
 *  stands beside his face, as in the approved drawing (a low pile under his chin was tried and dropped: it crowded his
 *  mouth and its stones were too thin to read). [walkIn]: the app was just opened, so he is already at it: the bottom
 *  stone is down and his face is already turned to the pile. */
class Pebbles(calm: Boolean, val held: Boolean, val walkIn: Boolean = true) : Scene(Kind.PEBBLES, calm) {
  // the stones, bottom to top: half widths and half heights in lights, how far each sits off the middle, and its tilt
  private val a = floatArrayOf(5.6f, 4.3f, 3.1f, 2f)
  private val b = floatArrayOf(1.75f, 1.6f, 1.45f, 1.3f)
  private val off = floatArrayOf(0f, -.35f, .3f, .8f); private val lean0 = floatArrayOf(0f, .03f, -.04f, .13f)
  private val gap = 1.15f
  private val pileX = 29.3f; private val floor = 26.4f
  private val fx = -5f; private val fy = 0f
  /** Where each stone rests, its centre. */
  private val restY = FloatArray(4).also { y -> var e = floor; for (k in 0..3) { y[k] = e - b[k]; e = y[k] - b[k] - gap } }
  /** When each stone touches down. The top one is lowered more carefully. */
  private val land = floatArrayOf(0f, 1.25f, 2.55f, 4.05f)
  private val drop = floatArrayOf(.5f, .5f, .5f, .8f)
  private val lift = 4.2f
  private val sway = .94f   // the wobble, a little under once a second: slow enough to watch, never a flicker

  override val length get() = if (calm) 4.5f else leaveAt + 1.05f
  override val lineAt get() = if (calm) 0f else if (held) 6.55f else impact + .55f
  override val snap get() = walkIn
  override val cues get() = if (calm) emptyList() else
    (1..3).map { Cue(land[it], "life_pebble", .55f + .15f * it, .92f + .1f * it) } + listOf(Cue(4.5f, "life_oh"), Cue(5f, "life_wobble", .7f)) +
    if (held) listOf(Cue(6.3f, "life_pebble", .4f, 1.45f), Cue(6.5f, "life_held")) else listOf(Cue(TIP + .05f, "life_wobble", .8f, 1.25f), Cue(impact, "life_tumble"), Cue(impact + .7f, "sig_shy", .8f))
  /** When the pile starts going back into his air. */
  private val leaveAt get() = if (held) 7.25f else impact + 1.35f

  // each stone this frame: centre, tilt, squash; worked out once a frame, not once a light
  private val cx = FloatArray(4); private val cy = FloatArray(4); private val turn = FloatArray(4); private val sq = FloatArray(4) { 1f }; private val seen = FloatArray(4)
  private var at = Float.NaN
  /** How far the top stone rocks once he stops watching it: growing, then dying away or tipping it over. */
  private fun wobble(q: Float): Float { val u = q - 5f; if (u <= 0f) return 0f
    val amp = if (held) .2f * seg(q, 5f, 5.35f) * (1 - smooth(seg(q, 5.6f, 6.3f))) else .1f + .16f * seg(q, 5f, TIP)
    return -amp * sin(2 * PI.toFloat() * sway * u) }
  /** Where stone [k] is at [q] while it arrives: gathered out of the air above its place, a small lift, then lowered. */
  private fun arriving(k: Int, q: Float): Float { val l = land[k]; val d = drop[k]; val hover = restY[k] - lift
    return when { q < l - d - .14f -> hover + .12f * sin(q * 4.2f); q < l - d -> hover - .35f * smooth(seg(q, l - d - .14f, l - d))
      else -> { val u = seg(q, l - d, l); hover - .35f + (restY[k] - hover + .35f) * (u * u * (3 - 2 * u) * .4f + u * u * .6f) } } }
  override fun frame(s: Float) { if (s == at) return; at = s; val q = still(s, if (held) 6.6f else impact + 1.1f)
    for (k in 0..3) { cx[k] = pileX + off[k]; turn[k] = lean0[k]; sq[k] = 1f
      cy[k] = if (q < land[k]) arriving(k, q) else restY[k]
      // how much of it shows: the bottom one is there when you come in; the others gather out of the air
      seen[k] = if (k == 0) (if (walkIn) 1f else seg(q, 0f, .5f)) else seg(q, land[k] - drop[k] - .6f, land[k] - drop[k] - .2f) }
    // weight: the stone just placed squashes a little, and the ones under it give and come back
    for (k in 1..3) { val u = q - land[k]; if (u in 0f..0.32f) { val c = sin(PI.toFloat() * u / .32f); sq[k] = 1 + .14f * c
      for (m in 0 until k) cy[m] += .28f * c * (m + 1f) / k } }
    // the top stone rocks on the one below it; the one below follows a little
    val w = wobble(q); if (held || q < TIP) { turn[3] += w; cx[3] += b[3] * sin(w) * 1.1f; turn[2] += .25f * w }
    else fall(q) }

  private var landing = -1f
  /** When the falling stone has gone out past the edge of his lights. */
  private val impact: Float by lazy { if (held) 6f else { fall(9f, true); landing } }
  /** It tips over its right corner, hops off the pile and tumbles out past the edge of his lights, clear of the others. */
  private fun fall(q: Float, measure: Boolean = false) { val pw = a[3]; val ph = b[3]
    val a0 = lean0[3] + wobble(TIP); val x0 = pileX + off[3] + b[3] * sin(wobble(TIP)) * 1.1f; val y0 = restY[3]
    // the corner it turns on
    val px = x0 + pw * cos(a0) - ph * sin(a0); val py = y0 + pw * sin(a0) + ph * cos(a0)
    fun tipped(u: Float): Triple<Float, Float, Float> { val t = a0 + (.8f - a0) * u * u; return Triple(px - pw * cos(t) + ph * sin(t), py - pw * sin(t) - ph * cos(t), t) }
    var r = tipped(seg(q, TIP, TIP + .3f)); var x = r.first; var y = r.second; var t = r.third
    if (q >= TIP + .3f || measure) { r = tipped(1f); x = r.first; y = r.second; t = r.third; var vx = 9f; var vy = -3f; var c = TIP + .3f; landing = -1f
      while (c < q) { val dt = min(1 / 120f, q - c); vy += 45f * dt; x += vx * dt; y += vy * dt; t += 3.2f * dt; c += dt
        if (landing < 0 && x - pw > COLS + .3f) { landing = c; if (measure) return } } }
    cx[3] = x; cy[3] = y; turn[3] = t }

  /** How much the pile shows now: it goes back into his air once he comes back to you, or at once when you do something. */
  private fun gone(s: Float, r: Float) = if (calm) (if (endAt >= 0) 0f else 1f) else dissolve(1 - seg(s, leaveAt, leaveAt + .7f), r) * dissolve(1 - leaving(s), r)
  override fun draws(s: Float) = (calm || s < leaveAt + .72f) && leaving(s) < 1f
  override fun light(i: Int, j: Int, s: Float, f: Float, r: Float): Float { airHere = 1f; if (!draws(s)) return f
    frame(s); var v = 0f; var near = 9f; val g = gone(s, r)
    for (k in 0..3) { val dx = i - cx[k]; val dy = j - cy[k]; if (abs(dx) > a[k] + 2.6f || abs(dy) > a[k] + 2.6f) continue
      val c = cos(turn[k]); val sn = sin(turn[k]); val x = (dx * c + dy * sn) / sq[k]; val y = (-dx * sn + dy * c) * sq[k]
      // an ellipse, measured in lights from its edge
      val u = x / a[k]; val w = y / b[k]; val d = sqrt(u * u + w * w); val gr = sqrt(u * u / (a[k] * a[k]) + w * w / (b[k] * b[k])) / max(d, 1e-3f)
      val e = (d - 1) / max(gr, 1e-3f); val m = seen[k] * g
      // the stone gathers light by light out of the air, in his own dissolve
      val sh = if (m >= 1f) 1f else dissolve(m, r)
      v = max(v, sat(.55f - e) * sh); near = min(near, e + (1 - sh) * 3f) }
    // the background air keeps a little dark around each stone, so the four read apart
    airHere = sat((near - .5f) / 1.4f)
    return max(f, v) }

  override fun pose(s: Float): Pose? { if (s >= length) return null; val q = still(s, if (held) 6.6f else impact + 1.1f)
    frame(s)
    // his eyes on the stone he is placing, or on the top one
    val k = (1..3).firstOrNull { q < land[it] + .15f } ?: 3
    val gx = cx[k] - (17.5f + fx); val gy = cy[k] - (13f + fy - 2.5f)
    val lx = (gx * .3f).coerceIn(-2.4f, 2.4f); val ly = (gy * .28f).coerceIn(-2.2f, 2.2f)
    val work = Pose(x = fx, y = fy, lx = lx, ly = ly, lid = .24f, mw = 1.5f, curve = .3f, mx = .9f, brow = .6f, bL = -.2f, bR = -.2f, w = 2.3f)
    val pleased = work.copy(lid = .1f, curve = 1.2f, mw = 2.2f, mx = .5f)
    val caught = Pose(x = fx, y = fy, ly = -.4f, lx = -.4f, hL = 4.1f, hR = 4.1f, w = 2.6f, mw = 1.4f, curve = 0f, open = .75f, brow = 1f, bL = 1.3f, bR = 1.3f)
    val worried = Pose(x = fx, y = fy, lx = lx, ly = ly, hL = 3.8f, hR = 3.8f, mw = 1.6f, curve = -.2f, open = .3f, brow = 1f, bL = 1f, bR = .3f)
    val proud = Pose(x = fx, y = fy - .7f * sin(PI.toFloat() * seg(q, 6.45f, 6.8f)), lid = .12f, mw = 4.4f, curve = 2f, brow = .5f, bL = .4f, bR = .4f)
    val wince = Pose(x = fx, y = fy, lx = 2.4f, ly = 1.4f, hL = .9f, hR = .9f, mw = 2.4f, curve = -.6f, brow = 1f, bL = -.4f, bR = -.4f)
    val sheepish = Pose(x = fx, y = fy, lx = -.6f, ly = .4f, tilt = .07f, lid = .18f, mw = 3f, curve = 1.1f, mx = -.4f, brow = .8f, bL = .5f, bR = .9f)
    val after = if (held) proud else sheepish
    val story = if (held) keys(q, 0f to work, land[3] + .1f to work, land[3] + .35f to pleased, 4.55f to caught, 5.1f to worried, 6.4f to proud, blend = .2f)
      else keys(q, 0f to work, land[3] + .1f to work, land[3] + .35f to pleased, 4.55f to caught, 5.1f to worried, impact + .05f to wince, impact + .75f to sheepish, blend = .2f)
    // and back to you: a small lean the other way first, then the glide home
    val lean = after.copy(x = fx - .8f); val e = leaveAt
    return when { q < e -> story; q < e + .15f -> after.toward(lean, smooth(seg(q, e, e + .15f))); else -> lean.toward(Pose(), outCubic(seg(q, e + .15f, e + 1.05f))) } }
  companion object { const val TIP = 5.8f }
}

/** Keeping an eye out: his eyes close, open again as two lenses with a bridge, the pupils search slowly left and right
 *  and focus twice, and the lenses turn back into eyes. The lenses stay where his eyes are; only the pupils move (a
 *  version where the lenses panned left and right as well was tried and dropped: two things moved at once, it pushed
 *  the big lenses to the edge of his lights and read as restless rather than diligent). */
class Lenses(calm: Boolean) : Scene(Kind.LENSES, calm) {
  override val length get() = if (calm) 4f else 6.6f
  override val lineAt get() = if (calm) 0f else 1f
  override val cues get() = if (calm) emptyList() else listOf(Cue(.5f, "life_lens"), Cue(2f, "life_focus", .6f), Cue(3.5f, "life_focus", .6f, 1.12f), Cue(5.75f, "life_lens", .6f, .75f))
  override fun pose(s: Float): Pose? { if (s >= length) return null
    val lens = Pose(lens = 1f, mw = 1.8f, curve = .3f)
    if (calm) return lens.copy(px = 1.44f, py = -0.45f)
    val open = Pose(); val shut = Pose(hL = .42f, hR = .42f, mw = 2.2f, curve = .6f)
    val look = keys(s, 1f to lens, 1.6f to lens.copy(px = -2.08f, py = -0.6f), 2.25f to lens.copy(px = -2.08f, py = -0.6f, w = 2.15f), 2.5f to lens.copy(px = -2.08f, py = -0.6f), 3.2f to lens.copy(px = 1.92f, py = -0.9f),
        3.75f to lens.copy(px = 1.92f, py = -0.9f, w = 2.15f), 4f to lens.copy(px = 1.92f, py = -0.9f), 4.5f to lens.copy(px = 0.96f, py = 1.05f), 5.4f to lens, blend = .35f)
    return when { s < .45f -> open.toward(shut, smooth(seg(s, 0f, .45f)))
      s < 1f -> shut.copy(lens = 1f).toward(lens, smooth(seg(s, .5f, 1f)))
      s < 5.7f -> look
      s < 6.05f -> lens.toward(lens.copy(hL = .42f, hR = .42f), smooth(seg(s, 5.7f, 6.05f)))
      else -> shut.toward(open, smooth(seg(s, 6.1f, 6.5f))) } }
}

/** Reading what they gave him: an open book rises, he peeks over it, and each line lights up as his eyes pass along it.
 *  [lines]: the length (0 to 1) of each line of their document, top to bottom, so a short note is a short read. */
class Reading(calm: Boolean, lines: List<Float>) : Scene(Kind.READING, calm) {
  private val all = lines.map { it.coerceIn(.2f, 1f) }.ifEmpty { listOf(1f, .9f, 1f, .75f, 1f, .95f, .55f) }
  override val length = Float.POSITIVE_INFINITY
  override val lineAt get() = if (calm) 0f else 1.1f
  override val hush = true
  override val exit get() = if (calm) .05f else .45f
  override val cues get() = if (calm) emptyList() else listOf(Cue(.05f, "life_page", .7f)) + turns.map { Cue(it, "life_page", .8f, 1.1f) }
  private val start = 1.25f
  /** Seconds for one line and the glance back to the next. */
  private fun dur(len: Float) = .3f + len * .95f
  /** Both pages are always full: the lines of their document run on round to fill the second page before a turn. */
  private val spreads = (0 until (all.size + 13) / 14).map { n -> List(14) { all[(n * 14 + it) % all.size] } }
  private val turnLen = .9f
  /** When each spread starts and when the page turns after it, repeating the document while he still thinks. */
  private val plan: List<Float>; private val turns: List<Float>
  init { val p = mutableListOf<Float>(); val tt = mutableListOf<Float>(); var t = start
    for (round in 0 until 6) for (sp in spreads) { p += t; t += sp.sumOf { dur(it).toDouble() }.toFloat(); tt += t; t += turnLen }
    plan = p; turns = tt }
  // this frame: which spread, which line, how far along it
  private var at = Float.NaN; private var spread = 0; private var line = -1; private var cursor = 0f; private var turning = -1f
  override fun frame(s: Float) { if (s == at) return; at = s; val q = if (calm) start + dur(spreads[0][0]) + dur(spreads[0].getOrElse(1) { 1f }) + .4f else s
    val n = plan.indexOfLast { it <= q }.coerceAtLeast(0); spread = n; val lens = spreads[n % spreads.size]; turning = -1f
    if (q < start) { line = -1; cursor = 0f; return }
    if (q >= turns[n]) { line = lens.size; cursor = 0f; turning = seg(q, turns[n], turns[n] + turnLen); return }
    var t = plan[n]; line = lens.size; cursor = 0f
    for ((k, l) in lens.withIndex()) { val d = dur(l); if (q < t + d) { line = k; cursor = sat((q - t) / (d - .3f)); return }; t += d } }
  private fun rise(s: Float) = if (calm) (if (endAt >= 0) 17f else 0f) else 17f * (1 - outBack(seg(s, 0f, .6f))) + 17f * inCubic(leaving(s))
  private fun top(i: Int) = if (abs(i - 17.5f) > 8.5f) 11 else 10
  private fun row(k: Int) = 13 + 2 * (k % 7); private fun x0(k: Int) = if (k < 7) 5 else 20
  override fun draws(s: Float) = leaving(s) < 1f
  override fun light(i: Int, j: Int, s: Float, f: Float, r: Float): Float { if (!draws(s)) return f
    frame(s); val y = j - rise(s).roundToInt(); if (i < 3 || i > 32 || y < top(i)) return f
    // the outline: two pages and the spine, open towards you, bulging up at the middle
    if (i == 3 || i == 32 || y == top(i) || i == 17 || i == 18) return 1f
    val lens = spreads[spread % spreads.size]
    // a page turning over: a bright edge travelling from the right page to the left
    if (turning >= 0f) { val e = 31f - 27f * smooth(turning); if (abs(i - e) < .6f) return 1f; if (i > e && i >= 19) return 0f }
    // the line of the page this light is on: seven to a page, a light between them
    if ((y - 13) % 2 != 0 || y < 13) return 0f
    val k = (if (i >= 19) 7 else 0) + (y - 13) / 2; if (k >= lens.size || (y - 13) / 2 >= 7) return 0f
    val a = x0(k); val n = (lens[k] * 11).roundToInt().coerceAtLeast(2); if (i !in a until a + n) return 0f
    val read = k < line || turning >= 0f || k == line && i - a < cursor * n
    return if (read) 1f else .42f }
  override fun pose(s: Float): Pose? { if (endAt >= 0) return null; frame(s)
    val peek = Pose(y = -4.6f, ly = 1.2f, lx = -2.4f, hL = 2.9f, hR = 2.9f, brow = 1f, bL = .5f, bR = .5f, mw = 1.6f, curve = .4f)
    val lens = spreads[spread % spreads.size]
    val k = line.coerceIn(0, lens.size - 1); val a = x0(k); val cx = if (line < 0) 5f else if (line >= lens.size) (if (turning >= 0f) 31f - 27f * smooth(turning) else 31f) else a + cursor * lens[k] * 11
    val reading = peek.copy(lx = ((cx - 17.5f) * .3f).coerceIn(-4.2f, 4.2f), ly = .9f + .23f * (k % 7))
    if (calm) return reading
    return when { s < .55f -> Pose(y = .6f * seg(s, .3f, .55f)); s < 1.1f -> Pose(y = .6f).toward(peek, outBack(seg(s, .55f, 1.1f))); s < start -> peek; else -> reading } }
}

/** Goodnight: a yawn, heavy eyes that catch once and close, the lights dim, and one small Z rises. Then he sleeps. */
class Goodnight(calm: Boolean) : Scene(Kind.GOODNIGHT, calm) {
  override val length get() = if (calm) 3f else 5.6f
  override val lineAt get() = if (calm) 0f else 2.95f
  override val cues get() = if (calm) emptyList() else listOf(Cue(.1f, "sig_yawn", .7f), Cue(4.1f, "life_night"))
  override fun pose(s: Float): Pose? { if (s >= length) return null; if (calm) return asleep
    return keys(s, 0f to Pose(), .6f to Pose(open = 2.6f, mw = 2.4f, curve = 0f, lid = .55f, hL = 2.6f, hR = 2.6f, y = -.8f, brow = 1f, bL = .6f, bR = .6f), .95f to Pose(open = 2.6f, mw = 2.4f, curve = 0f, lid = .55f, hL = 2.6f, hR = 2.6f, y = -.8f, brow = 1f, bL = .6f, bR = .6f),
      1.35f to Pose(lid = .3f, mw = 2.4f, curve = .8f, y = .4f), 2.2f to Pose(lid = .66f, mw = 2f, curve = .7f, y = .8f, ly = .5f), 2.45f to Pose(lid = .4f, hL = 3.1f, hR = 3.1f, mw = 2f, curve = .6f, y = .6f), 2.95f to asleep, blend = .4f) }
  override fun dim(s: Float) = if (calm) DIM else 1 - (1 - DIM) * smooth(seg(s, 2.95f, 4.1f))
  private fun zAt(s: Float) = if (calm) .5f else seg(s, 4.1f, 5.6f)
  override fun draws(s: Float) = calm || s in 4.1f..5.6f
  override fun light(i: Int, j: Int, s: Float, f: Float, r: Float): Float { if (!draws(s) || leaving(s) >= 1f) return f
    // it drifts up between the lights, shared by its neighbours, so no light blinks on and off as it passes
    val p = zAt(s); val u = i - (25.5f + 2.5f * p); val v = j - (8.5f - 4.5f * p); if (u < -1 || u > 4 || v < -1 || v > 4) return f
    fun z(a: Int, b: Int) = if (a in 0..3 && b in 0..3 && (b == 0 || b == 3 || a == 3 - b)) 1f else 0f
    val a0 = floor(u).toInt(); val b0 = floor(v).toInt(); val wa = u - a0; val wb = v - b0
    val c = z(a0, b0) * (1 - wa) * (1 - wb) + z(a0 + 1, b0) * wa * (1 - wb) + z(a0, b0 + 1) * (1 - wa) * wb + z(a0 + 1, b0 + 1) * wa * wb
    return max(f, c * (if (calm) 1f else sin(PI.toFloat() * p)) * (1 - leaving(s))) }
  companion object { const val DIM = .42f; val asleep = Pose(hL = .42f, hR = .42f, w = 2.6f, ly = .6f, mw = 1.4f, curve = .6f, y = 1.2f, tilt = .05f) }
}

/** The morning after a goodnight: the lights come up, a slow wide squeeze, tall eyes, a tiny shake, a double blink, a smile. */
class Morning(calm: Boolean) : Scene(Kind.MORNING, calm) {
  override val length get() = if (calm) 2.5f else 4.9f
  override val lineAt get() = if (calm) 0f else 3.75f
  override val snap get() = !calm
  override val cues get() = if (calm) emptyList() else listOf(Cue(.95f, "life_stretch"), Cue(3.6f, "sig_wake", .6f))
  override fun pose(s: Float): Pose? { if (s >= length) return null; val smile = Pose(mw = 4.4f, curve = 1.9f, lid = .08f)
    // reduced motion: one still of him bright-eyed, just up, eyes tall and brows raised, smiling
    if (calm) return Pose(hL = 4.3f, hR = 4.3f, w = 2.2f, mw = 4.2f, curve = 1.8f, brow = 1f, bL = 1f, bR = 1f)
    val asleep = Goodnight.asleep
    // the squeeze: eyes pressed wide and flat, mouth stretched, sinking a little; held, trembling slightly with effort
    val squeeze = Pose(y = 1.5f, hL = 1.5f, hR = 1.5f, w = 3.45f, mw = 4.8f, curve = -.15f, open = .45f, lid = .1f, brow = 1f, bL = -.5f, bR = -.5f)
    val tall = Pose(y = -1.9f, hL = 4.7f, hR = 4.7f, w = 1.95f, open = 1.3f, mw = 1.9f, curve = 0f, brow = 1f, bL = 1.4f, bR = 1.4f)
    var p = keys(s, 0f to asleep, .85f to asleep, 1.75f to squeeze, 2.05f to squeeze.copy(w = 3.55f, hL = 1.4f, hR = 1.4f), 2.65f to tall, 3.25f to tall, 3.55f to Pose(curve = 1.4f), 4.3f to smile, blend = .55f)
    // a tiny shake as he comes up out of it, dying away
    if (s in 2.65f..3.2f) { val u = s - 2.65f; p = p.copy(x = .32f * sin(2 * PI.toFloat() * 4.5f * u) * (1 - u / .55f)) }
    val blink = s in 3.6f..3.72f || s in 3.88f..4f
    return if (blink) p.copy(hL = .42f, hR = .42f) else p }
  override fun dim(s: Float) = if (calm) 1f else Goodnight.DIM + (1 - Goodnight.DIM) * smooth(seg(s, .15f, .9f))
}
