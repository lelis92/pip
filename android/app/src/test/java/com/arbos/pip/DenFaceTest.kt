package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

/** Pip's finer den face (DenFace.kt, 0.32): the expressions, their changes without popping, blinks, and the mapping. */
class DenFaceTest {
  private fun cue(mood: String = "IDLE", reaction: String = "", age: Float = 0f, lean: String = "pip", act: String = "IDLE") =
    DenFace.Cue().also { it.mood = mood; it.reaction = reaction; it.age = age; it.lean = lean; it.act = act }
  private fun run(f: DenFace, c: DenFace.Cue, s: Float, view: Float = 0f, each: (Int) -> Unit = {}) { repeat((s * 60).toInt()) { f.step(1 / 60f, c, 0f, 0f, view); each(it) } }
  private fun drawn(f: DenFace, x: DenFace.X, view: Float = 0f): List<Int> { f.show(x); f.compose(view); return f.canvas.toList() }

  @Test fun everyMaskIsWholeAndUsesOnlyTheDensColours() {
    val allowed = setOf(DenPal.CREAM, DenPal.LEMON, DenPal.YELLOW, DenPal.AMBER, DenPal.DARK_TEAL, DenPal.BLACK, DenPal.ORANGE, DenPal.RUST)
    for ((k, m) in DenFace.MASKS) { assertTrue(k, m.w > 0 && m.h > 0); assertTrue("$k colours", m.c.all { it == -1 || it in allowed }) }
    for (x in DenFace.X.entries) { for (n in listOfNotNull("eye:" + x.eyeL, x.eyeR?.let { "eye:$it" }, "mouth:" + x.mouth, x.browL?.let { "brow:$it" }, x.browR?.let { "brow:$it" }))
      assertTrue("${x.id}: $n", n in DenFace.MASKS) }
  }

  @Test fun atLeastTwentyExpressionsAndEveryOneLooksDifferent() {
    val f = DenFace(1); val faces = DenFace.X.entries.associateWith { drawn(f, it) }
    assertTrue("${faces.size} expressions", faces.size >= 20)
    for (a in faces.keys) for (b in faces.keys) if (a < b) assertNotEquals("${a.id} and ${b.id} are drawn alike", faces[a], faces[b])
  }

  @Test fun theNeutralEyesAreTallRoundedAndLit() {
    val f = DenFace(1); f.show(DenFace.X.CONTENT); f.compose(0f)
    // the left eye: 10 cells across and 19 down, its corners rounded, a lemon sheen, a yellow lit lower edge
    val cells = (-16..-7).flatMap { x -> (-9..9).map { y -> f.at(x, y) } }
    assertTrue(cells.count { it == DenPal.CREAM } > 140)
    assertEquals("a rounded top corner", -1, f.at(-16, -9)); assertEquals(DenPal.CREAM, f.at(-14, -9))
    assertEquals("the sheen", DenPal.LEMON, f.at(-14, -6)); assertEquals("the lit lower edge", DenPal.YELLOW, f.at(-14, 8))
    // the right eye is its mirror, and the smile sits below between them
    for (y in -9..9) for (i in 0..9) assertEquals("mirror at $i,$y", f.at(-16 + i, y), f.at(15 - i, y))
    assertEquals(DenPal.YELLOW, f.at(0, 10))
  }

  @Test fun aChangeOfFaceNeverPops() {
    // every change goes through a squint: no frame jumps straight from one open face to another
    val f = DenFace(2); f.show(DenFace.X.CONTENT); val c = cue(mood = "LISTEN")
    val opens = mutableListOf<Float>(); run(f, c, 2f) { opens += f.open }
    assertEquals(DenFace.X.LISTENING, f.shown)
    assertTrue("it squinted on the way (${opens.min()})", opens.min() <= .5f)
    // into a shape (happy arcs) it closes fully first
    val g = DenFace(3); g.show(DenFace.X.CONTENT); val mins = mutableListOf<Float>()
    run(g, cue(mood = "POKED", reaction = "hop"), .6f) { mins += g.open }
    assertEquals(DenFace.X.HAPPY, g.shown); assertEquals("closed on the swap", 0f, mins.min(), 0f)
  }

