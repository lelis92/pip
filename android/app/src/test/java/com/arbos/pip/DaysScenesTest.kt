package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

/** The scenes of his days, held to the same rules as LifeScenesTest, and each telling its own small story. */
class DaysScenesTest {
  private val names = (DaysStory.THREADS.flatMap { t -> t.beats.map { it.scene } + t.rest }).distinct()
  private fun all(calm: Boolean): List<Scene> = names.flatMap { n -> listOf(0, 1).map { DaysScenes.make(n, calm, it)!! } } + DayMeet(calm)
  private fun r(i: Int, j: Int) = ((i * 37 + j * 91) % 100) / 100f
  private fun layer(sc: Scene, s: Float) = FloatArray(COLS * ROWS).also { o -> sc.frame(s); for (j in 0 until ROWS) for (i in 0 until COLS) o[j * COLS + i] = sc.light(i, j, s, 0f, r(i, j)) }
  private fun lit(o: FloatArray) = o.count { it > .5f }
  private fun name(sc: Scene) = sc.javaClass.simpleName

  @Test fun everySceneTheStoryNamesExists() {
    for (n in names) assertNotNull(n, DaysScenes.make(n, false)); assertNull(DaysScenes.make("light:nonsense", false)); assertNull(DaysScenes.make("nothing", false)) }

  @Test fun everySceneHasAFaceUntilItEndsByItselfAndEndsWhereHeIs() {
    for (calm in listOf(false, true)) for (sc in all(calm)) { var s = 0f
      while (s < sc.length) { assertNotNull("${name(sc)} at $s", sc.pose(s)); s += .05f }
      assertTrue(sc.over(sc.length)); assertNull(sc.pose(sc.length + .01f))
      if (!calm && sc !is DayMeet) sc.pose(sc.length - .01f)!!.arr().zip(Pose().arr()).forEachIndexed { k, (a, b) -> assertEquals("${name(sc)} ends off his own face ($k)", b, a, .45f) } } }

  @Test fun anythingTheyDoEndsItWithinHalfASecond() {
    for (calm in listOf(false, true)) for (k in all(calm).indices) for (at in listOf(.3f, 1.9f, 3.1f)) { val x = all(calm)[k]
      x.end(at); assertTrue(x.exit <= .5f); assertTrue(x.over(at + x.exit))
      assertTrue("${name(x)} still drawing after it left", layer(x, at + x.exit).all { it == 0f }) } }

  @Test fun reducedMotionIsOneStillPictureWithoutSound() {
    for (sc in all(true)) { val first = sc.pose(0f); val pic = layer(sc, 0f); val d0 = sc.dim(0f)
      for (s in listOf(.4f, 1.3f, 2.2f, 3.3f)) { assertEquals("${name(sc)} face moves", first, sc.pose(s)); assertArrayEquals("${name(sc)} lights move at $s", pic, layer(sc, s), 0f); assertEquals(d0, sc.dim(s), 0f) }
      assertTrue(sc.cues.isEmpty()) } }

  @Test fun reducedMotionStillsTellTheStory() {
    // the still of each step is not just his plain face: it shows what happened
    for (n in names) { val sc = DaysScenes.make(n, true)!!; assertTrue("$n still is his plain face", sc.pose(0f) != Pose() || lit(layer(sc, 0f)) > 0 || sc.dim(0f) < 1f) } }

  @Test fun noLightFlashesAndTheFaceNeverDimsQuickly() {
    for (sc in all(false)) { val n = (sc.length * 60).toInt(); val frames = (0 until n).map { layer(sc, it / 60f) }
      for (q in 0 until COLS * ROWS) { val flips = mutableListOf<Int>(); var on = frames[0][q] > .5f
        for (f in 1 until n) { val v = frames[f][q]; if (!on && v > .75f || on && v < .25f) { flips += f; on = !on } }
        for (k in 0 until flips.size - 3) assertTrue("${name(sc)} light $q flickers at ${flips.subList(k, k + 4).map { it / 60f }}", flips[k + 3] - flips[k] >= 60) }
      var s = 0f; while (s < sc.length) { assertTrue(abs(sc.dim(s + .05f) - sc.dim(s)) < .06f); s += .05f } } }

  @Test fun cuesAreHisOwnShortSoundsInsideTheScene() {
    for (sc in all(false)) { assertTrue(sc.cues.size <= 8); for (q in sc.cues) { assertTrue(q.sound.startsWith("life_") || q.sound.startsWith("sig_")); assertTrue(q.at < sc.length) } }
    for (sc in all(false)) assertTrue("${name(sc)}: its line comes while it plays", sc.lineAt < sc.length) }

  // ---- each one's own story

  @Test fun theCornerLightIsOneLightInTheCornerAndBlinksSlowly() {
    val sc = DayLight(false, "twice"); val o = layer(sc, .5f); assertEquals(1, lit(o)); assertTrue(o[23 * COLS + 3] > .9f)
    assertTrue("off while it blinks", layer(sc, 1.4f)[23 * COLS + 3] < .25f); assertTrue(layer(sc, 1.9f)[23 * COLS + 3] > .9f)
    // dark around it, so it reads as a light of its own
    sc.light(4, 23, .5f, 0f, .5f); assertTrue(sc.airHere < .3f)
    // nearer once it has moved; it gathers slowly the first time
    assertTrue(layer(DayLight(false, "closer"), 1f)[22 * COLS + 6] > .9f); assertEquals(0, lit(layer(DayLight(false, "notice"), 0f)))
    // and his eyes go to it
    assertTrue(DayLight(false, "notice").pose(1.2f)!!.lx < -2f) }

