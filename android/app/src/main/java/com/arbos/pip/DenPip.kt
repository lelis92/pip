package com.arbos.pip

import kotlin.math.*
import kotlin.random.Random

/** One channel of Pip's rig: a spring toward its goal (Terpsichore's motion v2, section 3.1). Moves write goals, never
 *  values, so every change of move blends by itself and nothing snaps. */
class DenSpring(var x: Float, private val w: Float, private val z: Float) { var v = 0f; var goal = x
  fun step(dt: Float) { v += (w * w * (goal - x) - 2 * z * w * v) * dt; x += v * dt }
  fun snap(to: Float) { x = to; goal = to; v = 0f } }

/** How the den takes the app's touch of the moment (0.29 and before had every one of these; DenView.kt routes them). */
object DenTouch {
  /** Every reaction a tap can bring (Heart.react, Touch.pose), each with its move in the den. */
  val TAPS = listOf("boop", "wink", "giggle", "wince", "dodge", "peek", "sneeze", "yes", "lookup", "nuzzle", "hop", "yawn", "grumble", "oneeye", "startle")
  /** Brain's mood (its name) and last reaction, as the den's touch: a tap's reaction, a rub (purr), glad after it,
   *  dizzy (seven quick pokes or a shake), lifted; or null when no touch is being taken. */
  fun kind(mood: String, reaction: String): String? = when (mood) {
    "POKED" -> reaction; "PURR" -> "purr"; "DIZZY" -> "dizzy"; "GLAD" -> "glad"; "LIFT" -> "lift"; else -> null }
}

/** A value drawn at whole lights with hysteresis (motion v2, section 4): it keeps its light until the value is more than
 *  0.6 away, so a part at rest never flickers between two lights; a fast one (over 4 lights a second) just rounds. */
class DenSnap { var q = Float.NaN; private set; private var last = Float.NaN
  fun of(x: Float, dt: Float): Float { val fast = dt > 0f && !last.isNaN() && abs(x - last) / dt > 4f; last = x
    if (q.isNaN() || abs(x - q) > (if (fast) .5f else .6f)) q = x.roundToInt().toFloat(); return q } }

/**
 * Pip in his den, as the reference draws him: small and black, two ear points, two tall cream eyes, a tiny smile,
 * stubby legs and feet, and (since 0.31) two short arms with round hands, which rest on the floor in front of him when
 * he sits, as in the picture. He is a rig, not a flip-book: a body whose width, ears and face turn with his [view], the
 * legs, feet and hands placed by each move, squash and stretch, and a lean. Every channel is a spring toward what the
 * move wants (so moves blend and nothing pops), the turn is an eased move, and everything is drawn at whole lights from
 * a root snapped with hysteresis, so he moves in clean steps and nothing shimmers (Terpsichore's motion v2 sheet). His
 * face is LightFace's (Pose.kt): every reaction, mood and scene shows on it, and a touch also moves his body and arms.
 *
 * In the room he is a body under the same physics as everything else (DenPhysics.kt): he stands on whichever side
 * gravity holds him to, tumbles when the phone turns over, lands with a squash and gets up.
 */
class DenPip(val room: DenRoom, seed: Int = 5) : Tumble {
  companion object {
    /** His body, from its base to the top of his head (between the ears), in lights; his ears stand 6 above it. */
    const val BODY_H = 31f; const val EARS = 6f
    /** Half his body's width, front on and side on. */
    const val HW_FRONT = 13.5f; const val HW_SIDE = 10.5f
    const val FOOT_RX = 6f; const val FOOT_RY = 3.2f
    /** Walking and running speed along the floor, lights a second; the jump's take-off speed. */
    const val WALK = 20f; const val RUN = 46f; const val JUMP = 150f
    /** His physics: an oval hull around his middle. */
    const val HULL_RX = 12f; const val HULL_RY = 21f
    /** The arms (motion v2, section 1): shoulder 10 out and 14 above his body's base; the longest reach. */
    const val SHOULDER = 10f; const val REACH = 24f
    /** Squash in whole lights (motion v2, section 3.5): body height and width change for levels -3..5. */
    private val WIDEN = intArrayOf(-2, -2, 0, 0, 0, 2, 2, 4, 4)
    private val OPEN = listOf(".####.", "######", "######", "######", ".####.")
    private val FIST = listOf(".###.", "#####", "#####", ".###.")
  }
  private val rnd = Random(seed)
  val body = DenBody(listOf(DenPoly.oval(HULL_RX, HULL_RY, 12)), 1.6f, .9f, .02f, "pip").apply { lockTurn(true); drag = .4f; tag = "pip" }

  // ---- what the rig shows this frame
  /** Which way he faces: 0 toward you, pi/2 to his left (to the right of the screen), pi away, -pi/2 to the right. */
  var view = 0f; private var viewGoal = 0f; private var viewVel = 0f
  private var turnGoal = 0f; private var turnFrom = 0f; private var turnVel = 0f; private var turnD = 0f; private var turnT = 1f; private var turnU = 1f
  override var squash = 0f; private var squashV = 0f
  /** His turn in the room: 0 upright; follows gravity so his feet point along it. */
  override var angle = 0f; private var spin = 0f
  // the rig's channels, each a spring (motion v2, section 3.1)
  private val sRise = DenSpring(0f, 28f, .9f); private val sLegs = DenSpring(1.5f, 30f, 1f); private val sLean = DenSpring(0f, 18f, .7f)
  private val sSit = DenSpring(1f, 14f, 1f); private val sViewAdd = DenSpring(0f, 10f, 1f)
  private val sFoot = Array(4) { DenSpring(if (it == 0) -8f else if (it == 2) 8f else 0f, if (it % 2 == 0) 35f else 40f, 1f) }
  private val sEar = Array(2) { DenSpring(0f, 30f, .35f) }
  /** The hands: u across and v up, in his own frame from his root, each a spring (w 22, z .75: a little follow-through). */
  private val sHand = Array(4) { DenSpring(if (it == 0) -4f else if (it == 2) 4f else 2.5f, 22f, .75f) }
  /** Each foot's place (x along his floor, lift above it), his legs' length, his body's lift, how far he sits. */
  val foot = floatArrayOf(-8f, 0f, 8f, 0f); var legs = 1.5f; private set; var rise = 0f; private set; var sitting = 1f; private set
  var lean = 0f; private set; var earL = 0f; private set; var earR = 0f; private set
  /** His hands (u, v each, in his own frame), whether each is a fist, and how far in front of his body each is. */
  val hand = floatArrayOf(-4f, 2.5f, 4f, 2.5f); private val fist = BooleanArray(2); private val depth = FloatArray(2)
  private var walkW = 0f
  /** The face: LightFace's numbers (Pose order) and blink. */
  val face = Pose().arr(); var blink = 1f
  /** The face the app gives him (LightFace's, with every mood and reaction), and the den's own over it (cross, caught). */
  var baseFace = Pose()
  var moodFace: Pose? = null; var moodAmount = 1f
  /** His finer face (0.32, DenFace.kt): drawn in half-lights, its expression picked from what the app and the den
   *  know; [moodName] is Brain's mood, [temper] Heart's temper or feeling, [scene] a scene of his days is on (its faces
   *  come from LightFace's numbers), [denFace] a face the den asks for (the tower fell, caught at it). */
  val fine = DenFace(seed.toLong()); private val cue = DenFace.Cue()
  var moodName = "IDLE"; var temper = "pip"; var scene = false; var denFace: DenFace.X? = null
  /** He blinks by himself when the app does not drive his eyes (the computer demos). */
  var autoBlink = false; private var blinkAt = 3f
  /** What he carries between his hands above his head, if anything. */
  var carry: DenBody? = null; private var pickX = 0f; private var pickY = 0f; private var pickA = 0f
  /** Small things drawn with him: zeds while asleep. */
  var asleep = false
  /** A point in the room his hand reaches for (a stone he places, the plant he pats), or null. */
  var reachX = Float.NaN; var reachY = Float.NaN
  /** Arms crossed (cross about the tower); a jump with both hands up (the lamp, the curtain). */
  var crossed = false; private var reachUp = false
  /** Pats given to the plant so far (the room dips a leaf on each). */
  var pats = 0; private set

