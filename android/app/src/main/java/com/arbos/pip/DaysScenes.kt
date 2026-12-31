package com.arbos.pip

import com.arbos.pip.LifeRules.Kind
import kotlin.math.*

/*
 * The scenes of his own days (Days.kt, DaysStory.kt), made only of his face and his square lights, by the same rules as
 * LifeScenes.kt: one thing moves at a time, each has anticipation and an ending, nothing flashes, reduced motion is one
 * still that tells the same story, and anything the person does ends it in under half a second.
 * What each should feel like:
 * - The odd light: a small private mystery. He is intrigued, a little suspicious, then delighted, then sheepish.
 * - Winking: earnest effort, comic failure, and pride he tries to hide.
 * - Humming: absorbed. Notes rise out of the corner of his mouth like bubbles, higher for higher notes.
 * - Counting: diligent, then lost. His eyes run along a row of his own lights, which light up as he counts.
 * - The top row: nervous courage. He rises towards the edge of his box and peeks over.
 * - The word jar: a collector's quiet pleasure. A word drops out of his mouth into the jar.
 * - Writing his name: concentration. His name is drawn beside him, light by light, his eyes on the pen.
 * - Discovering you (the first minute): busy with something, then he sees you, and is glad.
 */

// the same small easing maths as LifeScenes.kt (kept private there, so each file has its own copy)
private fun sat(v: Float) = v.coerceIn(0f, 1f)
private fun seg(s: Float, a: Float, b: Float) = sat((s - a) / (b - a))
private fun smooth(u: Float) = u * u * (3 - 2 * u)
private fun outCubic(u: Float) = 1 - (1 - u).pow(3)
private fun dissolve(k: Float, r: Float) = sat(k * 1.7f - r * .7f)
private fun keys(s: Float, vararg k: Pair<Float, Pose>, blend: Float = .25f): Pose {
  var p = k[0].second
  for (n in 1 until k.size) { val (t, q) = k[n]; if (s <= t - blend) break; p = p.toward(q, smooth(seg(s, t - blend, t))) }
  return p }
private fun box(x: Float, y: Float, w: Float, h: Float, r: Float): Float {
  val dx = abs(x) - w + r; val dy = abs(y) - h + r
  return sat(.55f - (hypot(max(dx, 0f), max(dy, 0f)) + min(max(dx, dy), 0f) - r)) }

/** Lights at fixed places, drawn light by light: [cells] as (i, j) in drawing order. */
private class Marks(val cells: List<Pair<Int, Int>>) {
  fun at(i: Int, j: Int) = cells.indexOf(i to j)
  companion object {
    /** A small bitmap ("#" on) at column [x], row [y]: its lights row by row, or stroke by stroke when [order] is given. */
    fun of(x: Int, y: Int, rows: List<String>, order: List<Pair<Int, Int>>? = null): Marks {
      val on = rows.flatMapIndexed { j, r -> r.mapIndexedNotNull { i, c -> if (c == '#') (x + i to y + j) else null } }
      return Marks(order?.map { (i, j) -> x + i to y + j }?.filter { it in on }?.let { o -> o + on.filter { it !in o } } ?: on) } }
}

private val P = listOf("###.", "#..#", "#..#", "###.", "#...", "#...", "#...")
// the strokes of a P: down the stem, then round the bowl
private val P_ORDER = (0..6).map { 0 to it } + listOf(1 to 0, 2 to 0, 3 to 1, 3 to 2, 2 to 3, 1 to 3)
private val P_BACK = P.map { it.reversed() }
private val P_BACK_ORDER = (0..6).map { 3 to it } + listOf(2 to 0, 1 to 0, 0 to 1, 0 to 2, 1 to 3, 2 to 3)
private val I = listOf("###", ".#.", ".#.", ".#.", ".#.", ".#.", "###")
private val I_ORDER = listOf(0 to 0, 1 to 0, 2 to 0) + (1..5).map { 1 to it } + listOf(0 to 6, 1 to 6, 2 to 6)
private val DIGITS = mapOf('9' to listOf("###", "#.#", "###", "..#", "###"), '7' to listOf("###", "..#", ".#.", ".#.", ".#."), '2' to listOf("###", "..#", "###", "#..", "###"))

/** A scene of his days: it always ends on his own face, gliding home over its last moments. */
abstract class DayScene(calm: Boolean) : Scene(Kind.DAYS, calm) {
  abstract fun story(s: Float): Pose?
  final override fun pose(s: Float): Pose? { if (s >= length) return null; val p = story(s) ?: return null
    return if (calm) p else p.toward(Pose(), smooth(seg(s, length - .7f, length - .05f))) }
}

/** The light in the corner of his box that he didn't make: one light with a little dark round it (a 2 by 2 spark was
 *  tried beside it and dropped: it read as heavier than anything else in his box and was no longer "one light"). [v]: notice, twice, once, reply, closer, mirror or keep. */
