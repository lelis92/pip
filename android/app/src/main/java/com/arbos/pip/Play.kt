package com.arbos.pip

import android.view.HapticFeedbackConstants as Hap
import android.content.Intent
import android.os.*
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import org.json.JSONObject
import kotlin.math.*

/** Small calming pastimes played on his face, in his own lights. No scores, no timers, no losing: only what we make, and he keeps it. */
object Play {
  val KEYS = listOf("breathe", "garden", "sky", "sand", "hum")
  private val NAMES = mapOf("breathe" to "breathe with me", "garden" to "our garden", "sky" to "our sky", "sand" to "the sand", "hum" to "humming")
  /** "choose" for the choice page, a pastime while one is open, null otherwise. */
  var on by mutableStateOf<String?>(null); private set
  /** The pastime on his face, also while it melts back into him. */
  var scene by mutableStateOf<Pastime?>(null); private set
  var leaving by mutableStateOf(false); private set
  val choosing get() = on == "choose"
  private var seen: String? = null
  /** Something new came in, or a question waits, since we started. It is only shown quietly; they finish first. */
  val news get() = Brain.log.lastOrNull { !it.mine }?.id.let { it != null && it != seen }
  val status get() = if (choosing) "Shall we play?" else scene?.status ?: "Pip"
  /** How much of the screen the lights take. */
  fun share(tall: Dp) = if (choosing) (if (tall < 640.dp) .17f else .25f) else if (tall < 640.dp) .40f else .47f

  fun open(k: String) { if (k != "choose" && k !in KEYS) return; Kept.ensure()
    if (on == null) seen = Brain.log.lastOrNull { !it.mine }?.id
    if (k == "choose") { if (scene == null) on = k; return }
    if (scene?.key == k && !leaving) return
    scene?.close(); leaving = false; scene = when (k) { "breathe" -> Breath(); "garden" -> Garden(); "sky" -> Sky(); "sand" -> Sand(); else -> Hum() }; on = k
    if (Brain.mood == Mood.SLEEP) Brain.settle() }
  /** One tap or the back gesture. What was made is kept at once, then the scene melts back into his face. */
  fun leave() { val sc = scene ?: return close(); if (leaving) return; sc.close(); leaving = true; Feel.stop()
    Brain.scope.launch { delay(2500); if (leaving && scene === sc) finish() } }
  /** From the choice page back to him. */
  fun close() { if (scene == null) { on = null; Brain.catchUp() } }
  fun finish() { val sc = scene; scene = null; leaving = false; on = null; Brain.catchUp()
    if (sc != null && Brain.ask == null && !news) { Brain.tone = "tender"; Brain.toneAt = System.currentTimeMillis(); Brain.status = sc.bye } }

  /** The agent's way in: open one when asked, or hear what is kept. */
  suspend fun act(o: JSONObject): Did { val w = o.optString("do")
    if (w == "remember") return Kept.summary()
    if (w !in KEYS) return Did(false, "play takes do: breathe, garden, sky, sand, hum, or remember for what is kept.")
    val what = NAMES[w]!!
    if (Brain.front) { if (Voice.on) return Did(false, "They're talking to me right now, so I didn't open $what. Ask again in a moment.")
      open(w); return Did(true, "${what.replaceFirstChar { it.uppercase() }} is open on Pip's face now. One tap or the back gesture leaves it. Let them be; there's nothing to win and no need to check on them.") }
    return Hands.show(Intent(Store.app, MainActivity::class.java).putExtra("play", w), what) ?: Did(true, "${what.replaceFirstChar { it.uppercase() }} is open on Pip's face now.") }
}

/** One pastime. It draws into his lights, takes touches in light units, and says one line at a time. */
abstract class Pastime(val key: String) {
  abstract val title: String
  open val status get() = title
  open val bye = "That was nice"
  /** How his face goes into the scene and comes back. */
  open val melt = Melt.DOWN
  /** What a screen reader hears about the scene itself. */
  abstract val about: String
  var line by mutableStateOf("")
  /** Fills out with a brightness for every light. 0 means nothing moves, 1 a gentle shimmer, 2 full frame rate. */
  abstract fun step(t: Float, dt: Float, out: FloatArray, face: Faces): Int
  open fun down(x: Float, y: Float) {}
  open fun move(x: Float, y: Float) {}
  open fun up(tap: Boolean) {}
  /** He looks in from the edge now and then. Null when he is not peeking. */
  open fun peek(t: Float): Pose? = null
  /** Called once when leaving; what was made is kept here. */
  open fun close() {}
  @Composable abstract fun Panel(s: Skin)
  @Composable open fun BoxScope.Overlay(cell: Dp, ox: Dp, oy: Dp) {}
}
enum class Melt { DOWN, UP, SOFT }

