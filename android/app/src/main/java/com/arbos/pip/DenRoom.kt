package com.arbos.pip

import kotlin.math.*
import kotlin.random.Random

/**
 * The den (Den.kt): the room inside the handheld, as the reference lays it out, and its life. A box behind a rounded
 * screen, so a thing can slip behind the bezel at a corner, as on the reference. In it: the hanging lamp on its cord
 * (a pendulum under the phone's gravity, its cone of light swinging with it), the window with its rod, curtain and
 * sill, the big plant in its pot, the low shelf with its books and the pebble tower on top, the wooden floor, and Pip.
 * The pot, the shelf, the books, the pebbles and whatever he brings in are rigid bodies (DenPhysics.kt) under real
 * gravity in every direction; shaking the phone pushes them the other way, as it would. The plant's leaves wobble, the
 * lamp swings, the window and curtain sway. The light comes from the phone's clock (DenSky.kt): daylight, the low warm
 * light of dawn and dusk, and at night the lamp, whose cone lights what it falls on and throws shadows behind things.
 */
/** One leaf of the plant: its direction from straight up, its height on the stem, its size. */
data class Leaf(val angle: Float, val at: Float, val size: Int)

class DenRoom(val grow: Int = 0, seed: Int = 3, val layout: DenLife.State = DenLife.State(), season0: Int = 0) {
  companion object {
    const val LAYER_ROOM = 0; const val LAYER_THING = 1; const val LAYER_PIP = 2; const val LAYER_CLOTH = 3
    /** One g, in lights a second squared (Terpsichore's sheet, section 22): a pebble falls from the ceiling in about 0.55 s. */
    const val G = 800f
    /** The pebble tower's stones, bottom first: half width, half height (measured on the reference, x 93..109). */
    /** The plant's leaves, bottom first: how far up the stem (0..1), which side, and which leaf (0 out, 1 up, 2 small).
     *  The first nine are the reference's plant; more come as it grows. */
    /** The big plant (the reference's): a stem, and broad leaves close up along it on both sides, overlapping, the low
     *  ones hanging over the pot's rim, the top ones small and more upright. Each: its direction from straight up
     *  (radians; negative to the left), how high on the stem, its size (0 big, 1 middle, 2 small). More come as it grows. */
    val PLANT = listOf(Leaf(-1.95f, 3f, 0), Leaf(1.9f, 5f, 0), Leaf(-1.15f, 10f, 0), Leaf(1.05f, 13f, 0), Leaf(-.85f, 18f, 0),
      Leaf(.95f, 21f, 0), Leaf(-1.4f, 24f, 1), Leaf(1.3f, 28f, 1), Leaf(-.6f, 29f, 1), Leaf(.65f, 33f, 1), Leaf(-.95f, 36f, 2),
      Leaf(.4f, 39f, 2), Leaf(-.3f, 43f, 2), Leaf(.1f, 46f, 2))
    val STONES = listOf(8.5f to 3.8f, 7.8f to 3.3f, 7.2f to 3.1f, 6.6f to 2.9f, 6f to 2.8f, 5.2f to 2.6f, 4.4f to 2.5f, 3.4f to 2.6f)
    /** The books inside the shelf: width, height, colour letter. */
    val BOOKS = listOf(Triple(3, 13, 'a'), Triple(3, 12, 'd'), Triple(4, 14, 'y'), Triple(3, 11, 'a'), Triple(3, 13, 'd'))
  }
  val frame = DenFrame(grow)
  val W = DenFrame.W; val H = frame.h
  val pic = DenPicture(W, H)
  /** The finished picture: palette indices, -1 outside the device. */
  val out = IntArray(W * H) { -1 }
  val world = DenWorld()
  val left = 11f; val right = 113f; val ceil = 9f; val floorY = 137f + grow
  val midX = (left + right) / 2; val midY = (ceil + floorY) / 2
  private val rnd = Random(seed)
  /** Seconds since the room began. */
  var t = 0f; private set
  /** The beat, for dancing (Party.kt), in beats; negative when there is no music. */
  var beat = -1f

  // ---- the things in it
  class Thing(val kind: String, val body: DenBody, val draw: (DenRoom, Thing) -> Unit) {
    /** Its name in the saved room ("pot", "stone3", "floor"...), and which of Aphrodite's things it is. */
    var name = ""; var item: String? = null
    /** Where it belongs (world lights and turn), for putting it back. */
    var homeX = 0f; var homeY = 0f; var homeA = 0f
    fun home() { homeX = body.x; homeY = body.y; homeA = body.a }
    val away get() = hypot(body.x - homeX, body.y - homeY) > 2.5f || abs(body.a - homeA) > .25f
  }
  val things = ArrayList<Thing>()
  val pip = DenPip(this)
  lateinit var pot: Thing; private set
  lateinit var shelf: Thing; private set
  val stones = ArrayList<Thing>(); val books = ArrayList<Thing>()

  // ---- the fixed things that swing
  /** The lamp on its cord: its angle from straight down the room (positive toward the right), and its swing. */
  var lampA = 0f; private var lampV = 0f
  val lampPivotX = 39f; val lampPivotY = ceil; val cord = 15f
  /** The lamp's light: 0 off, 1 on; [lampDim] lowers it to a night light while he sleeps. */
  var lampOn = 1f; var lampDim = 0f
  var windowA = 0f; private var windowV = 0f
  /** The curtain: 0 gathered at the side (open, as on the reference), 1 drawn across; its sway. */
  var curtain = 0f; var curtainGoal = 0f; var curtainA = 0f; private var curtainV = 0f
  private val leafA = FloatArray(14); private val leafV = FloatArray(14)
  /** The plant: 0..1 grown (the reference is .6), and how much it droops (0..1). */
  /** The plant's size (0..1) and how droopy it is (0..1); never anything but a finite number in range. */
  var growth = .6f; set(v) { field = if (v.isFinite()) v.coerceIn(0f, 1f) else .6f }
  var wilt = 0f; set(v) { field = if (v.isFinite()) v.coerceIn(0f, 1f) else 0f }
  /** The window's sky and the room's light (set from the clock by the app). */
  var sky: DenSky.Now = DenSky.Now(DenSky.Phase.NIGHT, DenSky.Phase.DAWN, 0f, -1f, 21f, .3f, 7f, 17f)
  /** The season (0 winter, 1 spring, 2 summer, 3 autumn): its own thing stands on the sill. */
  var season = season0; private set
  /** Drawn in the window's glass instead of the sky: his old lights (a scene of his days, 36 by 27), or a card's
   *  picture (24 by 24), with how far each has come in (0..1). */
  var windowLights: FloatArray? = null; var windowLightsOn = 0f
  var windowPic: ((Int, Int) -> Boolean)? = null; var windowPicOn = 0f
  /** A glyph floating above him (mail going, a question), and how much of it shows. */
  var glyph: List<String>? = null; var glyphOn = 0f; var glyphFly = 0f
  var thinking = false; var charge = 0f
  /** Movement: Less. */
  var calm = false

  /** Impacts worth hearing since last read: speed in lights a second and how heavy (0..1). */
  val sounds = ArrayList<Pair<Float, Float>>()
  /** Goes up whenever the picture changes. */
  var version = 0; private set
  private val prev = IntArray(W * H); private var prevFine = 0
  /** Pip's face in half-lights (2W by 2H, palette indices, -1 none) over [out] (0.32). */
  val fine get() = pic.fine

  // the window, in device lights
  val winX0 = 56; val winX1 = 101; val winY0 = 18; val winY1 = 77
  val glassX0 = 61; val glassX1 = 97; val glassY0 = 23; val glassY1 = 72

  /** Where things go: the floor slot between the furniture and Pip, the sill's middle, the season's place on it. */
  /** Body kinds: the sill, and the small things that can stand on it. */
  val SILL = 2; val SMALL = 4; val LOOSE = 8
  val FLOOR_X = 53f; val SILL_X = 76f; val SEASON_X = 58f; val PIP_X = 74f
  /** The picture on the left wall: 0 not there, 1 hung; its swing on its nail. */
  var picture = 0f; var pictureA = 0f; private var pictureV = 0f

  init {
    // the room's walls, floor and ceiling: fixed boxes just outside the box the room is
    fun wall(cx: Float, cy: Float, hw: Float, hh: Float) = world.add(DenBody(listOf(DenPoly.box(hw, hh)), 0f, .8f, .05f, "wall").apply { place(cx, cy) })
    wall(midX, floorY + 10f, 80f, 10f); wall(midX, ceil - 10f, 80f, 10f); wall(left - 10f, midY, 10f, 120f); wall(right + 10f, midY, 10f, 120f)
    build(layout)
  }