class DayLight(calm: Boolean, val v: String) : DayScene(calm) {
  private val near = v in setOf("closer", "mirror", "keep")
  private val lx0 = if (near) 6 else 3; private val ly0 = if (near) 22 else 23
  override val length get() = if (calm) 4f else when (v) { "notice" -> 5.4f; "twice" -> 5.4f; "once" -> 4.8f; "reply" -> 6f; "mirror" -> 6.6f; "keep" -> 3.6f; else -> 4.6f }
  override val lineAt get() = if (calm) 0f else when (v) { "notice" -> 3f; "twice" -> 3.2f; "once" -> 2.9f; "reply" -> 4f; "mirror" -> 4.1f; else -> 2.4f }
  override val snap get() = v != "notice"
  override val cues get() = if (calm) emptyList() else when (v) {
    "notice" -> listOf(Cue(1.75f, "life_oh", .7f, 1.1f)); "twice" -> listOf(Cue(1.2f, "life_focus", .4f, 1.3f), Cue(2.2f, "life_focus", .4f, 1.3f), Cue(3f, "sig_look", .6f))
    "once" -> listOf(Cue(1.2f, "life_focus", .4f, 1.3f)); "reply" -> listOf(Cue(1.95f, "life_focus", .45f, 1.35f), Cue(3.45f, "life_focus", .45f, 1.35f), Cue(3.8f, "sig_wow", .7f))
    "closer" -> listOf(Cue(1.3f, "life_oh", .5f, .9f)); "mirror" -> listOf(Cue(3.1f, "life_oh", .7f), Cue(3.7f, "sig_shy", .7f)); else -> emptyList() }
  /** How bright the corner light is: it gathers out of the air the first time, and blinks off now and then, slowly. */
  private fun glow(s: Float): Float { if (calm) return 1f
    val off = when (v) { "twice" -> listOf(1.2f, 2.2f); "once" -> listOf(1.2f); "reply" -> listOf(1.95f, 3.45f); "mirror" -> listOf(1.5f, 2.5f); else -> emptyList() }
    var g = if (v == "notice") smooth(seg(s, .3f, 1.1f)) else 1f
    for (o in off) g *= 1 - smooth(seg(s, o, o + .12f)) * (1 - smooth(seg(s, o + .3f, o + .42f)))
    return g * (1 - leaving(s)) }
  override fun draws(s: Float) = leaving(s) < 1f
  override fun light(i: Int, j: Int, s: Float, f: Float, r: Float): Float { airHere = 1f; if (!draws(s)) return f
    val d = max(abs(i - lx0), abs(j - ly0)); if (d > 2) return f
    // a small dark ring round it, so one light reads as a light of its own and not as his air
    val g = glow(s); airHere = if (d == 0) 0f else 1 - .85f * (if (v == "notice") smooth(seg(s, .3f, 1.1f)) else 1f) * (1 - leaving(s))
    return if (d == 0) max(f, g) else f }
  override fun story(s: Float): Pose? {
    val look = Pose(lx = -2.4f, ly = 2f, x = -.6f, y = .4f)
    if (calm) return when (v) { "reply" -> look.copy(mw = 4.2f, curve = 1.9f, brow = 1f, bL = .8f, bR = .8f); "mirror" -> look.copy(lx = -1.2f, tilt = .07f, mw = 3f, curve = 1.1f, brow = .8f, bL = .5f, bR = .9f)
      "closer" -> look.copy(lid = .3f, mw = 1.8f, curve = 0f, mx = -.6f, x = .8f); "once" -> look.copy(brow = 1f, bL = 1.1f, bR = .2f, mw = 1.6f, curve = .4f, mx = .6f); else -> look.copy(hL = 4f, hR = 4f, brow = 1f, bL = 1f, bR = 1f, open = .5f, mw = 1.4f, curve = 0f) }
    val tall = look.copy(hL = 4.2f, hR = 4.2f, brow = 1f, bL = 1.2f, bR = 1.2f, open = .55f, mw = 1.4f, curve = 0f)
    val lean = tall.copy(x = -1.6f, y = .9f, hL = 3.8f, hR = 3.8f)
    val puzzled = lean.copy(tilt = -.08f, bL = 1.3f, bR = .2f, open = 0f, mw = 1.6f, curve = .2f, mx = .5f)
    val toYou = Pose(brow = 1f, bL = .9f, bR = .9f, mw = 2.6f, curve = 1f)
    return when (v) {
      // he is just himself; the light gathers in the corner; his eyes go to it, away, back (a double take), he leans in
      "notice" -> keys(s, 0f to Pose(), 1.05f to look, 1.4f to Pose(lx = -.4f), 1.75f to tall, 2.3f to lean, 3.4f to puzzled, 4.6f to puzzled.copy(x = -.6f, y = .4f), 5.1f to Pose(lx = -1f, ly = .8f), blend = .22f)
      // two slow blinks of the light; he nods once at each, then turns to you: two!
      "twice" -> { val nod = .5f * (sin(PI.toFloat() * seg(s, 1.3f, 1.7f)) + sin(PI.toFloat() * seg(s, 2.3f, 2.7f)))
        keys(s, 0f to look.copy(lid = .2f), .5f to look, 2.9f to look, 3.2f to toYou.copy(hL = 4f, hR = 4f, open = .6f, mw = 1.6f, curve = .2f), 4.6f to toYou, blend = .25f).let { it.copy(y = it.y + nod) } }
      "once" -> keys(s, 0f to look, 1.7f to puzzled.copy(x = -.6f, y = .4f), 2.7f to toYou.copy(mw = 3.2f, curve = 1.3f, bL = 1.1f, bR = 1.1f), 4.2f to toYou, blend = .3f)
      // he blinks on purpose; it blinks back; he freezes; again; delight
      "reply" -> { var p = keys(s, 0f to look, 2.25f to tall, 2.9f to look, 3.75f to look.copy(mw = 4.6f, curve = 2f, lid = .08f, brow = 1f, bL = .9f, bR = .9f), 5.2f to toYou.copy(mw = 4.2f, curve = 1.8f), blend = .2f)
        if (s in 1.4f..1.62f || s in 2.9f..3.12f) p = p.copy(hL = .42f, hR = .42f)
        p.copy(y = p.y - .8f * sin(PI.toFloat() * seg(s, 3.75f, 4.15f))) }
      // nearer than it was: he leans back a little and squints at it, unimpressed
      "closer" -> keys(s, 0f to look, 1.1f to look.copy(x = 1.2f, lid = .32f, mw = 1.8f, curve = 0f, mx = -.6f, brow = 1f, bL = -.3f, bR = .4f), 3.4f to look.copy(x = 1.2f, lid = .32f, mw = 1.8f, curve = 0f, mx = -.6f, brow = 1f, bL = -.3f, bR = .4f), 4.2f to Pose(lx = -.8f), blend = .3f)
      // he blinks and it blinks at the very same moment, twice; it dawns on him; sheepish
      "mirror" -> { var p = keys(s, 0f to look, 2.9f to look, 3.2f to tall, 3.75f to look.copy(lx = -1.2f, tilt = .07f, mw = 3f, curve = 1.1f, brow = .8f, bL = .5f, bR = .9f, mx = -.4f), 5.6f to look.copy(lx = -1.2f, tilt = .07f, mw = 3f, curve = 1.1f, brow = .8f, bL = .5f, bR = .9f, mx = -.4f), 6.3f to Pose(), blend = .22f)
        if (s in 1.5f..1.72f || s in 2.5f..2.72f) p = p.copy(hL = .42f, hR = .42f); p }
      else -> keys(s, 0f to Pose(), .8f to look.copy(mw = 3.4f, curve = 1.5f), 2.6f to look.copy(mw = 3.4f, curve = 1.5f), 3.3f to Pose(), blend = .35f) } }
}

