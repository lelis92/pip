package com.arbos.pip

import kotlin.math.*
import kotlin.random.Random

/**
 * The new look in the app (beta, NewLook.kt): his face box becomes the amber room, with round Pip in it (PxWorld.kt).
 * The app's own LightFace still works out every face, touch, mood and scene exactly as in the old look; this draws the
 * result in the sixteen colours:
 *  - his face: LightFace's springs and blink, worn by the round Pip (PxPip.mirror);
 *  - where he is: real gravity in every direction (owner, 2 January 2027). He is a round thing in the room (PxBody):
 *    upright he sits on the floor, on its side he falls against that wall, upside down he falls to the ceiling, and
 *    each time he turns to stay the right way up and lands with his squash. Movement: Less keeps him on the floor;
 *  - the room's loose things lean, come loose and fall with the same gravity and shakes;
 *  - a card's picture shows in the room's window, a sent or asked glyph floats above him, zeds rise when he sleeps,
 *    a thinking light runs along the floor, a tap sends a dotted ring;
 *  - anything drawn in his lights themselves (a scene of his own life or days, a photo he looks at, a list he just
 *    changed, the ball) has no room drawing yet: the room goes dark and shows those lights, in the amber palette.
 * Pure Kotlin, so the tests draw it on a computer.
 */
class PxFace(val scale: Float = SCALE, val rows: Int = ROWS_MIN) {
  companion object {
    /** The picture's width in lights: the frame from side to side (world columns [X0] to [X0] + [W]). */
    const val W = 70; const val X0 = 1
    /** The world row of the picture's top: the casing above the frame. */
    const val TOP = 31
    /** The picture's height: the shortest room (the 0.28 room) and the tallest. The app picks one that fills its box. */
    const val ROWS_MIN = 79; const val ROWS_MAX = 104
    /** Lights to one face unit: bigger than the 0.28 room's 1 (owner, 2 January 2027: \"make pip itself larger\"). */
    const val SCALE = 1.25f
    /** The old lights' cell, in this picture's lights, when they are shown in the room's inside, 62 lights wide. */
    const val LCELL = 62f / COLS
    /** His old lights, darkest to brightest, in the room's amber. */
    val RAMP = intArrayOf(PxPalette.NIGHT, PxPalette.UMBER, PxPalette.RUST, PxPalette.EMBER, PxPalette.AMBER, PxPalette.YELLOW, PxPalette.CREAM)
    /** How far the old box slides him (Lights.kt): now only his own rare walks to the edge (Behind.app) come through it. */
    const val WALL = 7.2f
    /** The rows for a box of this shape (height over width), within the shortest and tallest room. */
    fun rowsFor(aspect: Float) = (W * aspect).toInt().coerceIn(ROWS_MIN, ROWS_MAX)
  }

  /** What LightFace has this frame (LightFace.look fills it). */
  class Frame {
    var face = Pose().arr(); var blink = 1f
    /** LightFace's slide: his own walks to the edge of the box (Behind.app), in the old box's face units. */
    var slide = 0f; var rise = 0f; var turn = 0f; var squash = 0f
    /** Something is drawn in his lights themselves (a scene, a photo, a list, the ball). */
    var covered = false
    var glyph = 0f; var glyphRows: List<String>? = null; var fly = 0f; var mail = false
    var art = 0f; var pic: ((Int, Int) -> Boolean)? = null; val hop = floatArrayOf(0f, 0f, 1f, 0f)
    /** 1 by day; lower when his life dims the lights for the night. */
    var dim = 1f; var hush = false
    var sleeping = false; var thinking = false; var charge = 0f; var night = false
    /** Gravity on the screen in g (x to the right, y down), and how hard the phone is shaken. */
    var gx = 0f; var gy = 1f; var shake = 0f; var calm = false
    /** A tap: where, in this picture's lights, and how long ago in seconds (negative: none). */
    var tapX = 0f; var tapY = 0f; var tapAge = -1f
  }

