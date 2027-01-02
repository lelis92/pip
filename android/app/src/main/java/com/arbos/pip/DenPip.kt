package com.arbos.pip

import kotlin.math.*
import kotlin.random.Random

/**
 * Pip in his den, as the reference draws him: small and black, two ear points, two tall cream eyes (their lower edge
 * catching the lamp), a tiny smile, and stubby legs and feet. He is a rig, not a flip-book: a body whose width, ears
 * and face turn with his [view] (front, three-quarter, side, back, and round again), two short legs and two round feet
 * placed by each move, squash and stretch, and a lean. Every frame is drawn from those numbers at whole lights, so he
 * turns smoothly and stays crisp. His face is LightFace's (the app's own expression numbers, Pose.kt): every reaction,
 * mood and scene he has shows on it.
 *
 * In the room he is a body under the same physics as everything else (DenPhysics.kt): he stands on whichever side
 * gravity holds him to, turns his feet toward it, tumbles when the phone turns over, lands with a squash and gets up.
 * What he does comes from [act]: idle, sit, walk, run, jump, dance, carry, toss, stomp, yawn, sleep, freeze.
 */
class DenPip(val room: DenRoom, seed: Int = 5) : Tumble {
  companion object {
    /** His body, from its base to the top of his head (between the ears), in lights; his ears stand 5 above it. */
    const val BODY_H = 31f; const val EARS = 6f
    /** Half his body's width, front on and side on. */
    const val HW_FRONT = 13.5f; const val HW_SIDE = 10.5f
    const val FOOT_RX = 6f; const val FOOT_RY = 3.2f
    /** Walking and running speed along the floor, lights a second; the jump's take-off speed. */
    const val WALK = 20f; const val RUN = 46f; const val JUMP = 150f
    /** His physics: an oval hull 12 by 19 around his middle. */
    const val HULL_RX = 12f; const val HULL_RY = 21f
  }
  private val rnd = Random(seed)
  val body = DenBody(listOf(DenPoly.oval(HULL_RX, HULL_RY, 12)), 1.6f, .9f, .02f, "pip").apply { lockTurn(true); drag = .4f; tag = "pip" }

  // ---- what the rig shows this frame
  /** Which way he faces: 0 toward you, pi/2 to his left (to the right of the screen), pi away, -pi/2 to the right. */
  var view = 0f; private var viewGoal = 0f
  override var squash = 0f; private var squashV = 0f
  var lean = 0f
  /** His turn in the room: 0 upright; follows gravity so his feet point along it. */
  override var angle = 0f; private var spin = 0f
  /** Each foot's place (x along his floor, lift above it) and his legs' length; his body's lift. */
  val foot = floatArrayOf(-7f, 0f, 7f, 0f); var legs = 0f; var rise = 0f; var sitting = 0f
  var earL = 0f; var earR = 0f
  /** The face: LightFace's numbers (Pose order) and blink; [mood] an extra face the den lays over it (annoyed, yawn). */
  val face = Pose().arr(); var blink = 1f
  /** The face the app gives him (LightFace's, with every mood and reaction), and the den's own over it (cross, caught). */
  var baseFace = Pose()
  var moodFace: Pose? = null; var moodAmount = 1f
  /** He blinks by himself when the app does not drive his eyes (the computer demos). */
  var autoBlink = false; private var blinkAt = 3f
  /** What he carries on his head, if anything. */
  var carry: DenBody? = null
  /** Small things drawn with him: zeds while asleep. */
  var asleep = false

  // ---- what he is doing
  enum class Act { IDLE, SIT, WALK, RUN, JUMP, AIR, LAND, DANCE, STOMP, YAWN, SLEEP, FREEZE, PICK, TOSS, PUSH, LOOK }
  var act = Act.SIT; private set
  private var actT = 0f
  /** Where he is walking to along his floor (lights), and what happens there. */
  private var goalX = Float.NaN; private var arrive: (() -> Unit)? = null; private var hurry = false
  private var plan = ArrayDeque<() -> Unit>()
  private var goT = 0f; private var stuck = 0f; private var lastDx = 1e9f
  private var stepPhase = 0f; private var lastX = 0f; private var stomps = 0
  var grounded = false; private set; private var air = 0f; private var fallSpeed = 0f
  /** Landings since last read (speed in lights a second): the room makes his bump and knock. */
  val landings = ArrayList<Float>()
  /** A big turn of the phone (over ~100 degrees) started: his moment of alarm (LightFace shows it, the room plays wow). */
  var flips = 0; private set
  override var turning = false; private set
  /** Speed in face units a second, for LightFace's breath in flight. */
  override val speed get() = hypot(body.vx, body.vy) / 2.2f
  val busy get() = plan.isNotEmpty() || !goalX.isNaN() || act in listOf(Act.JUMP, Act.AIR, Act.PICK, Act.TOSS, Act.STOMP, Act.YAWN, Act.FREEZE, Act.PUSH)

