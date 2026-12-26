package com.arbos.pip

import android.app.KeyguardManager
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.*
import android.graphics.*
import android.os.Bundle
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.*
import androidx.compose.ui.geometry.Offset
import java.util.Calendar
import kotlin.math.*

/** Pip as the background of the phone. Here he has everything he has in the app: he feels tilting, shaking and touch, and he has the
 *  whole screen. He roams it slowly, keeps off the lock screen's clock and shortcuts, and comes to the middle for questions.
 *  Sensors and drawing stop as soon as he is out of sight; while he rests he is drawn only a few times a second. */
class Paper : WallpaperService() {
  override fun onCreateEngine(): Engine = Home()
  inner class Home : Engine(), Choreographer.FrameCallback {
    private val face = LightFace(); private val out = FloatArray(COLS * ROWS); private val was = FloatArray(COLS * ROWS); private val inp = LightInput(); private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val roam = Roamer(ledger = Behind.Diary); private val sense = Sense()
    private val body = object : Body { override var dx = 0f; override var dy = 0f; override fun pose(g: FloatArray, t: Float) = roam.apply(g, t) }
    private var seen = false; private var t = 1f; private var last = 0L; private var look = -1; private var stirred = 0L; private var napping = false; private var changed = 99f
    private var s = 1f; private var ox = 0f; private var nc = COLS; private var nr = ROWS; private var rows = ROWS.toFloat(); private var wx = 0; private var wy = 0; private var top = 0f; private var bottom = 0f
    private var downX = 0f; private var downY = 0f; private var downAt = 0L; private var tappedAt = 0L; private var offX = -1f
    private var locked = false; private var lockAt = 0L; private var senseAt = 0L; private var scene: CardData? = null; private var sceneAt = 0L
    private val clock get() = SystemClock.uptimeMillis() / 1000.0
    // frame times, for measuring: adb shell setprop log.tag.PipPaper DEBUG
    private var frames = 0; private var statAt = 0L; private val times = LongArray(512)
    private val screen = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (seen) relock() } }

    override fun onCreate(h: SurfaceHolder) { super.onCreate(h); setTouchEventsEnabled(true); face.body = body
      runCatching { registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) }, Context.RECEIVER_NOT_EXPORTED) }
      if (proving) runCatching { registerReceiver(proof, IntentFilter("com.arbos.pip.PAPER"), Context.RECEIVER_EXPORTED) } }
    /** For screenshots, in debug builds or once adb has run: setprop log.tag.PipPaper DEBUG. Then for example:
     *  adb shell am broadcast -a com.arbos.pip.PAPER --es temper grumpy --es mood sunny --es go corner --es act KNOCK --ez ask true --ei hue 6 */
    private val proving = BuildConfig.DEBUG || Log.isLoggable("PipPaper", Log.DEBUG)
    private val proof = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) {
      i.getStringExtra("temper")?.let { Brain.temper = it; Heart.drift() }; Heart.pretend(i.getStringExtra("mood"), if (i.hasExtra("soft")) i.getBooleanExtra("soft", false) else null)
      i.getStringExtra("day")?.let { Heart.told(it) }; if (i.hasExtra("roam")) Behind.roam(i.getBooleanExtra("roam", true)); if (i.hasExtra("calm")) Brain.calm = i.getBooleanExtra("calm", false)
      if (i.hasExtra("ask")) runCatching { if (i.getBooleanExtra("ask", false)) Brain.tryOut(CardData(org.json.JSONObject("""{"kind":"choice","title":"Pasta or soup tonight?","actions":[["Pasta","primary"],["Soup","plain"]]}"""))) else Brain.demo?.let { Brain.later(it) } }.onFailure { Log.w("PipPaper", "proof", it) }
      if (i.hasExtra("hue")) { Brain.hue = i.getIntExtra("hue", 0); Store.prefs.edit().putInt("hue", Brain.hue).apply() }
      if (i.hasExtra("wake")) { stirred = System.currentTimeMillis(); napping = false; if (Brain.mood == Mood.SLEEP) Brain.rest() }
      feel(true); (i.getStringExtra("act") ?: i.getStringExtra("go"))?.let { stirred = System.currentTimeMillis(); roam.force(it, sense) } } }
    override fun onVisibilityChanged(v: Boolean) { seen = v; if (v && !isPreview) Tips.used("paper"); Choreographer.getInstance().removeFrameCallback(this)
      if (v) { last = 0; stirred = System.currentTimeMillis(); napping = false; relock(force = true, animate = false); if (!isPreview || !Brain.front) Motion.start(this@Paper, "paper$this"); if (!Brain.front) Brain.surface(); feel(true); roam.shown(clock, sense); Choreographer.getInstance().postFrameCallback(this) }
      else { Motion.stop("paper$this"); roam.hidden(clock) } }
    override fun onDestroy() { seen = false; Choreographer.getInstance().removeFrameCallback(this); Motion.stop("paper$this"); runCatching { unregisterReceiver(screen) }; if (proving) runCatching { unregisterReceiver(proof) }; super.onDestroy() }
    override fun onSurfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) {
      // the short side holds the 36 lights his face was made for; the long side gives him room to roam
      s = min(w, hh) / COLS.toFloat(); nc = (w / s + .01f).toInt(); rows = hh / s; nr = ceil(rows - .01f).toInt(); ox = (w - nc * s) / 2
      val i = runCatching { (displayContext ?: this@Paper).getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()) }.getOrNull()
      val d = resources.displayMetrics.density; top = (i?.top?.takeIf { it > 0 } ?: (28 * d).toInt()) / s; bottom = (i?.bottom?.takeIf { it > 0 } ?: (48 * d).toInt()) / s
      relock(force = true, animate = false); if (seen) draw() }
    private fun room() = Room(nc.toFloat(), rows, top, bottom, locked)
    /** Lock screen or home screen. A wallpaper set for only one of them knows which it is; one set for both asks the keyguard. */
    private fun relock(force: Boolean = false, animate: Boolean = seen) { val now = SystemClock.uptimeMillis(); if (!force && now - lockAt < 400) return; lockAt = now
      val flags = if (android.os.Build.VERSION.SDK_INT >= 34) runCatching { wallpaperFlags }.getOrDefault(-1) else -1
      val k = when (flags) { WallpaperManager.FLAG_LOCK -> true; WallpaperManager.FLAG_SYSTEM -> false; else -> getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true }
      if ((k != locked || force) && s > 1f) { locked = k; roam.place(room(), animate) } }
    override fun onComputeColors(): WallpaperColors { val ask = Brain.ask != null; return WallpaperColors(Color.valueOf(Colours.ground(ask)), Color.valueOf(Colours.ink(ask)), null, if (Colours.black || ask) WallpaperColors.HINT_SUPPORTS_DARK_THEME else WallpaperColors.HINT_SUPPORTS_DARK_TEXT) }
    override fun onOffsetsChanged(xo: Float, yo: Float, xs: Float, ys: Float, xp: Int, yp: Int) { if (seen && offX >= 0f && abs(xo - offX) > .001f) roam.pages(xo - offX, clock); offX = xo }
    // launchers pass taps on empty space as a command; some phones send the touch as well, so a tap counts once
    override fun onCommand(action: String?, x: Int, y: Int, z: Int, extras: Bundle?, result: Boolean): Bundle? { if (action == WallpaperManager.COMMAND_TAP) tap(x.toFloat(), y.toFloat()); return null }
    override fun onTouchEvent(e: MotionEvent) { if (Brain.front && !isPreview) return; when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; downAt = e.eventTime }
      // a swipe belongs to the launcher; only a tap is meant for him
      MotionEvent.ACTION_UP -> if (hypot(e.x - downX, e.y - downY) < 40 && e.eventTime - downAt < 400) tap(e.x, e.y) } }
    private fun tap(px: Float, py: Float) { if (Brain.front && !isPreview) return; val now = System.currentTimeMillis(); if (now - tappedAt < 350) return; tappedAt = now; stirred = now; napping = false
      val ci = (px - ox) / s; val cj = py / s
      // he is touched wherever he is
      if (abs(ci - roam.x) < Room.HW + 1.5f && cj in (roam.y - Room.UP - 1.5f)..(roam.y + Room.DOWN + 1.5f)) { val li = ci - wx; val lj = cj - wy; inp.ripple = Offset(li, lj); inp.rippleAt = t; Brain.poke(li / COLS * 2 - 1, lj / ROWS * 2 - 1); Motion.knock() }
      else { feel(true); roam.tap(ci, cj, clock, sense) } }

    /** What he takes into account: mood, energy, the hour, tilt, settings, and whether something waits for the person. */
    private fun feel(all: Boolean) { val now = System.currentTimeMillis()
      if (all || now - senseAt > 1000) { senseAt = now; sense.lean = Heart.lean; sense.passing = Heart.now; sense.energy = Heart.energyNow; sense.soft = Heart.soft; sense.hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY); sense.reduced = Behind.reduced(); sense.roam = Behind.everywhere }
      // a card stays in the middle for a while; after that he lets it be and roams again with it
      val c = Brain.scene; if (c !== scene) { scene = c; sceneAt = now }
      sense.tilt = (-Motion.gx / 9.8f).coerceIn(-1f, 1f); sense.busy = Brain.ask != null || c != null && now - sceneAt < 20 * 60_000L; sense.asleep = Brain.mood == Mood.SLEEP; sense.idle = Brain.mood == Mood.IDLE }

    override fun doFrame(ns: Long) { if (!seen) return
      val dt = if (last == 0L) .016f else ((ns - last) / 1e9f).coerceAtMost(.12f); t += dt; last = ns; val now = System.currentTimeMillis()
      if (hypot(Motion.rx, Motion.ry) > .5f) { stirred = now; napping = false }
      feel(false); if (now - stirred > 45_000 && Brain.mood == Mood.IDLE && !napping) { napping = true; if (!roam.nap(sense)) Brain.doze() }
      roam.step(clock, dt, sense, now, Behind.today()); if (roam.napNow && Brain.mood == Mood.IDLE) Brain.doze()
      val a = System.nanoTime(); draw(); times[frames % times.size] = System.nanoTime() - a; frames++
      if (now - statAt > 30_000) { if (statAt > 0 && Log.isLoggable("PipPaper", Log.DEBUG)) { val n = min(frames, times.size); val l = times.copyOf(n).sorted()
        Log.d("PipPaper", "frames=$frames in ${(now - statAt) / 1000}s, draw mean=${"%.2f".format(l.average() / 1e6)}ms p95=${"%.2f".format(l[(n * .95).toInt().coerceAtMost(n - 1)] / 1e6)}ms, ${roam.phase} ${Brain.mood}") }; statAt = now; frames = 0 }
      // smooth while anything moves, slow while he rests
      val lively = Brain.mood != Mood.IDLE && Brain.mood != Mood.SLEEP || now - stirred < 2500 || hypot(Motion.rx, Motion.ry) > .12f || Motion.speed > .04f
      val gap = when { roam.moving || lively || changed > 1.5f -> 30L; Brain.mood == Mood.SLEEP || Brain.calm -> 125L; else -> 90L }
      Choreographer.getInstance().postFrameCallbackDelayed(this, gap) }

    private fun draw() { val ask = Brain.ask != null; val k = Colours.shown * 2 + if (ask) 1 else 0; if (k != look) { look = k; notifyColorsChanged() }
      // his window of lights sits at whole lights; the part of a light left over moves the face inside it
      val fx = roam.x - (COLS / 2f - .5f); val fy = roam.y - (ROWS / 2f - .5f); wx = floor(fx).toInt(); wy = floor(fy).toInt(); body.dx = fx - wx + roam.shove; body.dy = fy - wy
      LightFace.ax = wx; LightFace.ay = wy; try { face.step(t, inp, false, out) } finally { LightFace.ax = 0; LightFace.ay = 0 }
      // only real movement counts: the slow shimmer of the lights around him changes every cell a little and needs no smooth frames
      var c = 0f; for (q in out.indices) { val d = abs(out[q] - was[q]); if (d > .04f) c += d; was[q] = out[q] }; changed = c
      val h = surfaceHolder; val g = runCatching { h.lockHardwareCanvas() }.getOrNull() ?: return
      try { g.drawColor(Colours.ground(ask)); p.color = Colours.ink(ask)
        if (ask && Colours.black) { p.style = Paint.Style.STROKE; p.strokeWidth = 6f; g.drawRoundRect(max(20f, ox + wx * s - 20f), wy * s - 20f, min(g.width - 20f, ox + (wx + COLS) * s + 20f), (wy + ROWS) * s + 20f, 8f, 8f, p); p.style = Paint.Style.FILL }
        val kk = roam.dim * roam.alpha; val marks = roam.marking
        for (j in 0 until nr) for (i in 0 until nc) { val a = LightFace.air(i, j, t); val li = i - wx; val lj = j - wy
          var f = if (li in 0 until COLS && lj in 0 until ROWS) a + (out[lj * COLS + li] - a) * kk else a
          if (marks) f = max(f, roam.mark(i, j))
          val r = s * .9f * f.coerceIn(0f, 1f); val x = ox + i * s + (s - r) / 2; val y = j * s + (s - r) / 2; g.drawRoundRect(x, y, x + r, y + r, r * .22f, r * .22f, p) }
      } finally { h.unlockCanvasAndPost(g) } }
  }
}