/** Learning to wink. [v]: fail (both eyes go), half, dark (practising with his lights down), done. */
class DayWink(calm: Boolean, val v: String) : DayScene(calm) {
  override val length get() = if (calm) 3.5f else when (v) { "fail" -> 5.2f; "done" -> 4.8f; else -> 5f }
  override val lineAt get() = if (calm) 0f else when (v) { "fail" -> 3.5f; "half" -> 2.7f; "dark" -> 3f; else -> 2.5f }
  override val cues get() = if (calm) emptyList() else when (v) { "fail" -> listOf(Cue(1.25f, "sig_wink", .5f, .8f), Cue(2.7f, "sig_wink", .5f, .75f), Cue(3.3f, "sig_shy", .6f))
    "half" -> listOf(Cue(1.25f, "sig_wink", .55f, .95f)); "dark" -> listOf(Cue(1.6f, "sig_wink", .35f, .9f)); else -> listOf(Cue(1.25f, "sig_wink", .8f, 1.1f)) }
  override fun dim(s: Float) = if (v != "dark") 1f else if (calm) .55f else 1 - .45f * smooth(seg(s, 0f, 1f)) * (1 - smooth(seg(s, 3.8f, 4.8f)))
  override fun story(s: Float): Pose? {
    val ready = Pose(brow = 1f, bL = -.4f, bR = -.4f, mw = 1.6f, curve = .2f, y = .3f)
    val both = ready.copy(hL = .42f, hR = .42f, mw = 2.6f, curve = -.3f)
    val oops = Pose(hL = 4.1f, hR = 4.1f, brow = 1f, bL = 1.2f, bR = 1.2f, mw = 1.4f, open = .5f, curve = 0f)
    val sheepish = Pose(lx = -.6f, ly = .4f, tilt = .07f, lid = .18f, mw = 3f, curve = 1.1f, mx = -.4f, brow = .8f, bL = .5f, bR = .9f)
    val half = ready.copy(hL = .42f, hR = 1.7f, lx = .7f, mw = 2f, curve = .6f, mx = .5f)
    val wink = Pose(hL = .42f, hR = 3.4f, mw = 3.6f, curve = 1.8f, mx = .9f, brow = 1f, bL = -.3f, bR = .6f, tilt = -.04f)
    val cool = Pose(lx = 2f, ly = -.4f, mw = 2.2f, curve = .3f, mx = .6f, lid = .15f)
    if (calm) return when (v) { "fail" -> both; "half", "dark" -> half; else -> wink }
    return when (v) {
      "fail" -> keys(s, 0f to Pose(), .7f to ready, 1.25f to both, 1.85f to oops, 2.2f to ready, 2.7f to both, 3.25f to sheepish, 4.6f to sheepish, blend = .14f)
      "half" -> keys(s, 0f to Pose(), .7f to ready, 1.25f to half, 2.2f to half, 2.6f to sheepish.copy(mw = 3.4f, curve = 1.4f), 4.2f to sheepish.copy(mw = 3.4f, curve = 1.4f), blend = .16f)
      // nobody watching? a look left and right first
      "dark" -> keys(s, 0f to Pose(), .5f to Pose(lx = -2.2f), .9f to Pose(lx = 2.2f), 1.3f to ready, 1.6f to half, 2.5f to half, 2.9f to sheepish, 4.4f to sheepish, blend = .16f)
      // a clean one, held; then he pretends it was nothing; then can't help smiling
      else -> keys(s, 0f to Pose(), .7f to ready, 1.25f to wink, 1.9f to wink, 2.25f to cool, 3.4f to cool, 3.9f to Pose(mw = 4.2f, curve = 1.8f, lid = .1f), blend = .14f) } }
}

