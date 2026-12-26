package com.arbos.pip

import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlin.math.*
import kotlin.random.Random

/**
 * Our garden: seeds of light that rain helps along, a step on each day it rained. Growth shows the next morning; nothing ever wilts or dies.
 * Away for a month, the garden simply rests and is as it was.
 */
@OptIn(ExperimentalLayoutApi::class)
class Garden : Pastime("garden") {
  companion object {
    val KINDS = listOf("sunflower" to "Sunflower", "tulip" to "Tulip", "daisy" to "Daisy", "fern" to "Fern", "cactus" to "Cactus")
    /** Where the soil starts. */
    const val GROUND = 22.5f
    const val PLOT = 7f
    private fun stg(t: FloatArray, g: Float): Float { val i = floor(g).toInt().coerceIn(0, 3); return t[i] + (t[i + 1] - t[i]) * (g - i).coerceIn(0f, 1f) }
    private fun e(g: Float, a: Float, b: Float) = sat1((g - a) / (b - a))
    /** Crisp coverage: a light is on when its middle is inside, with a narrow soft edge. Bold shapes read best on so few lights. */
    private fun solid(d: Float) = sat1(.55f - 1.4f * d)
    /** A leaf: thick near the stem, thin at the tip, bowed a little. */
    private fun leaf(u: Float, h: Float, ax: Float, ay: Float, bx: Float, by: Float, r: Float): Float { if (r <= .05f) return 0f; val mx = ax + (bx - ax) * .5f; val my = ay + (by - ay) * .5f + abs(bx - ax) * .14f
      return max(solid(seg(u, h, ax, ay, mx, my) - r), solid(seg(u, h, mx, my, bx, by) - r * .6f)) }
    private fun stem(u: Float, h: Float, ax: Float, ay: Float, bx: Float, by: Float, r: Float = .45f) = .86f * solid(seg(u, h, ax, ay, bx, by) - r)
    private fun seed(g: Float, u: Float, h: Float) = if (g < 1.3f) .95f * (1 - e(g, .7f, 1.3f)) * solid(hypot(u, h - .5f) - .45f) else 0f
    /** How bright the plant is at a point: u across from its middle, h up from the soil. g is its stage, 0 a seed and 4 grown. */
    fun shape(kind: String, g: Float, u: Float, h: Float): Float { if (abs(u) > 3.45f || h < -.6f) return 0f; var v = seed(g, u, h)
      when (kind) {
        "sunflower" -> { val H = stg(floatArrayOf(0f, 2.6f, 7f, 11f, 13.4f), g)
          if (g > .05f) v = max(v, stem(u, h, 0f, 0f, 0f, H, .5f))
          val c = e(g, .5f, 1f) * (1 - e(g, 2f, 2.6f)); if (c > 0) v = max(v, .95f * max(leaf(u, h, 0f, H - .2f, -1.7f * c, H + .5f, .6f * c), leaf(u, h, 0f, H - .2f, 1.7f * c, H + .5f, .6f * c)))
          for ((at, side, from) in listOf(Triple(.3f, -1f, 1.6f), Triple(.5f, 1f, 2.1f), Triple(.7f, -1f, 2.9f))) { val l = 3.1f * e(g, from, from + 1f); if (l > .05f) v = max(v, .95f * leaf(u, h, 0f, H * at, side * l * .9f, H * at + l * .5f, .85f)) }
          if (g > 2.6f) { val bloom = e(g, 3.3f, 4f); val cy = H + 1.4f + 1.3f * bloom; val d = hypot(u, h - cy)
            val bud = e(g, 2.6f, 3.2f) * (1 - bloom); if (bud > 0) v = max(v, solid(d - 1.4f * bud))
            if (bloom > 0) { val a = atan2(h - cy, u); val outer = (1.6f + 1.9f * bloom) * (.84f + .16f * cos(10 * a))
              v = if (d < 1.45f) .4f else max(v, solid(d - outer)) } } }
        "tulip" -> { val H = stg(floatArrayOf(0f, 2f, 4.6f, 7f, 8f), g)
          if (g > .05f) v = max(v, stem(u, h, 0f, 0f, 0f, H))
          val k = e(g, .6f, 2.2f); if (k > 0) v = max(v, .95f * max(leaf(u, h, -.3f, .3f, -2.6f * k, 5f * k, .9f), leaf(u, h, .3f, .3f, 2.4f * k, 4f * k, .85f)))
          val bud = e(g, 2.4f, 3f) * (1 - e(g, 3.2f, 3.6f)); val bl = e(g, 3.2f, 4f); val y = h - H
          if (bud > 0) v = max(v, solid(hypot(u / 1.25f, (y - 1.9f) / 2f) * 1.3f - 1.3f * bud))
          if (bl > 0) { val w = 2.3f * bl; val top = 4.3f * bl; val r = (u + 2.4f).mod(1.6f); val drop = 1.5f * abs(r - .8f) / .8f
            val body = if (y < w) hypot(u, y - w) - w else abs(u) - w; val crown = y - (top - drop * bl)
            v = max(v, solid(max(max(body, crown), -y - .2f))) } }
        "daisy" -> { for ((dx, hm, from) in listOf(Triple(0f, 1f, 0f), Triple(-2.5f, .72f, 1.4f), Triple(2.5f, .58f, 1.9f))) { val k = e(g, from, from + 1.1f); if (k <= 0f) continue
            val H = stg(floatArrayOf(0f, 1.6f, 3.8f, 5.8f, 6.6f), g) * hm * k; val tx = dx * k
            v = max(v, stem(u, h, tx * .2f, 0f, tx, H, .4f))
            val bud = e(g, 2.6f, 3.2f); val bl = e(g, 3.2f, 4f); val fx = u - tx; val fy = h - H - .9f
            if (bud > 0 && bl <= 0) v = max(v, solid(hypot(fx, fy) - .8f * bud))
            if (bl > 0) { val d = hypot(fx, fy); val pet = min(min(hypot(fx - 1.1f * bl, fy), hypot(fx + 1.1f * bl, fy)), min(hypot(fx, fy - 1.1f * bl), hypot(fx, fy + 1.1f * bl))) - .62f * bl
              v = if (d < .5f) .42f else max(v, solid(pet)) } }
          if (g > 1.2f) { val k = e(g, 1.2f, 2.2f); v = max(v, .95f * max(leaf(u, h, 0f, .3f, -1.7f * k, 1.2f * k, .55f), leaf(u, h, 0f, .3f, 1.7f * k, 1f * k, .55f))) } }
        "fern" -> { val curl = 1 - e(g, 2.6f, 4f)
          for ((a0, lm, from) in listOf(Triple(0f, 1f, 0f), Triple(-.4f, .8f, 1.6f), Triple(.4f, .84f, 2f))) { val k = e(g, from, from + .9f); if (k <= 0f) continue
            val L = stg(floatArrayOf(0f, 2.4f, 5f, 7.6f, 9f), g) * lm * k; if (L < .2f) continue; val sd = if (a0 == 0f) .4f else sign(a0)
            var x = 0f; var y = 0f; var a = a0; val n = 12; val st = L / n
            for (q in 0 until n) { val s = q * st; a += sd * .07f * st; val tip = (s - (L - 2.4f)) / 2.4f; if (tip > 0) a += sd * curl * 1.7f * tip * st
              val nx = x + sin(a) * st; val ny = y + cos(a) * st; v = max(v, stem(u, h, x, y, nx, ny, .38f))
              if (s > .6f && s < L - .7f) { val lf = (1.7f - 1.3f * s / L) * (1 - curl * .6f) * k; val tx = sin(a); val ty = cos(a); val px = ty; val py = -tx
                for (side in listOf(1f, -1f)) v = max(v, .95f * solid(seg(u, h, nx, ny, nx + side * px * lf + tx * lf * .45f, ny + side * py * lf + ty * lf * .45f) - .3f)) }
              x = nx; y = ny } } }
        else -> { val H = stg(floatArrayOf(0f, 1.8f, 4f, 6.4f, 7.4f), g); val rc = .7f + .7f * e(g, 1f, 3f)
          if (g > .05f) { val d = seg(u, h, 0f, rc, 0f, max(rc, H - rc)) - rc; v = max(v, solid(d) * (if (rc > 1f && abs(u) in .35f..1f) .62f else .92f)) }
          val k = e(g, 2.6f, 3.6f); if (k > 0) { val ly = H * .4f; val ry = H * .58f; val r = .72f
            v = max(v, .92f * max(max(solid(seg(u, h, 0f, ly, -2.5f, ly) - r * k), solid(seg(u, h, -2.5f, ly, -2.5f, ly + 2.7f * k) - r * k)), max(solid(seg(u, h, 0f, ry, 2.4f, ry) - r * k), solid(seg(u, h, 2.4f, ry, 2.4f, ry + 1.9f * k) - r * k)))) }
          val b = e(g, 3.4f, 4f); if (b > 0) for ((fx, fy) in listOf(0f to .8f, -.95f to .35f, .95f to .35f)) v = max(v, solid(hypot(u - fx, h - H - fy) - .55f * b)) } }
      return v }
    /** The rain cloud, as soft round puffs. */
    private val PUFFS = listOf(Triple(-8.5f, 4f, 2f), Triple(-4.6f, 3.3f, 2.7f), Triple(0f, 2.8f, 3.2f), Triple(4.4f, 3.4f, 2.6f), Triple(8.3f, 4f, 2.1f))
    private val tallest = mapOf("sunflower" to 20.5f, "tulip" to 12.6f, "daisy" to 8.6f, "fern" to 9.6f, "cactus" to 8.6f)
    /** The plant as a 24 by 24 picture, for when he looks back at it on his own face. */
    fun picture(p: Kept.Plant): List<String> { val g = p.stage().toFloat(); val sc = max((tallest[p.kind] ?: 12f) / 20.5f, .42f)
      return List(24) { y -> String(CharArray(24) { x -> if (y >= 22) '#' else if (shape(p.kind, g, (x - 11.5f) * sc, (21.5f - y) * sc) > .42f) '#' else '.' }) } }
    val tilts by lazy { Store.app.getSystemService(SensorManager::class.java)?.let { it.getDefaultSensor(Sensor.TYPE_GRAVITY) != null || it.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null } == true }
  }

