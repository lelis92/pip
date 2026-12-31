package com.arbos.pip

import android.os.SystemClock
import androidx.compose.runtime.*
import com.arbos.pip.LifeRules.Kind
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.*

/**
 * A life of his own: the scene playing on his face now, if any (LifeScenes.kt), and when one may start (LifeRules.kt).
 * It runs entirely on the phone and asks no model. A scene never holds up an answer or covers words: anything the person
 * does (typing, a touch, a message, voice, a question, a card, settings, a game) ends it at once, and it leaves in under
 * half a second. His scene sounds follow mute and quiet hours.
 */
object Life {
  /** The scene on his face, or null. Read every frame by the face. */
  @Volatile var now: Scene? = null; private set
  /** What he is doing, for screen readers ("Stacking pebbles of light"); null when nothing. */
  var doing by mutableStateOf<String?>(null); private set
  private var startMs = -1L; private var cue = 0; private var said = false; private var line: String? = null; private var sound = true
  private var touches = 0; private var logSize = 0
  /** After a goodnight he sleeps dimmed, until something wakes him. */
  private var tucked = false; private var wokeAt = -1L
  /** He was just put to sleep by a goodnight: no second yawn from the mood itself. */
  val hushYawn get() = tucked
  private var armed = -1L; private var heardReply = false; private var quietIdle = -1L; private var lastCheck = 0L

  private fun clock() = SystemClock.uptimeMillis()
  /** Seconds since the scene began, counted from the first frame that shows it. */
  fun seconds(): Float = if (startMs < 0) 0f else (clock() - startMs) / 1000f
  val reading get() = now?.kind == Kind.READING

  // ---- what already played, kept on the phone
  private fun past() = Store.prefs.run { LifeRules.Past(getString("life_last", null)?.let { n -> Kind.entries.firstOrNull { it.name == n } }, getLong("life_pebbles", 0), getLong("life_lenses", 0), getBoolean("life_debut", false),
    getString("life_night", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }, getString("life_morning", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }) }
  private fun keep(p: LifeRules.Past) = Store.prefs.edit().putString("life_last", p.last?.name).putLong("life_pebbles", p.pebblesAt).putLong("life_lenses", p.lensesAt).putBoolean("life_debut", p.debut)
    .putString("life_night", p.night?.toString()).putString("life_morning", p.morning?.toString()).apply()

  /** Nothing needs them, and nothing else is on his face. */
  private fun free() = Brain.front && Brain.paired && !Welcome.active && !Meet.on && Brain.pairing == null && Brain.ask == null && Brain.demo == null && Brain.focus == null && oldCard() &&
    Brain.held == null && Brain.typed < 0 && !Brain.busy && Brain.mood == Mood.IDLE && Play.on == null && !Party.on && !Voice.on && !Brain.covered && Looking.lights == null && ListMoment.frame == null &&
    !Brain.missing && Hands.need == null && (Minds.isOwn || Brain.online == true) && !Store.prefs.getBoolean("fresh", false)
  /** A card he showed a while ago may stay where it is: his face takes a scene over it, the words below stay. A new one counts as something. */
  private fun oldCard() = Brain.scene == null || Brain.log.firstOrNull { it.id == Brain.shown }?.let { System.currentTimeMillis() - it.at > 10 * 60_000L } == true
  private var card: CardData? = null
  private fun state(away: Long) = LifeRules.Now(ZonedDateTime.now(), free() && now == null, Heart.soft > .15f || Heart.soreNow.isNotEmpty(), Brain.quiet, Brain.from, Brain.to, away, Jobs.on && Jobs.watches.any { it.on })
  val lang get() = if (Minds.isOwn) Minds.lang ?: Rules.shared.startLanguage() else "en"

