package com.arbos.pip

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.*
import kotlin.random.Random


/** The radius of his lenses, in lights, for eyes of the usual width (Life.kt's keeping an eye out). */
const val LENS = 4.35f

private val G = mapOf(
  "mail" to listOf("111111111111111111","110000000000000011","101100000000001101","100011000000110001","100000110011000001","100000001100000001","100000000000000001","100000000000000001","100000000000000001","111111111111111111"),
  "key" to listOf("001111000000000000","011111100000000000","110000110000000000","110000111111111111","110000111111111111","110000110000011011","011111100000011011","001111000000011000"),
  "ask" to listOf("00111111100","01111111110","11100000111","11000000011","00000000111","00000011110","00000111000","00000110000","00000110000","00000000000","00000110000","00000110000"),
  "check" to listOf("000000000000011","000000000000111","000000000001110","000000000011100","110000000111000","111000001110000","011100011100000","001110111000000","000111110000000","000011100000000"),
  "heart" to listOf("0011100011100","0111110111110","1111111111111","1111111111111","1111111111111","0111111111110","0011111111100","0001111111000","0000111110000","0000011100000","0000001000000"),
  "bolt" to listOf("0000011110","0000111100","0001111000","0011110000","0111111110","1111111100","0000111000","0001110000","0001100000","0011000000","0010000000"))
private fun rnd(i: Int, j: Int): Float { val n = sin(i * 12.9898f + j * 78.233f) * 43758.547f; return n - floor(n) }
// the same numbers for the panel's own lights, worked out once instead of a sine per light per frame
private val RND = FloatArray(COLS * COLS) { rnd(it % COLS, it / COLS) }
private fun noise(i: Int, j: Int) = if (i in 0 until COLS && j in 0 until COLS) RND[j * COLS + i] else rnd(i, j)
private fun sat(v: Float) = v.coerceIn(0f, 1f)

class LightInput { var touch: Offset? = null; var ripple = Offset.Zero; var rippleAt = -9f }

class LightFace {
  private val v = Pose().arr(); private val vel = FloatArray(v.size)
  private var last = -1f; private var blinkAt = 2f; private var blink = 1f; private var nextIdle = 3f; private var idle = Pose(); private var glyph = 0f; private var g = "mail"; private var fly = 0f; private var tick = Brain.sentTick; private var doneAt = -9f; private var askAt = -9f; private var asked: Msg? = null

  companion object {
    fun air(i: Int, j: Int, t: Float) = .20f + .07f * sin(i * .42f + j * .5f - t * 1.15f) + .05f * sin(i * .17f - j * .6f + t * .7f) }
  /** A whole reaction as separate pictures, for places that can only show pictures. */
  fun film(k: String, x: Float, y: Float, n: Int, gap: Float): List<FloatArray> { val i = LightInput().apply { ripple = Offset((x + 1) / 2 * COLS, (y + 1) / 2 * ROWS); rippleAt = 3f }; blinkAt = 1e9f; hold = Pose(); val o = FloatArray(COLS * ROWS); repeat(40) { step(1.8f + it * .03f, i, true, o) }
    return List(n) { f -> repeat(3) { q -> val a = (f + q / 3f) * gap; hold = touched(a, 3f + a, k, x, y); step(3f + a, i, true, o) }; o.copyOf() } }
  private var hummed: Pose? = null
  /** Debug checks only: evaluate every part for every light and the air directly, to prove the shortcuts change nothing. */
  internal var exhaustive = false
  private var airW = 0; private var airH = 0; private var airS1 = FloatArray(0); private var airC1 = airS1; private var airS2 = airS1; private var airC2 = airS1
  // The face as a loose thing inside the phone: it slides, hits the walls, and turns to stay the right way up.
  private var sx = 0f; private var svx = 0f; private var sy = 0f; private var svy = 0f; private var lvl = 0f; private var lvlV = 0f; private var goal = 0f; private var squash = 0f; private var pinned = false
  private var overAt = -1f; private var panic = 0f; private var slosh = 0f; private var sloshV = 0f; private var dx = 0f; private var dy = 1f
  /** Who moves him from outside: the wallpaper's roaming, or in the app his rare moments at the edge of the box. */
  var body: Body? = null; private var bx = 0f; private var by = 0f
  var wallpaper: Fall? = null
  private fun physics(t: Float, dt: Float) {
    wallpaper?.let {
      // The wallpaper has already integrated translation, turn and impacts.
      lvl = it.angle
      squash = it.squash
      return
    }
    sx -= bx; sy -= by
    val gx = -Motion.gx / 9.8f; val gy = Motion.gy / 9.8f; val flat = hypot(gx, gy); val on = if (Brain.calm) 0f else 1f; val busy = Brain.ask != null
    // level: small turns are followed at once, a big one takes a moment of alarm first
    val want = if (flat > .38f && on > 0) -atan2(gx, gy) else if (on == 0f) 0f else goal
    var e = want - goal; e -= (2 * PI * floor((e + PI) / (2 * PI))).toFloat()
    if (abs(e) > 1.75f) { if (overAt < 0) { overAt = t; Sound.play(R.raw.sig_wow); Motion.knock() }; if (t - overAt > .75f) { goal += e; overAt = -1f; Sound.play(R.raw.sig_flip); Motion.knock() } }
    else { if (overAt < 0) goal += e * (1 - exp(-dt * 12)) else if (abs(e) < 1.2f) overAt = -1f }
    panic += ((if (overAt >= 0) 1f else 0f) - panic) * (1 - exp(-dt * 12))
    lvlV += ((goal - lvl) * 70f - lvlV * 10.5f) * dt; lvl += lvlV * dt
    // slide
    val wall = if (busy) 4.2f else 7.2f; val tx = gx * on * if (busy) 7f else 14f; val ty = (Motion.ry * 2.4f - abs(gx) * .6f) * on
    svx += ((tx - sx) * 46f - svx * 6.2f) * dt; sx += svx * dt; svy += ((ty - sy) * 60f - svy * 9f) * dt; sy += svy * dt
    if (abs(sx) >= wall) { val hit = abs(svx); if (hit > 13f && !pinned) { squash = min(1f, hit / 42f); val g = min(1f, .35f + hit / 60f); Sound.play(R.raw.sig_bump, g, 1.12f - g * .2f); Motion.knock(hit > 34f) }; sx = wall * sign(sx); svx *= -.38f; pinned = true } else if (abs(sx) < wall - 1.2f) pinned = false
    squash *= exp(-dt * 6.5f)
    // the light underneath him behaves like liquid
    val sw = (abs(gx) * 1.5f + Motion.speed * .8f).coerceIn(0f, 1f) * on; sloshV += ((sw - slosh) * 26f - sloshV * 3.4f) * dt; slosh = (slosh + sloshV * dt).coerceIn(-.1f, 1.2f)
    val n = max(.3f, flat); dx += (gx / n - dx) * (1 - exp(-dt * 7)); dy += (gy / n - dy) * (1 - exp(-dt * 7))
    (body ?: Behind.app.takeIf { hold == null }).let { bx = it?.dx ?: 0f; by = it?.dy ?: 0f }; sx += bx; sy += by
  }
  private fun feel(g: FloatArray, t: Float) {
    wallpaper?.let { fall ->
      // A wordless intake of breath in flight. Impacts use the existing squash below;
      // shaking keeps the existing dizzy pose and never makes a wallpaper sound.
      if (Brain.mood == Mood.IDLE || Brain.mood == Mood.SLEEP) {
        val alarm = ((fall.speed - 12f) / 35f).coerceIn(0f, 1f)
        g[2] += .9f * alarm; g[3] += .9f * alarm; g[8] += (2f - g[8]) * alarm
        g[10] += 1.4f * alarm; g[13] = max(g[13], alarm); g[14] += alarm; g[15] += alarm
      }
    }
    if (Brain.mood == Mood.IDLE || Brain.mood == Mood.SPEAK) { val lean = sat((abs(sx) - 4.2f) / 2.6f); val dir = sign(sx)
      if (Brain.mood == Mood.IDLE) { val c = sat(abs(sx) / 3f); g[0] = g[0] * (1 - c) + dir * (2.6f * c - 6.2f * lean); g[1] += sy * .5f; g[9] += (-.4f - g[9]) * lean; g[8] += (2.4f - g[8]) * lean; g[10] += .7f * lean }
      g[13] = max(g[13], lean); g[14] += .8f * lean; g[15] += .8f * lean }
    if (squash > .03f) { g[4] *= 1 - .38f * squash; g[2] *= 1 + .30f * squash; g[3] *= 1 + .30f * squash; g[8] *= 1 - .45f * squash; g[10] += 1.6f * squash; g[5] *= 1 - squash }
    if (panic > .02f) { val p = Pose(hL = 4.5f, hR = 4.5f, w = 2.8f, mw = 2.2f, curve = -.5f, open = 1.7f + .4f * sin(t * 30), brow = 1f, bL = 1.5f, bR = 1.5f, lx = .8f * sin(t * 26)).arr(); for (i in g.indices) g[i] += (p[i] - g[i]) * panic }
    (body ?: Behind.app.takeIf { hold == null })?.pose(g, t)
  }

