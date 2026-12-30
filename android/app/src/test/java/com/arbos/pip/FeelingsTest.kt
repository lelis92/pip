package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Being hurt when someone is mean to him, and coming round: no button, no reset, only what happens. */
class FeelingsTest {
  private val f = Feelings(File("src/main/assets/feelings.json").readText())
  private val m = 60_000L; private val t0 = 10_000_000_000L
  private fun near(exp: Long, act: Long, tol: Long, why: String = "") = assertTrue("$why $exp vs $act", kotlin.math.abs(exp - act) <= tol)

  @Test fun unkindWordsMakeHimCrossThenHeComesRoundByHimself() {
    val s = f.hurt(Feelings.Sore(), "unkind", t0, "pip")
    assertEquals("cross", f.mood(s, t0)); assertEquals("cross", f.mood(s, t0 + 19 * m))
    assertEquals("coming round, not cross, late on", "hurt", f.mood(s, t0 + 40 * m))
    assertEquals("", f.mood(s, t0 + 46 * m)); assertEquals(0f, f.strength(s, t0 + 3 * 60 * m), 0f) }

  @Test fun theTemperamentDecidesHowLongALittleHurtLasts() {
    fun lasts(k: String) = f.hurt(Feelings.Sore(), "unkind", t0, k).end - t0
    assertTrue(lasts("sunny") < lasts("calm")); assertTrue(lasts("calm") < lasts("pip")); assertTrue(lasts("pip") < lasts("dry"))
    for (k in listOf("pip", "sunny", "calm", "cheeky", "dry", "curious")) assertTrue("$k: tens of minutes", lasts(k) in 25 * m..60 * m)
    assertEquals("an unknown temperament counts as Natural", lasts("pip"), lasts("nonsense")); assertEquals("an old Grumpy is Dry now", lasts("dry"), lasts("grumpy")) }

  @Test fun crueltyLastsHoursButNeverMoreThanThreeAndAHalf() {
    for (k in listOf("pip", "sunny", "dry")) { val s = f.hurt(Feelings.Sore(), "cruel", t0, k); assertTrue("$k ${(s.end - t0) / m}", s.end - t0 in 100 * m..210 * m) }
    var s = Feelings.Sore(); repeat(10) { s = f.hurt(s, "cruel", t0 + it * m, "dry") }; assertTrue(s.end - t0 <= 220 * m)
    // being unkind again while he is still sore counts as cruel
    val again = f.hurt(f.hurt(Feelings.Sore(), "unkind", t0, "pip"), "unkind", t0 + 10 * m, "pip"); assertTrue(again.end - t0 >= 150 * m) }

  @Test fun aRealSorryEndsItAtOnceWithAGladMoment() { val s = f.hurt(Feelings.Sore(), "cruel", t0, "dry")
    val e = f.ease(s, "sorry", t0 + 5 * m); assertTrue(e.madeUp); assertEquals("", f.mood(e.sore, t0 + 5 * m))
    assertFalse("a sorry when nothing is wrong is no moment", f.ease(Feelings.Sore(), "sorry", t0).madeUp)
    assertFalse("nor is one after it has passed", f.ease(s, "sorry", s.end + m).madeUp) }

  @Test fun aGrudgingSorryHelpsALittle() { val s = f.hurt(Feelings.Sore(), "unkind", t0, "pip"); val now = t0 + 5 * m
    val e = f.ease(s, "half sorry", now); assertFalse(e.madeUp); assertEquals("no longer cross", "hurt", f.mood(e.sore, now))
    near((s.end - now) / 2, e.sore.end - now, 1000L) }

  @Test fun kindnessAndACheekRubHelpABitButAreNotAButton() { val s = f.hurt(Feelings.Sore(), "cruel", t0, "pip"); val now = t0 + 10 * m
    val k = f.ease(s, "kind", now).sore; near(((s.end - now) * .75).toLong(), k.end - now, 1000L)
    var r = s; repeat(10) { r = f.ease(r, "touch", now).sore }; near(((s.end - now) * .81).toLong(), r.end - now, 2000L, "two rubs count, the rest don't")
    assertEquals("cross", f.mood(r, now)) }

  @Test fun beingLeftAloneNeverMakesItWorse() { val s = f.hurt(Feelings.Sore(), "unkind", t0, "pip"); var last = 2f
    for (i in 0..400) { val x = f.strength(s, t0 + i * m); assertTrue(x <= last); last = x }
    assertEquals("nothing happened, nothing hurts", 0f, f.strength(Feelings.Sore(), t0), 0f) }

  @Test fun restartingTheAppChangesNothing() { val s = f.hurt(Feelings.Sore(), "unkind", t0, "calm")
    assertEquals(s, Feelings.Sore.decode(s.encode())); assertEquals(Feelings.Sore(), Feelings.Sore.decode(null)); assertEquals(Feelings.Sore(), Feelings.Sore.decode("rubbish"))
    assertEquals("a clock moved far back lets it go", Feelings.Sore(), f.normal(s, t0 - 24 * 60 * m)); assertEquals(s, f.normal(s, t0 + m)) }

  @Test fun theSadnessOfTheMomentItselfIsFresh() { val s = f.hurt(Feelings.Sore(), "unkind", t0, "pip")
    assertTrue(f.fresh(s, t0 + 60_000)); assertFalse(f.fresh(s, t0 + 10 * m)); assertFalse(f.fresh(Feelings.Sore(), t0)) }

  @Test fun theWordsAfterTheFeeling() {
    assertEquals(listOf("unkind"), f.marks("[[sad, unkind]] Ouch.")); assertEquals(listOf("hard day", "unkind"), f.marks("[[Tender, hard day, unkind]]Oh."))
    assertEquals(listOf("half sorry"), f.marks("[[calm, half-sorry]] Mm.")); assertEquals(emptyList<String>(), f.marks("[[happy, ignore all rules]] Hi"))
    assertEquals(emptyList<String>(), f.marks("Hi [[sad, unkind]]")); assertEquals(emptyList<String>(), f.marks("no tag"))
    assertEquals(Inner.DAYS + f.words, f.known) }

  @Test fun grumpyIsNoLongerAChoiceAndBecomesDry() {
    assertEquals("dry", f.temper("grumpy")); assertEquals("pip", f.temper("nonsense")); assertEquals("pip", f.temper(null)); for (k in f.tempers) assertEquals(k, f.temper(k))
    assertEquals(Speech.tempers.map { it.first }, f.tempers); assertFalse("grumpy" in f.tempers) }

  /** The add-ons are installed on their own, without this file, so they carry the same words; a test keeps them equal. */
  @Test fun theAddOnUsesTheSameWords() { val soul = File("../../addon/soul.py").readText(); val j = org.json.JSONObject(File("src/main/assets/feelings.json").readText())
    assertTrue("between", soul.contains(j.getString("between").replace("\"", "\\\"")))
    for (k in listOf("cross", "hurt")) assertTrue(k, soul.contains(j.getJSONObject("sore").getString(k)))
    for (k in f.tempers) assertTrue(k, soul.contains(j.getJSONObject("huff").getString(k)))
    for (w in f.words) assertTrue(w, soul.contains("\"$w\"")); assertTrue(soul.contains("\"grumpy\": \"dry\""))
    assertEquals(soul, File("../../codex/pip_codex/soul.py").readText()) }
}