/** His face as lights, for scenes that keep him in them. bare leaves out the shimmer around him. */
class Faces { private val f = LightFace().apply { bare = true }; private val inp = LightInput(); private var at = -99f
  fun draw(p: Pose, t: Float, out: FloatArray) { f.hold = p
    // after a while away he arrives already in place, instead of sliding over from the middle
    if (t - at > 1f) repeat(50) { f.step(t - 1f + it * .02f, inp, true, out) }; at = t; f.step(t, inp, true, out) } }

// ---- small helpers for drawing in lights
fun sat1(v: Float) = v.coerceIn(0f, 1f)
fun hash(i: Int, j: Int): Float { val n = sin(i * 12.9898f + j * 78.233f) * 43758.547f; return n - floor(n) }
fun smooth(a: Float, b: Float, x: Float): Float { val k = sat1((x - a) / (b - a)); return k * k * (3 - 2 * k) }
/** Distance from a point to a segment. */
fun seg(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float { val vx = bx - ax; val vy = by - ay; val l = vx * vx + vy * vy
  val h = if (l < 1e-6f) 0f else sat1(((px - ax) * vx + (py - ay) * vy) / l); return hypot(px - ax - vx * h, py - ay - vy * h) }
/** How much of a light a shape of this signed distance covers, about. */
fun cover(d: Float) = sat1(.5f - d)
fun easeInOut(x: Float): Float { val k = sat1(x); return if (k < .5f) 4 * k * k * k else 1 - (-2 * k + 2).pow(3) / 2 }

/** Touches you can feel, made to match what is seen. All of it respects the vibration setting. */
object Feel {
  private val v by lazy { Store.app.getSystemService(VibratorManager::class.java)?.defaultVibrator }
  private fun ok() = Brain.haptics && v?.hasVibrator() == true
  private fun prim(p: Int, k: Float) = v!!.areAllPrimitivesSupported(p).also { if (it) v!!.vibrate(VibrationEffect.startComposition().addPrimitive(p, k.coerceIn(0f, 1f)).compose()) }
  /** A grain: the lightest touch there is. */
  fun grain(k: Float = .3f) { if (!ok()) return; if (!prim(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, k) && k > .5f) v!!.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)) }
  fun tick(k: Float = .5f) { if (!ok()) return; if (!prim(VibrationEffect.Composition.PRIMITIVE_TICK, k)) v!!.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)) }
  fun tap(k: Float = .6f) { if (!ok()) return; if (!prim(VibrationEffect.Composition.PRIMITIVE_CLICK, k)) v!!.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)) }
  /** A soft swell from one strength to another, the way the light swells. Phones that can't vary strength get one tick at the start. */
  fun swell(ms: Long, a: Float, b: Float) { if (!ok()) return; val x = v!!; if (!x.hasAmplitudeControl()) { tick(.4f); return }
    val n = (ms / 40).toInt().coerceAtLeast(2); val amp = IntArray(n) { i -> val u = i / (n - 1f); val e = (1 - cos(PI.toFloat() * u)) / 2; ((a + (b - a) * e) * 255).roundToInt().coerceIn(0, 255) }
    x.vibrate(VibrationEffect.createWaveform(LongArray(n) { 40L }, amp, -1)) }
  fun stop() { runCatching { v?.cancel() } }
}