  /** A face to show instead of his own moods, for pictures and pastimes. bare leaves out the shimmer of the lights around him. */
  var hold: Pose? = null; var bare = false; /** The face in the app: only this one dances to music. */ var party = false; private var saidN = -1; private var saidAt = -9f; private var nodAt = -9f
  // ---- a scene of his own life (Life.kt): in the app the one playing now; in a preview, one staged at a time
  private var staged: Scene? = null; private var stagedAt = 0f; private var lastScene: Scene? = null
  private fun stage(t: Float, preview: Boolean): Scene? = staged ?: if (party && !preview && wallpaper == null) Life.now else null
  private fun stageTime(sc: Scene, t: Float) = if (sc === staged) t - stagedAt else Life.seconds()
  /** A scene as separate pictures at [times] seconds, stepped at 60 frames a second in between: its frame strip. */
  fun strip(sc: Scene, times: List<Float>): List<FloatArray> { staged = sc; stagedAt = 0f; blinkAt = 1e9f; hold = null; last = -1f; val o = FloatArray(COLS * ROWS); val i = LightInput(); var t = 0f; val out = mutableListOf<FloatArray>()
    for (at in times.sorted()) { while (t < at) { step(t, i, true, o); t += 1 / 60f }; step(at, i, true, o); out += o.copyOf() }
    staged = null; return out }
  /** One settled expression, for pictures outside the app. */
  fun still(p: Pose, at: Float = 2f): FloatArray { hold = p; blinkAt = 1e9f; val o = FloatArray(COLS * ROWS); val i = LightInput(); repeat(70) { step(at + it * .03f, i, true, o) }; return o }

  // ---- a card's picture: it arrives, takes turns with the face, and leaves the way it came
  private var scene: CardData? = null; private var sceneAt = -99f; private var leftAt = -99f; private var leave = Brain.leaving; private var art = 0f; private val hop = FloatArray(4)
  /** Where the picture is: shift in x and y, scale, turn. e runs 0 to 1 on the way in, and 1 to 2 on the way out. */
  private fun pose(m: String, e: Float, t: Float) { val i = 1 - (1 - min(e, 1f)).pow(3); val a = 1 - i; val o = max(0f, e - 1).pow(2); val calm = Brain.calm; val bob = if (calm) 0f else sin(t * 2.3f); hop[2] = 1f; hop[3] = 0f
    when (m) { "drive" -> { hop[0] = -34 * a + 40 * o; hop[1] = if (calm) 0f else if (sin(t * 11) > .82f) -1f else 0f }; "fly" -> { hop[0] = -30 * a + 38 * o; hop[1] = 16 * a - 26 * o + bob * .8f; hop[3] = -.18f * a - .12f * o }; "rise" -> { hop[0] = 0f; hop[1] = 28 * a - 32 * o + bob * .7f }
      "drop" -> { val q = min(e, 1f); hop[0] = 0f; hop[1] = -28 * (1 - q).pow(2) * abs(cos(q * 7.5f)) + 32 * o }; "stamp" -> { hop[0] = 0f; hop[1] = 0f; hop[2] = 1 + 1.5f * a - .9f * min(1f, o) ; hop[3] = .3f * a }; "burst" -> { hop[0] = 0f; hop[1] = 0f; hop[2] = max(.05f, i * (1 + .05f * bob) + 2.4f * o) }
      "spin" -> { hop[0] = 0f; hop[1] = 0f; hop[2] = max(.05f, i); hop[3] = -6.283f * a + 6.283f * o }; else -> { hop[1] = 28 * o; hop[0] = if (calm) 0f else { val k = (t * .55f).mod(1f); (if (k < .22f) sin(t * 46) * 1.4f else 0f) + 6 * a * sin(e * 26) } } } }
  // a card with nothing to draw (a watch, the morning note) leaves his face, never a blank grid
  private fun picture(t: Float, dt: Float) { val c = (Brain.scene ?: Brain.memory)?.takeIf { it.drawn }; if (c !== scene) { scene = c; if (c != null) { sceneAt = t; leftAt = -99f } }
    if (Brain.leaving != leave) { leave = Brain.leaving; leftAt = t }
    val age = t - sceneAt; val out = t - leftAt; val turn = (age - 4.6f).mod(8.2f); val want = if (scene == null || party && Life.now != null || out > .75f && leftAt > 0 || Brain.mood in listOf(Mood.PLAY, Mood.POKED, Mood.DIZZY, Mood.PURR, Mood.HEAR, Mood.LISTEN, Mood.THINK) || leftAt < 0 && Brain.charge < .01f && age > 4.6f && turn < 2.8f) 0f else 1f
    art += (want - art) * (1 - exp(-dt * 7f)); scene?.let { pose(it.motion, if (leftAt > 0) (if (Brain.refused) 1f else 1 + out / .75f) else min(1f, age / .95f), t); if (leftAt < 0 && Brain.charge > .01f && !Brain.calm) { hop[0] += Brain.charge * 1.3f * sin(t * 47); hop[1] += Brain.charge * sin(t * 39) } } }

