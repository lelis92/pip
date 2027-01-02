package com.arbos.pip

import kotlin.math.*

/*
 * Pip's face in the den, drawn finer than his body (0.32). The owner's words of 2 January 2027: "his face is more finely
 * drawn in the concept, what you made seems a bit rougher, less detailed. Let's fix that too. Making his expressions
 * nicer and more plentiful."
 *
 * The face is drawn in half-lights (a 2x grid inside his 1x body), from Aphrodite's hand-drawn masks
 * (face/aphrodite-face.md): tall rounded cream eyes with a lemon sheen and a lit lower edge, a small smile, and 21
 * expressions. Terpsichore's motion sheet (face/terpsichore-face-motion.md) moves them: every change of expression goes
 * through a squint (a full close for the shapes that cannot morph: arcs, hearts, spirals, lines) so nothing pops; he
 * blinks by himself, at natural gaps, with a blink per expression (none when his eyes are arcs, slow when he is content
 * or sleepy); his eyes follow LightFace's look; giggles bounce, hearts beat, spirals spin.
 *
 * Which face he makes is [pick]ed from what the app knows (Brain's mood, a touch reaction and how long ago, his
 * temper and feelings, what he is doing in the den) and held long enough that it never flickers. Pure Kotlin: the app,
 * the tests and the computer demos draw the same face.
 */
class DenFace(seed: Long = System.nanoTime()) {
  private val rnd = java.util.Random(seed)

  /** One mask: its top-left at (x, y) in face cells (half-lights; x right from his midline, y down from his eyes'
   *  middle row), one palette index a cell, -1 for none. */
  class M(val x: Int, val y: Int, rows: String) {
    private val r = rows.split("/"); val w = r[0].length; val h = r.size
    val c = IntArray(w * h) { val ch = r[it / w][it % w]; if (ch == '.') -1 else DenMat.of(ch) }
    operator fun get(i: Int, j: Int) = if (i in 0 until w && j in 0 until h) c[j * w + i] else -1
    /** Is this an eye that opens and closes (a rounded cream eye with its lit lower edge)? */
    val round get() = h >= 7 && c.count { it == DenPal.CREAM } > w * 3
  }

  enum class Blink { NORMAL, QUICK, SLOW, SLEEPY, NONE }

  /** An expression: the left eye's mask (the right eye is it mirrored, or [eyeR] mirrored), the mouth, brows, cheeks,
   *  where the whole face sits ([ox], [oy]), where it looks ([lookX], [lookY]), and how it blinks. [shape]: its eyes
   *  are not round, so it is entered and left through a closed line. */
  enum class X(val eyeL: String, val eyeR: String? = null, val mouth: String, val browL: String? = null, val browR: String? = null,
               val blush: Float = 0f, val puff: Boolean = false, val ox: Int = 0, val oy: Int = 0, val dyL: Int = 0, val dyR: Int = 0,
               val lookX: Int = 0, val lookY: Int = 0, val mouthX: Int = 0, val shape: Boolean = false, val blink: Blink = Blink.NORMAL) {
    CONTENT("neutral", mouth = "neutral"),
    HAPPY("happy", mouth = "happy", blush = 1f, shape = true, blink = Blink.NONE),
    SLEEPY("sleepy", mouth = "sleepy", blink = Blink.SLEEPY),
    ASLEEP("asleep", mouth = "asleep", shape = true, blink = Blink.NONE),
    YAWNING("squeeze", mouth = "yawn", oy = -1, shape = true, blink = Blink.NONE),
    SURPRISED("surprised", mouth = "surprised", browL = "surprised", browR = "surprised", blink = Blink.QUICK),
    CURIOUS("neutral", "wide", mouth = "curious", browR = "up", dyL = 1, dyR = -1, mouthX = 1),
    CROSS("cross", mouth = "cross", browL = "cross", browR = "cross", blink = Blink.QUICK),
    POUTING("pout", mouth = "pout", puff = true, lookX = 3),
    PROUD("proud", mouth = "proud", blush = 1f, oy = -2, shape = true, blink = Blink.NONE),
    SHY("shy", mouth = "shy", blush = 1f, lookX = 3, lookY = 2),
    GIGGLING("giggle", mouth = "giggle", blush = 1f, oy = -1, shape = true, blink = Blink.NONE),
    WORRIED("worried", mouth = "worried", browL = "worried", browR = "worried"),
    WINK("neutral", "happy", mouth = "wink", shape = true, blink = Blink.NONE),
    LOVE("love", mouth = "love", blush = 1f, shape = true, blink = Blink.NONE),
    DIZZY("dizzy", "dizzy_b", mouth = "dizzy", shape = true, blink = Blink.NONE),
    DETERMINED("determined", mouth = "determined", browL = "determined", browR = "determined", blink = Blink.QUICK),
    LISTENING("wide", mouth = "listening", blink = Blink.SLOW),
    THINKING("think", mouth = "thinking", browR = "up", lookX = 3, lookY = -2),
    SAD("sad", mouth = "sad", browL = "worried", browR = "worried", blink = Blink.SLOW),
    /** Rubbed: eyes shut in bliss, a smile and warm cheeks (Terpsichore's decision 3). */
    PURR("asleep", mouth = "happy", blush = .8f, shape = true, blink = Blink.NONE);
    val id get() = name.lowercase()
  }