/** The lights while a pastime is open: his face melts into the scene and back, and the frame rate drops when nothing moves. Nothing runs out of sight. */
@Composable fun PlayLights(m: Modifier, s: Skin) {
  val sc = Play.scene ?: return
  val face0 = remember { LightFace() }; val faces = remember { Faces() }; val peekFace = remember { Faces() }; val none = remember { LightInput() }
  val out = remember { FloatArray(COLS * ROWS) }; val sb = remember { FloatArray(COLS * ROWS) }; val fb = remember { FloatArray(COLS * ROWS) }; val pb = remember { FloatArray(COLS * ROWS) }; val prev = remember { FloatArray(COLS * ROWS) }
  var frame by remember { mutableIntStateOf(0) }; val owner = LocalLifecycleOwner.current; val view = LocalView.current
  val origin = remember(sc) { System.nanoTime() }; val clock = remember(sc) { floatArrayOf(0f, -1f, -1f) } // now, entered, left
  DisposableEffect(sc) { view.keepScreenOn = sc is Breath; onDispose { view.keepScreenOn = false; Feel.stop() } }
  LaunchedEffect(sc) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
    var last = (System.nanoTime() - origin) / 1e9f
    while (isActive) {
      val t = (System.nanoTime() - origin) / 1e9f; val dt = (t - last).coerceIn(0f, .05f); last = t; clock[0] = t
      if (clock[1] < 0) clock[1] = t; if (Play.leaving && clock[2] < 0) clock[2] = t
      val busy = sc.step(t, dt, sb, faces)
      val calm = Brain.calm; val inT = if (calm) .7f else 1.7f; val outT = if (calm) .6f else 1.25f
      val k = if (clock[2] >= 0) 1 - (t - clock[2]) / outT else (t - clock[1]) / inT
      if (clock[2] >= 0 && k <= 0f) { Play.finish(); break }
      val moving = k < 1f
      if (moving) { face0.hold = Pose(); face0.step(t, none, true, fb); blend(out, fb, sb, easeInOut(k), if (calm) null else sc.melt) } else System.arraycopy(sb, 0, out, 0, out.size)
      val pk = if (moving || calm) null else sc.peek(t)
      if (pk != null) { peekFace.draw(pk, t, pb); for (q in out.indices) out[q] = max(out[q], pb[q]) }
      if (busy > 0 || moving || pk != null || changed(out, prev)) { frame++; System.arraycopy(out, 0, prev, 0, out.size) }
      if (busy >= 2 || moving || pk != null) withFrameNanos { } else if (busy == 1) { withFrameNanos { }; withFrameNanos { } } else delay(160L)
    } } }
  BoxWithConstraints(m) { val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat(); val cell = min(w / COLS, h / ROWS); val ox = (w - cell * COLS) / 2; val oy = (h - cell * ROWS) / 2; val d = LocalDensity.current
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = sc.about }.pointerInput(sc) {
      awaitEachGesture { val dn = awaitFirstDown(); if (Play.leaving) return@awaitEachGesture; dn.consume(); val p0 = dn.position; var moved = false
        sc.down((p0.x - ox) / cell - .5f, (p0.y - oy) / cell - .5f)
        while (true) { val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == dn.id } ?: break; if (!c.pressed) break
          if (!moved && (c.position - p0).getDistance() > viewConfiguration.touchSlop) moved = true
          if (moved) sc.move((c.position.x - ox) / cell - .5f, (c.position.y - oy) / cell - .5f); c.consume() }
        sc.up(!moved) } }) {
      frame; val ink = s.ink
      for (j in 0 until ROWS) for (i in 0 until COLS) { val r = cell * .90f * out[j * COLS + i]; if (r > .4f) drawRoundRect(ink, Offset(ox + i * cell + (cell - r) / 2, oy + j * cell + (cell - r) / 2), Size(r, r), CornerRadius(r * .22f)) } }
    with(sc) { Overlay(with(d) { cell.toDp() }, with(d) { ox.toDp() }, with(d) { oy.toDp() }) } }
}
private fun changed(a: FloatArray, b: FloatArray): Boolean { for (q in a.indices) if (abs(a[q] - b[q]) > .004f) return true; return false }
/** His face (f) and the scene (g) at progress k: the face runs down into the ground, floats up into the sky, or dissolves in place. */
private fun blend(out: FloatArray, f: FloatArray, g: FloatArray, k: Float, how: Melt?) {
  for (j in 0 until ROWS) for (i in 0 until COLS) { val q = j * COLS + i
    if (how == null) { out[q] = f[q] + (g[q] - f[q]) * k; continue }
    val show = sat1((k * 1.55f - .35f - .4f * hash(j, i)) / .25f)
    out[q] = when (how) {
      Melt.SOFT -> f[q] * (1 - show) + g[q] * show
      else -> { val c = sat1((k - .28f * hash(i, 7)) / .66f); val off = c * c * 17f * if (how == Melt.DOWN) 1 else -1; val y = j - off; val y0 = floor(y).toInt(); val fr = y - y0
        fun at(r: Int) = if (r in 0 until ROWS) f[r * COLS + i] else 0f
        val face = (at(y0) * (1 - fr) + at(y0 + 1) * fr) * (1 - smooth(.4f, 1f, c)); max(face, g[q] * show) } } } }