  // ---- a touch (the app's reaction of the moment, DenView.kt), in his own terms
  /** What the app's touch of the moment is: a Touch.kt reaction ("boop", "wince"...), or "purr", "dizzy", "glad",
   *  "wave"; [touchAge] seconds since it began; [touchSide] which side of him it landed (-1 left, 1 right on screen);
   *  [touchTop] it landed on the top of his head. */
  var touchKind: String? = null; private set; var touchAge = 0f; private set; private var touchSide = 1f; private var touchTop = false
  private var touchSeen = -1
  /** A finger resting or dragging on the box, in room lights, or NaN. */
  var fingerX = Float.NaN; var fingerY = Float.NaN
  /** Called each frame by the room with the app's touch: [n] counts touches, so a new one starts its move again. */
  fun touched(kind: String?, age: Float, side: Float, top: Boolean, n: Int) {
    if (kind == null) { touchKind = null; return }
    if (kind != touchKind || n != touchSeen) { touchSeen = n; touchKind = kind; touchSide = if (side < 0) -1f else 1f; touchTop = top; kicked = false }
    touchAge = age }
  private var kicked = false; private var hopAt = -9f; private var earDown = 0f
  /** He waves (hello, or back at you). */
  fun wave() { waveT = 0f; kicked = false }
  private var waveT = -1f

  // ---- what he is doing
  enum class Act { IDLE, SIT, WALK, RUN, JUMP, AIR, LAND, DANCE, STOMP, YAWN, SLEEP, FREEZE, PICK, TOSS, PUSH, LOOK, CROUCH, PAT }
  var act = Act.SIT; private set
  private var actT = 0f
  private var goalX = Float.NaN; private var arrive: (() -> Unit)? = null; private var hurry = false
  private var plan = ArrayDeque<() -> Unit>()
  private var goT = 0f; private var stuck = 0f; private var lastDx = 1e9f
  private var stepPhase = 0f; private var lastX = 0f; private var stomps = 0
  var grounded = false; private set; private var air = 0f; private var fallSpeed = 0f
  private var crouchUp = 0f
  /** Landings since last read (speed in lights a second): the room makes his bump and knock. */
  val landings = ArrayList<Float>()
  /** A big turn of the phone (over ~100 degrees) started: his moment of alarm (LightFace shows it, the room plays wow). */
  var flips = 0; private set
  override var turning = false; private set
  /** Speed in face units a second, for LightFace's breath in flight. */
  override val speed get() = hypot(body.vx, body.vy) / 2.2f
  val busy get() = plan.isNotEmpty() || !goalX.isNaN() || act in listOf(Act.JUMP, Act.AIR, Act.PICK, Act.TOSS, Act.STOMP, Act.YAWN, Act.FREEZE, Act.PUSH, Act.CROUCH, Act.PAT)

  // his own frame: "up" for him, and along his floor
  val upX get() = sin(angle); val upY get() = -cos(angle)
  val alongX get() = cos(angle); val alongY get() = sin(angle)
  /** Where his feet are (the root of the rig): his body's centre less his hull's half-height along his up. */
  val rootX get() = body.x - upX * HULL_RY; val rootY get() = body.y - upY * HULL_RY
  /** His position along his floor (lights from the room's middle, positive to the right when upright). */
  val along get() = (body.x - room.midX) * alongX + (body.y - room.midY) * alongY

  fun place(x: Float) { body.place(x, room.floorY - HULL_RY); angle = 0f; lastX = x }

  // ---- the plan: small steps one after another
  fun clear() { plan.clear(); goalX = Float.NaN; arrive = null; crossed = false; reachX = Float.NaN; if (act !in listOf(Act.AIR, Act.LAND, Act.CROUCH)) set(Act.IDLE) }
  fun then(step: () -> Unit) { plan.addLast(step) }
  private fun next() { if (plan.isNotEmpty()) plan.removeFirst()() }
  /** Walks (or runs) to [x] on the floor, then does [done]. */
  fun go(x: Float, run: Boolean = false, done: (() -> Unit)? = null) { goalX = x; hurry = run; arrive = done; goT = 0f; if (act == Act.SIT || act == Act.SLEEP || act == Act.IDLE || act == Act.LOOK) set(if (run) Act.RUN else Act.WALK) }
  fun set(a: Act) { if (act == Act.SIT && a != Act.SIT && a != Act.SLEEP) squash = max(squash, .3f); act = a; actT = 0f }
  /** Faces [toward] (-1 left, 1 right, 0 you, 2 away). */
  fun face(toward: Int) { viewGoal = when (toward) { -1 -> -PI.toFloat() / 2; 1 -> PI.toFloat() / 2; 2 -> PI.toFloat(); else -> 0f } }
  /** A jump: a short crouch first (anticipation, 9 frames), then up. [reach] puts both hands up over his head. */
  fun jump(up: Float = JUMP, reach: Boolean = false) { if (!grounded) return; crouchUp = up; reachUp = reach; set(Act.CROUCH) }
  // up is (upX, upY): 0.30 pushed the other way, into the floor, so he never left it
  private fun leap() { body.wake(); body.vx += upX * crouchUp; body.vy += upY * crouchUp; set(Act.JUMP); squash = -.5f; squashV = 0f; grounded = false }
  fun sit() { set(Act.SIT) }
  fun stomp() { set(Act.STOMP); stomps = 0 }
  fun yawn() { set(Act.YAWN) }
  fun freeze() { set(Act.FREEZE); face(0) }
  fun pat() { set(Act.PAT); pats = 0 }
  fun pick(b: DenBody) { carry = b; b.held = true; b.wake(); pickX = b.x; pickY = b.y; pickA = b.a; set(Act.PICK) }
  /** Walks to [x] in the room (upright), then does [done]. */
  fun goTo(x: Float, run: Boolean = false, done: (() -> Unit)? = null) = go(x - room.midX, run, done)
  fun drop() { val b = carry ?: return; carry = null; b.held = false; b.wake(); b.vx = body.vx; b.vy = body.vy }

  /** Where a carried thing is this frame: lifted from where it lay by his hands (the pick), then held over his head. */
  fun carryAt(c: DenBody): Pair<Float, Float> { val hx = headX + upX * c.radius * .6f; val hy = headY + upY * c.radius * .6f
    if (act != Act.PICK) return hx to hy
    val u = ((actT / .6f - .4f) / .6f).coerceIn(0f, 1f); val e = u * u * (3 - 2 * u)
    return (pickX + (hx - pickX) * e) to (pickY + (hy - pickY) * e) }
  val carryTurn get() = if (act == Act.PICK) pickA * (1 - (actT / .6f).coerceIn(0f, 1f)) + angle * (actT / .6f).coerceIn(0f, 1f) else angle

