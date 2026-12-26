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
      try {
        service.start(); artThisTurn = null
        if (Minds.days == 0) { Minds.explainTrial(); return@launch }
        if (Minds.limited) { Brain.jot("That's my thinking allowance for now. My reminders and your saved things are still here."); return@launch }
        var messages = history(); messages.put(block("user", JSONArray().put(text(text))))
        repeat(6) {
          Brain.mood = Mood.THINK
          val id = "own-" + Seal.id(); var said = ""
          val calls = service.think(messages, Drawing.tier(text)) { partial ->
            said = partial; val i = Brain.log.indexOfFirst { it.id == id }; val m = Msg(id, false, partial, card = artThisTurn)
            if (i < 0) Brain.log.add(m) else Brain.log[i] = m
            Brain.shown = id; Brain.words = 9999
          }
          Store.save(Brain.log)
          val content = JSONArray(); if (said.isNotBlank()) content.put(text(said)); calls.forEach { content.put(it) }
          if (content.length() == 0) throw ThinkingService.Failure("provider_stream")
          messages.put(block("assistant", content))
          if (calls.isEmpty()) { historyFile.writeText(messages.toString()); service.refresh(); return@launch }
          val results = JSONArray()
          calls.forEach { call ->
            val result = try { execute(call) } catch (e: CancellationException) { throw e } catch (_: Exception) { "The phone couldn't do that. Nothing was changed." }
            results.put(JSONObject().put("type", "tool_result").put("id", call.getString("id")).put("content", result))
          }
          messages.put(block("user", results)); historyFile.writeText(messages.toString())
          if (messages.length() > 32) messages = JSONArray((messages.length() - 24 until messages.length()).map { messages.getJSONObject(it) })
        }
        Brain.jot("That got a little tangled. Shall we try one thing at a time?")
      } catch (e: CancellationException) { throw e } catch (e: Exception) {
        val reason = (e as? ThinkingService.Failure)?.reason
        android.util.Log.w("PipThinking", reason ?: e.javaClass.simpleName)
        when (reason) {
          "trial_over" -> { Minds.serverDays = 0; Minds.explainTrial() }
          "limit_reached", "global_limit" -> { Minds.fraction = 0f; Brain.jot("I've used my thinking allowance for now. Your reminders and saved things still work. Try again later.") }
          "input_too_large" -> Brain.jot("That is too much for me at once. Could we try a smaller piece?")
          else -> Brain.jot("I couldn't get an answer. Your words are still here. Try again when we're online.")
        }
      } finally { gate.unlock(); Brain.mood = Mood.IDLE; Brain.rest() }
    }
    jobs += job; job.invokeOnCompletion { jobs -= job }; job.start()
  }
  /** Strict allowlist: send/pay/post/delete and generic phone actions cannot bypass a held card. Not offered until that native integration exists. */
  private suspend fun execute(call: JSONObject): String {
    val a = call.getJSONObject("arguments"); val keys = a.keys().asSequence().toSet()
    return when (call.getString("name")) {
      "phone" -> phone(a)
      "web" -> try { Web.act(a) } catch (e: Web.WebFailure) { Web.said(e) }
      "card" -> {
        require(keys == setOf("kind", "title", "art") && a.getString("kind") == "drawing")
        val title = a.getString("title").also { require(it.isNotBlank() && it.length <= 120) }
        val art = a.getJSONArray("art"); val bits = Drawing.encode(List(art.length()) { art.getString(it) })
        val raw = JSONObject().put("kind", "drawing").put("layout", "note").put("title", title).put("art", bits).put("actions", JSONArray())
        artThisTurn = CardData(raw)
        Brain.take("own-art-" + Seal.id(), JSONObject().put("k", "card").put("card", raw))
        "The drawing is on this phone's lights. No image file was made."
      }
      "remember" -> { require(keys == setOf("note")); val note = a.getString("note").also { require(it.isNotBlank() && it.length <= 2000) }; if (note !in Minds.notes) Minds.notes.add(note); Minds.saveNotes(); "Saved on this phone." }
      "remind" -> { require(keys == setOf("when", "text")); val words = a.getString("text").also { require(it.isNotBlank() && it.length <= 2000) }; val at = java.time.OffsetDateTime.parse(a.getString("when")).toInstant().toEpochMilli(); require(at > System.currentTimeMillis()); Bells.set(Bell(Seal.id(), at, words, false, true, "none")); "Reminder set on this phone." }
      else -> "That action is unavailable. Nothing was sent, paid, posted or deleted."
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
      if (!agreed) { val i = Brain.log.indexOfFirst { it.id == id }; if (i >= 0) { Brain.log[i] = Brain.log[i].copy(done = "Not now"); Store.save(Brain.log) }; return "The person did not agree. Nothing happened." }
      body.put("approval", title)
    }
    if (!Minds.isOwn || Hands.halted) return "Stopped. Nothing happened."
    val did = Hands.local(body)
    return JSONObject().put("ok", did.ok).put("text", did.text).put("data", did.data).toString()
  }
  suspend fun forget() {
    cancel(); gate.lock()
    try {
      service.deleteAccount(); Store.ownAccount = null; Minds.notes.clear(); Minds.saveNotes(); historyFile.delete()
      Store.prefs.edit().remove("trialStart").remove("mindWay").remove("welcomeDone").remove("metAt").remove("welcomeWants").apply()
      Minds.isOwn = false; Brain.log.clear(); Store.save(Brain.log); Brain.shown = null; Brain.call(""); Heart.wipe()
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
  val label get() = if (isOwn) "Just Pip, $days ${if (days == 1) "day" else "days"} left" else if (Brain.paired) "${Store.prefs.getString("agentKind", "Your agent")} on ${Brain.host}" else "Not connected"
  fun load() { isOwn = BuildConfig.OWN_MIND && Store.prefs.getString("mindWay", "agent") == "own"; serverDays = Store.prefs.getInt("serverDays", 7); fraction = Store.prefs.getFloat("fairUse", 1f); notes.clear(); val a = JSONArray(Store.prefs.getString("mindNotes", "[]")); repeat(a.length()) { notes.add(a.getString(it)) }; Welcome.load() }
  fun startOwn() { check(BuildConfig.OWN_MIND); OwnMind.cancel(); Link.close(); isOwn = true; Store.prefs.edit().putString("mindWay", "own").apply(); if (!Store.prefs.contains("trialStart")) Store.prefs.edit().putLong("trialStart", System.currentTimeMillis()).apply(); Brain.paired = true; Brain.own = true; Brain.aside.addAll(Brain.log.filter { it.open }.map { it.id }); Brain.rest() }
  fun startAgent() { check(Store.device != null); OwnMind.cancel(); isOwn = false; Store.prefs.edit().putString("mindWay", "agent").apply(); Brain.paired = true; Brain.aside.addAll(Brain.log.filter { it.open }.map { it.id }); Link.open(); Brain.rest() }
  fun saveNotes() { Store.prefs.edit().putString("mindNotes", JSONArray(notes).toString()).apply() }
  fun explainTrial() { if (!Store.prefs.getBoolean("trialExplained", false)) { Store.prefs.edit().putBoolean("trialExplained", true).apply(); Brain.jot("My free days are over, but I'm still here. To think, I need a plan or your own agent.") } }
}