package com.arbos.pip

import kotlin.math.*
import kotlin.random.Random

/*
 * The new look, direction A ("a bigger pixel world"), as a rendering system rather than drawings, matched to the
 * owner's favourites of 1 January 2027 (~/Pictures/pip/new-look/favourites-2027-01-01): his A1 character row, the
 * amber room with Pip in it (and its navy and orange siblings as themes), and the A3 breathing glow.
 * A world of square lights (72 by 128 on a phone screen) in one fixed palette of sixteen colours taken from those
 * images. Pip is the same character: his face is the same 23 numbers (Pose.kt), chased by the same springs as
 * Lights.kt, and drawn with the first cut's fine face (Lights.kt's own eye, brow and mouth maths: tall white eyes,
 * thin strokes, small cheeks) on a round head with an offset shadow and two small antenna nubs (the owner's pick of
 * 1 January 2027: the first cut's face on a round Pip). His room's loose things are sprites in data that sway, lean and
 * tumble with the phone's gravity. Pure Kotlin: the app and the computer demos (tools/NewLookDemo.kt) run the same
 * code. In the app it is the beta new look (NewLook.kt, PxFace.kt), off unless switched on in Look and sound.
 */

/** Sixteen colours, and only these, sampled from his favourites. Index 0 is also the hairline between lights. */
object PxPalette {
  const val NIGHT = 0; const val INK = 1; const val NAVY = 2; const val DARK_TEAL = 3; const val DEEP_TEAL = 4; const val TEAL = 5; const val MINT = 6; const val SEAFOAM = 7
  const val CREAM = 8; const val YELLOW = 9; const val LEMON = 10; const val AMBER = 11; const val ORANGE = 12; const val EMBER = 13; const val RUST = 14; const val UMBER = 15
  val RGB = intArrayOf(0x111A1F, 0x161C41, 0x2C3972, 0x0A4043, 0x287877, 0x129C90, 0x4BC0AA, 0x8FE3C4,
    0xFBFBEB, 0xFBCA53, 0xFAF05A, 0xFCA41B, 0xF99C65, 0xF05A0A, 0x7B2907, 0x4E1D0A)
  val NAMES = listOf("night", "ink navy", "navy", "dark teal", "deep teal", "teal", "mint teal", "seafoam", "white", "warm yellow", "lemon", "amber", "orange", "ember", "rust", "umber")
}

/** A grid of palette indices. */
class PxCanvas(val w: Int, val h: Int) {
  val px = IntArray(w * h)
  fun fill(c: Int) = px.fill(c)
  operator fun get(i: Int, j: Int) = if (i in 0 until w && j in 0 until h) px[j * w + i] else -1
  operator fun set(i: Int, j: Int, c: Int) { if (i in 0 until w && j in 0 until h && c >= 0) px[j * w + i] = c }
  fun rect(x0: Int, y0: Int, x1: Int, y1: Int, c: Int) { for (j in y0 until y1) for (i in x0 until x1) this[i, j] = c }
}

/** Ordered dithering: how soft light is made without leaving the palette. */
object Bayer { private val M = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)
  fun at(i: Int, j: Int) = (M[(j and 3) * 4 + (i and 3)] + .5f) / 16f }

/** Grainy dithering, a fixed noise per light (his A3 halo is grain, not a pattern). */
object Grain { fun at(i: Int, j: Int, seed: Int = 0): Float { var h = i * 374761393 + j * 668265263 + seed * 982451653
  h = (h xor (h ushr 13)) * 1274126177; h = h xor (h ushr 16); return (h and 0xFFFF) / 65536f } }

/** A picture in data: one character per light, '.' clear. Palette sprites use '0'-'9' and 'a'-'f'; role sprites
 *  ([roles]) use letters that a room theme turns into colours when drawn. */
class PxSprite(rows: List<String>, val roles: Boolean = false) {
  val h = rows.size; val w = rows.maxOf { it.length }
  private val c = IntArray(w * h) { -1 }
  init { rows.forEachIndexed { j, r -> r.forEachIndexed { i, ch -> c[j * w + i] = if (ch == '.') -1 else if (roles) ch.code else ch.digitToInt(16) } } }
  operator fun get(i: Int, j: Int) = if (i in 0 until w && j in 0 until h) c[j * w + i] else -1
  fun draw(cv: PxCanvas, x: Int, y: Int, flip: Boolean = false, recolour: ((Int) -> Int)? = null) { for (j in 0 until h) for (i in 0 until w) { val k = this[if (flip) w - 1 - i else i, j]; if (k >= 0) cv[x + i, y + j] = recolour?.invoke(k) ?: k } }
  /** Turned by [a] about the sprite light (px, py), which lands on the world point (wx, wy). Nearest light, so it stays crisp. */
  fun drawTurned(cv: PxCanvas, px: Float, py: Float, wx: Float, wy: Float, a: Float, recolour: ((Int) -> Int)? = null) {
    if (abs(a) < .02f) { val x0 = (wx - px).roundToInt(); val y0 = (wy - py).roundToInt(); for (j in 0 until h) for (i in 0 until w) { val k = this[i, j]; if (k >= 0) cv[x0 + i, y0 + j] = recolour?.invoke(k) ?: k }; return }
    val r = hypot(max(px, w - px), max(py, h - py)) + 1; val ca = cos(a); val sa = sin(a)
    for (j in floor(wy - r).toInt()..ceil(wy + r).toInt()) for (i in floor(wx - r).toInt()..ceil(wx + r).toInt()) {
      val dx = i + .5f - wx; val dy = j + .5f - wy; val sx = dx * ca + dy * sa + px; val sy = -dx * sa + dy * ca + py
      val k = this[floor(sx).toInt(), floor(sy).toInt()]; if (k >= 0) cv[i, j] = recolour?.invoke(k) ?: k } }
}