  @Test fun itDoesNotFlickerWhenTheMoodChurns() {
    val f = DenFace(4); f.show(DenFace.X.CONTENT); var changes = 0; var last = f.shown
    repeat(600) { k -> val c = cue(mood = if ((k / 12) % 2 == 0) "LISTEN" else "IDLE"); f.step(1 / 60f, c, 0f, 0f, 0f); if (f.shown != last) { changes++; last = f.shown } }
    assertTrue("a mood that flips every 0.2 s changes the face $changes times in 10 s", changes <= 2)
  }

  @Test fun heBlinksByHimselfAtNaturalGaps() {
    val f = DenFace(5); f.show(DenFace.X.CONTENT); var blinks = 0; var was = 1f
    run(f, cue(), 60f) { if (f.open < .1f && was >= .1f) blinks++; was = f.open }
    assertTrue("$blinks blinks a minute", blinks in 8..30)
    // not with his eyes as arcs
    val g = DenFace(6); g.show(DenFace.X.HAPPY); var shut = 0
    run(g, cue(mood = "POKED", reaction = "hop"), 5f) { if (g.open < .1f) shut++ }
    assertEquals(0, shut)
  }

  @Test fun moodsTouchesAndFeelingsMapToTheirFaces() {
    val idle = DenFace.X.CONTENT
    fun p(c: DenFace.Cue) = DenFace.pick(c, idle).first
    assertEquals(DenFace.X.LISTENING, p(cue(mood = "LISTEN")))
    assertEquals(DenFace.X.THINKING, p(cue(mood = "THINK")))
    assertEquals(DenFace.X.GIGGLING, p(cue(mood = "POKED", reaction = "giggle")))
    assertEquals(DenFace.X.WINK, p(cue(mood = "POKED", reaction = "wink")))
    assertEquals(DenFace.X.SURPRISED, p(cue(mood = "POKED", reaction = "startle")))
    assertEquals(DenFace.X.LOVE, p(cue(mood = "POKED", reaction = "nuzzle", age = 1f)))
    assertEquals(DenFace.X.POUTING, p(cue(mood = "POKED", reaction = "grumble")))
    assertEquals(DenFace.X.SHY, p(cue(mood = "POKED", reaction = "peek")))
    assertEquals(DenFace.X.PURR, p(cue(mood = "PURR")))
    assertEquals(DenFace.X.DIZZY, p(cue(mood = "DIZZY")))
    assertEquals(DenFace.X.CROSS, p(cue(lean = "cross")))
    assertEquals(DenFace.X.SAD, p(cue(lean = "hurt")))
    assertEquals(DenFace.X.DETERMINED, p(cue(act = "PICK")))
    assertEquals(DenFace.X.YAWNING, p(cue(act = "YAWN")))
    assertEquals(DenFace.X.ASLEEP, p(cue(act = "SLEEP")))
    assertEquals(DenFace.X.WORRIED, p(cue(mood = "WORRY")))
    // a touch is shown at once
    assertTrue(DenFace.pick(cue(mood = "POKED", reaction = "boop"), idle).second)
    // LightFace's own faces (a scene) find their nearest
    assertEquals(DenFace.X.HAPPY, DenFace.classify(Pose(joy = 1f).arr()))
    assertEquals(DenFace.X.WINK, DenFace.classify(Pose(hL = .42f, hR = 3.4f).arr()))
    assertEquals(DenFace.X.CONTENT, DenFace.classify(Pose().arr()))
  }