  companion object {
    /** Aphrodite's masks, exactly as drawn (face/aphrodite-face.md section 8). */
    val MASKS: Map<String, M> = mapOf(
      "eye:closed" to M(-16, 0, ".CCCCCCCC./..YYYYYY.."),
      "eye:neutral" to M(-16, -9, "..CCCCCC../.CCCCCCCC./CCCCCCCCCC/CCEECCCCCC/CCEECCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CEEEEEEEEC/.YYYYYYYA./..YYYYAA.."),
      "eye:wide" to M(-16, -10, "..CCCCCC../.CCCCCCCC./CCCCCCCCCC/CCEECCCCCC/CCEECCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CEEEEEEEEC/.YYYYYYYA./..YYYYAA.."),
      "eye:happy" to M(-16, -2, "...CCCC.../..CC..CC../.CC....CC./CC......CC"),
      "eye:proud" to M(-16, -1, "..CCCCCC../.CC....CC./CC......CC"),
      "eye:giggle" to M(-16, -3, "..CCCCCC../.CCC..CCC./CCC....CCC/CC......CC"),
      "eye:asleep" to M(-16, 0, "CC......CC/.YYYYYYYY."),
      "eye:sleepy" to M(-16, 0, ".DDDDDDDD./CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CEEEEEEEEC/.YYYYYYYA./..YYYYAA.."),
      "eye:squeeze" to M(-16, -3, "CC......../.CCC....../...CCC..../.....CCC../...CCC..../.CCC....../CC........"),
      "eye:surprised" to M(-17, -10, "...CCCCCC.../..CCCCCCCC../.CCCCCCCCCC./CCCCCCCCCCCC/CCCCCCCCCCCC/CCCCCCCCCCCC/CCCCCCCCCCCC/CCCCCCCCCCCC/CCCCCCCCCCCC/CCCCCKKCCCCC/CCCCCKKCCCCC/CCCCCKKCCCCC/CCCCCCCCCCCC/CCCCCCCCCCCC/CCCCCCCCCCCC/CCCCCCCCCCCC/CCCCCCCCCCCC/CCCCCCCCCCCC/CEEEEEEEEEEC/.YYYYYYYYYA./..YYYYYYAA.."),
      "eye:cross" to M(-16, -6, "C........./CCC......./CCCC....../CCCCC...../CCCCCCC.../CCCCCCCC../CCCCCCCCC./CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CEEEEEEEEC/.YYYYYYYA./..YYYYAA.."),
      "eye:worried" to M(-16, -8, ".........C/.......CCC/......CCCC/.....CCCCC/....CCCCCC/...CCCCCCC/..CCCCCCCC/.CCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CEEEEEEEEC/.YYYYYYYA./..YYYYAA.."),
      "eye:determined" to M(-16, -3, "CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CEEEEEEEEC/.YYYYYYYA./..YYYYAA.."),
      "eye:pout" to M(-16, -1, ".CCCCCCCC./CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CEEEEEEEEC/.YYYYYYYA./..YYYYAA.."),
      "eye:shy" to M(-16, -4, "..CCCCCC../.CCCCCCCC./CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CEEEEEEEEC/.YYYYYYYA./..YYYYAA.."),
      "eye:sad" to M(-16, -5, ".....CCC../....CCCCC./...CCCCCCC/..EEECCCCC/.CEEECCCCC/CCEECCCCCC/CCCCCCCCCC/CCCECCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CEEEEEEEEC/.YYYYYYYA./..YYYYAA.."),
      "eye:think" to M(-16, -7, "..CCCCCC../.CCCCCCCC./CCCCCCCCCC/CCEECCCCCC/CCEECCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CCCCCCCCCC/CEEEEEEEEC/.YYYYYYYA./..YYYYAA.."),
      "eye:love" to M(-16, -4, ".ooo..ooo./oAAooooooo/oAoooooooo/oooooooooo/ooooooooor/.oooooorr./..oooorr../...oooo.../....oo...."),
      "eye:love_far" to M(-16, -3, ".oo.oo./oAooooo/ooooooo/.ooooor/..ooor./...o..."),
      "eye:dizzy" to M(-16, -4, "CCCCCCCCC/........C/CCCCCCC.C/C.....C.C/C.CCC.C.C/C.C...C.C/C.CCCCC.C/C.......C/CCCCCCCCC"),
      "eye:dizzy_b" to M(-16, -4, "CCCCCCCCC/C.......C/C.CCCCC.C/C.C...C.C/C.CCC.C.C/C.....C.C/CCCCCCC.C/........C/CCCCCCCCC"),
      "eye:dizzy_far" to M(-16, -2, "CCCCC/....C/CCC.C/C...C/CCCCC"),
      "mouth:neutral" to M(-4, 8, "Y......Y/.Y....Y./..YYYY.."),
      "mouth:happy" to M(-5, 8, "Y........Y/.YY....YY./...YYYY..."),
      "mouth:sleepy" to M(-3, 10, ".YYYY."),
      "mouth:asleep" to M(-2, 10, "Y..Y/.YY."),
      "mouth:yawn" to M(-4, 8, "..YYYY../.YDDDDY./YDDDDDDY/YDDDDDDY/YDDDDDDY/YDDDDDDY/YDDAADDY/YDAAAADY/.YDAADY./..YYYY.."),
      "mouth:surprised" to M(-3, 9, ".YYYY./YDDDDY/YDDDDY/.YYYY."),
      "mouth:curious" to M(-3, 9, ".....Y/.YYYY."),
      "mouth:cross" to M(-3, 10, ".YYYY./Y....Y"),
      "mouth:pout" to M(-3, 9, "Y..Y..Y/.YY.YY."),
      "mouth:proud" to M(-4, 8, "Y......Y/YY....YY/.YYYYYY."),
      "mouth:shy" to M(-3, 10, "Y....Y/.YYYY."),
      "mouth:giggle" to M(-5, 8, "YYYYYYYYYY/.YDDDDDDY./..YDAADY../...YYYY..."),
      "mouth:worried" to M(-4, 10, ".YY..YY./Y..YY..Y"),
      "mouth:wink" to M(-4, 8, ".......Y/Y.....Y./.YYYYY.."),
      "mouth:dizzy" to M(-4, 9, "Y.Y.Y.Y./.Y.Y.Y.Y"),
      "mouth:determined" to M(-4, 10, "YYYYYYYY"),
      "mouth:listening" to M(-2, 9, ".YY./Y..Y/.YY."),
      "mouth:thinking" to M(0, 10, "YYYY"),
      "mouth:sad" to M(-3, 10, "..YY../.Y..Y./Y....Y"),
      "mouth:love" to M(-5, 8, "Y........Y/.YY....YY./...YYYY..."),
      "brow:cross" to M(-15, -14, "AA....../..AA..../....AA../......AA"),
      "brow:worried" to M(-15, -14, "......AA/....AA../..AA..../AA......"),
      "brow:flat" to M(-15, -13, ".AAAAAA."),
      "brow:up" to M(-15, -15, ".AAAAAA./A......A"),
      "brow:surprised" to M(-16, -15, ".AAAAAA./A......A"),
      // Aphrodite's review of the built face: the blush's orange where it is seen (rust alone is lost on black), an
      // inward brow for determined (flat ones read bored), the surprised eye narrowed with its pupil kept
      "brow:determined" to M(-15, -13, "AAA...../...AAAAA"),
      "extra:blush" to M(-20, 11, ".oooo./oooooo/.rrrr."),
      "extra:puff" to M(-22, 8, "..rrr/.rooo/roooo/.rooo/..rrr"),
      "eye:surprised_far" to M(-16, -10, ".CCCC./CCCCCC/CCCCCC/CCCCCC/CCCCCC/CCCCCC/CCCCCC/CCCCCC/CCCCCC/CCCKKC/CCCKKC/CCCKKC/CCCCCC/CCCCCC/CCCCCC/CCCCCC/CCCCCC/CCCCCC/CEEEEC/.YYYA./..YA.."))
    fun mask(k: String) = MASKS.getValue(k)

    /** The face canvas: [CW] by [CH] cells, its cell (0, 0) at [CX], [CY]. */
    const val CW = 72; const val CH = 56; const val CX = 36; const val CY = 26
    /** The eyes' middles, 11 cells either side of his midline at the front (Aphrodite 2), on a circle as he turns. */
    private val EYE_R = 11f / sin(.55f)

    /** [m] squashed to [h] rows about its middle (a blink, a squint): its top two rows and lit bottom three stay, the
     *  middle loses rows; under five rows it is the closed line. */
    fun squash(m: M, h: Int): M {
      if (h >= m.h) return m
      if (h < 5) { val w = m.w; return M(m.x, m.y + m.h / 2, "." + "C".repeat(w - 2) + "./.." + "Y".repeat(max(1, w - 4)) + "..") }
      val rows = (0 until m.h).map { j -> (0 until m.w).joinToString("") { i -> ch(m[i, j]).toString() } }
      val mid = rows.subList(2, m.h - 3); val n = h - 5
      val keep = (0 until n).map { mid[(mid.size - n) / 2 + it] }
      val out = rows.take(2) + keep + rows.takeLast(3)
      return M(m.x, m.y + (m.h - h) / 2, out.joinToString("/")) }
    private fun ch(c: Int) = when (c) { -1 -> '.'; DenPal.CREAM -> 'C'; DenPal.LEMON -> 'E'; DenPal.YELLOW -> 'Y'; DenPal.AMBER -> 'A'
      DenPal.DARK_TEAL -> 'D'; DenPal.BLACK -> 'K'; DenPal.ORANGE -> 'o'; DenPal.RUST -> 'r'; else -> '.' }
    /** The eye's height at an openness of 1, .5 or .15 (Aphrodite's blink frames: 19, 13, 7 rows, then the line). */
    fun openRows(h: Int, open: Float) = when { open >= .75f -> h; open >= .33f -> max(5, (5 + (h - 5) * .57f).roundToInt()); open >= .07f -> min(max(5, (5 + (h - 5) * .57f).roundToInt()), max(5, (5 + (h - 5) * .14f).roundToInt())); else -> 0 }

    /** The blink curves, one openness a frame at 60 a second (Terpsichore 2.2). */
    private val BLINKS = mapOf(
      Blink.NORMAL to floatArrayOf(1f, .5f, .5f, .15f, 0f, 0f, .15f, .5f, .5f, .5f, 1f, 1f),
      Blink.QUICK to floatArrayOf(.5f, .15f, .15f, 0f, .15f, .5f, .5f, 1f),
      Blink.SLOW to curve(9, 6, 14, 1f), Blink.SLEEPY to curve(14, 10, 22, .5f))
    private fun curve(close: Int, hold: Int, open: Int, end: Float) = FloatArray(close + hold + open) { f -> when {
      f < close -> 1f - (f + 1f) / close; f < close + hold -> 0f; else -> end * (f - close - hold + 1f) / open } }
    /** The squint that carries one expression into another: a half close for round eyes, a full close when either
     *  face's eyes are shapes; the new face is swapped in at [SWAP]. */
    private val HALF = floatArrayOf(.5f, .5f, .5f, .5f, 1f, 1f); private val FULL = floatArrayOf(.5f, .15f, 0f, 0f, .15f, .5f, 1f, 1f, 1f)
    private const val SWAP_HALF = 2; private const val SWAP_FULL = 3

    /** Which face for what the app knows ([c]); true when it is to show at once (a touch, a shock), not after a hold. */
    fun pick(c: Cue, idle: X): Pair<X, Boolean> {
      c.den?.let { return it to true }
      if (c.sleeping || c.act == "SLEEP") return X.ASLEEP to false
      val a = c.age
      when (c.mood) {
        "POKED" -> return when (c.reaction) {
          "boop" -> if (a < .12f) X.SURPRISED else X.HAPPY
          "wink", "oneeye" -> X.WINK
          "giggle" -> X.GIGGLING
          "wince" -> if (a < .12f) X.SURPRISED else X.POUTING
          "dodge" -> if (a < .1f) X.SURPRISED else if (a < .45f) X.WORRIED else X.PROUD
          "peek" -> X.SHY
          "sneeze" -> if (a < .75f) X.WORRIED else if (a < .9f) X.YAWNING else if (a < 1.1f) X.SURPRISED else X.CONTENT
          "yes" -> X.CURIOUS
          "lookup" -> if (a < .35f) X.CURIOUS else X.THINKING
          "nuzzle" -> if (a < .5f) X.HAPPY else X.LOVE
          "hop" -> X.HAPPY
          "yawn" -> X.YAWNING
          "grumble" -> X.POUTING
          "startle" -> if (a < .18f) X.SURPRISED else if (a < .45f) X.WORRIED else X.CONTENT
          "pat" -> X.HAPPY
          else -> X.HAPPY } to true
        "PURR" -> return X.PURR to true
        "DIZZY" -> return X.DIZZY to true
        "LISTEN" -> return X.LISTENING to false
        "HEAR" -> return (if (a < .25f) X.SURPRISED else X.LISTENING) to false
        "THINK" -> return X.THINKING to false
        "ASK" -> return X.CURIOUS to false
        "SPEAK" -> return (c.pose?.let { classify(it) }?.takeIf { it != X.ASLEEP } ?: X.CONTENT) to false
      }
      // what he is doing in the den
      when (c.act) {
        "AIR" -> return (if (c.tumbling) X.DIZZY else if (c.actT < .25f) X.SURPRISED else X.WORRIED) to true
        "LAND" -> return (if (c.actT < .15f) X.DETERMINED else X.PROUD) to true
        "FREEZE" -> return X.SURPRISED to true
        "YAWN" -> return X.YAWNING to true
        "STOMP" -> return X.CROSS to true
        "PICK", "TOSS", "PUSH", "CROUCH" -> return X.DETERMINED to false
        "PAT" -> return X.HAPPY to false
        "LOOK" -> return X.CURIOUS to false
        "DANCE" -> return (if (((c.beat / 4f).toInt() % 3) == 2) X.GIGGLING else X.HAPPY) to false
      }
      if (c.carrying) return X.DETERMINED to false
      // how he feels about you lately
      when (c.lean) { "cross" -> return X.CROSS to false; "hurt" -> return X.SAD to false }
      when (c.mood) {
        "GLAD" -> return (if (c.lean == "tender") X.LOVE else X.HAPPY) to false
        "SHRUG", "WORRY" -> return X.WORRIED to false
        "EAT" -> return X.HAPPY to false
        "LIFT" -> return X.DETERMINED to false
        "TOUR" -> return X.CURIOUS to false
        "PLAY" -> return X.HAPPY to false
        "PEEK" -> return X.SHY to false
        "SLEEP" -> return X.SLEEPY to false
      }
      // a scene of his days draws its own faces in LightFace's numbers
      c.pose?.let { p -> if (c.scene) return classify(p) to false }
      return idle to false }

    /** The nearest expression to LightFace's numbers (Pose order), for the faces only it knows (scenes, a tone of voice). */
    fun classify(v: FloatArray): X {
      val hL = v[2]; val hR = v[3]; val lid = v[5]; val slope = v[6]; val joy = v[7]; val mw = v[8]; val curve = v[9]; val open = v[10]
      val brow = v[13]; val bL = v[14]; val bR = v[15]
      return when {
        v[19] > .4f -> X.DIZZY
        joy > .5f -> X.HAPPY
        hL < 1f && hR < 1f -> if (open > .6f) X.YAWNING else if (curve > .8f) X.PURR else X.ASLEEP
        min(hL, hR) < 1f && max(hL, hR) > 2.5f -> X.WINK
        open > .6f && max(hL, hR) >= 3.8f -> X.SURPRISED
        open > .9f -> X.YAWNING
        brow > .5f && bL + bR < -.8f || lid > .25f && slope < -.2f -> X.CROSS
        curve < -.3f -> if (brow > .5f && bL + bR > .6f) X.WORRIED else X.SAD
        max(hL, hR) >= 3.9f -> X.SURPRISED
        brow > .5f && abs(bL - bR) > .45f -> X.CURIOUS
        brow > .5f && bL + bR > 1.2f -> X.WORRIED
        curve >= 1.75f && mw >= 4f -> X.HAPPY
        lid > .3f -> X.SLEEPY
        else -> X.CONTENT } }
  }

