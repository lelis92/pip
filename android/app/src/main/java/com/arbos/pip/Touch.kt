package com.arbos.pip

import kotlin.math.*

/** Every way he can take a touch, and the faces of a few moods, as pure numbers (moved out of Lights.kt so the new
 *  pixel look and its computer demos use exactly the same reactions as the app). q is the seconds since it landed. */
object Touch {
  fun pose(k: String, q: Float, t: Float, px: Float, py: Float): Pose { val side = if (px < 0) -1f else 1f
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

  /** A finger resting or dragging on him: his eyes and face follow it. x and y run -1..1 across his face. */
  fun follow(x: Float, y: Float) = Pose(lx = x * 4.6f, ly = y * 3.2f, x = x * 2f, y = y, hL = 3.7f, hR = 3.7f, mw = 2.6f, curve = .7f, mx = x * 2.4f, tilt = x * .07f)

  /** The faces of the moods a touch or a shake leads to. */
  fun glad(t: Float) = Pose(joy = 1f, mw = 5.2f, curve = 2.4f, open = .7f + .3f * sin(t * 5), y = -.7f * abs(sin(t * 4.2f)), tilt = .06f * sin(t * 2.1f))
  fun purr(t: Float) = Pose(hL = .5f, hR = .5f, joy = .85f, mw = 4.2f, curve = 2.1f, x = .16f * sin(t * 60), y = .5f + .4f * sin(t * 3.9f), tilt = .07f * sin(t * 1.9f))
  fun sleep(t: Float) = Pose(hL = .42f, hR = .42f, w = 2.7f, mw = 1.3f, curve = .2f, open = .45f + .4f * sin(t * 1.3f), y = 1.2f + .5f * sin(t * 1.3f), tilt = .08f)
  fun dizzy(t: Float) = Pose(spin = 1f, mw = 3.4f, curve = .5f * sin(t * 6), tilt = .13f * sin(t * 4), x = 1.2f * sin(t * 4))
}

/** A shake is three hard swings, each against the one before, inside 0.9 seconds (moved out of Motion.kt unchanged). */
class Shake {
  private var swings = 0; private var swingAt = 0L; private var swingX = 0f; private var swingY = 0f; private var swingZ = 0f; private var shookAt = 0L
  /** x, y, z: acceleration minus its slow average. True when this sample completes a shake. */
  fun feed(x: Float, y: Float, z: Float, ms: Long): Boolean {
    if (x * x + y * y + z * z < 12f * 12f) return false
    if (ms - swingAt > 900) swings = 0
    if (swings == 0 || x * swingX + y * swingY + z * swingZ < 0) { swings++; swingAt = ms; swingX = x; swingY = y; swingZ = z }
    if (swings >= 3 && ms - shookAt > 2600) { shookAt = ms; swings = 0; return true }
    return false }
}
