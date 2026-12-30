package com.arbos.pip

import kotlin.math.*
import kotlin.random.Random

/** Something that moves a face from outside: a small shift in lights, and changes to the face it is about to make. */
interface Body { val dx: Float; val dy: Float; fun pose(g: FloatArray, t: Float) }

/** A resting place: his centre, in lights, and the edge of the glass he is against (-1 left, 1 right, 0 none). */
data class Spot(val kind: String, val x: Float, val y: Float, val side: Int = 0)

/** The whole screen in lights, and the band where he may rest. A wallpaper cannot see icons or widgets, so this keeps to what is
 *  known: the status and navigation bars, and on the lock screen the clock above and the shortcuts below. */
class Room(val cols: Float, val rows: Float, val top: Float = 2f, val bottom: Float = 3f, val lock: Boolean = false) {
  companion object { const val HW = 10f; const val UP = 8.6f; const val DOWN = 7.2f
    /** The share of a lock screen taken by the clock and date at the top, and by the shortcuts at the bottom. */
    const val CLOCK = .40f; const val CONTROLS = .14f
    /** On the home screen the dock and the search bar sit along the bottom; he rests above them. */
    const val DOCK = .22f
    /** And the date or weather glance sits along the top. */
    const val GLANCE = .10f }
  val yMin: Float; val yMax: Float
  init { var a = top + UP; var b = rows - bottom - DOWN; if (lock) { a = max(a, rows * CLOCK + UP); b = min(b, rows * (1 - CONTROLS) - DOWN) } else { a = max(a, rows * GLANCE + UP); b = min(b, rows * (1 - DOCK) - DOWN) }
    if (a > b) { val m = (a + b) / 2; a = m; b = m }; yMin = a; yMax = b }
  val xMin get() = min(HW + .5f, cols / 2); val xMax get() = max(cols - HW - .5f, cols / 2)
  /** The one predictable place for questions and cards, and where "Stay near the middle" keeps him. */
  val middle get() = Spot("middle", cols / 2f, (if (lock) rows * .58f else rows * .47f).coerceIn(yMin, yMax))
  fun y(k: Float) = yMin + (yMax - yMin) * k.coerceIn(0f, 1f)
  fun corner(left: Boolean, up: Boolean) = Spot("corner", if (left) xMin else xMax, if (up) yMin else yMax, if (left) -1 else 1)
  /** Half hidden behind the edge, one eye looking in. */
  fun peek(left: Boolean, k: Float) = Spot("peek", if (left) .5f else cols - .5f, y(k), if (left) -1 else 1)
  fun edge(left: Boolean, k: Float) = Spot("edge", if (left) xMin else xMax, y(k), if (left) -1 else 1)
  fun bottom(k: Float) = Spot("bottom", xMin + (xMax - xMin) * k.coerceIn(0f, 1f), yMax)
  fun near(x: Float, y: Float) = Spot("tap", x.coerceIn(xMin, xMax), y.coerceIn(yMin, yMax))
  fun fits(s: Spot) = s.y in yMin - .01f..yMax + .01f && s.x in -.01f..cols + .01f
  /** Where a place lands in this room, for example after the phone turns. */
  fun keep(x: Float, y: Float) = Spot("kept", x.coerceIn(min(.5f, xMin), max(cols - .5f, xMax)), y.coerceIn(yMin, yMax))
}

/** What he senses, set before every step. */
class Sense { var lean = "pip"; var passing = "pip"; var energy = 0f; var soft = 0f; var hour = 12; var tilt = 0f
  var gravity = PaperGravity(0f, 1f)
  var reduced = false; var roam = true; var busy = false; var asleep = false; var idle = true }

/** How many noticeable things he did at the glass today, and the last one, kept across restarts. */
data class GlassBook(var day: Int = 0, var loud: Int = 0, var quiet: Int = 0, var loudAt: Long = 0, var quietAt: Long = 0, var last: String = "")
interface Ledger { fun read(): GlassBook; fun write(b: GlassBook) }
class MemLedger(private var b: GlassBook = GlassBook()) : Ledger { override fun read() = b.copy(); override fun write(b: GlassBook) { this.b = b.copy() } }

