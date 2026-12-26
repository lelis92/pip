package com.arbos.pip

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.*

/** Sand: slow lines drawn with a finger, lit from the top left, and tilting smooths them away like sand settling. The last pattern stays only if they keep it. */
class Sand : Pastime("sand") {
  companion object { const val NX = COLS * 2; const val NY = ROWS * 2 }
  override val title = "Sand"; override val bye = "That was peaceful"; override val melt = Melt.DOWN
  override val about get() = "Sand made of lights. Drag a finger to draw slow lines in it. " + (if (Garden.tilts) "Tilt the phone, or choose Smooth it, to smooth them away." else "Choose Smooth it to smooth them away.") + " It is mostly for the eyes and the fingertips; there is nothing to win."
  private var h = FloatArray(NX * NY); private var tmp = FloatArray(NX * NY)
  var kept by mutableStateOf(false); private set
  private var pressed = false; private var fx = 0f; private var fy = 0f; private var px = 0f; private var py = 0f; private var travel = 0f; private var any = false; private var hinted = false
  private var bx = 0f; private var by = 0f; private var first = true; private var sweep = -99f; private var wasFlow = false; private var grains = 0f; private var now = 0f; private var peekAt = -99f
  init { Kept.ensure(); val k = Kept.sand; val d = Kept.draft
    if (k != null && k.size == NX * NY) { unpack(k); kept = true; any = true; line = "Here's our sand, as you left it." }
    else if (d != null && d.size == NX * NY) { unpack(d); any = true; line = "Your lines are still here." }
    else line = "Draw slow lines with your finger." }
  private fun pack() = ByteArray(NX * NY) { ((h[it].coerceIn(-1.2f, .8f) + 1.2f) / 2f * 255f).roundToInt().toByte() }
  private fun unpack(b: ByteArray) { for (q in h.indices) h[q] = (b[q].toInt() and 255) / 255f * 2f - 1.2f }
  private fun keepNow() { if (kept) Kept.keepSand(pack()) else Kept.sandDraft(if (any) pack() else null) }

