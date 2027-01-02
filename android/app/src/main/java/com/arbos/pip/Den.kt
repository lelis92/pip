package com.arbos.pip

import kotlin.math.*

/*
 * Pip's den: the beta view since 0.30 (NewLook.kt). The owner's words of 2 January 2027: "can we literally use this
 * image to recreate the beta version? This room, these colors, this pip, this aspect ratio.. add the day and night
 * cycle." The image is ~/Pictures/pip/new-look/beta2-reference/reference-room-and-pip.jpg, pixel art at about 5.6 of
 * its pixels a light; quantised to its own six colours at 128 by 228 lights it is faithful (tools/den_quantise.py).
 * Everything here is measured from that grid, then drawn again by hand as clean pixels: the handheld device (its
 * casing, amber bezel, lemon screen line, the yellow pill and the round button), and every object in the room as its
 * own sprite, so it can move. The room lives in DenRoom.kt, Pip in DenPip.kt, the day in DenSky.kt, physics in
 * DenPhysics.kt. Pure Kotlin: the app and the computer demos draw the same lights.
 *
 * Coordinates are the device's lights: 124 across, 166 down (the reference's x 2..125, y 26..191), y downward. A taller
 * phone gets a taller device: [DenFrame.grow] rows are added to the straight part of its sides, and the room inside
 * grows by the same, in the wall between the window and the floor.
 */

/** Whatever carries him about under real gravity (the 0.29 room's PxBody, the den's DenPip): LightFace takes his turn,
 *  squash, alarm and speed from it. */
interface Tumble { val angle: Float; val squash: Float; val turning: Boolean; val speed: Float }

/** The den's size for a box [aspect] tall for its width: extra rows if the box is taller than the device. */
fun denGrow(aspect: Float) = ((aspect * DenFrame.W - DenFrame.H0).toInt()).coerceIn(0, 60)

/** The colours, and only these: the reference's own six (k-means on the image, checked by eye), and Aphrodite's seven
 *  for the day (beta2/aphrodite-palette.md): deep teal, teal, sky teal, pale teal, peach, burnt orange, rust; and her five
 *  for 0.31's times of day (beta3/aphrodite-light-v2.md): honey and sunlight (day), dawn rose (dawn), coral and plum (dusk). */
object DenPal {
  const val BLACK = 0; const val DARK_TEAL = 1; const val AMBER = 2; const val YELLOW = 3; const val LEMON = 4; const val CREAM = 5
  const val DEEP = 6; const val TEAL = 7; const val SKY = 8; const val SKY_HI = 9; const val PEACH = 10; const val ORANGE = 11; const val RUST = 12
  const val HONEY = 13; const val SUNLIGHT = 14; const val ROSE = 15; const val CORAL = 16; const val PLUM = 17
  const val NIGHT_SKY = DEEP
  val RGB = intArrayOf(0x010F1C, 0x093F40, 0xFCA31B, 0xF8D13C, 0xFBF861, 0xFAFBDD,
    0x04262E, 0x15676A, 0x3E9C98, 0xA9DCCB, 0xFDC58C, 0xE27618, 0x8C3E0E,
    0xFDB840, 0xFEE6A2, 0xD98E78, 0xF58766, 0x5B2F4E)
  val NAMES = listOf("black", "dark teal", "amber", "yellow", "lemon", "cream", "deep teal", "teal", "sky teal", "pale teal", "peach", "burnt orange", "rust",
    "honey", "sunlight", "dawn rose", "coral", "plum")
  /** Aphrodite's letters for them. */
  const val KEYS = "kdaylcnmspeorhbwgu"
}

/**
 * Materials: what a drawn light is made of, before the light of the moment colours it. A picture holds palette
 * indices below [LIT] (drawn as they are: the sky, the sun, the bulb) and materials from [LIT] up, one per letter of the
 * reference's own colours, as the lamp lit them in the reference: k black, d dark teal, a amber, y yellow, l lemon,
 * c cream.
 */