  private fun inputFace(m: Mood, t: Float): Pose? {
    if (m != Mood.HEAR) Typing.voice.end()
    if (Brain.ask != null || Play.on != null) return null
    val now = Typing.now()
    val level = Brain.level.coerceIn(0f, 1f)
    val r = when (m) {
      Mood.HEAR -> Typing.voice.hear(level, now)
      Mood.LISTEN -> Typing.current(now) ?: Reaction(Beat.FOLLOW, 0, 0f, -2f)
      Mood.IDLE, Mood.THINK -> {
        val event = Typing.current(now) ?: return null
        if (event.beat != Beat.SEND && event.beat != Beat.CANCEL && event.beat != Beat.LEAVE) return null
        event
      }
      else -> return null
    }
    val still = Behind.reduced()
    val soft = Heart.soft
    val face = Heart.colour(reaction(r, t, level, still))
    val gentle = if (soft > 0f) face.toward(Pose(ly = face.ly * .65f, lid = .16f, mw = 3f, curve = .55f), soft * .72f) else face
    return if (still) gentle.copy(lx = 0f, tilt = 0f, x = 0f, y = 0f, mx = 0f) else gentle
  }

  private fun reaction(r: Reaction, t: Float, level: Float, still: Boolean): Pose {
    val s = r.side
    val look = Pose(lx = r.gaze, ly = 2.9f, hL = 3.7f, hR = 3.7f, mw = 2.5f, curve = .7f,
      mx = r.gaze * .4f, brow = .9f, bL = .4f + s * .3f, bR = .4f - s * .3f, y = .7f)
    if (still) return when (r.beat) {
      Beat.HEAR, Beat.PAUSE -> Pose(brow = 1f, mw = 2.7f, curve = .8f)
      Beat.CANCEL, Beat.SEND, Beat.LEAVE -> Pose(curve = 1.6f)
      else -> look.copy(bL = .4f, bR = .4f)
    }
    return when (r.beat) {
      Beat.START -> look.copy(tilt = s * .055f, open = .5f, bL = 1f, bR = 1f)
      Beat.FOLLOW -> look.copy(tilt = s * .03f)
      Beat.FAST -> {
        val bounce = sin(t * 14f) * s
        look.copy(hL = 4f, hR = 4f, y = .35f + .5f * bounce, tilt = .05f * bounce, mw = 3.4f, curve = 1.5f)
      }
      Beat.WAIT -> look.copy(lx = r.gaze * .4f, ly = .65f, y = 0f, tilt = s * .14f, bL = .5f + s * .65f, bR = .5f - s * .65f)
      Beat.BACK -> if (r.glanceBack(still)) Pose(lx = -2f * s, ly = .1f, brow = 1f, tilt = -.09f * s, mw = 1.7f)
        else look.copy(lx = r.gaze + s * .9f, tilt = .07f * s, curve = .1f, open = .6f)
      Beat.CLEAR -> if (!r.settled(still)) Pose(ly = 2f, hL = 4.5f, hR = 4.5f, brow = 1f, bL = 1.3f, bR = 1.3f,
        open = 1.6f, curve = 0f, mw = 1.8f, tilt = s * .05f)
        else Pose(lid = .24f, curve = 1f, mx = s, tilt = -.11f * s, y = .5f)
      Beat.SEND -> Pose(lx = s * 2.5f, ly = if (r.settled(still)) -2.6f else 1.6f, tilt = s * .07f, joy = .45f, mw = 4.6f, curve = 2f)
      Beat.LEAVE -> Pose(lx = s * 1.4f, ly = if (r.settled(still)) 0f else 2.6f, tilt = s * .1f, brow = .7f, bR = .6f * s, mw = 3f)
      Beat.CANCEL -> if (!r.settled(still)) Pose(ly = 1.4f, y = .8f, brow = 1f, bL = -1.2f, bR = -1.2f, lid = .25f, curve = .1f, tilt = .06f * s)
        else Pose(tilt = -.1f * s, mx = s * .7f, joy = .42f, curve = 1.8f)
      Beat.HEAR -> {
        val h = 3.6f + level
        Pose(lx = s * (.6f + level), ly = -.5f, hL = h, hR = h, w = 2.6f, mw = 2.3f + level, curve = .9f,
          open = level, brow = 1f, bL = .4f + level + s * .3f, bR = .4f + level - s * .3f, tilt = s * (.06f + level * .06f), y = -.8f * level)
      }
      Beat.PAUSE -> Pose(tilt = -.14f * s, brow = 1f, bL = .45f + s * .7f, bR = .45f - s * .7f, mw = 2.6f, curve = .7f, ly = .5f)
    }
  }