  /** The room as the reference lays it out (or with the pot and shelf changed over, if he has moved them), with the
   *  things he has brought in, the picture if he hung it, and the season's thing on the sill. */
  private fun build(l: DenLife.State) {
    val potX = if (l.swapped) 88f else 20f; val shelfX = if (l.swapped) 14f else 86f
    // the window sill: things stand on it and fall off when the phone turns; it stops short of the tower, which stands
    // in front of the window's right side, as on the reference
    val sx0 = winX0 - 4f; val sx1 = if (l.swapped) winX1 + 4f else shelfX - 1f
    world.add(DenBody(listOf(DenPoly.box((sx1 - sx0) / 2f, 1.5f)), 0f, .8f, .05f, "sill").apply { place((sx0 + sx1) / 2f, winY1 + 2.5f); kind = SILL; meets = SMALL })
    // the plant in its pot (the reference's x 22..45)
    val potBody = DenBody(listOf(DenPoly(listOf(0f to 0f, 23f to 0f, 19f to 17f, 4f to 17f))), 2.6f, .95f, .05f, "pot").apply { drag = .2f; spinDrag = 1.5f }
    potBody.place(potX + potBody.ox, floorY - 17f + potBody.oy)
    pot = add(Thing("pot", potBody) { r, th -> r.drawPlant(th) })
    // the low shelf: a top, a bottom, two sides (the reference's x 88..112)
    val sh = DenBody(listOf(DenPoly.box(12.5f, 2f, 12.5f, 2f), DenPoly.box(12.5f, 1.5f, 12.5f, 20.5f), DenPoly.box(1.5f, 11f, 1.5f, 11f), DenPoly.box(1f, 11f, 24f, 11f)), 1.1f, .85f, .05f, "shelf").apply { drag = .2f; spinDrag = 1.2f }
    sh.place(shelfX + sh.ox, floorY - 22f + sh.oy)
    shelf = add(Thing("shelf", sh) { r, th -> r.drawShelf(th) })
    // its books, standing inside
    var bx = shelfX + 3.5f
    for ((k, b) in BOOKS.withIndex()) { val (w, h, ch) = b
      val body = DenBody(listOf(DenPoly.box(w / 2f, h / 2f)), .9f, .7f, .08f, "book$k").apply { drag = .1f; kind = LOOSE }
      body.place(bx + w / 2f, floorY - 3f - h / 2f); bx += w + .4f
      books += add(Thing("book", body) { r, th -> r.drawBook(th, w, h, ch, k) }) }
    // the pebble tower on the shelf
    var y = floorY - 22f
    for ((k, s) in STONES.withIndex()) { val (rx, ry) = s; y -= ry
      val body = DenBody(listOf(stoneShape(rx, ry)), 1.2f, .55f, .12f, "stone$k").apply { drag = .08f; spinDrag = .6f; kind = LOOSE }
      body.place(shelfX + 15f, y); y -= ry
      stones += add(Thing("stone", body) { r, th -> r.drawStone(th, rx, ry, k) }) }
    // what he has brought in, and the season's thing
    l.floor?.let { item(it, FLOOR_X, floorY, "floor") }
    l.sill?.let { item(it, SILL_X, winY1 + 1f, "sill") }
    item(DenItems.season(season).id, SEASON_X, winY1 + 1f, "season")
    picture = if (l.picture) 1f else 0f
    // Pip walks through the small loose things: stones, books and small things never stop his feet or wedge on him
    pip.body.meets = LOOSE.inv()
    world.add(pip.body); pip.place(PIP_X)
    // everything placed exactly where it rests, and asleep: a room at rest costs nothing
    for (th in things) { th.home(); th.body.asleep = true }
    // a short absence: everything as it was left
    for (p in l.placed) if (p.x in left..right && p.y in ceil..floorY && p.a.isFinite()) things.firstOrNull { it.name == p.name }?.let { it.body.place(p.x, p.y, p.a); it.body.asleep = false }
  }

  /** One of Aphrodite's things (DenItems.kt) as a body standing with its foot on [baseY], centred on [x]: its shape is
   *  the hull of its drawn lights, its weight by its kind. */
  fun item(id: String, x: Float, baseY: Float, name: String): Thing? {
    val it = DenItems.of(id) ?: return null; val sp = it.sprite
    val pts = ArrayList<Pair<Float, Float>>()
    for (j in 0 until sp.h) for (i in 0 until sp.w) if (sp[i, j] >= 0) { pts += i.toFloat() to j.toFloat(); pts += (i + 1f) to j.toFloat(); pts += i.toFloat() to (j + 1f); pts += (i + 1f) to (j + 1f) }
    val hull = hull(pts)
    val body = DenBody(listOf(DenPoly(hull)), if (it.kind == "furniture") 1.4f else .9f, .7f, .12f, id).apply { drag = .1f; spinDrag = .6f
      if (it.kind != "furniture") kind = LOOSE or SMALL }
    body.place(x - sp.w / 2f + body.ox, baseY - sp.h + body.oy)
    val th = Thing("item", body) { r, t -> sp.drawTurned(r.pic, t.body.ox, t.body.oy, t.body.x, t.body.y, t.body.a, mask = LAYER_THING) }
    th.name = name; th.item = id
    add(th); th.home(); return th }
  /** Takes a thing out of the room. */
  fun drop(th: Thing) { things -= th; world.remove(th.body) }
  /** A convex hull (monotone chain), its near-straight corners taken out. */
  private fun hull(p0: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
    val p = p0.distinct().sortedWith(compareBy({ it.first }, { it.second }))
    fun cross(o: Pair<Float, Float>, a: Pair<Float, Float>, b: Pair<Float, Float>) = (a.first - o.first) * (b.second - o.second) - (a.second - o.second) * (b.first - o.first)
    val lo = ArrayList<Pair<Float, Float>>(); for (q in p) { while (lo.size >= 2 && cross(lo[lo.size - 2], lo[lo.size - 1], q) <= 0) lo.removeAt(lo.size - 1); lo += q }
    val hi = ArrayList<Pair<Float, Float>>(); for (q in p.reversed()) { while (hi.size >= 2 && cross(hi[hi.size - 2], hi[hi.size - 1], q) <= 0) hi.removeAt(hi.size - 1); hi += q }
    val h = (lo.dropLast(1) + hi.dropLast(1)).toMutableList()
    var k = 0; while (h.size > 10 && k < h.size) { val a = h[(k - 1 + h.size) % h.size]; val b = h[k]; val c = h[(k + 1) % h.size]
      if (abs(cross(a, b, c)) < 1.5f) h.removeAt(k) else k++ }
    return h }

  /** Where everything loose is now, for keeping when the app closes. */
  fun snapshot(): List<DenLife.Placed> = things.filter { it.name.isNotEmpty() && !it.body.held }.map { DenLife.Placed(it.name, it.body.x, it.body.y, it.body.a) }
  /** Where he can stand nearest [x] without his body in the furniture (the pot, the shelf, a stool or crate): he
   *  reaches across to a cord or a curtain rather than shove the pot over to get under it. */
  fun clear(x: Float): Float { var at = x
    for (th in things) if (th.kind == "pot" || th.kind == "shelf" || th.item != null && DenItems.of(th.item!!)?.kind == "furniture") { val b = th.body
      if (at + DenPip.HULL_RX + 1f > b.minX && at - DenPip.HULL_RX - 1f < b.maxX) at = if (b.x < midX) b.maxX + DenPip.HULL_RX + 2f else b.minX - DenPip.HULL_RX - 2f }
    return at.coerceIn(left + DenPip.HULL_RX + 1f, right - DenPip.HULL_RX - 1f) }
  /** The side of a thing that faces the room's middle, where he stands to deal with it. */
  fun beside(th: Thing, gap: Float = 15f): Float { val g = max(gap, DenPip.HULL_RX + 3f) // never so close his body shoves it
    return (if (th.body.x < midX) th.body.maxX + g else th.body.minX - g).coerceIn(left + DenPip.HULL_RX + 1f, right - DenPip.HULL_RX - 1f) }
  /** A balanced stone: a flattened octagon, flat on top and underneath, so a careful tower stands. */
  private fun stoneShape(rx: Float, ry: Float) = DenPoly(listOf(-rx to -ry * .4f, -rx * .62f to -ry, rx * .62f to -ry, rx to -ry * .4f, rx to ry * .4f, rx * .62f to ry, -rx * .62f to ry, -rx to ry * .4f))
  fun add(th: Thing): Thing { things += th; world.add(th.body); th.body.tag = th
    if (th.name.isEmpty()) th.name = when (th.kind) { "stone" -> "stone${stones.size}"; "book" -> "book${books.size}"; else -> th.kind }
    return th }

  // ---- one frame

  /** [dt] seconds; gravity (gx, gy) on the screen in g; the phone's push (ax, ay) in g while shaken. */
  fun step(dt0: Float, gx: Float, gy: Float, ax: Float = 0f, ay: Float = 0f) {
    val dt = dt0.coerceIn(0f, .05f); t += dt
    var ux = gx; var uy = gy
    if (calm || !gx.isFinite() || !gy.isFinite()) { ux = 0f; uy = 1f }
    // flat on a table the last clear way holds (nothing floats)
    val g = hypot(ux, uy)
    if (g > .35f) { lastGx = ux / g; lastGy = uy / g }
    else { val k = min(1f, dt / 1.5f * 3f); lastGx += (0f - lastGx) * k; lastGy += (1f - lastGy) * k; val n = hypot(lastGx, lastGy).coerceAtLeast(1e-3f); lastGx /= n; lastGy /= n }
    val sx = if (calm || !ax.isFinite()) 0f else ax.coerceIn(-3f, 3f); val sy = if (calm || !ay.isFinite()) 0f else ay.coerceIn(-3f, 3f)
    world.gx = (lastGx - sx) * G; world.gy = (lastGy - sy) * G
    if (hypot(sx, sy) > .35f) { world.wakeAll(); shaken = max(shaken, hypot(sx, sy)) } else shaken *= exp(-dt * 3f)
    // carried things ride on his head
    pip.carry?.let { c -> val (cx, cy) = pip.carryAt(c); c.place(cx, cy, pip.carryTurn) }
    // the plant, patted: a leaf dips on each pat
    if (pip.pats != patted) { if (pip.pats > patted) for (k in 2..6) leafV[k] += .4f; patted = pip.pats }
    // a tap on the box: a small ring where it landed (the old box's ripple)
    if (t - tapAt > .6f) tapAt = -9f
    tossing?.let { toss(it, dt) }
    sliding?.let { slide(it, dt) }
    // a tidy that lost its thread (a walk that could not arrive, a thing that moved): it picks up again
    stalled = if (tidying && !pip.busy && tossing == null && sliding == null) stalled + dt else 0f
    if (tidying) tidyT += dt
    if (stalled > 2f) { stalled = 0f; pip.carry?.let { pip.drop() }; next() }
    world.advance(dt)
    for (h in world.hits) if (h.speed > 30f) { val heavy = ((h.a.m + h.b.m).coerceAtMost(3000f) / 3000f); sounds += h.speed to heavy }
    pip.step(dt, t, lastGx, lastGy, calm)
    for (s in pip.landings) sounds += s to .6f; pip.landings.clear()
    swing(dt, sx, sy)
    curtain += (curtainGoal - curtain) * min(1f, dt * (if (calm) 20f else 2.2f))
    life(dt)
  }
  private var lastGx = 0f; private var lastGy = 1f; private var patted = 0

