package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class OwnSelfTest {
  @Test fun theFeelingGoesToTheFaceAndNeverToTheWords() {
    assertEquals("excited" to "Ooh, you made me?", OwnSelf.split("[[excited]] Ooh, you made me?")); assertEquals("tender" to "Oh.", OwnSelf.split(" [[Tender, hard day]]Oh."))
    assertEquals(null to "Hm.", OwnSelf.split("[[thinking]] Hm.")); assertEquals(null to "Hi there", OwnSelf.split("Hi [[happy]] there"))
    assertEquals(null to "A list [1] and [[x", OwnSelf.split("A list [1] and [[x")); assertEquals("happy" to "", OwnSelf.split("[[happy]]"))
  }
  /** In the order Mind.kt uses them: the feeling comes off each reply first, then the hidden note of what he saw. */
  @Test fun theFeelingNeverReachesTheNoteOrTheHistory() { val eyes = EyesRules(File("src/main/assets/eyes.json").readText())
    fun msg(role: String, vararg t: String) = org.json.JSONObject().put("role", role).put("content", org.json.JSONArray(t.map { org.json.JSONObject().put("type", "text").put("text", it) }))
    for (raw in listOf("[[curious]] A red mug with a chip.\n<seen>red mug, chipped rim, [[sad]] Monday 9:00</seen>", "[[curious]]A red mug with a chip.<seen>red mug, chipped rim, Monday 9:00")) {
      val (felt, said) = OwnSelf.split(raw); assertEquals("curious", felt)
      val (shown, seen) = eyes.split(said); assertEquals("A red mug with a chip.", shown); assertFalse(seen!!, "[[" in seen); assertTrue("Monday 9:00" in seen)
      val history = org.json.JSONArray().put(msg("user", "what is it", eyes.withPicture("a photo") + " <phone>Monday</phone>")).put(msg("assistant", said))
      val kept = eyes.settle(history, seen).toString(); assertFalse(kept, "[[" in kept || "curious" in kept || "<seen>" in kept); assertTrue(kept, "chipped rim" in kept) }
  }
  @Test fun sameCharacterAsWithAnAgent() { val soul = File("../../addon/soul.py").readText()
    for ((k, v) in OwnSelf.TEMPERS) { assertTrue(k, "\"$k\": \"$v\"" in soul) }; for ((k, v) in OwnSelf.MOODS) assertTrue(k, "\"$k\": \"$v\"" in soul); for (f in OwnSelf.FEELINGS) assertTrue(f, "\"$f\"" in soul)
    assertEquals(Speech.tempers.map { it.first }.toSet() - "pip", OwnSelf.TEMPERS.keys)
    assertFalse("temperament" in OwnSelf.character("pip")); assertTrue("Deadpan" in OwnSelf.character("dry")); assertEquals("", OwnSelf.mood(""))
    assertFalse("Grumpy is no longer a temperament", "grumpy" in OwnSelf.TEMPERS); assertEquals("dry", Feelings(File("src/main/assets/feelings.json").readText()).temper("grumpy"))
  }
  @Test fun whatAMessageDidBetweenThemIsAskedForAndCarried() { val j = org.json.JSONObject(File("src/main/assets/feelings.json").readText()); val soul = File("../../addon/soul.py").readText()
    OwnSelf.rules = Feelings(j.toString())
    assertEquals(j.getString("between"), OwnSelf.BETWEEN)
    for (k in listOf("pip", "dry")) { val c = OwnSelf.character(k); assertTrue(OwnSelf.BETWEEN in c && "hard day" in c) }
    assertTrue("who he is at heart", "your moods come and go by themselves" in OwnSelf.character("sunny"))
    for (m in Inner.SORE) { assertTrue(OwnSelf.sore(m, "pip") in OwnSelf.mood(m)); assertTrue(OwnSelf.MOODS[m]!! in OwnSelf.mood(m)); assertFalse("{huff}" in OwnSelf.mood(m, "cheeky")) }
    // each temperament sulks its own way
    assertTrue("theatrical sniffs" in OwnSelf.mood("cross", "cheeky")); assertTrue("deadpan" in OwnSelf.mood("cross", "dry")); assertTrue("very few words" in OwnSelf.mood("cross", "calm")); assertTrue("cloud over the sun" in OwnSelf.mood("cross", "sunny"))
    assertTrue("an old Grumpy sulks as Dry", "deadpan" in OwnSelf.mood("cross", "grumpy"))
    assertFalse("shorter and a little huffy" in OwnSelf.mood("cheeky")); assertTrue("forget it entirely" in OwnSelf.mood("cross") && "forget it entirely" in OwnSelf.mood("hurt"))
    // self-respect: no apologising for himself, no begging, no offering service, no insults back
    for (w in listOf("keep your self-respect", "Don't apologise for yourself", "don't offer help", "Never insult them back", "own the mistake plainly")) assertTrue(w, w in OwnSelf.BETWEEN)
    assertTrue(soul.contains("add one of these after the feeling, with a comma: \"\n       + \", \".join(DAYS) + \". For example [[tender, hard day]]"))
    assertEquals("tender" to "Oh.", OwnSelf.split("[[tender, hard day, unkind]] Oh.")); assertEquals("annoyed" to "Hey. That stung.", OwnSelf.split("[[annoyed, unkind]]Hey. That stung."))
  }

}
