package com.arbos.pip

import android.app.WallpaperColors
import android.graphics.*
import android.os.Bundle
import android.service.wallpaper.WallpaperService
import android.view.*
import kotlin.math.*

/** Pip as the background of the phone. Here he has everything he has in the app: he feels tilting, shaking and touch. Sensors and drawing stop as soon as he is out of sight. */
class Paper : WallpaperService() {
  override fun onCreateEngine(): Engine = Home()
  inner class Home : Engine(), Choreographer.FrameCallback {
    private val face = LightFace(); private val out = FloatArray(COLS * ROWS); private val inp = LightInput(); private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var seen = false; private var t = 1f; private var last = 0L; private var drawn = 0L; private var look = -1; private var stirred = 0L; private var x0 = 0f; private var y0 = 0f; private var s = 1f; private var downX = 0f; private var downY = 0f; private var downAt = 0L
    override fun onCreate(h: SurfaceHolder) { super.onCreate(h); setTouchEventsEnabled(true) }
    override fun onVisibilityChanged(v: Boolean) { seen = v; if (v && !isPreview) Tips.used("paper"); Choreographer.getInstance().removeFrameCallback(this); if (v) { last = 0; stirred = System.currentTimeMillis(); if (!isPreview || !Brain.front) Motion.start(this@Paper, "paper$this"); if (!Brain.front) Brain.surface(); Choreographer.getInstance().postFrameCallback(this) } else Motion.stop("paper$this") }
    override fun onDestroy() { seen = false; Choreographer.getInstance().removeFrameCallback(this); Motion.stop("paper$this"); super.onDestroy() }
    override fun onSurfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) { s = w / COLS.toFloat(); x0 = 0f; y0 = hh * .47f - s * ROWS / 2; y0 = (y0 / s).roundToInt() * s; if (seen) draw() }
    override fun onComputeColors(): WallpaperColors { val ask = Brain.ask != null; return WallpaperColors(Color.valueOf(Colours.ground(ask)), Color.valueOf(Colours.ink(ask)), null, if (Colours.black || ask) WallpaperColors.HINT_SUPPORTS_DARK_THEME else WallpaperColors.HINT_SUPPORTS_DARK_TEXT) }
    override fun onTouchEvent(e: MotionEvent) { if (Brain.front && !isPreview) return; when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; downAt = e.eventTime }
      // a swipe belongs to the launcher; only a tap on the face is meant for him
      MotionEvent.ACTION_UP -> if (hypot(e.x - downX, e.y - downY) < 40 && e.eventTime - downAt < 400 && e.y in y0..(y0 + s * ROWS)) { inp.ripple = androidx.compose.ui.geometry.Offset(e.x / s, (e.y - y0) / s); inp.rippleAt = t; stirred = System.currentTimeMillis(); Brain.poke(e.x / (s * COLS) * 2 - 1, (e.y - y0) / (s * ROWS) * 2 - 1); Motion.knock() } } }
    override fun doFrame(ns: Long) { if (!seen) return; Choreographer.getInstance().postFrameCallback(this); val gap = if (Brain.mood == Mood.SLEEP || Brain.calm) 100_000_000L else 30_000_000L; if (ns - drawn < gap) return; drawn = ns
      t += if (last == 0L) .016f else ((ns - last) / 1e9f).coerceAtMost(.12f); last = ns; if (hypot(Motion.rx, Motion.ry) > .5f) stirred = System.currentTimeMillis(); if (System.currentTimeMillis() - stirred > 45_000) Brain.doze(); draw() }
    private fun draw() { val k = Colours.shown * 2 + if (Brain.ask != null) 1 else 0; if (k != look) { look = k; notifyColorsChanged() }; val h = surfaceHolder; val g = runCatching { h.lockHardwareCanvas() }.getOrNull() ?: return; try { val ask = Brain.ask != null; g.drawColor(Colours.ground(ask)); p.color = Colours.ink(ask); if (ask && Colours.black) { p.style = Paint.Style.STROKE; p.strokeWidth = 6f; g.drawRoundRect(20f, y0 - 20f, g.width - 20f, y0 + s * ROWS + 20f, 8f, 8f, p); p.style = Paint.Style.FILL }; face.step(t, inp, false, out)
        val top = (y0 / s).roundToInt(); for (j in -top..((g.height - y0) / s).toInt()) for (i in 0 until COLS) { val f = if (j in 0 until ROWS) out[j * COLS + i] else LightFace.air(i, j, t); val r = s * .9f * f; val x = x0 + i * s + (s - r) / 2; val y = y0 + j * s + (s - r) / 2; g.drawRoundRect(x, y, x + r, y + r, r * .22f, r * .22f, p) } } finally { h.unlockCanvasAndPost(g) } }
  }
}