  /** The height of the picture in lights. */
  val H = rows
  private val world = PxCanvas(72, TOP + rows)
  val room = PxRoom(world, scale, bottom = TOP + rows - 4).apply { clear = true; placed = PxRoom.Placed() }
  /** Where the old lights sit when they are shown: the room's inside, in this picture's lights. */
  val lx = (room.left - X0).toFloat(); val ly = room.top - TOP + ((room.bottom - room.top) - ROWS * LCELL) / 2
  private val st = PipStyle()
  /** Pip himself, as a round thing that falls: the middle of his round head, in world lights. */
  val body = PxBody(room.left.toFloat(), room.right.toFloat(), room.top.toFloat(), room.floor.toFloat(), scale)
  /** The picture: palette indices, -1 clear. */
  val out = IntArray(W * H) { -1 }
  /** The old lights in the palette, -1 where not shown (only while [covered]). */
  val lights = IntArray(COLS * ROWS) { -1 }
  /** 0 while the room shows, 1 while his old lights do; in between they swap light by light. */
  var covered = 0f; private set
  /** Goes up whenever the picture changes, so a still room costs no drawing. */
  var version = 0; private set
  private var last = -1f
  private val prev = IntArray(W * H); private val prevLights = IntArray(COLS * ROWS)

  /** Where the round Pip is placed in the world (his centre before the lift), for the extras drawn around him. */
  var pipX = 36f; private set; var pipY = 80f; private set
  /** The middle of his face in this picture's lights, where the old box had the middle of the box. */
  var faceX = 36f; private set; var faceY = 50f; private set
  /** The middle of his round head, drawn, in world lights, and which way is up for him. */
  var headX = 36f; private set; var headY = 80f; private set; var upX = 0f; private set; var upY = -1f; private set
  /** A finger at (x, y) in this picture's lights, as the old box would have measured it (-1..1 across its 36 by 27
   *  lights, centred on his face), so a poke on an eye is a poke on an eye (Heart.kt's zones, Touch.follow). */
  fun aim(x: Float, y: Float) = ((x - faceX) / (COLS / 2f * scale)) to ((y - faceY) / (ROWS / 2f * scale))

  fun step(f: Frame, t: Float, oldLights: FloatArray) {
    val dt = if (last < 0) 1 / 60f else (t - last).coerceIn(0f, .05f); last = t
    // where he is: real gravity, or (Movement: Less) sitting still on his floor
    if (f.calm) body.home() else body.step(dt, f.gx, f.gy, f.shake)
    val a = body.angle + f.face[16]; upX = sin(body.angle); upY = -cos(body.angle)
    // his own walks to the edge of the box, along the floor he is on; his own dodges and hops ([17], [18]) move all of him
    val travel = (room.right - room.left) / 2f - st.rx * scale - 1f
    val walk = (f.slide / WALL).coerceIn(-1f, 1f) * travel
    val ownX = (f.face[17] * cos(a) - f.face[18] * sin(a)) * scale + walk * -upY
    val ownY = (f.face[17] * sin(a) + f.face[18] * cos(a)) * scale + walk * upX
    // all of him stays inside the walls, whatever his turn, squash or dodge
    var hx = body.x + ownX; var hy = body.y + ownY
    hx = hx.coerceIn(body.left + body.reach(-1f, 0f), body.right - body.reach(1f, 0f))
    hy = hy.coerceIn(body.top + body.reach(0f, -1f), body.bottom - body.reach(0f, 1f))
    headX = hx; headY = hy
    // the room places him by the point below his head (PxPip.draw lifts him back up and adds his own shifts, but not
    // the walk, which is why it is put back here)
    val up = (PxPip.LIFT - st.oy) * scale
    pipX = hx - ownX + walk * -upY - upX * up; pipY = hy - ownY + walk * upX - upY * up
    val faceCx = hx + upX * st.oy * scale; val faceCy = hy + upY * st.oy * scale
    faceX = faceCx - X0; faceY = faceCy - TOP
    room.placed!!.let { it.x = pipX; it.y = pipY; it.angle = body.angle; it.squash = body.squash }
    room.pip.mirror(f.face, f.blink)
    if (f.calm) room.step(t, dt, 0f, 1f, 0f) else room.step(t, dt, f.gx, f.gy, f.shake)
    val lamp = (if (f.sleeping || f.night) .45f else 1f) * f.dim.coerceIn(0f, 1f)
    room.draw(t, lamp)
    covered += ((if (f.covered) 1f else 0f) - covered) * (1 - exp(-dt * 9f))
    if (f.covered && covered > .985f) covered = 1f; if (!f.covered && covered < .015f) covered = 0f
    extras(f, t)
    // the inside goes dark where his old lights come through
    if (covered > 0f) for (j in room.top until room.bottom) for (i in room.left until room.right) if (Bayer.at(i, j) < covered) world[i, j] = PxPalette.NIGHT
    // nothing outside the frame: a leaf swung out by a tilt or a shake stays in the room
    val x0 = room.left - 4; val x1 = room.right + 4; val y1 = room.bottom + 4
    for (j in 0 until H) for (i in 0 until W) { val wi = i + X0; out[j * W + i] = if (wi < x0 || wi >= x1 || j + TOP >= y1) -1 else world.px[(j + TOP) * world.w + wi] }
    for (q in lights.indices) { val i = q % COLS; val j = q / COLS
      lights[q] = if (covered > 0f && Bayer.at(i, j) < covered) ramp(oldLights[q], i, j) else -1 }
    if (!out.contentEquals(prev) || !lights.contentEquals(prevLights)) { version++; out.copyInto(prev); lights.copyInto(prevLights) }
  }

