package com.arbos.pip

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.drawscope.DrawScope
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The den in the app (the beta view since 0.30, NewLook.kt): DenRoom stepped with the phone's real gravity and shake
 * (Motion.kt), the clock's light (DenSky.kt), Brain's moods and LightFace's face on Pip, and drawn crisp at a whole
 * number of pixels a light with the same one-shader layer as PxPanel. Sounds and knocks for impacts go through
 * Sound.play and Motion.knock, so the sounds and vibration settings rule them. The room is saved on the phone when it
 * changes and restored when the app opens (DenLife.kt); while the app is not on screen nothing is stepped at all.
 */
class DenPanel {
  private var grow = 0; private var greet = false; private var ripple = -9f; private var feltKind: String? = null; private var feltAt = 0L
  /** The life kept on the phone (declared before the room, which is opened from it). */
  private var kept = DenLife.State()
  var room = open(0); private set
  // the picture at two pixels a light: his face is drawn in half-lights (0.32)
  private var rgb = IntArray(DenFrame.W * 2 * room.H * 2)
  private var pics = Array(3) { Bitmap.createBitmap(DenFrame.W * 2, room.H * 2, Bitmap.Config.ARGB_8888) }
  private var turn = 0; private var drawnVersion = -1
  private var w = 0f; private var h = 0f; private var ox = 0f; private var oy = 0f; private var cell = 0f
  private var flips = 0; private var last = -1f; private var skyAt = -9f; private var savedAt = 0f; private var soundAt = 0f; private var knockAt = 0f
  private var lastFrameMs = SystemClock.elapsedRealtime()
  private var demoDance = -1f; private var lastLx = 0f; private var lastLy = 0f; private var pushAt = -9f
  private var costStep = 0L; private var costDraw = 0L; private var costN = 0
  /** His temper or feeling of the moment (Heart), read once a second with the clock. */
  private var temper = "pip"