  // his own frame: "up" for him, and along his floor
  val upX get() = sin(angle); val upY get() = -cos(angle)
  val alongX get() = cos(angle); val alongY get() = sin(angle)
  /** Where his feet are (the root of the rig): his body's centre less his hull's half-height along his up. */
  val rootX get() = body.x - upX * HULL_RY; val rootY get() = body.y - upY * HULL_RY
  /** His position along his floor (lights from the room's middle, positive to the right when upright). */
  val along get() = (body.x - room.midX) * alongX + (body.y - room.midY) * alongY

  fun place(x: Float) { body.place(x, room.floorY - HULL_RY); angle = 0f; lastX = x }

  // ---- the plan: small steps one after another
  fun clear() { plan.clear(); goalX = Float.NaN; arrive = null; if (act !in listOf(Act.AIR, Act.LAND)) set(Act.IDLE) }
  fun then(step: () -> Unit) { plan.addLast(step) }
  private fun next() { if (plan.isNotEmpty()) plan.removeFirst()() }
  /** Walks (or runs) to [x] on the floor, then does [done]. */
  fun go(x: Float, run: Boolean = false, done: (() -> Unit)? = null) { goalX = x; hurry = run; arrive = done; goT = 0f; if (act == Act.SIT || act == Act.SLEEP || act == Act.IDLE || act == Act.LOOK) set(if (run) Act.RUN else Act.WALK) }
  fun set(a: Act) { act = a; actT = 0f }
  /** Faces [toward] (-1 left, 1 right, 0 you, 2 away). */
  fun face(toward: Int) { viewGoal = when (toward) { -1 -> -PI.toFloat() / 2; 1 -> PI.toFloat() / 2; 2 -> PI.toFloat(); else -> 0f } }
  fun jump(up: Float = JUMP) { if (!grounded) return; body.wake(); body.vx -= upX * up; body.vy -= upY * up; set(Act.JUMP); squash = -.35f; grounded = false }
  fun sit() { set(Act.SIT) }
  fun stomp() { set(Act.STOMP); stomps = 0 }
  fun yawn() { set(Act.YAWN) }
  fun freeze() { set(Act.FREEZE); face(0) }
  fun pick(b: DenBody) { carry = b; b.held = true; b.wake(); set(Act.PICK) }
  /** Walks to [x] in the room (upright), then does [done]. */
  fun goTo(x: Float, run: Boolean = false, done: (() -> Unit)? = null) = go(x - room.midX, run, done)
  fun drop() { val b = carry ?: return; carry = null; b.held = false; b.wake(); b.vx = body.vx; b.vy = body.vy }

