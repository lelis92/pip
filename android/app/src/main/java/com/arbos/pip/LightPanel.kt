package com.arbos.pip

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws his 36 by 27 lights in one go. Each light is the same rounded square as before (side 0.9 of a cell times its
 * brightness, corners 0.22 of the side), but instead of 972 separate shapes the brightness goes into a tiny picture,
 * one pixel per light, and one shader turns it into squares. On the virtual phone the separate shapes cost the drawing
 * thread most of a core; this is one rectangle.
 */
class LightPanel {
  /** The newest brightness of every light, written by the face. */
  val out = FloatArray(COLS * ROWS)
  // what is on the screen now, and the size of a cell there in pixels
  private val drawn = FloatArray(COLS * ROWS); private var cell = 0f
  private val px = IntArray(COLS * ROWS)
  // three pictures in turn: the drawing thread may still read the last one while the next is written
  private val pics = Array(3) { Bitmap.createBitmap(COLS, ROWS, Bitmap.Config.ARGB_8888) }
  private var turn = 0
  private val shader = RuntimeShader(AGSL)

  // the previous step, to tell a drift from a movement
  private val before = FloatArray(COLS * ROWS)
  /** True while no light moves faster than about 2 pixels a second: only the slow air of reduced motion. */
  var drifting = false; private set
  /** Call after each step with the seconds since the step before. */
  fun pace(gap: Float) { var most = 0f
    for (q in out.indices) { val d = abs(out[q] - before[q]); if (d > most) most = d; before[q] = out[q] }
    drifting = cell > 0f && gap > 0f && most * cell * .9f / gap < 2f }

  /** Whether [out] differs from what is on the screen by more than [px] pixels of light size anywhere. Smaller changes
   *  (the slow shimmer of the air between two frames) wait until they add up, so a still face costs no drawing. */
  fun moved(px: Float = .3f): Boolean { if (cell <= 0f) return true; val lim = px / (cell * .9f)
    for (q in out.indices) if (abs(out[q] - drawn[q]) > lim) return true; return false }

  /** Draws brightness [values] (0..1, COLS by ROWS) centred in this scope, in [ink]. */
  fun draw(d: DrawScope, ink: Color, values: FloatArray = out) = with(d) {
    val s = min(size.width / COLS, size.height / ROWS); if (s <= 0f) return@with
    val ox = (size.width - s * COLS) / 2; val oy = (size.height - s * ROWS) / 2
    if (values === out) { System.arraycopy(out, 0, drawn, 0, out.size); cell = s }
    for (q in px.indices) px[q] = (values[q].coerceIn(0f, 1f) * 255f).roundToInt() shl 24
    val pic = pics[turn]; turn = (turn + 1) % pics.size
    pic.setPixels(px, 0, COLS, 0, 0, COLS, ROWS)
    // a new BitmapShader each time, so the new pixels are uploaded and never an older copy
    shader.setInputShader("lights", BitmapShader(pic, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_NEAREST })
    shader.setFloatUniform("origin", ox, oy); shader.setFloatUniform("cell", s); shader.setColorUniform("ink", ink.toArgb())
    drawRect(ShaderBrush(shader), Offset(ox, oy), Size(s * COLS, s * ROWS))
  }

  companion object {
    /** Coverage of a rounded square of side r around the cell's centre: exact box coverage for small squares, a
     *  distance ramp for the edges and corners of large ones (the anti-aliasing the separate shapes had). */
    const val AGSL = """
uniform shader lights;
uniform float2 origin;
uniform float cell;
layout(color) uniform half4 ink;
half4 main(float2 p) {
  float2 q = (p - origin) / cell;
  float2 c = floor(q);
  if (c.x < 0.0 || c.y < 0.0 || c.x > 35.0 || c.y > 26.0) return half4(0.0);
  float f = lights.eval(c + 0.5).a;
  float r = cell * 0.9 * f;
  if (r <= 0.0) return half4(0.0);
  float h = r * 0.5;
  float k = r * 0.22;
  float2 d = p - origin - (c + 0.5) * cell;
  float2 a = abs(d);
  float2 e = a - (h - k);
  float sd = length(max(e, 0.0)) + min(max(e.x, e.y), 0.0) - k;
  float ramp = clamp(0.5 - sd, 0.0, 1.0);
  float cx = max(0.0, min(h, d.x + 0.5) - max(-h, d.x - 0.5));
  float cy = max(0.0, min(h, d.y + 0.5) - max(-h, d.y - 0.5));
  float cov = min(ramp, cx * cy);
  return half4(ink.rgb * ink.a, ink.a) * half(cov);
}
"""
  }
}
