package com.arbos.pip

import androidx.compose.runtime.*
import org.json.*
import java.util.Calendar
import kotlin.math.*
import kotlin.random.Random

/** How Pip feels by himself. Three slow numbers that the hour, the day and what happens between you push around, and that always find their way home.
 *  Two rules: being left alone never makes him feel worse, and nothing here ever asks for attention. */
object Heart {
  private var joy = .25f; private var play = 0f; private var wonder = 0f; private var at = 0L
  /** The mood that shows. It holds for a while, so he drifts and never flickers. */
  var now by mutableStateOf("pip"); private set
  private var since = 0L; private const val HOLD = 12 * 60_000L

  /** The temperament in force: the one that was picked, or his own mood of the moment. */
  val lean get() = if (Brain.temper == "pip") now else Brain.temper
  /** Moods of his own are lighter than a temperament someone chose for him. */
  fun colour(p: Pose) = if (Brain.temper != "pip") Speech.lean(p, Brain.temper) else if (now == "pip") p else p.toward(Speech.lean(p, now), .6f)

  private fun day(k: Int) = Random(Calendar.getInstance().run { get(Calendar.YEAR) * 1000 + get(Calendar.DAY_OF_YEAR) } * 7 + k).nextFloat() * 2 - 1
  /** Slow to start, brightest late in the morning, a dip after lunch, a second wind, then winding down. */
  private val energy: Float get() { val h = Calendar.getInstance().run { get(Calendar.HOUR_OF_DAY) + get(Calendar.MINUTE) / 60f }
    val p = listOf(0f to -.8f, 6f to -.6f, 8f to -.1f, 11f to .6f, 14f to .1f, 17f to .45f, 20f to .15f, 22.5f to -.35f, 24f to -.8f); val i = p.indexOfLast { it.first <= h }.coerceIn(0, p.size - 2)
    return p[i].second + (p[i + 1].second - p[i].second) * (h - p[i].first) / (p[i + 1].first - p[i].first) + day(0) * .15f }
  /** How long he stays up with nothing to do. */
  val patience get() = (26_000 + 22_000 * (energy + play).coerceIn(-.6f, 1f)).toLong()

