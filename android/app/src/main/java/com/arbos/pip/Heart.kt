package com.arbos.pip

import androidx.compose.runtime.*
import org.json.*
import java.util.Calendar
import kotlin.math.*
import kotlin.random.Random

/** The rules of being hurt and coming round (assets/feelings.json), shared by the whole app. */
val feelings by lazy { Feelings(Store.app.assets.open("feelings.json").bufferedReader().use { it.readText() }) }

/** How Pip feels by himself. Four slow numbers (joy, play, wonder, tenderness) that the hour, the day and what happens between you push around, and that always find their way home.
 *  The picked temperament is that home and tints every mood; it never overrules one. Being hurt comes only from what someone said to him (Feelings.kt).
 *  Two rules: being left alone never makes him feel worse, and nothing here ever asks for attention. */
object Heart {
  private var joy = .25f; private var play = 0f; private var wonder = 0f; private var tender = 0f; private var at = 0L
  /** The mood that shows. It holds for a while, so he drifts and never flickers. */
  var now by mutableStateOf("pip"); private set
  private var since = 0L; private const val HOLD = 12 * 60_000L
  /** How sore he is after someone was unkind to him: kept, so that leaving or restarting the app changes nothing. */
  private var sore = Feelings.Sore()
  /** A sincere sorry made things right; the glad moment plays once his reply has been said. */
  var madeUp = false
  /** The kind of day the agent last told him about, and until when it counts. Only the name and the time are kept. */
  var dayKind = ""; private set; private var dayUntil = 0L; private var softAt = 0L

  /** What his touch reactions, roaming and voice follow: his mood of the moment, or else the temperament. */
  val lean get() = Inner.lean(Brain.temper, now)
  /** "cross", "hurt" or "": how being hurt shows just now. */
  val soreNow get() = feelings.mood(sore, System.currentTimeMillis())
  /** How soft he is after something sad or serious, from 0 to 1. */
  val soft get() = Inner.soft(System.currentTimeMillis(), softAt)
  /** The picked temperament is his home; a passing mood colours it lightly, and softness nearly takes over. */
  fun colour(p: Pose): Pose { val k = Brain.temper; val base = if (k == "pip") p else Speech.lean(p, k); val w = Inner.weight(k, now); return if (w <= 0f) base else base.toward(face(base, now), w) }
  private fun face(p: Pose, m: String) = if (m == "tender") Inner.tender(p) else Speech.lean(p, m)
  /** The mood the words should have, sent with each message. */
  val feel get() = Inner.told(Brain.temper, now, soft, Brain.own)

  private fun day(k: Int) = Random(Calendar.getInstance().run { get(Calendar.YEAR) * 1000 + get(Calendar.DAY_OF_YEAR) } * 7 + k).nextFloat() * 2 - 1
  private val hour get() = Calendar.getInstance().run { get(Calendar.HOUR_OF_DAY) + get(Calendar.MINUTE) / 60f }
  private val dayK get() = if (dayKind.isEmpty()) 0f else Inner.strength(System.currentTimeMillis(), dayUntil)
  /** Slow to start, brightest late in the morning, a dip after lunch, a second wind, then winding down. */
  private val energy: Float get() { val h = hour
    val p = listOf(0f to -.8f, 6f to -.6f, 8f to -.1f, 11f to .6f, 14f to .1f, 17f to .45f, 20f to .15f, 22.5f to -.35f, 24f to -.8f); val i = p.indexOfLast { it.first <= h }.coerceIn(0, p.size - 2)
    return p[i].second + (p[i + 1].second - p[i].second) * (h - p[i].first) / (p[i + 1].first - p[i].first) + day(0) * .15f + Inner.weary(dayKind) * dayK }
  /** His energy just now, for how much he moves about. */
  val energyNow get() = energy
  /** How long he stays up with nothing to do. */
  val patience get() = (26_000 + 22_000 * (energy + play).coerceIn(-.6f, 1f)).toLong()

