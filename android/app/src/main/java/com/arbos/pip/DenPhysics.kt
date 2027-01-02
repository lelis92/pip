package com.arbos.pip

import kotlin.math.*

/*
 * A small 2D rigid-body world for Pip's den (the beta view, Den.kt): convex polygons, one or more to a body, under the
 * phone's real gravity. Written for this room (a few dozen bodies), after Erin Catto's Box2D Lite and the Box2D 2.x
 * contact solver: polygon-polygon contacts by separating axes and edge clipping, sequential impulses with warm starting
 * and friction, restitution above a threshold, a position pass that pushes overlaps apart without adding speed, and
 * islands that fall asleep when everything in them has been still for a moment, so a stack at rest costs nothing and
 * never jitters. A fixed step (1/120 s): the same inputs always give the same room. Pure Kotlin, tested on a computer.
 *
 * Units are the den's lights and seconds; y points down the screen, so gravity (0, +g) is "down" when the phone is
 * upright. A body's angle turns its local frame clockwise on the screen.
 */

/** One convex polygon in a body's own frame, its corners going clockwise on the screen (top-left, top-right, ...). */
class DenPoly(pts: List<Pair<Float, Float>>) {
  val n = pts.size
  val x = FloatArray(n); val y = FloatArray(n)
  /** Outward edge normals: edge i runs from corner i to corner i + 1. */
  val nx = FloatArray(n); val ny = FloatArray(n)
  init {
    require(n >= 3)
    // make the winding the one the normals below assume, whichever way the corners were listed
    var area = 0f; for (i in 0 until n) { val j = (i + 1) % n; area += pts[i].first * pts[j].second - pts[j].first * pts[i].second }
    val p = if (area < 0) pts.reversed() else pts
    for (i in 0 until n) { x[i] = p[i].first; y[i] = p[i].second }
    for (i in 0 until n) { val j = (i + 1) % n; val ex = x[j] - x[i]; val ey = y[j] - y[i]; val l = hypot(ex, ey); nx[i] = ey / l; ny[i] = -ex / l }
  }
  /** Area, centre and the second moment about the local origin (for mass and inertia). */
  fun mass(): Triple<Float, Pair<Float, Float>, Float> {
    var a = 0f; var cx = 0f; var cy = 0f; var i2 = 0f
    for (i in 0 until n) { val j = (i + 1) % n; val c = x[i] * y[j] - x[j] * y[i]; a += c; cx += (x[i] + x[j]) * c; cy += (y[i] + y[j]) * c
      i2 += c * (x[i] * x[i] + x[i] * x[j] + x[j] * x[j] + y[i] * y[i] + y[i] * y[j] + y[j] * y[j]) }
    a *= .5f; return Triple(abs(a), (cx / (6 * a)) to (cy / (6 * a)), abs(i2 / 12f)) }
  companion object {
    fun box(hw: Float, hh: Float, cx: Float = 0f, cy: Float = 0f) = DenPoly(listOf((cx - hw) to (cy - hh), (cx + hw) to (cy - hh), (cx + hw) to (cy + hh), (cx - hw) to (cy + hh)))
    /** An ellipse with [k] corners (a pebble is a flat one). */
    fun oval(rx: Float, ry: Float, k: Int = 10) = DenPoly(List(k) { val a = -PI.toFloat() + 2 * PI.toFloat() * (it + .5f) / k; (rx * cos(a)) to (ry * sin(a)) })
  }
}

