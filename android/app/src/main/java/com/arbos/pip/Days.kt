package com.arbos.pip

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.time.*
import kotlin.random.Random

/**
 * His own days in the box: small things that carry on (DaysStory.kt), worked out on the phone when the app is opened,
 * from the clock and a seed kept on the phone. Nothing runs while the app is closed and no model is asked: the same
 * openings always give the same days, so it is tested here and survives restarts, clock changes and time zones.
 *
 * - Time passes by days he is opened, not calendar days, so missing days costs nothing. A day starts at four in the
 *   morning, and a new one needs six hours since the last, so a flight east is not an extra day.
 * - A step waits until his face has shown it, so nothing is ever skipped, and nothing piles up either.
 * - The first seven days opened always bring the next step. After that most do, never two quiet ones in a row, and
 *   after two days or more away always one; after three or more, two, shown one after the other. Never more: a long
 *   absence moves him a little, and he has no backlog, no streak and nothing to make up.
 * - One or two threads run at once. When he asks the person something, the answer really changes what comes next and
 *   is kept; with no answer he chooses himself, by the seed, and the story goes on.
 * - The model hears about it only in a short line of the phone block, and only when they ask what he has been up to,
 *   or now and then on a hello: never with a caring offer, never on something sad, serious or long, never while cross.
 */
object Days {
  class Say(val en: String, val sk: String) { fun of(lang: String) = if (lang == "sk") sk else en }
  class Ask(val key: String, val q: Say, val options: List<Say>)
  /** One step of a thread: the scene on his face, his line under it, the fact the model may know, a question, and
   *  [only]: this step happens only after that answer to the thread's question. */
  class Beat(val id: String, val scene: String, val line: Say, val fact: String, val ask: Ask? = null, val only: Int? = null) {
    val thread get() = id.substringBefore('-') }
  /** [keep]: what it leaves behind, once finished. [rest]: the scene of him enjoying it afterwards. */
  class Thread(val id: String, val beats: List<Beat>, val keep: String, val rest: String) { val ask get() = beats.firstNotNullOfOrNull { it.ask } }

  /** Everything kept on the phone. [log]: the steps so far, in order. [shown]: how many of them his face has shown.
   *  [days]: how many days he was opened on. [dayAt]: when the last of those began. [quiet]: days since the last step.
   *  [answers]: the question key to the option, theirs ([chosen]) or his own. [toldAt], [toldN]: when he last brought it
   *  up himself, and how many steps there were then. [newOn]: the day of the newest step. */
  data class State(val seed: Long, val log: List<String> = emptyList(), val shown: Int = 0, val days: Int = 0, val lastDay: String? = null, val dayAt: Long = 0, val lastOpen: Long = 0,
    val quiet: Int = 0, val answers: Map<String, Int> = emptyMap(), val chosen: Set<String> = emptySet(), val toldAt: Long = 0, val toldN: Int = 0, val newOn: String? = null)

  const val ROLLOVER = 4; const val GAP = 6 * 3_600_000L; const val AWAY = 2 * 86_400_000L; const val LONG = 3 * 86_400_000L; const val FIRST_WEEK = 7; const val CHANCE = .6f
  const val BRING_GAP = 60 * 3_600_000L; const val BRING_WORDS = 12

  private val all by lazy { DaysStory.THREADS.flatMap { it.beats }.associateBy { it.id } }
  fun beat(id: String): Beat? = all[id]
  private fun threadOf(b: Beat) = DaysStory.thread(b.thread)

  // ---- the order of things

  /** The threads in his order: the odd light and the wink, then the rest in an order of his own (the seed). */
  fun order(seed: Long) = DaysStory.FIRST + DaysStory.REST.shuffled(Random(seed))
  /** His own choice when they didn't make one. */
  fun auto(seed: Long, key: String) = Random(seed * 31 + key.hashCode()).nextInt(2)
  private fun fits(b: Beat, s: State) = b.only == null || threadOf(b).ask?.let { s.answers[it.key] ?: auto(s.seed, it.key) } == b.only
  private fun started(t: Thread, s: State) = t.beats.any { it.id in s.log }
  fun finished(t: Thread, s: State) = started(t, s) && t.beats.none { it.id !in s.log && fits(it, s) }