object PxFont {
  private val G = mapOf('A' to ".#. #.# ### #.# #.#", 'B' to "##. #.# ##. #.# ##.", 'C' to ".## #.. #.. #.. .##", 'D' to "##. #.# #.# #.# ##.", 'E' to "### #.. ##. #.. ###", 'F' to "### #.. ##. #.. #..", 'G' to ".## #.. #.# #.# .##", 'H' to "#.# #.# ### #.# #.#", 'I' to "### .#. .#. .#. ###", 'J' to "..# ..# ..# #.# .#.", 'K' to "#.# #.# ##. #.# #.#", 'L' to "#.. #.. #.. #.. ###", 'M' to "#.# ### ### #.# #.#", 'N' to "##. #.# #.# #.# #.#", 'O' to ".#. #.# #.# #.# .#.", 'P' to "##. #.# ##. #.. #..", 'Q' to ".#. #.# #.# ##. .##", 'R' to "##. #.# ##. #.# #.#", 'S' to ".## #.. .#. ..# ##.", 'T' to "### .#. .#. .#. .#.", 'U' to "#.# #.# #.# #.# ###", 'V' to "#.# #.# #.# #.# .#.", 'W' to "#.# #.# ### ### #.#", 'X' to "#.# #.# .#. #.# #.#", 'Y' to "#.# #.# .#. .#. .#.", 'Z' to "### ..# .#. #.. ###", '.' to "... ... ... ... .#.", '!' to ".#. .#. .#. ... .#.", '?' to "##. ..# .#. ... .#.", '-' to "... ... ### ... ...", ',' to "... ... ... .#. #..", '\'' to ".#. .#. ... ... ...", ' ' to "... ... ... ... ...")
  private fun glyph(ch: Char) = (G[ch.uppercaseChar()] ?: G[' ']!!).replace(" ", "")
  fun width(text: String) = text.length * 4 - 1
  fun draw(cv: PxCanvas, text: String, x: Int, y: Int, c: Int) { text.forEachIndexed { n, ch -> val g = glyph(ch); for (j in 0 until 5) for (i in 0 until 3) if (g[j * 3 + i] == '#') cv[x + n * 4 + i, y + j] = c } }
  /** Centred, on a dark strip so it reads over anything. */
  fun caption(cv: PxCanvas, text: String, y: Int, c: Int = PxPalette.CREAM, back: Int = PxPalette.NIGHT) { text.split('\n').forEachIndexed { n, line -> val w = width(line); val x = (cv.w - w) / 2
    cv.rect(x - 2, y + n * 8 - 2, x + w + 2, y + n * 8 + 7, back); draw(cv, line, x, y + n * 8, c) } }
}


/** What Pip is made of at one light: nothing, his body, the white of an open eye, a dark stroke (closed eye, brow,
 *  mouth), the inside of an open mouth, a cheek, an antenna nub, or the offset shadow inside his outline. */
private const val NONE = 0; private const val BODY = 1; private const val WHITE = 2; private const val STROKE = 3; private const val INSIDE = 4; private const val CHEEK = 5; private const val NUB = 7; private const val SHADE = 8

/** His colours: body, the offset shadow (lower left, inside his outline), the nubs, dark strokes, cheeks, the inside of
 *  an open mouth, an outline (-1 for none). The first cut's inks, moved onto the favourites' sixteen colours. */
data class PipInk(val body: Int, val shade: Int, val light: Int, val line: Int, val cheek: Int, val inside: Int, val rim: Int = -1) {
  companion object {
    /** Yellow Pip with a mint-teal shadow (the first cut's yellow and soft teal). */
    val YELLOW = PipInk(PxPalette.YELLOW, PxPalette.MINT, PxPalette.CREAM, PxPalette.NIGHT, PxPalette.ORANGE, PxPalette.EMBER)
    /** Mint Pip (breathing, and the navy room): seafoam with a teal shadow. */
    val MINT = PipInk(PxPalette.SEAFOAM, PxPalette.TEAL, PxPalette.CREAM, PxPalette.NIGHT, PxPalette.ORANGE, PxPalette.EMBER)
  }
}

/**
 * How the new look draws him. The face is the first cut's (owner's pick of 1 January 2027: finer eyes and mouth in fewer,
 * thinner lights): narrower, taller eyes a little closer together, a smaller smile, drawn with Lights.kt's own eye, brow
 * and mouth maths. The head is round (his A3 favourites): an ellipse [rx] by [ry] face units whose centre sits [oy]
 * above the face's, with the offset shadow as a crescent [shadow] units deep on the lower left, and two small nubs.
 */
data class PipStyle(val narrow: Float = .62f, val apart: Float = 5.5f, val mouth: Float = .72f, val nubs: Boolean = true,
  val rx: Float = 12.2f, val ry: Float = 11.8f, val oy: Float = -.4f, val shadow: Float = 1.5f)

/** The radius of his lenses, in face units (Lights.kt's LENS). */
const val LENS_PX = 4.35f

/**
 * A clean pixel ellipse: which lights of a row are inside, with the outline's steps evened out. Sampling a curve at
 * light centres leaves the odd lump (a run of 3, then 2, then 3); here each quarter's horizontal runs only shorten
 * toward the sides and its vertical runs only lengthen toward the middle, so the staircase is smooth and convex.
 */
object PxEllipse {
  /** Lights inside, as spans: for row j0 + k, columns [lo[k], hi[k]) (lo == hi for an empty row). (cx, cy) is a light
   *  corner; (rx, ry) the semi-axes in lights along the turned axes, a the turn. */
  class Spans(val j0: Int, val lo: IntArray, val hi: IntArray) {
    fun inside(i: Int, j: Int): Boolean { val k = j - j0; return k in lo.indices && i >= lo[k] && i < hi[k] }
  }
  fun spans(cx: Int, cy: Int, rx: Float, ry: Float, a: Float = 0f): Spans {
    val ca = cos(a); val sa = sin(a); val r = ceil(max(rx, ry)).toInt() + 1
    val n = 2 * r; val lo = IntArray(n); val hi = IntArray(n)
    for (k in 0 until n) { val j = cy - r + k; var l = Int.MAX_VALUE; var h = Int.MIN_VALUE
      for (i in cx - r until cx + r) { val dx = i + .5f - cx; val dy = j + .5f - cy; val u = (dx * ca + dy * sa) / rx; val w = (-dx * sa + dy * ca) / ry
        if (u * u + w * w <= 1f) { l = min(l, i); h = max(h, i + 1) } }
      if (l <= h) { lo[k] = l - cx; hi[k] = h - cx } else { lo[k] = 0; hi[k] = 0 } }
    // right edges (hi) and left edges (-lo) as distances from the centre, each side evened out on its own
    val rows = (0 until n).filter { hi[it] > lo[it] }
    if (rows.size >= 3) {
      val first = rows.first(); val last = rows.last()
      for (side in 0..1) { val e = IntArray(last - first + 1) { if (side == 0) hi[first + it] else -lo[first + it] }
        val m = (e.indices).maxBy { e[it] }.let { top -> val best = e[top]; val same = e.indices.filter { e[it] == best }; same[same.size / 2] }
        val up = even(e.sliceArray(0..m)); val down = even(e.sliceArray(m until e.size).reversedArray()).reversedArray()
        for (k in 0..m) e[k] = up[k]; for (k in m until e.size) e[k] = down[k - m]
        for (k in e.indices) if (side == 0) hi[first + k] = e[k] else lo[first + k] = -e[k] } }
    for (k in 0 until n) { lo[k] += cx; hi[k] += cx }
    return Spans(cy - r, lo, hi)
  }
  /** One quarter, from its end row (the top or bottom) to the widest row: the extent may only grow; the growth per row
   *  is sorted so horizontal runs shorten, then the rows between single steps (the vertical runs) lengthen. */
  fun even(e0: IntArray): IntArray {
    if (e0.size < 3) return e0
    val e = e0.copyOf(); for (k in 1 until e.size) e[k] = max(e[k], e[k - 1])
    val d = IntArray(e.size - 1) { e[it + 1] - e[it] }
    var s = d.size; while (s > 0 && d[s - 1] <= 1) s--
    val top = d.copyOfRange(0, s).filter { it > 0 }.sortedDescending(); var zeros = s - top.size
    val runs = mutableListOf<Int>(); var lead = 0
    for (k in s until d.size) { if (d[k] == 1) runs += 1 else if (runs.isEmpty()) lead++ else runs[runs.size - 1]++ }
    zeros += lead; runs.sort()
    val out = ArrayList<Int>(d.size); out += top; for (r in runs) { out += 1; repeat(r - 1) { out += 0 } }; repeat(zeros) { out += 0 }
    val res = IntArray(e.size); res[0] = e[0]; for (k in 1 until e.size) res[k] = res[k - 1] + out[k - 1]
    return res
  }
}

