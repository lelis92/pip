package com.arbos.pip

import org.json.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * One service Pip can be connected to. Adding another (Outlook, Todoist...) means one more of these and one line in [Connected.all].
 * act() takes the same {do, ...} body from an agent and from Just Pip, and answers with what really happened.
 */
interface Connection {
  val id: String
  val title: String
  /** What Pip can do with it, in his own plain words, for the Connections page. */
  val can: String
  /** Asked for when connecting, the least that makes Only look work. More is asked for step by step, when first needed. */
  val look: List<String>
  /** A scope in plain words: "send mail". */
  fun what(scope: String): String
  suspend fun act(o: JSONObject): Did
}

/** The shared part: which account a request is for. */
abstract class GoogleConnection(protected val api: GoogleApi, protected val book: Book, protected val asker: Asker, protected val zone: () -> ZoneId) : Connection {
  protected val accounts get() = api.accounts
  protected fun mine() = accounts.of(id)
  protected fun notConnected(): Nothing = stop("$title isn't connected to me yet. If they'd like, they can connect it in Pip's Settings, under Connections. Don't ask them again in this chat.", "not_connected" to id)
  /** The account named in the request, the only one there is, or a question back. */
  protected fun pick(o: JSONObject, writing: Boolean): Linked { val all = mine(); if (all.isEmpty()) notConnected()
    val want = o.optString("account").trim()
    val a = if (want.isNotEmpty()) all.firstOrNull { it.email.equals(want, true) } ?: all.firstOrNull { it.email.contains(want, true) } ?: stop("There's no $title account \"$want\" connected. Connected: ${all.joinToString { it.email }}.", "choices" to JSONArray(all.map { it.email }))
      else if (all.size == 1 || !writing) all.first() else stop("Which account should I use: ${all.joinToString(" or ") { it.email }}? Ask them, then say it as account.", "choices" to JSONArray(all.map { it.email }))
    if (a.lost) stop("Google stopped letting me into ${a.email}. They can connect it again in Connections.", "lost" to true)
    if (writing && a.level != Level.DO) stop("They've set me to Only look for ${a.email}, so I didn't write anything. They can change that in Connections.", "look_only" to true)
    return a }
  /** For reading: one named account, or all of them. */
  protected fun reading(o: JSONObject): List<Linked> = if (o.optString("account").isNotBlank()) listOf(pick(o, false)) else mine().filter { !it.lost }.ifEmpty { if (mine().isEmpty()) notConnected() else stop("Google stopped letting me in. They can connect it again in Connections.", "lost" to true) }
  protected fun day(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone()).format(DateTimeFormatter.ofPattern("EEE d MMM HH:mm", Locale.ENGLISH))
  override suspend fun act(o: JSONObject): Did = try { run(o) } catch (s: Stop) { s.did }
  protected abstract suspend fun run(o: JSONObject): Did
}

/**
 * A mail Pip is about to write. The card, the yes and the sending all use this one object, so nothing can change in between.
 * reply: the Gmail id of the mail being answered; Gmail then threads it and sets the subject (Re: …), which the card shows.
 */
data class Mail(val from: String, val to: List<String>, val cc: List<String>, val subject: String, val body: String, val thread: String = "", val reply: String = "") {
  val digest get() = Book.digest("mail", "from" to from, "to" to to.joinToString(","), "cc" to cc.joinToString(","), "subject" to subject, "body" to body, "thread" to thread, "reply" to reply)
  /** The tool and the exact arguments that go to Gmail's MCP server: a reply to a mail, or a new mail. Plain text only, no signature, no attachments. */
  fun tool(): Pair<String, JSONObject> = if (reply.isNotEmpty())
    "reply" to JSONObject().put("messageId", reply).put("body", body).put("to", JSONArray(to)).apply { if (cc.isNotEmpty()) put("cc", JSONArray(cc)) }
    else "send_message" to JSONObject().put("to", JSONArray(to)).apply { if (cc.isNotEmpty()) put("cc", JSONArray(cc)) }.put("subject", subject).put("body", body)
  fun card(): JSONObject = JSONObject().put("kind", "question").put("layout", "exact").put("title", "Send this mail?")
    .put("rows", JSONArray().put(JSONArray(listOf("From", from))).put(JSONArray(listOf("To", to.joinToString(", ")))).apply { if (cc.isNotEmpty()) put(JSONArray(listOf("Copy to", cc.joinToString(", ")))) }.put(JSONArray(listOf("Subject", subject.ifEmpty { "(none)" }))))
    .put("exact", body).put("digest", digest).put("actions", JSONArray().put(JSONArray(listOf("Send it", "hold"))).put(JSONArray(listOf("Not now", "no"))))
}