  /** One frame: [dt] seconds; gravity (gx, gy) in g on the screen; [calm] moves less. */
  fun step(dt: Float, t: Float, gx: Float, gy: Float, calm: Boolean) {
    actT += dt
    val g = hypot(gx, gy)
    // feet along gravity, once it clearly points somewhere; a big turn is a moment of alarm and a tumble
    val goal = if (calm) 0f else if (g > .38f) -atan2(gx, gy) else angle
    var d = goal - angle; d -= (2 * PI * floor((d + PI) / (2 * PI))).toFloat()
    if (abs(d) > 1.75f) { if (!turning) { turning = true; flips++; spin = sign(d) * 9f; set(Act.AIR); clear() } } else if (abs(d) < .9f) turning = false
    val k = if (grounded) 90f else 40f
    spin += (d * k - spin * (if (grounded) 16f else 5f)) * dt; angle += spin * dt
    if (abs(d) < .004f && abs(spin) < .03f) { angle = goal; spin = 0f }
    angle -= (2 * PI * floor((angle + PI) / (2 * PI))).toFloat()
    body.a = angle; body.update()
    val was = grounded
    grounded = room.world.contacts.values.any { c -> c.touching && c.n > 0 && (c.a === body || c.b === body) && ((if (c.a === body) 1f else -1f) * (c.nx * -upX + c.ny * -upY)) > .55f }
    body.friction = if (grounded && !turning) .04f else .9f
    // how fast he comes down, along his own down (0.30 measured the way up)
    val down = -(body.vx * upX + body.vy * upY)
    if (!grounded) { air += dt; fallSpeed = max(fallSpeed, down) } else air = 0f
    if (grounded && !was) { val s = fallSpeed; fallSpeed = 0f
      if (s > 30f) { landings += s; squash = max(squash, min(.7f, s / 200f)); squashV = 0f; for (e in sEar) e.v -= s / 30f }
      if (act == Act.AIR || act == Act.JUMP) set(Act.LAND) }
    if (!grounded && air > .12f && act !in listOf(Act.JUMP, Act.AIR, Act.TOSS)) set(Act.AIR)
    // walking: his speed along his floor is his own while he stands; it eases in and out
    val vAlong = body.vx * alongX + body.vy * alongY
    var want = 0f
    if (!goalX.isNaN() && grounded && !calm && act != Act.CROUCH) {
      val dx = goalX - along; val sp = if (hurry) RUN else WALK
      goT += dt
      if (goT > 1f) { stuck = if (abs(dx) > lastDx - .6f) 1f else 0f; lastDx = abs(dx); goT = 0f }
      if (abs(dx) < 1.2f || stuck >= 1f) { stuck = 0f; lastDx = 1e9f; goalX = Float.NaN; want = 0f; val a = arrive; arrive = null; set(Act.IDLE); if (a != null) a() else next() }
      else { val start = if (act == Act.WALK || act == Act.RUN) (actT / .2f).coerceIn(0f, 1f) else 0f
        want = sign(dx) * min(sp, abs(dx) * 5f + 4f) * (1 - (1 - start).pow(3)); face(if (dx > 0) 1 else -1)
        if (act != Act.WALK && act != Act.RUN && abs(view - viewGoal) < .4f) set(if (hurry) Act.RUN else Act.WALK) }
    }
    if (grounded) { val dv = (want - vAlong) * min(1f, dt * 14f); body.vx += alongX * dv; body.vy += alongY * dv; if (want != 0f) body.wake() }
    val moved = along - lastX; lastX = along
    if (act == Act.WALK || act == Act.RUN) stepPhase += abs(moved) / (if (act == Act.RUN) 20f else 12f)
    else stepPhase += (round(stepPhase * 2) / 2 - stepPhase) * min(1f, dt * 10f)
    turn(dt)
    when (act) {
      Act.CROUCH -> if (actT > .15f) { if (grounded) leap() else set(Act.AIR) }
      Act.LAND -> if (actT > .5f) { set(Act.IDLE); next() }
      Act.PICK -> if (actT > .6f) { set(Act.IDLE); next() }
      Act.STOMP -> if (actT > 1.5f) { set(Act.IDLE); next() }
      Act.YAWN -> if (actT > 2.2f) { set(Act.IDLE); next() }
      Act.FREEZE -> if (actT > 1.6f) { set(Act.IDLE); next() }
      Act.LOOK -> if (actT > 1.2f) { set(Act.IDLE); next() }
      Act.PUSH -> if (actT > 1.1f) { set(Act.IDLE); next() }
      Act.PAT -> { val p = ((actT - .14f) / .5f * 3f).toInt(); if (actT > .14f && p in 0..2 && p + 1 > pats) pats = p + 1; if (actT > .8f) { set(Act.IDLE); next() } }
      Act.IDLE -> if (plan.isNotEmpty() && goalX.isNaN() && grounded) next()
      else -> {}
    }
    squashV += (-squash * 260f - squashV * 22f) * dt; squash += squashV * dt
    val f = moodFace?.let { baseFace.toward(it, moodAmount) } ?: baseFace; f.arr().copyInto(face)
    if (autoBlink) { blink = if (t in blinkAt..blinkAt + .12f) 0f else 1f; if (t > blinkAt + .12f) blinkAt = t + 2.5f + rnd.nextFloat() * 3.5f }
    if (waveT >= 0f) { waveT += dt; if (waveT > 1.1f) waveT = -1f }
    rig(t, dt)
    feel(dt)
  }

  /** What his face is to show, from the app's touch and mood and what he is doing (DenFace.pick), stepped. */
  private fun feel(dt: Float) { val c = cue; val k = touchKind ?: (if (waveT >= 0f) "wave" else null)
    c.mood = when (k) { null -> moodName; "purr" -> "PURR"; "dizzy" -> "DIZZY"; "glad" -> "GLAD"; "lift" -> "LIFT"; else -> "POKED" }
    c.reaction = when (k) { "wave" -> "boop"; "lookup", "nuzzle" -> if (touchTop) "pat" else k; null -> ""; else -> k }
    c.age = if (touchKind == null) max(0f, waveT) + .2f else touchAge
    c.lean = temper; c.act = act.name; c.actT = actT; c.tumbling = turning; c.carrying = carry != null; c.sleeping = act == Act.SLEEP
    c.beat = room.beat; c.night = room.sky.phase == DenSky.Phase.NIGHT; c.scene = scene; c.den = denFace; c.pose = face
    fine.talk = if (moodName == "SPEAK") face[10] else if (moodName == "EAT") (if ((room.t * 3f) % 1f < .5f) .5f else 0f) else 0f
    fine.step(dt, c, face[0], face[1], drawView) }

  /** The turn as an eased move (motion v2, section 3.2): a cubic that starts from the speed he already has, a quarter
   *  turn in 14 frames, a half in 22; his feet step in place meanwhile. */
  private fun turn(dt: Float) {
    if (viewGoal != turnGoal) { var dd = viewGoal - view; dd -= (2 * PI * floor((dd + PI) / (2 * PI))).toFloat()
      turnGoal = viewGoal; turnFrom = view; turnVel = viewVel; turnD = dd; turnT = (6f + 8f * abs(dd) / (PI.toFloat() / 2)) / 60f; turnU = 0f }
    if (turnU < 1f) { turnU = min(1f, turnU + dt / turnT); val u = turnU
      view = turnFrom + turnVel * turnT * (u - 2 * u * u + u * u * u) + turnD * (3 * u * u - 2 * u * u * u)
      viewVel = (turnVel * turnT * (1 - 4 * u + 3 * u * u) + turnD * (6 * u - 6 * u * u)) / turnT
      if (turnU >= 1f) { view = turnFrom + turnD; viewVel = 0f } }
  }
  private val turningNow get() = turnU < 1f

