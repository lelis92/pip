package com.arbos.pip

/** How Pip says things: syllables, the shape his mouth makes for each, and the face that goes with a feeling. */
object Speech {
  private const val V = "aeiouyæøåäöüáàâãéèêíìîóòôõúùû"
  private var last = ""; private var ends = emptyList<Int>()
  /** Where each syllable ends. A rough ear is enough: every group of vowels is a beat, and a silent final e is not. */
  fun beats(t: String): List<Int> { if (t == last) return ends; val out = ArrayList<Int>(t.length / 3)
    for (w in Regex("""\S+""").findAll(t)) { val s = w.value; val from = w.range.first; val end = w.range.last + 1; if (s.none { it.isLetterOrDigit() }) { if (out.isNotEmpty() && s.length < 3) out[out.lastIndex] = end else out.add(end); continue }
      if (s.length > 24 || s.any { it == '/' || it == '_' }) { var i = from + 7; while (i < end - 3) { out.add(i); i += 7 }; out.add(end); continue }
      val g = ArrayList<IntRange>(); var i = 0; while (i < s.length) { if (s[i].lowercaseChar() in V) { val a = i; while (i + 1 < s.length && s[i + 1].lowercaseChar() in V) i++; g.add(a..i) }; i++ }
      val letters = s.trimEnd { !it.isLetter() }; if (g.size > 1 && g.last().first == letters.length - 1 && letters.last().lowercaseChar() == 'e') g.removeAt(g.lastIndex)
      for (k in 0 until g.size - 1) { val gap = g[k + 1].first - g[k].last - 1; out.add(from + g[k].last + 1 + if (gap >= 2) 1 else 0) }; out.add(end) }
    last = t; ends = out; return out }
  fun vowel(s: String): Char = when (s.lowercase().firstOrNull { it in V }) { 'a', 'æ', 'ä', 'á', 'à', 'â', 'ã' -> 'a'; 'e', 'é', 'è', 'ê', 'ø', 'ö' -> 'e'; 'i', 'y', 'í', 'ì', 'î', 'ü' -> 'i'; 'o', 'å', 'ó', 'ò', 'ô', 'õ' -> 'o'; 'u', 'ú', 'ù', 'û' -> 'u'; else -> 'i' }
  /** Milliseconds until the next syllable: a talking pace for a few sentences, brisker when there is much to say. */
  fun pause(t: String, end: Int, total: Int): Long { val pace = when { total < 90 -> 104f; total < 220 -> 104f - (total - 90) * .42f; else -> 48f }; val inside = end < t.length && !t[end].isWhitespace(); val k = pace / 104f
    return when { inside -> pace; t[end - 1] in ".?!:" -> pace + 300 * k; t[end - 1] in ",;" -> pace + 150 * k; end < t.length && t[end] == '\n' -> pace + 260 * k; else -> pace + 14 }.toLong() }
  /** The mark that closes the sentence around this point, so a question already looks like one while it is being asked. */
  fun mood(t: String, at: Int): Char { for (i in at.coerceAtLeast(0) until t.length) if (t[i] in ".?!\n") return t[i]; return '.' }