  override val title = "Our garden"; override val bye = "Our garden is resting"; override val melt = Melt.DOWN
  override val about get() = "Our garden, drawn in lights. " + if (Kept.plants.isEmpty()) "Nothing is planted yet. Choose a seed below, then choose an empty spot." else "${Kept.plants.size} plants. Each spot can be chosen to hear about it. Rain, from tilting the phone or the Rain button, helps them grow a step on each day it rains."
  var kind by mutableStateOf(KINDS.map { it.first }.minByOrNull { k -> Kept.plants.count { it.kind == k } } ?: "sunflower")
  private var pan = 0f; private var panTo by mutableFloatStateOf(0f); private var pan0 = 0f; private var x0 = 0f; private var dragging = false; private var dragRain = -1f
  var raining by mutableStateOf(false)
  private val g = HashMap<String, Float>(); private val goal = HashMap<String, Float>(); private val wet = HashMap<String, Float>(); private val perk = HashMap<String, Float>(); private val fall = HashMap<String, Float>(); private val plenty = HashSet<String>()
  private val drops = ArrayList<FloatArray>(); private val splash = ArrayList<FloatArray>(); private var acc = 0f
  private var cx = 18f; private var cloud = 0f; private var wasRain = false; private var start = -1f; private var lastAct = 0f; private var now = 0f
  private var grew = listOf<Kept.Plant>(); private var peekAt = -99f; private var peekJoy = false; private var calmTwinkle = 0f
  private val plots get() = max(5, (Kept.plants.maxOfOrNull { it.plot } ?: -1) + 2)
  private val maxPan get() = (plots - 5) * PLOT
  private fun plotX(k: Int) = 4f + PLOT * k - pan
  init { val p = Kept.plants; line = if (p.isEmpty()) "Let's plant something. Tap a bare spot." else "Hello, little ones."
    p.maxByOrNull { it.at }?.let { panTo = ((it.plot / 5) * 5 * PLOT).coerceIn(0f, maxPan); pan = panTo } }