  /** A hand's place for a body-frame aim (motion v2, section 1): [a] out from his middle, [h] above the shoulder (or
   *  on the floor), [f] forward. Writes the goal of hand [s] (0 his right, 1 his left) and its depth. */
  private fun aim(s: Int, a: Float, h: Float, f: Float, onFloor: Boolean = false, closed: Boolean = false, v: Float = view) {
    val sg = if (s == 0) -1f else 1f
    hu[s] = sg * a * cos(v) + f * sin(v); dp[s] = f * cos(v) - sg * a * sin(v)
    hv[s] = if (onFloor) 2.5f else base + 14f + h; fs[s] = closed }
  /** Hand [s] to a point in his own frame. */
  private fun at(s: Int, u: Float, v: Float, closed: Boolean = false, front: Float = 6f) { hu[s] = u; hv[s] = v; dp[s] = front; fs[s] = closed }
  private val hu = FloatArray(2); private val hv = FloatArray(2); private val dp = FloatArray(2); private val fs = BooleanArray(2)
  private var base = 2.5f
  /** A point in the room in his own frame (u across, v up from his root). */
  private fun own(x: Float, y: Float): Pair<Float, Float> { val dx = x - rootX; val dy = y - rootY
    return (dx * cos(angle) + dy * sin(angle)) to (-(-dx * sin(angle) + dy * cos(angle))) }