/** A small light effect on the glass itself: breath fog, or the ring of a knock. */
data class Mark(val kind: String, val x: Float, val y: Float, val at: Double)

/** The small wordless things he does because he knows he lives behind the glass. A cosy home he is curious about: never distress. */
object Glass {
  enum class Act(val loud: Boolean, val edge: Boolean, val secs: Float) {
    PRESS(true, false, 5f), KNOCK(true, true, 3.6f), PUSH(true, true, 4.2f), WAVE(true, false, 3.2f),
    LEAN(false, true, 10f), INSPECT(true, true, 5.5f), BUMP(true, true, 3.4f), DOZE(false, true, 12f) }
  const val LOUD_A_DAY = 3; const val QUIET_A_DAY = 6; const val LOUD_GAP = 90 * 60_000L; const val QUIET_GAP = 30 * 60_000L

  /** Which acts fit a mood. Tender has none: when something is sad he keeps still. */
  /** The first is the mood's own; the second keeps "never the same twice in a row" from making it once a lifetime. */
  fun fits(m: String) = when (m) { "curious" -> listOf(Act.PRESS, Act.KNOCK); "cheeky" -> listOf(Act.KNOCK, Act.PUSH); "sunny" -> listOf(Act.WAVE, Act.PRESS); "calm" -> listOf(Act.LEAN, Act.DOZE)
    "dry" -> listOf(Act.INSPECT, Act.LEAN); "grumpy" -> listOf(Act.BUMP, Act.INSPECT); "pip" -> listOf(Act.PRESS, Act.WAVE, Act.LEAN); else -> emptyList() }
  fun choices(lean: String, passing: String, energy: Float, edges: Boolean): List<Act> {
    // soft, or sore after unkind words: he keeps to himself, and never knocks on the glass for attention
    if (lean == "tender" || passing == "tender" || lean in Inner.SORE || passing in Inner.SORE) return emptyList()
    val l = if (energy < -.4f) listOf(Act.DOZE, Act.LEAN) else (fits(lean) + fits(passing)).distinct()
    return if (edges) l else l.filter { !it.edge } }
  /** At most a few noticeable ones a day, well apart, and never the same twice in a row. */
  fun allowed(b: GlassBook, a: Act, nowMs: Long, day: Int): Boolean { val fresh = b.day != day
    if (a.name == b.last) return false
    return if (a.loud) (fresh || b.loud < LOUD_A_DAY) && nowMs - b.loudAt >= LOUD_GAP else (fresh || b.quiet < QUIET_A_DAY) && nowMs - b.quietAt >= QUIET_GAP }
  fun did(b: GlassBook, a: Act, nowMs: Long, day: Int): GlassBook { if (b.day != day) { b.day = day; b.loud = 0; b.quiet = 0 }
    if (a.loud) { b.loud++; b.loudAt = nowMs } else { b.quiet++; b.quietAt = nowMs }; b.last = a.name; return b }