  override fun step(t: Float, dt: Float, out: FloatArray, face: Faces): Int { now = t; val calm = Brain.calm
    if (start < 0) { start = t; lastAct = t; val today = Kept.today()
      Kept.plants.forEach { p -> val s = p.stage(today); g[p.id] = min(p.seen, s).toFloat(); goal[p.id] = s.toFloat() }; grew = Kept.plants.filter { it.stage(today) > it.seen }
      grew.maxByOrNull { it.stage() }?.let { panTo = ((it.plot / 5) * 5 * PLOT).coerceIn(0f, maxPan); pan = panTo } }
    // what grew while we were away is shown once the garden is in view
    if (grew.isNotEmpty() && t - start > 1.9f) { val p = grew.maxByOrNull { it.stage() }!!; val s = p.stage(); val name = Kept.kindName(p.kind).lowercase()
      line = if (s >= 4 && p.kind == "fern") "Our fern unfurled!" else if (s >= 4) "Our $name opened!" else if (grew.size > 1) "Look! Our garden grew." else "Look! Our $name grew."
      grew.forEach { Kept.looked(it.id, it.stage()) }; grew = emptyList(); peekAt = t + 1.6f; peekJoy = true; Sound.play(R.raw.sig_glad, .45f); Feel.tick(.4f) }
    // rain: from tilting the phone, the Rain button, or a finger on the sky
    val dx = -Motion.gx / 9.8f; val tiltR = if (tilts) smooth(.28f, .55f, abs(dx)) else 0f
    val r = max(tiltR, if (raining || dragRain >= 0) 1f else 0f)
    val tx = if (raining) 18f else if (dragRain >= 0) dragRain else 18f + sign(dx) * ((abs(dx) - .4f) * 24f).coerceIn(0f, 7f)
    cx += (tx - cx) * (1 - exp(-dt * if (calm) 9f else 1.6f)); cloud += ((if (r > 0) 1f else 0f) - cloud) * (1 - exp(-dt * if (r > 0) 1.7f else .8f))
    if (r > 0 && !wasRain) { line = "Pitter patter."; lastAct = t }; wasRain = r > 0; if (r > 0) lastAct = t
    if (cloud > .55f && r > 0) { acc += dt * 30f * r; while (acc >= 1f) { acc -= 1f
      val x = cx + (Random.nextFloat() - .5f) * 19f
      if (calm) { drops += floatArrayOf(x, 6f + Random.nextFloat() * 16f, 0f, 0f, 0f); land(x) } else drops += floatArrayOf(x, 5.2f, dx * 4f, 15f + Random.nextFloat() * 5f, 0f) } }
    val iter = drops.iterator(); while (iter.hasNext()) { val d = iter.next(); d[4] += dt
      if (calm) { if (d[4] > .45f) iter.remove() } else { d[0] += d[2] * dt; d[1] += d[3] * dt; if (d[1] >= GROUND - .2f) { iter.remove(); splash += floatArrayOf(d[0], 0f); land(d[0]) } } }
    splash.removeAll { s -> s[1] += dt; s[1] > .32f }
    // growth, pans and wiggles ease along
    var moving = drops.isNotEmpty() || splash.isNotEmpty() || cloud > .01f && cloud < .99f || dragging
    Kept.plants.forEach { p -> val a = g[p.id] ?: 0f; val b = goal[p.id] ?: p.stage().toFloat(); val wait = t - start < 1.9f
      if (!wait && abs(b - a) > .002f) { g[p.id] = a + sign(b - a) * min(abs(b - a), dt * if (calm) 2.5f else .42f); moving = true } else if (!wait) g[p.id] = b
      perk[p.id]?.let { k -> val n = k * exp(-dt * 1.6f); if (n < .01f) perk.remove(p.id) else { perk[p.id] = n; moving = true } }
      fall[p.id]?.let { y -> val n = y + dt * 19f; if (n >= GROUND - .45f) { fall.remove(p.id); Sound.play(R.raw.sig_tap, .45f, .78f); Feel.tap(.35f) } else { fall[p.id] = n; moving = true } } }
    if (!dragging) { val n = pan + (panTo - pan) * (1 - exp(-dt * 6f)); if (abs(n - pan) > .002f) moving = true; pan = if (abs(panTo - n) < .01f) panTo else n }
    val wind = if (calm) 0f else sat1(1 - (t - lastAct) / 30f)
    draw(out, t, wind)
    return if (moving) 2 else if (wind > 0f) 1 else 0 }