/** A body: one or more polygons that move as one. density 0 makes it fixed (a wall). */
class DenBody(val polys: List<DenPoly>, density: Float, var friction: Float = .6f, var bounce: Float = .15f, val name: String = "") {
  var x = 0f; var y = 0f; var a = 0f
  var vx = 0f; var vy = 0f; var w = 0f
  var m = 0f; private set; var invM = 0f; private set; var i = 0f; private set; var invI = 0f; private set
  /** Still long enough with everything it touches: it is not moved until something wakes it. */
  var asleep = false; internal var still = 0f
  /** Not part of the world for now (carried by Pip): no gravity, no contacts. */
  var held = false
  /** Pip himself: he keeps his own turn (no spin from contacts) while he stands. */
  var fixedTurn = false
  /** What it is and what it meets (bits): two bodies touch only when each is among what the other meets. The window
   *  sill is its own kind and meets only small things, so the tower falls past it, as the sill is behind it. */
  var kind = 1; var meets = -1
  /** Linear and angular drag, per second. */
  var drag = .05f; var spinDrag = .4f
  /** Anything the room wants to keep with it (its sprite, its kind). */
  var tag: Any? = null
  val fixed get() = invM == 0f
  // the polygons' corners and normals in the world, refreshed after every move
  internal val wx = polys.map { FloatArray(it.n) }; internal val wy = polys.map { FloatArray(it.n) }
  internal val wnx = polys.map { FloatArray(it.n) }; internal val wny = polys.map { FloatArray(it.n) }
  internal var minX = 0f; internal var minY = 0f; internal var maxX = 0f; internal var maxY = 0f
  /** The body's reach from its centre: how far any corner is. */
  val radius: Float
  /** Where the centre of mass was in the frame the polygons were given in: that frame's origin is at (-ox, -oy) in
   *  the body's frame (a sprite drawn in that frame uses it). */
  var ox = 0f; private set; var oy = 0f; private set
  init {
    // centre the polygons on their joint centre of mass, so x, y is the centre of mass
    var area = 0f; var cx = 0f; var cy = 0f
    for (p in polys) { val (ar, c, _) = p.mass(); area += ar; cx += c.first * ar; cy += c.second * ar }
    cx /= area; cy /= area; ox = cx; oy = cy
    for (p in polys) for (k in 0 until p.n) { p.x[k] -= cx; p.y[k] -= cy }
    var inertia = 0f; for (p in polys) inertia += p.mass().third
    if (density > 0f) { m = density * area; invM = 1 / m; i = density * inertia; invI = 1 / i }
    radius = polys.maxOf { p -> (0 until p.n).maxOf { hypot(p.x[it], p.y[it]) } }
    update()
  }
  /** Puts it at (px, py), its centre of mass, at rest. */
  fun place(px: Float, py: Float, angle: Float = 0f) { x = px; y = py; a = angle; vx = 0f; vy = 0f; w = 0f; update() }
  fun lockTurn(on: Boolean) { fixedTurn = on; invI = if (on || m == 0f) 0f else 1 / i; if (on) w = 0f }
  fun update() { val c = cos(a); val s = sin(a); minX = Float.MAX_VALUE; minY = Float.MAX_VALUE; maxX = -Float.MAX_VALUE; maxY = -Float.MAX_VALUE
    for ((q, p) in polys.withIndex()) { val X = wx[q]; val Y = wy[q]; val NX = wnx[q]; val NY = wny[q]
      for (k in 0 until p.n) { X[k] = x + c * p.x[k] - s * p.y[k]; Y[k] = y + s * p.x[k] + c * p.y[k]; NX[k] = c * p.nx[k] - s * p.ny[k]; NY[k] = s * p.nx[k] + c * p.ny[k]
        minX = min(minX, X[k]); maxX = max(maxX, X[k]); minY = min(minY, Y[k]); maxY = max(maxY, Y[k]) } } }
  /** A point in the body's frame, in the world. */
  fun toWorld(lx: Float, ly: Float): Pair<Float, Float> { val c = cos(a); val s = sin(a); return (x + c * lx - s * ly) to (y + s * lx + c * ly) }
  fun wake() { if (asleep) { asleep = false; still = 0f } }
  fun contains(px: Float, py: Float): Boolean { if (px < minX || px > maxX || py < minY || py > maxY) return false
    for ((q, p) in polys.withIndex()) { var inside = true; for (k in 0 until p.n) if ((px - wx[q][k]) * wnx[q][k] + (py - wy[q][k]) * wny[q][k] > 0f) { inside = false; break }; if (inside) return true }
    return false }
}

/** One polygon of each of two bodies touching: up to two points, each remembered from step to step by which corner
 *  and edge made it. */
class DenContact(val a: DenBody, val b: DenBody, val pa: Int, val pb: Int) {
  var n = 0; var nx = 0f; var ny = 0f
  val px = FloatArray(2); val py = FloatArray(2); val sep = FloatArray(2); val id = IntArray(2)
  val pn = FloatArray(2); val pt = FloatArray(2)
  internal val massN = FloatArray(2); internal val massT = FloatArray(2); internal val bounceV = FloatArray(2)
  // for the position pass: the reference face and the incident corners in their own bodies' frames
  internal var refA = true; internal var lnx = 0f; internal var lny = 0f; internal var lpx = 0f; internal var lpy = 0f
  internal val ipx = FloatArray(2); internal val ipy = FloatArray(2)
  var touching = false
  /** The hardest closing speed when they met this step (lights a second), for sounds and knocks. */
  var hit = 0f
}