  /** The next step, or null when every thread is done. */
  fun next(s: State): Beat? = pick(s)?.let { (t, st) -> t.beats.firstOrNull { it.id !in st.log && fits(it, st) } }
  /** The thread the next step belongs to, and the state with its question settled if the story is moving past it. */
  private fun pick(s: State): Pair<Thread, State>? {
    val order = order(s.seed)
    if (s.log.size < 2) return DaysStory.FIRST[0] to s
    val open = order.filter { started(it, s) && !finished(it, s) }
    val pool = if (open.size < 2) open + listOfNotNull(order.firstOrNull { !started(it, s) }) else open
    val t = pool.minByOrNull { t -> s.log.indexOfLast { it.startsWith(t.id + "-") } } ?: return null
    return t to settle(t, s) }
  /** Moving past a question nobody answered: he chooses himself. */
  private fun settle(t: Thread, s: State): State { val a = t.ask ?: return s; val asked = t.beats.first { it.ask != null }.id in s.log
    return if (asked && a.key !in s.answers) s.copy(answers = s.answers + (a.key to auto(s.seed, a.key))) else s }

  // ---- time passing

  private fun ms(t: ZonedDateTime) = t.toInstant().toEpochMilli()
  private fun dayOf(t: ZonedDateTime) = t.minusHours(ROLLOVER.toLong()).toLocalDate()
  private fun roll(seed: Long, day: Int) = Random(seed * 7919 + day).nextFloat()

  /** The app was opened at [now]: what happened in his box since last time. */
  fun open(s: State, now: ZonedDateTime): State {
    val t = ms(now); val day = dayOf(now); val last = s.lastDay?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    // the clock went back past the day he last had: start counting from here, quietly, so he neither rewinds nor freezes
    if (last != null && (t < s.dayAt - 3_600_000L || day.isBefore(last))) return s.copy(lastDay = day.toString(), dayAt = t, lastOpen = t)
    if (last != null && (!day.isAfter(last) || t - s.dayAt < GAP)) return s.copy(lastOpen = maxOf(s.lastOpen, t))
    val days = s.days + 1; val away = if (s.lastOpen > 0) t - s.lastOpen else 0L
    val step = days <= FIRST_WEEK || away >= AWAY || s.quiet >= 1 || roll(s.seed, days) < CHANCE
    val base = s.copy(days = days, lastDay = day.toString(), dayAt = t, lastOpen = t)
    // his face hasn't shown the last one yet (opened only at night, or closed at once): it waits, so nothing is skipped
    if (s.shown < s.log.size) return base
    if (!step) return base.copy(quiet = s.quiet + 1)
    // after three days or more away, a little more happened: two steps, shown one after the other, never more
    var out = base; repeat(if (away >= LONG && s.log.isNotEmpty()) 2 else 1) { val (th, st) = pick(out) ?: return@repeat
      val b = th.beats.firstOrNull { it.id !in st.log && fits(it, st) } ?: return@repeat; out = st.copy(log = st.log + b.id, quiet = 0, newOn = day.toString()) }
    return if (out.log.size == s.log.size) base.copy(quiet = s.quiet + 1) else out }

  /** The next step his face has not shown yet (at most two wait: one per opening, or one after a long absence). */
  fun pending(s: State): Beat? = if (s.shown < s.log.size) beat(s.log[s.shown]) else null
  fun reveal(s: State) = s.copy(shown = minOf(s.shown + 1, s.log.size))

  // ---- the person's answers