  private fun s01(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
  private fun bump(e: Float, at: Float, w: Float) = if (e < at || e > at + w) 0f else sin((e - at) / w * PI.toFloat())
  private fun mix(g: FloatArray, p: Pose, k: Float) { if (k <= 0f) return; val a = p.arr(); for (i in g.indices) g[i] += (a[i] - g[i]) * k }
  /** How far he leans into the edge, in lights, e seconds into the act. */
  fun shove(a: Act, e: Float, side: Int): Float { val s = side.toFloat()
    return s * when (a) { Act.KNOCK -> .9f * (bump(e, .7f, .2f) + bump(e, 1.1f, .2f) + bump(e, 1.5f, .2f)); Act.PUSH -> if (e in .5f..3f) 1.1f + .12f * sin(e * 41f) else 1.1f * s01((e - .2f) / .3f) * s01((3.5f - e) / .5f)
      Act.LEAN -> .6f * s01(e / 1.2f) * s01((a.secs - e) / 1.2f); Act.INSPECT -> .3f * s01(e / .8f) * s01((a.secs - e) / .8f)
      Act.BUMP -> if (e < .45f) 1.3f * (e / .45f).pow(2) else if (e < .9f) 1.3f - 1.6f * s01((e - .45f) / .45f) else -.3f * s01((3.4f - e) / .6f)
      Act.DOZE -> .5f * s01(e / 2f); else -> 0f } }
  /** The face for an act, blended over whatever he was doing. side is the edge he is against. */
  fun pose(a: Act, e: Float, side: Int, t: Float, g: FloatArray) { val s = side.toFloat(); val env = s01(e / .45f) * s01((a.secs - e) / .6f)
    when (a) {
      // presses his face to the glass and looks out at the world
      Act.PRESS -> { val flat = s01((e - .8f) / .3f) * s01((4f - e) / .4f); val look = if (e in 1.2f..3.9f) 4.4f * sin((e - 1.2f) * 2.2f) else 0f
        mix(g, Pose(hL = 4.2f - 1.3f * flat, hR = 4.2f - 1.3f * flat, w = 2.9f + .5f * flat, mw = 2.6f + .8f * flat, curve = .3f - .4f * flat, open = .5f * flat, brow = 1f, bL = 1f - .4f * flat, bR = 1f - .4f * flat, lx = look, ly = -1f * flat), env) }
      // knocks on the edge, listens, and is pleased with himself
      Act.KNOCK -> { val k = bump(e, .7f, .2f) + bump(e, 1.1f, .2f) + bump(e, 1.5f, .2f)
        if (e < 2.6f) mix(g, Pose(lx = s * 4.8f, ly = -.4f, w = 2.4f * (1 - .12f * k), hL = 3.5f, hR = 3.5f, mw = 2f, curve = .2f, open = .3f * k + if (e > 2f) .4f else 0f, brow = 1f, bL = if (e > 2f) 1.1f else .5f, bR = if (e > 2f) 1.1f else .5f), env)
        else mix(g, Pose(hL = if (side < 0) .42f else 3.5f, hR = if (side < 0) 3.5f else .42f, mw = 4.4f, curve = 2f, mx = s, tilt = .06f * s, lx = s * 1.5f), env) }
      // pretends to push the edge outwards, strains, then shrugs
      Act.PUSH -> if (e < 3f) mix(g, Pose(lx = s * 2f, lid = .45f, slope = .3f, mw = 2.2f, curve = -.4f, brow = 1f, bL = -.6f, bR = -.6f, tilt = .12f * s, x = .1f * sin(t * 37f)), env)
        else mix(g, Pose(lid = .2f, mw = 4.2f, curve = 1.8f, mx = s, brow = 1f, bL = 1f, bR = 1f, tilt = .03f * s), env)
      // a wave without hands: a happy rock from side to side
      Act.WAVE -> mix(g, Pose(joy = 1f, mw = 5f, curve = 2.4f, open = .5f, tilt = .13f * sin(e * 2f * PI.toFloat() * 1.4f), y = -.45f * abs(sin(e * PI.toFloat() * 2.8f))), env)
      // leans on the side and watches the room
      Act.LEAN -> mix(g, Pose(tilt = .13f * s, lid = .3f, lx = -s * (2.4f + .8f * sin(e * .5f)), ly = .4f, mw = 3.6f, curve = 1.2f), env)
      // looks the edge up and down, unimpressed
      Act.INSPECT -> { val ly = if (e in 1f..3.5f) 3f * sin((e - 1f) / 2.5f * 2f * PI.toFloat()) else 0f; val back = s01((e - 4.3f) / .4f)
        mix(g, Pose(lx = s * 5f * (1 - back), ly = ly * (1 - back), lid = .45f, mw = 2.8f, curve = -.05f - .1f * back, brow = if (e > 3.5f) 1f else 0f, bL = if (side < 0) 1f else -.2f, bR = if (side < 0) -.2f else 1f), env) }
      // walks into it, and mutters
      Act.BUMP -> { val hit = bump(e, .4f, .35f)
        mix(g, Pose(lx = s * 2.6f, slope = .36f, lid = .34f, w = 2.4f * (1 + .25f * hit), hL = 3.3f * (1 - .3f * hit), hR = 3.3f * (1 - .3f * hit), mw = 3.2f, curve = -1f + if (e > .9f) .15f * sin(t * 22f) else 0f, mx = if (e > .9f) .5f * sin(t * 17f) else 0f, brow = 1f, bL = -.8f, bR = -.8f), env) }
      // rests his head on the side and nods off
      Act.DOZE -> mix(g, Pose(tilt = .14f * s, lid = .25f + .55f * s01(e / 5f), mw = 2.2f, curve = .3f, y = .6f, ly = 1f), env) } }
}

/** Where he is on the whole screen, apart from how he looks. Long rests, a few unhurried trips, and only now and then something at the glass. */
class Roamer(private val rnd: Random = Random.Default, private val ledger: Ledger = MemLedger()) {
  enum class Phase { REST, LOOK, GO, ACT, FADE }
  val fall = Fall()
  var room = Room(36f, 80f); private set
  var x = 18f; private set; var y = 37.6f; private set
  var phase = Phase.REST; private set
  var act: Glass.Act? = null; private set; var side = 0; private set
  /** What he did lately, newest last, for tests and for never doing the same twice in a row. */
  val did = ArrayList<String>()
  val marks = ArrayList<Mark>()
  // what he shows: eyes, lean, lids, a crouch, how strongly he is drawn, and whether he is busy enough to need smooth frames
  var lookX = 0f; private set; var lookY = 0f; private set; var lean = 0f; private set; var lid = 0f; private set; var lift = 0f; private set
  var alpha = 1f; private set; var dim = 1f; private set; var moving = false; private set; var shove = 0f; private set
  /** True for one step when he has settled somewhere to nap. */
  var napNow = false; private set