  // ---- a finger (the app's touch reactions, DenView.kt)
  private var tapAt = -9f; private var tapX = 0f; private var tapY = 0f
  /** The app's touch of the moment for him: a Touch.kt reaction, "purr", "dizzy", "glad" or null, [age] seconds since
   *  it began, where it landed on his face (Heart.kt's -1..1), and a count that rises with every touch. */
  fun touch(kind: String?, age: Float, faceX: Float, faceY: Float, n: Int) = pip.touched(kind, age, faceX, faceY < -.55f, n)
  /** A finger resting or dragging on the box at (x, y) in room lights, or null. */
  fun finger(x: Float?, y: Float?) { pip.fingerX = x ?: Float.NaN; pip.fingerY = y ?: Float.NaN }
  /** A tap landed at (x, y) in room lights: a small ring shows there. */
  fun ripple(x: Float, y: Float) { tapAt = t; tapX = x; tapY = y }
  /** He pats the plant, three times, with the hand nearest it (a leaf dips on each). */
  private fun patPlant() { pip.reachX = pot.body.x + (if (pot.body.x > pip.body.x) -4f else 4f); pip.reachY = pot.body.minY - 14f; pip.pat() }
  /** Hello: he waves, when he is free to. */
  fun greet() { if (!caught && !tidying && !pip.busy && !sleeping && pip.carry == null) { pip.face(0); pip.wave() } }
  /** How hard the phone has lately been shaken (g). */
  var shaken = 0f; private set
  val upright get() = lastGy > .94f

  private fun swing(dt: Float, sx: Float, sy: Float) {
    val gx = world.gx / G; val gy = world.gy / G
    // the lamp: a pendulum from the ceiling; it cannot swing up through the ceiling
    val want = atan2(gx, max(gy, -1f))
    // damped faster than a real lamp (Terpsichore's .46): its cone sweeps the whole room, so the swing settles in about 3 s
    lampV += (-39.5f * sin(lampA - want) * min(1.5f, hypot(gx, gy)) - lampV * 1.4f) * dt; lampA += lampV * dt
    if (abs(lampA) > 1.45f) { lampA = 1.45f * sign(lampA); lampV *= -.3f }
    // the picture on its nail: a short pendulum, damped
    pictureV += (-30f * sin(pictureA - want.coerceIn(-1.2f, 1.2f)) * min(1.5f, hypot(gx, gy)) - pictureV * 1.2f) * dt - sx * dt * 6f; pictureA += pictureV * dt
    // the window on its nail, the curtain from its rod: a little lean toward gravity, a springy sway
    val lean = atan2(gx, max(.2f, gy)).coerceIn(-1f, 1f)
    windowV += ((lean * .035f - windowA) * 30f - windowV * 5f) * dt + (sx * 2.5f) * dt * 10f; windowA += windowV * dt; windowA = windowA.coerceIn(-.07f, .07f)
    curtainV += ((lean * .35f - curtainA) * 9f - curtainV * 2.2f) * dt - sx * dt * 14f; curtainA += curtainV * dt; curtainA = curtainA.coerceIn(-.8f, .8f)
    // the leaves: each on its own spring, pushed by a shake, by the pot tipping and by Pip passing
    val pa = pot.body.w; val near = abs(pip.body.x - pot.body.x) < 22f && abs(pip.body.vx) > 5f
    for (k in leafA.indices) { val kick = -sx * (8f + k) + -pa * .4f + (if (near) (pip.body.vx * .02f * sin(k + t * 3f)) else 0f)
      leafV[k] += ((-leafA[k]) * (55f + k * 6f) - leafV[k] * 3.5f) * dt + kick * dt * 6f + (lean * .25f - leafA[k]) * dt * 2f; leafA[k] += leafV[k] * dt; leafA[k] = leafA[k].coerceIn(-.7f, .7f) }
  }

  // ---- what he does by himself

  /** Something he is doing now, for TalkBack and the line under him. */
  var doing: String? = null; private set
  private var toppledFor = 0f; private var idleFor = 0f; private var wanderAt = 6f
  var tidying = false; private set
  /** The face he makes meanwhile (the app blends it over LightFace's). */
  val mood get() = pip.moodFace
  /** Whether Brain is calm enough for him to go about his own business (set by the app: no question, no speech...). */
  var free = true
  /** He is asleep (Brain's doze). */
  var sleeping = false
  private var wasSleeping = false

  /** How many of the tower's stones are off it. */
  val fallen get() = stones.count { it.away }
  private fun settled() = things.all { it.body.asleep || it.body.held || hypot(it.body.vx, it.body.vy) < 2f }

  private fun life(dt: Float) {
    if (calm) { pip.moodFace = null; pip.denFace = null; lampOn = if (sky.phase == DenSky.Phase.DAY) 0f else 1f; curtainGoal = if (sleeping && sky.phase == DenSky.Phase.NIGHT) 1f else if (sky.phase == DenSky.Phase.DAY || sky.phase == DenSky.Phase.DAWN) 0f else curtainGoal; return }
    // asleep: sit down where he is; the lamp goes down to a night light
    if (sleeping != wasSleeping) { wasSleeping = sleeping; if (sleeping) { pip.clear(); pip.face(0); pip.set(DenPip.Act.SLEEP) } else if (pip.act == DenPip.Act.SLEEP) pip.set(DenPip.Act.IDLE) }
    lampDim += ((if (sleeping) 1f else 0f) - lampDim) * min(1f, dt * .8f)
    if (sleeping || !upright) { doing = if (sleeping) "Asleep" else null; return }
    // music on (Dance to music): he dances, whatever he was doing, unless he is carrying something or putting the room back
    // (a party is exactly when he is not "free", so that is not asked)
    if (beat >= 0f && !tidying && !caught && tossing == null && sliding == null && pip.carry == null && upright) {
      if (pip.act != DenPip.Act.DANCE && pip.act != DenPip.Act.AIR && pip.act != DenPip.Act.LAND) { pip.clear(); pip.face(0); pip.set(DenPip.Act.DANCE) }
      if (pip.act == DenPip.Act.DANCE) { doing = "Dancing"; return } }
    if (pip.act == DenPip.Act.DANCE && beat < 0f) pip.set(DenPip.Act.IDLE)
    if (!free) { if (!pip.busy) pip.face(0); return }
    // the tower came down (cross, then he tidies it stone by stone), or anything is out of its place: he puts it back
    toppledFor = if ((fallen >= 1 || mess() != null) && settled() && !tidying) toppledFor + dt else 0f
    if (toppledFor > .8f && !pip.busy) { toppledFor = 0f; if (fallen >= 1) restack() else tidy(); return }
    // evening: a yawn, then the lamp; morning: the curtain, then the lamp off
    val dark = sky.phase == DenSky.Phase.DUSK || sky.phase == DenSky.Phase.NIGHT
    if (!pip.busy && !tidying) {
      when {
        dark && lampOn < .5f -> { doing = "Switching the lamp on"; pip.then { pip.yawn() }; pip.then { pip.goTo(clear(lampPivotX + 2f)) { pip.face(0); pip.jump(175f, reach = true); pip.then { lampOn = 1f; sounds += 40f to .1f } } } }
        !dark && curtain > .5f -> { doing = "Opening the curtain"; pip.then { pip.goTo(clear(winX1 - 6f)) { pip.face(2); pip.jump(170f, reach = true); pip.then { curtainGoal = 0f } } } }
        sky.phase == DenSky.Phase.DAY && lampOn > .5f -> { doing = "Switching the lamp off"; pip.then { pip.goTo(clear(lampPivotX + 2f)) { pip.face(0); pip.jump(175f, reach = true); pip.then { lampOn = 0f; sounds += 40f to .1f } } } }
        wilt > .05f -> { doing = "Watering the plant"; pip.then { pip.goTo(beside(pot, 10f)) { pip.face(if (pot.body.x > pip.body.x) 1 else -1); patPlant(); pip.then { wilt = 0f; pip.reachX = Float.NaN } } } }
      }
    }
    // now and then, a wander: a few steps, a look out of the window, a sit
    if (!pip.busy && pip.act == DenPip.Act.IDLE) { idleFor += dt; if (idleFor > wanderAt) { idleFor = 0f; wanderAt = 7f + rnd.nextFloat() * 12f; wander() } }
    else idleFor = 0f
    if (!pip.busy && !tidying && pip.act == DenPip.Act.IDLE) doing = null
  }

