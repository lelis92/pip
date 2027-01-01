package com.arbos.pip

import kotlin.math.*

/**
 * The new look in the app (beta, NewLook.kt): his face box becomes the amber room, with round Pip in it (PxWorld.kt).
 * Nothing here decides what he does. The app's own LightFace still works out every face, touch, mood, fall and scene
 * exactly as in the old look; this only draws the result in the sixteen colours:
 *  - his face: LightFace's springs and blink, worn by the round Pip (PxPip.mirror);
 *  - where he is: LightFace's slide, turn and squash, put into the room (he slides to the walls and turns upright);
 *  - the room's loose things lean and wobble with the same gravity and shakes;
 *  - a card's picture shows in the room's window, a sent or asked glyph floats above him, zeds rise when he sleeps,
 *    a thinking light runs along the floor, a tap sends a dotted ring;
 *  - anything drawn in his lights themselves (a scene of his own life or days, a photo he looks at, a list he just
 *    changed, the ball) has no room drawing yet: the room goes dark and shows those lights, in the amber palette.
 * Pure Kotlin, so the tests draw it on a computer.
 */
class PxFace(val scale: Float = 1f) {
  companion object {
    /** The part of the room world shown in the app: the frame and its casing (world rows [TOP], [TOP] + [H]). */
    const val W = 72; const val H = 79; const val TOP = 31
    /** Where the old lights sit when they are shown: the room's inside, 62 lights wide, in this picture's lights. */
    const val LX = 5f; const val LCELL = 62f / COLS; val LY = 42f - TOP + (64f - ROWS * LCELL) / 2
    /** His old lights, darkest to brightest, in the room's amber. */
    val RAMP = intArrayOf(PxPalette.NIGHT, PxPalette.UMBER, PxPalette.RUST, PxPalette.EMBER, PxPalette.AMBER, PxPalette.YELLOW, PxPalette.CREAM)
    /** How far he slides in the old box before he meets its wall (Lights.kt's physics). */
    const val WALL = 7.2f
  }

  /** What LightFace has this frame (LightFace.look fills it). */
  class Frame {
    var face = Pose().arr(); var blink = 1f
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

  private val world = PxCanvas(W, 128)
  val room = PxRoom(world, scale).apply { clear = true; placed = PxRoom.Placed() }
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

  /** Where the round Pip's face is in the world (his centre before the lift), for the extras drawn around him. */
  var pipX = 36f; private set; var pipY = 80f; private set
  /** The middle of his face in this picture's lights, where the old box had the middle of the box. */
  var faceX = 36f; private set; var faceY = 50f; private set
  /** A finger at (x, y) in this picture's lights, as the old box would have measured it (-1..1 across its 36 by 27
   *  lights, centred on his face), so a poke on an eye is a poke on an eye (Heart.kt's zones, Touch.follow). */
  fun aim(x: Float, y: Float) = ((x - faceX) / (COLS / 2f * scale)) to ((y - faceY) / (ROWS / 2f * scale))