  // ---- his own days (Days.kt): kept on the phone as one small record, worked out again at every opening
  private var daysNow: Days.State? = null
  /** His days so far. A new seed the first time; forgetting starts them again. */
  val days: Days.State get() = daysNow ?: (Days.read(Store.prefs.getString("days", null)) ?: Days.State(kotlin.random.Random.nextLong()).also { keepDays(it) }).also { daysNow = it; ask = Days.openAsk(it) }
  /** The question he asked that is still open (shown as one small line under the chat), or null. */
  var ask by mutableStateOf<Days.Ask?>(null); private set
  fun keepDays(s: Days.State) { daysNow = s; Store.prefs.edit().putString("days", Days.write(s)).apply(); ask = Days.openAsk(s) }
  fun forgetDays() { daysNow = null; Store.prefs.edit().remove("days").apply(); ask = null }
  /** They chose option [i] of his open question, or -1: "you choose", and he does. */
  fun choose(i: Int) { val a = ask ?: return; val d = days
    val k = if (i >= 0) i else Days.auto(d.seed, a.key); keepDays(if (i >= 0) Days.answer(d, a.key, i) else Days.leave(d, a.key)); if (i >= 0) chosenAt = System.currentTimeMillis()
    Brain.feel(Mood.GLAD, 1600, Days.question(a, lang).second[k] + if (i >= 0) "!" else ". Good choice, me.") }
  /** With an agent: the line about his days for this message, when it carries one (the add-on puts it in the agent's
   *  prompt). The same rules as Just Pip's, without caring offers, which an agent doesn't get from the phone. */
  fun agentLine(text: String, file: Boolean): String? { val r = Rules.shared; val t = System.currentTimeMillis(); val p = Store.prefs
    val start = if (t - p.getLong("lifeTurn", 0) > 45 * 60_000L) t else p.getLong("lifeStart", t); p.edit().putLong("lifeTurn", t).putLong("lifeStart", start).apply()
    val now = ZonedDateTime.now(); val talk = Days.Talk(Days.asked(text), Days.greeting(text), r.careful(text), r.sad(text), r.detail(text), Heart.soreNow, file, Regex("\\p{L}+").findAll(text).count(), offer = false, answered = answeredLately())
    val m = Days.mode(days, talk, now, start) ?: return null
    return Days.told(days, lang, m, now).trim().also { keepDays(Days.said(days, now)); if (m == Days.Mode.ANSWERED) toldAnswer() } }
  /** When they last answered him, so the next message can carry it ([Days.Mode.ANSWERED]). */
  var chosenAt = 0L; private set
  fun answeredLately() = System.currentTimeMillis() - chosenAt < 10 * 60_000L
  fun toldAnswer() { chosenAt = 0L }
  private val tune get() = days.answers["tune"] ?: Days.auto(days.seed, "tune")
  /** The step his face hasn't shown yet: its scene, and its line under his face. */
  private fun reveal(): Boolean { val d = days; val b = Days.pending(d) ?: return false; val sc = DaysScenes.make(b.scene, Behind.reduced(), tune) ?: return false
    keepDays(Days.reveal(d)); return play(sc, Days.line(d, b, lang), name = b.scene) }
  /** Walking in on what he is busy with (the old pebbles' chance): no line, except the pebbles' own. */
  private fun busy(away: Long): Boolean { val n = Days.doing(days) ?: "pebbles:held"; val calm = Behind.reduced()
    if (n.startsWith("pebbles")) { val held = calm || n == "pebbles:held" && kotlin.random.Random.nextFloat() < .7f; return play(Pebbles(calm, held, walkIn = away > 60_000), null, name = n, slot = Kind.PEBBLES) }
    return play(DaysScenes.make(n, calm, tune) ?: return false, null, name = n, slot = Kind.PEBBLES) }
  /** The first minute: he is busy with something, then sees them. */
  fun meet() { if (now != null) return; play(DayMeet(Behind.reduced()), null, record = false, name = "meet") }
  val meeting get() = now is DayMeet

  /** The app has just been opened (or the "what's new" sheet closed): a scene may be going on as they come in. */
  fun opening(): Boolean { keepDays(Days.open(days, ZonedDateTime.now())); if (now != null) return false
    // dozing when they come in: he wakes first, as he would anyway
    if (Brain.mood == Mood.SLEEP && !tucked) Brain.nudge()
    val away = System.currentTimeMillis() - Store.prefs.getLong("seenAt", 0)
    val st = state(away).copy(reveal = Days.pending(days) != null); val k = LifeRules.opening(st, past(), kotlin.random.Random.nextFloat())
    android.util.Log.i("PipLife", "opening free=${st.free} soft=${st.soft} watching=${st.watching} away=${away / 60_000}min hour=${st.at.hour} quiet=${st.quiet} ${st.from}-${st.to} days=${days.log.size}/${days.days} reveal=${st.reveal} -> $k")
    if (k == null) return false
    val calm = Behind.reduced()
    val w = Jobs.watches.firstOrNull { it.on }
    return when (k) {
      Kind.DAYS -> reveal()
      Kind.PEBBLES -> busy(away)
      Kind.LENSES -> play(Lenses(calm), LifeRules.line(k, w?.lang ?: lang, true, w?.what, Brain.you))
      Kind.MORNING -> play(Morning(calm), LifeRules.line(k, lang, true, null, Brain.you))
      else -> false } }

  /** They sent a message: whatever is playing ends, and a goodnight is remembered until his reply has been said. A short
   *  message naming one of the answers to his open question is their answer. */
  fun heard(text: String) { end(); Days.heard(days, text)?.let { keepDays(it); chosenAt = System.currentTimeMillis() }; if (LifeRules.goodnight(text)) { armed = clock(); heardReply = false } else armed = -1L }