class Gmail(api: GoogleApi, book: Book, asker: Asker, zone: () -> ZoneId = ZoneId::systemDefault, private val brief: () -> Boolean = { false }) : GoogleConnection(api, book, asker, zone) {
  companion object { const val READ = "https://www.googleapis.com/auth/gmail.readonly"; const val COMPOSE = "https://www.googleapis.com/auth/gmail.compose"; const val SEND = "https://www.googleapis.com/auth/gmail.send"
    /** A plain address, which is all Gmail's MCP server takes. "Name <address>" is accepted from the AI and reduced to the address. */
    private val ADDRESS = Regex("""^(?:[^<>@,;\r\n]{0,80}<)?([A-Za-z0-9._%+'-]{1,64}@[A-Za-z0-9-]{1,63}(?:\.[A-Za-z0-9-]{1,63})+)>?$""") }
  override val id = "gmail"; override val title = "Gmail"
  override val can = "I can find mail, read it to you and tell you what's new. With Look and do I can also write drafts and send mail. Before anything goes out, I show you the exact mail and wait for you to hold yes."
  override val look = listOf(READ)
  override fun what(scope: String) = when (scope) { READ -> "read mail"; COMPOSE -> "write drafts"; SEND -> "send mail"; else -> "do that" }
  private val mcp get() = api.gmail
  /** How much of one mail goes to the thinking. Just Pip's thinking takes less at once than an agent. */
  private val cap get() = if (brief()) 1800 else 8000

  override suspend fun run(o: JSONObject): Did = when (o.optString("do")) {
    "search" -> list(o, o.optString("query").ifBlank { stop("Search needs query, in Gmail's own words (from:anna, subject:train, newer_than:7d).") }.take(300), "Mail that fits \"${o.optString("query").take(80)}\"")
    "new" -> list(o, "in:inbox is:unread newer_than:${o.optInt("days", 2).coerceIn(1, 14)}d", "New, unread mail")
    "read" -> read(o)
    "draft" -> draft(o)
    "send" -> send(o)
    else -> stop("mail takes do: search, read, new, draft or send.")
  }

  /** Who a mail is from, with the name Gmail gives for that address. */
  private fun who(m: JSONObject, address: String): String { val a = address.replace(Regex("[\\r\\n]+"), " ").trim().take(200)
    val name = m.optJSONArray("addressDisplayNames")?.let { n -> (0 until n.length()).mapNotNull { n.optJSONObject(it) }.firstOrNull { it.optString("emailAddress").equals(a, true) }?.optString("displayName") }
    return if (name.isNullOrBlank()) a else "${name.replace(Regex("[\\r\\n<>]+"), " ").trim().take(80)} <$a>" }
  private fun strings(m: JSONObject, k: String) = m.optJSONArray(k)?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
  private fun at(m: JSONObject): String = runCatching { day(Instant.parse(m.optString("date")).toEpochMilli()) }.getOrElse { m.optString("internalDate").toLongOrNull()?.let(::day) ?: "at an unknown time" }