  fun load() { Store.prefs.getString("heart", null)?.split(" ")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size >= 3 }?.let { joy = it[0]; play = it[1]; wonder = it[2]; tender = it.getOrElse(3) { 0f } }; at = Store.prefs.getLong("heartAt", System.currentTimeMillis()); now = Store.prefs.getString("mood", "pip")!!; since = Store.prefs.getLong("moodAt", 0)
    sore = feelings.normal(Feelings.Sore.decode(Store.prefs.getString("sore", null)), System.currentTimeMillis())
    // "Keep me steady" is gone: whoever had it on simply has a Pip whose moods move again
    if (Store.prefs.contains("steady")) Store.prefs.edit().remove("steady").apply(); dayKind = Store.prefs.getString("day", "")!!.takeIf { it in Inner.DAYS } ?: ""; dayUntil = Store.prefs.getLong("dayUntil", 0); softAt = Store.prefs.getLong("softAt", 0); drift() }
  private fun save() = Store.prefs.edit().putString("heart", "$joy $play $wonder $tender").putLong("heartAt", at).putString("mood", now).putLong("moodAt", since).putString("day", dayKind).putLong("dayUntil", dayUntil).putLong("softAt", softAt).putString("sore", sore.encode()).apply()

  /** Lets time pass, then something happen. */
  fun felt(j: Float = 0f, p: Float = 0f, w: Float = 0f, t: Float = 0f) { drift(); val s = Inner.clamp(Inner.Vec(joy + j, play + p, wonder + w, tender + t)); joy = s.joy; play = s.play; wonder = s.wonder; tender = s.tender; choose(); save() }
  /** The feeling of something he said. Sad or serious makes him soft at once, whatever his temperament, and ends any sulk;
   *  only the sadness of the reply to an unkind word itself belongs to the hurt. */
  fun toned(tone: String) { val t = System.currentTimeMillis(); val hurtNow = feelings.fresh(sore, t)
    if (Inner.sad(tone) && !hurtNow) { softAt = t; since = 0; sore = Feelings.Sore() }
    if (hurtNow) return; val v = Inner.toned(tone); if (v != Inner.Vec() || Inner.sad(tone)) felt(v.joy, v.play, v.wonder, v.tender) }
  /** What their message did between them, as the model named it (Feelings.words). A sincere sorry sets up the glad moment. */
  fun between(word: String) { val t = System.currentTimeMillis()
    when (word) { "unkind", "cruel" -> { sore = feelings.hurt(sore, word, t, Brain.temper); since = 0; felt(j = -.05f) }
      "sorry", "half sorry", "kind" -> { val e = feelings.ease(sore, word, t); sore = e.sore; if (e.madeUp) { madeUp = true; since = 0; felt(j = .18f, t = .1f) } else felt(j = if (word == "kind") .06f else .02f) } } }
  /** A cheek rub while he is sore helps a little, twice. */
  fun soothe() { val e = feelings.ease(sore, "touch", System.currentTimeMillis()); if (e.sore != sore) { sore = e.sore; choose(); save() } }
  /** Something sad, serious, medical or urgent: whatever he was sore about no longer matters. */
  fun dropSore() { if (sore == Feelings.Sore()) return; sore = Feelings.Sore(); since = 0; choose(); save() }
  /** Read before a message goes out, in both ways of thinking: a careful or sad message ends a sulk at once. */
  fun before(text: String) { val r = Rules.shared; if (r.careful(text) || r.sad(text)) dropSore() }
  private val heardUs = ArrayDeque<String>()
  /** What a message from the agent said about what happened between them, once per message however often it is edited. */
  fun heardUs(key: String, o: JSONObject) { val w = o.optString("us"); if (w !in feelings.words || key in heardUs) return; heardUs.addLast(key); while (heardUs.size > 20) heardUs.removeFirst(); between(w) }
  /** Reads a message as it arrives: the kind of day, if the agent named one, and while the app is closed a sad feeling at once,
   *  since otherwise feelings count only once he has said the words. */
  fun heard(o: JSONObject, front: Boolean) { if (o.has("day")) told(o.optString("day")); if (!front && Inner.sad(o.optString("mood")) && System.currentTimeMillis() - softAt > 60_000) { softAt = System.currentTimeMillis(); since = 0; choose(); save() } }
  /** What the agent said about the person's day. An unknown word is ignored. */
  fun told(kind: String) { val k = kind.trim().lowercase(); if (k !in Inner.DAYS) return; val t = System.currentTimeMillis(); if (k == dayKind && dayUntil - t > 3_600_000L) return
    dayKind = k; dayUntil = Inner.until(k, t, hour); val b = Inner.bias(k) * .5f; if (k == "hard day") { softAt = t; since = 0; sore = Feelings.Sore() }; felt(b.joy, b.play, b.wonder, b.tender) }
  fun drift() { val t = System.currentTimeMillis(); val m = ((t - at) / 60_000f).coerceIn(0f, 1e5f); at = t
    if (dayKind.isNotEmpty() && t > dayUntil) dayKind = ""
    val k = Brain.temper; val noise = if (k == "pip") 1f else .5f; val base = Inner.home(k)
    val home = Inner.Vec(base.joy + day(1) * .16f * noise, base.play + day(2) * .30f * noise, base.wonder + day(3) * .34f * noise + .18f * noise * sin(t / 5.1e6f), base.tender) + Inner.bias(dayKind) * dayK
    val s = Inner.drift(Inner.Vec(joy, play, wonder, tender), home, m); joy = s.joy; play = s.play; wonder = s.wonder; tender = s.tender; choose(home) }
  private var homeOf = ""
  private fun choose(home: Inner.Vec = Inner.home(Brain.temper)) { val k = Brain.temper; if (k != homeOf) { homeOf = k; since = 0 }
    val t = System.currentTimeMillis(); val want = Inner.pick(k, Inner.Vec(joy, play, wonder, tender), home, energy, soft, feelings.mood(sore, t))
    if (want != now && (t - since > HOLD || now == "grumpy" || want == "grumpy" || want == "tender" || now in Inner.SORE || want in Inner.SORE)) { now = want; since = t } }
  /** The debug build's way to show a mood on purpose. */
  fun pretend(mood: String?, softNow: Boolean?) { if (softNow != null) softAt = if (softNow) System.currentTimeMillis() else 0L; if (mood != null) { now = mood; since = System.currentTimeMillis() } }
  fun line() = if (now == Brain.temper) "Here" else when (now) { "sunny" -> "In a good mood"; "calm" -> "Taking it slow"; "cheeky" -> "Up to something"; "curious" -> "Wondering about things"; "grumpy" -> "Give me a minute"; "tender" -> "Right here"; "cross" -> "A bit cross"; "hurt" -> "Coming round"; else -> "Here" }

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
      "grumpy" -> { add("grumble", 4f); add("yes", 2f); w.remove("hop"); w.remove("nuzzle") }; "dry" -> { add("yes", 4f); w.remove("hop"); w.remove("giggle") }
      "tender" -> { add("nuzzle", 2.5f); add("yes", 1f); w.remove("hop"); w.remove("dodge"); w.remove("wink"); w.remove("sneeze") }
      // sore: he turns away and grumbles, no giggles or hops; still, a touch on the head is let through now and then
      "cross" -> { add("grumble", 3f); add("dodge", 3f); listOf("hop", "giggle", "wink", "sneeze", "boop").forEach { w.remove(it) }; w["nuzzle"]?.let { w["nuzzle"] = it * .3f } }
      "hurt" -> { add("peek", 2.5f); add("dodge", 1.5f); add("yes", 1f); listOf("hop", "giggle", "wink", "sneeze").forEach { w.remove(it) } } }
    if (run >= 4) { add("giggle", 4f); w.remove("yes"); w.remove("yawn") }
    lately.forEach { w.remove(it) }; if (w.isEmpty()) w["boop"] = 1f
    var r = Random.nextFloat() * w.values.sum(); val k = w.entries.firstOrNull { r -= it.value; r <= 0 }?.key ?: w.keys.last(); lately.addLast(k); while (lately.size > 3) lately.removeFirst(); return k }
  fun lasts(k: String) = when (k) { "startle" -> 1000L; "wink" -> 1100L; "wince" -> 1200L; "sneeze" -> 1900L; "peek" -> 2000L; "dodge" -> 1900L; "yawn" -> 2000L; "giggle" -> 1300L; "nuzzle" -> 1700L; "grumble" -> 1700L; "hop" -> 1200L; else -> 1400L }
  /** Now and then he says something about it; mostly he doesn't. */
  fun says(k: String): String? = if (Random.nextInt(5) > 1) null else if (lean in Inner.SORE) when (k) { "grumble" -> "Hmph"; "dodge" -> "Not now"; "peek" -> "Hm"; "nuzzle" -> "Mm. All right"; "yes" -> "Mm?"; else -> null } else when (k) { "startle" -> "Oh"; "wince" -> "That's my eye"; "sneeze" -> "Excuse me"; "giggle" -> "That tickles"; "yes" -> "Yes?"; "dodge" -> "Missed"; "peek" -> "Still there?"; "yawn" -> "Long day"; "nuzzle" -> "Nice"; "grumble" -> "All right, all right"; "boop" -> "Boop"; "lookup" -> "What's up there?"; "hop" -> "Hop"; else -> null }

  // ---- souvenirs: the pictures of things you did together
  var kept by mutableStateOf<List<JSONObject>>(emptyList()); private set
  fun loadKept() { kept = runCatching { val a = JSONArray(Store.prefs.getString("kept", "[]")); List(a.length()) { a.getJSONObject(it) } }.getOrDefault(emptyList()) }
  fun keep(c: CardData) { if (kept.any { it.optString("kind") == c.kind && it.optString("title") == c.title }) return
    kept = (kept + JSONObject().put("kind", c.kind).put("title", c.title).put("art", c.raw.optString("art")).put("layout", "note").put("motion", "rise").put("at", System.currentTimeMillis())).takeLast(80); Store.prefs.edit().putString("kept", JSONArray(kept).toString()).apply() }
  fun wipe() { kept = emptyList(); joy = .25f; play = 0f; wonder = 0f; tender = 0f; now = "pip"; since = 0; dayKind = ""; dayUntil = 0; softAt = 0; sore = Feelings.Sore(); madeUp = false; Store.prefs.edit().remove("kept").remove("heart").remove("mood").remove("moodAt").remove("day").remove("dayUntil").remove("softAt").remove("sore").apply() }
}