/** Pip in the pixel world: his face chases a Pose with the springs of Lights.kt and blinks the same way. */
class PxPip(seed: Int = 7) {
  val v = Pose().arr(); private val vel = FloatArray(v.size); private val rnd = Random(seed)
  private var blinkAt = 2f; var blink = 1f; private set; private var last = -1f
  /** Half his body, in face units (the old lights): the same box Fall.kt collides with. */
  companion object { const val HW = 10f; const val HH = 8.6f
    /** Standing on a floor, his drawn body is raised by this (face units) so his round bottom, not his middle, meets it. */
    const val LIFT = 2.3f }

  fun snap(p: Pose) { val a = p.arr(); for (i in v.indices) { v[i] = a[i]; vel[i] = 0f } }
  /** Wears a face someone else's springs already worked out (the app's LightFace), blink and all. */
  fun mirror(face: FloatArray, b: Float) { System.arraycopy(face, 0, v, 0, min(face.size, v.size)); blink = b }
  /** Lights.kt's LightFace.step, without the panel: springs toward the target and the blink. */
  fun step(target: FloatArray, t: Float, calm: Boolean = false) {
    val dt = if (last < 0) .016f else (t - last).coerceIn(0f, .05f); last = t
    for (i in v.indices) { val k = if (i < 2) 150f else 95f; val c = 2 * sqrt(k) * .82f; vel[i] += ((target[i] - v[i]) * k - vel[i] * c) * dt; v[i] += vel[i] * dt }
    if (t > blinkAt) { if (t > blinkAt + .17f) blinkAt = t + if (rnd.nextInt(5) == 0) .14f else 1.8f + rnd.nextFloat() * 3.4f }
    blink = if (t > blinkAt && !calm) 1f - sin(((t - blinkAt) / .17f).coerceIn(0f, 1f) * PI.toFloat()) else 1f }

  private fun sat(x: Float) = x.coerceIn(0f, 1f)
  // The face below is the first cut's, unchanged (commit 71120dc): eye(), brow(), mouth() and the cheeks.
  /** Lights.kt's eye(), split into the white of an open eye and the dark strokes (a closed eye, the joy arc, the swirl). */
  private fun eye(x: Float, y: Float, h0: Float, side: Float, t: Float): Pair<Float, Float> {
    val w = v[4]; val h = max(h0, .42f); val r = min(1.5f, h); val dx = abs(x) - w + r; val dy = abs(y) - h + r
    val d = hypot(max(dx, 0f), max(dy, 0f)) + min(max(dx, dy), 0f) - r
    var box = sat(.55f - d); val cut = -h + (v[5] - v[6] * side * x / w * .9f) * 2 * h; if (v[5] > .02f) box *= sat(y - cut + .5f)
    // an eye under about a light tall, or more than half shut, is a closed eye: a dark line, not a white sliver
    val open = sat((h * (1 - v[5]) - .9f) / .5f)
    var white = box * open * (1 - v[7]) * (1 - v[19]); var stroke = box * (1 - open)
    // keeping an eye out (Lights.kt): the eye opens as a lens, a white ring with a dark pupil that looks about inside it
    if (v[20] > .02f) { val k = v[20] * sat((h - .6f) / 1.6f); if (k > .002f) { val rr = LENS_PX * w / 2.4f
      val ring = sat(.55f - (abs(hypot(x, y) - rr) - .5f)); val pupil = sat(.55f - (hypot(x - v[21], y - v[22]) - 1.05f))
      white = white * (1 - k) + ring * k; stroke = max(stroke * (1 - k), pupil * k) } }
    if (v[7] > .02f) { val a = abs(hypot(x, (y - 1.4f) * 1.08f) - 3.1f) - .62f; stroke = max(stroke * (1 - v[7]), sat(.55f - a) * sat(1.3f - y) * v[7]) }
    if (v[19] > .02f) { val rad = hypot(x, y); val an = atan2(y, x) / (2 * PI.toFloat()); val s = (rad / 1.9f - an + t * 1.6f * -1).mod(1f); val sp = if (rad < 4.1f) sat(1.35f - abs(s - .5f) * 4.4f) else 0f; stroke = max(stroke * (1 - v[19]), sp * v[19]) }
    return white to stroke }
  private fun brow(x: Float, y: Float) = sat(3.0f - abs(x)) * sat(1.05f - abs(y))
  /** Lights.kt's mouth(), plus how far inside the opening a point is. */
  private fun mouth(x: Float, y: Float): Pair<Float, Float> { val w = max(v[8], .8f); val u = x / w; if (abs(u) > 1.25f) return 0f to 0f
    val c = v[9] * (.55f - u * u); val o = max(0f, v[10]) * max(0f, 1 - u * u); val d = max(c - o * .5f - y, y - c - o * 1.15f)
    val f = sat(1.02f - max(d, 0f)) * sat((1.16f - abs(u)) * w); val inside = if (o > .55f) sat(-d - .45f) * sat((1f - abs(u)) * w) else 0f
    return f to inside }

  /** The face at a point in face units (his own turned frame): WHITE, STROKE, INSIDE, CHEEK or BODY. The first cut's. */
  private fun face(fx: Float, fy: Float, t: Float, st: PipStyle): Int {
    var l = BODY; val ap = st.apart; val nw = st.narrow
    val (wl, sl) = eye((fx + ap - v[0] * nw) / nw, fy + 2.5f - v[1], v[2] * blink, -1f, t); val (wr, sr) = eye((fx - ap - v[0] * nw) / nw, fy + 2.5f - v[1], v[3] * blink, 1f, t)
    var stroke = max(sl, sr); val white = max(wl, wr)
    if (v[13] > .03f) stroke = max(stroke, max(brow((fx + ap - v[0] * .7f * nw) / nw, fy + 7.6f - v[1] * .6f + v[14]), brow((fx - ap - v[0] * .7f * nw) / nw, fy + 7.6f - v[1] * .6f + v[15])) * v[13])
    val (m, inside) = mouth((fx - v[11] * st.mouth) / st.mouth, fy - 5.2f - v[12] - v[1] * .22f)
    // cheeks: always a little, rounder when he smiles
    val ck = 1f + .3f * sat((v[9] - 1.2f) / 1f) + .2f * v[7]
    val cx2 = ap + 2.2f; val cheek = max(sat(1f - hypot((fx + cx2 - v[0] * .5f) / (1.3f * ck), (fy - 2.6f - v[1] * .3f) / (.8f * ck))), sat(1f - hypot((fx - cx2 - v[0] * .5f) / (1.3f * ck), (fy - 2.6f - v[1] * .3f) / (.8f * ck))))
    if (cheek > .25f) l = CHEEK
    if (m > .5f) l = if (inside > .5f) INSIDE else STROKE
    if (stroke > .5f) l = STROKE
    if (white > .5f) l = WHITE
    return l }