object DenMat {
  /** Above every palette index (18 colours since 0.31). */
  const val LIT = 32
  const val K = LIT; const val D = LIT + 1; const val A = LIT + 2; const val Y = LIT + 3; const val L = LIT + 4; const val C = LIT + 5
  /** A sprite letter as a material or a fixed colour: capitals E, Y... are lights that shine by themselves. */
  fun of(ch: Char): Int = when (ch) {
    'k' -> K; 'd' -> D; 'a' -> A; 'y' -> Y; 'l' -> L; 'c' -> C
    'E' -> DenPal.LEMON; 'Y' -> DenPal.YELLOW; 'A' -> DenPal.AMBER; 'C' -> DenPal.CREAM; 'K' -> DenPal.BLACK; 'D' -> DenPal.DARK_TEAL
    't' -> DenPal.TEAL; 'o' -> DenPal.ORANGE; 'r' -> DenPal.RUST; 'n' -> DenPal.DEEP
    else -> -1 }
}

/**
 * How a material looks in each light, by the phase of the day: level 0 unlit, 1 dim, 2 lamp-lit (at night the
 * reference exactly), 3 bright. Aphrodite's tables (beta2/aphrodite-palette.md section 2), one string per level in
 * the letter order k d a y l c.
 */
object DenLight {
  private val TABLES = mapOf(
    // 0.31 (beta3/aphrodite-light-v2.md): dawn a cool rose fill with teal shade, peach by the window, a gold sun line;
    // day amber far off, honey near the window, a sunlight shaft; dusk rust corners, burnt orange, the lamp, a coral sun
    DenSky.Phase.DAWN to listOf("knmmmc", "kmweyc", "kmeylc", "kmylcc"),
    DenSky.Phase.DAY to listOf("kdoayc", "kmaylc", "kmhylc", "kmblcc"),
    DenSky.Phase.DUSK to listOf("knrroc", "kdoayc", "kdaylc", "kdgylc"),
    DenSky.Phase.NIGHT to listOf("kndddc", "kdoayc", "kdaylc", "kdyllc"))
  private val LUT: Array<Array<IntArray>> = Array(4) { p -> val t = TABLES.getValue(DenSky.Phase.entries[p]); Array(4) { l -> IntArray(6) { m -> DenPal.KEYS.indexOf(t[l][m]) } } }
  fun colour(code: Int, level: Int, phase: DenSky.Phase = DenSky.Phase.NIGHT): Int =
    if (code < DenMat.LIT) code else LUT[phase.ordinal][level.coerceIn(0, 3)][code - DenMat.LIT]
}

/** Ordered dithering (no blending: every light stays one palette colour). */
object DenBayer { private val M = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)
  fun at(i: Int, j: Int) = (M[(j and 3) * 4 + (i and 3)] + .5f) / 16f }

