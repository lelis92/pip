package com.arbos.pip

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import org.json.*

/** Each way owns transport, never the chat or the face. */
interface Mind { fun tell(text: String); fun answer(ref: String, value: Any) }
object AgentMind : Mind {
  override fun tell(text: String) { Link.send(JSONObject().put("k", "say").put("text", text)) }
  override fun answer(ref: String, value: Any) { Link.send(JSONObject().put("k", "answer").put("ref", ref).put("value", value)) }
  fun meet() { Link.send(JSONObject().put("k", "met").put("name", Brain.you).put("wants", JSONArray(Meet.wants)).put("spoke", false)) }
}
/** Conversation and tools stay on the phone; the Worker only lends thinking. */
object OwnMind : Mind {
  val service = ThinkingService()
  private val gate = kotlinx.coroutines.sync.Mutex()
  private var artThisTurn: CardData? = null; private var feltThisTurn: String? = null
  /** What the person said this turn, so a note's day comes from their own words; and the words after the feeling ([[sad, unkind]]). */
  private var saidThisTurn = ""; private val marksThisTurn = mutableListOf<String>()
  private val jobs = mutableSetOf<Job>()
  private val approvals = mutableMapOf<String, CompletableDeferred<Boolean>>()
  fun waiting(id: String) = id in approvals
  fun confirm(id: String, style: String) { approvals[id]?.complete(style == "hold") }
  fun cancel() { approvals.values.toList().forEach { it.complete(false) }; jobs.toList().forEach { it.cancel() } }