  @Test fun idleShowsVarietyOverAFewMinutes() {
    val f = DenFace(7); f.show(DenFace.X.CONTENT); val seen = mutableSetOf<DenFace.X>()
    run(f, cue(), 300f) { seen += f.shown }
    assertTrue("idle showed ${seen.map { it.id }}", seen.size >= 4)
  }

  @Test fun theRoomDrawsHisFaceInHalfLightsAndATouchChangesIt() {
    val r = DenRoom(); r.free = false; repeat(120) { r.step(1 / 60f, 0f, 1f); r.draw() }
    val eyes = r.fine.count { it == DenPal.CREAM }; assertTrue("his eyes in half-lights ($eyes cells)", eyes > 100)
    // only on his body: every face cell's light is his black body (or its lit rim)
    for (q in r.fine.indices) if (r.fine[q] >= 0) { val i = (q % (2 * r.W)) / 2; val j = (q / (2 * r.W)) / 2
      assertTrue("face cell off his body at $i,$j", abs(i - r.pip.rootX) < 16f && j < r.pip.rootY && j > r.pip.rootY - 32f) }
    val before = r.fine.copyOf()
    repeat(40) { r.touch("giggle", it / 60f, .3f, 0f, 1); r.step(1 / 60f, 0f, 1f); r.draw() }
    assertEquals(DenFace.X.GIGGLING, r.pip.fine.shown)
    assertTrue("a giggle shows on his face", before.indices.count { before[it] != r.fine[it] } > 30)
  }

  @Test fun aSlowPhoneCannotBlowUpHisLook() {
    // Nemesis: the look spring stepped with the frame's dt ran away at 30 frames a second and his eyes were gone for good
    for (dt in listOf(1 / 60f, 1 / 30f, .05f)) { val f = DenFace(9); f.show(DenFace.X.CONTENT); var k = 0
      repeat((6f / dt).toInt()) { f.step(dt, cue(), if ((k++ / 10) % 2 == 0) 3f else -3f, 0f, 0f) }
      f.show(DenFace.X.CONTENT); f.compose(0f)
      assertTrue("dt $dt: his eyes are drawn", f.canvas.count { it == DenPal.CREAM } > 100) }
  }

  @Test fun inTheRoomEveryChangeIsDrawnThroughItsClosedFrame() {
    // Nemesis: at rest the room draws 12 times a second, which skipped the squint's closed frames; now it draws every
    // frame while the face moves. A change into happy arcs must reach the picture while his eyes are shut.
    val r = DenRoom(); r.free = false; repeat(180) { r.step(1 / 60f, 0f, 1f); r.draw() }
    var closedDrawn = false; var v = r.version
    repeat(60) { r.touch("hop", it / 60f, .3f, 0f, 1); r.step(1 / 60f, 0f, 1f); r.draw()
      if (r.version != v) { if (r.pip.fine.open == 0f) closedDrawn = true; v = r.version } }
    assertEquals(DenFace.X.HAPPY, r.pip.fine.shown); assertTrue("the closed frame was drawn", closedDrawn)
    // and a surprise into a smile (the boop) closes on the way too
    val f = DenFace(10); f.show(DenFace.X.SURPRISED); val opens = mutableListOf<Float>()
    run(f, cue(mood = "POKED", reaction = "boop", age = 1f), .8f) { opens += f.open }
    assertEquals(DenFace.X.HAPPY, f.shown); assertEquals(0f, opens.min(), 0f)
  }

  @Test fun turnedTheFarEyeNarrowsAndHisBackHasNoFace() {
    val f = DenFace(8); f.show(DenFace.X.CONTENT)
    f.compose(0f); val front = f.canvas.count { it == DenPal.CREAM }
    f.compose(.7f); val three = f.canvas.count { it == DenPal.CREAM }
    assertTrue("three-quarter shows less eye ($three < $front)", three in front / 3 until front)
    assertFalse("his back: no face", f.compose(3.1f)); assertTrue(f.canvas.all { it == -1 })
  }
}