  companion object {
    /** The demos only (debuggable builds, MainActivity "den" extra): hours added to the clock, and how fast it runs. */
    @Volatile var clockShift = 0.0; @Volatile var clockSpeed = 1.0; private var clockFrom = System.currentTimeMillis()
    @Volatile var pending: String? = null
    fun now(): ZonedDateTime { val real = System.currentTimeMillis(); val t = clockFrom + ((real - clockFrom) * clockSpeed).toLong() + (clockShift * 3_600_000).toLong()
      return ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(t), ZoneId.systemDefault()) }
    fun speed(x: Double) { val n = now(); clockShift = 0.0; clockFrom = System.currentTimeMillis(); clockShift = (n.toInstant().toEpochMilli() - clockFrom) / 3_600_000.0; clockSpeed = x }
    fun south(zone: ZoneId) = DenSky.place(zone).first < 0f
    /** What he is doing in the den now (TalkBack), from the panel on screen. */
    var doingNow by androidx.compose.runtime.mutableStateOf<String?>(null)
  }

  /** The room for [g] extra rows, opened from what was saved: if he changed something while the app was closed and
   *  you catch him at it, the room is as it was and he finishes in front of you. */
  private fun open(g: Int): DenRoom {
    val zone = ZoneId.systemDefault(); val n = now()
    val saved = DenLife.read(Store.prefs.getString("den", null))
    val o = DenLife.open(saved, n.toInstant().toEpochMilli(), zone)
    val season = DenLife.season(n.monthValue, south(zone))
    val r = DenRoom(g, layout = if (o.caught) o.before else o.state, season0 = season)
    r.wilt = o.wilt; r.growth = o.state.growth.takeIf { it.isFinite() } ?: .6f
    // opened in the light of the hour: by day the lamp is off (he switches it when the light changes in front of you)
    r.sky = DenSky.at(n); r.lampOn = if (r.sky.phase == DenSky.Phase.DAY || r.sky.phase == DenSky.Phase.DAWN) 0f else 1f
    if (o.caught && o.item != null && o.slot != null) r.caughtCarrying(o.item, o.slot)
    // back after a while (not caught at something): he waves hello once he is settled
    greet = !o.caught && !o.asLeft
    keep(o.state.copy(placed = emptyList()))
    return r }
  private fun keep(s: DenLife.State) { kept = s; Store.prefs.edit().putString("den", DenLife.write(s)).apply() }

  /** Makes the device [g] rows taller (a tall box); a change of a row or two keeps the room. */
  fun grow(g: Int) { val n = g.coerceIn(0, 60); if (n == grow || kotlin.math.abs(n - grow) < 3 && drawnVersion >= 0) return
    grow = n; room = open(n); rgb = IntArray(DenFrame.W * 2 * room.H * 2); pics = Array(3) { Bitmap.createBitmap(DenFrame.W * 2, room.H * 2, Bitmap.Config.ARGB_8888) }; drawnVersion = -1; flips = 0 }

  /** Advances the room from [lf] (already stepped). True when the picture changed. */
  fun step(lf: LightFace, t: Float, inp: LightInput, lights: FloatArray, f: PxFace.Frame): Boolean {
    // back after a while away (the app was not on screen): he may have moved things meanwhile
    val ms = SystemClock.elapsedRealtime(); if (ms - lastFrameMs > DenLife.AWAY_TIDY) { room = open(grow); drawnVersion = -1 }; lastFrameMs = ms
    pending?.let { pending = null; demo(it) }
    lf.look(f)
    val r = room; val dt = if (last < 0) 1 / 60f else (t - last).coerceIn(0f, .05f); last = t
    // the clock's light, once a second
    if (t - skyAt > 1f || skyAt < 0) { skyAt = t; val n = now(); r.sky = DenSky.at(n); temper = Heart.soreNow.ifEmpty { Heart.lean } }
    val m = Brain.mood
    r.calm = Brain.calm; r.sleeping = m == Mood.SLEEP; r.thinking = m == Mood.THINK; r.charge = if (m == Mood.ASK) Brain.charge else 0f
    r.free = Brain.ask == null && m in listOf(Mood.IDLE, Mood.PEEK, Mood.PLAY) && !Party.on && Life.now == null
    r.beat = if (Party.on) Party.danceBeat() else if (demoDance >= 0f) { demoDance += dt * 2f; demoDance } else -1f
    r.speaking = if (m == Mood.SPEAK) 1f else 0f
    // his finer face (0.32, DenFace.kt) picks its expression from these too
    r.pip.moodName = m.name; r.pip.temper = temper; r.pip.scene = Life.now != null || f.covered
    // his face is LightFace's: every mood, reaction and scene he has
    val v = f.face; r.pip.baseFace = Pose(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11], v[12], v[13], v[14], v[15], v[16], v[17], v[18], v[19], v[20], v[21], v[22]); r.pip.blink = f.blink
    // what his lights show (a scene of his days, a photo, a list) is in the window meanwhile; a card's picture too
    r.windowLights = if (f.covered) lights else null; r.windowLightsOn += ((if (f.covered) 1f else 0f) - r.windowLightsOn) * min(1f, dt * 4f)
    r.windowPic = if (f.art > .02f) f.pic else null; r.windowPicOn = f.art
    r.glyph = f.glyphRows; r.glyphOn = f.glyph; r.glyphFly = f.fly * 20f
    if (f.dim < .6f) r.lampDim = max(r.lampDim, 1 - f.dim)
    // the phone: gravity on the screen and its push when shaken, in g
    // a touch (0.29 and before had him take every one; since 0.31 his body and arms do too): what Brain made of it
    touch(r, m, inp)
    if (greet && r.t > 1.5f) { greet = false; if (r.free) r.greet() }
    val gx = -Motion.gx / 9.8f; val gy = Motion.gy / 9.8f
    // the phone's push, in g on the screen (its y is the phone's y upside down); a jolt under .15 g is a hand, not a shake
    if (Motion.lx != lastLx || Motion.ly != lastLy) { lastLx = Motion.lx; lastLy = Motion.ly; pushAt = t }
    val fresh = t - pushAt < .2f
    val px = if (fresh) Motion.lx / 9.8f else 0f; val py = if (fresh) -Motion.ly / 9.8f else 0f; val push = hypot(px, py)
    val sx = if (push > .15f) px.coerceIn(-3f, 3f) else 0f; val sy = if (push > .15f) py.coerceIn(-3f, 3f) else 0f
    val t0 = System.nanoTime(); r.step(dt, gx, gy, sx, sy); val t1 = System.nanoTime()
    // impacts: a soft sound each (by what hit), a light knock on the big ones
    for ((speed, heavy) in r.sounds) if (t - soundAt > .07f && speed > 40f) { soundAt = t
      val vol = ((speed - 30f) / 260f).coerceIn(.08f, .8f)
      Sound.play(if (heavy > .5f) R.raw.sig_bump else if (heavy > .15f) R.raw.life_pebble else R.raw.sig_tap, vol, .9f + heavy * .3f)
      if (speed > 170f && t - knockAt > .15f) { knockAt = t; Motion.knock(speed > 320f) } }
    r.sounds.clear()
    if (r.pip.flips != flips) { flips = r.pip.flips; Sound.play(R.raw.sig_wow); Motion.knock() }
    if (t - savedAt > 4f) { savedAt = t; save() }
    if (doingNow != r.doing) doingNow = r.doing
    val before = r.version; val t2 = System.nanoTime(); r.draw(); val t3 = System.nanoTime(); still = r.version == before
    costStep += t1 - t0; costDraw += t3 - t2; costN++; if (BuildConfig.DEBUG && costN >= 300) { android.util.Log.i("PipDen", "step %.2f ms, draw %.2f ms a frame".format(costStep / 1e6 / costN, costDraw / 1e6 / costN)); costStep = 0; costDraw = 0; costN = 0 }; return r.version != before || drawnVersion != r.version }
  /** The last step changed nothing: with reduced motion the box then works ten times a second (LightCanvas). */
  var still = false; private set

  /** Keeps the room as it is now: where things lie, for a short absence. */
  fun save() { keep(kept.copy(placed = room.snapshot(), seenAt = now().toInstant().toEpochMilli())) }

  /** The demos (debuggable builds only): "speed:600" runs the clock 600 times faster, "hour:21.5" sets the time,
   *  "caught:teapot:floor" stages catching him, "topple" knocks the tower over, "shake" shakes the room. */
  private fun demo(c: String) { val p = c.split(":")
    when (p[0]) {
      "speed" -> speed(p[1].toDouble())
      "hour" -> { val n = now(); val h = n.hour + n.minute / 60.0; clockShift += p[1].toDouble() - h; if (clockShift < -12) clockShift += 24; room.sky = DenSky.at(now()) }
      "caught" -> room.caughtCarrying(p[1], p.getOrElse(2) { "floor" })
      "topple" -> room.knockTower()
      "shake" -> room.world.bodies.forEach { it.wake(); if (!it.fixed) { it.vx += (Math.random().toFloat() - .5f) * 180f; it.vy -= Math.random().toFloat() * 160f } }
      "dance" -> demoDance = if (p[1] == "on") 0f else -1f
      "tap" -> room.tap(p[1].toFloat(), p[2].toFloat())
      "reset" -> { Store.prefs.edit().remove("den").apply(); room = open(grow); drawnVersion = -1 }
    } }

  /** Hands the app's touch of the moment to the room (DenTouch.kind), where a finger rests, and where a tap landed. */
  private fun touch(r: DenRoom, m: Mood, inp: LightInput) {
    val kind = DenTouch.kind(m.name, Brain.reaction)
    if (kind != feltKind) { feltKind = kind; feltAt = System.currentTimeMillis() }
    val age = if (m == Mood.POKED) (System.currentTimeMillis() - Brain.reactedAt) / 1000f else (System.currentTimeMillis() - feltAt) / 1000f
    r.touch(kind, age, Brain.touchX, Brain.touchY, Brain.touches)
    val f = inp.touch; val p = r.pip
    if (f != null && cell > 0f) { val u = f.x * 16f; val v = f.y * 14f; val fx = p.rootX + p.upX * 20f; val fy = p.rootY + p.upY * 20f
      r.finger(fx + u * kotlin.math.cos(p.angle) - v * kotlin.math.sin(p.angle), fy + u * kotlin.math.sin(p.angle) + v * kotlin.math.cos(p.angle)) } else r.finger(null, null)
    if (inp.rippleAt != ripple) { ripple = inp.rippleAt; if (cell > 0f && w > 0f) r.ripple((inp.ripple.x / COLS * w - ox) / cell, (inp.ripple.y / ROWS * h - oy) / cell) } }

  /** A finger on the box (-1..1 each way): on Pip it is a place on his face (as the old box had it); else -1 marks it. */
  fun aim(q: Offset): Offset { if (cell <= 0f) return q
    val x = ((q.x + 1) / 2 * w - ox) / cell; val y = ((q.y + 1) / 2 * h - oy) / cell
    // his face's middle, 20 lights up his body from his feet (0.32), in his own turned frame (DenPip.onFace)
    val (u, v) = room.pip.onFace(x, y); return Offset(u, v) }
  /** A tap at (-1..1 each way): 0 it is on Pip (a poke), 1 the room took it (he goes to it), 2 the pill (Talk). */
  fun tap(q: Offset): Int { if (cell <= 0f) return 0
    val x = ((q.x + 1) / 2 * w - ox) / cell; val y = ((q.y + 1) / 2 * h - oy) / cell
    return when (room.tap(x, y)) { DenRoom.Tap.PIP, DenRoom.Tap.NONE -> 0; DenRoom.Tap.TALK -> 2; else -> 1 } }

  fun draw(d: DrawScope) = with(d) {
    w = size.width; h = size.height; val r = room; val rh = r.H
    val fit = min(size.width / DenFrame.W, size.height / rh); if (fit <= 0f) return@with
    val s = if (fit >= 2f) floor(fit) else fit; cell = s
    ox = floor((size.width - s * DenFrame.W) / 2); oy = floor((size.height - s * rh) / 2)
    val pal = DenPal.RGB; val o = r.out; val fine = r.fine; val w2 = DenFrame.W * 2
    for (q in o.indices) { val c = if (o[q] < 0) 0 else (0xFF shl 24) or pal[o[q]]; val f = 2 * (q / DenFrame.W) * w2 + 2 * (q % DenFrame.W)
      rgb[f] = fine[f].let { if (it < 0) c else (0xFF shl 24) or pal[it] }; rgb[f + 1] = fine[f + 1].let { if (it < 0) c else (0xFF shl 24) or pal[it] }
      rgb[f + w2] = fine[f + w2].let { if (it < 0) c else (0xFF shl 24) or pal[it] }; rgb[f + w2 + 1] = fine[f + w2 + 1].let { if (it < 0) c else (0xFF shl 24) or pal[it] } }
    val k = turn; turn = (turn + 1) % pics.size
    pics[k].setPixels(rgb, 0, w2, 0, 0, w2, rh * 2)
    // one picture scaled up by a whole number with no smoothing: every light a crisp square (no per-pixel shader, so a
    // phone's GPU, or a virtual phone's software one, does next to nothing)
    drawImage(pics[k].asImageBitmap(), IntOffset.Zero, IntSize(DenFrame.W * 2, rh * 2), IntOffset(ox.toInt(), oy.toInt()), IntSize((s * DenFrame.W).toInt(), (s * rh).toInt()), filterQuality = FilterQuality.None)
    drawnVersion = r.version
  }
  /** What he is doing in his room, for TalkBack. */
  val doing get() = room.doing
}