/** Humming his tune: each note rises out of the corner of his mouth, higher for a higher note, and fades. [notes]: the
 *  pitches (0 to 6, as the hum pastime's), in the order he hums them; [flat]: which note droops instead of rising. */
class DayHum(calm: Boolean, val v: String, val notes: IntArray, val flat: Int = -1, val hiccup: Int = -1) : DayScene(calm) {
  private val gap = .5f; private val first = .7f
  private val times: FloatArray = run { val t = mutableListOf<Float>(); var x = first; for (k in notes.indices) { t += x; x += if (k == hiccup) .25f else if (v == "both" && k == 2) 1.2f else gap }; t.toFloatArray() }
  private val end get() = (times.lastOrNull() ?: 1f) + 1.4f
  override val length get() = if (calm) 3.5f else end + .9f
  override val lineAt get() = if (calm) 0f else end - .4f
  override val cues get() = if (calm) emptyList() else notes.indices.map { k -> Cue(times[k], "sig_hum", .5f, (DayHum.RATES[notes[k].coerceIn(0, 6)] * if (k == flat) .94f else 1f)) }
  override fun draws(s: Float) = !calm && s < end + .2f && leaving(s) < 1f || calm && leaving(s) < 1f
  override fun light(i: Int, j: Int, s: Float, f: Float, r: Float): Float { if (!draws(s)) return f
    var v = 0f
    for (k in notes.indices) { val u = if (calm) .55f + .25f * (notes.size - 1 - k) / max(1, notes.size - 1) else (s - times[k]) / 1.6f; if (u < 0f || u > 1f) continue
      // each note its own column, so two never share a light; higher notes start higher
      val x = 27.6f + k * 2.4f + u * 1.2f; val rise = if (k == flat) -2.2f * u else 7f * outCubic(u)
      val y = 18.5f - notes[k] * .7f - rise
      val c = box(i - x, j - y, 1.05f, 1.05f, .3f); val fade = if (calm) 1f else (1 - smooth(seg(u, .55f, 1f))) * smooth(seg(u, 0f, .08f))
      v = max(v, c * fade) }
    return max(f, v * (1 - leaving(s))) }
  override fun story(s: Float): Pose? {
    val hum = Pose(lid = .5f, mw = 1.6f, curve = .5f, mx = 1.2f, open = .3f, tilt = -.03f, x = -2.5f)
    if (calm) return if (v == "flat") hum.copy(lid = .2f, curve = -.2f, brow = 1f, bL = .4f, bR = -.3f) else hum.copy(curve = 1f)
    // the mouth opens a little on every note
    val sing = notes.indices.sumOf { k -> (sin(PI.toFloat() * seg(s, times[k], times[k] + .3f)) * .5f).toDouble() }.toFloat()
    val after = when { v == "flat" -> Pose(lid = .1f, mw = 2f, curve = -.4f, brow = 1f, bL = .5f, bR = -.4f, lx = 1.4f, ly = -1f, x = -1.5f)
      v == "draft" || v == "both" -> Pose(tilt = .07f, mw = 2f, curve = .5f, mx = -.5f, brow = 1f, bL = .9f, bR = .3f, lx = -1f, ly = -1f)
      v == "hiccup" -> Pose(mw = 3.6f, curve = 1.5f, lid = .1f, brow = .6f, bL = .5f, bR = .5f)
      else -> Pose(mw = 4.4f, curve = 2f, lid = .1f) }
    val p = keys(s, 0f to Pose(), .45f to hum, end - .9f to hum, end - .45f to after, end + .5f to after, blend = .3f)
    // in the middle of the hiccup a small jump
    val hop = if (hiccup >= 0) -.7f * sin(PI.toFloat() * seg(s, times[hiccup] + .1f, times[hiccup] + .35f)) else 0f
    return p.copy(open = p.open + if (s < end - .6f) sing else 0f, y = p.y + hop) }
  companion object { val RATES = floatArrayOf(.75f, .844f, .9375f, 1.125f, 1.25f, 1.5f, 1.6875f) }
}

/** Counting his lights: his eyes run along a row, the lights he has counted glow, and then he loses it, sneezes, or
 *  gets to the end. [v]: lost, sneeze, row or done (972, in his lights). */
