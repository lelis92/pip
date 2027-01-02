package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

/**
 * Touching Pip in the den (0.31). In 0.30 the den drew only his eyes and mouth from a reaction, so a touch landed but
 * looked like nothing. These fail if a touch stops reaching him, or reaches him and stops showing in his body and hands.
 */
class DenTouchTest {
  private fun run(r: DenRoom, s: Float) { repeat((s * 60).toInt()) { r.step(1 / 60f, 0f, 1f); r.draw() } }
  private fun settled(free: Boolean = false) = DenRoom().also { it.free = free; run(it, 3f) }
  private fun hands(r: DenRoom) = r.pip.hand.copyOf()

  @Test fun aTapOnHimIsATapOnHimAndLandsOnHisFace() {
    val r = settled(); val p = r.pip
    val eyeY = p.rootY - 20f
    assertEquals("a tap on his face is on him", DenRoom.Tap.PIP, r.tap(p.rootX, eyeY))
    assertEquals("a tap on his belly is on him", DenRoom.Tap.PIP, r.tap(p.rootX, p.rootY - 6f))
    // Heart.kt's zones: his eye, the top of his head, his side
    val (ex, ey) = p.onFace(p.rootX + 6f, eyeY); assertTrue("the eye zone ($ex, $ey)", ey in -.55f..0.12f && abs(abs(ex) - .37f) < .17f)
    val (_, hy) = p.onFace(p.rootX, p.rootY - 30f); assertTrue("the top of his head ($hy)", hy < -.55f)
    val (sx, _) = p.onFace(p.rootX + 12f, p.rootY - 14f); assertTrue("his side ($sx)", abs(sx) > .62f)
  }

  @Test fun everyMoodATouchLeadsToReachesTheDen() {
    for (k in DenTouch.TAPS) assertEquals(k, DenTouch.kind("POKED", k))
    assertEquals("purr", DenTouch.kind("PURR", "boop")); assertEquals("dizzy", DenTouch.kind("DIZZY", "boop")); assertEquals("glad", DenTouch.kind("GLAD", "x"))
    assertNull(DenTouch.kind("IDLE", "boop")); assertNull(DenTouch.kind("SPEAK", "boop"))
  }

  @Test fun everyReactionMovesHisBodyOrHandsAndShows() {
    val kinds = DenTouch.TAPS + listOf("purr", "dizzy", "glad", "wave")
    for (k in kinds) {
      val still = settled(); val touched = settled()
      val h0 = hands(touched); val y0 = touched.pip.rootY
      var moved = 0f; var differs = 0
      for (f in 0 until 48) { val a = f / 60f
        touched.touch(k, a, .3f, if (k == "nuzzle") -.8f else 0f, 1)
        still.step(1 / 60f, 0f, 1f); touched.step(1 / 60f, 0f, 1f); still.draw(); touched.draw()
        val h = hands(touched); moved = max(moved, (0..3).maxOf { abs(h[it] - h0[it]) }); moved = max(moved, abs(touched.pip.rootY - y0))
        differs = max(differs, still.out.indices.count { still.out[it] != touched.out[it] }) }
      assertTrue("$k: his hands or body move (%.1f lights)".format(moved), moved >= 2f)
      assertTrue("$k: it shows in the picture ($differs lights)", differs >= 8)
    }
  }

  @Test fun aPatOnTheTopOfHisHeadHasHisHandRubIt() {
    val r = settled(); val p = r.pip
    repeat(30) { r.touch("nuzzle", it / 60f, 0f, -.8f, 1); r.step(1 / 60f, 0f, 1f) }
    val top = max(p.hand[1], p.hand[3]); assertTrue("a hand up on his head (%.1f)".format(top), top > DenPip.BODY_H - 4f)
  }

  @Test fun sittingHisHandsRestOnTheFloorInFrontAsInThePicture() {
    val r = DenRoom(); r.free = false; r.pip.sit(); run(r, 3f); val p = r.pip
    assertEquals(DenPip.Act.SIT, p.act)
    for (s in 0..1) { assertTrue("hand $s on the floor (%.1f)".format(p.hand[s * 2 + 1]), p.hand[s * 2 + 1] < 4f); assertTrue("hand $s in front, between his feet", abs(p.hand[s * 2]) < 7f) }
    // at rest nothing of him changes from frame to frame but his breath and blinks
    // (0.32: his blinks are in the half-light face layer now; the breath is a whole-light rise and fall, about twice in
    // three seconds; the stars twinkle outside him.) Over 2 s, his lights change on at most 4 frames: no flicker.
    fun him(q: Int) = abs(q % r.W - p.rootX) < 22f && q / r.W in (p.rootY - 46f).toInt()..(p.rootY + 2f).toInt()
    r.draw(); var a = r.out.copyOf(); var changed = 0; var lastAt = -99
    repeat(120) { k -> r.step(1 / 60f, 0f, 1f); r.draw()
      if (a.indices.any { him(it) && a[it] != r.out[it] }) { changed++; assertTrue("a change $k frames after the last one: a flicker", k - lastAt >= 20); lastAt = k }
      a = r.out.copyOf() }
    assertTrue("still (his lights changed on $changed frames of 120)", changed <= 4)
  }

  @Test fun theTurnIsEasedAndNothingSnaps() {
    val r = settled(true); val p = r.pip; p.face(1)
    val views = ArrayList<Float>(); repeat(30) { r.step(1 / 60f, 0f, 1f); views += p.view }
    val steps = views.zipWithNext { a, b -> b - a }
    assertEquals("a quarter turn in about 14 frames", PI / 2, views[15].toDouble(), .05)
    assertTrue("it eases in", steps[0] < steps[6]); assertTrue("and out", steps[13] < steps[6])
    assertTrue("no frame jumps", steps.all { abs(it) < .2f })
  }

  @Test fun aJumpCrouchesFirst() {
    val r = settled(true); val p = r.pip; val y0 = p.body.y; p.jump()
    repeat(6) { r.step(1 / 60f, 0f, 1f) }; assertEquals(DenPip.Act.CROUCH, p.act); assertTrue("still on the floor", abs(p.body.y - y0) < 1f)
    var top = 0f; repeat(30) { r.step(1 / 60f, 0f, 1f); top = max(top, y0 - p.body.y) }
    assertTrue("then up off the floor (%.1f lights; 0.30 pushed him into it)".format(top), top > 8f)
  }
}