  /**
   * Draws him with his face's centre at world (cx, cy), [scale] world lights to one face unit, turned by [angle]
   * (Fall.angle or the app's level) on top of his own tilt. [squash] is the impact squash (Fall.squash). [grow] swells
   * him (breathing). [lift] raises him along "up" so his bottom, not his middle, meets a floor.
   * The face turns and moves freely, as in the first cut; the round outline and its shadow are cleaned pixel ellipses
   * centred on whole lights, so they stay smooth at any turn (a circle looks the same turned).
   */
  fun draw(cv: PxCanvas, cx1: Float, cy1: Float, scale: Float, angle: Float = 0f, squash: Float = 0f, ink: PipInk = PipInk.YELLOW, t: Float = 0f, grow: Float = 0f, lift: Float = 0f, st: PipStyle = PipStyle()) {
    val s = scale * (1 + grow); val a = v[16] + angle; val ca = cos(a); val sa = sin(a)
    val cx0 = cx1 + sin(angle) * lift * scale; val cy0 = cy1 - cos(angle) * lift * scale
    // his own shifts (a dodge, a hop) move all of him, in his own turned frame
    val cx = cx0 + (v[17] * ca - v[18] * sa) * s; val cy = cy0 + (v[17] * sa + v[18] * ca) * s
    val sx = 1 - .22f * squash; val sy = 1 + .16f * squash
    val rx = st.rx * sx * s; val ry = st.ry * sy * s
    // the head's centre (oy above the face's, in his turned frame), on a whole light, and the shadow's lit disc, the
    // same ellipse moved up and right by the shadow's depth
    fun world(x: Float, y: Float) = (cx + (x * ca - y * sa) * s) to (cy + (x * sa + y * ca) * s)
    val (hx, hy) = world(0f, st.oy * sy); val head = PxEllipse.spans(hx.roundToInt(), hy.roundToInt(), rx, ry, a)
    val (lx, ly) = world(st.shadow, st.oy * sy - st.shadow); val lit = PxEllipse.spans(lx.roundToInt(), ly.roundToInt(), rx, ry, a)
    val reach = (max(rx, ry) + 4f * s).toInt() + 3
    val x0 = (cx - reach).toInt(); val y0 = (cy - reach).toInt(); val n = reach * 2 + 1
    val lab = IntArray(n * n)
    for (jj in 0 until n) for (ii in 0 until n) { val i = x0 + ii; val j = y0 + jj
      // face units in his turned frame; the face itself does not squash (the first cut's), his outline and nubs do
      val dx = i + .5f - cx; val dy = j + .5f - cy; val fx = (dx * ca + dy * sa) / s; val fy = (-dx * sa + dy * ca) / s; val x = fx / sx; val y = fy / sy
      var l = NONE
      if (head.inside(i, j)) { l = face(fx, fy, t, st); if (l == BODY && !lit.inside(i, j)) l = SHADE }
      else if (st.nubs && abs(abs(x) - 4.4f) < .75f) {
        // two small antennae standing on his crown, where the outline is at that column
        val top = st.oy - st.ry * sqrt(max(0f, 1f - (4.4f / st.rx).pow(2)))
        if (y > top - 1.9f && y < top + .8f) l = NUB }
      lab[jj * n + ii] = l }
    fun at(ii: Int, jj: Int) = if (ii in 0 until n && jj in 0 until n) lab[jj * n + ii] else NONE
    for (jj in 0 until n) for (ii in 0 until n) { val l = at(ii, jj); val i = x0 + ii; val j = y0 + jj
      val c = when (l) {
        NONE -> if (ink.rim >= 0 && (at(ii - 1, jj) != NONE || at(ii + 1, jj) != NONE || at(ii, jj - 1) != NONE || at(ii, jj + 1) != NONE)) ink.rim else -1
        NUB -> ink.light; WHITE -> PxPalette.CREAM; STROKE -> ink.line; INSIDE -> ink.inside; CHEEK -> ink.cheek; SHADE -> ink.shade
        else -> ink.body }
      if (c >= 0) cv[i, j] = c } }
}

/** A loose thing that leans and wobbles about a pivot: a spring toward the way gravity pulls, kicked by a shake. */
class Sway(private val stiff: Float = 40f, private val damp: Float = 5f, private val reach: Float = .5f, private val limit: Float = .9f) {
  var a = 0f; private set; private var av = 0f
  /** Upside down, which way it hangs over: kept until the phone clearly leans the other way, so a shaky hand near
   *  straight up does not swing it from side to side. */
  private var side = 1f
  fun kick(w: Float) { av += w }
  fun step(gx: Float, gy: Float, dt: Float) {
    if (abs(gx) > .12f) side = sign(gx)
    val target = (if (gy >= .05f || abs(gx) < .05f && gy > -.05f) atan2(gx, max(.05f, gy)) * reach
                  else side * abs(atan2(gx, gy)) * reach).coerceIn(-limit, limit)
    av += ((target - a) * stiff - av * damp) * dt; a += av * dt; if (abs(a) > limit) { a = limit * sign(a); av *= -.3f } }
}

/** One stone of the pebble tower: stacked while it is steady, then a free thing that slides, falls and rolls. [tone]
 *  is 0, 1 or 2, the theme's main, lit or dark stone colour. */
class Pebble(var x: Float, var y: Float, val rx: Float, val ry: Float, val tone: Int) {
  var vx = 0f; var vy = 0f; var a = 0f; var av = 0f; var under: Pebble? = null; var free = false
  fun draw(cv: PxCanvas, th: PxTheme) { val ca = cos(a); val sa = sin(a); val r = max(rx, ry) + 1
    val main = if (tone == 1) th.stoneLit else th.stone
    for (j in floor(y - r).toInt()..ceil(y + r).toInt()) for (i in floor(x - r).toInt()..ceil(x + r).toInt()) {
      val dx = i + .5f - x; val dy = j + .5f - y; val u = (dx * ca + dy * sa) / rx; val w = (-dx * sa + dy * ca) / ry; val d = u * u + w * w
      if (d <= 1f) cv[i, j] = if (w > .35f && d > .3f) th.stoneDark else if (u < -.1f && w < -.2f && d < .8f && tone != 1) th.stoneLit else main } }
}

