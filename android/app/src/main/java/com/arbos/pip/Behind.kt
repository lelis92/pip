package com.arbos.pip

import android.os.SystemClock
import androidx.compose.runtime.*
import java.util.Calendar
import kotlin.math.*

/** The phone's side of living behind the glass: the roaming setting, the daily book of what he did at the glass, and his rare
 *  moments at the edge of the box in the app itself. Nothing here makes a sound, a vibration or a notification. */
object Behind {
  /** "Roam everywhere" (the default, also for people who had the older Pip) or "Stay near the middle". */
  var everywhere by mutableStateOf(runCatching { Store.prefs.getString("roam", "everywhere") != "middle" }.getOrDefault(true)); private set
  fun roam(on: Boolean) { everywhere = on; Store.prefs.edit().putString("roam", if (on) "everywhere" else "middle").apply() }
  /** Less movement: his own setting, or the phone's "remove animations". */
  fun reduced(): Boolean = Brain.calm || runCatching { android.provider.Settings.Global.getFloat(Store.app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
  fun today() = Calendar.getInstance().run { get(Calendar.YEAR) * 1000 + get(Calendar.DAY_OF_YEAR) }

  /** The diary is shared by the wallpaper and the app, so the daily limits count both. */
  object Diary : Ledger {
    override fun read(): GlassBook = runCatching { val p = Store.prefs.getString("glass", "")!!.split(" "); GlassBook(p[0].toInt(), p[1].toInt(), p[2].toInt(), p[3].toLong(), p[4].toLong(), p.getOrElse(5) { "" }) }.getOrDefault(GlassBook())
    override fun write(b: GlassBook) { Store.prefs.edit().putString("glass", "${b.day} ${b.loud} ${b.quiet} ${b.loudAt} ${b.quietAt} ${b.last}").apply() }
  }

  /** In the app his box is the panel of lights. Once in a long while, when nothing is going on, he goes to its edge and does the same small things. */
  val app = object : Body {
    private var next = 0L; private var at = 0L; private var last = 0L; private var act: Glass.Act? = null; private var side = 1; private var k = 0f; private var e = -1f; private var travel = 0f
    private fun quiet() = Brain.front && Life.now == null && Brain.mood == Mood.IDLE && Play.on == null && !Party.on && Brain.ask == null && Brain.scene == null && Brain.typed < 0 && !reduced() && hypot(Motion.rx, Motion.ry) < .3f
    override val dx: Float get() { val now = SystemClock.uptimeMillis(); val dt = ((now - last) / 1000f).coerceIn(0f, .1f); last = now
      if (next == 0L) next = now + (5 + (Math.random() * 10)).toLong() * 60_000L
      val a = act
      if (a != null && !quiet()) act = null
      if (act == null) { e = -1f; k = max(0f, k - dt / .8f)
        if (a == null && now >= next) { next = now + (6 + (Math.random() * 12)).toLong() * 60_000L
          if (quiet()) { val b = Diary.read(); val wall = System.currentTimeMillis(); val l = Glass.choices(Heart.lean, Heart.now, Heart.energyNow, true).filter { Glass.allowed(b, it, wall, today()) }
            if (l.isNotEmpty()) { val c = l.random(); Diary.write(Glass.did(b, c, wall, today())); act = c; at = now; side = if (Math.random() < .5) -1 else 1; travel = if (c.edge) 6.8f else 0f } } }
        return side * travel * ease(k) }
      // over to the edge, the act itself, and back
      val q = (now - at) / 1000f; val go = if (travel > 0f) 1.2f else 0f; e = q - go; val back = q - go - a!!.secs
      k = if (q < go) q / go else if (back < 0f) 1f else if (back < go) 1 - back / go else { act = null; e = -1f; 0f }
      return side * travel * ease(k) + if (e in 0f..a.secs) Glass.shove(a, e, side) else 0f }
    override val dy get() = 0f
    override fun pose(g: FloatArray, t: Float) { val a = act
      if (a != null && e in 0f..a.secs) Glass.pose(a, e, side, t, g)
      // on the way, he looks where he is going rather than squashing into the wall
      else if (travel > 0f && k > 0f) { val w = ease(k); val p = Pose(lx = side * 3.6f * (if (a == null) -.4f else 1f), mw = 3.2f, curve = 1f).arr(); for (i in 0..1) g[i] += (p[i] - g[i]) * w } }
    private fun ease(u: Float) = u.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
  }
}