  private fun wander() { when (rnd.nextInt(6)) {
    0, 1 -> { val x = (pot.body.x + 22f + rnd.nextFloat() * (shelf.body.x - pot.body.x - 44f)); pip.goTo(x) { pip.face(0) } }
    2 -> { pip.goTo(clear((winX0 + winX1) / 2f)) { pip.face(2); pip.set(DenPip.Act.LOOK); pip.then { pip.face(0) } } ; doing = "Looking out of the window" }
    3 -> pip.sit()
    4 -> { pip.face(if (rnd.nextBoolean()) -1 else 1); pip.then { pip.face(0) } }
    else -> { pip.jump(110f) } } }

  /** Cross first (a stomp and a huff), then a pause, then everything back: the furniture, the things, and each stone
   *  on the tower from the bottom up. */
  fun restack() {
    tidying = true; doing = "Cross: the tower fell"
    pip.clear(); pip.face(0)
    pip.moodFace = Pose(lid = .3f, slope = -.35f, mw = 2.2f, curve = -1.2f, brow = 1f, bL = -1f, bR = -1f); pip.moodAmount = 1f; pip.denFace = DenFace.X.CROSS
    pip.then { pip.stomp(); shrug() }
    // arms crossed, a look away, a wag of the hand; then he gets on with it
    pip.then { pip.crossed = true; pip.set(DenPip.Act.LOOK); pip.face(1) }
    pip.then { pip.crossed = false; pip.moodFace = null; pip.denFace = null; next() }
  }
  /** Something out of its place, the furniture first (what the rest stands on), then the floor's and the sill's things,
   *  the books and the stones; or null when the room is tidy. */
  private fun mess(): Thing? = things.filter { it.away && !it.body.held }.minByOrNull { th -> when (th.kind) {
    "shelf" -> 0; "pot" -> 1; "item" -> 2; "book" -> 3 + books.indexOf(th) * .01f; else -> 4 + stones.indexOf(th) * .01f }.toFloat() }
  /** His stomp throws off whatever has come down on him: each loose thing lying on or against him tumbles away. */
  fun shrug() { val p = pip.body
    for (th in things) { val b = th.body; if (b.fixed || b.held || th.kind == "pot" || th.kind == "shelf") continue
      if (b.maxX < p.minX - 1.5f || b.minX > p.maxX + 1.5f || b.maxY < p.minY - 1.5f || b.minY > p.maxY + 1.5f) continue
      val side = if (b.x >= p.x) 1f else -1f
      b.wake(); b.vx += side * (45f + rnd.nextFloat() * 20f); b.vy -= 70f + rnd.nextFloat() * 30f; b.w += side * 4f } }
  /** Tidies without fuss (no stone of the tower has fallen). */
  private fun tidy() { tidying = true; pip.clear(); next() }
  private val tries = HashMap<Thing, Int>(); private var stalled = 0f; private var tidyT = 0f
  /** The next thing back in its place: heavy things he pushes home; light ones he carries on his head and tosses up. */
  private fun next() {
    val th = mess()
    if (th == null || !upright) { tidying = false; doing = null; pip.face(0); tries.clear(); tidyT = 0f; return }
    val n = (tries[th] ?: 0) + 1; tries[th] = n
    // a thing he cannot manage after a few goes (wedged somewhere), or a tidy gone on for a minute: the rest is put right
    // while he looks away
    if (tidyT > 60f) { pip.face(2); for (o in things) if (o.away && !o.body.held) { o.body.place(o.homeX, o.homeY, o.homeA); o.body.vx = 0f; o.body.vy = 0f; o.body.w = 0f; o.body.asleep = true }
      pip.set(DenPip.Act.LOOK); pip.then { pip.face(0); next() }; return }
    if (n > 3) { pip.face(2); th.body.place(th.homeX, th.homeY, th.homeA); th.body.asleep = true; pip.then { pip.face(0); next() }; pip.set(DenPip.Act.LOOK); return }
    doing = when (th.kind) { "stone" -> "Tidying the tower"; "shelf", "pot" -> "Putting the furniture back"; else -> "Tidying up" }
    val b = th.body
    if (th.kind == "shelf" || th.kind == "pot" || th.kind == "item" && th.name == "floor") {
      // pushed home: he leans into it and it slides back into its place, upright
      val side = if (b.x > pip.body.x) 1 else -1
      pip.goTo(clear(b.x - side * (b.radius + 11f))) { pip.face(side); pip.set(DenPip.Act.PUSH); slideHome(th) { pip.then { next() } } }
      return }
    // carried: picked up where it lies, taken beside its place, and tossed up into it
    // he stands just clear of it (his own half-width and its), then lifts it onto his head
    val reach = DenPip.HULL_RX + b.radius * .7f + 1f
    pip.goTo(clear(b.x + (if (b.x < pip.body.x) reach else -reach))) {
      pip.face(if (b.x < pip.body.x) -1 else 1); pip.pick(b)
      val stand = clear(th.homeX + (if (th.homeX > midX) -17f else 17f))
      pip.then { pip.goTo(stand) { pip.face(if (th.homeX > stand) 1 else -1); pip.jump(if (th.homeY < floorY - 40f) 200f else 150f); tossTo(th, th.homeX, th.homeY, th.homeA) { pip.then { next() } } } }
    } }
  /** A heavy thing sliding back into its place while he pushes (0.9 s), then at rest. */
  private class Slide(val th: Thing, val x: Float, val y: Float, val a: Float, val done: () -> Unit) { var u = 0f }
  private var sliding: Slide? = null
  private fun slideHome(th: Thing, done: () -> Unit) { th.body.held = true; sliding = Slide(th, th.body.x, th.body.y, th.body.a, done) }
  private fun slide(sl: Slide, dt: Float) { sl.u += dt / .9f; val u = sl.u.coerceIn(0f, 1f); val e = u * u * (3 - 2 * u); val th = sl.th
    th.body.place(sl.x + (th.homeX - sl.x) * e, sl.y + (th.homeY - sl.y) * e - sin(u * PI.toFloat()) * 2f, sl.a + (th.homeA - sl.a) * e)
    if (sl.u >= 1f) { th.body.place(th.homeX, th.homeY, th.homeA); th.body.held = false; th.body.asleep = true; sounds += 40f to .6f; sliding = null; sl.done() } }

  /** A thing on its way from his head to its place (a stone to the tower, a thing to the sill): kinematic, an arc
   *  over 0.35 s, then at rest where it belongs. */
  private class Toss(val s: Thing, val x: Float, val y: Float, val a: Float, val done: () -> Unit) { var u = 0f; var wait = 0f }
  private var tossing: Toss? = null
  private fun tossTo(th: Thing, x: Float, y: Float, a: Float, done: () -> Unit) { tossing = Toss(th, x, y, a, done) }
  private fun toss(tt: Toss, dt: Float) {
    // it leaves his head at the top of his jump; if he cannot jump (something on him, the phone on its side), soon anyway
    if (tt.u == 0f) { tt.wait += dt
      val up = (pip.act == DenPip.Act.AIR || pip.act == DenPip.Act.JUMP) && pip.body.vx * pip.upX + pip.body.vy * pip.upY >= 20f
      if (!up && tt.wait < 1.2f) return
      pip.drop(); tt.s.body.held = true; tt.u = 1e-4f }
    tt.u += dt / .35f
    val x0 = pip.headX; val y0 = pip.headY
    val u = tt.u.coerceIn(0f, 1f); val x = x0 + (tt.x - x0) * u; val y = y0 + (tt.y - y0) * u - sin(u * PI.toFloat()) * 10f
    tt.s.body.place(x, y, tt.a * u)
    // his hand goes with it to its place and lets go there
    pip.reachX = x; pip.reachY = y + tt.s.body.radius * .5f
    if (tt.u >= 1f) { val b = tt.s.body; b.place(tt.x, tt.y, tt.a); b.held = false; b.asleep = true; sounds += 35f to .2f; tossing = null; pip.reachX = Float.NaN; tt.done() }
  }

  /** Opening the app and catching him at it: he is carrying [id] in to [slot] when you look; he freezes, looks at you,
   *  and then carries on and puts it in its place (Terpsichore's sheet, section 20). */
  fun caughtCarrying(id: String, slot: String) {
    val th = item(id, 0f, 0f, slot) ?: return
    val x = if (slot == "floor") FLOOR_X else SILL_X; val baseY = if (slot == "floor") floorY else winY1 + 1f
    // made standing at (0, 0): where its centre sits from its foot's middle
    val hx = th.body.x; val hy = th.body.y
    val from = if (slot == "floor") PIP_X - 1f else PIP_X - 6f
    pip.place(from); pip.pick(th.body); pip.face(if (slot == "floor") -1 else 1)
    caught = true; doing = "Caught moving things"
    pip.goTo(from + (if (slot == "floor") -3f else 3f))
    pip.then { pip.freeze() }
    pip.then { pip.moodFace = Pose(lid = .15f, mw = 1.6f, curve = .4f); pip.denFace = DenFace.X.SHY; pip.set(DenPip.Act.LOOK) }
    pip.then { pip.moodFace = null; pip.denFace = null
      if (slot == "floor") pip.goTo(x + 14f) { pip.face(-1); pip.drop(); th.body.place(x + hx, baseY + hy); th.body.asleep = true; th.home(); caught = false; doing = null; sounds += 30f to .3f }
      else pip.goTo(x - 10f) { pip.face(1); pip.jump(190f); tossTo(th, x + hx, baseY + hy, 0f) { th.home(); caught = false; doing = null } } }
  }
  /** Knocks the tower: the column above its third stone tips over its edge as one piece, as a finger at the top would. */
  fun knockTower(spin: Float = 3f, from: Int = 2) { val base = stones.getOrNull(from)?.body ?: return
    // over the edge that faces the room, so it comes down onto the floor in front of him
    val inward = if (base.x > midX) -1f else 1f; val w = spin * inward
    val px = if (inward < 0) base.minX else base.maxX; val py = base.minY
    for ((k, s) in stones.withIndex()) if (k >= from) { val b = s.body; b.wake(); val rx = b.x - px; val ry = b.y - py; b.vx = -w * ry; b.vy = w * rx; b.w = w } }
  /** He is finishing a move you caught him at. */
  var caught = false; private set