  private fun draw(out: FloatArray, t: Float, wind: Float) { val shown = Kept.plants.filter { plotX(it.plot) in -5f..41f }; val taken = shown.map { it.plot }.toSet()
    val sunA = t * .05f * wind
    for (j in 0 until ROWS) for (i in 0 until COLS) { var v: Float
      if (j >= 23) v = (if (j == 23) .40f else .24f) + .13f * hash(floor(i + pan).toInt(), j)
      else { v = .045f + .02f * hash(i, j)
        val sd = hypot(i - 32.4f, j - 3.6f); val sun = (1 - .8f * cloud); if (sd < 2f) v = max(v, .85f * sun * cover(sd - 1.5f)) else if (sd < 3.6f) { val a = atan2(j - 3.6f, i - 32.4f) + sunA; if (cos(8 * a) > .55f) v = max(v, .42f * sun * cover(abs(sd - 2.9f) - .4f)) }
        if (cloud > .01f) { var c = 0f; for ((px, py, pr) in PUFFS) c = max(c, cover(hypot(i - cx - px, (j - py) * 1.2f) - pr)); c *= sat1(5.7f - j)
          v = max(v, (.5f + .08f * hash(i + 3, j)) * c * cloud) } }
      // little beds to plant in
      if (j == 22) for (k in 0 until plots) if (k !in taken) { val x = plotX(k); if (abs(i - x) <= 1.1f) v = max(v, .2f) }
      for (p in shown) { val x = plotX(p.plot); val u = i - x; if (abs(u) > 5f) continue; val h = GROUND - j; val pk = perk[p.id] ?: 0f
        val sw = wind * .5f * sin(t * .8f + p.plot * 1.3f) + pk * .7f * sin(t * 9f); val f = fall[p.id]
        val pv = if (f != null) (if (hypot(u, j - f) < .9f) .95f * cover(hypot(u, j - f) - .5f) else 0f) else shape(p.kind, g[p.id] ?: 0f, u - sw * (h / 10f).pow(2) * 1.6f, h)
        v = max(v, min(1f, pv * (1 + .3f * pk))) }
      out[j * COLS + i] = v }
    for (d in drops) { if (Brain.calm) { val k = sin(PI.toFloat() * d[4] / .45f); val q = d[1].roundToInt() * COLS + d[0].roundToInt(); if (d[0].roundToInt() in 0 until COLS && d[1].roundToInt() in 0 until ROWS) out[q] = max(out[q], .7f * k); continue }
      val tx = d[0] - d[2] * .09f; val ty = d[1] - d[3] * .09f
      for (j in floor(ty).toInt() - 1..ceil(d[1]).toInt() + 1) for (i in floor(min(d[0], tx)).toInt() - 1..ceil(max(d[0], tx)).toInt() + 1) if (i in 0 until COLS && j in 0 until min(ROWS, 23)) { val q = j * COLS + i; out[q] = max(out[q], .82f * cover(seg(i.toFloat(), j.toFloat(), d[0], d[1], tx, ty) - .3f)) } }
    for (s in splash) { val k = 1 - s[1] / .32f; val x = s[0].roundToInt(); for ((dx, b) in listOf(-1 to .55f, 1 to .55f, 0 to .35f)) { val i = x + dx; if (i in 0 until COLS) { val q = 22 * COLS + i; out[q] = max(out[q], b * k) } } } }