  /** One frame: [dt] seconds; gravity (gx, gy) in g on the screen; [calm] moves less. */
  fun step(dt: Float, t: Float, gx: Float, gy: Float, calm: Boolean) {
    actT += dt
    val g = hypot(gx, gy)
    // feet along gravity, once it clearly points somewhere; a big turn is a moment of alarm and a tumble
    val goal = if (calm) 0f else if (g > .38f) -atan2(gx, gy) else angle
    var d = goal - angle; d -= (2 * PI * floor((d + PI) / (2 * PI))).toFloat()
    if (abs(d) > 1.75f) { if (!turning) { turning = true; flips++; spin = sign(d) * 9f; set(Act.AIR); clear() } } else if (abs(d) < .9f) turning = false
    // the turn: a spring toward the goal, quick when he is in the air and tumbling
    val k = if (grounded) 90f else 40f
    spin += (d * k - spin * (if (grounded) 16f else 5f)) * dt; angle += spin * dt
    if (abs(d) < .004f && abs(spin) < .03f) { angle = goal; spin = 0f }
    angle -= (2 * PI * floor((angle + PI) / (2 * PI))).toFloat()
    body.a = angle; body.update()
    // standing on something? (a contact under him along his own down)
    val was = grounded
    grounded = room.world.contacts.values.any { c -> c.touching && c.n > 0 && (c.a === body || c.b === body) && ((if (c.a === body) 1f else -1f) * (c.nx * -upX + c.ny * -upY)) > .55f }
    // on his feet his own steps move and hold him (the rule below), so the floor does not drag at him; tumbling, it does
    body.friction = if (grounded && !turning) .04f else .9f
    val vUp = -(body.vx * upX + body.vy * upY)
    if (!grounded) { air += dt; fallSpeed = max(fallSpeed, -vUp) } else air = 0f
    if (grounded && !was) { val s = fallSpeed; fallSpeed = 0f; if (s > 30f) { landings += s; squash = max(squash, min(.7f, s / 220f)); if (act == Act.AIR || act == Act.JUMP) set(Act.LAND) } else if (act == Act.JUMP || act == Act.AIR) set(Act.LAND) }
    if (!grounded && air > .12f && act !in listOf(Act.JUMP, Act.AIR, Act.TOSS)) set(Act.AIR)
    // walking: his speed along his floor is his own while he stands
    val vAlong = body.vx * alongX + body.vy * alongY
    var want = 0f
    if (!goalX.isNaN() && grounded && !calm) {
      val dx = goalX - along; val sp = if (hurry) RUN else WALK
      goT += dt
      // a second without getting 0.6 lights nearer: something is in the way, and he gives it up
      if (goT > 1f) { stuck = if (abs(dx) > lastDx - .6f) 1f else 0f; lastDx = abs(dx); goT = 0f }
      if (abs(dx) < 1.2f || stuck >= 1f) { stuck = 0f; lastDx = 1e9f; goalX = Float.NaN; want = 0f; val a = arrive; arrive = null; set(Act.IDLE); if (a != null) a() else next() }
      else { want = sign(dx) * min(sp, abs(dx) * 5f + 4f); face(if (dx > 0) 1 else -1); if (act != Act.WALK && act != Act.RUN && abs(view - viewGoal) < .4f) set(if (hurry) Act.RUN else Act.WALK) }
    }
    if (grounded) { val dv = (want - vAlong) * min(1f, dt * 14f); body.vx += alongX * dv; body.vy += alongY * dv; if (want != 0f) body.wake() }
    // the steps: his feet follow the distance he covers
    val moved = along - lastX; lastX = along
    if (act == Act.WALK || act == Act.RUN) stepPhase += abs(moved) / (if (act == Act.RUN) 20f else 13f) else stepPhase += (round(stepPhase * 2) / 2 - stepPhase) * min(1f, dt * 10f)
    // turning round: through three-quarters and side on, a quarter turn in about a fifth of a second
    var dv = viewGoal - view; dv -= (2 * PI * floor((dv + PI) / (2 * PI))).toFloat()
    view += sign(dv) * min(abs(dv), dt * 8.5f)
    // the act's own timing
    when (act) {
      Act.LAND -> if (actT > .28f) { set(Act.IDLE); next() }
      Act.PICK -> if (actT > .45f) { set(Act.IDLE); next() }
      Act.STOMP -> if (actT > 1.5f) { set(Act.IDLE); next() }
      Act.YAWN -> if (actT > 2.2f) { set(Act.IDLE); next() }
      Act.FREEZE -> if (actT > 1.6f) { set(Act.IDLE); next() }
      Act.LOOK -> if (actT > 1.2f) { set(Act.IDLE); next() }
      Act.PUSH -> if (actT > 1.1f) { set(Act.IDLE); next() }
      Act.IDLE -> if (plan.isNotEmpty() && goalX.isNaN() && grounded) next()
      else -> {}
    }
    squashV += (-squash * 260f - squashV * 22f) * dt; squash += squashV * dt
    val f = moodFace?.let { baseFace.toward(it, moodAmount) } ?: baseFace; f.arr().copyInto(face)
    if (autoBlink) { blink = if (t in blinkAt..blinkAt + .12f) 0f else 1f; if (t > blinkAt + .12f) blinkAt = t + 2.5f + rnd.nextFloat() * 3.5f }
    rig(t, dt)
  }

