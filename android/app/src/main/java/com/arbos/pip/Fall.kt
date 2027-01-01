package com.arbos.pip

import kotlin.math.*

/** Gravity in display coordinates, in g. Android reports acceleration in the
 * device's natural axes, even when the wallpaper has turned. */
data class PaperGravity(val x: Float, val y: Float) {
  companion object {
    fun display(gx: Float, gy: Float, rotation: Int): PaperGravity {
      val a = gx / 9.8f
      val b = gy / 9.8f
      return when (rotation) {
        1 -> PaperGravity(b, a)
        2 -> PaperGravity(a, -b)
        3 -> PaperGravity(-b, -a)
        else -> PaperGravity(-a, b)
      }
    }
  }
}

/** Wallpaper only. Coordinates are distances from the glass edges in lights.
 * The roaming band is a resting preference, never a collision surface. */
class Fall {
  var x = 0f; private set
  var y = 0f; private set
  var angle = 0f; private set
  var squash = 0f; private set
  var active = false; private set
  var moving = false; private set
  val speed get() = hypot(vx, vy)
  private var vx = 0f
  private var vy = 0f
  private var turn = 0f
  private var normalY: Float? = null
  private var falling = false
  private var recovery: Spot? = null
  /** Where he goes back to once the phone is level again; by default the nearest point of the roaming band. The
   *  new look's room (PxWorld.kt) sends him back to his spot on the floor. */
  var rest: ((Float, Float) -> Spot)? = null

  // Project the whole upright box, including half a light at either edge.
  val halfWidth get() = extent(cos(angle), sin(angle))
  val halfHeight get() = extent(sin(angle), cos(angle))
  private fun extent(a: Float, b: Float) = (Room.HW + .5f) * abs(a) + (Room.UP + .5f) * abs(b)

  fun resize(room: Room) {
    normalY = null
    if (!active) return
    x = x.coerceIn(halfWidth, room.cols - halfWidth)
    y = y.coerceIn(halfHeight, room.rows - halfHeight)
    recovery = null
    vx = 0f; vy = 0f
  }

  private fun reset() {
    recovery = null
    active = false; moving = false; falling = false; normalY = null
    vx = 0f; vy = 0f; turn = 0f; angle = 0f; squash = 0f
  }

  private fun bounce(v: Float): Float {
    if (abs(v) < 9f) return 0f
    if (abs(v) > 16f) squash = max(squash, min(1f, abs(v) / 55f))
    return -.23f * v
  }

  /** True while we own the position, including a stationary hold and recovery. */
  fun step(room: Room, fromX: Float, fromY: Float, dt: Float, s: Sense): Boolean {
    if (s.busy || s.reduced) { reset(); return false }
    val gx = s.gravity.x.coerceIn(-1f, 1f)
    val gy = s.gravity.y.coerceIn(-1f, 1f)
    val elapsed = dt.coerceIn(0f, .12f)
    // An ordinary upright hold already has substantial positive Y. Learn only
    // relaxed holds. A sustained side or inverted hold must never become neutral.
    val sideways = max(abs(gx), -gy)
    if (sideways > .35f) normalY = null
    val down = gy - (normalY ?: gy)
    falling = max(sideways, down) > if (falling) .25f else .43f
    if (!falling && sideways < .2f && gy > .25f) {
      normalY = normalY?.let { it + (gy - it) * elapsed * .25f } ?: gy
    }
    if (!active && !falling) return false
    if (!active) { x = fromX; y = fromY; active = true }
    val middle = !s.roam
    if (falling) recovery = null
    else if (recovery == null) recovery = rest?.invoke(x, y) ?: room.near(x, y)

    // Ignore cross-axis noise so a sideways hold stays put along the wall.
    val ax = if (falling && abs(gx) > .09f) gx else 0f
    val ay = if (falling && abs(gy) > .09f) gy else 0f
    val target = when {
      !falling -> 0f
      middle -> -.14f * ax
      else -> -atan2(ax, ay)
    }
    val destination = if (middle) room.middle else recovery
    val tx = (destination?.x ?: x) + if (middle) ax * 1.4f else 0f
    val ty = (destination?.y ?: y) + if (middle) ay * 1.4f else 0f
    val steps = max(1, ceil(elapsed * 120f).toInt())
    val h = elapsed / steps
    repeat(steps) {
      val delta = atan2(sin(target - angle), cos(target - angle))
      // Once settled, ignore tiny changes of angle from sensor noise.
      if (!falling || turn != 0f || abs(delta) > .015f) {
        turn += (delta * 90f - turn * 15f) * h
        angle += turn * h
        if (abs(delta) < .003f && abs(turn) < .025f) { angle = target; turn = 0f }
      }
      squash *= exp(-h * 7f)
      if (squash < .025f) squash = 0f

      if (falling && !middle) {
        vx = drift(vx, ax, h); vy = drift(vy, ay, h)
      } else {
        // Release to the nearest legal point, without going back to the
        // pre-fall destination. Stay-middle has its own short spring.
        vx += ((tx - x) * 55f - vx * 15f) * h
        vy += ((ty - y) * 55f - vy * 15f) * h
        if (abs(tx - x) < .015f && abs(vx) < .12f) { x = tx; vx = 0f }
        if (abs(ty - y) < .015f && abs(vy) < .12f) { y = ty; vy = 0f }
      }
      x += vx * h; y += vy * h
      val w = min(room.cols / 2, halfWidth)
      val r = min(room.rows / 2, halfHeight)
      val cx = x.coerceIn(w, room.cols - w)
      val cy = y.coerceIn(r, room.rows - r)
      if ((x - cx) * vx > 0) vx = bounce(vx)
      if ((y - cy) * vy > 0) vy = bounce(vy)
      x = cx; y = cy
    }
    moving = vx != 0f || vy != 0f || turn != 0f || squash > 0f
    active = falling || moving
    return true
  }

  private fun drift(v: Float, a: Float, h: Float): Float {
    val next = v + (155f * a - 2.3f * v) * h
    return if (a == 0f && abs(next) < .15f) 0f else next
  }
}

/** Project the rendered features onto one screen axis. Keep the requested
 * expression offset unless a visible feature would leave the glass. */
internal fun fitFace(center: Float, size: Float, a: Float, b: Float, v: FloatArray): Float {
  var low = 0f
  var high = size
  fun include(x: Float, y: Float, w: Float, h: Float) {
    val offset = a * x + b * y
    val radius = abs(a) * w + abs(b) * h + .5f
    low = max(low, radius - offset)
    high = min(high, size - radius - offset)
  }
  val extra = when { v[7] > .02f -> 4.3f; v[19] > .02f -> 4.1f; else -> 0f }
  for (side in 0..1) {
    val eye = if (side == 0) -6.6f else 6.6f
    include(eye + v[0], v[1] - 2.5f, max(extra, v[4] + .55f), max(extra, max(.42f, v[2 + side]) + .55f))
    if (v[13] > .03f) include(eye + .7f * v[0], .6f * v[1] - 7.6f - v[14 + side], 3f, 1.05f)
  }
  include(v[11], 5.2f + v[12] + .22f * v[1], 1.16f * max(.8f, v[8]),
    1.02f + .8f * abs(v[9]) + 1.15f * max(0f, v[10]))
  return if (low <= high) center.coerceIn(low, high) else (low + high) / 2
}
