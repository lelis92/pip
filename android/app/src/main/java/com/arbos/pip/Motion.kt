package com.arbos.pip

import android.content.Context
import android.hardware.*
import android.os.*
import kotlin.math.*

/** How the phone is being held. rx/ry are relative to the way it has been held lately; gx/gy/gz are plain gravity. */
object Motion : SensorEventListener {
  var gx = 0f; var gy = 9.8f; var gz = 0f
  var rx = 0f; var ry = 0f; var speed = 0f
  var shakes = 0; var faceDown = false
  private var bx = 0f; private var by = 0f; private var fresh = true; private var lastNs = 0L; private var px = 0f; private var py = 0f
  private var hasGravity = false; private var downSince = 0L; private var swings = 0; private var swingAt = 0L; private var swingX = 0f; private var swingY = 0f; private var swingZ = 0f; private var shookAt = 0L
  private var ax = 0f; private var ay = 9f; private var az = 3f; private var accNs = 0L          // slow average, so a shake stands out against it
  private var restSince = 0L; private var resting = false
  private var sm: SensorManager? = null; private var vib: Vibrator? = null

  private val users = HashSet<String>()
  /** The app, the wallpaper and the alarm screen may overlap for a moment; the sensors stop when the last of them leaves. */
  fun start(c: Context, who: String = "app") { if (!users.add(who) || users.size > 1) return
    val m = c.getSystemService(SensorManager::class.java); sm = m; vib = c.getSystemService(VibratorManager::class.java)?.defaultVibrator; fresh = true; lastNs = 0
    val g = m.getDefaultSensor(Sensor.TYPE_GRAVITY); hasGravity = g != null
    g?.let { m.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { m.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
  }
  fun stop(who: String = "app") { users.remove(who); if (users.isNotEmpty()) return; sm?.unregisterListener(this); rx = 0f; ry = 0f; speed = 0f; faceDown = false; downSince = 0; resting = false; restSince = 0 }
  override fun onAccuracyChanged(s: Sensor?, a: Int) {}
  override fun onSensorChanged(e: SensorEvent) {
    val x = e.values[0]; val y = e.values[1]; val z = e.values[2]
    if (e.sensor.type == Sensor.TYPE_GRAVITY) hold(x, y, z, e.timestamp)
    else { if (!hasGravity) hold(gx + (x - gx) * .14f, gy + (y - gy) * .14f, gz + (z - gz) * .14f, e.timestamp); val dt = if (accNs == 0L) .02f else ((e.timestamp - accNs) / 1e9f).coerceIn(0f, .2f); accNs = e.timestamp; val k = 1 - exp(-dt / .35f); ax += (x - ax) * k; ay += (y - ay) * k; az += (z - az) * k; shake(x - ax, y - ay, z - az, e.timestamp / 1_000_000) }
  }
  private fun hold(x: Float, y: Float, z: Float, ns: Long) {
    val dt = if (lastNs == 0L) .02f else ((ns - lastNs) / 1e9f).coerceIn(0f, .2f); lastNs = ns
    gx = x; gy = y; gz = z
    if (fresh) { bx = x; by = y; px = x; py = y; fresh = false }
    val k = 1 - exp(-dt / 7f); bx += (x - bx) * k; by += (y - by) * k          // whatever is held for a while becomes the new straight ahead
    val still = if (Brain.calm) 0f else 1f
    rx = (-(x - bx) / 3.4f).coerceIn(-1.4f, 1.4f) * still; ry = ((y - by) / 3.4f).coerceIn(-1.4f, 1.4f) * still
    val v = hypot(x - px, y - py) / max(dt, .004f); px = x; py = y; speed += ((v / 22f).coerceIn(0f, 1f) * still - speed) * (1 - exp(-dt * 5))
    val ms = ns / 1_000_000
    // lying still on its back, then picked up: worth looking up for
    if (z > 9.3f && speed < .06f) { if (restSince == 0L) restSince = ms; if (ms - restSince > 3000) resting = true } else { restSince = 0; if (resting && z < 8.4f) { resting = false; Brain.lifted() } }
    if (hypot(rx, ry) > .8f) Brain.nudge()
    if (z < -8.3f) { if (downSince == 0L) downSince = ms; if (!faceDown && ms - downSince > 500) { faceDown = true; Brain.faceDown(true) } }
    else if (z > -6f) { downSince = 0; if (faceDown) { faceDown = false; Brain.faceDown(false) } }
  }
  /** A shake is three hard swings, each against the one before, inside 0.9 seconds. */
  private fun shake(x: Float, y: Float, z: Float, ms: Long) {
    if (x * x + y * y + z * z < 12f * 12f) return
    if (ms - swingAt > 900) swings = 0
    if (swings == 0 || x * swingX + y * swingY + z * swingZ < 0) { swings++; swingAt = ms; swingX = x; swingY = y; swingZ = z }
    if (swings >= 3 && ms - shookAt > 2600) { shookAt = ms; swings = 0; if (!Brain.calm) { shakes++; Brain.shaken() } }
  }
  fun knock(heavy: Boolean = false) { if (Brain.haptics) vib?.vibrate(VibrationEffect.createPredefined(if (heavy) VibrationEffect.EFFECT_HEAVY_CLICK else VibrationEffect.EFFECT_CLICK)) }
}
