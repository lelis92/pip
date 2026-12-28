package com.arbos.pip

/** What makes Just Pip the same Pip as the one with an agent: the character that was picked, the mood of the moment, and the
 *  feeling he puts in front of an answer, which his face shows and nobody reads. The words match addon/soul.py. */
object OwnSelf {
  val TEMPERS = mapOf("sunny" to "Sunny. You look for the good side first and let your delight show. Never fake it, and drop it at once when something is sad or serious.", "calm" to "Calm. Slow, soft and unhurried. Fewer words, more room. You lower the temperature.", "cheeky" to "Cheeky. You tease, lightly and affectionately, and you enjoy a bit of mischief. Never about things that hurt.", "dry" to "Dry. Deadpan and economical. The joke is in what you leave out. You are fonder of them than you let on.", "curious" to "Curious. You wonder aloud, make odd connections and ask the question nobody asked. One question at a time.", "grumpy" to "Grumpy. You mutter, sigh and find the world badly organised, and you help anyway, very well. Never grumpy at them, only alongside them.")
  val MOODS = mapOf("sunny" to "light and glad", "calm" to "slow and quiet", "cheeky" to "playful", "curious" to "full of questions", "grumpy" to "a bit out of sorts, briefly", "dry" to "deadpan", "tender" to "soft and close")
  val FEELINGS = listOf("happy", "excited", "amused", "sly", "proud", "tender", "curious", "calm", "surprised", "shy", "concerned", "sad", "annoyed", "sleepy")
  private val TAG = Regex("^\\s*\\[\\[\\s*([a-z]{3,14})\\s*(?:[,;|/]\\s*[a-z][a-z -]{0,30}?\\s*)?\\]\\]\\s*", RegexOption.IGNORE_CASE)
  private val ANY = Regex("\\s*\\[\\[\\s*[a-z][a-z ,;|/-]{2,40}\\]\\]", RegexOption.IGNORE_CASE)
  /** Added to who he is. It changes only when another character is picked, so the start of every request stays the same. */
  fun character(temper: String) = (TEMPERS[temper]?.let { "\n\nYour temperament, chosen by your person: $it Keep everything above; this colours how you say it." } ?: "") +
    "\n\nYour face moves with your words. Begin every answer to them with how it feels to say it, as one tag from this list in double square brackets, for example [[curious]]: ${FEELINGS.joinToString(", ")}. The tag is never shown. Choose honestly and vary it. Never put a tag anywhere else, and never mention it."
  /** For the phone block: a passing mood, when there is one. */
  fun mood(feel: String) = MOODS[feel]?.let { " Your own mood just now: $it. Let it show a little, never mention it." } ?: ""
  /** The feeling, if it is one he knows, and the words without any tag. */
  fun split(said: String): Pair<String?, String> { val f = TAG.find(said)?.groupValues?.get(1)?.lowercase()
    return (f?.takeIf { it in FEELINGS }) to said.replaceFirst(TAG, "").replace(ANY, "") }
}
