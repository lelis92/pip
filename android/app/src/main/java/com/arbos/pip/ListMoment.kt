package com.arbos.pip

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.max

/**
 * The lists' one moment in his face. When he changes a list or a tracker for them, or they ask about one list, his face
 * becomes it in his own light-by-light dissolve (the one cards and pictures use): the list as lines, the tracker as its
 * month. What just changed is drawn in last, light by light, and his face comes back with his answer. The picture holds
 * long enough to be read, however quick the answer, and his background air hushes meanwhile so the faint lights of an
 * empty day stay readable. Reduced motion: the finished picture holds still and leaves without moving. A picture he is
 * being shown always comes first.
 */
object ListMoment {
  @Volatile var frame: ListArt.Frame? = null; private set
  @Volatile private var answeredFlag = false
  @Volatile private var again = false
  private var startAt = -1f; private var endAt = -1f; private var changeAt = -1f
  /** Seconds the picture stays at least from when it starts rising, and after a change is drawn into it. */
  const val HOLD = 3.4f; const val AFTER_CHANGE = 2.2f
  fun show(b: ListRules.Book, s: ListRules.Show, did: String) { if (Looking.lights != null || !Brain.front) return
    val f = runCatching { ListArt.face(b, s, did) }.getOrNull() ?: return
    // already in his face (they asked about the list, and now he changes it): the change is drawn in, no second rise
    if (frame != null && endAt < 0 && startAt >= 0) { again = true; answeredFlag = false; frame = f; return }
    startAt = -1f; endAt = -1f; changeAt = -1f; answeredFlag = false; frame = f }
  /** The answer is here: the picture goes back into his face. */
  fun answered() { if (frame != null) answeredFlag = true }
  /** Waits until his face is back: at most a few seconds, also when nothing is drawing him. */
  suspend fun away() { withTimeoutOrNull(6_000) { while (frame != null) delay(50) } }
  /** How much the picture covers his face now, 0 to 1: his background air is hushed by this much. */
  fun cover(t: Float): Float { if (frame == null || startAt < 0) return 0f
    val k = if (endAt >= 0 && t >= endAt) 1 - (t - endAt) / .75f else (t - startAt) / .8f; return if (Brain.calm) 1f else k.coerceIn(0f, 1f) }
  fun blend(i: Int, j: Int, t: Float, f: Float, r: Float): Float {
    val fr = frame ?: return f
    if (startAt < 0) { startAt = t; changeAt = t + .85f }
    if (again) { again = false; changeAt = max(t, startAt + .85f) }
    if (answeredFlag && endAt < 0) endAt = maxOf(t, startAt + HOLD, changeAt + AFTER_CHANGE)
    val k = if (endAt >= 0 && t >= endAt) 1 - (t - endAt) / .75f else (t - startAt) / .8f
    if (endAt >= 0 && k <= -.5f) { frame = null; return f }
    val calm = Brain.calm
    if (calm && endAt >= 0 && t >= endAt) { frame = null; return f }
    val m = if (calm) 1f else (k * 1.7f - r * .7f).coerceIn(0f, 1f); if (m <= 0f) return f
    val n = j * COLS + i; val o = fr.order[n]
    // once the picture has risen, what changed turns light by light in its own order: a line written, a day filled
    val p = if (calm) 1f else (t - changeAt) / .9f
    val v = if (o < 0 || p >= o) fr.after[n] else fr.before[n]
    return f * (1 - m) + v * m }
}