  /** What the app knows this frame. */
  class Cue {
    var mood = "IDLE"; var reaction = ""; var age = 0f
    /** Heart's temper of the moment (sunny, calm, cheeky, curious, grumpy, dry, tender) or a feeling (cross, hurt). */
    var lean = "pip"
    var act = "IDLE"; var actT = 0f; var tumbling = false; var carrying = false; var sleeping = false; var beat = 0f
    var night = false; var scene = false
    /** A face the den asks for (the tower fell: cross; caught at it: shy), over all the rest. */
    var den: X? = null
    var pose: FloatArray? = null
  }

  // ---- state

  /** The face shown, the one it is going to, and the one the mouth shows (it follows the eyes by four frames). */
  var shown = X.CONTENT; private set
  var want = X.CONTENT; private set
  var mouthX = X.CONTENT; private set
  private var mouthAt = -1
  private var cand = X.CONTENT; private var candT = 0f; private var heldT = 0f
  private var trans: FloatArray? = null; private var transF = 0; private var swapF = 0; private var next = X.CONTENT
  private var blink: FloatArray? = null; private var blinkF = 0; private var nextBlink = 2f; private var sinceChange = 1f; private var again = -1f
  private var frameAcc = 0f; private var t = 0f
  /** Eye openness this frame (1 open .. 0 the line), and the look in cells. */
  var open = 1f; private set
  private var lookX = 0f; private var lookVX = 0f; private var lookY = 0f; private var lookVY = 0f; private var qx = 0; private var qy = 0
  private var blushK = 0f
  private var idle = X.CONTENT; private var idleEnd = 0f; private var idleNext = 8f; private var yawnNext = 200f
  private var lastView = 0f
  /** The mouth is talking (LightFace's mouth open), or chewing. */
  var talk = 0f