  // ---- a finger

  enum class Tap { PIP, TALK, THING, NONE }
  /** A tap at (x, y) in device lights: on him, on the pill (Talk), on a thing (he goes to it), or nothing. */
  fun tap(x: Float, y: Float): Tap {
    if (x in DenFrame.PILL_X0 - 2f..DenFrame.PILL_X1 + 2f && y in frame.pillY0 - 3f..frame.pillY1 + 3f) { pillDown = t; return Tap.TALK }
    if (!frame.inRoom(x.toInt(), y.toInt())) return Tap.NONE
    if (pip.hit(x, y)) return Tap.PIP
    if (calm || !upright || sleeping) return Tap.NONE
    val b = world.at(x, y, 2f); val th = b?.tag as? Thing
    fun visit(at: Float, then: () -> Unit) { pip.clear(); pip.goTo(at.coerceIn(left + 14f, right - 14f)) { then() } }
    when {
      th != null && th.kind == "stone" -> { visit(th.body.x + (if (th.body.x > pip.body.x) -12f else 12f)) { pip.face(if (th.body.x > pip.body.x) 1 else -1); if (!th.away) { pip.jump(120f) } else { th.body.wake(); th.body.vx += (th.body.x - pip.body.x).sign * 30f } } }
      th != null && (th.kind == "book" || th.kind == "shelf") -> { val side = if (shelf.body.x > midX) 1 else -1; visit(beside(shelf)) { pip.face(side); pip.set(DenPip.Act.PUSH); shelf.body.wake(); shelf.body.vx += 6f * side } }
      th != null && th.kind == "pot" -> { val side = if (pot.body.x > midX) 1 else -1; visit(beside(pot)) { pip.face(side); patPlant(); pip.then { pip.reachX = Float.NaN } } }
      th != null -> visit(th.body.x + (if (th.body.x > pip.body.x) -14f else 14f)) { pip.face(if (th.body.x > pip.body.x) 1 else -1); th.body.wake(); th.body.vx += (th.body.x - pip.body.x).sign * 25f; th.body.vy -= 40f }
      hypot(x - lampX, y - lampY) < 14f -> visit(clear(lampPivotX + 2f)) { pip.face(0); pip.jump(175f, reach = true); pip.then { lampOn = if (lampOn > .5f) 0f else 1f; lampV += .8f } }
      x > winX1 - 6 && y < winY1 + 20 -> visit(clear(winX1 - 6f)) { pip.face(2); pip.jump(170f, reach = true); pip.then { curtainGoal = if (curtainGoal > .5f) 0f else 1f } }
      x in winX0.toFloat()..winX1.toFloat() && y in winY0.toFloat()..winY1.toFloat() -> visit(clear((winX0 + winX1) / 2f)) { pip.face(2); pip.set(DenPip.Act.LOOK); pip.then { pip.face(0) } }
      else -> return Tap.NONE }
    return Tap.THING }
  private var pillDown = -9f

  // ---- drawing

  val lampX get() = lampPivotX + sin(lampA) * (cord + 11f)
  val lampY get() = lampPivotY + cos(lampA) * (cord + 11f)

  private var drawnKey = 0L
  /** Everything that shows, rounded to what can move a light: if none of it changed, the picture is as it was. */
  private fun showKey(): Long { var h = 1469598103934665603L
    fun mix(v: Int) { h = (h xor v.toLong()) * 1099511628211L }
    fun f(v: Float, k: Float) = mix((v * k).roundToInt())
    for (th in things) { f(th.body.x, 2f); f(th.body.y, 2f); f(th.body.a, 40f) }
    val pk = pip.key(); mix((pk xor (pk ushr 32)).toInt()); mix(if (tapAt >= 0f) ((t - tapAt) * 20).toInt() else -1)
    f(lampA, 80f); f(lampOn, 2f); f(lampDim, 4f); f(curtain, 30f); f(curtainA, 20f); f(windowA, 60f); f(pictureA, 40f); f(picture, 2f)
    for (v in leafA) f(v, 20f); f(growth, 30f); f(wilt, 20f)
    mix(sky.phase.ordinal); mix(sky.next.ordinal); f(sky.mix, 16f); f(sky.sun, 20f); f(sky.moon, 30f)
    if (!calm) { for (k in twinkle.indices) mix(if (sin(t * 1.3f + k * 2.1f) > -.55f) 1 else 0); f(t * .6f, 1f) }
    mix(System.identityHashCode(windowLights)); f(windowLightsOn, 16f); mix(System.identityHashCode(windowPic)); f(windowPicOn, 16f)
    mix(System.identityHashCode(glyph)); f(glyphOn, 16f); f(glyphFly, 2f); mix(if (thinking) (t * 20).toInt() else -1); f(charge, 60f); f(speaking, 8f)
    mix(if (t - pillDown < .18f) 1 else 0); mix(season)
    return h }
  /** Nothing in the room moving and he only idles (breathing, blinking, asleep): the picture then changes at 12 a
   *  second, the way pixel art idles, which costs a fifth of drawing every frame. */
  val resting get() = things.all { it.body.asleep } && pip.act in RESTING && !pip.busy && tossing == null && sliding == null &&
    abs(lampV) < .02f && abs(curtainV) < .02f && abs(pictureV) < .02f && leafV.all { abs(it) < .02f } && abs(curtain - curtainGoal) < .01f
  private val RESTING = setOf(DenPip.Act.IDLE, DenPip.Act.SIT, DenPip.Act.SLEEP, DenPip.Act.LOOK)
  private var drewAt = -9f
  fun draw() {
    if (resting && !pip.fine.moving && t - drewAt < 1 / 12f && version > 0) return
    val key = showKey(); if (key == drawnKey && version > 0) return; drawnKey = key; drewAt = t
    val p = pic; p.clear(-1)
    // the wall and the floor
    val back = (floorY - 6).toInt()
    for (j in 0 until H) { val e = frame.roomInset(j); if (e < 0) continue
      for (i in e until W - e) p.put(i, j, when {
        j < back -> DenMat.A
        j == back -> DenMat.K
        j > floorY + 2 && (j - back) % 4 == 1 && (i * 7 + j * 3) % 23 < 9 -> DenMat.D      // the planks' joins
        (j - back) % 4 == 3 && (i * 5 + j) % 31 < 6 -> DenMat.Y                            // their lit edges
        (j - back) % 4 == 0 && (i + j * 11) % 29 < 4 -> DenMat.D
        else -> DenMat.A }) }
    window(p); rod(p); curtainDraw(p)
    if (picture > .5f) { val sp = DenItems.of("framed_picture")!!.sprite; sp.drawTurned(p, sp.w / 2f, 0f, 24f, 38f, pictureA, mask = LAYER_THING) }
    lamp(p)
    // things, back to front: the furniture, the books and stones, Pip, what he carries
    for (th in things) if (th.kind == "shelf" || th.kind == "pot") th.draw(this, th)
    for (th in things) if (th.kind != "shelf" && th.kind != "pot" && th.body !== pip.carry) th.draw(this, th)
    // his rim: from the lamp when it lights the room (night, dusk), otherwise from the window whenever there is daylight
    val byLamp = lampOn > .5f && (sky.phase == DenSky.Phase.NIGHT || sky.phase == DenSky.Phase.DUSK)
    val lit = byLamp || sky.phase != DenSky.Phase.NIGHT
    val lx = if (byLamp) lampX else (glassX0 + glassX1) / 2f; val ly = if (byLamp) lampY + 6f else glassY0 + 10f
    pip.draw(p, lx, ly, lit)
    pip.carry?.let { c -> (c.tag as? Thing)?.let { it.draw(this, it) } }
    extras(p)
    light(p)
    // the device over the room: casing, bezel, pill and knob
    val fa = frame.art
    for (q in fa.indices) if (fa[q] >= 0) out[q] = fa[q] else if (!frame.inRoom(q % W, q / W)) out[q] = -1
    pill(); knob()
    // the device covers his face where it covers him
    if (pic.hasFine) for (q in fa.indices) if (fa[q] >= 0 || !frame.inRoom(q % W, q / W)) { val f = 2 * (q / W) * 2 * W + 2 * (q % W); pic.fine[f] = -1; pic.fine[f + 1] = -1; pic.fine[f + 2 * W] = -1; pic.fine[f + 2 * W + 1] = -1 }
    val fh = pic.fine.contentHashCode()
    if (!out.contentEquals(prev) || fh != prevFine) { version++; out.copyInto(prev); prevFine = fh }
  }