/**
 * A room theme: every colour of the room, by what it is. The sprites' role letters: L leaf, l midrib, h lit leaf
 * edge; P pot, p its shadow, q its lit rim; W window and shelf wood, w its lit edge; F cabinet, f its dark lines, g
 * its lit top and handles; K k j three book colours; S lamp shade, s its dark edge, B its glowing mouth, b the bulb's
 * light; A the lamp's arm.
 */
data class PxTheme(val name: String, val outside: Int, val frameOuter: Int, val frame: Int, val frameHot: Int, val glint: Boolean,
  val wall: Int, val wallShade: Int, val floor: Int, val floorTop: Int, val floorLit: Int, val glow: Int, val glowHot: Int,
  val sky: Int, val star: Int, val starHot: Int, val stone: Int, val stoneLit: Int, val stoneDark: Int, val pip: PipInk, val roles: Map<Char, Int>) {
  fun role(k: Int): Int = roles[k.toChar()] ?: wall
  companion object {
    private fun m(vararg p: Pair<Char, Int>) = p.toMap()
    /** The amber CRT room with yellow Pip on the floor: one ramp of oranges on umber, a yellow lamp cone. */
    val AMBER = PxTheme("amber", PxPalette.NIGHT, PxPalette.RUST, PxPalette.EMBER, PxPalette.AMBER, false,
      PxPalette.UMBER, PxPalette.NIGHT, PxPalette.EMBER, PxPalette.AMBER, PxPalette.YELLOW, PxPalette.AMBER, PxPalette.YELLOW,
      PxPalette.NIGHT, PxPalette.AMBER, PxPalette.LEMON, PxPalette.EMBER, PxPalette.YELLOW, PxPalette.RUST, PipInk.YELLOW,
      m('L' to PxPalette.EMBER, 'l' to PxPalette.RUST, 'h' to PxPalette.AMBER, 'P' to PxPalette.EMBER, 'p' to PxPalette.RUST, 'q' to PxPalette.YELLOW,
        'W' to PxPalette.RUST, 'w' to PxPalette.EMBER, 'F' to PxPalette.EMBER, 'f' to PxPalette.RUST, 'g' to PxPalette.AMBER,
        'K' to PxPalette.EMBER, 'k' to PxPalette.AMBER, 'j' to PxPalette.YELLOW, 'S' to PxPalette.EMBER, 's' to PxPalette.RUST, 'B' to PxPalette.YELLOW, 'b' to PxPalette.LEMON, 'A' to PxPalette.RUST))
    /** The navy room: deep navy walls, orange floor and accents, a glint on the frame. Mint Pip. */
    val NAVY = PxTheme("navy", PxPalette.NIGHT, PxPalette.INK, PxPalette.NAVY, PxPalette.YELLOW, true,
      PxPalette.INK, PxPalette.NIGHT, PxPalette.EMBER, PxPalette.ORANGE, PxPalette.AMBER, PxPalette.AMBER, PxPalette.YELLOW,
      PxPalette.NIGHT, PxPalette.YELLOW, PxPalette.CREAM, PxPalette.RUST, PxPalette.EMBER, PxPalette.UMBER, PipInk.MINT,
      m('L' to PxPalette.NAVY, 'l' to PxPalette.INK, 'h' to PxPalette.EMBER, 'P' to PxPalette.EMBER, 'p' to PxPalette.RUST, 'q' to PxPalette.AMBER,
        'W' to PxPalette.NAVY, 'w' to PxPalette.EMBER, 'F' to PxPalette.NAVY, 'f' to PxPalette.INK, 'g' to PxPalette.EMBER,
        'K' to PxPalette.EMBER, 'k' to PxPalette.AMBER, 'j' to PxPalette.TEAL, 'S' to PxPalette.EMBER, 's' to PxPalette.RUST, 'B' to PxPalette.YELLOW, 'b' to PxPalette.LEMON, 'A' to PxPalette.RUST))
    /** The tall orange room: two tones, amber and dark teal, lemon light. Yellow Pip, framed by his mint plates. */
    val ORANGE = PxTheme("orange", PxPalette.NIGHT, PxPalette.NIGHT, PxPalette.DARK_TEAL, PxPalette.AMBER, false,
      PxPalette.AMBER, PxPalette.DARK_TEAL, PxPalette.DARK_TEAL, PxPalette.AMBER, PxPalette.LEMON, PxPalette.LEMON, PxPalette.CREAM,
      PxPalette.NIGHT, PxPalette.LEMON, PxPalette.CREAM, PxPalette.LEMON, PxPalette.CREAM, PxPalette.DARK_TEAL, PipInk.YELLOW,
      m('L' to PxPalette.DARK_TEAL, 'l' to PxPalette.NIGHT, 'h' to PxPalette.LEMON, 'P' to PxPalette.DARK_TEAL, 'p' to PxPalette.NIGHT, 'q' to PxPalette.LEMON,
        'W' to PxPalette.DARK_TEAL, 'w' to PxPalette.LEMON, 'F' to PxPalette.DARK_TEAL, 'f' to PxPalette.NIGHT, 'g' to PxPalette.LEMON,
        'K' to PxPalette.LEMON, 'k' to PxPalette.DEEP_TEAL, 'j' to PxPalette.CREAM, 'S' to PxPalette.DARK_TEAL, 's' to PxPalette.NIGHT, 'B' to PxPalette.LEMON, 'b' to PxPalette.CREAM, 'A' to PxPalette.DARK_TEAL))
    val ALL = listOf(AMBER, NAVY, ORANGE)
  }
}

/**
 * Pip's room, laid out after his amber favourite: a rounded glowing frame, a four-pane window of stars, a shelf of
 * books, a big leafy plant, a desk lamp on a small cabinet throwing a warm cone, and a pebble tower in its light. Pip
 * falls about in it with Fall.kt (the wallpaper's physics, unchanged apart from where he goes back to), and the loose
 * things answer the same gravity. World lights; the floor is at [floor]. One face unit is [scale] lights (.75: his
 * round head is about 18 lights across). [theme] recolours all of it.
 */