  /** Places the feet, legs, body, ears and hands for the move and the moment: goals for the springs. */
  private fun rig(t: Float, dt: Float) {
    val ph = stepPhase * 2 * PI.toFloat(); val fc = sin(view).let { if (abs(it) < .2f) 0f else sign(it) }
    var fa = -7f; var fb = 7f; var la = 0f; var lb = 0f; var lg = 1.5f; var r = 0f; var sit = 0f; var ln = 0f; var el = 0f; var er = 0f
    val sideOn = abs(sin(view))
    base = (FOOT_RY * 2 - 1.5f + sLegs.x) * (1 - sSit.x) + 2.5f * sSit.x + sRise.x
    // the hands at rest: standing, they hang at his sides, poking out where his body rounds; sitting, on the floor in front
    aim(0, 11.5f, -11f, 2f); aim(1, 11.5f, -11f, 2f)
    var cycle = false; var viewAdd = 0f
    when (act) {
      Act.WALK, Act.RUN -> { val run = act == Act.RUN; val stride = if (run) 6f else 4.5f; val lift = if (run) 4.5f else 2.5f; cycle = true
        fa = -2f * (1 - sideOn) * 3.5f + fc * stride * sin(ph); fb = 2f * (1 - sideOn) * 3.5f + fc * stride * sin(ph + PI.toFloat())
        la = max(0f, cos(ph)) * lift; lb = max(0f, -cos(ph)) * lift; lg = 2f + (if (run) 1.5f else .8f) * abs(sin(ph)); r = if (run) 1.2f * abs(sin(ph)) else 0f
        // a lean back as he sets off, then into the walk
        ln = if (actT < .1f) -fc * .05f else fc * (if (run) .12f else .05f); el = if (run) .4f else 0f; er = el
        // each hand swings opposite its own foot, a little late (3 frames of the cycle)
        val lag = (if (run) 2f / 20f else 3f / 36f) * 2 * PI.toFloat(); val sw = if (run) 5f else 3.5f
        val cA = sin(ph - lag); val cB = sin(ph + PI.toFloat() - lag)
        if (run) { aim(0, 9f, -6f + abs(cA), 2f - sw * cA, closed = true); aim(1, 9f, -6f + abs(cB), 2f - sw * cB, closed = true) }
        else { aim(0, 8f, -10f + abs(cA), 1f - sw * cA); aim(1, 8f, -10f + abs(cB), 1f - sw * cB) } }
      Act.SIT, Act.SLEEP -> { sit = 1f; fa = -8f; fb = 8f; lg = 0f; val a = if (act == Act.SLEEP) 4f else 5f; aim(0, a, 0f, 9f, onFloor = true); aim(1, a, 0f, 9f, onFloor = true) }
      Act.CROUCH -> { val u = (actT / .15f).coerceIn(0f, 1f); val e = 1 - (1 - u).pow(3); r = -2f * e; squash = max(squash, .5f * e); fa = -8f; fb = 8f
        if (reachUp) { aim(0, 6f, -8f, 2f); aim(1, 6f, -8f, 2f) } else { aim(0, 9f, -12f, -3f); aim(1, 9f, -12f, -3f) } }
      Act.JUMP, Act.AIR -> { fa = -5.5f; fb = 5.5f; la = 2.5f; lb = 2.5f; lg = if (turning) 3.5f + sin(t * 30) * 1.5f else 3f; el = .8f; er = .8f
        if (turning) { la = 2f + 2f * sin(t * 26); lb = 2f - 2f * sin(t * 26); aim(0, 14f, 2f + 4f * sin(t * 17), 0f); aim(1, 14f, 2f - 4f * sin(t * 17), 0f) }
        else if (reachUp) { aim(0, 4f, 18f, 2f); aim(1, 4f, 18f, 2f) }
        else if (act == Act.JUMP && actT < .07f) { aim(0, 7f, 10f, 2f); aim(1, 7f, 10f, 2f) }
        else { val down = body.vx * upX + body.vy * upY < -20f; if (down) { aim(0, 10f, -6f, 3f); aim(1, 10f, -6f, 3f) } else { aim(0, 13f, 2f, 0f); aim(1, 13f, 2f, 0f) } } }
      Act.LAND -> { lg = if (actT < .08f) .5f else 1.5f; fa = -8f; fb = 8f; aim(0, 10f, -13f, 3f); aim(1, 10f, -13f, 3f); if (actT > .25f) reachUp = false }
      Act.DANCE -> { val b = room.beat; val q = floor(b / 8f).toInt().mod(5); val u = b - floor(b)
        val hop = 1 - (2 * u - 1).pow(2); val two = if (floor(b).toInt() % 2 == 0) 1f else -1f
        when (q) {
          0 -> { r = 1.5f * hop; squash = .12f * (1 - hop); aim(0, 9f, -8f + 2f * hop, 3f); aim(1, 9f, -8f + 2f * hop, 3f) }            // bob on the beat
          1 -> { val s = two * 3f; fa = -7f + s; fb = 7f + s; la = if (two > 0) 2f * hop else 0f; lb = if (two < 0) 2f * hop else 0f; ln = two * .06f
            if (two > 0) { aim(1, 14f, -2f, 0f); aim(0, 9f, -9f, 2f) } else { aim(0, 14f, -2f, 0f); aim(1, 9f, -9f, 2f) } }             // side steps, the leading arm out
          2 -> { r = 5f * hop; lg = 1.5f + 2f * hop; la = 2f * hop; lb = 2f * hop; aim(0, 8f, -4f + 16f * hop, 0f); aim(1, 8f, -4f + 16f * hop, 0f) } // hops, arms up
          3 -> { viewAdd = .7f * sin(PI.toFloat() * b / 2); la = 1.5f * max(0f, sin(PI.toFloat() * b)); lb = 1.5f * max(0f, -sin(PI.toFloat() * b)); aim(0, 15f, 0f, 0f); aim(1, 15f, 0f, 0f) } // a twist, arms out
          else -> { el = hop; er = 1 - hop; r = hop; ln = two * .05f; aim(0, 10f, -6f, 3 * sin(PI.toFloat() * b / 4 - .6f)); aim(1, 10f, -6f, -3 * sin(PI.toFloat() * b / 4 - .6f)) } } // ear wiggle and sway
      }
      Act.STOMP -> { val k = (actT * 4.5f).toInt(); val u = (actT * 4.5f) % 1f; if (k < 4) { if (k % 2 == 0) la = 4f * sin(u * PI.toFloat()) else lb = 4f * sin(u * PI.toFloat()) }
        if (k != stomps && k in 1..4) { stomps = k; room.thud(rootX, rootY, .5f); squash = max(squash, .2f) }; el = -.6f; er = -.6f
        // fists down, up with the raised foot, slammed down with the stomp
        val up = if (k < 4) sin(u * PI.toFloat()) else 0f; aim(0, 9f, -11f - 2f + 6f * up, 1f, closed = true); aim(1, 9f, -11f - 2f + 6f * up, 1f, closed = true) }
      Act.YAWN -> { val u = (actT / 2.2f).coerceIn(0f, 1f); r = 1.5f * sin(u * PI.toFloat()); el = -.4f * sin(u * PI.toFloat()); er = el
        if (u < .3f) { aim(0, 8f, 16f, 0f); aim(1, 8f, 16f, 0f) } else if (u < .75f) { aim(0, 8f, 16f, 0f); at(1, 6f, base + 9f, front = 10f) } }
      Act.PICK -> { val u = actT / .6f; sit = .35f * sin(min(1f, u * 1.6f) * PI.toFloat()); lg = 1f
        val c = carry; if (c != null) { val (x, y) = carryAt(c); val (cu, cv) = own(x, y); val rr = c.radius * .8f + 2f
          at(0, cu - rr, cv, closed = u in .25f..1f, front = 6f); at(1, cu + rr, cv, closed = u in .25f..1f, front = 6f) } }
      Act.FREEZE -> { el = .9f; er = .9f; r = if (actT < .12f) 1.5f else 0f
        if (actT > .6f) { aim(0, 8f, -10f, -5f); aim(1, 8f, -10f, -5f) } else if (carry == null) { for (s in 0..1) { hu[s] = sHand[s * 2].x; hv[s] = sHand[s * 2 + 1].x } } }
      Act.PUSH -> { ln = fc * .16f; fa = -6f - fc * 2f; fb = 6f - fc * 2f; la = max(0f, sin(actT * 9f)) * 1.5f; lb = max(0f, -sin(actT * 9f)) * 1.5f
        val stroke = 1.5f * max(0f, sin(actT * 9f)); aim(0, 3f, -4f, 13f + stroke); aim(1, 3f, -4f, 13f + stroke) }
      Act.PAT -> { val p = ((actT - .14f) / .5f * 3f); val dip = if (actT > .14f && p < 3f) { val w = p - floor(p); if (w < .3f) 2f * (w / .3f) else 2f * (1 - (w - .3f) / .7f) } else 0f
        if (!reachX.isNaN()) { val (u, v) = own(reachX, reachY); val near = if (u >= 0) 1 else 0; at(near, u.coerceIn(-REACH, REACH), v - dip, front = 8f) } else aim(1, 14f, 4f - dip, 6f) }
      Act.IDLE, Act.LOOK -> { r = 0f
        if (crossed) { val wag = actT > .55f && actT < 1f
          aim(0, -2f, -6f, 7f, closed = true); if (wag) aim(1, 7f, -2f + 1.5f * sin((actT - .55f) * 2 * PI.toFloat() / .15f), 9f) else aim(1, -2f, -5f, 8f, closed = true) } }
      Act.TOSS -> { el = .5f; er = .5f; lg = 2.5f }
    }
    // carrying: both hands on the thing's sides over his head; no arm swing
    carry?.let { c -> if (act != Act.PICK) { val (x, y) = carryAt(c); val (cu, cv) = own(x, y); val rr = c.radius * .8f + 2f; at(0, cu - rr, cv, front = 6f); at(1, cu + rr, cv, front = 6f) } }
    // placing a stone, opening a thing: the near hand reaches for it
    if (!reachX.isNaN() && act != Act.PAT && carry == null) { val (u, v) = own(reachX, reachY); val near = if (u >= 0) 1 else 0; at(near, u, v, front = 8f); at(1 - near, hu[1 - near] * .6f, hv[1 - near] + 6f, front = 4f) }
    // a touch: the move that goes with the face the app shows (motion v2, section 5)
    earDown = 0f; val tv = touchMove(t); if (tv != null) { r += tv[0]; ln += tv[1]; viewAdd += tv[2]; el -= earDown; er -= earDown }
    // a finger resting on the box: he looks round toward it and his near hand reaches for it when it is close
    if (!fingerX.isNaN() && touchKind == null && carry == null && (act == Act.IDLE || act == Act.SIT || act == Act.LOOK)) { val (u, v) = own(fingerX, fingerY)
      viewAdd += (u / 30f).coerceIn(-.5f, .5f); if (hypot(u - sign(u) * SHOULDER, v - base - 14f) < 20f) at(if (u >= 0) 1 else 0, u, v, front = 8f) }
    // side on, the feet line up along his facing; front on they stand apart
    if (act != Act.WALK && act != Act.RUN && act != Act.DANCE) { val c = 1 - sideOn * .75f; fa *= c; fb *= c; if (sideOn > .5f) { fa += fc * 1.5f; fb += fc * 1.5f } }
    // a turn on the spot: the feet step in place, one then the other
    if (turningNow && !cycle && grounded && act != Act.SIT && act != Act.SLEEP) { val s = sin(2 * PI.toFloat() * turnU); la = max(la, max(0f, s)); lb = max(lb, max(0f, -s)) }
    // the springs (motion v2, section 3.1), on a fixed small step; cycles (walking) bypass them, blended in and out
    walkW += ((if (cycle) 1f else 0f) - walkW) * min(1f, dt * (if (cycle) 7.5f else 6f))
    sFoot[0].goal = fa; sFoot[2].goal = fb; sFoot[1].goal = la; sFoot[3].goal = lb
    sLegs.goal = lg; sRise.goal = r; sSit.goal = sit; sLean.goal = ln; sEar[0].goal = el; sEar[1].goal = er; sViewAdd.goal = viewAdd
    for (s in 0..1) { var u = hu[s]; var v = hv[s]
      // a reach is as long as an arm: past it the hand stops on the line to the shoulder
      val su = (if (s == 0) -SHOULDER else SHOULDER) * cos(view); val sv = base + 14f; val dl = hypot(u - su, v - sv)
      if (dl > REACH) { u = su + (u - su) / dl * REACH; v = sv + (v - sv) / dl * REACH }
      sHand[s * 2].goal = u; sHand[s * 2 + 1].goal = max(2.5f, v); fist[s] = fs[s]; depth[s] += (dp[s] - depth[s]) * min(1f, dt * 20f) }
    val n = max(1, ceil(dt * 120f).toInt()); val h = dt / n
    repeat(n) { sRise.step(h); sLegs.step(h); sSit.step(h); sLean.step(h); sViewAdd.step(h); for (sp in sFoot) sp.step(h); for (sp in sHand) sp.step(h); for (sp in sEar) sp.step(h) }
    sSit.x = sSit.x.coerceIn(0f, 1f)
    for (e in sEar) e.x = e.x.coerceIn(-.6f, 1f)
    for (q in 0..3) foot[q] = sFoot[q].x + ((if (q == 0) fa else if (q == 2) fb else if (q == 1) la else lb) - sFoot[q].x) * walkW
    legs = sLegs.x; rise = sRise.x; sitting = sSit.x; lean = sLean.x; earL = sEar[0].x; earR = sEar[1].x
    for (q in 0..3) hand[q] = sHand[q].x
    asleep = act == Act.SLEEP
  }