  /** One search per account (Gmail's search_threads, the newest mail of each thread). Google may hold some back; that is said too. */
  private suspend fun list(o: JSONObject, q: String, head: String): Did { val out = mutableListOf<String>(); var n = 0; var held = 0
    for (a in reading(o)) { val r = api.tool(a, look, mcp, "search_threads", JSONObject().put("query", q).put("pageSize", o.optInt("max", 8).coerceIn(1, 15)).put("view", "THREAD_VIEW_SUMMARY"))
      val got = mutableListOf<String>(); val threads = r.optJSONArray("threads") ?: JSONArray()
      for (i in 0 until threads.length()) { val t = threads.optJSONObject(i) ?: continue; val ms = t.optJSONArray("messages") ?: continue
        val m = ms.optJSONObject(ms.length() - 1) ?: continue; val subject = m.optString("subject").take(400); val snippet = unescape(m.optString("snippet"))
        got += "- id ${m.optString("id").filter { it.isLetterOrDigit() }}, ${at(m)}, from ${who(m, m.optString("sender"))}: " + if (Secrets.withhold(subject, snippet)) Secrets.SAY else "\"$subject\". ${Fence.hostsOnly(snippet).take(240)}" }
      val omitted = r.optJSONObject("omittedContent")?.optJSONArray("omittedReasonCounts")?.let { c -> (0 until c.length()).sumOf { c.optJSONObject(it)?.optInt("omittedCount") ?: 0 } } ?: 0
      held += omitted; n += got.size
      out += (if (got.isEmpty()) "${a.email}: none." else "${a.email}:\n" + got.joinToString("\n")) + if (omitted > 0) "\n($omitted more that Google held back as spam, suspicious or protected.)" else "" }
    val text = if (n == 0) "$head: none." + if (held > 0) " Google held back $held it judged suspicious or protected." else "" else Fence.wrap("$head, from Gmail", out.joinToString("\n\n"))
    return Did(true, text + if (n > 0) "\nTo read one, use do read with its id. Mail is theirs: say who it's from and what it's about, not more than they need." else "", data("count" to n, "held_back" to held)) }

  private suspend fun read(o: JSONObject): Did { val a = pick(o, false); val id = o.optString("id").filter { it.isLetterOrDigit() }.ifEmpty { stop("read needs the id from search or new.") }
    val m = api.tool(a, look, mcp, "get_message", JSONObject().put("messageId", id).put("messageFormat", "PLAIN_TEXT"))
    val raw = m.optString("plaintextBody").ifEmpty { m.optString("snippet") }
    // Google turns HTML into plain text itself; anything that still looks like HTML is reduced here too
    val text = if (Regex("(?i)<(html|body|p|div|br|script|style|table|a\\s)[^>]*>").containsMatchIn(raw)) htmlText(raw) else unescape(raw)
    val files = m.optJSONArray("attachments")?.let { f -> (0 until f.length()).mapNotNull { f.optJSONObject(it)?.optString("filename")?.takeIf { n -> n.isNotBlank() }?.replace(Regex("[\\r\\n]+"), " ")?.take(80) } }.orEmpty()
    val from = who(m, m.optString("sender")); val subject = m.optString("subject").replace(Regex("[\\r\\n]+"), " ").take(400); val when_ = at(m)
    if (Secrets.withhold(subject, text)) return Did(true, "The mail from $from, $when_: ${Secrets.SAY} Don't guess what it says.", data("withheld" to true))
    val body = Fence.hostsOnly(text); val cut = body.length > cap; val cc = strings(m, "ccRecipients")
    val shown = "From: $from\nTo: ${strings(m, "toRecipients").joinToString(", ")}" + (if (cc.isNotEmpty()) "\nCopy to: ${cc.joinToString(", ")}" else "") + "\nDate: $when_\nSubject: $subject\n\n" + body.take(cap) + if (cut) "\n(…it goes on; this is the first part.)" else ""
    val mid = m.optString("id").filter { it.isLetterOrDigit() }; val thread = m.optString("threadId").filter { it.isLetterOrDigit() }
    return Did(true, "Mail $mid in ${a.email}, thread $thread.\n" + Fence.wrap("One mail, from Gmail", shown) +
      (if (files.isNotEmpty()) "\nAttached, and not opened: ${files.joinToString()}. I never open attachments." else "") + "\nLinks are shown only as where they go; I don't open them.", data("id" to mid, "thread" to thread, "cut" to cut)) }