  /** Places the feet, legs, body and ears for the act and the moment. */
  private fun rig(t: Float, dt: Float) {
    val ph = stepPhase * 2 * PI.toFloat(); val f = sin(view).let { if (abs(it) < .2f) 0f else sign(it) }
    var fa = -7f; var fb = 7f; var la = 0f; var lb = 0f; var lg = 1.5f; var r = 0f; var sit = 0f; var ln = 0f; var el = 0f; var er = 0f
    val sideOn = abs(sin(view))
    when (act) {
      Act.WALK, Act.RUN -> { val run = act == Act.RUN; val stride = if (run) 6f else 4.5f; val lift = if (run) 4.5f else 2.5f
        fa = -2f * (1 - sideOn) * 3.5f + f * stride * sin(ph); fb = 2f * (1 - sideOn) * 3.5f + f * stride * sin(ph + PI.toFloat())
        la = max(0f, cos(ph)) * lift; lb = max(0f, -cos(ph)) * lift; lg = 2f + (if (run) 1.5f else .8f) * abs(sin(ph)); r = (if (run) 1.6f else .9f) * abs(sin(ph))
        ln = if (run) f * .12f else f * .03f; el = if (run) .6f else 0f; er = el }
      Act.SIT, Act.SLEEP -> { sit = 1f; fa = -8f; fb = 8f; lg = 0f }
      Act.JUMP, Act.AIR -> { fa = -5.5f; fb = 5.5f; la = 2.5f; lb = 2.5f; lg = if (turning) 3.5f + sin(t * 30) * 1.5f else 3f; el = .8f; er = .8f
        if (turning) { la = 2f + 2f * sin(t * 26); lb = 2f - 2f * sin(t * 26) } }
      Act.LAND -> { lg = .5f; fa = -8f; fb = 8f }
      Act.DANCE -> { val b = room.beat; val q = floor(b / 8f).toInt().mod(5); val u = b - floor(b)
        val hop = 1 - (2 * u - 1).pow(2); val two = if (floor(b).toInt() % 2 == 0) 1f else -1f
        when (q) {
          0 -> { r = 1.5f * hop; squash = .12f * (1 - hop) }                                     // bob on the beat
          1 -> { val s = two * 3f; fa = -7f + s; fb = 7f + s; la = if (two > 0) 2f * hop else 0f; lb = if (two < 0) 2f * hop else 0f; ln = two * .06f } // side steps
          2 -> { r = 5f * hop; lg = 1.5f + 2f * hop; la = 2f * hop; lb = 2f * hop }              // little hops
          3 -> { viewGoal = .7f * sin(PI.toFloat() * b / 2); la = 1.5f * max(0f, sin(PI.toFloat() * b)); lb = 1.5f * max(0f, -sin(PI.toFloat() * b)) } // a twist
          else -> { el = hop; er = 1 - hop; r = hop; ln = two * .05f } }                          // ear wiggle and sway
      }
      Act.STOMP -> { val k = (actT * 4.5f).toInt(); val u = (actT * 4.5f) % 1f; if (k < 4) { if (k % 2 == 0) la = 4f * sin(u * PI.toFloat()) else lb = 4f * sin(u * PI.toFloat()) }
        if (k != stomps && k in 1..4) { stomps = k; room.thud(rootX, rootY, .5f); squash = max(squash, .2f) }; el = -.6f; er = -.6f }
      Act.YAWN -> { val u = (actT / 2.2f).coerceIn(0f, 1f); r = 1.5f * sin(u * PI.toFloat()); squash -= .0f; el = -.4f * sin(u * PI.toFloat()); er = el }
      Act.PICK -> { val u = actT / .45f; sit = .35f * sin(u * PI.toFloat()); lg = 1f }
      Act.FREEZE -> { el = .9f; er = .9f; r = if (actT < .12f) 1.5f else 0f }
      Act.PUSH -> { ln = f * .16f; fa = -6f - f * 2f; fb = 6f - f * 2f; la = max(0f, sin(actT * 9f)) * 1.5f; lb = max(0f, -sin(actT * 9f)) * 1.5f }
      Act.IDLE, Act.LOOK -> { r = .35f * (1 + sin(t * 2.1f)) }
      Act.TOSS -> { el = .5f; er = .5f; lg = 2.5f }
    }
    // side on, the feet line up along his facing; front on they stand apart
    if (act != Act.WALK && act != Act.RUN && act != Act.DANCE) { val c = 1 - sideOn * .75f; fa *= c; fb *= c; if (sideOn > .5f) { fa += f * 1.5f; fb += f * 1.5f } }
    val k = min(1f, dt * 18f)
    foot[0] += (fa - foot[0]) * k; foot[2] += (fb - foot[2]) * k; foot[1] += (la - foot[1]) * k; foot[3] += (lb - foot[3]) * k
    legs += (lg - legs) * k; rise += (r - rise) * k; sitting += (sit - sitting) * min(1f, dt * 8f); lean += (ln - lean) * k
    earL += (el - earL) * min(1f, dt * 12f); earR += (er - earR) * min(1f, dt * 12f)
    asleep = act == Act.SLEEP
  }