class DayCount(calm: Boolean, val v: String) : DayScene(calm) {
  private val row = 2; private val step = if (v == "row") .06f else if (v == "sneeze") .045f else .11f
  private val n = when (v) { "lost" -> 13; "sneeze" -> 36 + 20; "row" -> 36; else -> 0 }
  private val start = .5f; private val counted get() = start + n * step
  private val digits = if (v == "done") Marks((("972").mapIndexed { k, c -> Marks.of(12 + k * 4, 1, DIGITS[c]!!).cells }).flatten()) else null
  override val length get() = if (calm) 3.5f else if (v == "done") 5f else counted + 2.6f
  override val lineAt get() = if (calm) 0f else if (v == "done") 2.4f else counted + .5f
  override val cues get() = if (calm) emptyList() else when (v) { "sneeze" -> listOf(Cue(counted + .1f, "sig_sneeze", .8f)); "lost" -> listOf(Cue(counted + .2f, "sig_look", .6f)); "row" -> listOf(Cue(counted, "life_held", .5f)); else -> listOf(Cue(1.6f, "life_held", .7f)) }
  /** Light number [k] of the count (along the rows from the top left) and how much of it shows. */
  private fun lit(k: Int, s: Float): Float { if (calm) return if (k < (if (v == "lost") n else 36)) 1f else 0f
    val on = sat((s - start - k * step) / .12f); val gone = when (v) { "lost" -> smooth(seg(s, counted + .3f, counted + 1.1f)); "sneeze" -> smooth(seg(s, counted + .15f, counted + .6f)); else -> smooth(seg(s, counted + 1.2f, counted + 2f)) }
    return on * (1 - gone) }
  override fun draws(s: Float) = leaving(s) < 1f
  override fun light(i: Int, j: Int, s: Float, f: Float, r: Float): Float { airHere = 1f; if (!draws(s)) return f; val out = 1 - leaving(s)
    digits?.let { d -> val k = d.at(i, j); if (k < 0) return f; val m = if (calm) 1f else dissolve(seg(s, .8f, 1.8f), r) * (1 - smooth(seg(s, 4f, 4.6f))); airHere = 1 - m; return max(f, m * out) }
    if (j != row && j != row + 1) return f
    val k = (j - row) * COLS + i; if (k >= n) return f; val l = lit(k, s); if (l <= 0f) return f; airHere = 1 - l; return max(f, l * out) }
  override fun story(s: Float): Pose? {
    if (v == "done") { val proud = Pose(y = 2f, ly = -2.2f, mw = 4.4f, curve = 2f, lid = .1f, brow = .6f, bL = .5f, bR = .5f)
      return if (calm) proud else keys(s, 0f to Pose(y = 2f), .7f to Pose(y = 2f, ly = -2.4f, hL = 4f, hR = 4f, brow = 1f, bL = 1f, bR = 1f, open = .5f, mw = 1.4f, curve = 0f), 1.9f to proud, 4.3f to proud, 4.8f to Pose(), blend = .3f) }
    val k = ((s - start) / step).toInt().coerceIn(0, max(n - 1, 0)); val x = (k % COLS).toFloat()
    val counting = Pose(y = 1.5f, ly = -2.3f, lx = ((x - 17.5f) * .14f).coerceIn(-2.4f, 2.4f), mw = 1.4f, curve = .2f, open = .25f + .25f * (k % 2), brow = 1f, bL = .3f, bR = .3f)
    if (calm) return when (v) { "row" -> Pose(y = 1.5f, ly = -2.3f, mw = 3.6f, curve = 1.5f, brow = 1f, bL = .3f, bR = .3f); "lost" -> Pose(hL = 4f, hR = 4f, ly = -1.5f, brow = 1f, bL = 1.2f, bR = .2f, mw = 1.6f, curve = .1f, mx = .6f); "sneeze" -> Pose(hL = .42f, hR = .42f, mw = 2.4f, open = 1.2f, curve = 0f, brow = 1f, bL = -.4f, bR = -.4f); else -> counting.copy(lx = 0f, mw = 3.6f, curve = 1.5f) }
    val after = when (v) {
      "lost" -> Pose(hL = 4f, hR = 4f, ly = -1.5f, lx = 1f, brow = 1f, bL = 1.2f, bR = .2f, mw = 1.6f, curve = .1f, mx = .6f)
      "sneeze" -> Pose(hL = 1.2f, hR = 1.2f, mw = 3f, curve = .6f, mx = -.4f, brow = .8f, bL = .5f, bR = .9f, tilt = .06f)
      else -> Pose(y = 1f, mw = 4.2f, curve = 1.8f, lid = .1f) }
    if (s < counted) return if (s < start) Pose().toward(counting, smooth(seg(s, 0f, start))) else counting
    if (v == "sneeze") { val u = s - counted
      val p = when { u < .12f -> counting.copy(hL = 2f, hR = 2f, open = .8f, y = .8f); u < .35f -> Pose(hL = .42f, hR = .42f, mw = 2.4f, open = 1.2f, curve = 0f, y = -.8f + 2.4f * seg(u, .12f, .35f), brow = 1f, bL = -.4f, bR = -.4f); else -> after }
      return if (u < .35f) p else keys(u, 0f to Pose(hL = .42f, hR = .42f, mw = 2.4f, open = 1.2f, y = 1.6f), .7f to after, 2f to after, 2.5f to Pose(), blend = .3f) }
    return keys(s - counted, 0f to counting, .45f to after, 1.8f to after, 2.4f to Pose(), blend = .3f) }
}

