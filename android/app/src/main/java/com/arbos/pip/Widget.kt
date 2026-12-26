package com.arbos.pip

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.graphics.*
import android.view.View
import android.widget.RemoteViews
import kotlinx.coroutines.*

private val ZONES = intArrayOf(R.id.z0, R.id.z1, R.id.z2, R.id.z3, R.id.z4, R.id.z5, R.id.z6, R.id.z7, R.id.z8)
fun openApp(c: Context, extra: String? = null): PendingIntent = PendingIntent.getActivity(c, (extra ?: "").hashCode(), Intent(c, MainActivity::class.java).putExtra("show", extra), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
/** The face on the home screen. Android only lets a widget show pictures, so it flips between drawn frames; a touch plays one whole reaction. It cannot feel tilting or shaking: that is what the wallpaper is for. */
class Widget : AppWidgetProvider() {
  override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { Tips.used("widget"); ids.forEach { m.updateAppWidget(it, view(c)) } }
  override fun onReceive(c: Context, i: Intent) { if (i.action != "touch") return super.onReceive(c, i); val z = i.getIntExtra("z", 4); val p = goAsync(); touching?.cancel()
    touching = Brain.scope.launch { try { val x = (z % 3 - 1) * .62f; val y = (z / 3 - 1) * .6f; val t = System.currentTimeMillis(); run = if (t - at < 2600) run + 1 else 1; at = t
        val k = if (Brain.night && run == 1) "oneeye" else Heart.react(x, y, run); Heart.felt(j = .015f, p = .03f); val gap = 110; val n = 13
        val v = withContext(Dispatchers.Default) { val l = LightFace().film(k, x, y, n, gap / 1000f).map { bitmap(it, Colours.ink(), 8f) }; view(c, l, gap, Heart.says(k)) }; all(c, v); delay(gap * n + 60L); all(c, view(c)) } finally { p.finish() } } }
  companion object { private var touching: Job? = null; private var run = 0; private var at = 0L
    private fun all(c: Context, v: RemoteViews) { val m = AppWidgetManager.getInstance(c) ?: return; m.getAppWidgetIds(ComponentName(c, Widget::class.java)).forEach { m.updateAppWidget(it, v) } }
    fun refresh() { val c = Store.app; runCatching { if (AppWidgetManager.getInstance(c)?.getAppWidgetIds(ComponentName(c, Widget::class.java))?.isNotEmpty() == true) all(c, view(c)); Keep.refresh() }.onFailure { android.util.Log.w("Pip", "widget", it) } }
    private fun view(c: Context, film: List<Bitmap>? = null, gap: Int = 2400, say: String? = null): RemoteViews { val ask = Brain.ask != null; val v = RemoteViews(c.packageName, R.layout.widget); val ground = Colours.ground(ask); val ink = Colours.ink(ask)
      val poses = if (ask) listOf(Pose(ly = 2.6f, mw = 2.3f, curve = -.1f, brow = 1f, bL = .2f, bR = 1f), Pose(ly = 2.6f, hR = 4f, mw = 2.2f, open = .5f, brow = 1f, bL = .6f, bR = 1.3f, tilt = -.07f)) else if (Brain.night) listOf(Pose(hL = .42f, hR = .42f, mw = 1.4f, curve = .2f), Pose(hL = .42f, hR = .42f, mw = 1.4f, curve = .2f, y = .8f, open = .6f))
        else listOf(Pose(), Pose(lx = -4.4f, x = -1f, tilt = -.04f), Pose(mw = 5f, curve = 2f), Pose(lx = 4.4f, x = 1f, tilt = .04f), Pose(hR = .42f, mw = 4.4f, curve = 2f, tilt = .08f)).map { Heart.colour(it) }
      v.removeAllViews(R.id.flip); (film ?: poses.map { bitmap(LightFace().still(it), ink, 10f) }).forEach { b -> v.addView(R.id.flip, RemoteViews(c.packageName, R.layout.widget_frame).apply { setImageViewBitmap(R.id.frame, b) }) }; v.setInt(R.id.flip, "setFlipInterval", gap)
      v.setInt(R.id.ground, "setBackgroundColor", ground); v.setTextColor(R.id.line, if (Colours.black && ask) Colours.ground() else ink); v.setInt(R.id.line, "setBackgroundColor", if (Colours.black && ask) ink else ground); v.setTextViewText(R.id.line, say ?: when { !Brain.paired -> "Tap to connect"; ask -> "I need an answer"; else -> plain(Brain.log.lastOrNull { !it.mine }?.text ?: "Here if you need me").replace('\n', ' ') })
      v.setContentDescription(R.id.ground, "Pip"); v.setOnClickPendingIntent(R.id.line, openApp(c)); v.setOnClickPendingIntent(R.id.ground, openApp(c))
      ZONES.forEachIndexed { i, id -> v.setOnClickPendingIntent(id, if (ask || !Brain.paired) openApp(c) else PendingIntent.getBroadcast(c, 900 + i, Intent(c, Widget::class.java).setAction("touch").putExtra("z", i), PendingIntent.FLAG_IMMUTABLE)) }; return v }
    fun bitmap(o: FloatArray, ink: Int, s: Float): Bitmap { val b = Bitmap.createBitmap((COLS * s).toInt(), (ROWS * s).toInt(), Bitmap.Config.ARGB_8888); val g = Canvas(b); val k = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }
      for (j in 0 until ROWS) for (i in 0 until COLS) { val r = s * .9f * o[j * COLS + i]; val x = i * s + (s - r) / 2; val y = j * s + (s - r) / 2; g.drawRoundRect(x, y, x + r, y + r, r * .22f, r * .22f, k) }; return b }
  }
}