  /** Blinks now (a turn, a big look), unless the face does not blink. */
  fun blinkNow(kind: Blink = Blink.NORMAL) { if (trans == null && blink == null && shown.blink != Blink.NONE) { blink = BLINKS[kind]; blinkF = 0 } }

  /** Advances the face by [dt] seconds: [c] what he feels, [lx], [ly] LightFace's look, [view] his turn. */
  fun step(dt: Float, c: Cue, lx: Float, ly: Float, view: Float) {
    t += dt
    // idle variety: content most of the time, a short moment of something else every 12 to 28 s (by his temper), a
    // yawn every few minutes; never the same twice
    if (t > idleEnd) idle = if (c.night) X.SLEEPY else X.CONTENT
    if (t > idleNext) { idleNext = t + 12f + rnd.nextFloat() * 16f; idleEnd = t + 2.5f + rnd.nextFloat() * 2.5f; idle = moment(c) }
    if (t > yawnNext) { yawnNext = t + 180f + rnd.nextFloat() * 180f; idle = X.YAWNING; idleEnd = t + 2f }
    val (p, now) = pick(c, idle)
    // held: a new face must stay the wish for half a second (a touch or a shock at once), and the last one shows for
    // at least 0.4 s, so the face never flickers
    if (p != cand) { cand = p; candT = 0f } else candT += dt
    heldT += dt
    if (p != want && (now && heldT > .2f || candT >= .5f && heldT >= .4f || now && p == X.SURPRISED)) { want = p; heldT = 0f }
    // the look: LightFace's, as cells (3 across, 2 up or down at most), on a spring stepped with the frames below (a
    // fixed 1/60 s, so a phone drawing at 30 a second cannot blow it up: Nemesis), rounded with a little hysteresis
    gx = (lx * .9f + want.lookX * (if (lx < -.5f) -1f else 1f)).coerceIn(-3f, 3f); gy = (ly * .8f + want.lookY).coerceIn(-2f, 2f)
    if (!gx.isFinite()) gx = 0f; if (!gy.isFinite()) gy = 0f
    // frames, at 60 a second whatever the rate
    frameAcc += dt
    while (frameAcc >= 1 / 60f) { frameAcc -= 1 / 60f; frame(); look() }
    if (abs(lookX - qx) > .85f) qx = lookX.roundToInt(); if (abs(lookY - qy) > .85f) qy = lookY.roundToInt()
    blushK += ((shown.blush) - blushK) * min(1f, dt * (if (shown.blush > blushK) 6f else 3f))
    // a blink as he turns (most turns), hiding the far eye's change
    val spinning = dt > 0f && abs(view - lastView) / dt > 2f
    if (spinning && !turning && rnd.nextFloat() < .7f) blinkNow()
    turning = spinning; lastView = view }
  private var turning = false

