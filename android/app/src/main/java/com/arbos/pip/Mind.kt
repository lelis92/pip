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
  private var artThisTurn: CardData? = null
  private val jobs = mutableSetOf<Job>()
  private val approvals = mutableMapOf<String, CompletableDeferred<Boolean>>()
  fun waiting(id: String) = id in approvals
  fun confirm(id: String, style: String) { approvals[id]?.complete(style == "hold") }
  fun cancel() { approvals.values.toList().forEach { it.complete(false) }; jobs.toList().forEach { it.cancel() } }

  private val historyFile get() = java.io.File(Store.app.filesDir, "own-history.json")
  private fun history() = runCatching { JSONArray(historyFile.readText()) }.getOrElse { JSONArray() }
  private fun block(role: String, content: JSONArray) = JSONObject().put("role", role).put("content", content)
  private fun text(t: String) = JSONObject().put("type", "text").put("text", t)
  override fun answer(ref: String, value: Any) { /* Generic remote actions are not offered and cannot execute. */ }
  override fun tell(text: String) {
    val job = Brain.scope.launch(start = CoroutineStart.LAZY) {
      gate.lock()
      // Marks a turn in progress. If the app is closed before it ends, Pip says so next time instead of leaving silence.
      Store.prefs.edit().putBoolean("ownPending", true).apply()
      try {
        service.start(); artThisTurn = null
        if (Minds.plan == "trial" && Minds.days == 0) { Minds.explainTrial(); return@launch }
        if (Minds.limited) { Brain.jot("That's my thinking allowance for now. My reminders and your saved things are still here."); return@launch }
        val rules = Rules.shared
        // The answer language and the careful topics are decided here, in code, not left to the model.
        Minds.lang = rules.language(text, Minds.lang ?: rules.startLanguage()); Store.prefs.edit().putString("mindLang", Minds.lang).apply()
        val messages = history()
        val tier = if (Drawing.tier(text) == "hard" || rules.careful(text, lastSaid(messages))) "hard" else "everyday"
        messages.put(block("user", JSONArray().put(text(text)).put(text(rules.phoneBlock(java.time.ZonedDateTime.now(), Minds.lang!!, rules.how(text))))))
        val done = mutableListOf<Pair<String, Boolean>>()
        var shown = round(messages, tier, done) ?: return@launch
        // A reply may not claim what the phone didn't do this turn; the model gets one chance to put it right.
        // So may a reply in another language than theirs, which the phone can tell.
        val wrong = rules.wrongClaims(shown, done.filter { it.second }.map { it.first }.toSet()) + (if (rules.offLanguage(shown, Minds.lang!!)) setOf("language") else emptySet())
        if (wrong.isNotEmpty()) {
          messages.put(block("user", JSONArray().put(text("<phone>" + rules.recheck(wrong, Minds.lang!!) + " " + rules.phoneBlock(java.time.ZonedDateTime.now(), Minds.lang!!).removePrefix("<phone>")))))
          round(messages, tier, done)?.takeIf { it.isNotBlank() }?.let { shown = it }
        }
        val id = "own-" + Seal.id(); Brain.log.add(Msg(id, false, shown, card = artThisTurn)); Brain.shown = id; Brain.words = 9999; Store.save(Brain.log)
        historyFile.writeText((if (messages.length() > 32) trimHistory(messages, 24) ?: messages else messages).toString()); service.refresh()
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
      } finally { Store.prefs.edit().remove("ownPending").apply(); gate.unlock(); Brain.mood = Mood.IDLE; Brain.rest() }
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
      val (said, calls) = service.think(messages, tier)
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
      messages.put(block("user", results)); historyFile.writeText(messages.toString())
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
      "remember" -> { require("note" in keys && keys.all { it in setOf("note", "replaces") }); val note = a.getString("note").also { require(it.isNotBlank() && it.length <= 2000) }
        Minds.remember(note, a.optString("replaces").takeIf { "replaces" in keys }) to true }
      "remind" -> { require(keys == setOf("when", "text")); val words = a.getString("text").also { require(it.isNotBlank() && it.length <= 2000) }; val at = java.time.OffsetDateTime.parse(a.getString("when")).toInstant().toEpochMilli(); require(at > System.currentTimeMillis()); Bells.set(Bell(Seal.id(), at, words, false, true, "none")); "Reminder set on this phone." to true }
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
      service.deleteAccount(); Store.ownAccount = null; Minds.notes.clear(); Minds.saveNotes(); historyFile.delete()
      Store.prefs.edit().remove("trialStart").remove("plan").remove("mindLang").remove("ownPending").remove("serverDays").remove("fairUse").remove("trialExplained").remove("trialTomorrowSeen").apply()
      Brain.log.clear(); Store.save(Brain.log); Brain.shown = null
      if (Store.device != null) { Minds.startAgent(); Store.dropOwnChat(); return }
      Store.dropOwnChat()
      Store.prefs.edit().remove("mindWay").remove("welcomeDone").remove("metAt").remove("welcomeWants").apply()
      Minds.isOwn = false; Brain.call(""); Heart.wipe()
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
  /** trial, tester, paid or inactive, as the service last said. Only a trial counts days. */
  var plan by mutableStateOf("trial")
  /** The language Pip last answered in, so a short "ok" keeps it. */
  var lang: String? = null
  val label get() = if (isOwn && plan != "trial") "Just Pip" else if (isOwn) "Just Pip, $days ${if (days == 1) "day" else "days"} left" else if (Brain.paired) "${Store.prefs.getString("agentKind", "Your agent")} on ${Brain.host}" else "Not connected"
  fun load() { isOwn = BuildConfig.OWN_MIND && Store.prefs.getString("mindWay", "agent") == "own"; serverDays = Store.prefs.getInt("serverDays", 7); fraction = Store.prefs.getFloat("fairUse", 1f); plan = Store.prefs.getString("plan", "trial")!!; lang = Store.prefs.getString("mindLang", null)
    // The app was closed while Pip was thinking: say so, rather than leave their message unanswered.
    if (isOwn && Store.prefs.getBoolean("ownPending", false)) { Store.prefs.edit().remove("ownPending").apply(); Brain.jot(Rules.shared.fallback(lang ?: Rules.shared.startLanguage(), "lost")) }
    notes.clear(); val a = JSONArray(Store.prefs.getString("mindNotes", "[]")); repeat(a.length()) { notes.add(a.getString(it)) }; Welcome.load() }
  /** Just Pip thinks from now on. The agent's chat and connection wait as they are; what it sends meanwhile waits at the relay. */
  fun startOwn() { check(BuildConfig.OWN_MIND); OwnMind.cancel(); Link.close(); if (!isOwn) Brain.swapChat(true); isOwn = true; if (!Store.prefs.contains("trialStart")) Store.prefs.edit().putLong("trialStart", System.currentTimeMillis()).apply(); Brain.paired = true; Brain.own = true; Brain.aside.addAll(Brain.log.filter { it.open }.map { it.id })
    if (Brain.log.isEmpty() && Store.device != null) Brain.jot("Here I am, thinking on my own. Your agent's chat waits for you in How I think."); Brain.rest() }
  /** Back to the agent with the saved connection: its chat comes back, then whatever it sent meanwhile. No new link. */
  fun startAgent() { check(Store.device != null); OwnMind.cancel(); if (isOwn) Brain.swapChat(false); isOwn = false; Brain.own = Store.prefs.getBoolean("own", true); Brain.paired = true; Brain.aside.addAll(Brain.log.filter { it.open }.map { it.id }); Link.open(); Bells.sync(); Brain.rest() }
  fun saveNotes() { Store.prefs.edit().putString("mindNotes", JSONArray(notes).toString()).apply() }
  /** A new note; one it replaces (same words, ignoring case and spaces) goes, so an old preference can't come back. */
  fun remember(note: String, replaces: String?): String {
    val old = replaces?.trim().orEmpty(); var gone = false
    if (old.isNotEmpty()) gone = notes.removeAll { it.trim().equals(old, ignoreCase = true) }
    if (note !in notes) notes.add(note); saveNotes()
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