/** An impact worth hearing: where, how hard (lights a second), and which bodies. */
class DenHit(val a: DenBody, val b: DenBody, val x: Float, val y: Float, val speed: Float)

class DenWorld {
  companion object {
    const val STEP = 1 / 120f
    /** Overlap allowed before the position pass pushes back, in lights: keeps resting contacts touching. */
    const val SLOP = .04f
    /** Closing speeds under this don't bounce (lights a second): things come to rest instead of buzzing. */
    const val BOUNCE_MIN = 18f
    const val LIN_SLEEP = 1.2f; const val ANG_SLEEP = .06f; const val SLEEP_AFTER = .5f
  }
  val bodies = ArrayList<DenBody>()
  /** Gravity on the screen, lights a second squared. */
  var gx = 0f; var gy = 340f
  /** Gravity the sleepers went to sleep under: a change of more than a few degrees wakes them. */
  private var sleptGx = 0f; private var sleptGy = 340f
  /** How far gravity may turn (radians) or change in size (share) before sleeping things wake and notice. */
  var wakeTurn = .12f; var wakeSize = .2f
  val contacts = HashMap<Long, DenContact>()
  val hits = ArrayList<DenHit>()
  var velIter = 8; var posIter = 3
  private var acc = 0f
  /** Steps taken so far (the room's own clock, in steps). */
  var steps = 0L; private set

  fun add(b: DenBody): DenBody { bodies += b; return b }
  fun remove(b: DenBody) { bodies -= b; contacts.entries.removeAll { it.value.a === b || it.value.b === b } }

  /** Advances by [dt] seconds in whole fixed steps (at most [max] of them; the rest is kept for the next call). */
  fun advance(dt: Float, max: Int = 8) { acc = min(acc + dt, STEP * max); while (acc >= STEP) { step(); acc -= STEP } }

  /** Everything awake again (a shake, a big turn, a tap). */
  fun wakeAll() { for (b in bodies) b.wake() }
  val allAsleep get() = bodies.none { !it.fixed && !it.held && !it.asleep }

  /** One fixed step. */
  fun step() {
    steps++; val h = STEP
    // gravity turning or changing wakes whatever sleeps under it
    val g = hypot(gx, gy); val g0 = hypot(sleptGx, sleptGy)
    val turned = if (g > 1f && g0 > 1f) abs(atan2(gx * sleptGy - gy * sleptGx, gx * sleptGx + gy * sleptGy)) else if (abs(g - g0) > 1f) 9f else 0f
    if (turned > wakeTurn || abs(g - g0) > wakeSize * max(g0, 60f)) { wakeAll(); sleptGx = gx; sleptGy = gy }
    for (b in bodies) if (!b.fixed && !b.held && !b.asleep) {
      b.vx += gx * h; b.vy += gy * h
      val d = exp(-b.drag * h); b.vx *= d; b.vy *= d; b.w *= exp(-b.spinDrag * h) }
    collide()
    hits.clear()
    // anything asleep that an awake body touches wakes too (Box2D's islands): a sleeper in the solver would take
    // impulses it never moves by, and fly off with them when it woke
    do { var woke = false
      for (c in contacts.values) if (c.touching && c.n > 0) {
        if (awake(c.a) && c.b.asleep && !c.b.held) { c.b.wake(); woke = true }
        else if (awake(c.b) && c.a.asleep && !c.a.held) { c.a.wake(); woke = true } }
    } while (woke)
    val live = contacts.values.filter { it.touching && it.n > 0 && (awake(it.a) || awake(it.b)) }
    for (c in live) prepare(c, h)
    for (c in live) warm(c)
    repeat(velIter) { for (c in live) solveVel(c) }
    for (b in bodies) if (!b.fixed && !b.held && !b.asleep) { b.x += b.vx * h; b.y += b.vy * h; if (!b.fixedTurn) b.a += b.w * h; b.update() }
    repeat(posIter) { var worst = 0f; for (c in live) worst = min(worst, solvePos(c)); if (worst > -3 * SLOP) return@repeat }
    sleep(h)
  }
  private fun awake(b: DenBody) = !b.fixed && !b.held && !b.asleep

  // ---- contacts