  /** A drop reached the soil: the plant in that spot drinks. */
  private fun land(x: Float) { val k = ((x + pan - 4f) / PLOT).roundToInt(); val p = Kept.plants.firstOrNull { it.plot == k } ?: return; if (p.id in fall) return
    val w = (wet[p.id] ?: 0f) + 1f; wet[p.id] = w; if (w < 18f) return; wet[p.id] = -40f
    val was = p.stage(); val first = Kept.rained(p.id); val name = Kept.kindName(p.kind).lowercase()
    if (first && was == 0) { goal[p.id] = 1f; Kept.looked(p.id, 1); line = "Oh! Our $name is sprouting."; perk[p.id] = .6f; Sound.play(R.raw.sig_wow, .4f, 1.1f); Feel.tick(.5f); peekAt = now + .9f; peekJoy = true }
    else if (first) { perk[p.id] = 1f; line = if (was >= 4) "Mm. It loves the rain." else "Mm, a good drink. It'll grow overnight."; Sound.play(R.raw.sig_hum, .4f, 1.25f); Feel.grain(.45f) }
    else if (plenty.add(p.id)) line = "Our $name has had plenty for today." }
  private fun put(k: Int) { if (Kept.plants.size >= Kept.MAX_PLANTS) { line = "That's every spot we have."; return }
    val p = Kept.plant(kind, k); g[p.id] = 0f; goal[p.id] = 0f; fall[p.id] = -1.5f; lastAct = now
    line = "A ${Kept.kindName(kind).lowercase()} seed. " + if (tilts) "Tip me to one side for rain." else "Hold Rain for a little shower." }
  private fun look(p: Kept.Plant) { perk[p.id] = 1f; lastAct = now; Feel.grain(.35f)
    line = "Our ${Kept.kindName(p.kind).lowercase()}, planted ${Kept.day(p.at)}. It's ${Kept.stageWords(p.kind, p.stage())}." }