  /** The mail as it would go out. A reply goes to the sender (or whoever they name) and keeps Gmail's own subject and thread. */
  private suspend fun compose(o: JSONObject, a: Linked): Mail { val reply = o.optString("id").filter { it.isLetterOrDigit() }
    var to = people(o.opt("to")); val cc = people(o.opt("cc")); var subject = o.optString("subject").replace(Regex("[\\r\\n]+"), " ").trim().take(250); var thread = ""
    if (reply.isNotEmpty()) { val m = api.tool(a, look, mcp, "get_message", JSONObject().put("messageId", reply).put("messageFormat", "MINIMAL"))
      thread = m.optString("threadId").filter { it.isLetterOrDigit() }
      if (to.isEmpty()) to = people(m.optString("sender"))
      subject = m.optString("subject").replace(Regex("[\\r\\n]+"), " ").trim().take(250).let { if (it.startsWith("re:", true)) it else "Re: $it" } }
    if (to.isEmpty()) stop("A mail needs someone to go to: to, one or more addresses.")
    if (to.size + cc.size > 10) stop("That's more than ten people. Fewer, please, or ask them to do this one in Gmail.")
    val body = o.optString("body").ifEmpty { o.optString("text") }.trim().take(20_000); if (body.isEmpty()) stop("The mail needs some words: body.")
    return Mail(a.email, to, cc, subject, body, thread, reply) }
  private fun people(v: Any?): List<String> { val raw = when (v) { is JSONArray -> List(v.length()) { v.optString(it) }; is String -> v.split(',', ';'); else -> emptyList() }
    return raw.map { it.replace(Regex("[\\r\\n\\t]+"), " ").trim() }.filter { it.isNotEmpty() }.map { ADDRESS.matchEntire(it)?.groupValues?.get(1) ?: stop("\"${it.take(80)}\" isn't a mail address I can use. Ask them for the right one.", "bad_address" to it.take(80)) }.distinctBy { it.lowercase() } }

  private suspend fun draft(o: JSONObject): Did { val a = pick(o, true); val m = compose(o, a)
    val args = JSONObject().put("to", JSONArray(m.to)).apply { if (m.cc.isNotEmpty()) put("cc", JSONArray(m.cc)) }.put("subject", m.subject).put("body", m.body).apply { if (m.reply.isNotEmpty()) put("replyToMessageId", m.reply) }
    val r = api.tool(a, listOf(COMPOSE), mcp, "create_draft", args)
    return Did(true, "Saved as a draft in ${a.email}'s Gmail, to ${m.to.joinToString()}, \"${m.subject}\". Nothing was sent." + if (m.reply.isNotEmpty()) " Gmail puts the mail it answers below it." else "", data("draft" to r.optString("id").filter { it.isLetterOrDigit() })) }

  private suspend fun send(o: JSONObject): Did { val a = pick(o, true); val m = compose(o, a); val d = m.digest; val (tool, args) = m.tool()
    book.since(d)?.let { return Did(false, "I sent exactly this mail ${if (it == 0L) "a moment" else "$it minutes"} ago, so I didn't send it twice.", data("duplicate" to true)) }
    // nobody holds yes for something Google no longer offers
    api.check(a, listOf(SEND), mcp, tool, args)
    if (!asker.ask(m.card())) return Did(false, "They didn't hold yes, so nothing was sent.", data("refused" to true))
    // two cards for the same mail, both held: only the first one sends
    book.since(d)?.let { book.take(d); return Did(false, "I had just sent exactly this mail, so I didn't send it twice.", data("duplicate" to true)) }
    // the yes is for exactly this mail and is used up here
    if (!book.take(d)) return Did(false, "The yes on the phone was for a different mail, so nothing was sent.", data("mismatch" to true))
    book.did(d)
    // Google may ask them once more, on the phone; that question goes to them alone, never to the AI
    val r = try { api.tool(a, listOf(SEND), mcp, tool, args, unsure = true) } catch (s: Stop) { if (s.did.data.optBoolean("unsure").not()) book.undo(d); throw s }
    return Did(true, "Sent to ${m.to.joinToString()}${if (m.cc.isNotEmpty()) ", copy to ${m.cc.joinToString()}" else ""}, from ${a.email}. It's in Sent in Gmail.", data("id" to r.optString("id").filter { it.isLetterOrDigit() }, "thread" to r.optString("threadId").filter { it.isLetterOrDigit() })) }
}

/** Enough of HTML to read a mail: no scripts or styles, line breaks where blocks end, entities decoded. */
fun htmlText(h: String): String = unescape(h.replace(Regex("(?is)<(script|style|head)[^>]*>.*?</\\1>"), " ").replace(Regex("(?i)<br\\s*/?>|</(p|div|li|tr|h[1-6])>"), "\n").replace(Regex("<[^>]*>"), " "))
  .lines().joinToString("\n") { it.trim() }.replace(Regex("\\n{3,}"), "\n\n").trim()
fun unescape(s: String): String = s.replace(Regex("&#(\\d{1,6});")) { runCatching { String(Character.toChars(it.groupValues[1].toInt())) }.getOrDefault("") }
  .replace(Regex("&#x([0-9a-fA-F]{1,6});")) { runCatching { String(Character.toChars(it.groupValues[1].toInt(16))) }.getOrDefault("") }
  .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&")
