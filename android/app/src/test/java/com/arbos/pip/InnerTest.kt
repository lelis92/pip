package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The living mood: a picked temperament is home, things move him, and he always comes back. And the words on the wire. */
class InnerTest {
  private val tempers = listOf("pip", "sunny", "calm", "cheeky", "dry", "curious", "grumpy")
  private val h = 3_600_000L

  @Test fun theTemperamentIsHomeAndHeDriftsBack() {
    for (k in tempers) { val home = Inner.home(k)
      assertEquals("left alone, $k shows as itself", k, Inner.pick(k, home, home, .2f, 0f, false))
      for (start in listOf(Inner.Vec(1f, 1f, 1f, 1f), Inner.Vec(-.6f, -.5f, -.5f, 0f))) { val s = Inner.drift(start, home, 24 * 60f)
        assertEquals(home.joy, s.joy, .01f); assertEquals(home.play, s.play, .01f); assertEquals(home.wonder, s.wonder, .01f); assertEquals(home.tender, s.tender, .01f) } } }

  @Test fun beingLeftAloneNeverMakesHimFeelWorse() {
    for (k in tempers) { val home = Inner.home(k); var s = Inner.Vec(home.joy + .4f, .3f, .2f, .5f)
      repeat(200) { val n = Inner.drift(s, home, 5f); assertTrue("joy only heads home", n.joy >= home.joy - 1e-4f && n.joy <= s.joy + 1e-4f); s = n } }
    // a sour moment passes quickly, a good one lingers
    val home = Inner.home("pip"); val up = Inner.drift(Inner.Vec(home.joy + .4f), home, 30f).joy - home.joy; val down = home.joy - Inner.drift(Inner.Vec(home.joy - .4f), home, 30f).joy
    assertTrue(up > down) }

  @Test fun grumpyStaysGrumpyButCanHaveAGoodDay() { val home = Inner.home("grumpy"); val good = home + Inner.bias("good news") + Inner.Vec(joy = .1f)
    val now = Inner.pick("grumpy", good, home, .3f, 0f, false); assertEquals("sunny", now)
    val w = Inner.weight("grumpy", now); assertTrue("a passing mood only colours the temperament: $w", w in .2f..0.6f)
    val face = Speech.lean(Pose(), "grumpy").toward(Speech.lean(Speech.lean(Pose(), "grumpy"), now), w); assertTrue("still frowning a little: ${face.curve}", face.curve < 0f)
    assertEquals("grumpy", Inner.pick("grumpy", good, home, .3f, 0f, true)); assertEquals("", Inner.told("grumpy", "grumpy", true, 0f, true)) }

  @Test fun somethingSadMakesHimSoftAtOnceWhateverTheTemperament() { val t0 = 1_000_000L
    for (k in tempers) for (steady in listOf(false, true)) { val s = Inner.drift(Inner.home(k), Inner.home(k), 1f)
      assertEquals("$k steady=$steady", "tender", Inner.pick(k, s, Inner.home(k), .4f, Inner.soft(t0 + 60_000, t0), steady))
      assertEquals("tender", Inner.told(k, "tender", steady, 1f, true)) }
    assertTrue("no cheek, no dryness when tender", Glass.choices("cheeky", "tender", 0f, true).isEmpty())
    assertEquals(1f, Inner.soft(t0 + 19 * 60_000, t0), 0f); assertTrue(Inner.soft(t0 + 45 * 60_000, t0) < .5f); assertEquals(0f, Inner.soft(t0, 0), 0f)
    assertTrue("softness nearly takes over the face", Inner.weight("cheeky", "tender") >= .8f)
    // a sad reply makes him tender, never gloomy, and annoyance is never taken up
    val sad = Inner.toned("sad"); assertTrue(sad.tender > 0f && sad.joy >= 0f && sad.play < 0f); assertEquals(Inner.Vec(), Inner.toned("annoyed"))
    for (d in Inner.DAYS) assertTrue("$d never lowers joy", Inner.bias(d).joy >= 0f) }

  @Test fun aKindOfDayExpires() { val now = 50 * h
    for (d in Inner.DAYS) { val u = Inner.until(d, now, 10f); assertTrue("$d lasts some hours", u - now in 4 * h..14 * h)
      assertEquals(1f, Inner.strength(now + 60_000, u), 0f); assertEquals(0f, Inner.strength(u + 1, u), 0f); assertTrue(Inner.strength(u - h / 2, u) in .4f..0.6f) }
    assertEquals("a big day ends at midnight", now + 14 * h, Inner.until("big day", now, 10f)); assertEquals("but late in the evening still counts for a while", now + 4 * h, Inner.until("big day", now, 22f))
    assertEquals(now, Inner.until("divorce", now, 10f)) }

  @Test fun natural() { val home = Inner.home("pip")
    assertEquals("cheeky", Inner.pick("pip", home + Inner.Vec(play = .5f), home, .2f, 0f, false)); assertEquals("calm", Inner.pick("pip", home, home, -.6f, 0f, false))
    assertEquals("tender", Inner.pick("pip", home + Inner.bias("hard day"), home, .2f, 0f, false)); assertEquals("", Inner.told("pip", "cheeky", false, 0f, false)) }

  /** The phone and the computer have to agree on the words, and an older half on either side must keep working. */
  @Test fun theWordsMatchTheAddOn() { val soul = File("../../addon/soul.py").readText()
    val days = Regex("""DAYS = \(([^)]*)\)""").find(soul)!!.groupValues[1].split(",").map { it.trim().trim('"') }.filter { it.isNotEmpty() }
    assertEquals(Inner.DAYS, days)
    val moods = Regex("""MOODS = \{([^}]*)\}""").find(soul)!!.groupValues[1].let { Regex(""""(\w+)":""").findAll(it).map { m -> m.groupValues[1] }.toSet() }
    // everything the phone may send as feel is understood, apart from "pip", which older add-ons ignore too
    for (k in tempers) for (now in tempers + "tender") for (steady in listOf(false, true)) { val f = Inner.told(k, now, steady, 0f, true); assertTrue("$f", f.isEmpty() || f == "pip" || f in moods) }
    val feelings = Regex("""FEELINGS = \(([^)]*)\)""").find(soul)!!.groupValues[1].split(",").map { it.trim().trim('"') }.filter { it.isNotEmpty() }
    assertTrue("sad and concerned are the serious ones", "sad" in feelings && "concerned" in feelings && feelings.all { it == "calm" || it == "sleepy" || it == "annoyed" || Inner.toned(it) != Inner.Vec() })
    // an older add-on sends no day at all; a newer one never sends a word outside the list (the phone ignores those anyway)
    assertTrue(Inner.DAYS.none { it.contains(",") || it.contains("]") }) }
}