  private var gx = 0f; private var gy = 0f
  private fun look() { val w = 30f; val k = 1 / 60f
    lookVX += (w * w * (gx - lookX) - 2 * w * lookVX) * k; lookX += lookVX * k
    lookVY += (w * w * (gy - lookY) - 2 * w * lookVY) * k; lookY += lookVY * k
    if (!lookX.isFinite() || !lookVX.isFinite()) { lookX = gx; lookVX = 0f }; if (!lookY.isFinite() || !lookVY.isFinite()) { lookY = gy; lookVY = 0f }
    lookX = lookX.coerceIn(-4f, 4f); lookY = lookY.coerceIn(-3f, 3f) }
  /** The face is in the middle of a change or a blink: the room draws every frame meanwhile (not at its 12 a second at
   *  rest), so no squint or closed frame is skipped. */
  val moving get() = trans != null || blink != null || mouthAt >= 0 || again >= 0f

  private fun moment(c: Cue): X {
    val w = when (c.lean) {
      "sunny" -> listOf(X.HAPPY to 30, X.CURIOUS to 10, X.LOVE to 5, X.PROUD to 5, X.THINKING to 5)
      "calm" -> listOf(X.HAPPY to 10, X.CURIOUS to 10, X.SLEEPY to 10, X.THINKING to 5)
      "cheeky" -> listOf(X.WINK to 20, X.PROUD to 15, X.HAPPY to 15, X.CURIOUS to 10)
      "curious" -> listOf(X.CURIOUS to 50, X.THINKING to 15, X.HAPPY to 10)
      "grumpy" -> listOf(X.POUTING to 20, X.CROSS to 10, X.THINKING to 10)
      "dry" -> listOf(X.THINKING to 15, X.SLEEPY to 10, X.CURIOUS to 10)
      "tender" -> listOf(X.LOVE to 10, X.SHY to 15, X.HAPPY to 20)
      else -> listOf(X.HAPPY to 15, X.CURIOUS to 15, X.THINKING to 5, X.PROUD to 5, X.SHY to 3, X.WINK to 3) }
      .filter { it.first != idle && !(c.night && it.first == X.HAPPY && rnd.nextBoolean()) }
    val n = w.sumOf { it.second }; var r = rnd.nextInt(max(1, n))
    for ((x, k) in w) { r -= k; if (r < 0) return x }
    return X.CONTENT }