/** A picture in data, one letter a light ('.' clear), turned into materials. */
class DenSprite(rows: List<String>) {
  val h = rows.size; val w = rows.maxOf { it.length }
  val c = IntArray(w * h) { -1 }
  init { rows.forEachIndexed { j, r -> r.forEachIndexed { i, ch -> c[j * w + i] = DenMat.of(ch) } } }
  operator fun get(i: Int, j: Int) = if (i in 0 until w && j in 0 until h) c[j * w + i] else -1
  /** Its top-left at (x, y), optionally mirrored. */
  fun draw(p: DenPicture, x: Int, y: Int, flip: Boolean = false, mask: Int = 0) { for (j in 0 until h) for (i in 0 until w) { val k = this[if (flip) w - 1 - i else i, j]; if (k >= 0) p.put(x + i, y + j, k, mask) } }
  /** Turned by [a] about its own light (px, py), which lands on the world point (wx, wy). Nearest light: crisp. A turn
   *  within about a degree of a quarter turn is drawn square, so a thing at rest never shows a ragged edge. */
  fun drawTurned(p: DenPicture, px: Float, py: Float, wx: Float, wy: Float, a0: Float, flip: Boolean = false, mask: Int = 0) {
    val q = (a0 / (PI.toFloat() / 2)).roundToInt(); val a = if (abs(a0 - q * PI.toFloat() / 2) < .035f) q * PI.toFloat() / 2 else a0
    val ca = cos(a); val sa = sin(a)
    if (abs(sa) < 1e-4f && ca > 0) { val x0 = (wx - px).roundToInt(); val y0 = (wy - py).roundToInt(); draw(p, x0, y0, flip, mask); return }
    val r = hypot(max(px, w - px), max(py, h - py)) + 1
    for (j in floor(wy - r).toInt()..ceil(wy + r).toInt()) for (i in floor(wx - r).toInt()..ceil(wx + r).toInt()) {
      val dx = i + .5f - wx; val dy = j + .5f - wy; val sx = dx * ca + dy * sa + px; val sy = -dx * sa + dy * ca + py
      val fx = floor(sx).toInt(); val k = this[if (flip) w - 1 - fx else fx, floor(sy).toInt()]; if (k >= 0) p.put(i, j, k, mask) } }
}

/** The picture being drawn: a code a light (a palette index, or a material from DenMat.LIT), and for each light which
 *  layer drew it (the room behind, or a thing in it: a thing casts a shadow on the room behind). */
class DenPicture(val w: Int, val h: Int) {
  val code = IntArray(w * h); val layer = ByteArray(w * h)
  /** Half-lights over the lights (2w by 2h, palette indices, -1 none): Pip's finer face (0.32). A light drawn over
   *  them clears them, so a thing in front of his face hides it. */
  val fine = IntArray(w * h * 4) { -1 }; private var fineOn = false
  fun clear(c: Int = -1) { code.fill(c); layer.fill(0); if (fineOn) { fine.fill(-1); fineOn = false } }
  fun put(i: Int, j: Int, c: Int, l: Int = 0) { if (i in 0 until w && j in 0 until h && c >= 0) { val q = j * w + i; code[q] = c; layer[q] = l.toByte()
    if (fineOn) { val f = 2 * j * 2 * w + 2 * i; fine[f] = -1; fine[f + 1] = -1; fine[f + 2 * w] = -1; fine[f + 2 * w + 1] = -1 } } }
  /** A half-light at (i, j) of the 2w by 2h grid. */
  fun fine(i: Int, j: Int, c: Int) { if (i in 0 until 2 * w && j in 0 until 2 * h && c >= 0) { if (!fineOn) { fine.fill(-1); fineOn = true }; fine[j * 2 * w + i] = c } }
  val hasFine get() = fineOn
  operator fun get(i: Int, j: Int) = if (i in 0 until w && j in 0 until h) code[j * w + i] else -1
  fun rect(x0: Int, y0: Int, x1: Int, y1: Int, c: Int, l: Int = 0) { for (j in y0 until y1) for (i in x0 until x1) put(i, j, c, l) }
}

/**
 * The handheld device around the room, measured on the reference: its casing (dark teal, lit amber along its top and
 * left edge, a dark seam down its right), the amber bezel, the lemon line where the screen begins, and below the
 * screen the yellow pill (Talk) and the round button with its two bars (his speaker).
 */