  /** He is given a PDF or a text file to read. [lines]: the lengths of its lines, 0 to 1. */
  fun read(lines: List<Float>) { end(); play(Reading(Behind.reduced(), lines), LifeRules.line(Kind.READING, lang, true, null, Brain.you), record = false) }
  /** The answer is here, or the look stopped: the book goes. */
  fun answered() { if (reading) end() }

  /** [slot]: what it counts as for how often scenes come (walking in on what he is busy with counts as the pebbles did). */
  private fun play(sc: Scene, said: String?, record: Boolean = true, name: String? = null, slot: Kind? = null): Boolean {
    now = sc; startMs = -1L; cue = 0; this.said = false; line = said; touches = Brain.touches; logSize = Brain.log.size; card = Brain.scene; tucked = false
    sound = LifeRules.sounds(state(0), !Brain.sounds)
    doing = when (sc.kind) { Kind.PEBBLES -> "Stacking pebbles of light"; Kind.LENSES -> "Keeping an eye out, his eyes are two lenses"; Kind.READING -> "Reading, peeking over an open book"
      Kind.GOODNIGHT -> "Getting sleepy, his lights dimming"; Kind.MORNING -> "Waking up with a big stretch"
      Kind.DAYS -> if (name == "meet") "Busy with something, then he sees you" else DaysScenes.doing(name ?: "") }
    if (record) keep(LifeRules.played(past(), slot ?: sc.kind, ZonedDateTime.now()))
    android.util.Log.i("PipLife", "play ${sc.kind} ${sc.javaClass.simpleName} ${name ?: ""} calm=${sc.calm} sound=$sound line=${said ?: ""} at=${clock()}")
    return true }
  /** Ends the scene now, gracefully: it leaves in under half a second. */
  fun end() { val sc = now ?: return; if (sc.endAt < 0) { sc.end(seconds()); android.util.Log.i("PipLife", "end ${sc.kind} at ${seconds()}") } }

  /** Debug builds: play one scene on demand (the Showcase). */
  fun demo(name: String) { end(); now = null; val calm = Behind.reduced(); val w = Jobs.watches.firstOrNull { it.on }
    when (name) {
      "pebbles", "pebbles-hold" -> play(Pebbles(calm, true, walkIn = false), LifeRules.line(Kind.PEBBLES, lang, true, null, Brain.you), false)
      "pebbles-fall" -> play(Pebbles(calm, false, walkIn = false), LifeRules.line(Kind.PEBBLES, lang, false, null, Brain.you), false)
      "lenses" -> play(Lenses(calm), LifeRules.line(Kind.LENSES, w?.lang ?: lang, true, w?.what ?: "the blue lamp", Brain.you), false)
      "reading" -> play(Reading(calm, listOf(1f, .85f, 1f, .6f, .95f, 1f, .7f, 1f, .9f, .5f)), LifeRules.line(Kind.READING, lang, true, null, Brain.you), false)
      "goodnight" -> play(Goodnight(calm), LifeRules.line(Kind.GOODNIGHT, lang, true, null, Brain.you), false)
      "morning" -> play(Morning(calm), LifeRules.line(Kind.MORNING, lang, true, null, Brain.you), false)
      "meet" -> play(DayMeet(calm), null, false, "meet")
      else -> DaysScenes.make(name, calm, tune)?.let { play(it, DaysStory.THREADS.flatMap { t -> t.beats }.firstOrNull { b -> b.scene == name }?.let { b -> Days.line(days, b, lang) }, false, name) } } }

  /** How bright his lights are: dimmed during and after a goodnight, coming back up gently when he wakes. */
  fun dim(): Float { now?.let { return it.dim(seconds()) }
    val asleep = Brain.mood == Mood.SLEEP || Brain.mood == Mood.POKED && Brain.reaction == "oneeye"
    if (tucked && !asleep) { tucked = false; wokeAt = clock() }
    if (tucked) return Goodnight.DIM
    if (wokeAt < 0) return 1f; val k = (clock() - wokeAt) / 800f; if (k >= 1f) { wokeAt = -1L; return 1f }
    return Goodnight.DIM + (1 - Goodnight.DIM) * k * k * (3 - 2 * k) }
  /** Whether his brightness is still changing by itself (the face must keep drawing). */
  val dimming get() = wokeAt >= 0