  // ---- drawing

  /** What part of him is at (u, v): u across (right positive), v up from his floor, both in lights, in his own turned
   *  frame. 0 nothing, 1 body, 2 eye white, 3 eye's lit lower edge, 4 smile, 5 mouth inside, 6 toe, 7 brow. */
  private fun part(u: Float, v: Float): Int {
    val s = squash.coerceIn(-.5f, .8f)
    val sx = 1 + .22f * s; val sy = 1 - .18f * s
    val bodyBase = (FOOT_RY * 2 - 1.5f + legs) * (1 - sitting) + 2.5f * sitting + rise
    // the feet: two rounded ovals (their top edge is a line of their own, so a foot reads in front of his body)
    val sitK = sitting
    for (q in 0..1) { val fx = foot[q * 2] * sx; val ry = FOOT_RY + 1.3f * sitK; val fy = ry + foot[q * 2 + 1] * (1 - sitK)
      val du = (u - fx) / (FOOT_RX + .5f * sitK); val dvv = (v - fy) / ry; val d = du * du + dvv * dvv
      if (d <= 1f) return when { dvv > .45f && d > .5f -> 8; sitK > .5f && dvv < .1f && dvv > -.45f && abs(du - (if (q == 0) -.3f else .3f)) < .16f -> 6; else -> 1 } }
    // the legs: short stubs from his hips to his feet
    if (legs > .3f && sitting < .5f) for (q in 0..1) { val hx = (if (q == 0) -5f else 5f) * (1 - abs(sinV) * .6f) * sx; val fx = foot[q * 2] * sx
      val top = bodyBase + 1f; val bot = FOOT_RY + foot[q * 2 + 1]
      if (v in bot..top) { val k = (v - bot) / max(.1f, top - bot); val cx = fx + (hx - fx) * k; if (abs(u - cx) <= 2.3f) return 1 } }
    // the body, as the reference draws him: a loaf with straight sides, a flat head between two wide ears at its
    // corners (their outer edge carries on from his side, their inner edge drops to the head), leaning and squashed
    val y = (v - bodyBase) / sy
    if (y < -1f) return 0
    val wide = 1f + (HW_SIDE / HW_FRONT - 1f) * abs(sinV)
    val uu = (u / sx - lean * y) / wide
    val bottomRound = if (y < 2.5f) (2.5f - y).pow(2) * .45f else 0f
    val shoulder = BODY_H - 6f
    if (y <= shoulder) return if (abs(uu) <= HW_FRONT - bottomRound) face(uu * wide, y) else 0
    if (y > BODY_H + EARS) return 0
    // the ears turn a little with him: the near one grows, the far one shrinks
    val turn = sinV; val side = if (uu < 0f) -1f else 1f; val flick = if (side < 0f) earL else earR
    val tip = BODY_H + EARS + flick * 1.2f - (if (turn * side < 0f) abs(turn) * 1.5f else 0f)
    val outer = HW_FRONT - (y - shoulder) * ((HW_FRONT - 8f) / (tip - shoulder))
    val inner = if (y <= BODY_H) 0f else 3f + (y - BODY_H) * ((8f - 3f) / max(.5f, tip - BODY_H))
    val a = abs(uu) + side * flick * (y - BODY_H).coerceAtLeast(0f) * .35f
    if (y <= tip && a <= outer && a >= inner) return if (y <= BODY_H - 1f) face(uu * wide, y) else 1
    return 0 }