  private fun target(t: Float, inp: LightInput, preview: Boolean): Pose {
    hold?.let { return it }
    // a scene that is leaving gives his face back at once; only its lights take a moment to go
    stage(t, preview)?.takeIf { it.endAt < 0 }?.let { sc -> sc.pose(stageTime(sc, t))?.let { return it } }
    val m = if (preview) Mood.IDLE else Brain.mood
    inp.touch?.let { if (m != Mood.POKED && m != Mood.DIZZY && m != Mood.ASK && m != Mood.HEAR && m != Mood.PURR && m != Mood.PLAY) return Pose(lx = it.x * 4.6f, ly = it.y * 3.2f, x = it.x * 2f, y = it.y, hL = 3.7f, hR = 3.7f, mw = 2.6f, curve = .7f, mx = it.x * 2.4f, tilt = it.x * .07f) }
    if (party && !preview) {
      inputFace(m, t)?.let { return it }
      if (m == Mood.IDLE && inp.touch == null) Party.pose()?.let { return it }
    }
    return when (m) {
      Mood.IDLE -> { if (t > nextIdle) { nextIdle = t + 2.2f + Random.nextFloat() * 2.6f; idle = pickIdle() }; if (!preview && idle !== hummed) { hummed = idle; if (abs(idle.lx) > 3f) Sound.play(R.raw.sig_look, .7f, if (idle.lx < 0) .92f else 1.1f) else if (idle.curve == 2f) Sound.play(R.raw.sig_hum) }; if (Brain.night && !preview) idle.copy(lid = max(idle.lid, .36f), y = .5f, mw = idle.mw * .8f) else if (preview) idle else { val since = System.currentTimeMillis() - Brain.toneAt; Heart.colour(if (Brain.tone.isNotEmpty() && since in 0..6000) Speech.face(Brain.tone).let { it.copy(lx = it.lx + idle.lx * .3f) } else idle) } }
      Mood.LISTEN -> Pose(lx = -4f + min(Brain.typed, 26) * .31f, ly = 3f, y = 1f, hL = 3.6f, hR = 3.6f, mw = 2.4f, curve = .6f, mx = -2f + min(Brain.typed, 26) * .15f, brow = .8f)
      Mood.THINK -> { val a = t * 1.1f; Pose(lx = 3.4f * sin(a), y = 1.4f, ly = -2.4f + .4f * cos(a * 2), hL = 2.9f, hR = 3.4f, mw = 1.6f, curve = 0f, mx = 2.6f * sin(a), brow = 1f, bL = -.3f, bR = .9f, tilt = .05f * sin(a)) }
      Mood.SPEAK -> { if (Brain.words != saidN) { saidN = Brain.words; saidAt = t; if (Brain.fresh) nodAt = t }
        // the mouth makes the shape of the vowel and closes again; the first beat of a sentence gets a nod
        val e = sin(PI.toFloat() * ((t - saidAt) / .15f).coerceIn(0f, 1f)); val (o, w) = when (Brain.vowel) { 'a' -> 2.5f to 3.5f; 'e' -> 1.3f to 4.3f; 'i' -> .8f to 4.6f; 'o' -> 2.3f to 2.1f; else -> 1.3f to 1.5f }; val nod = sin(PI.toFloat() * ((t - nodAt) / .34f).coerceIn(0f, 1f))
        val f = Heart.colour(Speech.face(Brain.tone)); val q = Brain.mark == '?'; val x = Brain.mark == '!'
        f.copy(open = f.open * .4f + o * e, mw = f.mw + (w - f.mw) * (.35f + .5f * e), curve = f.curve * (1 - .45f * e), joy = f.joy * .8f, lx = f.lx + .8f * sin(t * .9f), y = f.y + .9f * nod + .2f * sin(t * 4), hL = f.hL + if (x) .5f else 0f, hR = f.hR + if (x || q) .5f else 0f,
          brow = max(f.brow, if (q || x) 1f else .75f * nod), bL = f.bL + (if (x) .6f else 0f) + .5f * nod, bR = f.bR + (if (q || x) .8f else 0f) + .5f * nod, tilt = f.tilt + (if (q) -.06f else 0f) + .025f * sin(t * 1.3f)) }
      Mood.ASK -> { val c = Brain.charge; Pose(ly = 3.1f - 2.6f * c, hL = 3.1f + c * 1.2f, hR = 3.9f + c * .5f, mw = 2.3f - c * .7f, curve = -.1f, open = c * 1.6f, brow = 1f, bL = .1f + c, bR = 1.1f, tilt = -.07f * (1 - c), x = if (c > .02f) .18f * sin(t * 38) * c else 0f) }
      Mood.HEAR -> { val l = Brain.level; Pose(lx = 1.6f * sin(t * 1.7f) * (.3f + l), ly = -.6f, hL = 3.7f + l * .9f, hR = 3.7f + l * .9f, w = 2.6f, mw = 2.2f + l, curve = .8f, open = .2f + l * .9f, brow = 1f, bL = .3f + l, bR = .3f + l, tilt = .09f + .03f * sin(t * 1.3f), y = -.4f) }
      Mood.WORRY -> Pose(lx = 3.6f * sin(t * .7f), ly = 1.2f, lid = .26f, slope = -.38f, mw = 2.8f, curve = -1.1f, brow = 1f, bL = .5f, bR = .5f, y = .6f)
      Mood.PURR -> Pose(hL = .5f, hR = .5f, joy = .85f, mw = 4.2f, curve = 2.1f, x = .16f * sin(t * 60), y = .5f + .4f * sin(t * 3.9f), tilt = .07f * sin(t * 1.9f))
      Mood.EAT -> { val c = abs(sin(t * 9.2f)); Pose(ly = 1.4f, hL = 2.6f, hR = 2.6f, joy = .35f, mw = 3.4f + .8f * c, curve = .6f, open = 2.1f * c, y = .5f * c) }
      // keeping an eye out: a slow look aside, one eye a little wider, then back (Jobs.glance)
      Mood.PEEK -> { val k = if (Brain.calm) 1f else (t * .9f).coerceAtMost(1f); Pose(lx = 4.6f * k, ly = -.8f * k, hL = 3.3f, hR = 3.9f, w = 2.6f, mw = 2.2f, curve = .5f, brow = 1f, bL = .2f, bR = .9f * k, tilt = .05f * k) }
      Mood.LIFT -> Pose(ly = -2.2f, hL = 4.1f, hR = 4.1f, w = 2.7f, mw = 3f, curve = 1.6f, open = .5f, brow = 1f, bL = 1.2f, bR = 1.2f, y = -.7f)
      Mood.GLAD -> Pose(joy = 1f, mw = 5.2f, curve = 2.4f, open = .7f + .3f * sin(t * 5), y = -.7f * abs(sin(t * 4.2f)), tilt = .06f * sin(t * 2.1f))
      Mood.SHRUG -> Pose(lid = .42f, mw = 3.2f, curve = -.2f, mx = 1.2f, brow = 1f, bL = .9f, bR = .9f, tilt = .07f, lx = 2.2f)
      Mood.SLEEP -> Pose(hL = .42f, hR = .42f, w = 2.7f, mw = 1.3f, curve = .2f, open = .45f + .4f * sin(t * 1.3f), y = 1.2f + .5f * sin(t * 1.3f), tilt = .08f)
      Mood.POKED -> touched((System.currentTimeMillis() - Brain.reactedAt) / 1000f, t)
      Mood.PLAY -> Pose(lx = ((ballX - 17.5f) / 18f * 6f).coerceIn(-5f, 5f), ly = ((ballY - 12f) / 13f * 4f).coerceIn(-3.4f, 3.6f), hL = 3.8f, hR = 3.8f, w = 2.6f, mw = 3.6f, curve = 1.7f, open = if (ballY < 7) 1.1f else .3f, x = ((ballX - 17.5f) / 18f * 2f), tilt = (ballX - 17.5f) / 18f * .07f, y = if (t - nudgeAt < .16f) 1.4f else 0f)
      Mood.DIZZY -> Pose(spin = 1f, mw = 3.4f, curve = .5f * sin(t * 6), tilt = .13f * sin(t * 4), x = 1.2f * sin(t * 4))
      Mood.TOUR -> when (Brain.tour) { 1 -> Pose(lx = -5f, hL = 3.7f); 2 -> Pose(lx = 5f, hR = 3.7f); 3 -> Pose(joy = 1f, mw = 5.4f, curve = 2.6f, open = 1f)
        4 -> Pose(hL = 4.4f, hR = 4.4f, w = 3f, mw = 1.4f, open = 1.9f, curve = 0f, brow = 1f, bL = 1.4f, bR = 1.4f); 5 -> Pose(lid = .38f, slope = .42f, mw = 3.6f, curve = -1.5f, brow = 1f, bL = -.9f, bR = -.9f)
        6 -> Pose(hR = .42f, mw = 4.4f, curve = 2f, tilt = .1f); 7 -> Pose(lid = .30f, slope = -.4f, mw = 3f, curve = -1.4f, ly = 1.6f); 8 -> Pose(spin = 1f, mw = 3f, curve = .4f, tilt = .1f * sin(t * 4)); else -> Pose() }
    }
  }
  /** Every way he can take a touch. q is the seconds since it landed. */
  private fun touched(q: Float, t: Float, k: String = Brain.reaction, px: Float = Brain.touchX, py: Float = Brain.touchY): Pose { val side = if (px < 0) -1f else 1f
    return when (k) {
      "boop" -> if (q < .5f) Pose(lx = px * 5f, ly = 1.2f + py * 3f, hL = 3.8f, hR = 3.8f, mw = 1.5f, curve = .2f, open = .5f, brow = 1f, bL = .7f, bR = .7f, y = .5f) else Pose(mw = 4.8f, curve = 2.1f, lx = px * 2f, tilt = .06f * side)
      "wink" -> Pose(hL = if (side < 0) .42f else 3.5f, hR = if (side < 0) 3.5f else .42f, mw = 4.6f, curve = 2f, mx = side, tilt = .09f * side)
      "giggle" -> { val k = abs(sin(q * 21f)); Pose(joy = 1f, mw = 4.8f, curve = 2.2f, open = .4f + .8f * k, y = .9f * k, x = .5f * sin(q * 27f), tilt = .05f * sin(q * 13f)) }
      "wince" -> if (q < .75f) Pose(hL = if (side < 0) .42f else 2.7f, hR = if (side < 0) 2.7f else .42f, slope = .1f, mw = 2.6f, curve = -.8f, x = -side * 1.6f, tilt = -side * .07f, brow = 1f, bL = -.4f, bR = -.4f) else Pose(lx = side * 2f, lid = .12f, mw = 3f, curve = .5f, x = -side * .8f)
      "dodge" -> if (q < 1.1f) Pose(x = -side * 6.5f, lx = side * 4.6f, hL = 3.9f, hR = 3.9f, mw = 1.8f, curve = .2f, open = .4f, brow = 1f, bL = 1f, bR = 1f, tilt = -side * .1f) else Pose(lx = side * 3f, x = -side * 1.5f, lid = .15f, mw = 4.4f, curve = 1.9f, mx = side)
      "peek" -> if (q < .7f) Pose(hL = .42f, hR = .42f, mw = 1.8f, curve = -.2f, y = .6f) else if (q < 1.4f) Pose(hL = if (side < 0) 3f else .42f, hR = if (side < 0) .42f else 3f, lx = side * 1.6f, mw = 2f, curve = .3f, brow = 1f, bL = .4f, bR = .4f) else Pose(mw = 4.6f, curve = 2f)
      "sneeze" -> if (q < .75f) { val k = q / .75f; Pose(ly = -1.5f * k, lid = .55f * k, open = .6f + 1.7f * k, mw = 2.2f, curve = 0f, y = -2f * k, brow = 1f, bL = 1.3f * k, bR = 1.3f * k, x = .25f * k * sin(t * 40f)) } else if (q < 1f) Pose(hL = .42f, hR = .42f, y = 3.4f, mw = 3f, curve = -.4f, open = .4f) else Pose(lid = .22f, hL = 2.8f, hR = 3.5f, mw = 2.2f, curve = .3f, lx = 1.4f * sin(q * 8f))
      "yes" -> Pose(lx = px * 2f, lid = .3f, mw = 2.8f, curve = .05f, brow = 1f, bL = -.1f, bR = 1.2f, tilt = -.04f)
      "lookup" -> Pose(ly = -3.4f, lx = px * 3f, hL = 3.7f, hR = 3.7f, mw = 2.2f, curve = .5f, open = .3f, brow = 1f, bL = 1f, bR = 1f, y = .5f)
      "nuzzle" -> Pose(joy = .9f, hL = .8f, hR = .8f, mw = 4f, curve = 2f, x = px * 3f + .5f * sin(t * 7f), y = py * 2f, tilt = px * .12f)
      "hop" -> { val k = abs(sin(q * 6.2f)); Pose(joy = .7f, mw = 4.8f, curve = 2.2f, open = .5f * k, y = -3.4f * k + .6f) }
      "yawn" -> { val k = sin((q / 2f).coerceIn(0f, 1f) * PI.toFloat()); Pose(lid = .25f + .5f * k, mw = 2.4f + .5f * k, curve = 0f, open = 2.8f * k, y = -.8f * k, tilt = .06f) }
      "grumble" -> Pose(slope = .36f, lid = .34f, lx = -px * 4f, mw = 3.2f, curve = -1f + .15f * sin(t * 22f), mx = .5f * sin(t * 17f), brow = 1f, bL = -.8f, bR = -.8f)
      "oneeye" -> Pose(hL = if (q < .5f) .42f else 1.7f, hR = .42f, lid = .1f, mw = 1.6f, curve = -.1f, y = 1.2f, tilt = .08f)
      else -> Pose(hL = 4.3f, hR = 4.3f, w = 2.9f, mw = 1.5f, curve = 0f, open = 1.5f, brow = 1f, bL = 1.3f, bR = 1.3f, y = -.5f) } }