  fun load() { Store.prefs.getString("heart", null)?.split(" ")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 3 }?.let { (a, b, c) -> joy = a; play = b; wonder = c }; at = Store.prefs.getLong("heartAt", System.currentTimeMillis()); now = Store.prefs.getString("mood", "pip")!!; since = Store.prefs.getLong("moodAt", 0); drift() }
  private fun save() = Store.prefs.edit().putString("heart", "$joy $play $wonder").putLong("heartAt", at).putString("mood", now).putLong("moodAt", since).apply()

  /** Lets time pass, then something happen. */
  fun felt(j: Float = 0f, p: Float = 0f, w: Float = 0f) { drift(); joy = (joy + j).coerceIn(-.6f, 1f); play = (play + p).coerceIn(-.5f, 1f); wonder = (wonder + w).coerceIn(-.5f, 1f); choose(); save() }
  fun drift() { val t = System.currentTimeMillis(); val m = ((t - at) / 60_000f).coerceIn(0f, 1e5f); at = t
    val home = .22f + day(1) * .16f; joy = home + (joy - home) * exp(-m / if (joy < home) 14f else 70f)          // a sour moment passes quickly, a good one lingers
    val fun0 = day(2) * .30f; play = fun0 + (play - fun0) * exp(-m / 35f); val w0 = day(3) * .34f + .18f * sin(t / 5.1e6f); wonder = w0 + (wonder - w0) * exp(-m / 50f); choose() }
  private fun choose() { val e = energy
    val want = when { joy < -.12f -> "grumpy"; e < -.45f -> "calm"; joy > .52f && e > -.1f -> "sunny"; play > .34f -> "cheeky"; wonder > .32f -> "curious"; e < -.15f -> "calm"; else -> "pip" }
    val t = System.currentTimeMillis(); if (want != now && (t - since > HOLD || now == "grumpy" || want == "grumpy")) { now = want; since = t } }
  fun line() = when (now) { "sunny" -> "In a good mood"; "calm" -> "Taking it slow"; "cheeky" -> "Up to something"; "curious" -> "Wondering about things"; "grumpy" -> "Give me a minute"; else -> "Here" }

  // ---- being touched
  private val lately = ArrayDeque<String>()
  /** What a touch does: it depends on where it lands (x and y from -1 to 1), on his mood, and on what he did the last few times. */
  fun react(x: Float, y: Float, run: Int): String { val w = LinkedHashMap<String, Float>(); fun add(k: String, v: Float) { w[k] = (w[k] ?: 0f) + v }
    val m = lean
    if (run >= 9) return "grumble"
    if (y in -.55f.. .12f && abs(abs(x) - .37f) < .17f) { add("wince", 4f); add("peek", 1f) }          // an eye
    else if (y in .2f.. .62f && abs(x) < .32f) { add("sneeze", 1.6f); add("giggle", 2f); add("boop", 2f) }          // the mouth
    else if (y < -.55f) { add("nuzzle", 2.5f); add("lookup", 2.5f) }          // the top of his head
    else if (abs(x) > .62f) { add("dodge", 3f); add("giggle", 1.5f) }          // his side
    else { add("boop", 3f); add("startle", 1f) }
    add("startle", .8f); add("yes", .8f); add("wink", .8f); add("hop", .7f)
    when (m) { "sunny" -> { add("hop", 1.5f); add("giggle", 1f); add("nuzzle", 1f) }; "calm" -> { add("nuzzle", 1.5f); add("yawn", 2f); w.remove("hop") }; "cheeky" -> { add("wink", 2f); add("dodge", 1.5f); add("peek", 1.5f) }; "curious" -> { add("boop", 1.5f); add("lookup", 1.5f) }
      "grumpy" -> { add("grumble", 4f); add("yes", 2f); w.remove("hop"); w.remove("nuzzle") }; "dry" -> { add("yes", 4f); w.remove("hop"); w.remove("giggle") } }
    if (run >= 4) { add("giggle", 4f); w.remove("yes"); w.remove("yawn") }
    lately.forEach { w.remove(it) }; if (w.isEmpty()) w["boop"] = 1f
    var r = Random.nextFloat() * w.values.sum(); val k = w.entries.firstOrNull { r -= it.value; r <= 0 }?.key ?: w.keys.last(); lately.addLast(k); while (lately.size > 3) lately.removeFirst(); return k }
  fun lasts(k: String) = when (k) { "startle" -> 1000L; "wink" -> 1100L; "wince" -> 1200L; "sneeze" -> 1900L; "peek" -> 2000L; "dodge" -> 1900L; "yawn" -> 2000L; "giggle" -> 1300L; "nuzzle" -> 1700L; "grumble" -> 1700L; "hop" -> 1200L; else -> 1400L }
  /** Now and then he says something about it; mostly he doesn't. */
  fun says(k: String): String? = if (Random.nextInt(5) > 1) null else when (k) { "startle" -> "Oh"; "wince" -> "That's my eye"; "sneeze" -> "Excuse me"; "giggle" -> "That tickles"; "yes" -> "Yes?"; "dodge" -> "Missed"; "peek" -> "Still there?"; "yawn" -> "Long day"; "nuzzle" -> "Nice"; "grumble" -> "All right, all right"; "boop" -> "Boop"; "lookup" -> "What's up there?"; "hop" -> "Hop"; else -> null }

  // ---- souvenirs: the pictures of things you did together
  var kept by mutableStateOf<List<JSONObject>>(emptyList()); private set
  fun loadKept() { kept = runCatching { val a = JSONArray(Store.prefs.getString("kept", "[]")); List(a.length()) { a.getJSONObject(it) } }.getOrDefault(emptyList()) }
  fun keep(c: CardData) { if (kept.any { it.optString("kind") == c.kind && it.optString("title") == c.title }) return
    kept = (kept + JSONObject().put("kind", c.kind).put("title", c.title).put("art", c.raw.optString("art")).put("layout", "note").put("motion", "rise").put("at", System.currentTimeMillis())).takeLast(80); Store.prefs.edit().putString("kept", JSONArray(kept).toString()).apply() }
  fun wipe() { kept = emptyList(); joy = .25f; play = 0f; wonder = 0f; now = "pip"; since = 0; Store.prefs.edit().remove("kept").remove("heart").remove("mood").remove("moodAt").apply() }
}