  @Test fun whenHeBlinksAtItItBlinksBack() {
    val sc = DayLight(false, "reply"); assertTrue("he blinks first", sc.pose(1.5f)!!.hL < .5f); assertTrue(layer(sc, 1.5f)[23 * COLS + 3] > .9f)
    assertTrue("then it does", layer(sc, 2.1f)[23 * COLS + 3] < .25f); assertTrue(sc.pose(2.1f)!!.hL > 3f)
    // the reflection: both at once
    val m = DayLight(false, "mirror"); assertTrue(m.pose(1.6f)!!.hL < .5f && layer(m, 1.6f)[22 * COLS + 6] < .25f) }

  @Test fun theWinkFailsWithBothEyesAndEndsWithOne() {
    DayWink(false, "fail").pose(1.3f)!!.let { assertTrue(it.hL < .6f && it.hR < .6f) }
    DayWink(false, "half").pose(1.6f)!!.let { assertTrue(it.hL < .6f && it.hR in 1f..2.4f) }
    DayWink(false, "done").pose(1.6f)!!.let { assertTrue(it.hL < .6f && it.hR > 3f) }
    assertTrue("in the dark his lights are down", DayWink(false, "dark").dim(2f) < .7f) }

  @Test fun notesRiseFromHisMouthHigherForHigherNotesAndTheTuneIsTheChosenOne() {
    val a = DaysScenes.make("hum:tune", false, 0) as DayHum; val b = DaysScenes.make("hum:tune", false, 1) as DayHum
    assertArrayEquals(DaysScenes.A + DaysScenes.A, a.notes); assertArrayEquals(DaysScenes.B + DaysScenes.B, b.notes)
    assertNotEquals(a.cues.map { it.rate }, b.cues.map { it.rate })
    fun top(sc: Scene, s: Float) = layer(sc, s).withIndex().filter { it.value > .5f }.minOfOrNull { it.index / COLS } ?: 99
    assertTrue("a note rises", top(a, .9f) > top(a, 1.6f))
    // the flat one droops instead
    val f = DaysScenes.make("hum:flat", false)!!; assertTrue(f.pose(f.length - 1.2f)!!.curve < 0f) }

  @Test fun countingLightsUpARowAndThe972IsDrawn() {
    val r = DayCount(false, "row"); assertTrue(lit(layer(r, 1f)) < lit(layer(r, 2.4f))); assertEquals(36, lit(layer(r, .5f + 36 * .06f + .2f)))
    assertTrue("lost: the counted lights go", lit(layer(DayCount(false, "lost"), 3.4f)) == 0)
    val d = DayCount(false, "done"); assertTrue(lit(layer(d, 2.5f)) >= 30)
    assertTrue("the digits sit above his face", layer(d, 2.5f).withIndex().filter { it.value > .5f }.all { it.index / COLS <= 5 }) }

  @Test fun heGoesUpToTheTopRowAndThePeekReachesIt() {
    assertTrue(DayTop(false, "peek").pose(3f)!!.y < -7f); assertTrue(DayTop(false, "scared").pose(2f)!!.y in -3f..-1.5f)
    assertTrue(lit(layer(DayTop(false, "peek"), 3f)) == 0 && layer(DayTop(false, "peek"), 3f).take(COLS).all { it > .3f }) }

  @Test fun theJarHoldsHisWordsAndOneDropsIn() {
    for (n in 1..5) { val sc = DayJar(false, n); val o = layer(sc, 3f); val inJar = (28..32).sumOf { i -> (16..24).count { j -> o[j * COLS + i] > .5f } }; assertEquals("jar $n", n, inJar) }
    val rj = DayJar(false, 4, reject = true); val o = layer(rj, 4.4f); assertEquals(4, (28..32).sumOf { i -> (16..24).count { j -> o[j * COLS + i] > .5f } }) }

  @Test fun hisNameIsWrittenLightByLightAndTheBackwardsPIsBackwards() {
    val done = DayWrite(false, "done"); val back = DayWrite(false, "back")
    assertTrue(lit(layer(done, 1f)) < lit(layer(done, 3f)))
    val a = layer(done, done.length - 1.5f); val b = layer(back, back.length - 1.5f)
    // the last letter: a P has its bowl on the right, the backwards one on the left
    // the last letter's stem: on its left for a P, on its right for the backwards one
    assertTrue(a[13 * COLS + 32] > .5f && a[13 * COLS + 35] < .5f); assertTrue(b[13 * COLS + 35] > .5f && b[13 * COLS + 32] < .5f)
    // and nothing written comes near his eye
    assertTrue(layer(done, done.length - 1.5f).withIndex().filter { it.value > .5f && it.index / COLS < 17 }.all { it.index % COLS >= 24 })
    assertTrue("his eyes follow the pen", done.pose(1f)!!.ly != done.pose(2.5f)!!.ly || done.pose(1f)!!.lx != done.pose(2.5f)!!.lx) }

  @Test fun inTheFirstMinuteHeIsBusyThenSeesYouAndIsGlad() {
    val sc = DayMeet(false); assertTrue(sc.pose(.3f)!!.lx < -2f); assertTrue(sc.pose(1.25f)!!.hL > 4f); assertTrue(sc.pose(2.2f)!!.curve > 1.7f); assertTrue(sc.length < 3f) }
}