  // ---- a ball made of light. It falls the way the phone is held, and a tap sends it back up.
  private var ballX = 17.5f; private var ballY = -3f; private var bvx = 0f; private var bvy = 0f; private var playing = false; private var bats = 0; private var nudgeAt = -9f
  private fun ball(t: Float, dt: Float) { val on = Brain.mood == Mood.PLAY; if (on && !playing) { ballX = 8f + Random.nextFloat() * 19f; ballY = -3f; bvx = if (ballX < 17) 7f else -7f; bvy = 0f; bats = Brain.bats }; playing = on; if (!on) return
    if (Brain.bats != bats) { bats = Brain.bats; bvy = -(33f + Random.nextFloat() * 7f); bvx = (ballX - 17.5f - Brain.touchX * 14f).coerceIn(-1f, 1f) * 8f + (Random.nextFloat() - .5f) * 12f; Sound.play(R.raw.sig_poke, .8f, 1.1f + min(bats, 8) * .06f) }
    bvy += 58f * dt; bvx += -Motion.gx / 9.8f * 26f * dt; ballX += bvx * dt; ballY += bvy * dt
    if (ballX < 2f || ballX > COLS - 3f) { ballX = ballX.coerceIn(2f, COLS - 3f); bvx *= -.8f }
    // when it is about to lie still, he bumps it up himself
    if (ballY > ROWS - 3f && bvy > 0) { ballY = ROWS - 3f; val hard = bvy; bvy *= -.8f; if (abs(bvy) < 17f) { bvy = -(27f + Random.nextFloat() * 6f); bvx += (17.5f - ballX) * .5f; nudgeAt = t }; Sound.play(R.raw.sig_tap, (hard / 50f).coerceIn(.2f, .7f), .8f) } }

