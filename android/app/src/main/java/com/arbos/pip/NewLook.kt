package com.arbos.pip

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The new look, as a beta anyone can try: Settings, Pip, Look and sound, "New look (beta)". Off unless switched on,
 * so nobody sees a change they did not ask for. It changes only his face in the app (PxFace.kt); the home-screen
 * widget, the background, the alarm screen, his pastimes and the launcher icon keep the old look for now.
 * Switching takes effect at once, both ways, without restarting.
 */
object NewLook {
  const val KEY = "newLook"
  const val TITLE = "New look (beta)"
  const val DEFAULT = false
  /** The line under the setting: what the current choice means. */
  fun line(on: Boolean) = if (on) "I'm round now, in my own little room." else "Try my new round look."
  /** Where the choice is kept. The app's preferences; the tests put their own here. */
  internal var read: () -> Boolean? = { Store.prefs.let { if (it.contains(KEY)) it.getBoolean(KEY, DEFAULT) else null } }
  internal var write: (Boolean) -> Unit = { Store.prefs.edit().putBoolean(KEY, it).apply() }
  private val pref = mutableStateOf<Boolean?>(null)
  var on: Boolean
    get() = pref.value ?: (read() ?: DEFAULT).also { pref.value = it }
    set(v) { pref.value = v; write(v) }
  /** Forgets what was read, as a fresh start of the app would (tests). */
  internal fun reload() { pref.value = null }
}

/**
 * Draws PxFace's picture: each light a square of its palette colour with a thin night line after it (the demos' 14 lit
 * and 2 dark of 16), the room centred in the face box at a whole number of pixels a light, and, while they show, his
 * old lights over the room's inside. One shader, one rectangle a layer (like LightPanel).
 */
class PxPanel {
  val face = PxFace()
  private val frame = PxFace.Frame()
  private val rgb = IntArray(PxFace.W * PxFace.H); private val lrgb = IntArray(COLS * ROWS)
  private val pics = Array(3) { Bitmap.createBitmap(PxFace.W, PxFace.H, Bitmap.Config.ARGB_8888) }
  private val lpics = Array(3) { Bitmap.createBitmap(COLS, ROWS, Bitmap.Config.ARGB_8888) }
  private var turn = 0; private var drawnVersion = -1
  private val shader = RuntimeShader(AGSL); private val lshader = RuntimeShader(AGSL)
  // the last layout, to put a finger into the room
  private var w = 0f; private var h = 0f; private var ox = 0f; private var oy = 0f; private var cell = 0f

  /** Advances the picture from [lf] (already stepped). True when it changed. */
  fun step(lf: LightFace, t: Float, inp: LightInput, lights: FloatArray): Boolean {
    val f = frame; lf.look(f)
    val m = Brain.mood; f.sleeping = m == Mood.SLEEP; f.thinking = m == Mood.THINK; f.charge = if (m == Mood.ASK) Brain.charge else 0f; f.night = Brain.night
    f.calm = Brain.calm; f.gx = -Motion.gx / 9.8f; f.gy = Motion.gy / 9.8f; f.shake = Motion.speed.coerceIn(0f, 2f)
    // the tap's ring, from the old box's lights to this picture's
    if (cell > 0f && w > 0f) { f.tapX = (inp.ripple.x / COLS * w - ox) / cell; f.tapY = (inp.ripple.y / ROWS * h - oy) / cell; f.tapAge = t - inp.rippleAt } else f.tapAge = -1f
    val before = face.version; face.step(f, t, lights); still = face.version == before; return !still || drawnVersion != face.version }
  /** The last step changed nothing: with reduced motion the face box then works ten times a second (LightCanvas). */
  var still = false; private set

  /** A finger on the box (-1..1 each way) as the same place on his round face (PxFace.aim). */
  fun aim(q: Offset): Offset { if (cell <= 0f) return q
    val (x, y) = face.aim(((q.x + 1) / 2 * w - ox) / cell, ((q.y + 1) / 2 * h - oy) / cell); return Offset(x, y) }

  fun draw(d: DrawScope) = with(d) {
    w = size.width; h = size.height
    val fit = min(size.width / PxFace.W, size.height / PxFace.H); if (fit <= 0f) return@with
    // whole pixels a light once they are big enough, so every light is the same size
    val s = if (fit >= 3f) floor(fit) else fit; cell = s
    ox = floor((size.width - s * PxFace.W) / 2); oy = floor((size.height - s * PxFace.H) / 2)
    val pal = PxPalette.RGB; val o = face.out
    for (q in o.indices) rgb[q] = if (o[q] < 0) 0 else (0xFF shl 24) or pal[o[q]]
    val l = face.lights; var any = false
    for (q in l.indices) { lrgb[q] = if (l[q] < 0) 0 else { any = true; (0xFF shl 24) or pal[l[q]] } }
    val k = turn; turn = (turn + 1) % pics.size
    pics[k].setPixels(rgb, 0, PxFace.W, 0, 0, PxFace.W, PxFace.H)
    layer(shader, pics[k], ox, oy, s, PxFace.W, PxFace.H, max(1f, floor(s / 8f)))
    if (any) { lpics[k].setPixels(lrgb, 0, COLS, 0, 0, COLS, ROWS); val ls = s * PxFace.LCELL
      layer(lshader, lpics[k], ox + PxFace.LX * s, oy + PxFace.LY * s, ls, COLS, ROWS, max(1f, floor(ls / 8f))) }
    drawnVersion = face.version
  }

  private fun DrawScope.layer(sh: RuntimeShader, pic: Bitmap, x: Float, y: Float, s: Float, cw: Int, ch: Int, gap: Float) {
    // a new BitmapShader each time, so the new pixels are uploaded and never an older copy
    sh.setInputShader("px", BitmapShader(pic, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_NEAREST })
    sh.setFloatUniform("origin", x, y); sh.setFloatUniform("cell", s); sh.setFloatUniform("dims", cw.toFloat(), ch.toFloat()); sh.setFloatUniform("gap", gap)
    sh.setColorUniform("line", (0xFF shl 24) or PxPalette.RGB[PxPalette.NIGHT])
    drawRect(ShaderBrush(sh), Offset(x, y), Size(s * cw, s * ch))
  }

  companion object {
    const val AGSL = """
uniform shader px;
uniform float2 origin;
uniform float cell;
uniform float2 dims;
uniform float gap;
layout(color) uniform half4 line;
half4 main(float2 p) {
  float2 q = (p - origin) / cell;
  float2 c = floor(q);
  if (c.x < 0.0 || c.y < 0.0 || c.x >= dims.x || c.y >= dims.y) return half4(0.0);
  half4 k = px.eval(c + 0.5);
  if (k.a < 0.5) return half4(0.0);
  float2 f = (q - c) * cell;
  if (f.x >= cell - gap || f.y >= cell - gap) return line;
  return k;
}
"""
  }
}