  /** One old light's brightness as one of the room's amber colours, dithered between steps (no blending). */
  fun ramp(v: Float, i: Int, j: Int): Int {
    // his air (about .13 to .32) stays near night; a full light is white
    val e = ((v - .24f) / .76f).coerceIn(0f, 1f)
    val k = (e * (RAMP.size - 1) + (Bayer.at(i, j) - .5f) * .9f).roundToInt().coerceIn(0, RAMP.size - 1)
    return if (v <= .02f) PxPalette.NIGHT else RAMP[k] }

  private fun inside(i: Int, j: Int) = i >= room.left && i < room.right && j >= room.top && j < room.bottom
  private fun put(i: Int, j: Int, c: Int) { if (inside(i, j)) world[i, j] = c }
  private fun sat(x: Float) = x.coerceIn(0f, 1f)

  private fun extras(f: Frame, t: Float) {
    val th = room.theme
    // above his head is along his own \"up\": on the ceiling that is toward the floor
    val crown = (st.ry - st.oy) * scale
    val topX = headX + upX * crown; val topY = headY + upY * crown
    // a card's picture, in his window: it arrives and leaves the way it does in his lights (Lights.kt's hop)
    val pic = f.pic
    if (f.art > .02f && pic != null) { val cx = 37f; val cy = 58f; val pc = cos(f.hop[3]); val ps = sin(f.hop[3]); val sc = max(.05f, f.hop[2])
      for (j in room.top until room.floor) for (i in room.left until room.right) { if (Bayer.at(i, j) >= f.art) continue
        val qx = i + .5f - cx - f.hop[0]; val qy = j + .5f - cy - f.hop[1]
        val ax = floor((qx * pc + qy * ps) / sc + 12f).toInt(); val ay = floor((-qx * ps + qy * pc) / sc + 12f).toInt()
        if (ax !in -1..24 || ay !in -1..24) continue
        world[i, j] = if (ax == -1 || ax == 24 || ay == -1 || ay == 24) th.frameHot else if (pic(ax, ay)) PxPalette.CREAM else PxPalette.NIGHT } }
    // a glyph (mail going, a question, a key, a tick): it floats above him, white with a dark edge, kept in the room
    val rows = f.glyphRows
    if (f.glyph > .02f && rows != null) { val gw = rows[0].length; val gh = rows.size
      val lift = gh / 2f + 3f + if (f.mail) f.fly * .28f else 0f
      val x0 = (topX + upX * lift - gw / 2f + f.fly).roundToInt().coerceIn(room.left + 1, room.right - gw - 1)
      val y0 = (topY + upY * lift - gh / 2f).roundToInt().coerceIn(room.top + 1, room.bottom - gh - 1)
      fun on(a: Int, b: Int) = b in rows.indices && a in 0 until gw && rows[b][a] == '1'
      for (b in -1..gh) for (a in -1..gw) { val i = x0 + a; val j = y0 + b; if (Bayer.at(i, j) >= f.glyph) continue
        if (on(a, b)) put(i, j, PxPalette.CREAM) else if (on(a - 1, b) || on(a + 1, b) || on(a, b - 1) || on(a, b + 1)) put(i, j, PxPalette.NIGHT) } }
    // asleep: two small zeds drift up from the top of his head
    if (f.sleeping) for (k in 0..1) { val p = (t * .32f + k * .5f).mod(1f); val side = 9f * scale + p * 6f + sin(p * 6f); val rise = 12f * p - 2f
      val zx = (topX - upY * side + upX * rise).roundToInt(); val zy = (topY + upX * side + upY * rise).roundToInt(); val s = 3 + k
      val show = sin(p * PI.toFloat()); for (b in 0..s) for (a in 0..s) if ((b == 0 || b == s || a == s - b) && Bayer.at(zx + a, zy + b) < show) put(zx + a, zy + b, PxPalette.CREAM) }
    // thinking: a light runs along the floor; a held yes fills it from the left
    val row = room.bottom - 3
    if (f.thinking && !f.hush) for (i in room.left until room.right) { val q = (i - room.left - t * 15f).mod((room.right - room.left).toFloat()); if (sat(1 - q / 10f) > Bayer.at(i, row)) { world[i, row] = PxPalette.CREAM } }
    if (f.charge > .01f) for (i in room.left until room.right) if (i - room.left < f.charge * (room.right - room.left)) { world[i, row] = PxPalette.LEMON; world[i, row + 1] = PxPalette.LEMON }
    // a tap: a dotted ring spreads from the finger and fades
    if (f.tapAge in 0f..1.6f) { val r = f.tapAge * 30f; val fade = 1 - f.tapAge / 1.6f; val cx = f.tapX + X0; val cy = f.tapY + TOP
      for (j in room.top until room.bottom) for (i in room.left until room.right) { val d = hypot(i + .5f - cx, j + .5f - cy)
        if (abs(d - r) < .75f && Bayer.at(i, j) < fade * .8f) world[i, j] = PxPalette.CREAM } }
  }
}