  private val ids = java.util.IdentityHashMap<DenBody, Int>(); private var nextId = 0
  private fun idOf(b: DenBody) = ids.getOrPut(b) { nextId++ }
  private fun key(a: DenBody, b: DenBody, pa: Int, pb: Int) = (idOf(a).toLong() shl 40) or (idOf(b).toLong() shl 16) or (pa.toLong() shl 8) or pb.toLong()

  private fun collide() {
    val seen = HashSet<Long>()
    for (i in bodies.indices) for (j in i + 1 until bodies.size) {
      val a0 = bodies[i]; val b0 = bodies[j]
      if (a0.held || b0.held || a0.fixed && b0.fixed) continue
      if (a0.kind and b0.meets == 0 || b0.kind and a0.meets == 0) continue
      val still = (a0.fixed || a0.asleep) && (b0.fixed || b0.asleep)
      if (a0.maxX < b0.minX - .5f || b0.maxX < a0.minX - .5f || a0.maxY < b0.minY - .5f || b0.maxY < a0.minY - .5f) continue
      for (pa in a0.polys.indices) for (pb in b0.polys.indices) {
        val k = key(a0, b0, pa, pb)
        // nothing moves: keep what they had, so they wake with their contacts and impulses
        if (still) { if (contacts.containsKey(k)) seen += k; continue }
        val c = contacts.getOrPut(k) { DenContact(a0, b0, pa, pb) }; seen += k
        val was = c.touching && c.n > 0
        manifold(c)
        // what held a sleeper up has moved away: it wakes and falls
        if (was && !(c.touching && c.n > 0)) { a0.wake(); b0.wake() }
        // a moving thing touching a sleeping one wakes it if it is pushing
        if (c.touching && c.n > 0 && (a0.asleep || b0.asleep)) { val mover = if (a0.asleep) b0 else a0
          if (hypot(mover.vx, mover.vy) > LIN_SLEEP * 2 || abs(mover.w) > ANG_SLEEP * 3) { a0.wake(); b0.wake() } }
      }
    }
    // contacts gone (the bodies apart): a sleeper among them wakes
    for ((k, c) in contacts) if (k !in seen && c.touching && c.n > 0) { c.a.wake(); c.b.wake() }
    contacts.keys.retainAll(seen)
  }

  /** The deepest-reaching separating axis of [p] (body a) against [q] (body b): its separation and edge. */
  private fun maxSep(a: DenBody, pa: Int, b: DenBody, pb: Int): Pair<Float, Int> {
    val ax = a.wx[pa]; val ay = a.wy[pa]; val anx = a.wnx[pa]; val any = a.wny[pa]; val bx = b.wx[pb]; val by = b.wy[pb]
    var best = -Float.MAX_VALUE; var edge = 0
    for (i in ax.indices) { var s = Float.MAX_VALUE; for (k in bx.indices) s = min(s, (bx[k] - ax[i]) * anx[i] + (by[k] - ay[i]) * any[i])
      if (s > best) { best = s; edge = i } }
    return best to edge }