  override fun step(t: Float, dt: Float, out: FloatArray, face: Faces): Int { now = t
    if (first) { first = false; bx = Motion.gx; by = Motion.gy }
    val k = 1 - exp(-dt / 4f); bx += (Motion.gx - bx) * k; by += (Motion.gy - by) * k
    val tx = -(Motion.gx - bx) / 9.8f; val ty = (Motion.gy - by) / 9.8f; val m = hypot(tx, ty)
    val flow = if (Garden.tilts) smooth(.12f, .38f, m) else 0f
    var busy = 0
    // the line follows the finger a little behind, so it comes out slow and round
    if (pressed) { val nx = px + (fx - px) * (1 - exp(-dt * 8f)); val ny = py + (fy - py) * (1 - exp(-dt * 8f)); val l = hypot(nx - px, ny - py)
      if (l > .01f) { carve(px, py, nx, ny); travel += l; if (travel > .8f) { travel = 0f; Feel.grain(.22f) }; any = true }; px = nx; py = ny; busy = 2 }
    val sweeping = sweep > -98f
    if (flow > 0f || sweeping) { busy = 2
      if (flow > 0f && !wasFlow && any) line = "Shhh…"; wasFlow = flow > 0f
      val a = 1 - exp(-dt * 3.2f * flow); val dirx = if (m > 0) tx / m else 0f; val diry = if (m > 0) ty / m else 0f; val reach = 2.2f * flow; var change = 0f
      if (sweeping) sweep += dt * 15f
      for (y in 0 until NY) for (x in 0 until NX) { val q = y * NX + x; val c = h[q]
        val avg = (h[y * NX + max(0, x - 1)] + h[y * NX + min(NX - 1, x + 1)] + h[max(0, y - 1) * NX + x] + h[min(NY - 1, y + 1) * NX + x]) * .25f
        val up = if (reach > 0f) sample(x - dirx * reach, y - diry * reach) else avg
        val w = if (sweeping) { val lx = (x + .5f) / 2f; 1 - exp(-dt * 12f * smooth(sweep, sweep - 3f, lx)) } else 0f
        val pull = max(a, w); val target = (avg * .55f + up * .45f) * .93f
        val n = c + (target - c) * pull; change += abs(n - c); tmp[q] = n }
      val s = h; h = tmp; tmp = s
      grains += change * dt; if (grains > .9f) { grains = 0f; Feel.grain(.14f) }
      if (sweeping && sweep > COLS + 4f) { sweep = -99f; h.fill(0f) }
      if (any && h.all { abs(it) < .06f }) smoothed() }
    else if (wasFlow) { wasFlow = false; if (any && h.all { abs(it) < .16f }) smoothed() else keepNow() }
    for (j in 0 until ROWS) for (i in 0 until COLS) { val a = (h[2 * j * NX + 2 * i] + h[2 * j * NX + 2 * i + 1] + h[(2 * j + 1) * NX + 2 * i] + h[(2 * j + 1) * NX + 2 * i + 1]) * .25f
      val gx = sample(2f * i + 2f, 2f * j + .5f) - sample(2f * i - 1f, 2f * j + .5f); val gy = sample(2f * i + .5f, 2f * j + 2f) - sample(2f * i + .5f, 2f * j - 1f)
      out[j * COLS + i] = (.42f + (if (a < 0f) .44f * a else 1.05f * a) - (gx * .45f + gy * .6f) * .08f + .03f * hash(i, j)).coerceIn(.05f, 1f) }
    return busy }
  private fun smoothed() { h.fill(0f); any = false; line = "All smooth again."; if (kept) { kept = false; Kept.keepSand(null) } else Kept.sandDraft(null) }
  private fun sample(x: Float, y: Float): Float { val cx = x.coerceIn(0f, NX - 1.001f); val cy = y.coerceIn(0f, NY - 1.001f); val x0 = cx.toInt(); val y0 = cy.toInt(); val fx = cx - x0; val fy = cy - y0
    val a = h[y0 * NX + x0]; val b = h[y0 * NX + x0 + 1]; val c = h[(y0 + 1) * NX + x0]; val d = h[(y0 + 1) * NX + x0 + 1]; return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy }
  /** A groove one light wide with a little ridge of sand pushed up on each side. */
  private fun carve(ax: Float, ay: Float, bx: Float, by: Float) { val r = 1.2f; val rim = .8f
    for (y in max(0, ((min(ay, by) - 2.2f) * 2).toInt())..min(NY - 1, ((max(ay, by) + 2.2f) * 2).toInt())) for (x in max(0, ((min(ax, bx) - 2.2f) * 2).toInt())..min(NX - 1, ((max(ax, bx) + 2.2f) * 2).toInt())) {
      val d = seg((x + .5f) / 2f - .25f, (y + .5f) / 2f - .25f, ax, ay, bx, by); val q = y * NX + x
      if (d < r) h[q] = min(h[q], -(1 - (d / r).pow(2))) else if (d < r + rim) h[q] = max(h[q], .42f * sin(PI.toFloat() * (d - r) / rim)) } }

  override fun down(x: Float, y: Float) { pressed = true; fx = x; fy = y; px = x; py = y; travel = 0f }
  override fun move(x: Float, y: Float) { fx = x; fy = y }
  override fun up(tap: Boolean) { pressed = false; if (!any) return
    if (!hinted) { hinted = true; line = if (Garden.tilts) "Tip me gently to smooth it away." else "Smooth it lets it all go." }; keepNow() }
  override fun peek(t: Float): Pose? { val q = t - peekAt; if (q !in 0f..3.4f) return null; val k = smooth(0f, .9f, q) * (1 - smooth(2.5f, 3.4f, q))
    return Pose(x = -32f + 4.9f * k, y = 1f, lx = 3.2f, ly = .8f, joy = .9f, hL = 3.5f, hR = 3.5f) }
  override fun close() { if (kept) Kept.keepSand(pack()) else Kept.sandDraft(null) }

  @Composable override fun Panel(s: Skin) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
      Btn(if (kept) "Kept" else "Keep it", s, Modifier.weight(1f).semantics { selected = kept; stateDescription = if (kept) "I'm keeping this pattern" else "Not kept" }, fill = kept) {
        if (!kept) { if (!any) { line = "There's nothing to keep yet." } else { kept = true; Kept.keepSand(pack()); line = "I'll keep this one."; peekAt = now + .4f; Feel.tick(.4f) } }
        else { kept = false; Kept.keepSand(null); Kept.sandDraft(pack()); line = "All right. I won't keep it." } }
      Btn("Smooth it", s, Modifier.weight(1f)) { if (any) { sweep = -3f; line = "Shhh…" } else line = "It's already smooth." } }
    BasicText(if (Garden.tilts) "Tip me gently to smooth it, or let Smooth it do it." else "This phone can't feel tilting, so Smooth it does it.", style = s.t(16, 500, lh = 1.3f)) }
}