// ---- getting there
/** The small way in, beside the settings. */
@Composable fun PlayEntry(s: Skin) { val b = buzz()
  Box(Modifier.padding(end = 6.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = "Choose something calm to do together") { b(Hap.CONTEXT_CLICK); Play.open("choose") }.heightIn(min = 48.dp).padding(horizontal = 4.dp), Alignment.Center) {
    BasicText("Play", Modifier.border(2.dp, s.ink, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 5.dp), s.t(16, 800, lh = 1.2f)) } }

private val CHOICES = listOf(
  Triple("breathe", "Breathe with me", "My light swells and fades. Breathe along, slowly."),
  Triple("garden", "Our garden", "Plant seeds of light. A little rain, and they grow over the days."),
  Triple("sky", "Our sky", "Join stars into a shape and give it a name."),
  Triple("sand", "Sand", "Draw slow lines. Tilt me to smooth them away."),
  Triple("hum", "Humming", "Tap a little tune and I'll hum it back."))

@Composable fun PlayPanel(s: Skin) {
  BackHandler(!Brain.covered) { if (Play.choosing) Play.close() else Play.leave() }
  val sc = Play.scene
  if (sc == null) Choose(s) else Column(Modifier.fillMaxSize().padding(top = 10.dp)) {
    Notice(s)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
      AnimatedContent(sc.line, transitionSpec = { fadeIn(tween(if (Brain.calm) 200 else 700, 150)) togetherWith fadeOut(tween(if (Brain.calm) 150 else 350)) }, label = "line") { l ->
        BasicText(l, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, s.t(30, 800, lh = 1.12f)) }
      sc.Panel(s) }
    Btn("Done", s, Modifier.fillMaxWidth().padding(top = 8.dp), fill = true) { Play.leave() } } }

/** Something came while we play: said quietly, and it waits for them. */
@Composable private fun Notice(s: Skin) { val q = Brain.ask != null; val n = Play.news; if (!q && !n) return
  Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).border(2.dp, s.ink, RoundedCornerShape(8.dp)).padding(start = 14.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
    BasicText(if (q) "There's a question for you, whenever you're ready." else "Something came for you. It'll keep.", Modifier.weight(1f).padding(vertical = 8.dp), s.t(17, 700, lh = 1.25f))
    BasicText(if (q) "Answer" else "See it", Modifier.clickable(role = Role.Button) { Play.leave() }.heightIn(min = 48.dp).wrapContentHeight().padding(horizontal = 14.dp), s.t(17, 800)) } }

@Composable private fun Choose(s: Skin) { val b = buzz(); val t by miniClock()
  Column(Modifier.fillMaxSize().padding(top = 10.dp)) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(4.dp)) {
      BasicText("What shall we do?", Modifier.semantics { heading() }.padding(bottom = 6.dp), s.t(34, 800, lh = 1.1f))
      CHOICES.forEach { (k, name, words) ->
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); Play.open(k) }.semantics(mergeDescendants = true) { }.padding(vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
          Canvas(Modifier.size(66.dp, 52.dp).clearAndSetSemantics { }) { val n = 11; val r = 8; val u = min(size.width / n, size.height / r); val x0 = (size.width - u * n) / 2; val y0 = (size.height - u * r) / 2
            for (j in 0 until r) for (i in 0 until n) { val v = mini(k, i, j, t); val z = u * .88f * v; if (z > .3f) drawRoundRect(s.ink, Offset(x0 + i * u + (u - z) / 2, y0 + j * u + (u - z) / 2), Size(z, z), CornerRadius(z * .22f)) } }
          Column(Modifier.weight(1f)) { BasicText(name, style = s.t(24, 800, lh = 1.12f)); BasicText(words, style = s.t(16, 500, lh = 1.3f)) } } } }
    Btn("Back", s, Modifier.fillMaxWidth().padding(top = 8.dp)) { Play.close() } } }