  private fun manifold(c: DenContact) {
    val oldId = c.id.copyOf(); val oldN = c.n; val oldPn = c.pn.copyOf(); val oldPt = c.pt.copyOf()
    c.n = 0; c.touching = false
    // this contact's one polygon of each body (a compound body has one contact per pair of its polygons)
    var bestSep = -Float.MAX_VALUE
    val tmpX = FloatArray(2); val tmpY = FloatArray(2); val tmpS = FloatArray(2); val tmpId = IntArray(2)
    for (pa in c.pa..c.pa) for (pb in c.pb..c.pb) {
      val (sa, ea) = maxSep(c.a, pa, c.b, pb); if (sa > .3f) continue
      val (sb, eb) = maxSep(c.b, pb, c.a, pa); if (sb > .3f) continue
      // a's face unless b's is clearly better (Box2D's tolerance): keeps the choice steady between steps
      val useA = !(sb > .98f * sa + .01f)
      val refB = if (useA) c.a else c.b; val refP = if (useA) pa else pb; val incB = if (useA) c.b else c.a; val incP = if (useA) pb else pa; val e = if (useA) ea else eb
      val rx = refB.wx[refP]; val ry = refB.wy[refP]; val rnx = refB.wnx[refP][e]; val rny = refB.wny[refP][e]
      val n1 = rx.size; val v1x = rx[e]; val v1y = ry[e]; val v2x = rx[(e + 1) % n1]; val v2y = ry[(e + 1) % n1]
      // the incident edge: the one on the other polygon facing most against the reference normal
      val ix = incB.wx[incP]; val iy = incB.wy[incP]; val inx = incB.wnx[incP]; val iny = incB.wny[incP]
      var ie = 0; var dmin = Float.MAX_VALUE; for (k in ix.indices) { val d = inx[k] * rnx + iny[k] * rny; if (d < dmin) { dmin = d; ie = k } }
      val i2 = (ie + 1) % ix.size
      var ax0 = ix[ie]; var ay0 = iy[ie]; var ax1 = ix[i2]; var ay1 = iy[i2]; var id0 = ie; var id1 = i2
      // clip the incident edge to the reference edge's sides
      val tx = v2x - v1x; val ty = v2y - v1y; val tl = hypot(tx, ty); val ux = tx / tl; val uy = ty / tl
      fun clip(lo: Float, hi: Float): Boolean {
        val d0 = ax0 * ux + ay0 * uy; val d1 = ax1 * ux + ay1 * uy
        if (d0 < lo && d1 < lo || d0 > hi && d1 > hi) return false
        if (d0 < lo) { val f = (lo - d0) / (d1 - d0); ax0 += (ax1 - ax0) * f; ay0 += (ay1 - ay0) * f; id0 = id0 or 0x100 }
        else if (d1 < lo) { val f = (lo - d1) / (d0 - d1); ax1 += (ax0 - ax1) * f; ay1 += (ay0 - ay1) * f; id1 = id1 or 0x100 }
        val e0 = ax0 * ux + ay0 * uy; val e1 = ax1 * ux + ay1 * uy
        if (e0 > hi) { val f = (hi - e0) / (e1 - e0); ax0 += (ax1 - ax0) * f; ay0 += (ay1 - ay0) * f; id0 = id0 or 0x200 }
        else if (e1 > hi) { val f = (hi - e1) / (e0 - e1); ax1 += (ax0 - ax1) * f; ay1 += (ay0 - ay1) * f; id1 = id1 or 0x200 }
        return true }
      if (!clip(v1x * ux + v1y * uy, v2x * ux + v2y * uy)) continue
      var k = 0; var deepest = Float.MAX_VALUE
      for ((px, py, id) in listOf(Triple(ax0, ay0, id0), Triple(ax1, ay1, id1))) {
        val s = (px - v1x) * rnx + (py - v1y) * rny
        if (s <= .25f && k < 2) { tmpX[k] = px; tmpY[k] = py; tmpS[k] = s; tmpId[k] = (id shl 8) or (e shl 2) or (if (useA) 1 else 2) or (refP shl 20) or (incP shl 24); k++; deepest = min(deepest, s) } }
      if (k == 0) continue
      val score = -deepest
      if (score <= bestSep) continue
      bestSep = score
      c.n = k; c.touching = true
      // the normal always points from a to b
      c.nx = if (useA) rnx else -rnx; c.ny = if (useA) rny else -rny
      for (q in 0 until k) { c.px[q] = tmpX[q]; c.py[q] = tmpY[q]; c.sep[q] = tmpS[q]; c.id[q] = tmpId[q] }
      // remember the reference face and incident corners in their own frames, for the position pass
      c.refA = useA
      val rc = cos(refB.a); val rs = sin(refB.a)
      c.lnx = rc * rnx + rs * rny; c.lny = -rs * rnx + rc * rny
      val qx = v1x - refB.x; val qy = v1y - refB.y; c.lpx = rc * qx + rs * qy; c.lpy = -rs * qx + rc * qy
      val ic = cos(incB.a); val iss = sin(incB.a)
      for (q in 0 until k) { val dx = c.px[q] - incB.x; val dy = c.py[q] - incB.y; c.ipx[q] = ic * dx + iss * dy; c.ipy[q] = -iss * dx + ic * dy }
    }
    // warm start from last step's impulses, matched by feature
    for (q in 0 until c.n) { c.pn[q] = 0f; c.pt[q] = 0f; for (o in 0 until oldN) if (oldId[o] == c.id[q]) { c.pn[q] = oldPn[o]; c.pt[q] = oldPt[o] } }
  }

