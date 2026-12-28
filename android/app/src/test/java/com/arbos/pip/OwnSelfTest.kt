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
  }
}