/** A slow clock for the little pictures; it stops out of sight and with less movement. */
@Composable private fun miniClock(): State<Float> { val owner = LocalLifecycleOwner.current
  return produceState(2.5f) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { val t0 = SystemClock.uptimeMillis() - (value * 1000).toLong(); while (isActive) { if (!Brain.calm) value = (SystemClock.uptimeMillis() - t0) / 1000f; delay(90) } } } }
/** Each pastime as a tiny live picture, 11 by 8 lights. */
private fun mini(k: String, i: Int, j: Int, t: Float): Float = when (k) {
  "breathe" -> { val b = (1 - cos(t * PI.toFloat() * 2 / 8f)) / 2; val d = hypot(i - 5f, (j - 3.5f) * 1.1f); sat1((1.4f + 2.6f * b - d) / 1.3f) * (.55f + .45f * b) + .1f }
  "garden" -> { val sw = .35f * sin(t * .9f); if (j == 7) .35f + .1f * hash(i, 3) else if (i == 5 && j in 3..6) .7f else if (j == 5 && (i == 4 || i == 6)) .8f else if (abs(i - 5 - sw * .5f) + abs(j - 1.6f) < 1.3f) 1f else if (i == 2 && j == 6) .8f else if (i == 2 && j == 5) .55f else .07f }
  "sky" -> { val st = listOf(1f to 1f, 4f to 2.5f, 7f to 1.5f, 9f to 5f, 5f to 6f); var v = .05f + .05f * hash(i, j)
    for (n in 0 until st.size - 1) { val (ax, ay) = st[n]; val (bx, by) = st[n + 1]; v = max(v, .5f * cover(seg(i.toFloat(), j.toFloat(), ax, ay, bx, by) - .45f)) }
    st.forEachIndexed { n, (x, y) -> if (abs(i - x) < .5f && abs(j - y) < .5f) v = .9f + .1f * sin(t * 1.7f + n * 2f) }; v }
  "sand" -> { val w = sin(i * .6f + t * .4f) * .9f; val g = (j + .5f + w).mod(3.4f); if (g < 1f) .12f else if (g < 1.7f) .72f else .45f }
  else -> { val h = 2 + i / 3; val key = i / 3; val lit = (t * 1.6f).toInt() % 4 == key; if (i % 3 == 2 || 7 - j >= h) .05f else if (lit) 1f else .4f } }

/** A small choice, filled when it is the one picked. */
@Composable fun Chip(label: String, on: Boolean, s: Skin, m: Modifier = Modifier, f: () -> Unit) { val b = buzz()
  Box(m.clip(RoundedCornerShape(8.dp)).then(if (on) Modifier.background(s.ink) else Modifier.border(2.dp, s.ink, RoundedCornerShape(8.dp))).semantics { selected = on }.clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); f() }.heightIn(min = 48.dp).padding(horizontal = 14.dp), Alignment.Center) {
    BasicText(label, style = s.t(16, 700, if (on) s.paper else s.ink, 1.2f)) } }
/** Held down for as long as it should last; a screen reader gets a plain tap that does a short while of it. */
@Composable fun Press(label: String, s: Skin, m: Modifier = Modifier, held: (Boolean) -> Unit, once: () -> Unit) { val b = buzz(); var on by remember { mutableStateOf(false) }
  Box(m.clip(RoundedCornerShape(8.dp)).then(if (on) Modifier.background(s.ink) else Modifier.border(2.dp, s.ink, RoundedCornerShape(8.dp)))
    .semantics(true) { role = Role.Button; contentDescription = label; onClick("$label for a little while") { once(); true } }
    .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); on = true; b(Hap.CLOCK_TICK); held(true); waitForUpOrCancellation(); on = false; held(false) } }
    .heightIn(min = 54.dp).padding(horizontal = 16.dp), Alignment.Center) { BasicText(if (on) "$label…" else label, style = s.t(18, 700, if (on) s.paper else s.ink, 1.2f)) } }