  override fun down(x: Float, y: Float) { x0 = x; pan0 = pan; dragging = false; lastAct = now; if (!tilts && y < 19f) dragRain = x }
  override fun move(x: Float, y: Float) { if (dragRain >= 0) { dragRain = x.coerceIn(4f, 32f); return }; dragging = true; pan = (pan0 - (x - x0)).coerceIn(-2f, maxPan + 2f) }
  override fun up(tap: Boolean) { dragRain = -1f
    if (dragging) { dragging = false; panTo = ((pan / PLOT).roundToInt() * PLOT).coerceIn(0f, maxPan); return }
    if (tap) tapAt(((x0 + pan - 4f) / PLOT).roundToInt()) }
  private fun tapAt(k: Int) { if (k < 0 || k >= plots) return; val p = Kept.plants.firstOrNull { it.plot == k }; if (p != null) look(p) else put(k) }
  override fun peek(t: Float): Pose? { val q = t - peekAt; if (q !in 0f..3.6f) return null; val k = smooth(0f, .9f, q) * (1 - smooth(2.6f, 3.6f, q))
    return Pose(x = 32f - 6.4f * k, y = 1.2f, lx = -3.2f, ly = .6f, hL = if (peekJoy) 3.9f else 3.4f, hR = 3.4f) }
  override fun close() { Kept.plants.forEach { p -> val s = p.stage(); if (s > p.seen) Kept.looked(p.id, s) } }

  @Composable override fun Panel(s: Skin) {
    BasicText("Next seed", style = s.t(15, 700))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { KINDS.forEach { (k, n) -> Chip(n, kind == k, s) { kind = k; line = "A ${n.lowercase()} next. Tap a bare spot." } } }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
      Press("Rain", s, Modifier.weight(1f), { raining = it }) { raining = true; Brain.scope.launch { delay(3500); raining = false } }
      if (maxPan > 0f) { Chip("◀", false, s, Modifier.semantics { contentDescription = "Further left in the garden" }) { panTo = (panTo - PLOT * 5).coerceIn(0f, maxPan) }
        Chip("▶", false, s, Modifier.semantics { contentDescription = "Further right in the garden" }) { panTo = (panTo + PLOT * 5).coerceIn(0f, maxPan) } } }
    BasicText(if (tilts) "Tip me to one side and it rains. Rain helps them grow a step each day." else "This phone can't feel tilting. Hold Rain, or brush the sky with a finger.", style = s.t(16, 500, lh = 1.3f)) }
  /** For screen readers: every spot in view is a button of its own. */
  @Composable override fun BoxScope.Overlay(cell: Dp, ox: Dp, oy: Dp) { val p0 = panTo
    for (k in 0 until plots) { val x = 4f + PLOT * k - p0; if (x < 0f || x > COLS - 1f) continue; val p = Kept.plants.firstOrNull { it.plot == k }
      Box(Modifier.offset(ox + cell * (x - 2.5f), oy + cell * 2f).size(cell * 6f, cell * 22f).semantics { contentDescription = p?.let { "${Kept.kindName(it.kind)}, planted ${Kept.day(it.at)}, ${Kept.stageWords(it.kind, it.stage())}" } ?: "A bare spot"
        role = Role.Button; onClick(if (p == null) "Plant a ${Kept.kindName(kind).lowercase()} seed here" else "Look at it") { tapAt(k); true } }) } }
}