  fun step(f: Frame, t: Float, oldLights: FloatArray) {
    val dt = if (last < 0) 1 / 60f else (t - last).coerceIn(0f, .05f); last = t
    // where the old box has him, in the room: its walls are the room's walls
    val travel = (room.right - room.left) / 2f - PipStyle().rx * scale - 1f
    val restY = room.floor - (PxPip.HH + .5f) * scale
    pipX = 36f + (f.slide / WALL).coerceIn(-1f, 1f) * travel
    pipY = restY + min(0f, f.rise) * scale
    // turned on his side his head and nubs reach further across: keep all of him inside the walls
    val a = f.turn + f.face[16]; val st = PipStyle(); val up = (PxPip.LIFT - st.oy) * scale
    val half = (abs(cos(a)) * st.rx + abs(sin(a)) * (st.ry + 2f)) * scale
    // (his own dodges and hops, face[17] and [18], move all of him too)
    val own = (f.face[17] * cos(a) - f.face[18] * sin(a)) * scale
    val hx = (pipX + own + sin(a) * up).coerceIn(room.left + 1f + half, room.right - 1f - half); pipX = hx - own - sin(a) * up
    val ownY = (f.face[17] * sin(a) + f.face[18] * cos(a)) * scale
    val below = pipY + ownY - cos(a) * up + (abs(sin(a)) * st.rx + abs(cos(a)) * st.ry) * scale - (room.floor + .5f); if (below > 0f) pipY -= below
    faceX = pipX + sin(f.turn) * PxPip.LIFT * scale + own; faceY = pipY - cos(f.turn) * PxPip.LIFT * scale + ownY - TOP
    room.placed!!.let { it.x = pipX; it.y = pipY; it.angle = f.turn; it.squash = f.squash }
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
    for (j in 0 until H) for (i in 0 until W) out[j * W + i] = if (i < x0 || i >= x1 || j + TOP >= y1) -1 else world.px[(j + TOP) * W + i]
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
    val headTop = pipY - PxPip.LIFT * scale - (PipStyle().ry - PipStyle().oy) * scale
    // a card's picture, in his window: it arrives and leaves the way it does in his lights (Lights.kt's hop)
    val pic = f.pic
    if (f.art > .02f && pic != null) { val cx = 37f; val cy = 58f; val pc = cos(f.hop[3]); val ps = sin(f.hop[3]); val sc = max(.05f, f.hop[2])
      for (j in room.top until room.floor) for (i in room.left until room.right) { if (Bayer.at(i, j) >= f.art) continue
        val qx = i + .5f - cx - f.hop[0]; val qy = j + .5f - cy - f.hop[1]
        val ax = floor((qx * pc + qy * ps) / sc + 12f).toInt(); val ay = floor((-qx * ps + qy * pc) / sc + 12f).toInt()
        if (ax !in -1..24 || ay !in -1..24) continue
        world[i, j] = if (ax == -1 || ax == 24 || ay == -1 || ay == 24) th.frameHot else if (pic(ax, ay)) PxPalette.CREAM else PxPalette.NIGHT } }
    // a glyph (mail going, a question, a key, a tick): it floats above him, white with a dark edge
    val rows = f.glyphRows
    if (f.glyph > .02f && rows != null) { val gw = rows[0].length; val gh = rows.size
      val x0 = (pipX - gw / 2f + f.fly).roundToInt(); val y0 = (headTop - gh - 3f - if (f.mail) f.fly * .28f else 0f).roundToInt()
      fun on(a: Int, b: Int) = b in rows.indices && a in 0 until gw && rows[b][a] == '1'
      for (b in -1..gh) for (a in -1..gw) { val i = x0 + a; val j = y0 + b; if (Bayer.at(i, j) >= f.glyph) continue
        if (on(a, b)) put(i, j, PxPalette.CREAM) else if (on(a - 1, b) || on(a + 1, b) || on(a, b - 1) || on(a, b + 1)) put(i, j, PxPalette.NIGHT) } }
    // asleep: two small zeds drift up from the top of his head
    if (f.sleeping) for (k in 0..1) { val p = (t * .32f + k * .5f).mod(1f); val zx = (pipX + 9f * scale + p * 6f + sin(p * 6f)).roundToInt(); val zy = (headTop + 2f - p * 12f).roundToInt(); val s = 3 + k
      val show = sin(p * PI.toFloat()); for (b in 0..s) for (a in 0..s) if ((b == 0 || b == s || a == s - b) && Bayer.at(zx + a, zy + b) < show) put(zx + a, zy + b, PxPalette.CREAM) }
    // thinking: a light runs along the floor; a held yes fills it from the left
    val row = room.bottom - 3
    if (f.thinking && !f.hush) for (i in room.left until room.right) { val q = (i - room.left - t * 15f).mod((room.right - room.left).toFloat()); if (sat(1 - q / 10f) > Bayer.at(i, row)) { world[i, row] = PxPalette.CREAM } }
    if (f.charge > .01f) for (i in room.left until room.right) if (i - room.left < f.charge * (room.right - room.left)) { world[i, row] = PxPalette.LEMON; world[i, row + 1] = PxPalette.LEMON }
    // a tap: a dotted ring spreads from the finger and fades
    if (f.tapAge in 0f..1.6f) { val r = f.tapAge * 30f; val fade = 1 - f.tapAge / 1.6f; val cx = f.tapX; val cy = f.tapY + TOP
      for (j in room.top until room.bottom) for (i in room.left until room.right) { val d = hypot(i + .5f - cx, j + .5f - cy)
        if (abs(d - r) < .75f && Bayer.at(i, j) < fade * .8f) world[i, j] = PxPalette.CREAM } }
  }
}