  private fun frame() {
    sinceChange += 1 / 60f
    // a change: the squint, the new face swapped in on its closed frame, the mouth four frames after
    if (trans == null && want != shown) {
      if (want == X.SURPRISED && !shown.shape) { shown = want; mouthAt = 0; sinceChange = 0f; blink = null }  // a shock: at once
      else { val full = want.shape || shown.shape; trans = if (full) FULL else HALF; swapF = if (full) SWAP_FULL else SWAP_HALF; transF = 0; next = want; blink = null } }
    trans?.let { tr ->
      open = tr[transF]
      if (transF == swapF) { shown = next; mouthAt = 0; sinceChange = 0f; nextBlink = max(nextBlink, .33f) }
      if (++transF >= tr.size) trans = null
      if (mouthAt in 0..3) mouthAt++ else if (mouthAt >= 4) { mouthX = shown; mouthAt = -1 }
      return }
    if (mouthAt in 0..3) mouthAt++ else if (mouthAt >= 4) { mouthX = shown; mouthAt = -1 }
    // blinks: 1.6 s plus a gamma gap (mean about 4 s, at most 8), one in eight a double; the face's own kind
    val b = blink
    if (b != null) { open = b[blinkF]; if (++blinkF >= b.size) { blink = null; open = 1f; if (rnd.nextFloat() < .12f && again < 0) again = (8 + rnd.nextInt(7)) / 60f } ; return }
    open = if (shown.blink == Blink.SLEEPY) .5f.coerceAtLeast(open) else 1f
    if (again >= 0f) { again -= 1 / 60f; if (again < 0f) { again = -1f; blinkNow(kind()) }; return }
    nextBlink -= 1 / 60f
    if (nextBlink <= 0f) { val rate = when (shown) { X.CURIOUS, X.LISTENING -> .7f; X.DETERMINED, X.CROSS -> .6f; X.WORRIED, X.SHY -> 1.3f; X.SLEEPY -> .8f; else -> 1f }
      nextBlink = (1.6f + gamma() * 1.2f).coerceAtMost(8f) / rate
      if (sinceChange > .33f && shown.blink != Blink.NONE && !(shown == X.CROSS && sinceChange < 1f)) { blink = BLINKS[kind()]; blinkF = 0 } } }
  private fun kind() = if (shown.blink == Blink.NONE) Blink.NORMAL else shown.blink
  private fun gamma() = (-ln(1f - rnd.nextFloat() * .999f) - ln(1f - rnd.nextFloat() * .999f))