  /** The window: its frame, the sky of the moment (or his lights, or a card's picture), the sill. */
  private fun window(p: DenPicture) {
    val sway = windowA
    fun sh(j: Int) = ((j - winY0) * sway).roundToInt()
    // the frame: thick wood with a dark line round it and round the glass
    for (j in winY0 until winY1 + 1) for (i in winX0 until winX1) { val s = sh(j)
      val edge = i == winX0 || i == winX1 - 1 || j == winY0 || j == winY1
      p.put(i + s, j, if (edge) DenMat.K else if (i == winX0 + 1 || j == winY1 - 1) DenMat.Y else DenMat.A) }
    // the glass: two panes with a mullion
    skyDraw(p, ::sh)
    for (j in glassY0 until glassY1) { val s = sh(j); for (i in 78..80) p.put(i + s, j, if (i == 78) DenMat.K else DenMat.A) }
    for (j in glassY0 - 1 until glassY1 + 1) { val s = sh(j); p.put(glassX0 - 1 + s, j, DenMat.K); p.put(glassX1 + s, j, DenMat.K) }
    for (i in glassX0 - 1..glassX1) { p.put(i + sh(glassY0 - 1), glassY0 - 1, DenMat.K); p.put(i + sh(glassY1), glassY1, DenMat.K) }
    // the sill: lit on top, a dark line under it
    val sy = winY1 + 1
    for (i in winX0 - 4 until winX1 + 4) { val s = sh(sy); p.put(i + s, sy, DenMat.L); p.put(i + s, sy + 1, DenMat.A); p.put(i + s, sy + 2, DenMat.A); p.put(i + s, sy + 3, DenMat.K); p.put(i + s, sy + 4, DenMat.D) }
    seasonal(p, sy)
  }

  private fun skyDraw(p: DenPicture, sh: (Int) -> Int) {
    val now = sky; val ph = now.phase; val nx = now.next; val m = now.mix
    val wl = windowLights; val wp = windowPic
    for (k in twinkle.indices) twinkle[k] = if (calm) 1f else sin(t * 1.3f + k * 2.1f)
    for (j in glassY0 until glassY1) for (i in glassX0 until glassX1) { val s = sh(j)
      val use = if (m > 0f && DenBayer.at(i, j) < m) nx else ph
      var c = skyAt(use, i, j)
      // his old lights, in the window (a scene of his days plays there), or a card's picture
      if (wl != null && windowLightsOn > DenBayer.at(i, j)) { val a = i - glassX0; val b = j - glassY0 - 12
        c = if (a in 0 until COLS && b in 0 until ROWS) ramp(wl[b * COLS + a], i, j) else DenPal.BLACK }
      if (wp != null && windowPicOn > DenBayer.at(i, j)) { val a = i - (glassX0 + 6); val b = j - (glassY0 + 13)
        c = if (a in 0 until 24 && b in 0 until 24) (if (wp(a, b)) DenPal.CREAM else DenPal.BLACK) else DenPal.BLACK }
      p.put(i + s, j, c) }
  }
  private val RAMP = intArrayOf(DenPal.BLACK, DenPal.DEEP, DenPal.DARK_TEAL, DenPal.TEAL, DenPal.AMBER, DenPal.YELLOW, DenPal.LEMON, DenPal.CREAM)
  private fun ramp(v: Float, i: Int, j: Int): Int { if (v <= .02f) return DenPal.BLACK
    val e = ((v - .24f) / .76f).coerceIn(0f, 1f); val k = (e * (RAMP.size - 1) + (DenBayer.at(i, j) - .5f) * .9f).roundToInt().coerceIn(0, RAMP.size - 1); return RAMP[k] }

  /** The sky at a light of the glass, in one phase. */
  /** Each phase's sky from the top of the pane down: where each band ends (a share of the pane) and its colour. */
  private val BANDS = mapOf(
    DenSky.Phase.NIGHT to (floatArrayOf(.7f, 1.01f) to intArrayOf(DenPal.BLACK, DenPal.DEEP)),
    // 0.31: dawn cool to warm (teal, sky teal, pale teal, peach, yellow at the horizon); dusk deep teal through plum and
    // coral to orange and amber at the horizon
    DenSky.Phase.DAWN to (floatArrayOf(.2f, .42f, .62f, .84f, 1.01f) to intArrayOf(DenPal.TEAL, DenPal.SKY, DenPal.SKY_HI, DenPal.PEACH, DenPal.YELLOW)),
    DenSky.Phase.DAY to (floatArrayOf(.45f, .8f, 1.01f) to intArrayOf(DenPal.SKY, DenPal.SKY_HI, DenPal.CREAM)),
    DenSky.Phase.DUSK to (floatArrayOf(.2f, .42f, .64f, .84f, 1.01f) to intArrayOf(DenPal.DEEP, DenPal.PLUM, DenPal.CORAL, DenPal.ORANGE, DenPal.AMBER)))
  private fun bands(ph: DenSky.Phase, y: Float, b: Float): Int { val (ends, cols) = BANDS.getValue(ph)
    for (k in ends.indices) if (y < ends[k]) { val prev = if (k == 0) 0f else ends[k - 1]; val edge = (y - prev) / (ends[k] - prev)
      return if (k > 0 && edge < .25f && b > edge * 4) cols[k - 1] else cols[k] }
    return cols.last() }
  private fun skyAt(ph: DenSky.Phase, i: Int, j: Int): Int {
    val y = (j - glassY0) / (glassY1 - glassY0).toFloat(); val b = DenBayer.at(i, j)
    return when (ph) {
      DenSky.Phase.NIGHT -> { val st = star(i, j); if (st >= 0) st else moon(i, j) ?: bands(ph, y, b) }
      DenSky.Phase.DAWN -> sunAt(i, j, 68f, .9f, DenPal.CREAM, DenPal.LEMON) ?: (if (j == glassY0 + 3 && (i == 66 || i == 88)) DenPal.CREAM else null) ?: bands(ph, y, b)
      DenSky.Phase.DAY -> sunAt(i, j, 89f, .2f, DenPal.CREAM, DenPal.LEMON) ?: (if (cloud(i, j)) (if (!cloud(i, j + 1)) DenPal.SKY_HI else DenPal.CREAM) else null) ?: bands(ph, y, b)
      DenSky.Phase.DUSK -> sunAt(i, j, 84f, .97f, DenPal.LEMON, DenPal.YELLOW) ?: (if (j == glassY0 + 6 && i == 70) DenPal.YELLOW else null) ?: bands(ph, y, b)
    } }
  private val twinkle = FloatArray(18)
  /** The sun: a core and a rim, radius 4, at (x, a share of the pane down), lifted by its height in the sky. */
  private fun sunAt(i: Int, j: Int, x: Float, at: Float, core: Int, rim: Int): Int? { val cy = glassY0 + at * (glassY1 - glassY0) - sky.sun.coerceIn(0f, 1f) * 4f
    val d = hypot(i + .5f - x, j + .5f - cy); return if (d < 3f) core else if (d < 4.2f) rim else null }
  /** The reference's stars: dots and little crosses, twinkling. */
  private val STARS = listOf(Triple(66, 28, 0), Triple(70, 33, 1), Triple(74, 27, 0), Triple(64, 41, 0), Triple(72, 47, 0), Triple(67, 53, 1), Triple(75, 56, 0), Triple(65, 64, 0), Triple(71, 66, 0),
    Triple(84, 27, 0), Triple(88, 31, 0), Triple(92, 38, 0), Triple(85, 45, 1), Triple(90, 52, 0), Triple(94, 60, 0), Triple(86, 63, 0), Triple(82, 36, 0), Triple(76, 40, 0))
  private fun star(i: Int, j: Int): Int {
    if (i !in 63..95 || j !in 26..67) return -1
    for (k in STARS.indices) { val st = STARS[k]; val x = st.first; val y = st.second; val kind = st.third
      if (abs(i - x) > 1 || abs(j - y) > 1) continue
      val tw = twinkle[k]
      if (kind == 1) { if (i == x && j == y) return DenPal.LEMON; if (abs(i - x) + abs(j - y) == 1 && tw > -.5f) return DenPal.YELLOW }
      else if (i == x && j == y && tw > -.6f) return if (tw > .5f) DenPal.LEMON else if (k % 3 == 0) DenPal.AMBER else DenPal.YELLOW }
    return -1 }
  /** The moon: a cream disc, radius 3, with a yellow rim and a black bite on its right that follows its age. */
  private fun moon(i: Int, j: Int): Int? { val cx = 90.5f; val cy = 30.5f; val d = hypot(i + .5f - cx, j + .5f - cy); if (d > 3.9f) return null
    val age = sky.moon; val full = abs(age - .5f) < .07f
    val off = (if (age < .5f) 1f else -1f) * (1 - abs(age - .5f) * 2) * 6f + (if (age < .5f) 1.5f else -1.5f)
    if (!full && hypot(i + .5f - cx - off, j + .5f - cy) < 3.4f) return DenPal.BLACK
    return if (d > 2.9f) DenPal.YELLOW else DenPal.CREAM }
  private fun sun(i: Int, j: Int, at: Float): Boolean { val cy = glassY0 + at * (glassY1 - glassY0) - sky.sun.coerceIn(-.2f, 1f) * 6f; val cx = 86f; return hypot(i + .5f - cx, j + .5f - cy) < 4.2f }
  private fun cloud(i: Int, j: Int): Boolean { val drift = if (calm) 0f else t * .6f
    for (k in 0..2) { val cx = glassX0 + ((k * 17 + 5 + drift * (1 + k * .3f)) % 50f) - 6f; val cy = glassY0 + 12f + k * 9f
      if (abs(j + .5f - cy) < 2.2f && abs(i + .5f - cx) < 5f + (if (abs(j + .5f - cy) < 1f) 2f else 0f)) return true }
    return false }
  private fun cloudShade(i: Int, j: Int) = (j + 1).let { jj -> !cloud(i, jj - 2) } && false || cloud(i, j) && !cloud(i, j + 1)

  private fun rod(p: DenPicture) { val y = winY0 - 4; val x0 = winX0 - 5; val x1 = winX1 + 9
    for (i in x0 until x1) { p.put(i, y, DenMat.K); p.put(i, y + 1, DenMat.D); p.put(i, y + 2, DenMat.K) }
    for ((cx, r) in listOf(x0 - 1 to 2, x1 to 2)) for (j in -r..r) for (i in -r..r) if (abs(hypot(i.toFloat(), j.toFloat()) - r) < .8f) p.put(cx + i, y + 1 + j, DenMat.K) }

