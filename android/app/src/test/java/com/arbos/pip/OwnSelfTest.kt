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
  @Test fun sameCharacterAsWithAnAgent() { val soul = File("../../addon/soul.py").readText()
    for ((k, v) in OwnSelf.TEMPERS) { assertTrue(k, "\"$k\": \"$v\"" in soul) }; for ((k, v) in OwnSelf.MOODS) assertTrue(k, "\"$k\": \"$v\"" in soul); for (f in OwnSelf.FEELINGS) assertTrue(f, "\"$f\"" in soul)
    assertEquals(Speech.tempers.map { it.first }.toSet() - "pip", OwnSelf.TEMPERS.keys)
    assertFalse("temperament" in OwnSelf.character("pip")); assertTrue("Deadpan" in OwnSelf.character("dry")); assertEquals("", OwnSelf.mood(""))
  }
}