  // ---- drawing

  /** The face this frame, cells of palette indices (-1 none), [CW] by [CH] from (-[CX], -[CY]). */
  val canvas = IntArray(CW * CH)
  /** The expressions as drawn, for the sheet and the tests. */
  fun at(x: Int, y: Int): Int { val i = x + CX; val j = y + CY; return if (i in 0 until CW && j in 0 until CH) canvas[j * CW + i] else -1 }
  private fun put(x: Int, y: Int, c: Int) { if (c < 0) return; val i = x + CX; val j = y + CY; if (i in 0 until CW && j in 0 until CH) canvas[j * CW + i] = c }

  /** Draws [m] with its top-left at (x, y), mirrored when [flip], keeping only [keep] of its columns (its first and
   *  last ones: a narrowed eye at three-quarter), the highlight moved [hx] inside it. */
  private fun stamp(m: M, x: Int, y: Int, flip: Boolean, keep: Int = m.w, hx: Int = 0) {
    val k = keep.coerceIn(1, m.w); val a = (k + 1) / 2; val b = k - a
    val d = if (flip) -hx else hx
    for (j in 0 until m.h) for (o in 0 until k) { val i0 = if (o < a) o else m.w - b + (o - a); val i = if (flip) m.w - 1 - i0 else i0
      var c = m[i, j]
      // the sheen (lemon in the top half) slides a cell toward the look, over cream only
      if (d != 0 && j < m.h / 2 && (c == DenPal.LEMON || c == DenPal.CREAM)) c = if (m[i - d, j] == DenPal.LEMON) DenPal.LEMON else DenPal.CREAM
      put(x + o, y + j, c) } }
  /** [m] with its two cap rows made for a narrowed eye (a rounded top, no spike: Aphrodite's eye:cap6). */
  private fun capped(m: M): M { val rows = (0 until m.h).map { j -> (0 until m.w).joinToString("") { i -> ch(m[i, j]).toString() } }.toMutableList()
    rows[0] = "." + "C".repeat(m.w - 2) + "."; rows[1] = "C".repeat(m.w); return M(m.x, m.y, rows.joinToString("/")) }
  /** The closed line as wide as [m], on its middle row. */
  private fun line(m: M) = M(m.x, m.y + m.h / 2, "." + "C".repeat(max(1, m.w - 2)) + "./.." + "Y".repeat(max(1, m.w - 4)) + "..")