  private fun prepare(c: DenContact, h: Float) {
    val a = c.a; val b = c.b; val nx = c.nx; val ny = c.ny; val tx = -ny; val ty = nx
    c.hit = 0f
    for (q in 0 until c.n) {
      val rax = c.px[q] - a.x; val ray = c.py[q] - a.y; val rbx = c.px[q] - b.x; val rby = c.py[q] - b.y
      val ran = rax * ny - ray * nx; val rbn = rbx * ny - rby * nx
      c.massN[q] = 1 / (a.invM + b.invM + a.invI * ran * ran + b.invI * rbn * rbn)
      val rat = rax * ty - ray * tx; val rbt = rbx * ty - rby * tx
      c.massT[q] = 1 / (a.invM + b.invM + a.invI * rat * rat + b.invI * rbt * rbt)
      // relative speed along the normal: negative is closing
      val dvx = b.vx - b.w * rby - a.vx + a.w * ray; val dvy = b.vy + b.w * rbx - a.vy - a.w * rax
      val vn = dvx * nx + dvy * ny
      c.bounceV[q] = if (vn < -BOUNCE_MIN) -max(a.bounce, b.bounce) * vn else 0f
      if (-vn > c.hit) c.hit = -vn
    }
    if (c.hit > BOUNCE_MIN) hits += DenHit(a, b, c.px[0], c.py[0], c.hit)
  }

  /** Last step's impulses applied again at the start (after every contact has measured its closing speed: a stack's
   *  weight carried in a warm start would otherwise look like an impact and bounce). */
  private fun warm(c: DenContact) {
    val a = c.a; val b = c.b; val nx = c.nx; val ny = c.ny; val tx = -ny; val ty = nx
    for (q in 0 until c.n) {
      val rax = c.px[q] - a.x; val ray = c.py[q] - a.y; val rbx = c.px[q] - b.x; val rby = c.py[q] - b.y
      val px = c.pn[q] * nx + c.pt[q] * tx; val py = c.pn[q] * ny + c.pt[q] * ty
      a.vx -= a.invM * px; a.vy -= a.invM * py; a.w -= a.invI * (rax * py - ray * px)
      b.vx += b.invM * px; b.vy += b.invM * py; b.w += b.invI * (rbx * py - rby * px) }
  }

  private fun solveVel(c: DenContact) {
    val a = c.a; val b = c.b; val nx = c.nx; val ny = c.ny; val tx = -ny; val ty = nx
    val mu = sqrt(a.friction * b.friction)
    for (q in 0 until c.n) {
      val rax = c.px[q] - a.x; val ray = c.py[q] - a.y; val rbx = c.px[q] - b.x; val rby = c.py[q] - b.y
      // friction first, within what the normal push allows
      var dvx = b.vx - b.w * rby - a.vx + a.w * ray; var dvy = b.vy + b.w * rbx - a.vy - a.w * rax
      val vt = dvx * tx + dvy * ty
      val maxT = mu * c.pn[q]; val oldT = c.pt[q]; c.pt[q] = (oldT - c.massT[q] * vt).coerceIn(-maxT, maxT); val dt = c.pt[q] - oldT
      var px = dt * tx; var py = dt * ty
      a.vx -= a.invM * px; a.vy -= a.invM * py; a.w -= a.invI * (rax * py - ray * px)
      b.vx += b.invM * px; b.vy += b.invM * py; b.w += b.invI * (rbx * py - rby * px)
      // then the normal: never pulling
      dvx = b.vx - b.w * rby - a.vx + a.w * ray; dvy = b.vy + b.w * rbx - a.vy - a.w * rax
      val vn = dvx * nx + dvy * ny
      val oldN = c.pn[q]; c.pn[q] = max(0f, oldN - c.massN[q] * (vn - c.bounceV[q])); val dn = c.pn[q] - oldN
      px = dn * nx; py = dn * ny
      a.vx -= a.invM * px; a.vy -= a.invM * py; a.w -= a.invI * (rax * py - ray * px)
      b.vx += b.invM * px; b.vy += b.invM * py; b.w += b.invI * (rbx * py - rby * px)
    }
  }