class PxRoom(val cv: PxCanvas, val scale: Float = .75f, seed: Int = 3, var theme: PxTheme = PxTheme.AMBER, val bottom: Int = 106) {
  /** The inside of the frame, in world lights: like his favourites, a room floating in the dark middle of the screen.
   *  [bottom] makes it taller (the app fills the space it has, 2 January 2027); the window and shelf hang from the
   *  ceiling and the furniture stands on the floor, so only the wall between them grows. */
  val left = 5; val right = 67; val top = 42; val floor = bottom - 10
  private val rnd = Random(seed)
  val pip = PxPip(seed + 1); val fall = Fall()
  /** Where Pip is when someone else moves him (the app: Lights.kt's slide and turn), in world lights; null: Fall.kt does. */
  class Placed(var x: Float = 36f, var y: Float = 80f, var angle: Float = 0f, var squash: Float = 0f)
  var placed: Placed? = null
  /** Leaves everything outside the frame clear (-1), so the room floats on the app's own colour. */
  var clear = false
  /** His box for Fall.kt, in face units: the inside of the frame, less the part of his round head that is wider than
   *  Fall.kt's box (Room.HW) on each side, from the ceiling to the floor. [ox] puts it in the world. */
  private val over = PipStyle().rx - PxPip.HW
  val ox = left / scale + over
  val box = Room((right - left) / scale - 2 * over, floor / scale)
  val homeX = 36f / scale - ox; val homeY = floor / scale - PxPip.HH - .5f
  val plant = Sway(34f, 3.6f, .45f, .55f); val lampHead = Sway(48f, 4.4f, .22f, .3f); val books = List(5) { Sway(60f + it * 3, 7f, .9f, .42f) }
  val pebbles = mutableListOf<Pebble>()
  private val sense = Sense().apply { roam = true }
  /** A shaken phone jostles him a little (world lights). */
  var jx = 0f; var jy = 0f
  var px = homeX; var py = homeY; private var lastPx = px; private var lastPy = py; var pipVx = 0f; var pipVy = 0f; private var first = true
  /** Stars in the window's four panes (x, y inside the glass, kind 0 a dot, 1 a cross, and a phase). */
  private val stars = listOf(Triple(3, 3, 1), Triple(8, 5, 0), Triple(5, 12, 0), Triple(16, 2, 0), Triple(19, 5, 1), Triple(15, 12, 1), Triple(21, 13, 0), Triple(2, 14, 0), Triple(9, 13, 0))
  private val phases = List(stars.size) { rnd.nextFloat() * 6.28f }
  init { fall.rest = { _, _ -> Spot("home", homeX, homeY) }
    var under: Pebble? = null; var y = floor.toFloat()
    // the tower of his amber favourite: flat stones, widest at the bottom, a small one on top
    for ((k, rx) in listOf(3.8f, 3.3f, 2.9f, 2.5f, 2.1f, 1.5f).withIndex()) { val ry = if (k == 5) 1.3f else 1.15f
      y -= ry; val p = Pebble(50f + (k % 2) * .3f, y, rx, ry, k % 2); p.under = under; pebbles += p; under = p; y -= ry } }

  /** One step of the room. gx, gy: gravity on the screen in g (PaperGravity). lin: how hard the phone is being shaken, in g. */
  fun step(t: Float, dt: Float, gx: Float, gy: Float, lin: Float) {
    sense.gravity = PaperGravity(gx, gy)
    val held = placed
    if (held != null) { px = held.x / scale - ox; py = held.y / scale }
    else if (fall.step(box, px, py, dt, sense)) { px = fall.x; py = fall.y } else { px = homeX; py = homeY }
    // the first step has no speed: wherever he starts, he did not fly there
    if (first) { lastPx = px; lastPy = py; first = false }
    pipVx = (px - lastPx) / max(dt, 1e-3f) * scale; pipVy = (py - lastPy) / max(dt, 1e-3f) * scale; lastPx = px; lastPy = py
    val shake = lin * (if (rnd.nextBoolean()) 1f else -1f)
    plant.step(gx, gy, dt); lampHead.step(gx, gy, dt); books.forEach { it.step(gx, gy, dt) }
    if (lin > .05f) { plant.kick(shake * 9f * dt * 60f * .1f); lampHead.kick(-shake * 7f * dt * 6f); books.forEachIndexed { k, b -> b.kick((if (k % 2 == 0) shake else -shake) * 5f * dt * 6f) } }
    stepPebbles(dt, gx, gy, lin) }

  /** Where he is in the world (his face's centre before the lift). */
  val wx get() = (px + ox) * scale
  val wy get() = py * scale

  private fun stepPebbles(dt: Float, gx: Float, gy: Float, lin: Float) { val G = 160f; val lo = left.toFloat(); val hi = right.toFloat()
    for (p in pebbles) {
      val u = p.under
      if (!p.free) {
        // sitting on the one below (or the floor): friction holds it until the slope or a shake beats it
        val slope = gx / max(.2f, gy)
        val grip = if (u == null) .9f else .34f + .05f * (5 - pebbles.indexOf(p))
        // upside down or on its side nothing holds the tower up: it comes apart and falls the way gravity goes
        // (only once gravity clearly points somewhere: flat on a table the tower just stands)
        if (gy < .3f && hypot(gx, gy) > .38f) { p.free = true; p.av = (rnd.nextFloat() - .5f) * 4f; continue }
        if (abs(slope) > grip || lin > .55f) p.vx += (G * gx * .35f + lin * (rnd.nextFloat() - .5f) * 90f) * dt else p.vx *= exp(-dt * 12f)
        p.x += p.vx * dt; p.a += (slope * .25f - p.a) * min(1f, dt * 8f)
        val base = u?.x ?: p.x
        if (u != null && abs(p.x - base) > u.rx * .85f) { p.free = true; p.av = sign(p.x - base) * 3f }
        if (u == null) { p.x = p.x.coerceIn(lo + p.rx, hi - p.rx); if (abs(slope) <= grip) p.vx = 0f }
        if (u != null && u.free) p.free = true
        if (u != null && !p.free) p.y = u.y - u.ry - p.ry
      } else {
        p.vx += G * gx * dt; p.vy += G * gy * dt; p.vx *= exp(-dt * .8f)
        p.x += p.vx * dt; p.y += p.vy * dt; p.a += p.av * dt; p.av *= exp(-dt * .9f)
        // the floor, the ceiling and both walls: whichever gravity presses it against is where it comes to rest
        val ground = floor - p.ry; val roof = top + p.ry
        if (p.y >= ground) { p.y = ground; if (p.vy > 0) p.vy *= -.28f; if (abs(p.vy) < 6f) p.vy = 0f; if (gy > 0f) { p.vx *= exp(-dt * 3.5f); p.av = p.vx / p.rx; p.a = p.a * exp(-dt * 2f) } }
        if (p.y <= roof) { p.y = roof; if (p.vy < 0) p.vy *= -.28f; if (abs(p.vy) < 6f) p.vy = 0f; if (gy < 0f) { p.vx *= exp(-dt * 3.5f); p.av = -p.vx / p.rx } }
        if (p.x < lo + p.rx) { p.x = lo + p.rx; p.vx = abs(p.vx) * .3f; if (gx < 0f) { p.vy *= exp(-dt * 3.5f); p.av = -p.vy / p.rx } }
        if (p.x > hi - p.rx) { p.x = hi - p.rx; p.vx = -abs(p.vx) * .3f; if (gx > 0f) { p.vy *= exp(-dt * 3.5f); p.av = p.vy / p.rx } }
        if (lin > .2f && p.y >= ground - .1f) { p.vy -= lin * rnd.nextFloat() * 30f; p.vx += lin * (rnd.nextFloat() - .5f) * 40f }
      }
      // Pip bumps whatever he lands on
      if (abs(p.x - wx) < (PxPip.HW + 1) * scale + p.rx * .5f && abs(p.y - wy) < (PxPip.HH + 1) * scale && hypot(pipVx, pipVy) > 8f) { p.free = true; p.vx += pipVx * .06f; p.vy -= 12f * dt * 10f }
    }
    // stones lying on the floor or the ceiling keep apart along it; stones against a wall keep apart up and down it
    for (roof in listOf(false, true)) { val lying = pebbles.filter { it.free && if (roof) it.y <= top + it.ry + .5f else it.y >= floor - it.ry - .5f }.sortedBy { it.x }
      for (k in 1 until lying.size) { val a = lying[k - 1]; val b = lying[k]; val gap = a.rx + b.rx - (b.x - a.x); if (gap > 0) { a.x -= gap / 2; b.x += gap / 2 } } }
    for (side in listOf(false, true)) { val lying = pebbles.filter { it.free && if (side) it.x >= hi - it.rx - .5f else it.x <= lo + it.rx + .5f }.sortedBy { it.y }
      for (k in 1 until lying.size) { val a = lying[k - 1]; val b = lying[k]; val gap = a.rx + b.rx - (b.y - a.y); if (gap > 0) { a.y -= gap / 2; b.y += gap / 2 } } } }