  fun face(f: String): Pose = when (f) {
    "happy" -> Pose(mw = 4.8f, curve = 2.1f, hL = 3.5f, hR = 3.5f); "excited" -> Pose(hL = 4.2f, hR = 4.2f, w = 2.7f, mw = 4.8f, curve = 2.4f, brow = 1f, bL = 1f, bR = 1f, y = -.5f); "amused" -> Pose(joy = 1f, mw = 4.6f, curve = 2f)
    "sly" -> Pose(lid = .34f, lx = 2.6f, mw = 3.6f, mx = 1.4f, curve = 1.2f, brow = 1f, bL = -.2f, bR = 1f, tilt = .05f); "proud" -> Pose(lid = .2f, ly = -1.6f, mw = 4.4f, curve = 1.9f, y = -.6f); "tender" -> Pose(lid = .24f, slope = -.12f, mw = 3.6f, curve = 1.6f, tilt = .08f, y = .3f)
    "curious" -> Pose(hL = 3.1f, hR = 4.2f, lx = 1.2f, mw = 2.4f, curve = .5f, brow = 1f, bL = .1f, bR = 1.2f, tilt = -.09f); "calm" -> Pose(lid = .16f, mw = 3.6f, curve = 1f); "surprised" -> Pose(hL = 4.5f, hR = 4.5f, w = 2.8f, mw = 1.9f, curve = 0f, open = .7f, brow = 1f, bL = 1.4f, bR = 1.4f)
    "shy" -> Pose(ly = 2.4f, lx = -2.4f, lid = .15f, mw = 2.2f, curve = 1.1f, mx = -.8f, tilt = .09f, y = .5f); "concerned" -> Pose(slope = -.34f, lid = .22f, mw = 2.6f, curve = -.6f, brow = 1f, bL = .7f, bR = .7f); "sad" -> Pose(slope = -.42f, lid = .32f, ly = 1.7f, mw = 2.8f, curve = -1.4f, y = .7f)
    "annoyed" -> Pose(slope = .36f, lid = .32f, mw = 3.2f, curve = -1f, brow = 1f, bL = -.8f, bR = -.8f); "sleepy" -> Pose(lid = .52f, mw = 2.2f, curve = .2f, y = .8f, tilt = .05f); else -> Pose() }
  /** The temperaments a person may choose: characters, never moods. Grumpy was one until 0.26 and is now Dry (Feelings.temper). */
  val tempers = listOf("pip" to "Natural", "sunny" to "Sunny", "calm" to "Calm", "cheeky" to "Cheeky", "dry" to "Dry", "curious" to "Curious")
  /** What a temperament or a passing mood does to any resting face. Cross: brows down, a small pout. Hurt: a lowered look, coming round. */
  fun lean(p: Pose, k: String): Pose = when (k) { "sunny" -> p.copy(curve = p.curve + .9f, mw = p.mw + .5f, hL = p.hL + .2f, hR = p.hR + .2f); "calm" -> p.copy(lid = maxOf(p.lid, .24f), curve = p.curve * .8f, lx = p.lx * .5f, x = p.x * .5f); "cheeky" -> p.copy(lid = maxOf(p.lid, .12f), mx = p.mx + 1.3f, curve = p.curve + .4f, brow = 1f, bL = -.1f, bR = 1f, tilt = p.tilt + .04f)
    "dry" -> p.copy(lid = maxOf(p.lid, .4f), curve = -.05f, mw = p.mw * .85f, joy = 0f, lx = p.lx * .7f); "curious" -> p.copy(hR = p.hR + .7f, hL = p.hL + .1f, brow = 1f, bL = .2f, bR = 1f, tilt = p.tilt - .05f, lx = p.lx * 1.25f); "grumpy" -> p.copy(slope = .34f, lid = maxOf(p.lid, .28f), curve = -.9f, mw = p.mw * .85f, joy = 0f, brow = 1f, bL = -.7f, bR = -.7f)
    "cross" -> p.copy(slope = .3f, lid = maxOf(p.lid, .24f), curve = -.6f, mw = maxOf(p.mw * .8f, 2.8f), mx = p.mx - .8f, joy = 0f, brow = 1f, bL = -.8f, bR = -.5f, lx = p.lx * .5f, tilt = p.tilt - .03f)
    "hurt" -> p.copy(slope = -.2f, lid = maxOf(p.lid, .26f), ly = p.ly + 1.5f, lx = p.lx * .4f - .8f, curve = -.25f, mw = p.mw * .75f, joy = 0f, brow = 0f, y = p.y + .3f, tilt = p.tilt + .03f); else -> p }
  fun pitch(k: String) = when (k) { "sunny" -> 1.08f; "calm" -> .9f; "cheeky" -> 1.05f; "dry" -> .84f; "curious" -> 1.12f; "grumpy" -> .74f; "cross" -> .8f; "hurt" -> .86f; else -> 1f }
  fun hello(k: String) = when (k) { "sunny" -> "Oh, this is nice"; "calm" -> "Easy now"; "cheeky" -> "You asked for it"; "dry" -> "Thrilling"; "curious" -> "What's that over there?"; "grumpy" -> "Fine"; else -> "Just me" }
}