  private var now = 0.0; private var until = 20.0; private var t0 = 0.0; private var dur = 1.0; private var fx = 0f; private var fy = 0f; private var tx = 0f; private var ty = 0f; private var hop = 0f
  private var goal: Spot = room.middle; private var then: Glass.Act? = null; private var thenNap = false; private var jumped = false
  private var tapX = 0f; private var tapY = 0f; private var tapAt = -1e9; private var follow = false; private var glanceAt = -1e9; private var glance = 0f; private var hiddenAt = -1.0

  /** A new screen, a turn of the phone, or the lock screen coming or going. He keeps his place if it is still allowed. */
  fun place(r: Room, seen: Boolean) { val wasMid = abs(x - room.middle.x) < .5f && abs(y - room.middle.y) < .5f; room = r
    fall.resize(r)
    if (fall.active) { x = fall.x; y = fall.y; return }
    val k = if (wasMid) r.middle else r.keep(x, y); if (k.x == x && k.y == y) return
    if (seen && phase == Phase.REST) go(Spot("kept", k.x, k.y), 1.4f, "settle") else { x = k.x; y = k.y; if (phase != Phase.REST) { phase = Phase.REST; act = null; then = null; until = now + 8 } } }
  /** Out of sight. */
  fun hidden(t: Double) { hiddenAt = t; act = null; then = null; if (phase != Phase.REST) { if (phase == Phase.GO || phase == Phase.FADE) { x = tx; y = ty }; phase = Phase.REST }; alpha = 1f }
  /** Back in sight. After a good while away he may already be somewhere else: he wandered off while nobody looked. */
  fun shown(t: Double, s: Sense) { now = t; val away = if (hiddenAt < 0) 0.0 else t - hiddenAt; hiddenAt = -1.0
    if (s.roam && !s.busy && away > 600 && rnd.nextFloat() < .5f) { val sp = spotFor(pickMove(s, true), s); x = sp.x; y = sp.y; goal = sp; side = sp.side }
    until = t + 12 + rnd.nextDouble() * 28 }
  /** Time for a nap. Now and then he first walks somewhere cosy; true if he did, and napNow says when he is there. */
  fun nap(s: Sense): Boolean { if (fall.active || !s.roam || s.busy || s.reduced || phase != Phase.REST || goal.kind == "corner" || goal.kind == "bottom" || rnd.nextFloat() > .45f) return false
    val sp = spotFor("nap", s); if (hypot(sp.x - x, sp.y - y) < 1f) return false; thenNap = true; go(sp, trip(sp.x, sp.y, s) * 1.3f, "nap"); return true }
  /** A tap that missed him. He looks, and sometimes goes to see. */
  fun tap(px: Float, py: Float, t: Double, s: Sense) { tapX = px; tapY = py; tapAt = t; glanceAt = t
    if (s.roam && !s.busy && !s.reduced && phase == Phase.REST && rnd.nextFloat() < when (s.lean) { "curious" -> .55f; "sunny", "cheeky" -> .4f; "pip" -> .3f; "tender" -> .05f; else -> .12f }) { follow = true; until = t + .8 + rnd.nextDouble() * 1.5 } }
  /** The home screen pages slid: his eyes follow them for a moment. */
  fun pages(d: Float, t: Double) { glance = (-d * 30f).coerceIn(-1f, 1f); glanceAt = t }