  /** His face on the body at (x across, y up from the body's base): eyes, smile, brows, turned with his view. */
  private fun face(x: Float, y: Float): Int {
    val v = face; val facing = cosV
    if (facing < -.15f) return 1  // his back
    val open = blink
    // his eyes: tall cream slots 4 by 9 at rest (Pose w 2.4, h 3.3), apart by 11, their centres 15 up
    for (q in 0..1) { if (!eyeOn[q]) continue
      val cx = eyeX[q]; val cy = 18f - v[1] * .55f
      val hEye = (if (q == 0) v[2] else v[3]) * open * (10f / 3.3f); val wEye = eyeW[q]
      val dx = x - cx; val dy = y - cy
      // dizzy: a turning ring; lenses: a ring with a pupil
      if (v[19] > .4f) { val r = hypot(dx, dy); val a = atan2(dy, dx) + v[19] * 0f; if (r < 4.6f && abs(r - 3.2f) < .9f && ((a + 6.283f + room.t * 6f) % 6.283f) > 1.2f) return 2; continue }
      if (v[20] > .4f) { val r = hypot(dx / 1.0f, dy / 1.2f); if (abs(r - 3.6f) < .8f) return 2; if (hypot(dx - v[21] * .6f, dy + v[22] * .6f) < 1.4f) return 0; continue }
      // joy: an upturned arc
      if (v[7] > .5f) { val r = hypot(dx / 1.1f, (dy + 1.5f) / 1.2f); if (abs(r - 2.6f) < .65f && dy > -.8f) return 2; continue }
      if (abs(dx) > wEye / 2) continue
      if (hEye < 1.6f) { if (abs(dy + .3f) <= .5f) return 2; continue }     // closed: a thin line
      val top = hEye / 2 * (1 - v[5] * 1.6f + v[6] * (if (q == 0) -1f else 1f) * dx * .3f)
      if (dy in -hEye / 2..top) return if (dy < -hEye / 2 + 1f && hEye > 4f) 3 else 2
    }
    // brows, only when they mean something (cross, surprised): short strokes above the eyes
    if (v[13] > .35f) for (q in 0..1) { if (!eyeOn[q]) continue
      val cx = browX[q]; val by = 25f + (if (q == 0) v[14] else v[15]) * .9f - v[1] * .3f
      val slope = (if (q == 0) 1f else -1f) * -.25f * (if (v[14] + v[15] < 0f) 1f else 0f)
      if (abs(x - cx) < 2.2f && abs(y - (by + slope * (x - cx))) < .55f) return 7 }
    // the smile: a tiny u (Pose curve > 0), a line, or a frown; open, it is a small round mouth
    if (facing > .25f) {
      val mx = 9f * sinV + v[11] * .5f; val my = 11f - v[12] * .4f + v[1] * -.1f
      // the reference's small smile: a wide one only when he laughs or his mouth opens (Nemesis)
      val cap = if (v[9] > 1.6f || v[10] > .3f) 9f else 1.7f
      val hw = max(1.2f, min(v[8] * .5f, cap) * facing); val dx = x - mx; val dy = y - my
      if (v[10] > .6f) { val r = hypot(dx / max(1f, hw * .7f), dy / (1f + v[10] * .5f)); if (r < 1f) return if (r < .55f) 5 else 4 }
      else if (abs(dx) <= hw + .4f) { val curve = v[9].coerceIn(-2f, 2.5f); val ends = abs(dx) > hw - .6f
        // a smile is a u: its ends a light higher than its middle; a frown the other way; a straight line in between
        val lift = if (curve > .45f) (if (ends) 1f else 0f) else if (curve < -.45f) (if (ends) -1f else 0f) else 0f
        if (abs(dy - lift) < .55f) return 4 }
    }
    return 1 }