  /** The body's share of a touch: added lift, lean and turn, and the hands' aims (motion v2, section 5). */
  private fun touchMove(t: Float): FloatArray? {
    // his own hello wave goes on whatever the app hands over meanwhile, unless a touch comes
    val k = touchKind ?: (if (waveT >= 0f) "wave" else return null); val q = if (touchKind == null) waveT else touchAge; val side = if (touchKind == null) 1f else touchSide
    if (carry != null || act in listOf(Act.JUMP, Act.AIR, Act.TOSS, Act.PICK, Act.PUSH, Act.CROUCH, Act.STOMP)) return null
    var r = 0f; var ln = 0f; var va = 0f
    fun kick(s: Float) { if (!kicked) { kicked = true; squash = max(squash, s); squashV = 0f } }
    fun hop(up: Float, sideways: Float = 0f) { if (!kicked && grounded && !room.calm && room.t - hopAt > .4f && up > 0f) { kicked = true; hopAt = room.t; body.wake(); body.vx += upX * up; body.vy += upY * up; body.vx += alongX * sideways; body.vy += alongY * sideways } }
    val sitOn = act == Act.SIT || act == Act.SLEEP
    when (k) {
      "wave", "wink", "boop" -> { kick(.2f); ln = -.04f * side
        // the hand on the side you touched comes up and waves back at you, twice
        val s = if (side < 0) 0 else 1; val u = (q - .05f).coerceAtLeast(0f)
        // up beside his ear, then two wags side to side (easing up over the first 8 frames)
        if (u < 1f) { val up = min(1f, u / .13f).let { 1 - (1 - it).pow(3) }; val wag = if (u > .13f) 2.5f * sin((u - .13f) * 2 * PI.toFloat() / .3f) else 0f
          aim(s, 11.5f + (5.5f + wag) * up, -11f + (23f + .5f * abs(wag)) * up, 2f); ln += -.03f * side }
        else if (k == "boop" && q < 1.3f) { aim(0, 4f, -6f, 6f); aim(1, 4f, -6f, 6f) } }
      "giggle" -> { if (((q * 10).toInt()) % 2 == 0) squash = max(squash, .17f); r = .9f * abs(sin(q * 21f)); aim(0, 3f, -7f, 7f); aim(1, 3f, -7f, 7f) }
      "wince" -> { kick(.17f); ln = -.07f * side; val s = if (side < 0) 0 else 1
        at(s, side * 11f, base + 12f + 2f * (if (q > .75f) sin(q * 2 * PI.toFloat() / .17f) else 0f), front = 8f); aim(1 - s, 13f, -6f, 0f) }
      "dodge" -> { hop(60f, -side * 45f); if (q < 1.1f) { aim(0, 13f, -2f, 0f); aim(1, 13f, -2f, 0f) } }
      "peek" -> { if (q < .7f) { aim(0, 3f, 4f, 9f); aim(1, 3f, 4f, 9f) } else if (q < 1.4f) { val s = if (side < 0) 0 else 1; aim(1 - s, 3f, 4f, 9f); aim(s, 8f, 4f, 9f) } else if (q < 1.7f) { aim(0, 12f, -4f, 0f); aim(1, 12f, -4f, 0f) } }
      "sneeze" -> { if (q < .75f) { ln = -.06f; r = 1f; aim(1, 2f, -3f, 10f) } else if (q < 1f) { ln = .1f; kick(.5f); aim(0, 2f, -3f, 10f); aim(1, 2f, -3f, 10f) } else if (q < 1.8f) { ln = .04f * sin(q * 20f); aim(1, 2f + sin(q * 30f), -3f, 10f) } }
      "yes" -> { val nod = max(0f, sin(q * 2 * PI.toFloat() / .47f)); r = -nod; ln = .04f * nod; aim(0, 3f, -7f, 7f); aim(1, 3f, -7f, 7f) }
      "lookup", "nuzzle" -> if (touchTop) { // a pat on the top of his head: he rubs it
          val u = q - .13f; if (u < 1.4f) { aim(1, 3f + (if (u > 0f) 2.5f * sin(u * 2 * PI.toFloat() / .2f) else 0f), 19.5f, 2f); if (u > 0f) squash = max(squash, .17f) } }
        else if (k == "lookup") { r = if (q > .33f) 1f else 0f; ln = -.05f; aim(1, 4f, 8f, 9f) }
        else { ln = .12f * side; va = .2f * side; val s = if (side < 0) 0 else 1; aim(s, 14f, -2f, 6f); aim(1 - s, 3f, -7f, 7f) }
      "hop" -> { if (grounded && q < 1.2f && act != Act.AIR) { kicked = false; hop(110f) }; aim(0, 10f, 8f, 0f); aim(1, 10f, 8f, 0f) }
      "yawn" -> { val u = (q / 2f).coerceIn(0f, 1f); if (u < .3f) { aim(0, 8f, 16f, 0f); aim(1, 8f, 16f, 0f) } else if (u < .8f) { aim(0, 8f, 16f, 0f); at(1, 6f, base + 9f, front = 10f) } }
      "grumble" -> { va = -.35f * side; ln = 0f; aim(0, -2f, -6f, 7f, closed = true); aim(1, 7f, -2f + 1.5f * sin(q * 2 * PI.toFloat() / .27f), 9f) }
      "oneeye" -> { kick(.17f); if (q < 1f) { aim(1, 3f + sin(q * 2 * PI.toFloat() / .17f), 4f, 9f) } }
      "startle", "lift" -> { hop(if (sitOn) 0f else 80f); kick(.1f); if (q < .4f) { aim(0, 14f, 4f, 0f); aim(1, 14f, 4f, 0f) } else if (q < 1f) { aim(0, 4f, -5f, 6f); aim(1, 4f, -5f, 6f) } }
      "purr" -> { if (sitOn) { val u = (t * 3f) % 1f; at(0, -3f, 5f + (if (u < .5f) 1f else 0f), front = 8f); at(1, 3f, 5f + (if (u >= .5f) 1f else 0f), front = 8f) }
        else { aim(0, 3f, -7f + (if ((t * 3f) % 1f < .5f) 1f else 0f), 7f); aim(1, 3f, -7f + (if ((t * 3f) % 1f >= .5f) 1f else 0f), 7f) }
        squash = max(squash, .17f); ln = .04f * sin(t * 1.9f); earDown = .5f }
      "dizzy" -> { val sway = sin(t * 4f); ln = .08f * sway; aim(0, 11.5f + 3f * sway, -11f + 2f * sin(t * 7f), 2f); aim(1, 11.5f - 3f * sway, -11f + 2f * cos(t * 7f), 2f) }
      "glad" -> { r = -abs(sin(t * 4.2f)) * .7f; aim(0, 12f, 10f, 0f); aim(1, 12f, 10f, 0f) }
    }
    return floatArrayOf(r, ln, va) }

  // ---- drawing (at whole lights: motion v2, section 4)