  private val historyFile get() = java.io.File(Store.app.filesDir, "own-history.json")
  private fun history() = runCatching { forgetWeb(JSONArray(historyFile.readText())) }.getOrElse { JSONArray() }
  /** Persist a scrubbed COPY at every checkpoint, not just at the end; the in-memory turn still needs the passages. */
  fun diskHistory(messages: JSONArray) = Eyes.rules.settle(forgetWeb(JSONArray(messages.toString())), null) // never picture data on disk
  private fun keepHistory(messages: JSONArray) { val to = historyFile; val tmp = java.io.File(to.parentFile, "own-history.tmp")
    tmp.writeText(diskHistory(messages).toString()); check(tmp.renameTo(to)) }
  /** Also remove results left by an interrupted older build, without needing a network request. */
  fun scrubHistory() { if (historyFile.exists()) keepHistory(history()) }
  private fun block(role: String, content: JSONArray) = JSONObject().put("role", role).put("content", content)
  private fun text(t: String) = JSONObject().put("type", "text").put("text", t)
  override fun answer(ref: String, value: Any) { /* Generic remote actions are not offered and cannot execute. */ }
  /** Runs [block] only while no conversation turn is under way, and holds the next one back until it ends; null if one was. */
  suspend fun <T> alone(block: suspend () -> T): T? { if (!gate.tryLock()) return null; try { return block() } finally { gate.unlock() } }
  /** What Pip wrote first goes into the history too, so a plain "yes, do that" afterwards makes sense. Call it inside [alone]. */
  fun wroteFirst(words: String, at: java.time.ZonedDateTime, why: String = "nobody asked; you looked in and wrote first") { val m = history()
    m.put(block("user", JSONArray().put(text("<phone>${at.format(java.time.format.DateTimeFormatter.ofPattern("EEEE HH:mm", java.util.Locale.ENGLISH))}: $why.</phone>")))).put(block("assistant", JSONArray().put(text(words))))
    keepHistory(if (m.length() > 32) trimHistory(m, 24) ?: m else m) }
  /**
   * Search results may be kept only as long as an answer needs them (Brave's terms), and pages are not ours to keep either:
   * after a turn, every web result in the history becomes a short note. The answer and the links it used stay.
   */
  fun forgetWeb(messages: JSONArray): JSONArray { val web = mutableSetOf<String>()
    for (i in 0 until messages.length()) { val c = messages.getJSONObject(i).getJSONArray("content"); for (j in 0 until c.length()) c.getJSONObject(j).let { if (it.optString("type") == "tool_call" && it.optString("name") == "web") web += it.getString("id") } }
    for (i in 0 until messages.length()) { val c = messages.getJSONObject(i).getJSONArray("content"); for (j in 0 until c.length()) c.getJSONObject(j).let { if (it.optString("type") == "tool_result" && it.optString("id") in web) it.put("content", Web.cleared(it.optString("content"))) } }
    return messages }
  /**
   * A finished turn keeps his question, his answer and one line from the phone saying the answer came from the web. The emptied
   * search itself goes: seeing it later made him doubt and take back good answers. A failed search stays, with its reason.
   */
  internal fun settleWeb(messages: JSONArray): JSONArray { forgetWeb(messages)
    val all = List(messages.length()) { messages.getJSONObject(it) }
    fun parts(m: JSONObject) = m.getJSONArray("content").let { c -> List(c.length()) { c.getJSONObject(it) } }
    fun calls(m: JSONObject) = parts(m).filter { it.optString("type") == "tool_call" }
    val last = all.indexOfLast { it.getString("role") == "assistant" && calls(it).isEmpty() }
    val gone = all.take(maxOf(last, 0)).flatMap(::parts).filter { it.optString("type") == "tool_result" && it.optString("content") == Web.FORGOTTEN }.map { it.getString("id") }.toSet()
    if (gone.isEmpty()) return messages
    val out = mutableListOf<JSONObject>(); var question: JSONObject? = null
    for (m in all) { val p = parts(m); val c = calls(m)
      if (c.any { it.optString("id") in gone }) question?.getJSONArray("content")?.let { q -> if ((0 until q.length()).none { q.getJSONObject(it).optString("text") == Web.LOOKED }) q.put(text(Web.LOOKED)) }
      // "let me look" beside a lone search was never shown, so it goes with it
      val keep = if (c.isNotEmpty() && c.all { it.optString("id") in gone }) emptyList() else p.filterNot { it.optString("id") in gone }
      if (keep.isEmpty()) continue
      // two of the same side in a row become one message, as the service expects
      val before = out.lastOrNull(); if (before != null && before.getString("role") == m.getString("role")) keep.forEach { before.getJSONArray("content").put(it) } else out += block(m.getString("role"), JSONArray(keep))
      if (m.getString("role") == "user" && keep.any { it.optString("type") == "text" }) question = out.last() }
    return JSONArray(out) }
  override fun tell(text: String) = tell(text, null)
  /** [held]: a photo, PDF or text file they chose to send with these words (Eyes). */
  fun tell(text: String, held: Held?) {
    val job = Brain.scope.launch(start = CoroutineStart.LAZY) {
      gate.lock(); var answer: Msg? = null; var dim = false
      // Marks a turn in progress. If the app is closed before it ends, Pip says so next time instead of leaving silence.
      Store.prefs.edit().putBoolean("ownPending", true).apply()
      try {
        service.start(); artThisTurn = null; feltThisTurn = null; saidThisTurn = text; marksThisTurn.clear()
        if (Minds.plan == "trial" && Minds.days == 0) { Minds.explainTrial(); return@launch }
        if (Minds.limited) { Brain.jot("That's my thinking allowance for now. My reminders and your saved things are still here."); return@launch }
        val rules = Rules.shared
        // The answer language and the careful topics are decided here, in code, not left to the model.
        Minds.lang = rules.language(text, Minds.lang ?: rules.startLanguage()); Store.prefs.edit().putString("mindLang", Minds.lang).apply(); Lists.turn(text)
        val messages = forgetWeb(history()); Web.turn.clear()
        // Eyes: what they showed, made ready on the phone. A refusal (locked, unreadable, not a kind Pip reads) is said plainly.
        val eyes = held?.let { h -> try { Eyes.ready(h, Minds.lang!!) } catch (e: Eyes.Refused) { Brain.jot(e.words); return@launch } }
        eyes?.told?.let { Brain.jot(it) }; if (eyes != null) Looking.start(held)
        val looked = eyes != null || Looking.recent(messages)
        val tier = if (Drawing.tier(text) == "hard" || rules.careful(text, lastSaid(messages)) || looked && Eyes.rules.risky(text)) "hard" else "everyday"
        // one thing he remembers, when the phone allows it now (Care.kt); never on a hard or busy message, and never while he is cross
        val nowZ = java.time.ZonedDateTime.now(); val careful = rules.careful(text, lastSaid(messages))
        // his own days (Days.kt): when they ask what he has been up to, or now and then on a hello; never beside a caring offer
        val start = Minds.care.conversation(Store.prefs.getLong("careTurn", 0), Store.prefs.getLong("careStart", 0), nowZ.toInstant().toEpochMilli())
        val talk = Days.Talk(Days.asked(text), Days.greeting(text), careful, rules.sad(text), rules.detail(text), Heart.soreNow, eyes != null, Regex("\\p{L}+").findAll(text).count(), offer = false, answered = Life.answeredLately())
        var dayMode = Days.mode(Life.days, talk, nowZ, start)
        val asked = Minds.careTurn(text, careful, rules.sad(text), rules.detail(text), Heart.soreNow == "cross", eyes != null, nowZ, quiet = dayMode != null && dayMode != Days.Mode.BRING)
        if (asked != null) dayMode = null
        val days = dayMode?.let { m -> Days.told(Life.days, Minds.lang!!, m, nowZ).also { Life.keepDays(Days.said(Life.days, nowZ)); if (m == Days.Mode.ANSWERED) Life.toldAnswer() } } ?: ""
        val phone = rules.phoneBlock(nowZ, Minds.lang!!, rules.how(text)).removeSuffix("</phone>") + OwnSelf.mood(Heart.feel, Brain.temper) + (asked?.let { " " + Minds.care.offer(it, Minds.meta[it]!!, nowZ) } ?: "") + days + Lists.index(text) + "</phone>"
        messages.put(block("user", JSONArray().apply { if (text.isNotBlank() || eyes == null) put(text(text)); eyes?.blocks?.forEach { put(it) }; put(text(if (eyes != null) eyes.note + " " + phone else phone)) }))
        val done = mutableListOf<Pair<String, Boolean>>()
        var shown = round(messages, tier, done) ?: return@launch
        // A reply may not claim what the phone didn't do this turn; the model gets one chance to put it right.
        // So may a reply in another language than theirs, which the phone can tell.
        // what Pip noted from a picture or file is kept instead of it, and never shown
        var seen: String? = null; Eyes.rules.split(shown).let { (words, s) -> shown = words; seen = s }
        // a real list change may be called noted or deleted; a list change that didn't happen may not be claimed (Lists.kt)
        val happened = done.filter { it.second }.map { it.first }.toSet(); val listed = Lists.recheck(shown, happened, Minds.lang!!)
        val wrong = rules.wrongClaims(shown, happened) - Lists.excused(shown, happened, rules::claims) + (if (rules.offLanguage(shown, Minds.lang!!)) setOf("language") else emptySet())
        // a photo never makes something safe: a reply that sounds so gets one chance to say it again
        val unsafe = looked && Eyes.rules.safeClaim(shown)
        if (wrong.isNotEmpty() || unsafe || listed != null) {
          val note = listOfNotNull(rules.recheck(wrong, Minds.lang!!).ifBlank { null }, listed, if (unsafe) Eyes.rules.recheck(rules.name(Minds.lang!!)) else null).joinToString(" ")
          messages.put(block("user", JSONArray().put(text("<phone>" + note + " " + rules.phoneBlock(java.time.ZonedDateTime.now(), Minds.lang!!).removePrefix("<phone>")))))
          round(messages, tier, done)?.takeIf { it.isNotBlank() }?.let { r -> Eyes.rules.split(r).let { (words, s) -> shown = words; if (seen == null) seen = s } }
        }
        // the pages he used become small links under the answer; their words are not kept
        val (said, links) = Web.sources(shown)
        val id = "own-" + Seal.id(); answer = Msg(id, false, said, card = artThisTurn, links = links.ifEmpty { null }, mood = feltThisTurn)
        // what the message did between them, and the kind of day: before he says it, so his face already carries it
        marksThisTurn.distinct().forEach { w -> if (w in Inner.DAYS) Heart.told(w) else Heart.between(w) }
        if (asked != null) Minds.asked(asked, Minds.care.mentioned(said, asked))
        // the picture goes back into his face now, which comes back already with the feeling of the answer
        if (Looking.lights != null || Life.reading) { dim = Looking.dim; Brain.tone = feltThisTurn ?: ""; Brain.toneAt = System.currentTimeMillis(); Brain.mood = Mood.IDLE }
        Looking.answered(); val kept = Lists.settle(Eyes.rules.settle(settleWeb(messages), seen)); keepHistory(if (kept.length() > 32) trimHistory(kept, 24) ?: kept else kept); service.refresh()
      } catch (e: CancellationException) { throw e } catch (e: Exception) {
        val reason = (e as? ThinkingService.Failure)?.reason
        android.util.Log.w("PipThinking", reason ?: e.javaClass.simpleName)
        when (reason) {
          "trial_over" -> { Minds.serverDays = 0; Minds.explainTrial() }
          "limit_reached" -> { Minds.fraction = 0f; Brain.jot("I've used my thinking allowance for today. Your reminders and saved things still work. Try again tomorrow.") }
          "global_limit" -> Brain.jot("Today's thinking is used up for everyone. Your reminders and saved things still work. Try again tomorrow.")
          "input_too_large" -> Brain.jot("That is too much for me at once. Could we try a smaller piece?")
          "busy", "provider_busy" -> Brain.jot("Lots going on at my end. Give me a minute, then try again.")
          "blocked" -> Brain.jot("I can't answer that one, so nothing happened. Could you say it another way?")
          null -> if (e is java.io.IOException) Brain.jot("I can't reach the internet just now. Your words are still here. Try again when we're online.") else Brain.jot("Something went wrong on my side. Your words are still here. Please try again.")
          else -> Brain.jot("My thinking place isn't answering just now. Your words are still here. Try again a bit later.")
        }
      } finally { Looking.stop(); ListMoment.answered()
        // he says it once his face is back from what he looked at, or from the list he changed
        if (answer != null && Looking.lights != null) runCatching { withContext(NonCancellable) { Looking.away() } }
        if (answer != null && ListMoment.frame != null) runCatching { withContext(NonCancellable) { ListMoment.away() } }
        Store.prefs.edit().remove("ownPending").apply(); gate.unlock(); Brain.mood = Mood.IDLE; Brain.rest()
        // Said aloud, like everything he says: syllable by syllable, with the face of how it feels.
        answer?.let(Brain::wrote)
        // too dark or flat to make out: he shrugs once he has said so
        if (dim) Brain.scope.launch { delay(300); withTimeoutOrNull(60_000) { while (Brain.mood == Mood.SPEAK || Brain.shown == answer?.id && Brain.words < 9999) delay(200) }; delay(500); Brain.feel(Mood.SHRUG, 2200, Brain.status) } }
    }
    jobs += job; job.invokeOnCompletion { jobs -= job }; job.start()
  }
  /**
   * One round of thinking: think, run the tools, think again, at most six times. Returns what the person sees, or null
   * after a tangle. Text written alongside a tool call is held back, so nothing is called done before the phone's result:
   * only the words after the result are shown, or the held words if every tool worked.
   */
  private suspend fun round(messages: JSONArray, tier: String, done: MutableList<Pair<String, Boolean>>): String? {
    val held = mutableListOf<String>(); val before = done.size
    repeat(6) { step ->
      Brain.mood = Mood.THINK
      val (raw, calls) = service.think(messages, tier); val (felt, said) = OwnSelf.split(raw); if (felt != null) feltThisTurn = felt; marksThisTurn += feelings.marks(raw)
      val content = JSONArray(); if (said.isNotBlank()) content.put(text(said)); calls.forEach { content.put(it) }
      if (content.length() == 0 && step == 0) throw ThinkingService.Failure("provider_stream")
      // Nothing more to say after the tools is fine: the held words, or the plain fallback, are what they see, and what the chat keeps.
      val final = calls.isEmpty()
      val shown = if (final) Rules.shared.shown(said, held, done.drop(before).all { it.second }, Minds.lang ?: "en") else ""
      messages.put(block("assistant", if (content.length() == 0) JSONArray().put(text(shown)) else content))
      if (final) return shown
      if (said.isNotBlank()) held += said
      val results = JSONArray()
      calls.forEach { call ->
        val (result, ok) = try { execute(call) } catch (e: CancellationException) { throw e } catch (_: Exception) { "The phone couldn't do that. Nothing was changed." to false }
        done += call.optString("name") to ok
        if (ok && call.optString("name") == "phone" && call.optJSONObject("arguments")?.optString("act") in setOf("alarm", "timer", "calendar")) done += "phone:time" to true
        results.put(JSONObject().put("type", "tool_result").put("id", call.getString("id")).put("content", result))
      }
      messages.put(block("user", results)); keepHistory(messages)
    }
    Brain.jot("That got a little tangled. Shall we try one thing at a time?"); return null
  }
  /** Strict allowlist: send/pay/post/delete and generic phone actions cannot bypass a held card. Not offered until that native integration exists. */
  private suspend fun execute(call: JSONObject): Pair<String, Boolean> {
    val a = call.getJSONObject("arguments"); val keys = a.keys().asSequence().toSet()
    return when (call.getString("name")) {
      "phone" -> phone(a).let { it to (runCatching { JSONObject(it).getBoolean("ok") }.getOrDefault(false)) }
      "web" -> try { Web.act(a) to true } catch (e: Web.WebFailure) { Web.said(e) to false }
      "card" -> {
        require(keys == setOf("kind", "title", "art") && a.getString("kind") == "drawing")
        val title = a.getString("title").also { require(it.isNotBlank() && it.length <= 120) }
        val art = a.getJSONArray("art"); val bits = Drawing.encode(List(art.length()) { art.getString(it) })
        val raw = JSONObject().put("kind", "drawing").put("layout", "note").put("title", title).put("art", bits).put("actions", JSONArray())
        artThisTurn = CardData(raw)
        Brain.take("own-art-" + Seal.id(), JSONObject().put("k", "card").put("card", raw))
        "The drawing is on this phone's lights. No image file was made." to true
      }
      "remember" -> { require("note" in keys && keys.all { it in setOf("note", "replaces", "kind") }); val note = a.getString("note").also { require(it.isNotBlank() && it.length <= 2000) }
        Minds.remember(note, a.optString("replaces").takeIf { "replaces" in keys }, a.optString("kind").ifEmpty { null }, saidThisTurn) to true }
      "remind", "watch", "morning" -> Jobs.act(call.getString("name"), a)
      "lists", "track" -> Lists.act(call.getString("name"), a)
      else -> "That action is unavailable. Nothing was sent, paid, posted or deleted." to false
    }
  }
  private suspend fun phone(a: JSONObject): String {
    require(a.keys().asSequence().toSet() == setOf("act", "args"))
    val act = a.getString("act"); require(act in Hands.names)
    val args = JSONObject(a.getJSONObject("args").toString())
    val allowed = setOf("do", "name", "link", "query", "text", "at", "end", "place", "target", "direction", "stream", "minutes", "days", "level", "enter", "repeat", "kind", "state", "shuffle", "label") + CONNECTED
    require(args.keys().asSequence().all { it in allowed } && args.toString().length <= 24000)
    val body = JSONObject(args.toString()).put("act", act)
    // mail and Google Calendar show their own card with the exact content before anything goes out or changes
    val readOnly = act in setOf("battery", "apps", "abilities", "play") || (act to args.optString("do")) in setOf("screen" to "read", "music" to "now", "music" to "check", "music" to "known", "volume" to "get", "alarm" to "next", "calendar" to "list") || Connected.guarded(act, args)
    if (!readOnly) {
      val title = when (act) { "open" -> "Open this for you?"; "music" -> "Change the music?"; "volume" -> "Change the volume?"; "calendar" -> "Put this in your calendar?"; "alarm", "timer" -> "Set this on your phone?"; "screen" -> "Do this in the app?"; else -> "Do this on your phone?" }
      val labels = mapOf("do" to "What", "name" to "App", "link" to "Link", "query" to "Find", "text" to "Words", "at" to "When", "end" to "Until", "place" to "Where", "target" to "Button", "direction" to "Direction", "stream" to "Sound", "minutes" to "Minutes", "days" to "Days", "level" to "Level", "enter" to "Press enter", "repeat" to "Repeat")
      val words = args.keys().asSequence().toList().sorted().joinToString("\n") { "${labels[it] ?: it}: ${args.get(it)}" }
      val id = "own-phone-" + Seal.id(); val yes = CompletableDeferred<Boolean>(); approvals[id] = yes
      val card = JSONObject().put("kind", "question").put("layout", "note").put("title", title).put("body", words).put("actions", JSONArray().put(JSONArray(listOf("Do this", "hold"))).put(JSONArray(listOf("Not now", "no"))))
      Brain.take(id, JSONObject().put("k", "card").put("card", card))
      val agreed = try { withTimeoutOrNull(120_000) { yes.await() } == true } finally { approvals.remove(id) }
      if (!agreed) { val i = Brain.log.indexOfFirst { it.id == id }; if (i >= 0) { Brain.log[i] = Brain.log[i].copy(done = "Not now"); Store.save(Brain.log) }; return Rules.shared.declined }
      body.put("approval", title)
    }
    if (!Minds.isOwn || Hands.halted) return "Stopped. Nothing happened."
    val did = Hands.local(body)
    return JSONObject().put("ok", did.ok).put("text", did.text).put("data", did.data).toString()
  }
  /**
   * Forget everything Just Pip has: its online account, notes, chat and what it worked out. With an agent paired, that
   * agent's connection, chat and what waits for it are not touched: Pip goes back to it. Standing reminders stay.
   */
  suspend fun forget() {
    cancel(); gate.lock()
    try {
      // the service forgets the wake schedule and the phone's push address with the account
      Looks.forget(); Jobs.forget(); service.deleteAccount(); Store.ownAccount = null; Minds.notes.clear(); Minds.meta.clear(); Minds.saveNotes(); Minds.forgetCare(); historyFile.delete(); Lists.forget()
      Store.prefs.edit().remove("trialStart").remove("plan").remove("mindLang").remove("ownPending").remove("serverDays").remove("fairUse").remove("trialExplained").remove("trialTomorrowSeen").apply()
      Brain.log.clear(); Store.save(Brain.log); Brain.shown = null
      if (Store.device != null) { Minds.startAgent(); Store.dropOwnChat(); return }
      Store.dropOwnChat()
      // nobody else uses this phone's push address now: let Google forget it too
      if (BuildConfig.FCM_APP.isNotEmpty()) runCatching { com.google.firebase.messaging.FirebaseMessaging.getInstance().deleteToken() }; Link.token = null
      Store.prefs.edit().remove("mindWay").remove("welcomeDone").remove("metAt").remove("welcomeWants").apply()
      Minds.isOwn = false; Brain.call(""); Heart.wipe(); Life.forgetDays()
      listOf("files", "in", "out").forEach { Store.dir(it).deleteRecursively() }; Brain.paired = false; Welcome.route(""); Welcome.go(3); Brain.rest()
    } finally { gate.unlock() }
  }
}
/** The arguments mail and Google Calendar add to the phone tool. */
val CONNECTED = setOf("to", "cc", "subject", "body", "id", "account", "guests", "where", "zone", "calendar")
object Minds {
  var isOwn by mutableStateOf(false)
  val current: Mind get() = if (isOwn) OwnMind else AgentMind
  var serverDays by mutableIntStateOf(7)
  var fraction by mutableFloatStateOf(1f)
  val days get() = serverDays
  val limited get() = fraction <= 0f
  val notes = mutableStateListOf<String>()
  /** What goes with each note (Care.Meta): when it was said, its day, its kind, whether he asked. Kept beside the notes and removed with them. */
  val meta = mutableStateMapOf<String, Care.Meta>()
  val care by lazy { Care(Store.app.assets.open("feelings.json").bufferedReader().use { it.readText() }) }
  /** The notes as the model reads them: each with the phone's day and marks (Care.annotate). */
  fun memory(now: java.time.ZonedDateTime = java.time.ZonedDateTime.now()) = notes.joinToString("\n") { care.annotate(it, meta[it], now) }
  /** A note changed in What I remember keeps when it was said; its day is worked out again from the new words. */
  fun edit(i: Int, text: String) { if (i !in notes.indices) return; val old = notes[i]; notes[i] = text; meta.remove(old)?.let { meta[text] = care.edited(it, text, java.time.ZonedDateTime.now()) }; saveNotes() }
  /** The one thing he may ask about in this message, or null; offering it is counted at once (Care.pick). */
  fun careTurn(text: String, careful: Boolean, sad: Boolean, detail: Boolean, cross: Boolean, file: Boolean, now: java.time.ZonedDateTime, quiet: Boolean = false): String? { val p = Store.prefs; val t = now.toInstant().toEpochMilli()
    val start = care.conversation(p.getLong("careTurn", 0), p.getLong("careStart", 0), t); p.edit().putLong("careTurn", t).putLong("careStart", start).apply()
    // his own days take this message (they asked what he has been up to): no caring offer beside it
    if (quiet) return null
    val words = Regex("\\p{L}+").findAll(text).count()
    val n = care.pick(notes.mapNotNull { n -> meta[n]?.let { n to it } }, now, Care.Turn(careful, sad, detail, cross, words, file), start, p.getLong("careOffer", 0)) ?: return null
    meta[n] = meta[n]!!.let { it.copy(offers = it.offers + 1) }; p.edit().putLong("careOffer", t).apply(); saveNotes(); return n }
  /** He was offered [note]; if his reply took it up, it is never offered again. */
  fun asked(note: String, mentioned: Boolean) { if (mentioned) meta[note]?.let { meta[note] = it.copy(raised = System.currentTimeMillis()); saveNotes() } }
  fun forgetCare() { Store.prefs.edit().remove("careTurn").remove("careStart").remove("careOffer").remove("mindNoteMeta").apply() }
  /** trial, tester, paid or inactive, as the service last said. Only a trial counts days. */
  var plan by mutableStateOf("trial")
  /** The language Pip last answered in, so a short "ok" keeps it. */
  var lang: String? = null
  val label get() = if (isOwn && plan != "trial") "Just Pip" else if (isOwn) "Just Pip, $days ${if (days == 1) "day" else "days"} left" else if (Brain.paired) "${Store.prefs.getString("agentKind", "Your agent")} on ${Brain.host}" else "Not connected"
  fun load() { isOwn = BuildConfig.OWN_MIND && Store.prefs.getString("mindWay", "agent") == "own"; serverDays = Store.prefs.getInt("serverDays", 7); fraction = Store.prefs.getFloat("fairUse", 1f); plan = Store.prefs.getString("plan", "trial")!!; lang = Store.prefs.getString("mindLang", null)
    // The app was closed while Pip was thinking: say so, rather than leave their message unanswered.
    if (isOwn && Store.prefs.getBoolean("ownPending", false)) { Store.prefs.edit().remove("ownPending").apply(); Brain.jot(Rules.shared.fallback(lang ?: Rules.shared.startLanguage(), "lost")) }
    if (BuildConfig.OWN_MIND) OwnMind.scrubHistory()
    notes.clear(); val a = JSONArray(Store.prefs.getString("mindNotes", "[]")); repeat(a.length()) { notes.add(a.getString(it)) }
    meta.clear(); meta.putAll(Care.Meta.read(Store.prefs.getString("mindNoteMeta", null)).filterKeys { it in notes }); Welcome.load() }
  /** Just Pip thinks from now on. The agent's chat and connection wait as they are; what it sends meanwhile waits at the relay. */
  fun startOwn() { check(BuildConfig.OWN_MIND); OwnMind.cancel(); Link.close(); if (!isOwn) Brain.swapChat(true); isOwn = true; if (!Store.prefs.contains("trialStart")) Store.prefs.edit().putLong("trialStart", System.currentTimeMillis()).apply(); Brain.paired = true; Brain.own = true; Brain.aside.addAll(Brain.log.filter { it.open }.map { it.id })
    if (Brain.log.isEmpty() && Store.device != null) Brain.jot("Here I am, thinking on my own. Your agent's chat waits for you in How I think."); Brain.rest(); Looks.plan() }
  /** Back to the agent with the saved connection: its chat comes back, then whatever it sent meanwhile. No new link. */
  fun startAgent() { check(Store.device != null); Looks.stop(); OwnMind.cancel(); if (isOwn) Brain.swapChat(false); isOwn = false; Brain.own = Store.prefs.getBoolean("own", true); Brain.paired = true; Brain.aside.addAll(Brain.log.filter { it.open }.map { it.id }); Link.open(); Bells.sync(); Brain.rest() }
  fun saveNotes() { Store.prefs.edit().putString("mindNotes", JSONArray(notes).toString()).putString("mindNoteMeta", Care.Meta.write(meta, notes)).apply() }
  /** A new note; one it replaces (same words, ignoring case and spaces) goes, so an old preference can't come back. */
  fun remember(note: String, replaces: String?, kind: String? = null, said: String = ""): String {
    val old = replaces?.trim().orEmpty(); var gone = false
    if (old.isNotEmpty()) gone = notes.removeAll { it.trim().equals(old, ignoreCase = true) }
    if (note !in notes) notes.add(note); meta[note] = care.meta(note, kind, said, java.time.ZonedDateTime.now()); saveNotes()
    return if (old.isNotEmpty() && !gone) "Saved on this phone. No older note had exactly those words, so nothing else changed." else if (gone) "Saved on this phone, and the older note is gone." else "Saved on this phone."
  }
  fun explainTrial() { if (!Store.prefs.getBoolean("trialExplained", false)) { Store.prefs.edit().putBoolean("trialExplained", true).apply(); Brain.jot("My free days are over, but I'm still here. To think, I need a plan or your own agent.") } }
}

/** The person's previous words: the first text of the last user message that has one, not the phone's own note. */
fun lastSaid(messages: JSONArray): String {
  for (i in messages.length() - 1 downTo 0) {
    val m = messages.getJSONObject(i); if (m.getString("role") != "user") continue
    val c = m.getJSONArray("content"); val t = (0 until c.length()).map { c.getJSONObject(it) }.firstOrNull { it.getString("type") == "text" }?.getString("text")
    if (t != null && !t.startsWith("<phone>")) return t
  }
  return ""
}
/** The last [keep] messages at most, starting at something the person said (never at a tool result whose call was cut off), or null. */
fun trimHistory(messages: JSONArray, keep: Int): JSONArray? {
  for (i in maxOf(0, messages.length() - keep) until messages.length()) {
    val m = messages.getJSONObject(i); val c = m.getJSONArray("content")
    if (i > 0 && m.getString("role") == "user" && (0 until c.length()).any { c.getJSONObject(it).getString("type") == "text" }) return JSONArray((i until messages.length()).map { messages.getJSONObject(it) })
  }
  return null
}