  private fun pickIdle() = when (Random.nextInt(11)) { 0, 1 -> Pose(lx = -4.4f, x = -1f, tilt = -.04f); 2, 3 -> Pose(lx = 4.4f, x = 1f, tilt = .04f); 4 -> Pose(ly = -2.6f, mw = 2f, curve = .3f); 5 -> Pose(ly = 2.8f, mw = 3f)
    6 -> Pose(mw = 5f, curve = 2f, joy = .0f, tilt = .05f); 7 -> Pose(hR = 2.1f, hL = 3.8f, brow = 1f, bL = 1f, mw = 2.6f, curve = .2f, tilt = -.07f); 8 -> Pose(lid = .34f, mw = 2.4f, curve = .2f); else -> Pose() }

  /** Advances the face and returns brightness (0..1) for every light. */
  fun step(t: Float, inp: LightInput, preview: Boolean, out: FloatArray,
           width: Int = COLS, height: Int = ROWS, originX: Int = 0, originY: Int = 0) {
    val dt = if (last < 0) .016f else (t - last).coerceIn(0f, .05f); last = t; if (party && !preview) Party.step()
    val tg = target(t, inp, preview).arr(); if (!preview) { physics(t, dt); feel(tg, t); ball(t, dt) }
    val sc = stage(t, preview); val sct = sc?.let { stageTime(it, t) } ?: 0f
    // walking in on him mid-scene: his face is already where the scene has it, not on its way there
    if (sc !== lastScene) { lastScene = sc; if (sc != null && sc.snap) for (i in v.indices) { v[i] = tg[i]; vel[i] = 0f } }
    for (i in v.indices) { val k = if (i < 2) 150f else if ((i == 8 || i == 10) && !preview && Brain.mood == Mood.SPEAK) 900f else 95f; val c = 2 * sqrt(k) * .82f; vel[i] += ((tg[i] - v[i]) * k - vel[i] * c) * dt; v[i] += vel[i] * dt }
    if (t > blinkAt) { if (t > blinkAt + .17f) blinkAt = t + if (Random.nextInt(5) == 0) .14f else 1.8f + Random.nextFloat() * 3.4f }
    val b = if (t > blinkAt && !Brain.calm) 1f - sin(((t - blinkAt) / .17f).coerceIn(0f, 1f) * PI.toFloat()) else 1f; blink = b
    if (!preview) { if (Brain.ask != asked) { asked = Brain.ask; if (asked != null) { askAt = if (asked?.card != null) -9f else t; g = Brain.glyph } }
      if (Brain.sentTick != tick) { tick = Brain.sentTick; doneAt = if (scene != null && !Brain.refused) t + .65f else t; g = Brain.glyph } }
    val since = t - doneAt; val tourHeart = !preview && Brain.mood == Mood.TOUR && Brain.tour == 9
    if (tourHeart) g = "heart"
    val want = if (tourHeart || t - askAt in .1f.. 1.5f || since in 0f..1.25f) 1f else 0f
    glyph += (want - glyph) * (1 - exp(-dt * 7f)); fly = if (since in .35f..1.6f && g == "mail") (since - .35f).pow(2) * 42f else 0f
    val gl = G[g]!!; val gw = gl[0].length; val gx0 = (COLS - gw) / 2f + fly; val gy0 = (ROWS - gl.size) / 2f - if (g == "mail") fly * .28f else 0f
    var cx = COLS / 2f - .5f + v[17] + (body?.dx ?: sx); var cy = ROWS / 2f - .5f + v[18] + (body?.dy ?: sy); val ct = cos(v[16] + lvl); val st = sin(v[16] + lvl)
    if (!preview) picture(t, dt); if (party) Party.art = art; val pic = scene; val pc = cos(hop[3]); val ps = sin(hop[3])
    val rp = inp.ripple; val rr = (t - inp.rippleAt) * 21f
    // Sample every wallpaper light in face-local coordinates. Expressions can
    // extend past the collision box (a long look, raised brows or a dodge).
    if (wallpaper?.active == true) {
      cx = fitFace(cx + originX + .5f, width.toFloat(), ct, -st, v) - originX - .5f
      cy = fitFace(cy + originY + .5f, height.toFloat(), st, ct, v) - originY - .5f
    }
    // A conservative feature bound avoids evaluating both eyes and the mouth for distant lights, in the app and on the
    // wallpaper. It follows the expression and rotation, not a light window. Each term is the reach of one part:
    // an eye's box (half width plus the .55 edge), the joy arc (4.3) and the swirl (4.1), the brows, the mouth.
    val extra = max(if (v[7] > .02f) 4.3f else if (v[19] > .02f) 4.1f else 0f, if (v[20] > .02f) LENS * v[4] / 2.4f + 1.1f else 0f)
    val eyeW = max(v[4] + .55f, extra); val eyeH = max(max(.42f, max(v[2], v[3])) + .55f, extra)
    val featureX = max(6.6f + max(abs(v[0]) + eyeW, abs(v[0]) * .7f + 3f), abs(v[11]) + 1.16f * max(.8f, v[8]))
    val mouthY = 5.2f + v[12] + .22f * v[1]
    val mouthH = 1.02f + .8f * abs(v[9]) + 1.15f * max(0f, v[10])
    val featureTop = min(mouthY - mouthH, min(v[1] - 2.5f - eyeH, if (v[13] > .03f) .6f * v[1] - 7.6f - max(v[14], v[15]) - 1.05f else 0f))
    val featureBottom = max(mouthY + mouthH, max(v[1] - 2.5f + eyeH, if (v[13] > .03f) .6f * v[1] - 7.6f - min(v[14], v[15]) + 1.05f else 0f))
    // read his state once per frame, not once per light: each read of Compose state has a cost, and 972 lights times a
    // few reads was a fifth of the main thread's work
    val mood = if (preview) null else Brain.mood; val charge = if (mood == Mood.ASK) Brain.charge else 0f
    val sleeping = mood == Mood.SLEEP; val thinking = mood == Mood.THINK; val charging = mood == Mood.ASK && charge > .01f
    val partyAir = party && !preview; val own = !preview && wallpaper == null
    sc?.frame(sct); val scDraws = sc != null && sc.draws(sct); val shade = if (sc === staged && sc != null) sc.dim(sct) else if (party && !preview && wallpaper == null) Life.dim() else 1f
    // dimmed for the night, his air goes down the most and his face less, so a sleeping face still reads
    val faceShade = 1 - (1 - shade) * .3f
    val lensOpen = if (v[20] > .02f) v[20] * sat((min(v[2], v[3]) * blink - .6f) / 1.6f) else 0f
    // the air's two slow waves, as sines of each light's fixed phase turned by the time: four sines a frame, not two per light
    if (airW != width || airH != height) { airW = width; airH = height; val n = width * height
      airS1 = FloatArray(n); airC1 = FloatArray(n); airS2 = FloatArray(n); airC2 = FloatArray(n)
      for (q in 0 until n) { val c = q % width; val r = q / width; val a = c * .42f + r * .5f; val b = c * .17f - r * .6f
        airS1[q] = sin(a); airC1[q] = cos(a); airS2[q] = sin(b); airC2[q] = cos(b) } }
    val ts1 = sin(t * 1.15f); val tc1 = cos(t * 1.15f); val ts2 = sin(t * .7f); val tc2 = cos(t * .7f); val atZero = originX == 0 && originY == 0
    for (row in 0 until height) for (col in 0 until width) {
      val i = col - originX; val j = row - originY
      val px = i - cx; val py = j - cy; val x = px * ct + py * st; val y = -px * st + py * ct
      var f = 0f
      // the bound is exact: outside it the eyes, brows and mouth below are all 0 (see the bound above)
      if (exhaustive || abs(x) <= featureX && y in featureTop..featureBottom) {
        f = max(eye(x + 6.6f - v[0], y + 2.5f - v[1], v[2] * blink, -1f, t), eye(x - 6.6f - v[0], y + 2.5f - v[1], v[3] * blink, 1f, t))
        if (v[13] > .03f) f = max(f, max(brow(x + 6.6f - v[0] * .7f, y + 7.6f - v[1] * .6f + v[14], -1f), brow(x - 6.6f - v[0] * .7f, y + 7.6f - v[1] * .6f + v[15], 1f)) * v[13])
        f = max(f, mouth(x - v[11], y - 5.2f - v[12] - v[1] * .22f))
        // the bridge between his two lenses
        if (lensOpen > .002f) f = max(f, sat(6.6f - LENS * v[4] / 2.4f + .6f - abs(x - v[0])) * sat(1f - abs(y + 2.5f - v[1])) * lensOpen)
      }
      var clear = 1f; if (scDraws) { f = sc!!.light(i, j, sct, f, noise(j, i)); clear = sc.airHere }
      val gm = sat(glyph * 1.7f - noise(i, j) * .7f)
      if (gm > 0) { val a = floor(i - gx0 + .5f).toInt(); val c = floor(j - gy0 + .5f).toInt(); val on = if (c in gl.indices && a in 0 until gw && gl[c][a] == '1') 1f else 0f; f = f * (1 - gm) + on * gm }
      if (art > .02f && pic != null) { val am = sat(art * 1.7f - noise(j, i) * .7f); if (am > 0) { val qx = i - 17.5f - hop[0]; val qy = j - 13f - hop[1]; val ax = floor((qx * pc + qy * ps) / hop[2] + 12f).toInt(); val ay = floor((-qx * ps + qy * pc) / hop[2] + 12f).toInt(); f = f * (1 - am) + (if (pic.lit(ax, ay)) am else 0f) } }
      if (sleeping) f = max(f, zed(i, j, t))
      if (!preview && playing) { val bd = hypot(i - ballX, j - ballY); if (bd < 3.4f) f = if (bd < 2.1f) sat(2.6f - bd) else f * sat(bd - 2.4f) }
      val here = row * width + col; val still = .20f + .07f * (airS1[here] * tc1 - airC1[here] * ts1) + .05f * (airS2[here] * tc2 + airC2[here] * ts2) // = air(col, row, t)
      val amb = if (bare) 0f else (if (partyAir) Party.air(i, j, if (atZero && !exhaustive) still else air(i, j, t)) else if (exhaustive) air(col, row, t) else still) + (if (slosh > .02f) { val a = i - COLS / 2f + .5f; val b = j - ROWS / 2f + .5f; val side = -a * dy + b * dx; .30f * slosh * sat((a * dx + b * dy - 5.5f + .9f * sin(side * .45f + t * 5f) + 1.6f * sloshV * sin(side * .16f)) / 2.2f) } else 0f)
      val ring = if (rr in 0f..44f) { val rd = hypot(i - rp.x, j - rp.y); .55f * exp(-((rd - rr) * .55f).pow(2)) * (1 - rr / 44f) } else 0f
      var work = 0f; if (thinking && sc?.hush != true && i in 0 until COLS && j == ROWS - 1) { val q = (i - t * 15f).mod(COLS.toFloat()); work = sat(1 - q / 10f) }
      if (charging && i in 0 until COLS && j in ROWS - 2 until ROWS) work = if (i < charge * COLS) 1f else work
      // showing Pip something: what he looks at becomes his lights (Looking.kt); his face comes back with the answer
      if (own && Looking.lights != null && i in 0 until COLS && j in 0 until ROWS) { f = Looking.blend(i, j, t, f, noise(j, i)); work = 0f }
      // a list or tracker he just changed becomes his lights for a moment (ListMoment.kt)
      // and his background air hushes meanwhile, so a faint light (a day with nothing logged) still reads
      else if (own && ListMoment.frame != null && i in 0 until COLS && j in 0 until ROWS) { f = ListMoment.blend(i, j, t, f, noise(j, i)); work = 0f
        out[row * width + col] = max(f, (amb + ring) * (1 - .85f * ListMoment.cover(t))).coerceIn(0f, 1f); continue }
      out[row * width + col] = max(max(f * faceShade, (amb + ring) * clear * shade), work * shade).coerceIn(0f, 1f)
    }
  }
  private fun eye(x: Float, y: Float, h0: Float, side: Float, t: Float): Float {
    val w = v[4]; val h = max(h0, .42f); val r = min(1.5f, h); val dx = abs(x) - w + r; val dy = abs(y) - h + r
    val d = hypot(max(dx, 0f), max(dy, 0f)) + min(max(dx, dy), 0f) - r
    var box = sat(.55f - d); val cut = -h + (v[5] - v[6] * side * x / w * .9f) * 2 * h; if (v[5] > .02f) box *= sat(y - cut + .5f)
    var o = box
    // keeping an eye out: the eye opens as a lens, a ring with a pupil that can look about inside it
    if (v[20] > .02f) { val k = v[20] * sat((h - .6f) / 1.6f); if (k > .002f) { val rr = LENS * w / 2.4f
      o = o * (1 - k) + max(sat(.55f - (abs(hypot(x, y) - rr) - .5f)), sat(.55f - (hypot(x - v[21], y - v[22]) - 1.05f))) * k } }
    if (v[7] > .02f) { val a = abs(hypot(x, (y - 1.4f) * 1.08f) - 3.1f) - .62f; o = o * (1 - v[7]) + sat(.55f - a) * sat(1.3f - y) * v[7] }
    if (v[19] > .02f) { val rad = hypot(x, y); val an = atan2(y, x) / (2 * PI.toFloat()); val s = (rad / 1.9f - an + t * 1.6f * -1).mod(1f); val sp = if (rad < 4.1f) sat(1.35f - abs(s - .5f) * 4.4f) else 0f; o = o * (1 - v[19]) + sp * v[19] }
    return o }
  private fun brow(x: Float, y: Float, s: Float) = sat(3.0f - abs(x)) * sat(1.05f - abs(y))
  private fun mouth(x: Float, y: Float): Float { val w = max(v[8], .8f); val u = x / w; if (abs(u) > 1.25f) return 0f
    val c = v[9] * (.55f - u * u); val o = max(0f, v[10]) * max(0f, 1 - u * u); val d = max(c - o * .5f - y, y - c - o * 1.15f)
    return sat(1.02f - max(d, 0f)) * sat((1.16f - abs(u)) * w) }
  private fun zed(i: Int, j: Int, t: Float): Float { var o = 0f
    for (k in 0..1) { val p = (t * .32f + k * .5f).mod(1f); val x = i - (26f + p * 6f + sin(p * 6f)); val y = j - (8f - p * 8f); val s = 3 + k
      val a = floor(x + .5f).toInt(); val b = floor(y + .5f).toInt(); if (a in 0..s && b in 0..s && (b == 0 || b == s || a == s - b)) o = max(o, sin(p * PI.toFloat())) }; return o }
}