  private fun inside(i: Int, j: Int) = i in left until right && j in top until bottom

  /** The lamp: where its shade hangs (its pivot), and the angle its mouth points (0 straight down, positive to the left). */
  private val lampX get() = 56f; private val lampY get() = floor - 28f
  private val lampAim get() = .26f + lampHead.a

  /** The whole room, then Pip in it. */
  fun draw(t: Float, lampOn: Float = 1f) { val c = cv; val th = theme
    c.fill(if (clear) -1 else th.outside)
    // a flat wall, and the floor with its lit edge
    for (j in top until floor) for (i in left until right) c[i, j] = th.wall
    for (j in floor until bottom) for (i in left until right) c[i, j] = if (j == floor) th.floorTop else if (th.name == "orange" && (j - floor) % 5 == 3) th.floorTop else th.floor
    window(t); shelf()
    // the lamp's cone of light on the wall and the floor, dithered (no gradients), brightest near the shade
    // (a trapezoid from the shade's mouth, as in his amber favourite: solid light, hotter near the lamp, a dithered edge)
    if (lampOn > 0f) { val ux = -sin(lampAim); val uy = cos(lampAim); val mx = lampX + ux * 6f; val my = lampY + uy * 6f
      for (j in top until bottom) for (i in left until right) { val dx = i + .5f - mx; val dy = j + .5f - my
        val along = dx * ux + dy * uy; val across = abs(dx * uy - dy * ux); if (along < 0f) continue
        val edge = 3.6f + along * .28f - across; if (edge < -1f) continue
        val k = lampOn * (edge + 1f).coerceIn(0f, 1.5f) / 1.5f * (1.3f - along / 60f).coerceIn(0f, 1f); val b = Bayer.at(i, j); val fl = j >= floor
        if (fl) { val hx = mx + ux * (floor - my) / uy; val half = 3.6f + (floor - my) / uy * .28f
          val e = hypot((i + .5f - hx) / (half + 1f), (j + .5f - floor - .5f) / 4.5f); if (e < .8f || (e < 1f && b < .5f)) c[i, j] = th.floorLit } else if (k > .78f && along < 12f) c[i, j] = th.glowHot else if (k > .2f + b * .5f) c[i, j] = th.glow } }
    plantDraw(); cabinet(); lamp()
    for (p in pebbles) p.draw(c, th)
    // a one-light dark outline keeps his round head apart from the lamp's yellow light behind him
    val held = placed
    pip.draw(c, wx + jx, wy + jy, scale, held?.angle ?: fall.angle, held?.squash ?: fall.squash, th.pip.copy(rim = PxPalette.NIGHT), t, lift = PxPip.LIFT)
    frame() }

  /** The rounded device frame of his favourites: a dark outer line, the frame, and a hot inner line (or a glint). */
  private fun frame() { val c = cv; val th = theme; val x0 = left - 4; val x1 = right + 4; val y0 = top - 4; val y1 = bottom + 4; val r = 7f
    for (j in y0 until y1) for (i in x0 until x1) { if (inside(i, j)) continue
      val qx = max(max(x0 + r - (i + .5f), (i + .5f) - (x1 - r)), 0f); val qy = max(max(y0 + r - (j + .5f), (j + .5f) - (y1 - r)), 0f); val d = r - hypot(qx, qy)
      if (d < 0f) continue
      // depth into the frame from its outside edge
      val depth = min(min(i - x0, x1 - 1 - i), min(j - y0, y1 - 1 - j)).toFloat().let { if (qx > 0 && qy > 0) d else it }
      c[i, j] = when { depth < 1f -> th.frameOuter; depth < 3f -> th.frame
        else -> if (!th.glint || (i + j < x0 + y0 + 30 && (i < left + 10 || j < top + 8))) th.frameHot else th.frame } }
    // the handheld's casing above the screen, as on his amber favourite: a label plate and two knobs
    val cy0 = y0 - 7; for (j in cy0 until y0) for (i in x0 + 2 until x1 - 2) { val corner = (j - cy0 < 2) && (i < x0 + 4 || i >= x1 - 4); if (!corner || (j - cy0 == 1 && (i == x0 + 3 || i == x1 - 4))) c[i, j] = th.frameOuter }
    c.rect(x0 + 4, cy0 + 2, x1 - 4, y0, th.frame); c.rect(x0 + 7, cy0 + 3, x0 + 21, cy0 + 6, th.frameOuter); c.rect(x0 + 8, cy0 + 4, x0 + 20, cy0 + 5, th.frameHot)
    for (k in 0..1) { val kx = x1 - 9 - k * 6; c.rect(kx, cy0 + 3, kx + 3, cy0 + 6, th.frameOuter); c[kx + 1, cy0 + 4] = th.frameHot } }

  // his favourites' window: four panes of night with little crosses and dots for stars, a deep frame and a sill
  private fun window(t: Float) { val c = cv; val th = theme; val x0 = 25; val y0 = top + 5; val w = 24; val h = 16
    c.rect(x0 - 2, y0 - 2, x0 + w + 2, y0 + h + 2, th.role('W'.code)); c.rect(x0 - 1, y0 - 1, x0 + w + 1, y0 + h + 1, th.role('w'.code))
    c.rect(x0, y0, x0 + w, y0 + h, th.sky)
    for ((k, st) in stars.withIndex()) { val (i, j, kind) = st; val tw = sin(t * 1.5f + phases[k]); val sx = x0 + i; val sy = y0 + j
      if (kind == 1) { if (tw > -.7f) { c[sx, sy] = th.starHot; val q = if (tw > .2f) th.starHot else th.star; c[sx - 1, sy] = q; c[sx + 1, sy] = q; c[sx, sy - 1] = q; c[sx, sy + 1] = q } }
      else if (tw > -.4f) c[sx, sy] = if (tw > .6f) th.starHot else th.star }
    c.rect(x0 + w / 2 - 1, y0, x0 + w / 2 + 1, y0 + h, th.role('W'.code)); c.rect(x0, y0 + h / 2 - 1, x0 + w, y0 + h / 2 + 1, th.role('W'.code))
    c.rect(x0 - 3, y0 + h + 2, x0 + w + 3, y0 + h + 4, th.role('W'.code)); c.rect(x0 - 3, y0 + h + 2, x0 + w + 3, y0 + h + 3, th.role('w'.code)) }