/**
 * Pip in his room as a round thing under real gravity (owner, 2 January 2027: \"flipping the phone around [should] make
 * pip move properly\"). World lights and seconds. (x, y) is the middle of his round head; he meets the floor, the
 * ceiling and both walls with his outline, plus his two nubs on whichever side is up for him. Gravity pulls him
 * whichever way the phone is held; he turns so his feet point along it (a big turn is a moment of alarm, [flips]),
 * rolls along a slope, and lands with a squash and a bump ([hits]). LightFace reads [angle], [squash] and [speed]
 * (LightFace.room), so his face reacts the way it does on the background.
 */
class PxBody(val left: Float, val right: Float, val top: Float, val bottom: Float, val scale: Float, seed: Int = 11) : Tumble {
  companion object {
    /** Lights a second squared for one g: he crosses the tallest room in about half a second. */
    const val G = 340f
    /** Impacts under this speed (lights a second) just stop; above [LOUD] they squash him and make his bump. */
    const val SOFT = 30f; const val LOUD = 55f
  }
  private val st = PipStyle()
  var x = 0f; private set; var y = 0f; private set
  var vx = 0f; private set; var vy = 0f; private set
  /** His turn: 0 upright, pi upside down, positive toward his left wall (Fall.kt's sense). */
  override var angle = 0f; private set
  private var turn = 0f; private var goal = 0f; private var alarmed = false; private var rest = 0f
  override var squash = 0f; private set
  /** How fast he is moving, in face units a second (the same measure as Fall.speed). */
  override var speed = 0f; private set
  /** Impacts since they were last taken, each its speed in lights a second (PxPanel makes the bump and the knock). */
  val hits = ArrayList<Float>()
  /** Big turns started (the moment of alarm when the phone is turned over); PxPanel makes his wow. */
  var flips = 0; private set
  /** In the middle of a big turn: LightFace shows his alarmed face meanwhile, as in the old box. */
  override val turning get() = alarmed
  private val rnd = Random(seed)

  /** How far all of him reaches from his middle toward the unit direction (dx, dy): his squashed round outline
   *  (PxPip.draw squashes it .22 across and stretches it .16 up and down, in his own turned frame), its one-light
   *  dark rim, and his two nubs on whichever side is up for him. */
  fun reach(dx: Float, dy: Float): Float { val ux = sin(angle); val uy = -cos(angle)
    val along = ux * dx + uy * dy; val across = -uy * dx + ux * dy
    val ex = st.rx * (1 - .22f * squash) * scale * across; val ey = st.ry * (1 + .16f * squash) * scale * along
    return sqrt(ex * ex + ey * ey) + 1f + 1.9f * scale * max(0f, along) }
  init { home() }

