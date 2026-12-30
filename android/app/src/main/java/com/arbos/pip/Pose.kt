package com.arbos.pip

const val COLS = 36; const val ROWS = 27
/** One face, as numbers. Every expression is a set of targets; the lights chase them.
 *  [lens]: his eyes as two lenses (0 none, 1 fully), with pupils [px], [py] from each lens's centre (Life.kt). */
data class Pose(val lx: Float = 0f, val ly: Float = 0f, val hL: Float = 3.3f, val hR: Float = 3.3f, val w: Float = 2.4f, val lid: Float = 0f, val slope: Float = 0f, val joy: Float = 0f,
  val mw: Float = 4f, val curve: Float = 1.3f, val open: Float = 0f, val mx: Float = 0f, val my: Float = 0f, val brow: Float = 0f, val bL: Float = 0f, val bR: Float = 0f, val tilt: Float = 0f, val x: Float = 0f, val y: Float = 0f, val spin: Float = 0f,
  val lens: Float = 0f, val px: Float = 0f, val py: Float = 0f) {
  /** Part of the way from this face to another. */
  fun toward(o: Pose, k: Float): Pose { val a = arr(); val b = o.arr(); val v = FloatArray(a.size) { a[it] + (b[it] - a[it]) * k }
    return Pose(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11], v[12], v[13], v[14], v[15], v[16], v[17], v[18], v[19], v[20], v[21], v[22]) }
  fun arr() = floatArrayOf(lx, ly, hL, hR, w, lid, slope, joy, mw, curve, open, mx, my, brow, bL, bR, tilt, x, y, spin, lens, px, py) }
