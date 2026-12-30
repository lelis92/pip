package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class LifeScenesTest {
  private val doc = listOf(1f, .8f, 1f, .4f)
  private fun all(calm: Boolean): List<Scene> = listOf(Pebbles(calm, true), Pebbles(calm, false), Pebbles(calm, false, walkIn = false),
    Lenses(calm), Reading(calm, doc), Goodnight(calm), Morning(calm))
  private fun r(i: Int, j: Int) = ((i * 37 + j * 91) % 100) / 100f
  private fun layer(sc: Scene, s: Float) = FloatArray(COLS * ROWS).also { o -> sc.frame(s); for (j in 0 until ROWS) for (i in 0 until COLS) o[j * COLS + i] = sc.light(i, j, s, 0f, r(i, j)) }
  private fun span(sc: Scene) = if (sc.length.isInfinite()) 30f else sc.length

  @Test fun everySceneHasAFaceUntilItEndsByItself() {
    for (calm in listOf(false, true)) for (sc in all(calm)) { var s = 0f
      while (s < span(sc)) { assertNotNull("${sc.kind} at $s", sc.pose(s)); s += .05f }
      if (!sc.length.isInfinite()) { assertTrue(sc.over(sc.length)); assertNull(sc.pose(sc.length + .01f)) } } }

  @Test fun anythingTheyDoEndsItWithinHalfASecond() {
    for (calm in listOf(false, true)) for (sc in all(calm)) for (at in listOf(.3f, 2.8f, 4.2f)) { val x = all(calm)[all(calm).indexOfFirst { it.kind == sc.kind }]
      x.end(at); assertTrue("${x.kind} exit ${x.exit}", x.exit <= .5f); assertTrue(x.over(at + x.exit))
      // once gone, his face is his own again: the scene draws nothing
      val o = layer(x, at + x.exit); assertTrue("${x.kind} still drawing after it left", o.all { it == 0f }) } }

  @Test fun reducedMotionIsOneStillPicture() {
    for (sc in all(true)) { val first = sc.pose(0f); val pic = layer(sc, 0f); val d0 = sc.dim(0f)
      for (s in listOf(.4f, 1.3f, 2.2f)) { assertEquals("${sc.kind} face moves", first, sc.pose(s)); assertArrayEquals("${sc.kind} lights move at $s", pic, layer(sc, s), 0f); assertEquals(d0, sc.dim(s), 0f) }
      assertTrue("${sc.kind} makes no sound in reduced motion", sc.cues.isEmpty()) } }

  @Test fun noLightFlashes() {
    // no light changes between dark and lit more than three times in any second
    for (sc in all(false)) { val n = (span(sc) * 60).toInt(); val frames = (0 until n).map { layer(sc, it / 60f) }
      // a flash is a light going from dim (under a quarter) to bright (over three quarters) and back; an edge drifting
      // across a light only changes it a little
      for (q in 0 until COLS * ROWS) { val flips = mutableListOf<Int>(); var on = frames[0][q] > .5f
        for (f in 1 until n) { val v = frames[f][q]; if (!on && v > .75f || on && v < .25f) { flips += f; on = !on } }
        for (k in 0 until flips.size - 3) assertTrue("${sc.kind} light $q flickers at ${flips.subList(k, k + 4).map { it / 60f }}", flips[k + 3] - flips[k] >= 60) } }
    // and the whole face never dims or brightens quickly
    for (sc in all(false)) { var s = 0f; while (s < span(sc)) { assertTrue(abs(sc.dim(s + .05f) - sc.dim(s)) < .06f); s += .05f } } }

  private fun lit(sc: Scene, s: Float, i: Int, j: Int) = layer(sc, s)[j * COLS + i]
  /** The separate lit shapes in a column band of a layer: stones read apart, never as one mound. */
  private fun shapes(o: FloatArray, cols: IntRange): Int { val seen = BooleanArray(o.size); var n = 0
    for (q in o.indices) { if (seen[q] || o[q] < .5f || q % COLS !in cols) continue; n++; val st = ArrayDeque(listOf(q)); seen[q] = true
      while (st.isNotEmpty()) { val c = st.removeLast(); val i = c % COLS; val j = c / COLS
        for ((di, dj) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) { val a = i + di; val b = j + dj; val k = b * COLS + a
          if (a in cols && b in 0 until ROWS && !seen[k] && o[k] >= .5f) { seen[k] = true; st.addLast(k) } } } }
    return n }

  @Test fun fourSeparateStonesArriveOneAtATime() {
    val sc = Pebbles(false, true); val pile = 21..35
    assertEquals("you walk in on the bottom stone", 1, shapes(layer(sc, .1f), pile))
    assertEquals(2, shapes(layer(sc, 1.4f), pile)); assertEquals(3, shapes(layer(sc, 2.62f), pile)); assertEquals(4, shapes(layer(sc, 4.4f), pile))
    // each smaller than the one below, and the pile about two thirds of his height
    val o = layer(sc, 4.4f); val rows = (0 until ROWS).filter { j -> pile.any { o[j * COLS + it] >= .5f } }
    assertTrue("pile ${rows.first()}..${rows.last()}", rows.last() - rows.first() + 1 >= 14)
    val widths = rows.map { j -> pile.count { o[j * COLS + it] >= .5f } }.filter { it > 0 }
    assertTrue("narrower towards the top: $widths", widths.first() < widths.last())
    // the air is cleared around the stones, so they read apart
    sc.light(28, (rows.first() + rows.last()) / 2, 4.4f, 0f, .5f)
    var dark = 0; for (j in rows) for (i in pile) { sc.light(i, j, 4.4f, 0f, .5f); if (o[j * COLS + i] < .1f && sc.airHere < .3f) dark++ }
    assertTrue("dark around the stones: $dark", dark > 15) }

  @Test fun theTopStoneHoldsOrTumblesOutOfHisLights() {
    val held = Pebbles(false, true); val fell = Pebbles(false, false)
    val top = (0..35).flatMap { i -> (8..14).map { j -> i to j } }
    fun topLit(sc: Scene, s: Float) = top.count { (i, j) -> i > 24 && lit(sc, s, i, j) > .5f }
    assertTrue(topLit(held, 6.6f) > 4); assertEquals(0, topLit(fell, fell.lineAt))
    // it leaves past the right edge: never over the other stones or his face on the way
    val three = layer(fell, fell.lineAt).count { it >= .5f }
    var s = Pebbles.TIP; while (s < fell.lineAt) { val o = layer(fell, s); if (o.count { it >= .5f } > three + 2) assertEquals("touching the pile at $s", 4, shapes(o, 0..35)); s += .05f }
    for (sc in listOf(held, fell)) assertTrue(layer(sc, sc.length - .2f).all { it == 0f })
    // he ends where he always is
    for (sc in listOf(held, fell)) sc.pose(sc.length - .01f)!!.arr().zip(Pose().arr()).forEach { (a, b) -> assertEquals(b, a, .05f) } }

  @Test fun pebblesYouWalkInOnAreAlreadyThere() {
    assertTrue(layer(Pebbles(false, true, walkIn = true), 0f).count { v -> v > .9f } > 15)
    assertEquals(0, layer(Pebbles(false, true, walkIn = false), 0f).count { v -> v > .9f }) }

  @Test fun hisEyesFollowTheStoneHeIsLowering() {
    val sc = Pebbles(false, true); assertTrue(sc.pose(1.0f)!!.ly > sc.pose(.6f)!!.ly); assertTrue(sc.pose(3.9f)!!.ly > sc.pose(3.4f)!!.ly) }

  @Test fun lensesAppearOnlyAsLensesAndTurnBackIntoEyes() {
    run { val sc = Lenses(false)
      assertEquals(0f, sc.pose(0f)!!.lens, 0f); assertEquals(1f, sc.pose(3f)!!.lens, 0f); assertEquals(0f, sc.pose(6.5f)!!.lens, 0f) } }

  @Test fun readingLightsEachLineInTurnAndFillsBothPages() {
    val sc = Reading(false, doc); fun read(s: Float) = layer(sc, s).count { it == 1f }
    val before = read(1.2f); val mid = read(3f); val late = read(5.2f)
    assertTrue("lines light as he reads: $before $mid $late", before < mid && mid < late)
    // seven lines on each page, the document running on round to fill the second one
    fun lines(o: FloatArray, cols: IntRange) = (12 until ROWS).count { j -> cols.count { i -> o[j * COLS + i] in .4f..1f } >= 2 }
    val o = layer(sc, 2f); assertEquals(7, lines(o, 5..15)); assertEquals(7, lines(o, 20..30))
    // his eyes follow the line he reads, left to right
    assertTrue(sc.pose(1.4f)!!.lx < sc.pose(2f)!!.lx) }

  @Test fun goodnightDimsOnceAndOneZRises() {
    val sc = Goodnight(false); assertEquals(1f, sc.dim(0f), 0f); assertEquals(Goodnight.DIM, sc.dim(sc.length), .001f)
    val zs = (0..(sc.length * 20).toInt()).map { layer(sc, it / 20f).any { v -> v > .3f } }
    assertEquals("one Z", 1, zs.zipWithNext().count { (a, b) -> !a && b }) }

  @Test fun theMorningStartsAsleepAndEndsBright() {
    val sc = Morning(false); assertEquals(Goodnight.asleep, sc.pose(0f)); assertEquals(Goodnight.DIM, sc.dim(0f), .001f); assertEquals(1f, sc.dim(sc.length), 0f)
    assertTrue("a slow wide squeeze", sc.pose(1.9f)!!.let { it.w > 3.3f && it.hL < 1.7f }); assertTrue("tall eyes", sc.pose(3f)!!.hL > 4.4f)
    assertTrue("a tiny shake", (0..10).map { sc.pose(2.7f + it * .04f)!!.x }.let { x -> x.max() - x.min() in .2f..1f }); assertTrue("a blink", sc.pose(3.66f)!!.hL < .5f)
    assertTrue("then a smile", sc.pose(4.6f)!!.curve > 1.7f) }

  @Test fun cuesAreTheirOwnShortSoundsInsideTheScene() {
    for (sc in all(false)) { val c = sc.cues; assertTrue(c.size <= 8); assertEquals(c.sortedBy { it.at }.map { it.at }, c.map { it.at }.sorted())
      for (q in c) { assertTrue("${sc.kind} ${q.sound}", q.sound.startsWith("life_") || q.sound.startsWith("sig_")); if (!sc.length.isInfinite()) assertTrue(q.at < sc.length) } } }
}