class DenFrame(val grow: Int = 0) {
  companion object {
    const val W = 124; const val H0 = 166
    /** Rows are added at this row (the straight part of the sides). */
    const val GROW_AT = 70
    /** The casing's inset from each side, per row, as measured (left and right averaged), top and bottom. */
    private val CASE_TOP = intArrayOf(45, 34, 27, 23, 21, 19, 18, 16, 15, 14, 13, 12, 12, 11, 10, 10, 9, 8, 8, 8, 7, 7, 6, 6, 5, 5, 5, 4, 4, 4, 4, 3, 3, 3, 3, 3, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1)
    private val CASE_BOTTOM = intArrayOf(45, 32, 24, 20, 17, 15, 14, 13, 12, 11, 11, 10, 10, 9, 9, 8, 8, 8, 7, 7, 7, 7, 6, 6, 6, 6, 5, 5, 5, 4, 4, 4, 4, 3, 3, 3, 3, 3, 2, 2, 2, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1)
    /** The room inside the bezel: rows 9 to 140, 11 in from each side where straight, with elliptic corners (measured:
     *  18 across and 44 down at the top, 18 across and 40 down at the bottom). */
    const val IN_TOP = 9; const val IN_BOTTOM = 140; const val IN_SIDE = 11
    /** The pill (Talk) and the round button, in device lights (below the room, so they move down with [grow]). */
    const val PILL_X0 = 41; const val PILL_X1 = 74; const val PILL_Y0 = 153; const val PILL_Y1 = 161
    const val KNOB_X = 99; const val KNOB_Y = 156
  }
  val h = H0 + grow
  /** A device row as the measured row it stands for. */
  private fun src(y: Int) = if (y < GROW_AT) y else if (y < GROW_AT + grow) GROW_AT else y - grow
  fun caseInset(y: Int): Int { val s = src(y); return if (s < CASE_TOP.size) CASE_TOP[s] else if (H0 - 1 - s < CASE_BOTTOM.size) CASE_BOTTOM[H0 - 1 - s] else 0 }
  val inTop = IN_TOP; val inBottom = IN_BOTTOM + grow
  /** The room's inset from each side on row y (device lights), or -1 outside it. */
  fun roomInset(y: Int): Int { if (y < inTop || y > inBottom) return -1
    val fromTop = y - inTop; val fromBottom = inBottom - y
    var e = 0f
    if (fromTop < 44) { val q = (44 - fromTop) / 44f; e = max(e, 18f * (1 - sqrt(max(0f, 1 - q * q)))) }
    if (fromBottom < 40) { val q = (40 - fromBottom) / 40f; e = max(e, 18f * (1 - sqrt(max(0f, 1 - q * q)))) }
    return IN_SIDE + e.roundToInt() }
  fun inRoom(i: Int, j: Int): Boolean { val e = roomInset(j); return e >= 0 && i >= e && i < W - e }
  val pillY0 get() = PILL_Y0 + grow; val pillY1 get() = PILL_Y1 + grow; val knobY get() = KNOB_Y + grow

  /** Distance (in lights, chamfered) from each light outside the room to the room: the bezel's bands follow it. */
  private val dist: IntArray = IntArray(W * h) { 99 }.also { d ->
    for (j in 0 until h) for (i in 0 until W) if (inRoom(i, j)) d[j * W + i] = 0
    // two passes of a 3-4 chamfer, then in whole lights (3 to a light)
    val big = 999; for (q in d.indices) d[q] = if (d[q] == 0) 0 else big
    for (j in 0 until h) for (i in 0 until W) { var v = d[j * W + i]; if (v == 0) continue
      if (i > 0) v = min(v, d[j * W + i - 1] + 3); if (j > 0) v = min(v, d[(j - 1) * W + i] + 3)
      if (i > 0 && j > 0) v = min(v, d[(j - 1) * W + i - 1] + 4); if (i < W - 1 && j > 0) v = min(v, d[(j - 1) * W + i + 1] + 4); d[j * W + i] = v }
    for (j in h - 1 downTo 0) for (i in W - 1 downTo 0) { var v = d[j * W + i]; if (v == 0) continue
      if (i < W - 1) v = min(v, d[j * W + i + 1] + 3); if (j < h - 1) v = min(v, d[(j + 1) * W + i] + 3)
      if (i < W - 1 && j < h - 1) v = min(v, d[(j + 1) * W + i + 1] + 4); if (i > 0 && j < h - 1) v = min(v, d[(j + 1) * W + i - 1] + 4); d[j * W + i] = v }
  }
  /** The device, everything but the room: palette indices, -1 outside the casing and inside the room. */
  val art: IntArray = IntArray(W * h) { -1 }.also { a ->
    // the casing's top edge in each column, for its lit rim
    val top = IntArray(W) { i -> (0 until h).firstOrNull { j -> val c = caseInset(j); i >= c && i < W - c } ?: h }
    for (j in 0 until h) { val c = caseInset(j); for (i in 0 until W) { val q = j * W + i
      if (i < c || i >= W - c) continue
      val d = dist[q]; if (d == 0) continue
      a[q] = when {
        d <= 6 && j >= 17 -> DenPal.LEMON                        // the screen's lemon line (from below the top corners)
        d <= 15 -> DenPal.AMBER                                  // the amber bezel (up top it meets the room directly)
        j - top[i] < 2 && j < 40 -> DenPal.AMBER                 // the casing's lit top edge
        i - c < 2 && j in 20 until h - 46 -> DenPal.AMBER        // and its lit left edge
        i == W - 1 - c - 2 && j in 50 until h - 50 -> DenPal.BLACK // the seam down its right
        else -> DenPal.DARK_TEAL } } }
  }
}