  private val snRX = DenSnap(); private val snRY = DenSnap(); private val snBase = DenSnap(); private val snW = DenSnap(); private val snSq = DenSnap()
  private val snFoot = Array(4) { DenSnap() }; private val snHand = Array(4) { DenSnap() }; private val snEye = Array(2) { DenSnap() }; private val snEyeW = Array(2) { DenSnap() }
  private val snEar = Array(2) { DenSnap() }; private val snMouth = DenSnap(); private val snFaceX = DenSnap(); private val snFaceY = DenSnap()
  // this frame's whole-light values
  private var qBase = 0f; private var qHw = HW_FRONT; private var qBodyH = BODY_H; private var qLevel = 0; private var qEarL = 0f; private var qEarR = 0f
  private val qFoot = FloatArray(4); private val qHand = FloatArray(4); private var qMouth = 0f; private var qFx = 0f; private var qFy = 0f
  private var lastDraw = -1f

  /** Works out every part's whole light for this frame, with hysteresis, from the rig's channels. */
  private fun quantise(t: Float) {
    val dt = if (lastDraw < 0) 0f else (t - lastDraw).coerceIn(0f, .1f); lastDraw = t
    // squash: whole-light steps only; the breath is one light at the top, in and out
    val breath = if (act == Act.IDLE || act == Act.SIT || act == Act.LOOK || act == Act.SLEEP) -.09f * (1 + sin(t * (if (act == Act.SLEEP) 1.3f else 2.1f))) else 0f
    qLevel = snSq.of((squash.coerceIn(-.5f, .85f) + breath) * 6f, dt).toInt().coerceIn(-3, 5)
    qBodyH = BODY_H - qLevel
    val hwTurn = HW_FRONT - (HW_FRONT - HW_SIDE) * abs(sinV)
    qHw = snW.of(2 * hwTurn + WIDEN[qLevel + 3], dt) / 2f
    qBase = snBase.of((FOOT_RY * 2 - 1.5f + legs) * (1 - sitting) + 2.5f * sitting + rise, dt)
    for (q in 0..3) qFoot[q] = snFoot[q].of(foot[q], dt)
    for (q in 0..3) qHand[q] = snHand[q].of(hand[q], dt)
    qEarL = snEar[0].of(earL * 2f, dt) / 2f; qEarR = snEar[1].of(earR * 2f, dt) / 2f
    qFx = snFaceX.of(face[17] * .5f, dt); qFy = snFaceY.of(-face[18] * .5f, dt)
    qMouth = snMouth.of(9f * sinV + face[11] * .5f + qFx, dt)
    for (q in 0..1) { eyeX[q] = snEye[q].of(eyeX[q] + qFx, dt); eyeW[q] = max(2f, snEyeW[q].of(eyeW[q], dt)) }
  }

  /** What part of him is at (u, v): u across (right positive), v up from his floor, both in lights, in his own turned
   *  frame. 0 nothing, 1 body, 2 eye white, 3 eye's lit lower edge, 4 smile, 5 mouth inside, 6 toe, 7 brow, 8 a foot's
   *  top edge. */
  private fun part(u: Float, v: Float): Int {
    val bodyBase = qBase
    for (q in 0..1) { val fx = qFoot[q * 2]; val ry = FOOT_RY + 1.3f * sitting; val fy = ry + qFoot[q * 2 + 1] * (1 - sitting)
      val du = (u - fx) / (FOOT_RX + .5f * sitting); val dvv = (v - fy) / ry; val d = du * du + dvv * dvv
      // sitting, the feet lie behind his paws: no rim of their own, so the floor shows two paws as in the picture
      if (d <= 1f) return when { dvv > .45f && d > .5f -> if (sitting > .5f) 1 else 8; else -> 1 } }
    if (legs > .3f && sitting < .5f) for (q in 0..1) { val hx = (if (q == 0) -5f else 5f) * (1 - abs(sinV) * .6f); val fx = qFoot[q * 2]
      val top = bodyBase + 1f; val bot = FOOT_RY + qFoot[q * 2 + 1]
      if (v in bot..top) { val k = (v - bot) / max(.1f, top - bot); val cx = fx + (hx - fx) * k; if (abs(u - cx) <= 2.3f) return 1 } }
    // the body, as the reference draws him: a loaf with straight sides, a flat head between two wide ears at its
    // corners, leaning (a whole-light shift per row) and squashed in whole lights
    val yr = v - bodyBase
    if (yr < -1f) return 0
    val y = yr * BODY_H / qBodyH
    val shear = (lean * yr).roundToInt()
    val uu = (u - shear) * HW_FRONT / qHw
    val bottomRound = if (y < 2.5f) (2.5f - y).pow(2) * .45f else 0f
    val shoulder = BODY_H - 6f
    if (y <= shoulder) return if (abs(uu) <= HW_FRONT - bottomRound) 1 else 0
    if (y > BODY_H + EARS + 2f) return 0
    // the ears (0.32, Aphrodite's face sheet): his sides run straight up into them, then a clean stair of one light a
    // row to a one-light point; the inner edge drops a light every two rows to his flat head, a wide notch between
    val turn = sinV; val side = if (uu < 0f) -1f else 1f; val flick = if (side < 0f) qEarL else qEarR
    val tip = BODY_H + EARS + (flick * 2f).roundToInt() / 2f - (if (turn * side < 0f) (abs(turn) * 3f).roundToInt() / 2f else 0f)
    val a = abs(uu) + side * (flick * (y - BODY_H).coerceAtLeast(0f) * .35f).roundToInt()
    if (y <= BODY_H) return if (a <= HW_FRONT) 1 else 0
    val outer = min(HW_FRONT, 8.5f + (tip - y)); val inner = 7.5f - (tip - y) * .5f
    if (y <= tip && a <= outer && a >= inner) return 1
    return 0 }

  /** The arms and hands at (u, v): 10 an arm, 11 a hand, 12 a hand's lit top edge; [front] only those in front of him. */
  private fun limb(u: Float, v: Float, front: Boolean): Int {
    val iu = floor(u).toInt(); val iv = floor(v).toInt()
    // the far hand first, so the near one is drawn over it
    val order = if (depth[0] >= depth[1]) intArrayOf(0, 1) else intArrayOf(1, 0)
    var got = 0
    for (s in order) { if ((depth[s] > 3f) != front) continue
      val hx = qHand[s * 2].toInt(); val hy = qHand[s * 2 + 1].toInt()
      val m = if (fist[s]) FIST else OPEN; val mw = m[0].length; val mh = m.size
      val c = iu - hx + mw / 2; val r = hy + mh / 2 - iv
      if (r in 0 until mh && c in 0 until mw && m[r][c] == '#') { val top = r == 0 || r == 1 && (c == 0 || c == mw - 1) || r > 0 && m[r - 1][c] != '#'
        return if (top && depth[s] > -3f && (s == order[0] || abs(depth[0] - depth[1]) < 2f)) 12 else 11 }
      // the arm: a short stub from the shoulder to the hand, 3 lights thick
      if (got == 0) { val su = (if (s == 0) -SHOULDER else SHOULDER) * cos(view); val sv = qBase + 14f
        val ax = qHand[s * 2] + .5f - su; val ay = qHand[s * 2 + 1] + .5f - sv; val l2 = max(1e-3f, ax * ax + ay * ay)
        val k2 = (((u - su) * ax + (v - sv) * ay) / l2).coerceIn(0f, 1f); if (hypot(u - su - ax * k2, v - sv - ay * k2) <= 1.3f) got = 10 } }
    return got }