  private val sounds = mapOf("life_pebble" to R.raw.life_pebble, "life_oh" to R.raw.life_oh, "life_wobble" to R.raw.life_wobble, "life_held" to R.raw.life_held, "life_tumble" to R.raw.life_tumble,
    "life_lens" to R.raw.life_lens, "life_focus" to R.raw.life_focus, "life_page" to R.raw.life_page, "life_night" to R.raw.life_night, "life_stretch" to R.raw.life_stretch,
    "sig_shy" to R.raw.sig_shy, "sig_yawn" to R.raw.sig_yawn, "sig_wake" to R.raw.sig_wake, "sig_hum" to R.raw.sig_hum, "sig_wink" to R.raw.sig_wink, "sig_look" to R.raw.sig_look,
    "sig_wow" to R.raw.sig_wow, "sig_sneeze" to R.raw.sig_sneeze, "sig_worry" to R.raw.sig_worry, "sig_lift" to R.raw.sig_lift, "sig_say_o" to R.raw.sig_say_o, "sig_no" to R.raw.sig_no,
    "sig_key" to R.raw.sig_key, "sig_key_ok" to R.raw.sig_key_ok, "sig_glad" to R.raw.sig_glad)

  /** Every frame of his face in the app: starts the clock, plays the cues and the line, and ends the scene when
   *  something happens. [touching]: a finger is on his face. */
  fun tick(touching: Boolean) { val sc = now
    if (sc == null) { idle(); return }
    if (startMs < 0) startMs = clock()
    val s = seconds()
    if (sc.endAt < 0 && stopped(sc, touching)) end()
    if (sc.endAt < 0) {
      val cs = sc.cues; while (cue < cs.size && cs[cue].at <= s) { val c = cs[cue++]; if (sound) { sounds[c.sound]?.let { Sound.play(it, c.vol, c.rate) }; android.util.Log.i("PipLife", "cue ${c.sound} ${c.vol} ${c.rate} at=${clock()}") } }
      if (!said && s >= sc.lineAt) { said = true; line?.let { Brain.status = it } } }
    if (sc.over(s)) finish(sc, s) }
  private fun finish(sc: Scene, s: Float) { now = null; doing = null; val l = line; android.util.Log.i("PipLife", "over ${sc.kind} at $s")
    // a goodnight that played to its end: he sleeps, dimmed, until something wakes him
    if (sc.kind == Kind.GOODNIGHT && sc.endAt < 0 && Brain.mood == Mood.IDLE) { tucked = true; Brain.mood = Mood.SLEEP; doing = "Asleep"; l?.let { Brain.status = it }; return }
    if (said && l != null) Brain.scope.launch { delay(2200); if (Brain.status == l && Brain.mood == Mood.IDLE && now == null) Brain.settle() } }
  private fun stopped(sc: Scene, touching: Boolean): Boolean {
    val common = !Brain.front || touching || Brain.touches != touches || Brain.typed >= 0 || Brain.ask != null || Brain.covered || Play.on != null || Voice.on
    if (sc.kind == Kind.READING) return common
    if (sc is DayMeet) return common || Brain.mood != Mood.IDLE && Brain.mood != Mood.GLAD
    return common || Brain.mood != Mood.IDLE || Brain.log.size != logSize || Brain.held != null || Party.on || Looking.lights != null || ListMoment.frame != null || Brain.scene !== card || Brain.demo != null || Brain.focus != null }

  /** With nothing playing: a goodnight they said, once his reply is over; or the start of their quiet hours. */
  private fun idle() { val d = if (tucked) "Asleep" else null; if (doing != d) doing = d
    val t = clock()
    if (armed >= 0) {
      if (t - armed > 120_000) armed = -1L
      else if (Brain.mood == Mood.SPEAK || Brain.mood == Mood.THINK || Brain.busy) heardReply = true
      else if (heardReply && Brain.mood == Mood.IDLE && Brain.words >= 9999 && t - lastCheck > 900) { lastCheck = t; armed = -1L
        if (LifeRules.mayGoodnight(state(0), past(), asked = true)) play(Goodnight(Behind.reduced()), LifeRules.line(Kind.GOODNIGHT, lang, true, null, Brain.you)) }
      return }
    if (Brain.mood != Mood.IDLE) { quietIdle = -1L; return }
    if (quietIdle < 0) quietIdle = t
    if (t - quietIdle > 8_000 && t - lastCheck > 8_000 && Days.pending(days) != null) { lastCheck = t
      if (LifeRules.mayReveal(state(0).copy(reveal = true))) { reveal(); return } }
    if (t - quietIdle > 15_000 && t - lastCheck > 15_000) { lastCheck = t
      if (LifeRules.mayGoodnight(state(0), past(), asked = false)) play(Goodnight(Behind.reduced()), LifeRules.line(Kind.GOODNIGHT, lang, true, null, Brain.you)) } }
}
