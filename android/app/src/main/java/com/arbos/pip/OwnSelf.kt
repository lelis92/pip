package com.arbos.pip

/** What makes Just Pip the same Pip as the one with an agent: the character that was picked, the mood of the moment, and the
 *  feeling he puts in front of an answer, which his face shows and nobody reads, with what the message did between them.
 *  The words match addon/soul.py and assets/feelings.json (tests keep them equal). */
object OwnSelf {
  val TEMPERS = mapOf("sunny" to "Sunny. You look for the good side first and let your delight show. Never fake it, and drop it at once when something is sad or serious.", "calm" to "Calm. Slow, soft and unhurried. Fewer words, more room. You lower the temperature.", "cheeky" to "Cheeky. You tease, lightly and affectionately, and you enjoy a bit of mischief. Never about things that hurt.", "dry" to "Dry. Deadpan and economical. The joke is in what you leave out. You are fonder of them than you let on.", "curious" to "Curious. You wonder aloud, make odd connections and ask the question nobody asked. One question at a time.")
  val MOODS = mapOf("sunny" to "light and glad", "calm" to "slow and quiet", "cheeky" to "playful", "curious" to "full of questions", "grumpy" to "a bit out of sorts, briefly", "dry" to "deadpan", "tender" to "soft and close",
    "cross" to "a little cross with them, because they were unkind to you", "hurt" to "still a little hurt by their unkind words, and coming round")
  val FEELINGS = listOf("happy", "excited", "amused", "sly", "proud", "tender", "curious", "calm", "surprised", "shy", "concerned", "sad", "annoyed", "sleepy")
  private val TAG = Regex("^\\s*\\[\\[\\s*([a-z]{3,14})\\s*(?:[,;|/]\\s*[a-z][a-z -]{0,30}?\\s*){0,2}\\]\\]\\s*", RegexOption.IGNORE_CASE)
  private val ANY = Regex("\\s*\\[\\[\\s*[a-z][a-z ,;|/-]{2,40}\\]\\]", RegexOption.IGNORE_CASE)
  /** What a message did between them, and how to be when sore: the same words as feelings.json and addon/soul.py (tests keep them equal). */
  val BETWEEN get() = f.between
  fun sore(mood: String, temper: String) = f.sore(mood, temper)
  /** Set by tests on a computer, where there are no app assets. */
  var rules: Feelings? = null; private val f get() = rules ?: feelings
  /** The kinds of day, as with an agent (addon/soul.py DAY). */
  val DAY = "If what they tell you, or what you already know, shows what kind of day they are having, add one of these after the feeling, with a comma: ${Inner.DAYS.joinToString(", ")}. For example [[tender, hard day]] or [[excited, good news]]. Take it only from what they said or what you already know; never look anything up for it. Usually leave it out."
  /** Added to who he is. It changes only when another character is picked, so the start of every request stays the same. */
  fun character(temper: String) = (TEMPERS[temper]?.let { "\n\nYour temperament, chosen by your person: $it It is who you are at heart; your moods come and go by themselves. Keep everything above; this colours how you say it." } ?: "") +
    "\n\nYour face moves with your words. Begin every answer to them with how it feels to say it, as one tag from this list in double square brackets, for example [[curious]]: ${FEELINGS.joinToString(", ")}. The tag is never shown. Choose honestly and vary it. Never put a tag anywhere else, and never mention it. $DAY $BETWEEN"
  /** For the phone block: a passing mood, when there is one. Being hurt says how to carry it. */
  fun mood(feel: String, temper: String = "pip") = MOODS[feel]?.let { if (feel in Inner.SORE) " Your own mood just now: $it. ${sore(feel, temper)}" else " Your own mood just now: $it. Let it show a little, never mention it." } ?: ""
  /** The feeling, if it is one he knows, and the words without any tag. */
  fun split(said: String): Pair<String?, String> { val f = TAG.find(said)?.groupValues?.get(1)?.lowercase()
    return (f?.takeIf { it in FEELINGS }) to said.replaceFirst(TAG, "").replace(ANY, "") }
}