/** The top row of his box. [v]: look (up at it, nervous), scared (two rows up and straight back), peek (all the way). */
class DayTop(calm: Boolean, val v: String) : DayScene(calm) {
  override val length get() = if (calm) 3.5f else when (v) { "look" -> 4.2f; "scared" -> 4.8f; else -> 6.6f }
  override val lineAt get() = if (calm) 0f else when (v) { "look" -> 1.9f; "scared" -> 3f; else -> 4.3f }
  override val cues get() = if (calm) emptyList() else when (v) { "scared" -> listOf(Cue(2f, "sig_worry", .5f), Cue(2.35f, "life_tumble", .4f, 1.5f)); "peek" -> listOf(Cue(2.3f, "sig_lift", .5f), Cue(3.6f, "sig_wow", .7f)); else -> listOf(Cue(1f, "sig_worry", .45f)) }
  /** The top edge glows a little while he is near it: the glass. */
  private fun edge(s: Float) = if (calm) (if (v == "look") 0f else .45f) else when (v) { "peek" -> .45f * smooth(seg(s, 1.4f, 2.4f)) * (1 - smooth(seg(s, 4.6f, 5.4f))); "scared" -> .3f * sin(PI.toFloat() * seg(s, .6f, 2.4f)); else -> 0f } * (1 - leaving(s))
  override fun draws(s: Float) = v != "look" && leaving(s) < 1f
  override fun light(i: Int, j: Int, s: Float, f: Float, r: Float): Float = if (j == 0 && draws(s)) max(f, edge(s)) else f
  override fun story(s: Float): Pose? {
    val nervous = Pose(ly = -2.3f, brow = 1f, bL = .9f, bR = .9f, mw = 1.5f, curve = -.2f, open = .15f)
    if (calm) return when (v) { "look" -> nervous; "scared" -> nervous.copy(y = -2.5f, hL = 4f, hR = 4f, bL = 1.4f, bR = 1.4f); else -> Pose(y = -7.5f, ly = -1f, mw = 4.4f, curve = 2f, brow = .6f, bL = .6f, bR = .6f) }
    return when (v) {
      "look" -> keys(s, 0f to Pose(), .6f to nervous, 1.5f to nervous.copy(lx = -1.2f), 2.2f to nervous.copy(lx = 1.2f), 2.9f to Pose(mw = 3f, curve = .9f, mx = -.4f), blend = .3f)
      "scared" -> { val up = nervous.copy(y = -2.6f, hL = 4f, hR = 4f, bL = 1.4f, bR = 1.4f)
        var p = keys(s, 0f to Pose(), .6f to nervous, 2f to up, 2.35f to Pose(y = .6f, hL = 2f, hR = 2f, mw = 3.4f, curve = .4f, open = .5f), 3.2f to Pose(lid = .35f, mw = 3.6f, curve = 1f, y = .3f), 4.3f to Pose(), blend = .25f)
        // a small tremble as he goes up, slow enough to watch
        if (s in .9f..2f) p = p.copy(x = .18f * sin(2 * PI.toFloat() * 3.2f * (s - .9f))); p }
      else -> keys(s, 0f to Pose(), .6f to nervous, 2.3f to nervous.copy(y = -7.5f, hL = 3.8f, hR = 3.8f), 2.9f to Pose(y = -7.6f, lx = -2.2f, ly = -1f, open = .4f, mw = 1.6f, curve = .4f, brow = 1f, bL = 1f, bR = 1f),
        3.4f to Pose(y = -7.6f, lx = 2.2f, ly = -1f, open = .4f, mw = 1.6f, curve = .4f, brow = 1f, bL = 1f, bR = 1f), 3.9f to Pose(y = -7.4f, ly = -.6f, mw = 4.4f, curve = 2f, brow = .6f, bL = .6f, bR = .6f),
        5f to Pose(y = -7.4f, ly = -.6f, mw = 4.4f, curve = 2f, brow = .6f, bL = .6f, bR = .6f), 6.2f to Pose(), blend = .35f) } }
}

/** The jar of words that sound like what they mean. [n]: how many are in it once this one lands; [reject]: this one
 *  hops back out. The jar stands beside his face; each word drops out of his mouth's side into it. */