  /** Pushes overlapping bodies apart (Box2D's position pass). Returns the deepest separation seen. */
  private fun solvePos(c: DenContact): Float {
    val a = c.a; val b = c.b; var worst = 0f
    val ref = if (c.refA) a else b; val inc = if (c.refA) b else a
    for (q in 0 until c.n) {
      val rc = cos(ref.a); val rs = sin(ref.a)
      var nx = rc * c.lnx - rs * c.lny; var ny = rs * c.lnx + rc * c.lny
      val plx = ref.x + rc * c.lpx - rs * c.lpy; val ply = ref.y + rs * c.lpx + rc * c.lpy
      val ic = cos(inc.a); val iss = sin(inc.a)
      val cx = inc.x + ic * c.ipx[q] - iss * c.ipy[q]; val cy = inc.y + iss * c.ipx[q] + ic * c.ipy[q]
      val s = (cx - plx) * nx + (cy - ply) * ny
      if (!c.refA) { nx = -nx; ny = -ny }
      worst = min(worst, s)
      val corr = (.2f * (s + SLOP)).coerceIn(-.6f, 0f); if (corr == 0f) continue
      val rax = cx - a.x; val ray = cy - a.y; val rbx = cx - b.x; val rby = cy - b.y
      val ran = rax * ny - ray * nx; val rbn = rbx * ny - rby * nx
      val k = a.invM + b.invM + a.invI * ran * ran + b.invI * rbn * rbn; if (k <= 0f) continue
      val imp = -corr / k; val px = imp * nx; val py = imp * ny
      if (awake(a)) { a.x -= a.invM * px; a.y -= a.invM * py; if (!a.fixedTurn) a.a -= a.invI * (rax * py - ray * px); a.update() }
      if (awake(b)) { b.x += b.invM * px; b.y += b.invM * py; if (!b.fixedTurn) b.a += b.invI * (rbx * py - rby * px); b.update() }
    }
    return worst }

  // ---- sleeping, by islands of touching bodies

  private fun sleep(h: Float) {
    val dyn = bodies.filter { !it.fixed && !it.held }
    if (dyn.isEmpty()) return
    val ix = HashMap<DenBody, Int>(); dyn.forEachIndexed { i, b -> ix[b] = i }
    val up = IntArray(dyn.size) { it }
    fun root(i: Int): Int { var r = i; while (up[r] != r) { up[r] = up[up[r]]; r = up[r] }; return r }
    for (c in contacts.values) if (c.touching && c.n > 0) { val i = ix[c.a] ?: continue; val j = ix[c.b] ?: continue; up[root(i)] = root(j) }
    for (b in dyn) if (!b.asleep) { if (hypot(b.vx, b.vy) < LIN_SLEEP && abs(b.w) < ANG_SLEEP) b.still += h else b.still = 0f }
    val least = HashMap<Int, Float>(); val anyAwake = HashMap<Int, Boolean>()
    for ((i, b) in dyn.withIndex()) { val r = root(i); least[r] = min(least[r] ?: Float.MAX_VALUE, if (b.asleep) Float.MAX_VALUE else b.still); if (!b.asleep) anyAwake[r] = true }
    for ((i, b) in dyn.withIndex()) { val r = root(i)
      if (anyAwake[r] == true && (least[r] ?: 0f) >= SLEEP_AFTER) { b.asleep = true; b.vx = 0f; b.vy = 0f; b.w = 0f; sleptGx = gx; sleptGy = gy }
      // a sleeper in an island with a moving body wakes with it
      else if (b.asleep && anyAwake[r] == true && (least[r] ?: 0f) < SLEEP_AFTER) { val moving = dyn.indices.any { root(it) == r && !dyn[it].asleep && dyn[it].still == 0f }; if (moving) b.wake() } }
  }

  /** The topmost loose body under a point (a finger), or null. */
  fun at(px: Float, py: Float, pad: Float = 0f): DenBody? = bodies.lastOrNull { !it.fixed && !it.held && (it.contains(px, py) || pad > 0f && px in it.minX - pad..it.maxX + pad && py in it.minY - pad..it.maxY + pad) }
  /** What [b] is resting on, if anything: the body below it along gravity. */
  fun under(b: DenBody): DenBody? { val g = hypot(gx, gy); if (g < 1f) return null; val ux = gx / g; val uy = gy / g
    return contacts.values.filter { it.touching && it.n > 0 && (it.a === b || it.b === b) }.firstOrNull { c -> val s = if (c.a === b) 1f else -1f; (c.nx * ux + c.ny * uy) * s > .6f }?.let { if (it.a === b) it.b else it.a } }
  /** Total moving energy of the loose bodies (per unit mass, lights squared a second squared): a measure of a shake. */
  fun energy(): Float = bodies.filter { !it.fixed && !it.held }.sumOf { (.5f * (it.vx * it.vx + it.vy * it.vy) + .5f * it.w * it.w * it.radius * it.radius).toDouble() }.toFloat()
}