  /** The question he asked that is still open: the story hasn't moved past it. */
  fun openAsk(s: State): Ask? { val id = s.log.lastOrNull { beat(it)?.ask != null } ?: return null; val a = beat(id)!!.ask!!
    return if (a.key in s.answers || s.log.indexOf(id) >= s.shown) null else a }
  /** They chose option [i]. Only while the question is open; afterwards the story has already gone its way. */
  fun answer(s: State, key: String, i: Int): State { val a = openAsk(s); if (a?.key != key || i !in a.options.indices) return s
    return s.copy(answers = s.answers + (key to i), chosen = s.chosen + key) }
  /** They left it to him ("you choose"): his own choice, and the question closes. */
  fun leave(s: State, key: String): State { val a = openAsk(s); if (a?.key != key) return s; return s.copy(answers = s.answers + (key to auto(s.seed, key))) }
  private fun plain(x: String) = Normalizer.normalize(x.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
  private val FIRST_WORDS = Regex("\\b(first|prv[aeyu]|prvni|prvou|prvy)\\b"); private val SECOND_WORDS = Regex("\\b(second|druh[aeyu]|druhou|druhy)\\b")
  /** A short message that names exactly one of the options of the open question, in either language: their answer. */
  fun heard(s: State, text: String): State? { val a = openAsk(s) ?: return null; val t = plain(text); if (t.split(' ').size > 8) return null
    val hit = a.options.indices.filter { i -> listOf(a.options[i].en, a.options[i].sk).any { Regex("\\b${Regex.escape(plain(it))}\\b").containsMatchIn(t) } }.toMutableSet()
    if (FIRST_WORDS.containsMatchIn(t)) hit += 0; if (SECOND_WORDS.containsMatchIn(t)) hit += 1
    return hit.singleOrNull()?.let { answer(s, a.key, it) } }

  // ---- words

  private val CHOICE = Regex("\\{([^{}|]*)\\|([^{}|]*)\\}")
  /** A line or fact with the names filled in and the English or Slovak words chosen. */
  fun fill(text: String, s: State, lang: String): String {
    var out = CHOICE.replace(text) { if (lang == "sk") it.groupValues[2] else it.groupValues[1] }
    for (t in DaysStory.THREADS) { val a = t.ask ?: continue; val i = s.answers[a.key] ?: auto(s.seed, a.key); val name = a.options[i].of(lang)
      out = out.replace("{${a.key}}", if (a.key == "tune" || a.key == "word") name.lowercase() else name) }
    return out.replaceFirstChar { it.uppercase() } }
  fun line(s: State, b: Beat, lang: String) = fill(b.line.of(lang), s, lang)
  fun question(a: Ask, lang: String) = a.q.of(lang) to a.options.map { it.of(lang) }

  /** What he is quietly busy with when nothing new happened: the newest thread's latest scene (the corner light he just
   *  watches, never its first appearance again), or, once it is finished, what it left him. */
  fun doing(s: State): String? { val last = s.log.lastOrNull()?.let(::beat) ?: return null
    val t = threadOf(last); return if (finished(t, s) || t.id == "light") t.rest else last.scene }

  // ---- what the model may hear

  enum class Mode { ASKED, CROSS, BRING, ANSWERED }
  /** What the phone knows of the message: whether it asks what he has been up to, or is a hello; what else it is. */
  data class Talk(val asked: Boolean, val greeting: Boolean, val careful: Boolean, val sad: Boolean, val detail: Boolean, val sore: String, val file: Boolean, val words: Int, val offer: Boolean, val answered: Boolean = false)

  private val ASKED = Regex("what(?: s| ve| have| has)? (?:you|u)(?: ve)? been (?:up to|doing)|what (?:are|r) (?:you|u) (?:up to|doing)|what s new|what is new|anything new|what did (?:you|u) (?:do|get up to)|how (?:s|was|is) (?:your|ur) (?:day|week|weekend|evening)|what (?:you|u) been up to|\\bwyd\\b" +
    "|\\bco (?:\\p{L}+ ){0,3}?(?:robis|robil[a]?|delas|delal[a]?)\\b|\\bco (?:je |mas )?nove(?:ho)?\\b|\\bako (?:si sa mal|si sa dnes mal|ti bolo|bolo v krabicke)\\b")
  private val HELLO = Regex("^(?:hi|hey|hello|hiya|heya|yo|morning|evening|good (?:morning|evening|afternoon|night)|ahoj|ahojky|cau|cauko|dobre rano|dobry vecer|dobry den|nazdar|servus|zdravim|zdravicko)\\b|\\bhow are (?:you|u)\\b|\\bhow s it going\\b|\\bako sa mas\\b|\\bjak se mas\\b")
  /** They ask what he has been doing. */
  fun asked(text: String) = ASKED.containsMatchIn(plain(text).replace(Regex("\\bpip\\b"), "").replace(Regex("\\s+"), " "))
  fun greeting(text: String) = HELLO.containsMatchIn(plain(text))

  /** Whether his days go into this message's phone block, and how. [start]: when this conversation began. */
  fun mode(s: State, t: Talk, now: ZonedDateTime, start: Long): Mode? {
    if (s.log.isEmpty() || t.careful || t.sad) return null
    if (t.answered) return Mode.ANSWERED
    if (t.asked) return if (t.sore == "cross") Mode.CROSS else Mode.ASKED
    if (!t.greeting || t.offer || t.detail || t.file || t.sore.isNotEmpty() || t.words > BRING_WORDS) return null
    // only fresh news (a step from today), at most every two and a half days, once per conversation
    val n = ms(now); if (s.newOn != dayOf(now).toString() || s.log.size <= s.toldN || s.toldAt > 0 && s.toldAt >= start || n - s.toldAt < BRING_GAP) return null
    return Mode.BRING }
  /** He brought it up (or was asked): nothing again until something new happens, and not soon. */
  fun said(s: State, now: ZonedDateTime) = s.copy(toldAt = ms(now), toldN = s.log.size)

  /** The line for the phone block: the two newest steps, what he has from finished threads, and how to use it. Facts come
   *  from here only; the model is told to add nothing. */
  fun told(s: State, lang: String, mode: Mode, now: ZonedDateTime): String {
    val today = dayOf(now).toString() == s.newOn
    val steps = s.log.takeLast(2).mapNotNull(::beat).map { fill(it.fact, s, lang) }
    val newest = steps.lastOrNull() ?: return ""
    // a hello carries only the newest; a question about his days gets the one before and one thing he has from before
    val full = mode == Mode.ASKED || mode == Mode.CROSS
    val before = if (full && steps.size > 1) " Before that: ${steps[0]}" else ""
    val kept = DaysStory.THREADS.filter { finished(it, s) && it.beats.none { b -> b.id in s.log.takeLast(2) } }.sortedBy { t -> s.log.indexOfLast { it.startsWith(t.id + "-") } }.takeLast(1).map { fill(it.keep, s, lang) }
    val has = if (!full || kept.isEmpty()) "" else " From before: " + kept.joinToString(" ")
    // the asking step already says what he wondered; otherwise the question itself
    val ask = if (mode != Mode.ASKED) "" else openAsk(s)?.let { a -> val (q, o) = question(a, lang)
      if (beat(s.log.last())?.ask?.key == a.key) " If they don't answer, he chooses." else " He asked: $q (${o.joinToString(" or ")}); if they don't answer, he chooses." } ?: ""
    val chosen = if (mode == Mode.ANSWERED) s.answers.entries.lastOrNull { it.key in s.chosen }?.let { (k, v) -> DaysStory.THREADS.mapNotNull { it.ask }.first { it.key == k }.let { a -> " They just chose ${a.options[v].of(lang)} for his question (${a.q.of("en")}); it really decides what happens next." } } ?: "" else ""
    val how = when (mode) {
      Mode.ASKED -> "They asked what you've been up to: tell them from this, a sentence or two in your own way, then turn back to them."
      Mode.CROSS -> "They asked what you've been up to, but you're cross with them: a few short words, no chatter."
      Mode.BRING -> "Them first: greet or answer them; then, if it fits, half a sentence about the newest one, and end on them. No question about it."
      Mode.ANSWERED -> "Be glad of their choice in a few words." }
    // a line or two at most: what he has from before goes first, then the step before, until it fits
    fun line(b: String, h: String) = " Your days in your box (made up; the phone's record, add nothing). ${if (today) "Today" else "Lately"}: $newest$b$h$ask$chosen $how"
    return listOf(line(before, has), line(before, ""), line("", "")).firstOrNull { it.length <= MAX_LINE } ?: line("", "") }
  const val MAX_LINE = 440

  // ---- kept on the phone

  fun write(s: State): String = JSONObject().put("seed", s.seed).put("log", JSONArray(s.log)).put("shown", s.shown).put("days", s.days).put("lastDay", s.lastDay ?: "").put("dayAt", s.dayAt).put("lastOpen", s.lastOpen)
    .put("quiet", s.quiet).put("answers", JSONObject(s.answers as Map<*, *>)).put("chosen", JSONArray(s.chosen.toList())).put("toldAt", s.toldAt).put("toldN", s.toldN).put("newOn", s.newOn ?: "").toString()
  fun read(json: String?): State? = runCatching { val o = JSONObject(json!!); fun arr(k: String) = o.getJSONArray(k).let { a -> List(a.length()) { a.getString(it) } }
    State(o.getLong("seed"), arr("log").filter { it in all }, o.getInt("shown"), o.getInt("days"), o.getString("lastDay").ifEmpty { null }, o.getLong("dayAt"), o.getLong("lastOpen"), o.getInt("quiet"),
      o.getJSONObject("answers").let { a -> a.keys().asSequence().associateWith { a.getInt(it) } }, arr("chosen").toSet(), o.getLong("toldAt"), o.getInt("toldN"), o.getString("newOn").ifEmpty { null })
      .let { it.copy(shown = it.shown.coerceIn(0, it.log.size)) } }.getOrNull()
  /** Forgotten: a new seed, and he starts again from the light in his corner. */
  fun forget(seed: Long) = State(seed)
}