class DayJar(calm: Boolean, val n: Int, val reject: Boolean = false) : DayScene(calm) {
  private val jar = Marks((15..25).flatMap { listOf(27 to it, 33 to it) } + (28..32).map { it to 25 } + listOf(26 to 15, 34 to 15))
  private val slots = listOf(29 to 24, 31 to 24, 30 to 23, 29 to 22, 31 to 22, 30 to 21)
  private val inside = if (reject) n else n - 1
  override val length get() = if (calm) 3.5f else if (reject) 5.6f else 4.8f
  override val lineAt get() = if (calm) 0f else if (reject) 3.6f else 2.6f
  override val cues get() = if (calm) emptyList() else listOf(Cue(.9f, "sig_say_o", .5f), Cue(1.75f, "life_pebble", .6f, 1.3f)) + if (reject) listOf(Cue(2.5f, "life_pebble", .5f, 1.6f), Cue(3.1f, "sig_no", .5f)) else listOf(Cue(2.1f, "life_held", .5f))
  private val fx = -5f
  /** Where the new word is: out of his mouth, up, across and down into its place; or back out again. */
  private fun word(s: Float): Triple<Float, Float, Float>? { val (tx, ty) = slots[inside.coerceAtMost(slots.lastIndex)]
    if (calm) return if (reject) null else Triple(tx.toFloat(), ty.toFloat(), 1f)
    if (s < .9f) return null
    val mx = 17.5f + fx + 4.5f; val my = 18f
    if (s < 1.75f) { val u = seg(s, .9f, 1.75f); return Triple(mx + (tx - mx) * u, my + (ty - my) * u - 9f * sin(PI.toFloat() * u) * .8f, smooth(seg(u, 0f, .2f))) }
    if (!reject) return Triple(tx.toFloat(), ty.toFloat(), 1f)
    // it bounces once and out over the rim, then is gone into his air
    val u = seg(s, 2.5f, 3.4f); return Triple(tx + 5f * u, ty - 12f * sin(PI.toFloat() * u * .85f) + 4f * u, 1 - smooth(seg(u, .55f, 1f))) }
  override fun draws(s: Float) = leaving(s) < 1f
  override fun light(i: Int, j: Int, s: Float, f: Float, r: Float): Float { airHere = 1f; if (!draws(s)) return f
    val show = if (calm) 1f else dissolve(seg(s, 0f, .5f), r) * dissolve(1 - seg(s, length - 1f, length - .3f), r); val out = (1 - leaving(s)) * show
    if (jar.at(i, j) >= 0) { airHere = 0f; return max(f, .8f * out) }
    if (i in 28..32 && j in 15..24) airHere = .25f
    for (k in 0 until inside.coerceAtMost(slots.size)) if (slots[k] == (i to j)) return max(f, out)
    val w = word(s) ?: return f; val c = box(i - w.first, j - w.second, .6f, .6f, .2f) * w.third
    return max(f, c * out) }
  override fun story(s: Float): Pose? {
    val toJar = Pose(x = fx, lx = 2.2f, ly = 1.4f, mw = 2.4f, curve = .9f)
    val pleased = toJar.copy(lid = .12f, mw = 3.6f, curve = 1.7f)
    if (calm) return if (reject) toJar.copy(brow = 1f, bL = .2f, bR = 1f, mw = 2f, curve = -.2f) else pleased
    val say = toJar.copy(open = .9f, mw = 1.4f, curve = 0f, mx = .8f)
    if (!reject) return keys(s, 0f to Pose(), .5f to toJar, .9f to say, 1.3f to toJar, 1.95f to pleased, 4f to pleased, 4.6f to Pose(), blend = .2f)
    val shake = if (s in 3.1f..3.9f) .7f * sin(2 * PI.toFloat() * 2.4f * (s - 3.1f)) * (1 - seg(s, 3.1f, 3.9f)) else 0f
    val p = keys(s, 0f to Pose(), .5f to toJar, .9f to say, 1.3f to toJar, 2.5f to toJar, 2.7f to toJar.copy(hL = 4f, hR = 4f, ly = -1f, brow = 1f, bL = 1f, bR = 1f), 3.1f to toJar.copy(lx = 0f, mw = 2.2f, curve = -.3f, brow = 1f, bL = .3f, bR = .3f), 4.8f to Pose(), blend = .2f)
    return p.copy(x = p.x + shake) }
}

/** Writing his name beside him, light by light. [v]: p (the first letter), back (the last P mirrored), i, done. */
class DayWrite(calm: Boolean, val v: String) : DayScene(calm) {
  private val y0 = 9
  private val letters: List<Marks> = when (v) { "p" -> listOf(Marks.of(24, y0, P, P_ORDER)); "i" -> listOf(Marks.of(24, y0, P, P_ORDER), Marks.of(29, y0, I, I_ORDER))
    "back" -> listOf(Marks.of(24, y0, P, P_ORDER), Marks.of(28, y0, I, I_ORDER), Marks.of(32, y0, P_BACK, P_BACK_ORDER)); else -> listOf(Marks.of(24, y0, P, P_ORDER), Marks.of(28, y0, I, I_ORDER), Marks.of(32, y0, P, P_ORDER)) }
  private val dot = .075f; private val start = .6f
  /** When each light is drawn: letter after letter, a short lift of the pen between them. */
  private val at: Map<Pair<Int, Int>, Float> = run { val m = mutableMapOf<Pair<Int, Int>, Float>(); var t = start; for (l in letters) { for (c in l.cells) { m[c] = t; t += dot }; t += .3f }; m }
  private val drawn = at.values.maxOrNull()!! + .1f
  private val under = v == "done"
  override val length get() = if (calm) 3.5f else drawn + (if (under) 3.1f else 2.6f)
  override val lineAt get() = if (calm) 0f else drawn + .6f
  override val cues get() = if (calm) emptyList() else letters.indices.map { k -> Cue(start + letters.take(k).sumOf { it.cells.size * dot.toDouble() + .3 }.toFloat(), "sig_key", .35f, 1f + .08f * k) } +
    when (v) { "back" -> listOf(Cue(drawn + .3f, "life_oh", .6f)); "done" -> listOf(Cue(drawn + .6f, "life_held", .7f)); else -> listOf(Cue(drawn + .3f, "sig_key_ok", .5f)) }
  private val fx = -7f
  override fun draws(s: Float) = leaving(s) < 1f
  override fun light(i: Int, j: Int, s: Float, f: Float, r: Float): Float { airHere = 1f; if (!draws(s)) return f
    val gone = if (calm) 0f else 1 - dissolve(1 - seg(s, length - 1.1f, length - .35f), r); val out = (1 - leaving(s)) * (1 - gone)
    if (under && j == y0 + 9 && i in 24..35) { val u = if (calm) 1f else sat((s - drawn - .3f) / .5f * 12f - (i - 24)); if (u > 0f) { airHere = 0f; return max(f, u * out) } }
    val t = at[i to j] ?: return f; val on = if (calm) 1f else sat((s - t) / .08f)
    // the I is the one he likes: it is drawn brightest; the first P a little dimmer in "i"
    val b = if (v == "i" && i < 28) .55f else 1f
    if (on > 0f) airHere = 1 - on; return max(f, on * b * out) }
  override fun story(s: Float): Pose? {
    val pen = at.entries.lastOrNull { it.value <= s }?.key ?: (24 to y0)
    val writing = Pose(x = fx, lx = ((pen.first - 11.5f) * .12f).coerceIn(-1.6f, 1.6f), ly = ((pen.second - 10.5f) * .3f).coerceIn(-2f, 2f), lid = .2f, mw = 1.4f, curve = .2f, mx = 1f, brow = 1f, bL = -.2f, bR = -.2f)
    val after = when (v) { "back" -> Pose(x = fx, lx = 1.6f, hL = 4.1f, hR = 4.1f, brow = 1f, bL = 1.3f, bR = 1.3f, open = .7f, mw = 1.4f, curve = 0f)
      "done" -> Pose(x = fx, lx = 1.4f, mw = 4.4f, curve = 2f, lid = .1f, brow = .6f, bL = .5f, bR = .5f); else -> Pose(x = fx, lx = 1.6f, mw = 3.6f, curve = 1.6f, lid = .12f) }
    if (calm) return after
    return when { s < start -> Pose().toward(writing, smooth(seg(s, 0f, start))); s < drawn -> writing; else -> keys(s - drawn, 0f to writing, .4f to after, length - drawn - 1.1f to after, length - drawn - .3f to Pose(), blend = .3f) } }
}