  /** The curtain, gathered on the right (the reference) or drawn across: folds as stripes, a hem, swaying from the rod. */
  private fun curtainDraw(p: DenPicture) { val top = winY0 - 3; val bottom = winY1 + 16; val x1 = winX1 + 8
    val w0 = 9 + (curtain * 32).roundToInt()
    for (j in top until bottom) { val k = (j - top).toFloat() / (bottom - top); val s = (curtainA * k * k * 8f).roundToInt() + (sin(t * 1.7f + j * .2f) * shaken * 2f).roundToInt()
      val w = w0 + ((1 - curtain) * 7f * sin(k * PI.toFloat() * .85f)).roundToInt(); val x0 = x1 - w
      for (i in x0 until x1) { val fold = (i - x0) % 4; val edge = i == x0 || i == x1 - 1
        val c = when { edge -> DenMat.K; j >= bottom - 2 -> if (j == bottom - 1) DenMat.K else DenMat.Y; fold == 0 -> DenMat.D; fold == 1 -> DenMat.Y; else -> DenMat.A }
        p.put(i + s, j, c, LAYER_CLOTH) } } }

  /** The season's small thing: winter, a string of little lights along the curtain rod; spring, a flower on the sill;
   *  summer, a shell; autumn, a small gourd. */
  private fun seasonal(p: DenPicture, sy: Int) { val x = winX0 + 4
    if (true) { if (season != 0) return; val y = winY0 - 2; for (i in winX0 - 3 until winX1 + 6 step 4) { val on = calm || sin(t * 2f + i * .7f) > -.3f
      p.put(i, y + 1 + (i / 4) % 2, if (on) (if ((i / 4) % 3 == 0) DenPal.LEMON else if ((i / 4) % 3 == 1) DenPal.AMBER else DenPal.CREAM) else DenPal.BLACK, LAYER_THING) }; return }
    val art = when (season) {
      1 -> listOf(".y.y.", "yylyy", ".yay.", "..d..", ".kkk.", ".kdk.")
      2 -> listOf("..l..", ".lyl.", "lyayl", "kyayk", ".kkk.")
      else -> listOf("..kd..", ".kaak.", "kayaak", "kaaaak", ".kkkk.") }
    DenSprite(art).draw(p, x, sy - art.size, mask = LAYER_THING) }

  private fun lamp(p: DenPicture) {
    // the cord from the ceiling, then the shade turned with it
    val n = cord.toInt(); for (k in 0..n) { val x = lampPivotX + sin(lampA) * k; val y = lampPivotY + cos(lampA) * k; p.put(x.roundToInt(), y.roundToInt(), DenMat.K) }
    val sx = lampPivotX + sin(lampA) * cord; val sy = lampPivotY + cos(lampA) * cord
    val s = if (lampOn > .5f) DenArt.SHADE else DenArt.SHADE_OFF
    s.drawTurned(p, s.w / 2f, 0f, sx, sy, -lampA, mask = LAYER_THING)
    // the pull cord (Terpsichore's decision 3): hangs along the room's gravity from the rim, a bead at 50 above the floor
    val rx = sx + cos(lampA) * 9f + sin(lampA) * 10f; val ry = sy - sin(lampA) * 9f + cos(lampA) * 10f
    val hang = (floorY - 50f - (lampPivotY + cord + 10f)).coerceAtLeast(4f); val gx = lastGx; val gy = lastGy
    val len = (hang * (.35f + .65f * gy.coerceIn(0f, 1f)) + pull).coerceAtLeast(4f)
    for (k in 0..len.toInt()) p.put((rx + gx * k + cordSwing * k / len).roundToInt(), (ry + gy * k).roundToInt(), DenMat.K, LAYER_THING)
    val bx = (rx + gx * len + cordSwing).roundToInt(); val by = (ry + gy * len).roundToInt(); beadX = bx.toFloat(); beadY = by.toFloat()
    for (j in -1..1) for (i in -1..1) if (abs(i) + abs(j) < 2) p.put(bx + i, by + j + 1, if (i == -1 && j == -1 || j == -1 && i == 0) DenMat.Y else DenMat.A, LAYER_THING)
    p.put(bx, by + 3, DenMat.K, LAYER_THING)
  }
  /** The pull cord's bead (world lights), how far it is pulled down, and its swing. */
  var beadX = 0f; private set; var beadY = 0f; private set
  var pull = 0f; var cordSwing = 0f

  // the things' own drawing
  internal fun drawStone(th: Thing, rx: Float, ry: Float, k: Int) { val b = th.body; val ca = cos(b.a); val sa = sin(b.a); val r = max(rx, ry) + 1
    fun inside(x: Float, y: Float): Boolean { val dx = x - b.x; val dy = y - b.y; val au = abs((dx * ca + dy * sa) / rx); val aw = abs((-dx * sa + dy * ca) / ry)
      if (au > 1f || aw > 1f) return false; return au <= .62f || aw <= .4f || (au - .62f) / .38f + (aw - .4f) / .6f <= 1f }
    for (j in floor(b.y - r).toInt()..ceil(b.y + r).toInt()) for (i in floor(b.x - r).toInt()..ceil(b.x + r).toInt()) {
      val fx = i + .5f; val fy = j + .5f
      if (!inside(fx, fy)) continue
      val dx = fx - b.x; val dy = fy - b.y; val u = (dx * ca + dy * sa) / rx; val w = (-dx * sa + dy * ca) / ry
      val edge = !inside(fx + 1f, fy) || !inside(fx - 1f, fy) || !inside(fx, fy + 1f) || !inside(fx, fy - 1f)
      val c = when { edge && w > -.3f -> DenMat.K; edge -> DenMat.Y; w < -.35f && u < .3f -> DenMat.L; u > .45f || w > .45f -> DenMat.D; else -> DenMat.A }
      // on the cloth layer: lit like the curtain, so the whole tower glows in the lamp at night, as on the reference
      pic.put(i, j, c, LAYER_CLOTH) } }
  internal fun drawBook(th: Thing, w: Int, h: Int, ch: Char, k: Int) { val b = th.body
    val rows = List(h) { j -> String(CharArray(w) { i -> when { i == 0 || i == w - 1 || j == 0 || j == h - 1 -> 'k'; j == 2 || j == h - 3 -> 'y'; i == w - 2 && ch != 'd' -> 'd'; else -> ch } }) }
    DenSprite(rows).drawTurned(pic, w / 2f, h / 2f, b.x, b.y, b.a, mask = LAYER_THING) }
  private val bookSprites = HashMap<Int, DenSprite>()
  internal fun drawShelf(th: Thing) { val b = th.body
    // its back first (shadow inside), then the shelf
    val c = cos(b.a); val s = sin(b.a)
    for (j in 4 until 19) for (i in 3 until 23) { val lx = i + .5f - b.ox; val ly = j + .5f - b.oy; pic.put((b.x + c * lx - s * ly).toInt(), (b.y + s * lx + c * ly).toInt(), DenMat.D, LAYER_THING) }
    DenArt.SHELF.drawTurned(pic, b.ox, b.oy, b.x, b.y, b.a, mask = LAYER_THING) }
  internal fun drawPlant(th: Thing) { val b = th.body
    val scale = .8f + growth * .35f
    val leaves = (8 + (growth * 7).roundToInt()).coerceIn(1, PLANT.size)
    val baseLX = 11.5f - b.ox; val baseLY = -b.oy
    val top = PLANT[leaves - 1].at * scale + 3f
    // the stem, a little curved, swaying with the top leaves
    val sway = leafA[leaves - 1] * .5f + wilt * .3f
    fun stem(h: Float): Pair<Float, Float> { val u = h / top; return (baseLX + sin(h * .11f) * 1.3f + sway * u * u * 10f) to (baseLY - h) }
    for (q in 0..top.toInt()) { val (lx, ly) = stem(q.toFloat()); val (x, y) = b.toWorld(lx, ly); pic.put(x.toInt(), y.toInt(), DenMat.K, LAYER_THING); pic.put(x.toInt() + 1, y.toInt(), DenMat.D, LAYER_THING) }
    // the leaves from the bottom up (the higher ones over the lower)
    for (k in 0 until leaves) { val lf = PLANT[k]; val right = lf.angle >= 0f
      val (lx, ly) = stem(lf.at * scale)
      val droop = wilt * .8f * (if (right) 1f else -1f)
      val ang = lf.angle + leafA[k % leafA.size] * (.6f + lf.at / 60f) + droop
      val ax = lx + sin(ang) * 2.5f; val ay = ly - cos(ang) * 2.5f
      val (x, y) = b.toWorld(ax, ay)
      val spr = when (lf.size) { 0 -> DenArt.LEAF_OUT; 1 -> DenArt.LEAF_MID; else -> DenArt.LEAF_SMALL }
      val dir = ang - PI.toFloat() / 2
      spr.drawTurned(pic, if (right) 0f else spr.w.toFloat(), spr.h / 2f, x, y, b.a + if (right) dir else dir + PI.toFloat(), flip = !right, mask = LAYER_THING) }
    DenArt.POT.drawTurned(pic, b.ox, b.oy, b.x, b.y, b.a, mask = LAYER_THING) }