@Composable fun LightCanvas(m: Modifier, now: () -> Float, inp: LightInput, ink: () -> Color, preview: Boolean = false, party: Boolean = false) {
  val face = remember { LightFace() }; face.party = party; val panel = remember { LightPanel() }
  val clock by rememberUpdatedState(now); val touch by rememberUpdatedState(inp)
  // he moves every frame, but is drawn again only when a light has visibly changed: a face at rest, or the slow air of
  // reduced motion, then costs the drawing thread nothing, and a key typed meanwhile is not kept waiting behind a frame
  var shown by remember { mutableIntStateOf(0) }
  LaunchedEffect(face, preview) { var at = 0L; var ripple = touch.rippleAt; var mood = Brain.mood; var typed = Brain.typed; var words = Brain.words; var scene = Brain.scene
    while (true) withFrameNanos { ns ->
      // reduced motion: while his lights only drift (under 2 pixels a second), he is worked out ten times a second
      // instead of every frame. A touch or a new mood is taken up on the very next frame, and anything faster than
      // the drift (a reaction, speech) runs every frame as before.
      // his own life ticks with his face in the app; a scene playing (or his lights coming back up) counts as stirred
      if (party && !preview) Life.tick(touch.touch != null)
      val stirred = touch.touch != null || touch.rippleAt != ripple || Brain.mood != mood || Brain.typed != typed || Brain.words != words || Brain.scene !== scene || Looking.lights != null || ListMoment.frame != null || party && (Life.now != null || Life.dimming)
      if (!stirred && Brain.calm && panel.drifting && ns - at < 100_000_000L) return@withFrameNanos
      val gap = if (at == 0L) 0f else (ns - at) / 1e9f; at = ns; ripple = touch.rippleAt; mood = Brain.mood; typed = Brain.typed; words = Brain.words; scene = Brain.scene
      face.step(clock(), touch, preview, panel.out); panel.pace(gap)
      if (panel.moved()) shown++ } }
  Canvas(m.graphicsLayer()) { shown; panel.draw(this, ink()) }
}