/** The first minute: busy with something of his own, then he sees you, and is glad. No words: the first-minute page has its own. */
class DayMeet(calm: Boolean) : Scene(Kind.DAYS, calm) {
  override val length get() = if (calm) 3.5f else 2.6f
  override val cues get() = if (calm) emptyList() else listOf(Cue(1.15f, "life_oh", .7f), Cue(1.75f, "sig_glad", .6f))
  override fun pose(s: Float): Pose? { if (s >= length) return null; val glad = Pose(mw = 4.4f, curve = 1.9f, lid = .08f, brow = .6f, bL = .6f, bR = .6f)
    if (calm) return glad
    val busy = Pose(lx = -2.4f, ly = 2.2f, x = -1f, y = .6f, lid = .25f, mw = 1.5f, curve = .4f, mx = -.8f)
    val seen = Pose(hL = 4.4f, hR = 4.4f, w = 2.6f, brow = 1f, bL = 1.4f, bR = 1.4f, open = .8f, mw = 1.4f, curve = 0f, y = -.4f)
    return keys(s, 0f to busy, .95f to busy.copy(lx = -2f), 1.2f to seen, 1.7f to glad, 2.6f to glad, blend = .18f) }
  override val snap get() = !calm
}

/** The scene for one of his days' scene names (DaysStory.kt), or null if the name is unknown. [tune]: the notes of the
 *  tune he chose or was given. */
object DaysScenes {
  val A = intArrayOf(3, 5, 1); val B = intArrayOf(1, 3, 5)
  fun make(name: String, calm: Boolean, tune: Int = 0): Scene? { val (what, v) = name.split(':').let { it[0] to it.getOrElse(1) { "" } }; val t = if (tune == 1) B else A
    return when (what) {
      "light" -> DayLight(calm, v); "wink" -> DayWink(calm, v); "top" -> DayTop(calm, v); "write" -> DayWrite(calm, v); "count" -> DayCount(calm, v)
      "pebbles" -> Pebbles(calm, v == "held")
      "jar" -> if (v == "reject") DayJar(calm, 4, reject = true) else v.toIntOrNull()?.let { DayJar(calm, it) }
      "hum" -> when (v) { "draft" -> DayHum(calm, v, intArrayOf(2, 4, 3)); "flat" -> DayHum(calm, v, intArrayOf(3, 4, 5), flat = 1); "both" -> DayHum(calm, v, A + B)
        "hiccup" -> DayHum(calm, v, intArrayOf(t[0], t[1], t[1], t[2]), hiccup = 1); else -> DayHum(calm, v, t + t) }
      else -> null }?.takeIf { it !is DayLight || v in setOf("notice", "twice", "once", "reply", "closer", "mirror", "keep") }
      ?.takeIf { it !is DayWink || v in setOf("fail", "half", "dark", "done") }?.takeIf { it !is DayTop || v in setOf("look", "scared", "peek") }
      ?.takeIf { it !is DayWrite || v in setOf("p", "back", "i", "done") }?.takeIf { it !is DayCount || v in setOf("lost", "sneeze", "row", "done") } }
  /** What a screen reader says he is doing. */
  fun doing(name: String, lang: String = "en"): String = when (name.substringBefore(':')) {
    "light" -> "Watching a small light in the corner of his box"; "wink" -> "Practising a wink"; "pebbles" -> "Stacking pebbles of light"; "hum" -> "Humming a tune, notes rising from his mouth"
    "count" -> "Counting his own lights"; "top" -> "Looking up at the top edge of his box"; "jar" -> "Dropping a word into his jar"; "write" -> "Writing his name in his lights"; else -> "Busy with something of his own" }
}