  private var lab = IntArray(0)
  private val eyeX = FloatArray(2); private val eyeW = FloatArray(2); private val eyeOn = BooleanArray(2); private val browX = FloatArray(2)
  private var sinV = 0f; private var cosV = 1f
  private val drawView get() = view + sViewAdd.x
  private fun eyes() { val v = face; val dv = drawView; sinV = sin(dv); cosV = cos(dv)
    for (q in 0..1) { val off = if (q == 0) -.55f else .55f; val turned = dv + off; val c = cos(turned)
      eyeOn[q] = c >= .12f; eyeX[q] = 9.5f * sin(turned) + v[0] * .55f; eyeW[q] = max(2.6f, 5f * (v[4] / 2.4f) * c); browX[q] = 9.5f * sin(turned) + v[0] * .4f } }
  /** Draws him into [p]: lit from (lx, ly) when [lit], for his rim light. */
  fun draw(p: DenPicture, lx: Float, ly: Float, lit: Boolean) {
    val ca = cos(angle); val sa = sin(angle)
    // upright, the whole of him is drawn from a root snapped to whole lights, so he moves in clean steps; turning, as is
    val square = abs(angle) < .02f
    val ox = if (square) snRX.of(rootX, 1 / 60f) else rootX; val oy = if (square) snRY.of(rootY, 1 / 60f) else rootY
    val cs = if (square) 1f else ca; val sn = if (square) 0f else sa
    val reach = 34; val mx = ox + upX * 20f; val my = oy + upY * 20f
    val x0 = (mx - reach).toInt(); val y0 = (my - reach).toInt(); val n = reach * 2
    if (lab.size != n * n) lab = IntArray(n * n)
    eyes(); quantise(room.t)
    for (jj in 0 until n) for (ii in 0 until n) { val dx = x0 + ii + .5f - ox; val dy = y0 + jj + .5f - oy
      val u = dx * cs + dy * sn; val v = -(-dx * sn + dy * cs)
      var l = limb(u, v, true); if (l == 0) { l = part(u, v); if (l == 0) l = limb(u, v, false) }
      lab[jj * n + ii] = l }
    val ddx = lx - ox; val ddy = ly - (oy + upY * 20f); val dl = hypot(ddx, ddy).coerceAtLeast(1f)
    val nx = if (ddx / dl > .3f) 1 else if (ddx / dl < -.3f) -1 else 0; val ny = if (ddy / dl > .3f) 1 else if (ddy / dl < -.3f) -1 else 0
    fun empty(a: Int, b: Int) = a !in 0 until n || b !in 0 until n || lab[b * n + a] == 0
    for (jj in 0 until n) for (ii in 0 until n) { val l = lab[jj * n + ii]; if (l == 0) continue
      val i = x0 + ii; val j = y0 + jj
      val c = when (l) {
        2 -> DenMat.C; 3 -> DenMat.Y; 4 -> DenMat.L; 5 -> DenMat.D; 6 -> DenMat.A; 7 -> DenMat.D; 8, 12 -> if (lit) DenMat.L else DenMat.D
        10, 11 -> DenMat.K
        else -> if (lit && ((nx != 0 && empty(ii + nx, jj)) || (ny != 0 && empty(ii, jj + ny)))) DenMat.L else DenMat.K }
      p.put(i, j, c, DenRoom.LAYER_PIP) }
    // his face, in half-lights over his body (0.32): cell (0, 0) just right of his middle on his eyes' middle row, 20
    // lights up his body (squashed with it), moved by the lean and LightFace's face offset; only on his body's lights
    if (fine.compose(drawView)) {
      val u0 = (lean * 20f * qBodyH / BODY_H).roundToInt() + qFx; val v0 = ((qBase + 20f * qBodyH / BODY_H + qFy) * 2f).roundToInt() / 2f
      // (on his body, and on an arm's stub too: black on black, it would only cut his cheeks; his hands still hide it)
      for (jj in 0 until n) for (ii in 0 until n) { val l = lab[jj * n + ii]; if (l != 1 && l != 10) continue
        for (b in 0..1) for (a in 0..1) { val dx = x0 + ii + (a + .5f) / 2f - ox; val dy = y0 + jj + (b + .5f) / 2f - oy
          val u = dx * cs + dy * sn; val v = -(-dx * sn + dy * cs)
          val c = fine.at(floor((u - u0) * 2f).toInt(), floor((v0 - v) * 2f).toInt()); if (c >= 0) p.fine(2 * (x0 + ii) + a, 2 * (y0 + jj) + b, c) } } }
    if (asleep) zed(p)
  }

  private fun zed(p: DenPicture) { val t = room.t
    for (k in 0..1) { val ph = (t * .3f + k * .5f) % 1f; if (ph > .85f) continue
      val hx = rootX + upX * (BODY_H + 12f + ph * 14f) + alongX * (9f + ph * 5f + k * 2f); val hy = rootY + upY * (BODY_H + 12f + ph * 14f) + alongY * (9f + ph * 5f)
      val s = 2 + k; val x0 = hx.roundToInt(); val y0 = hy.roundToInt()
      for (b in 0..s) for (a in 0..s) if (b == 0 || b == s || a == s - b) p.put(x0 + a, y0 + b, DenPal.CREAM, DenRoom.LAYER_THING) } }

  /** Everything of him that shows, as whole lights (the room's \"did the picture change\" key). */
  fun key(): Long { var h = 7L; fun mix(v: Int) { h = h * 31 + v }
    mix(snRX.q.toInt()); mix(snRY.q.toInt()); mix((angle * 40).roundToInt()); mix((drawView * 20).roundToInt()); mix(qLevel); mix(qBase.toInt()); mix((sitting * 8).roundToInt())
    for (v in qFoot) mix(v.toInt()); for (v in qHand) mix(v.toInt()); mix(if (fist[0]) 1 else 0); mix(if (fist[1]) 1 else 0); mix((depth[0] / 3).toInt()); mix((depth[1] / 3).toInt())
    mix((qEarL * 2).toInt()); mix((qEarR * 2).toInt()); mix((lean * 30).roundToInt()); mix(fine.key())
    mix(act.ordinal); mix(if (asleep) (room.t * 3).toInt() else 0); mix((body.x * 2).roundToInt()); mix((body.y * 2).roundToInt()); mix((rise * 2).roundToInt()); mix((legs * 2).roundToInt())
    for (v in hand) mix((v * 2).roundToInt()); mix((squash * 20).roundToInt())
    return h }

  /** The top of his head, where a carried thing sits (world lights). */
  val headX get() = rootX + upX * (BODY_H + 8f + rise); val headY get() = rootY + upY * (BODY_H + 8f + rise)
  /** Where his hands are in the room (world lights): his right (0) or left (1). */
  fun handX(s: Int) = rootX + alongX * hand[s * 2] + upX * hand[s * 2 + 1]
  fun handY(s: Int) = rootY + alongY * hand[s * 2] + upY * hand[s * 2 + 1]
  /** Is (x, y) on him (a finger)? */
  fun hit(x: Float, y: Float): Boolean { val dx = x - rootX; val dy = y - rootY; val u = dx * cos(angle) + dy * sin(angle); val v = -(-dx * sin(angle) + dy * cos(angle)); return abs(u) < 17f && v in -2f..(BODY_H + EARS + 10f) }
  /** A finger at (x, y) on him, as a place on his face (-1..1 each way, Heart.kt's zones: the eyes at y -.55..12 and x
   *  about .37, the mouth below, the top of his head under -.55), whichever way he is turned. */
  fun onFace(x: Float, y: Float): Pair<Float, Float> { val fx = rootX + upX * 20f; val fy = rootY + upY * 20f
    val dx = x - fx; val dy = y - fy; val u = dx * cos(angle) + dy * sin(angle); val v = -dx * sin(angle) + dy * cos(angle)
    return (u / 16f) to (v / 14f) }
}