  /** For tests and the debug build: a trip of a kind, or an act at the glass, now, outside the daily book. */
  fun force(what: String, s: Sense) { act = null; then = null; phase = Phase.REST
    val a = Glass.Act.entries.firstOrNull { it.name.equals(what, true) }
    if (a == null) { val sp = spotFor(what, s); if (s.reduced) { fx = x; fy = y; tx = sp.x; ty = sp.y; goal = sp; t0 = now; phase = Phase.FADE; jumped = false; did.add(what) } else go(sp, if (what == "hop") .95f else trip(sp.x, sp.y, s), what, if (what == "hop") min(2.4f, max(0f, y - room.yMin)) else 0f); return }
    if (!a.edge || abs(x - room.xMin) < .6f || abs(x - room.xMax) < .6f) { side = if (x < room.cols / 2) -1 else 1; begin(a) }
    else { val left = x < room.cols / 2; then = a; go(room.edge(left, ((y - room.yMin) / max(1f, room.yMax - room.yMin))), trip(room.edge(left, 0f).x, y, s), "to the glass") } }
  private fun rest(s: Sense): Double { val m = when (s.lean) { "sunny", "cheeky" -> .7; "curious" -> .8; "calm" -> 1.6; "dry" -> 1.4; "grumpy" -> 1.5; "cross" -> 1.6; "hurt" -> 2.0; "tender" -> 2.5; else -> 1.0 }
    val e = (1.3 - s.energy * .5).coerceIn(.8, 1.8); val night = if (s.hour >= 23 || s.hour < 6) 2.0 else 1.0
    return (60 + rnd.nextDouble() * 120) * m * e * night * (1 + 3 * s.soft) * (if (s.reduced) 1.5 else 1.0) * (if (abs(s.tilt) > .35f) .5 else 1.0) }
  private fun pace(s: Sense): Float { val m = when (s.lean) { "sunny" -> 1.2f; "cheeky" -> 1.3f; "curious" -> 1.1f; "calm" -> .7f; "dry" -> .8f; "grumpy" -> .85f; "cross" -> .8f; "hurt" -> .65f; "tender" -> .55f; else -> 1f }
    return (3.2f * m * (1 + .25f * s.energy) * (1 - .5f * s.soft)).coerceIn(.8f, 5f) }