  /** Where he sits when the phone is upright or he moves less: a little left of the middle of the floor, between the
   *  plant and the pebble tower, so he does not knock the tower down by sitting in it. */
  val homeX get() = left + (right - left) * .45f
  /** Movement: Less, or a fresh start: sitting still on the floor at [homeX], upright. */
  fun home() { angle = 0f; turn = 0f; goal = 0f; squash = 0f; vx = 0f; vy = 0f; speed = 0f; alarmed = false
    x = homeX; y = bottom - reach(0f, 1f) }

  /** One step under gravity (gx, gy) in g on the screen, x to the right and y down; [shake] is how hard the phone is
   *  being shaken (Motion.speed, 0 to 2). */
  fun step(dt: Float, gx0: Float, gy0: Float, shake: Float) {
    if (!gx0.isFinite() || !gy0.isFinite() || !shake.isFinite() || !dt.isFinite()) return
    val gx = gx0.coerceIn(-1.2f, 1.2f); val gy = gy0.coerceIn(-1.2f, 1.2f); val g = hypot(gx, gy)
    // feet along gravity, once it clearly points somewhere (flat on a table it keeps the last way)
    if (g > .38f) goal = -atan2(gx, gy)
    val elapsed = dt.coerceIn(0f, .06f); val n = max(1, ceil(elapsed * 240f).toInt()); val h = elapsed / n
    for (k in 0 until n) {
      var d = goal - angle; d -= (2 * PI * floor((d + PI) / (2 * PI))).toFloat()
      if (abs(d) > 1.75f) { if (!alarmed) { alarmed = true; flips++ } } else if (abs(d) < 1f) alarmed = false
      turn += (d * 70f - turn * 13f) * h; angle += turn * h
      if (abs(d) < .003f && abs(turn) < .02f) { angle = goal; turn = 0f }
      vx += G * gx * h; vy += G * gy * h
      if (shake > .35f) { vx += (rnd.nextFloat() - .5f) * shake * 900f * h; vy += (rnd.nextFloat() - .5f) * shake * 900f * h }
      val drag = exp(-h * .5f); vx *= drag; vy *= drag
      x += vx * h; y += vy * h
      // the four walls: a hard landing bounces a little and squashes him; pressed against one he rolls along it
      val l = left + reach(-1f, 0f); val r = right - reach(1f, 0f); val u = top + reach(0f, -1f); val b = bottom - reach(0f, 1f)
      if (x < l) { x = l; if (vx < 0) vx = land(vx) }
      if (x > r) { x = r; if (vx > 0) vx = land(vx) }
      if (y < u) { y = u; if (vy < 0) vy = land(vy) }
      if (y > b) { y = b; if (vy > 0) vy = land(vy) }
      // rolling along the surface gravity holds him to: a little friction, and still once the slope is too gentle
      val floorish = (y >= b - .01f && gy > .05f) || (y <= u + .01f && gy < -.05f)
      val wallish = (x <= l + .01f && gx < -.05f) || (x >= r - .01f && gx > .05f)
      if (floorish) { vx *= exp(-h * 2.2f); if (abs(vx) < 3f && abs(gx) < .12f * abs(gy)) vx = 0f }
      // upright again and settled on the floor for a moment, he gets up and shuffles back to his spot
      val settled = y >= b - .01f && gy > .8f && abs(gx) < .12f * gy && abs(vx) < 3f && abs(vy) < 3f && abs(angle - goal) < .05f
      rest = if (settled) rest + h else 0f
      if (rest > 2.5f && abs(x - homeX) > .3f) x += sign(homeX - x) * min(abs(homeX - x), 14f * h)
      if (wallish) { vy *= exp(-h * 2.2f); if (abs(vy) < 3f && abs(gy) < .12f * abs(gx)) vy = 0f }
      squash *= exp(-h * 7f); if (squash < .02f) squash = 0f
    }
    x = x.coerceIn(min(left + reach(-1f, 0f), (left + right) / 2), max(right - reach(1f, 0f), (left + right) / 2))
    y = y.coerceIn(min(top + reach(0f, -1f), (top + bottom) / 2), max(bottom - reach(0f, 1f), (top + bottom) / 2))
    speed = hypot(vx, vy) / scale
  }

  private fun land(v: Float): Float { val s = abs(v)
    if (s > LOUD) { squash = max(squash, min(1f, s / 260f)); hits += s }
    return if (s > SOFT) -.26f * v else 0f }
}