  /** Composes the face for his turn [view] (0 toward you) into [canvas]. False when none shows (his back). */
  fun compose(view: Float): Boolean {
    canvas.fill(-1)
    val cv = cos(view); if (cv < -.15f) return false
    val x = shown; val sv = sin(view)
    val bounce = when (x) { X.GIGGLING -> if ((t * 8f) % 1f < .5f) -1 else 0; X.LOVE -> if ((t * 4f) % 1f < .5f) 0 else -1; else -> 0 }
    for (q in 0..1) { val off = if (q == 0) -.55f else .55f; val c = cos(view + off); if (c < .12f) continue
      val name = if (q == 0) x.eyeL else (x.eyeR ?: x.eyeL)
      var m = mask("eye:" + (if (x == X.DIZZY && (t * 5f).toInt() % 2 == 1) (if (name == "dizzy") "dizzy_b" else "dizzy") else name))
      val narrow = c / cos(.55f)
      if (narrow < .75f && (x == X.LOVE || x == X.DIZZY)) m = mask("eye:" + (if (x == X.LOVE) "love_far" else "dizzy_far"))
      val pupilFar = narrow < .9f && x == X.SURPRISED; if (pupilFar) m = mask("eye:surprised_far")
      if (m.round && open < .99f) m = squash(m, openRows(m.h, open)) else if (!m.round && open < .33f) m = line(m)
      // the far eye narrows to six cells (its outer three and inner three: Aphrodite 5); the far heart and spiral are drawn
      // (an even number of them, at least six, under a cap of its own: an odd count left a one-cell spike on top)
      val far = narrow < .75f && (x == X.LOVE || x == X.DIZZY) || pupilFar
      val keep = if (narrow >= .9f || far) m.w else min(m.w, max(6, ((m.w * max(narrow, .55f)) / 2f).roundToInt() * 2))
      if (m.round && keep < 8 && keep < m.w && m[0, 0] < 0 && m[m.w - 1, 0] < 0) m = capped(m)
      // side on, the eye sits back from his nose edge, so the mouth has the front (Aphrodite 5)
      val cx = EYE_R * sin(view + off) * (1f - .3f * ((abs(sv) - .6f) / .4f).coerceIn(0f, 1f)) + qx + x.ox
      val x0 = (cx - keep / 2f).roundToInt()
      val y0 = m.y + x.oy + (if (q == 0) x.dyL else x.dyR) + qy + bounce
      stamp(m, x0, y0, if (pupilFar) sv < 0f else q == 1, keep, if (m.round && !pupilFar) qx.sign else 0)
      // brows over it, cheeks under it
      (if (q == 0) x.browL else x.browR)?.let { val bm = mask("brow:$it"); val bk = if (narrow >= 1f) bm.w else max(3, (bm.w * narrow).roundToInt())
        stamp(bm, (cx + (bm.x + bm.w / 2f + 11f) * (if (q == 0) 1 else -1) - bk / 2f).roundToInt() - (qx / 2), bm.y + x.oy + (if (q == 0) x.dyL else x.dyR) + qy / 2, q == 1, bk) }
      if (narrow >= .75f) {
        if (blushK > .3f) { val bm = mask("extra:blush"); val bx = (cx + (bm.x + bm.w / 2f + 11f) * (if (q == 0) 1 else -1) - bm.w / 2f).roundToInt()
          if (blushK > .7f) stamp(bm, bx, bm.y + x.oy, q == 1) else for (i in 1 until bm.w - 1) put(bx + i, bm.y + x.oy + 1, DenPal.ORANGE) }
        if (x.puff && open > .3f) { val pm = mask("extra:puff"); stamp(pm, (cx + (pm.x + pm.w / 2f + 11f) * (if (q == 0) 1 else -1) - pm.w / 2f).roundToInt(), pm.y + x.oy, q == 1) } } }
    // the mouth, centred, narrowed and moved toward the side he faces; side on, the half of it that faces his turn
    if (cv > -.15f) { var mk = mouthX.mouth
      if (talk > .35f && mk in listOf("neutral", "happy", "shy", "proud", "curious", "wink", "love")) mk = if (talk > .7f) "surprised" else "listening"
      val m = mask("mouth:$mk"); val cx = m.x + m.w / 2f + 18f * sv + mouthX.mouthX + (if (abs(qx) == 3) qx.sign else 0) + mouthX.ox
      if (abs(sv) > .8f) { val h = m.w / 2; val from = if (sv > 0f) m.w - h else 0
        for (j in 0 until m.h) for (i in 0 until h) put((cx - h / 2f).roundToInt() + i, m.y + mouthX.oy + j, m[from + i, j]) }
      else if (cv > .12f) { val keep = if (cv > .9f) m.w else max((m.w + 1) / 2, (m.w * cv).roundToInt())
        stamp(m, (cx - keep / 2f).roundToInt(), m.y + mouthX.oy, false, keep) } }
    return true }

  /** Everything of the face that shows (the room's "did the picture change" key). */
  fun key(): Int { var h = shown.ordinal; fun mix(v: Int) { h = h * 31 + v }
    mix(mouthX.ordinal); mix((open * 20).roundToInt()); mix(qx); mix(qy); mix((blushK * 4).roundToInt()); mix((talk * 3).roundToInt())
    mix(when (shown) { X.GIGGLING -> (t * 16f).toInt(); X.LOVE -> (t * 8f).toInt(); X.DIZZY -> (t * 5f).toInt(); else -> 0 }); return h }

  /** Shows [x] at once, still (the sheet, the tests). */
  fun show(x: X) { shown = x; want = x; mouthX = x; cand = x; trans = null; blink = null; open = 1f; blushK = x.blush; mouthAt = -1 }
  /** Opens to [o] at once (the sheet's blink frames). */
  fun openTo(o: Float) { open = o }
  /** Looks (cells) at once (the sheet). */
  fun lookAt(x: Int, y: Int) { qx = x; qy = y; lookX = x.toFloat(); lookY = y.toFloat() }
}