  /** The kinds of trip, weighed by mood, energy and what just happened. */
  private fun pickMove(s: Sense, quiet: Boolean = false): String { val w = LinkedHashMap<String, Float>(); val m = s.lean
    w["wander"] = 3f; w["corner"] = 1.5f; w["peek"] = 2f * when (m) { "cheeky" -> 2f; "curious" -> 1.5f; "grumpy" -> .5f; "cross", "hurt" -> .3f; "tender" -> 0f; else -> 1f }
    w["bottom"] = 1.2f * when (m) { "calm" -> 1.5f; "dry" -> 1.3f; else -> 1f }
    w["hop"] = if (quiet || s.reduced) 0f else when (m) { "sunny" -> 2f; "cheeky" -> 1.5f; "grumpy", "dry", "calm" -> .2f; "tender", "cross", "hurt" -> 0f; else -> 1f } * (1 - s.soft)
    w["nap"] = if (s.energy < -.35f) 3f else 0f
    w["home"] = 1.5f + if (hypot(x - room.middle.x, y - room.middle.y) > 15f) 1.5f else 0f + 3f * s.soft
    if (!quiet && follow && now - tapAt < 180) w["follow"] = 8f
    did.lastOrNull()?.let { w.remove(it) }
    var r = rnd.nextFloat() * w.values.sum(); return w.entries.firstOrNull { r -= it.value; r <= 0f }?.key ?: w.keys.last() }
  private fun spotFor(k: String, s: Sense): Spot { val r = room; val f = { rnd.nextFloat() }
    // a tilted phone makes the low side more likely
    val left = if (abs(s.tilt) > .25f) rnd.nextFloat() < .5f - s.tilt * .4f else f() < .5f
    return when (k) { "corner" -> r.corner(left, f() < .5f); "peek" -> r.peek(left, .15f + .7f * f()); "bottom" -> r.bottom(if (abs(s.tilt) > .25f) (if (left) .15f else .85f) else f())
      "nap" -> if (f() < .5f) r.bottom(f()) else r.corner(left, false); "home" -> r.middle; "follow" -> r.near(tapX, tapY)
      "hop" -> r.keep(x + (f() - .5f) * 8f, y).let { if (it.x < r.xMin || it.x > r.xMax) Spot("hop", x, y, side) else it }
      else -> { var best = r.keep(x, y); var score = -1e9f; repeat(5) { val c = Spot("wander", r.xMin + (r.xMax - r.xMin) * f(), r.y(f())); val d = hypot(c.x - x, c.y - y)
        val sc = -abs(d - 14f) + s.tilt * (c.x - x) * .6f; if (sc > score) { score = sc; best = c } }; best } } }

  private fun go(sp: Spot, secs: Float, why: String, h: Float = 0f) { fx = x; fy = y; tx = sp.x; ty = sp.y; goal = sp; t0 = now; dur = secs.toDouble(); hop = h; phase = Phase.LOOK; jumped = false; did.add(why); if (did.size > 400) did.removeAt(0) }
  private fun begin(a: Glass.Act) { act = a; t0 = now; phase = Phase.ACT; did.add(a.name); if (did.size > 400) did.removeAt(0)
    val edge = if (side < 0) 0f else room.cols - 1f
    when (a) { Glass.Act.PRESS -> marks.add(Mark("fog", x, y + 5.6f, now + .9)); Glass.Act.WAVE -> marks.add(Mark("wave", x, y, now + .2))
      Glass.Act.KNOCK -> listOf(.8, 1.2, 1.6).forEach { marks.add(Mark("ring", edge, y - 1f, now + it)) }; Glass.Act.BUMP -> marks.add(Mark("ring", edge, y, now + .45)); else -> {} } }