  // a short shelf high on the right with five books that lean with the phone
  private fun shelf() { val c = cv; val th = theme; val x0 = 51; val x1 = 67; val y0 = top + 19
    c.rect(x0, y0, x1, y0 + 2, th.role('W'.code)); c.rect(x0, y0, x1, y0 + 1, th.role('w'.code))
    val spots = listOf(52, 55, 58, 62, 65)
    for ((k, bx) in spots.withIndex()) { val sp = PxSprites.BOOKS[k]; val a = books[k].a + if (k == 4) -.32f else 0f; val low = a < 0
      val pxv = if (low) 0f else sp.w.toFloat(); sp.drawTurned(c, pxv, sp.h.toFloat(), bx + pxv, y0.toFloat(), a) { th.role(it) } } }

  private fun plantDraw() { val c = cv; val th = theme; val pot = PxSprites.POT; val px0 = 6; val py0 = floor - pot.h
    PxSprites.LEAVES.drawTurned(c, 11.5f, PxSprites.LEAVES.h.toFloat(), px0 + pot.w / 2f, py0 + 1f, plant.a) { th.role(it) }
    pot.draw(c, px0, py0) { th.role(it) } }

  // the small cabinet the lamp stands on: two drawers with handles, lit along its top
  private fun cabinet() { val c = cv; val th = theme; val x0 = 53; val x1 = 66; val y0 = floor - 14
    val F = th.role('F'.code); val f = th.role('f'.code); val g = th.role('g'.code)
    c.rect(x0, y0, x1, floor, F); c.rect(x0, y0, x1, y0 + 1, g)
    for (d in 0..1) { val dy = y0 + 2 + d * 6; c.rect(x0 + 1, dy, x1 - 1, dy + 1, f); c.rect(x0 + 1, dy + 5, x1 - 1, dy + 6, f); c.rect(x0 + 1, dy, x0 + 2, dy + 6, f); c.rect(x1 - 2, dy, x1 - 1, dy + 6, f)
      c.rect(x0 + 5, dy + 2, x0 + 8, dy + 3, g) } }

  // the desk lamp: a foot on the cabinet, an arm up and over, and its dome shade aimed down and left at the floor
  private fun lamp() { val c = cv; val th = theme; val A = th.role('A'.code)
    val fy = floor - 14; c.rect(60, fy - 2, 65, fy, A); c.rect(61, fy - 3, 64, fy - 2, A)
    // the arm: up from the foot to an elbow, then across to the shade's pivot, which moves as the head sways
    val ex = 63f; val ey = floor - 25f; val hx = lampX + sin(lampHead.a) * 2f; val hy = lampY
    fun line(ax: Float, ay: Float, bx: Float, by: Float) { val n = max(abs(bx - ax), abs(by - ay)).toInt().coerceAtLeast(1); for (k in 0..n) { val u = k / n.toFloat(); c[(ax + (bx - ax) * u).toInt(), (ay + (by - ay) * u).toInt()] = A } }
    line(62.5f, fy - 3f, ex, ey); line(ex, ey, hx + 2f, hy - 1f); c[ex.toInt(), ey.toInt()] = th.role('g'.code)
    PxSprites.LAMP_SHADE.drawTurned(c, 5.5f, 1f, hx, hy, lampAim) { th.role(it) } }
}

/** The room's sprites, as data, in role letters (PxTheme). Their shapes come from the amber-Pip favourite, quantised to
 *  the grid with tools/newlook_quantise.py and cleaned by hand: the radial plant with darker midribs and edges lit from
 *  the lamp's side, the rimmed pot with a dithered shadow, the dome shade, the books. The window, shelf, cabinet, arm
 *  and stones are plain shapes drawn in code on the same grid. */
object PxSprites {
  val LEAVES = PxSprite(listOf(
    "..........LLh..........",
    ".........LLlhh.........",
    ".........LLlhh.........",
    "..LL.....LLlhh.....LLh.",
    "..LLLh....Llh....LLLlh.",
    "..LLllLh..Llh..LLLllhh.",
    "...LLllLh.Llh.LLLllhh..",
    "....LLLlLhLlhLLLlLhh...",
    "......LLlhLlhLlLh......",
    "LLLL...LLllllhh...hhhh.",
    "LLllLLhhh.lll.hhhhLLLLh",
    "Lhlllllllllllllllllllhh",
    ".LLLLLLLLL.l.hhLLLLLLh.",
    "....LLLLLLhlLlhhLLLL...",
    ".....LLLlLhlLLlhhh.....",
    "....LLLllh.l.Llllhh....",
    "...LLLlhh..l..LLLlhh...",
    "...LLhh....l....LLLh...",
    "...........l...........",
    "...........l...........",
    "...........l..........."), roles = true)
  val POT = PxSprite(listOf(
    "pPPPPPPPPPPPqqq",
    "pPPPPPPPPPPPPPq",
    ".ppppppppppppp.",
    ".pPpPPPPPPPPPq.",
    ".PpPPPPPPPPPPq.",
    ".pPpPPPPPPPPPq.",
    ".PpPPPPPPPPPPq.",
    "..pPpPPPPPPPq..",
    "..PpPPPPPPPPq..",
    "..pPpPPPPPPPq..",
    "..PpPPPPPPPPq..",
    "..ppppppppppp.."), roles = true)
  /** Upright, mouth down; drawn turned by the lamp's aim. */
  val LAMP_SHADE = PxSprite(listOf(
    "....sSs....",
    "..sSSSSSs..",
    ".sSSSSSSSs.",
    "sSSSSSSSSSs",
    "sSSSSSSSSSs",
    "BBBBBBBBBBB",
    ".bbbbbbbbb.",
    "...bbbbb..."), roles = true)
  val BOOKS = listOf(
    PxSprite(listOf("KK", "KK", "kk", "KK", "KK", "KK", "kk", "KK"), roles = true),
    PxSprite(listOf("jj", "jj", "jj", "KK", "jj", "jj"), roles = true),
    PxSprite(listOf("kkk", "kkk", "KkK", "kkk", "kkk", "kkk", "KkK", "kkk", "kkk"), roles = true),
    PxSprite(listOf("KK", "jj", "KK", "KK", "KK", "jj", "KK"), roles = true),
    PxSprite(listOf("jj", "kk", "jj", "jj", "jj", "jj", "kk"), roles = true))
  /** A small phone, for showing which way the phone is being held in a demo (palette digits). */
  val PHONE = PxSprite(listOf("8888888", "8000008", "8000008", "8000008", "8000008", "8000008", "8000008", "8000008", "8000008", "8000008", "8888888", "8880888"))
}