  private var lab = IntArray(0)
  // his eyes this frame (Pose and view): where each is, its width, whether it shows
  private val eyeX = FloatArray(2); private val eyeW = FloatArray(2); private val eyeOn = BooleanArray(2); private val browX = FloatArray(2)
  private var sinV = 0f; private var cosV = 1f; private var earX0 = 0f; private var earX1 = 0f
  private fun eyes() { val v = face; sinV = sin(view); cosV = cos(view)
    for (q in 0..1) { val off = if (q == 0) -.55f else .55f; val turned = view + off; val c = cos(turned)
      eyeOn[q] = c >= .12f; eyeX[q] = 9.5f * sin(turned) + v[0] * .55f; eyeW[q] = max(2.6f, 5f * (v[4] / 2.4f) * c); browX[q] = 9.5f * sin(turned) + v[0] * .4f }
    earX0 = sin(view - .72f); earX1 = sin(view + .72f) }
  /** Draws him into [p]: lit from (lx, ly) when [lit], for his rim light. */
  fun draw(p: DenPicture, lx: Float, ly: Float, lit: Boolean) {
    val ca = cos(angle); val sa = sin(angle)
    val ox = rootX; val oy = rootY
    // a box round him: his middle is 20 up from his feet, and all of him is within 30 of it
    val reach = 30; val mx = ox + upX * 20f; val my = oy + upY * 20f
    val x0 = (mx - reach).toInt(); val y0 = (my - reach).toInt(); val n = reach * 2
    if (lab.size != n * n) lab = IntArray(n * n)
    eyes()
    // his own frame: u along his floor (to his right on the screen when upright), v up
    for (jj in 0 until n) for (ii in 0 until n) { val dx = x0 + ii + .5f - ox; val dy = y0 + jj + .5f - oy
      val u = dx * ca + dy * sa; val v = -(-dx * sa + dy * ca)
      lab[jj * n + ii] = part(u, v) }
    // the light on his edge: a body light with an empty neighbour on the side the light comes from
    val ddx = lx - ox; val ddy = ly - (oy + upY * 20f); val dl = hypot(ddx, ddy).coerceAtLeast(1f)
    val nx = if (ddx / dl > .3f) 1 else if (ddx / dl < -.3f) -1 else 0; val ny = if (ddy / dl > .3f) 1 else if (ddy / dl < -.3f) -1 else 0
    fun empty(a: Int, b: Int) = a !in 0 until n || b !in 0 until n || lab[b * n + a] == 0
    for (jj in 0 until n) for (ii in 0 until n) { val l = lab[jj * n + ii]; if (l == 0) continue
      val i = x0 + ii; val j = y0 + jj
      val c = when (l) {
        2 -> DenMat.C; 3 -> DenMat.Y; 4 -> DenMat.L; 5 -> DenMat.D; 6 -> DenMat.A; 7 -> DenMat.D; 8 -> if (lit) DenMat.L else DenMat.D
        else -> if (lit && ((nx != 0 && empty(ii + nx, jj)) || (ny != 0 && empty(ii, jj + ny)))) DenMat.L else DenMat.K }
      p.put(i, j, c, DenRoom.LAYER_PIP) }
    if (asleep) zed(p)
  }

  private fun zed(p: DenPicture) { val t = room.t
    for (k in 0..1) { val ph = (t * .3f + k * .5f) % 1f; if (ph > .85f) continue
      val hx = rootX + upX * (BODY_H + 12f + ph * 14f) + alongX * (9f + ph * 5f + k * 2f); val hy = rootY + upY * (BODY_H + 12f + ph * 14f) + alongY * (9f + ph * 5f)
      val s = 2 + k; val x0 = hx.roundToInt(); val y0 = hy.roundToInt()
      for (b in 0..s) for (a in 0..s) if (b == 0 || b == s || a == s - b) p.put(x0 + a, y0 + b, DenPal.CREAM, DenRoom.LAYER_THING) } }

  /** The top of his head, where a carried thing sits (world lights). */
  val headX get() = rootX + upX * (BODY_H + 8f + rise); val headY get() = rootY + upY * (BODY_H + 8f + rise)
  /** Is (x, y) on him (a finger)? */
  fun hit(x: Float, y: Float): Boolean { val dx = x - rootX; val dy = y - rootY; val u = dx * cos(angle) + dy * sin(angle); val v = -(-dx * sin(angle) + dy * cos(angle)); return abs(u) < 16f && v in -2f..(BODY_H + EARS + 10f) }
}