  private fun decide(s: Sense, wallMs: Long, day: Int) { val b = ledger.read()
    val edges = s.roam && room.xMax - room.xMin > 1f
    val acts = if (s.reduced || !s.idle) emptyList() else Glass.choices(s.lean, s.passing, s.energy, edges).filter { Glass.allowed(b, it, wallMs, day) }
    if (acts.isNotEmpty() && rnd.nextFloat() < .35f) { val a = acts[rnd.nextInt(acts.size)]; ledger.write(Glass.did(b, a, wallMs, day))
      if (!a.edge || abs(x - room.xMin) < .6f || abs(x - room.xMax) < .6f) { side = if (x < room.cols / 2) -1 else 1; begin(a) }
      else { val left = x < room.cols / 2; then = a; go(room.edge(left, ((y - room.yMin) / max(1f, room.yMax - room.yMin))), trip(room.edge(left, 0f).x, y, s), "to the glass") }
      return }
    if (!s.roam) { until = now + rest(s); return }
    val k = pickMove(s); follow = false; val sp = spotFor(k, s); thenNap = k == "nap"
    if (hypot(sp.x - x, sp.y - y) < .5f && k != "hop") { until = now + rest(s) * .5; did.add(k); return }
    if (s.reduced) { fx = x; fy = y; tx = sp.x; ty = sp.y; goal = sp; t0 = now; phase = Phase.FADE; jumped = false; did.add(k); return }
    // a hop never reaches above the band, so on the lock screen it stays clear of the clock
    if (k == "hop") go(sp, .95f, k, min(2.4f, max(0f, min(sp.y, y) - room.yMin))) else go(sp, trip(sp.x, sp.y, s), k) }
  private fun trip(px: Float, py: Float, s: Sense) = (hypot(px - x, py - y) / pace(s)).coerceIn(1.6f, 10f)

  /** One step. now is in seconds; wallMs and day are for the daily limits. */
  fun step(t: Double, dt: Float, s: Sense, wallMs: Long, day: Int) { now = t; napNow = false; marks.removeAll { t - it.at > 4.5 }
    val wasFalling = fall.active
    if (fall.step(room, x, y, dt, s)) {
      settleAt(Spot("fall", fall.x, fall.y))
      show(s)
      moving = moving || fall.moving
      return
    }
    val mid = room.middle
    if (s.busy) {
      settleAt(mid)
      show(s)
      return
    }
    if (wasFalling) settleAt(if (s.roam) room.near(x, y) else mid)
    if (!s.roam && (x != mid.x || y != mid.y) && phase == Phase.REST) {
      then = null; thenNap = false
      if (s.reduced) { fx = x; fy = y; tx = mid.x; ty = mid.y; goal = mid; t0 = now; phase = Phase.FADE; jumped = false }
      else go(mid, trip(mid.x, mid.y, s), "home")
    }
    if ((!s.idle || s.asleep) && phase == Phase.ACT) { act = null; phase = Phase.REST; until = t + 30 }
    when (phase) {
      Phase.REST -> if (t >= until && !s.asleep && !s.busy && s.idle) decide(s, wallMs, day)
      Phase.LOOK -> if (t - t0 >= .7) { phase = Phase.GO; t0 = t }
      Phase.GO -> { val u = ((t - t0) / dur).toFloat().coerceIn(0f, 1f); val e = u * u * u * (10 - 15 * u + 6 * u * u)
        x = fx + (tx - fx) * e; y = ty.let { fy + (it - fy) * e } - hop * sin(u * PI.toFloat())
        if (u >= 1f) { x = tx; y = ty; side = goal.side; val a = then; then = null
          if (a != null) { side = if (x < room.cols / 2) -1 else 1; begin(a) } else { phase = Phase.REST; until = t + rest(s); if (thenNap) { thenNap = false; napNow = true } } } }
      Phase.ACT -> { val a = act!!; if (t - t0 >= a.secs) { if (a == Glass.Act.DOZE) napNow = true; act = null; phase = Phase.REST; until = t + rest(s) } }
      Phase.FADE -> { val e = (t - t0).toFloat(); if (e >= .8f && !jumped) { jumped = true; x = tx; y = ty; side = goal.side }; if (e >= 1.6f) { phase = Phase.REST; until = t + rest(s); if (thenNap) { thenNap = false; napNow = true } } } }
    show(s) }