  /** The glyph over his head, the thinking light along the floor, the charge. */
  private fun extras(p: DenPicture) {
    val g = glyph
    if (g != null && glyphOn > .02f) { val gw = g[0].length; val gh = g.size
      val cx = pip.headX + pip.upX * (gh / 2f + 8f) + glyphFly; val cy = pip.headY + pip.upY * (gh / 2f + 8f) - glyphFly * .3f
      val x0 = (cx - gw / 2f).roundToInt(); val y0 = (cy - gh / 2f).roundToInt()
      fun on(a: Int, b: Int) = b in g.indices && a in 0 until gw && g[b][a] == '1'
      for (b in -1..gh) for (a in -1..gw) { if (DenBayer.at(x0 + a, y0 + b) >= glyphOn) continue
        if (on(a, b)) p.put(x0 + a, y0 + b, DenPal.CREAM, LAYER_THING) else if (on(a - 1, b) || on(a + 1, b) || on(a, b - 1) || on(a, b + 1)) p.put(x0 + a, y0 + b, DenPal.BLACK, LAYER_THING) } }
    // where a tap landed: four small sparks moving out from it for a moment
    if (tapAt >= 0f) { val u = ((t - tapAt) / .6f).coerceIn(0f, 1f); val r = (2f + u * 5f).roundToInt(); val x = tapX.roundToInt(); val y = tapY.roundToInt()
      if (u < .85f) for ((a, b) in listOf(r to 0, -r to 0, 0 to r, 0 to -r)) p.put(x + a, y + b, if (u < .5f) DenPal.CREAM else DenPal.LEMON, LAYER_THING) }
    val row = (floorY + 2).toInt(); val e = frame.roomInset(row)
    if (thinking && e >= 0) for (i in e until W - e) { val q = (i - e - t * 20f).mod((W - 2 * e).toFloat()); if (1 - q / 12f > DenBayer.at(i, row)) p.put(i, row, DenPal.CREAM, LAYER_THING) }
    if (charge > .01f && e >= 0) for (i in e until W - e) if (i - e < charge * (W - 2 * e)) { p.put(i, row, DenPal.LEMON, LAYER_THING); p.put(i, row + 1, DenPal.LEMON, LAYER_THING) }
  }

  /**
   * The light of the moment on every material (Aphrodite's light fields, beta2/aphrodite-palette.md section 3), then
   * her table for the phase: night, the lamp's cone and glow at 2 over an unlit room (the reference); dawn, a dim room
   * with a column of light from the window and a low sun patch; day, the room at 2 and the window's shape thrown down
   * onto the wall and floor at 3; dusk, dim, the lamp lighting the room round it and a low sun patch. A thing throws a
   * shadow on the room behind it, away from the light. The change between phases dissolves by ordered dither.
   */
  private val lvlMap = ByteArray(W * H); private val lvlNext = ByteArray(W * H); private val shX = ByteArray(W * H); private val shY = ByteArray(W * H); private val shXd = ByteArray(W * H); private val shYd = ByteArray(W * H)
  private var lightKey = ""
  private fun light(p: DenPicture) {
    val now = sky
    val on = lampOn > .5f; val dim = lampDim > .5f
    val bx = lampX; val by = lampY; val ax = sin(lampA); val ay = cos(lampA)
    val wx = (glassX0 + glassX1) / 2f
    val code = p.code; val lay = p.layer
    val open = curtain < .6f
    fun level(ph: DenSky.Phase, i: Int, j: Int, b: Float, cloth: Boolean): Int {
      val fx = i + .5f; val fy = j + .5f
      val dx = fx - bx; val dy = fy - by; val along = dx * ax + dy * ay; val across = abs(dx * ay - dy * ax)
      // inside 39 to 42 degrees of the shade's axis (tan 1.03 to 1.10, the dithered edge)
      val cone = along > 3f && across < along * (1.03f + .07f * b) || cloth && j > winY0 + 6
      // 0.31 (beta3/aphrodite-light-v2.md): the sun comes in through the two panes and falls on the wall below the window
      // and the floor as their shape, slanted by the sun's height (slope: lights sideways a row down; + goes left), the
      // mullion's shadow down its middle, every edge dithered about [soft] lights wide
      val dj = j - winY1
      fun inside(u: Float, lo: Float, hi: Float, w: Float) = u > lo + w * (b - .5f) && u < hi - w * (b - .5f)
      fun shaft(slope: Float, soft: Float): Boolean { if (!open || dj < 2) return false; val u = fx + dj * slope
        return inside(u, glassX0 + .5f, glassX1 - .5f, soft) && !inside(u, 78.5f, 80.5f, soft * .6f) }
      val fromWin = hypot(fx - wx, (fy - glassY1) * .85f)
      return when (ph) {
        DenSky.Phase.NIGHT -> when { on && cone -> if (dim) 1 else 2; !on && open && j > winY1 && abs(fx - (wx - (j - winY1) * .3f)) < 12f + 2f * b -> 1; else -> 0 }
        // dawn: a low sun from the left pane throws a long gold slant to the right; peach round the window; the rest of
        // the room a cool rose, going to teal in the far corners; the lamp, if he has not switched it off yet, a peach cone
        DenSky.Phase.DAWN -> when { shaft(-.95f, 4f) && dj < 52 -> 3; open && fromWin < 34f + 8f * b -> 2; on && cone -> 2; fromWin > 66f + 10f * b -> 0; else -> 1 }
        // day: a high sun from the right pane, the shaft falling steeply down-left onto the wall and the floor; honey
        // round the window, the reference's amber further off
        DenSky.Phase.DAY -> when { shaft(.42f, 4f) -> 3; fromWin < 58f + 10f * b -> 2; else -> 1 }
        // dusk: the lamp's cone as at night, a long low coral slant from the setting sun across to the left, burnt
        // orange elsewhere and rust above the lamp and in the far corners
        DenSky.Phase.DUSK -> when { shaft(1.25f, 5f) && dj < 46 -> 3; on && cone -> if (dim) 1 else 2; fromWin > 74f + 8f * b -> 0; else -> 1 }
      } }
    // the light's own shape changes only when the lamp swings, switches or the day turns: worked out then, kept meanwhile
    val key = "${now.phase}${now.next}${(now.mix * 16).toInt()}$on$dim$open${(lampA * 100).roundToInt()}"
    val cloth = LAYER_CLOTH.toByte()
    if (key != lightKey) { lightKey = key
      for (j in 0 until H) for (i in 0 until W) { val q = j * W + i; val b = DenBayer.at(i, j)
        lvlMap[q] = level(now.phase, i, j, b, false).toByte(); if (now.mix > 0f) lvlNext[q] = level(now.next, i, j, b, false).toByte()
        for (pass in 0..(if (now.mix > 0f) 1 else 0)) { val ph = if (pass == 0) now.phase else now.next
          val light = ph == DenSky.Phase.DAY || ph == DenSky.Phase.DAWN || !on
          val lx = if (light) wx else bx; val ly = if (light) glassY0 + 20f else by
          val dx = i + .5f - lx; val dy = j + .5f - ly; val d = hypot(dx, dy).coerceAtLeast(1f)
          val ox = (-dx / d * 3.5f).roundToInt().toByte(); val oy = (-dy / d * 3.5f).roundToInt().toByte()
          if (pass == 0) { shX[q] = ox; shY[q] = oy } else { shXd[q] = ox; shYd[q] = oy } } } }
    for (j in 0 until H) for (i in 0 until W) { val q = j * W + i; val c = code[q]
      if (c < 0) { out[q] = -1; continue }
      if (c < DenMat.LIT) { out[q] = c; continue }
      val nextOne = now.mix > 0f && DenBayer.at(i, j) < now.mix
      val ph = if (nextOne) now.next else now.phase
      var lvl = if (lay[q] == cloth && j > winY0 + 6) level(ph, i, j, DenBayer.at(i, j), true) else (if (nextOne) lvlNext[q] else lvlMap[q]).toInt()
      // a shadow: the room behind a thing, away from the light, one level darker
      if (lay[q] == 0.toByte() && lvl >= 1) { val si = i + (if (nextOne) shXd[q] else shX[q]); val sj = j + (if (nextOne) shYd[q] else shY[q])
        if (si in 0 until W && sj in 0 until H && lay[sj * W + si] > 0) lvl -= 1 }
      out[q] = DenLight.colour(c, lvl, ph) }
  }

  private fun pill() { val y0 = frame.pillY0; val y1 = frame.pillY1; val down = t - pillDown < .18f; val sh = if (down) 1 else 0
    for (j in y0 until y1) for (i in DenFrame.PILL_X0 until DenFrame.PILL_X1) { val corner = (i == DenFrame.PILL_X0 || i == DenFrame.PILL_X1 - 1) && (j == y0 || j == y1 - 1); if (corner) continue
      val c = when { j == y0 -> DenPal.AMBER; j == y1 - 1 -> DenPal.AMBER; i == DenFrame.PILL_X0 || i == DenFrame.PILL_X1 - 1 -> DenPal.YELLOW; else -> if (down) DenPal.YELLOW else DenPal.LEMON }
      out[(j + sh) * W + i] = c } }
  /** The round button: a ring with two bars, his speaker; the bars light while a sound plays. */
  var speaking = 0f
  private fun knob() { val cx = DenFrame.KNOB_X; val cy = frame.knobY
    for (j in -6..6) for (i in -6..6) { val d = hypot(i.toFloat(), j.toFloat()); val q = (cy + j) * W + cx + i
      if (abs(d - 5f) < .6f) out[q] = DenPal.BLACK
      if ((j == -1 || j == 1) && abs(i) <= 2) out[q] = if (speaking > DenBayer.at(i + 8, j + 8)) DenPal.AMBER else DenPal.BLACK } }

  /** Makes a soft thud (a stomp). */
  fun thud(x: Float, y: Float, k: Float) { sounds += (30f + 40f * k) to .4f }
}