/**
 * The room's things as data, in the reference's letters (k d a y l c; capitals shine by themselves), drawn again by hand
 * from the quantised reference (beta2/q128.png): the shapes, sizes and lit sides are the reference's; stray lights and
 * the wall showing through are cleaned away. Lit from the upper left (the lamp), shadow to the right.
 */
object DenArt {
  /** The big plant's leaves, drawn again from the reference: broad and pointed, lit on top (amber, a yellow edge),
   *  dark underneath, each on its stalk at its lower left (mirrored for the left side). Up: rising at about 40 degrees;
   *  out: level with a drooping tip; small: near the top. */
  val LEAF_UP = DenSprite(listOf(
    "..........kkkk",
    "........kkylyk",
    ".......kyaaadk",
    ".....kkyaaddk.",
    "....kyaaddddk.",
    "...kyaddddddk.",
    "..kyadddddddk.",
    ".kyaddddddkk..",
    ".kaddddddk....",
    "kaddddkkk.....",
    "kdddkk........",
    "kkk..........."))
  val LEAF_OUT = DenSprite(listOf(
    ".....kkkkkkkkk......",
    "...kkyllyyyyyykkk...",
    "..kyaaaaaaaaaaayykk.",
    ".kyaaaaaaaaaaaaaaayk",
    "kyaadddddddddaaaaaak",
    "kaddddddddddddddddk.",
    "kdddddddddddddddkk..",
    ".kkddddddddddkkk....",
    "...kkkkkkkkkk......."))
  val LEAF_DOWN = DenSprite(listOf(
    "kkkkk..........",
    "kyyylykkk......",
    "kdaaaaayyykk...",
    ".kddddaaaaaaykk",
    "..kdddddddddaak",
    "...kkdddddddddk",
    ".....kkddddddk.",
    ".......kkkkkk.."))
  val LEAF_MID = DenSprite(listOf(
    "...kkkkkk....",
    ".kkylyyyykk..",
    "kyaaaaaaaaykk",
    "kadddddddaaak",
    ".kdddddddddk.",
    "..kkkkkkkkk.."))
  val LEAF_SMALL = DenSprite(listOf(
    "..kkkkk..",
    ".kylyyakk",
    "kaaddddak",
    ".kddddkk.",
    "..kkkk..."))
  /** The pot, with its rim: lit on the left, shaded on the right and under the rim (the reference's x 22..45). */
  // the pot (Nemesis, against the reference): dark teal with its lit amber lip and a lit left edge
  val POT = DenSprite(listOf(
    "kkkkkkkkkkkkkkkkkkkkkkk",
    "kyyyyyyyyyyyyyyyyyyaadk",
    "kaaaaaaaaaaaaaaaaaaaddk",
    "kkkkkkkkkkkkkkkkkkkkkkk",
    ".kdddddddddddddddddddk.",
    ".kaddddddddddddddddddk.",
    ".kaddddddddddddddddddk.",
    "..kaddddddddddddddddk..",
    "..kaddddddddddddddddk..",
    "..kaddddddddddddddddk..",
    "..kaddddddddddddddddk..",
    "...kaddddddddddddddk...",
    "...kaddddddddddddddk...",
    "...kaddddddddddddddk...",
    "...kdddddddddddddddk...",
    "....kdddddddddddddk....",
    "....kkkkkkkkkkkkkkk...."))
  /** The hanging lamp's shade, as on the reference: a black dome with a teal glint on its left, a lit amber rim, and
   *  the bulb's glow below it (capitals shine by themselves). */
  val SHADE = DenSprite(listOf(
    ".........kkkk.........",
    "........kyakkk........",
    ".......kyadkkkk.......",
    "......kyadkkkkkk......",
    ".....kyadkkkkkkkk.....",
    "....kyaddkkkkkkkkk....",
    "...kyaddkkkkkkkkkdk...",
    "..kyaddkkkkkkkkkkkdk..",
    ".kyaddkkkkkkkkkkkkkdk.",
    "kaayaaaaaaaaaaaaaaaaak",
    "kAYYYEEEEEEEEEEEEYYYAk",
    ".kYYEEEEEEEEEEEEEEYYk.",
    ".kAYYEEEEEEEEEEEEYYAk.",
    "..kAYYYEEEEEEEEYYYAk..",
    "...kkAYYYYYYYYYYAkk...",
    ".....kkkkkkkkkkkk....."))
  /** The same shade with the lamp off: the bulb is only glass. */
  val SHADE_OFF = DenSprite(listOf(
    ".........kkkk.........",
    "........kyakkk........",
    ".......kyadkkkk.......",
    "......kyadkkkkkk......",
    ".....kyadkkkkkkkk.....",
    "....kyaddkkkkkkkkk....",
    "...kyaddkkkkkkkkkdk...",
    "..kyaddkkkkkkkkkkkdk..",
    ".kyaddkkkkkkkkkkkkkdk.",
    "kaayaaaaaaaaaaaaaaaaak",
    "kddccccccccccccccccddk",
    ".kdcccccccccccccccdk..",
    ".kddccccccccccccddk...",
    "..kddccccccccccddk....",
    "...kkddddddddddkk.....",
    ".....kkkkkkkkkkkk....."))
  /** A pebble of the tower: flat, lit on top (the reference's stones, x 96..110). Drawn by size in DenRoom. */
  /** The low shelf the tower stands on, with its two compartments (the reference's x 88..112, y 140..163). */
  val SHELF = DenSprite(listOf(
    "kkkkkkkkkkkkkkkkkkkkkkkkk",
    "kllllllllllllllllllllllak",
    "kaaaaaaaaaaaaaaaaaaaaaadk",
    "kkkkkkkkkkkkkkkkkkkkkkkkk",
    "kak.....................k",
    "kak.....................k",
    "kak.....................k",
    "kak.....................k",
    "kak.....................k",
    "kak.....................k",
    "kak.....................k",
    "kak.....................k",
    "kak.....................k",
    "kak.....................k",
    "kak.....................k",
    "kak.....................k",
    "kak.....................k",
    "kak.....................k",
    "kak.....................k",
    "kkkkkkkkkkkkkkkkkkkkkkkkk",
    "kyaaaaaaaaaaaaaaaaaaaaadk",
    "kkkkkkkkkkkkkkkkkkkkkkkkk"))
  /** The back of the shelf, seen between the books (shadow inside). */
  val SHELF_BACK = DenSprite(List(15) { "ddddddddddddddddddddd" })
}