  private fun settleAt(sp: Spot) {
    x = sp.x; y = sp.y; goal = sp; side = 0
    phase = Phase.REST; act = null; then = null; thenNap = false; follow = false
    until = now + 20
  }

  private fun show(s: Sense) { val t = now; lid = 0f; lift = 0f; shove = 0f; lean = 0f; alpha = 1f
    var lx = 0f; var ly = 0f
    when (phase) {
      Phase.LOOK -> { val e = (t - t0).toFloat(); val d = hypot(tx - x, ty - y).coerceAtLeast(.01f); lx = (tx - x) / d * 4f * min(1f, e / .3f); ly = (ty - y) / d * 2.4f * min(1f, e / .3f)
        lid = sin(((e - .32f) / .22f).coerceIn(0f, 1f) * PI.toFloat()); if (hop > 0) lift = .9f * min(1f, e / .5f) }
      Phase.GO -> { val u = ((t - t0) / dur).toFloat().coerceIn(0f, 1f); val v = 30f * u * u * (1 - u) * (1 - u); val d = hypot(tx - fx, ty - fy).coerceAtLeast(.01f)
        lx = (tx - fx) / d * 3.6f * min(1f, v * 1.5f); ly = (ty - fy) / d * 2f * min(1f, v * 1.5f); lean = ((tx - fx) / dur.toFloat() * v * .02f).coerceIn(-.12f, .12f) }
      Phase.ACT -> act?.let { shove = Glass.shove(it, (t - t0).toFloat(), side) }
      Phase.FADE -> { val e = (t - t0).toFloat(); alpha = if (e < .8f) 1 - e / .8f else ((e - .8f) / .8f).coerceAtMost(1f) }
      Phase.REST -> if (goal.kind == "peek" && abs(x - goal.x) < .1f) lx = -goal.side * 3.4f }
    if (t - glanceAt < 1.8) { val k = sin(((t - glanceAt) / 1.8).toFloat() * PI.toFloat()); if (tapAt == glanceAt) { val d = hypot(tapX - x, tapY - y).coerceAtLeast(1f); lx += (tapX - x) / d * 4f * k; ly += (tapY - y) / d * 2.6f * k } else lx += glance * 3f * k }
    lookX = lx; lookY = ly
    moving = phase != Phase.REST || t - glanceAt < 1.8 || marks.isNotEmpty()
    // lower contrast while crossing the home screen, a touch lower always on the lock screen
    val target = (if (room.lock) .85f else 1f) * if (phase == Phase.GO && hypot(tx - fx, ty - fy) > 3f) .62f else 1f
    dim += (target - dim) * .08f }

  /** His part of the face, added on top of what the face itself wants. */
  fun apply(g: FloatArray, t: Float) { g[0] += lookX; g[1] += lookY; g[16] += lean; g[5] = max(g[5], lid); g[18] += lift
    val a = act; if (a != null && phase == Phase.ACT) Glass.pose(a, (now - t0).toFloat(), side, t, g) }
  /** The light his acts leave on the glass, at a light (i, j) of the screen. */
  fun mark(i: Int, j: Int): Float { var o = 0f
    for (m in marks) { val age = (now - m.at).toFloat(); if (age < 0f) continue
      when (m.kind) { "fog" -> { val d = hypot((i - m.x) / 3.6f, (j - m.y) / 1.8f); if (d < 1f) o = max(o, .42f * (1 - d) * min(1f, age / .4f) * (1 - age / 4.5f).coerceAtLeast(0f)) }
        else -> { val r = age * 12f; val d = hypot(i - m.x, j - m.y); if (r < 16f) o = max(o, .45f * exp(-((d - r) * .8f).pow(2)) * (1 - r / 16f)) } } }
    return o }
  /** The cells his marks can reach, so drawing can skip the rest. */
  val marking get() = marks.isNotEmpty()
}
