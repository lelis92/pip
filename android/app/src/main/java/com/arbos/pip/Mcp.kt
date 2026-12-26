package com.arbos.pip

import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.*
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException

/*
 * A small client for Google's Workspace MCP servers (Gmail, Calendar), in plain Kotlin so that it runs in tests on a computer.
 * Streamable HTTP, JSON-RPC 2.0, protocol 2026-07-28, stateless as Google describes it (no initialize; capabilities in _meta on
 * every request), with a session id echoed if a server hands one out. Google's own approval questions (form elicitation) are
 * passed to the person on the phone through [GoogleAsker]; the AI never sees them and cannot answer them.
 *
 * Everything the server says is data. Tool descriptions are never read or shown to anyone; only names and argument names are
 * checked. Pip calls only the tools on its own fixed list, with only the arguments on that list.
 * The steps are written out in CONNECTIONS.md, for the iPhone version.
 */

/** Google's own question before it does something, exactly as its server sent it. */
class GoogleQuestion(val server: String, val tool: String, val title: String, val message: String, val choices: List<Pair<String, String>>)

/** The person answers Google's question on the phone, with Google's own choices. Null: no answer in time. */
fun interface GoogleAsker { suspend fun ask(q: GoogleQuestion): String? }

/** A key for the call, and a fresh one once if Google says it ran out. Both may end the act with a Stop. */
interface Tokens { suspend fun get(): String; suspend fun renew(): String }

/** What went wrong, sorted so that GoogleApi can say it in plain words. */
class McpError(val kind: Kind, val detail: String = "") : Exception("$kind $detail") {
  enum class Kind { OFFLINE, DROPPED, AUTH, SCOPE, FORBIDDEN, BUSY, SERVER, GONE, CHANGED, BAD, PROTOCOL, DENIED, ADMIN, NOT_FOUND, UNANSWERED, CAPABILITY, REFUSED }
}

/** The tools Pip uses, and every argument it may send to each. Nothing outside this list leaves the phone. */
object Tools {
  val GMAIL = mapOf(
    "search_threads" to setOf("query", "pageSize", "view"),
    "get_message" to setOf("messageId", "messageFormat"),
    "create_draft" to setOf("to", "cc", "subject", "body", "replyToMessageId"),
    "send_message" to setOf("to", "cc", "subject", "body"),
    "reply" to setOf("messageId", "body", "to", "cc"))
  val CALENDAR = mapOf(
    "list_calendars" to setOf("pageSize"),
    "list_events" to setOf("calendarId", "startTime", "endTime", "timeZone", "pageSize", "orderBy"),
    "get_event" to setOf("eventId", "calendarId"),
    "create_event" to setOf("summary", "startTime", "endTime", "timeZone", "allDay", "location", "attendees", "calendarId", "notificationLevel"),
    "update_event" to setOf("eventId", "calendarId", "summary", "location", "startTime", "endTime", "timeZone", "addedAttendees", "notificationLevel"),
    "delete_event" to setOf("eventId", "calendarId", "notificationLevel"))
  /** Google's approval choices Pip knows. Any other value the server offers is not shown and never sent. */
  val CHOICES = setOf("ALLOW_ONCE", "DENY_ONCE", "ALLOW_TOOL_ALWAYS", "ALLOW_RESOURCE_ALWAYS", "ALLOW_AUDIENCE_ALWAYS", "ALLOW_OWNER_ALWAYS")
}

fun JSONObject.keyset(): Set<String> = keys().asSequence().toSet()

class McpClient(val url: String, private val allowed: Map<String, Set<String>>, private val http: OkHttpClient,
                private val clientName: String = "Pip", private val clientVersion: String = "1", private val language: () -> String = { "en" },
                private val now: () -> Long = System::currentTimeMillis) {
  companion object { const val VERSION = "2026-07-28"; private const val ELICIT = "approval_choice" }
  private class Schema(val props: Set<String>, val required: Set<String>)
  private var session: String? = null
  private var tools: Map<String, Schema>? = null; private var listed = 0L
  private var n = 0
  val host get() = url.substringAfter("://").substringBefore('/')

  /** Checks, before anything is shown or sent, that Google still offers this tool with these arguments. */
  suspend fun check(t: Tokens, name: String, args: JSONObject) {
    val ok = allowed[name] ?: throw McpError(McpError.Kind.REFUSED, name)
    args.keys().forEach { if (it !in ok) throw McpError(McpError.Kind.REFUSED, "$name.$it") }
    val s = schemas(t)[name] ?: throw McpError(McpError.Kind.CHANGED, "no tool $name")
    val keys = args.keyset()
    if (!s.props.containsAll(keys) || !keys.containsAll(s.required)) { tools = null; throw McpError(McpError.Kind.CHANGED, "arguments of $name") } }

  /**
   * One tool call. When Google asks the person first, its question goes to [asker]; their choice goes back with the same
   * name and arguments and Google's requestState, which binds it to exactly these arguments. unsure: it may already have
   * happened if the line drops (a send), so nothing is retried and the person is told to look.
   */
  suspend fun call(t: Tokens, name: String, args: JSONObject, asker: GoogleAsker, unsure: Boolean = false): JSONObject {
    check(t, name, args)
    var responses: JSONObject? = null; var state: String? = null
    repeat(3) {
      val p = JSONObject().put("name", name).put("arguments", JSONObject(args.toString()))
      responses?.let { p.put("inputResponses", it) }; state?.let { p.put("requestState", it) }
      val r = rpc(t, "tools/call", p, unsure)
      if (r.optString("resultType") != "input_required") return complete(r, unsure)
      val req = r.optJSONObject("inputRequests") ?: JSONObject()
      val q = question(name, req.optJSONObject(ELICIT)) ?: run { cancel(t, name, args, req, r.optString("requestState").ifEmpty { null }); throw McpError(McpError.Kind.PROTOCOL, "question") }
      state = r.optString("requestState").ifEmpty { null }
      val choice = asker.ask(q)
      if (choice == null || choice !in q.choices.map { it.first }) { cancel(t, name, args, req, state); throw McpError(McpError.Kind.UNANSWERED) }
      responses = answers(req, JSONObject().put("action", "accept").put("content", JSONObject().put(ELICIT, choice)))
    }
    throw McpError(McpError.Kind.PROTOCOL, "asked again and again")
  }

  /** Google's question in plain parts. Only the choices Pip knows are kept, and Allow once and Don't allow must be among them. */
  private fun question(tool: String, e: JSONObject?): GoogleQuestion? {
    val ps = e?.takeIf { it.optString("method", "elicitation/create") == "elicitation/create" }?.optJSONObject("params") ?: return null
    if (ps.optString("mode", "form") != "form") return null
    val c = ps.optJSONObject("requestedSchema")?.optJSONObject("properties")?.optJSONObject(ELICIT) ?: return null
    val values = c.optJSONArray("enum")?.let { a -> List(a.length()) { a.optString(it) } } ?: c.optJSONArray("oneOf")?.let { a -> List(a.length()) { a.optJSONObject(it)?.optString("const").orEmpty() } } ?: return null
    val names = c.optJSONArray("enumNames")?.let { a -> List(a.length()) { a.optString(it) } } ?: c.optJSONArray("oneOf")?.let { a -> List(a.length()) { a.optJSONObject(it)?.optString("title").orEmpty() } } ?: emptyList()
    val choices = values.mapIndexedNotNull { i, v -> if (v in Tools.CHOICES) v to Fence.clean(names.getOrNull(i).orEmpty()).take(60).ifEmpty { v } else null }
    if (choices.none { it.first == "ALLOW_ONCE" } || choices.none { it.first == "DENY_ONCE" }) return null
    return GoogleQuestion(host, tool, Fence.clean(c.optString("title")).take(200), Fence.clean(ps.optString("message")).take(2000), choices) }
  private fun answers(req: JSONObject, mine: JSONObject) = JSONObject().apply { req.keys().forEach { k -> put(k, if (k == ELICIT) mine else JSONObject().put("action", "cancel")) } }
  /** No answer came: Google is told it was dismissed, so nothing stays waiting. Best effort; nothing runs either way. */
  private suspend fun cancel(t: Tokens, name: String, args: JSONObject, req: JSONObject, state: String?) { runCatching {
    val p = JSONObject().put("name", name).put("arguments", JSONObject(args.toString())).put("inputResponses", answers(req, JSONObject().put("action", "cancel"))); state?.let { p.put("requestState", it) }
    rpc(t, "tools/call", p, true) } }

  /** A finished tool result: its structured content, or the JSON in its text, or a sorted error. */
  private fun complete(r: JSONObject, unsure: Boolean): JSONObject {
    if (r.optBoolean("isError")) throw toolError(r)
    r.optJSONObject("structuredContent")?.let { return it }
    val text = r.optJSONArray("content")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.firstOrNull { it.optString("type") == "text" }?.optString("text") }
    if (text != null) runCatching { return JSONObject(text) }
    if (text.isNullOrBlank() && r.has("content")) return JSONObject()
    throw McpError(McpError.Kind.PROTOCOL, "result") }
  private fun toolError(r: JSONObject): McpError {
    val g = r.optJSONObject("_meta")?.optJSONObject("google.com/error")
    val reason = g?.optJSONArray("details")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("reason") }.firstOrNull { it.isNotEmpty() } }.orEmpty()
    val status = g?.optString("status").orEmpty(); val code = g?.optInt("code") ?: 0
    val words = r.optJSONArray("content")?.let { a -> (0 until a.length()).joinToString(" ") { a.optJSONObject(it)?.optString("text").orEmpty() } }.orEmpty().lowercase()
    val kind = when {
      reason == "UserDeniedAction" || g == null && words.contains("declined") -> McpError.Kind.DENIED
      reason == "AdminPolicyBlock" || g == null && words.contains("administrator") -> McpError.Kind.ADMIN
      code == 429 || status == "RESOURCE_EXHAUSTED" || g == null && (words.contains("quota") || words.contains("rate limit")) -> McpError.Kind.BUSY
      code == 404 || status == "NOT_FOUND" || g == null && words.contains("not found") -> McpError.Kind.NOT_FOUND
      code == 401 || status == "UNAUTHENTICATED" -> McpError.Kind.AUTH
      code == 403 || status == "PERMISSION_DENIED" || g == null && words.contains("permission") -> McpError.Kind.FORBIDDEN
      code >= 500 || status in setOf("UNAVAILABLE", "INTERNAL") -> McpError.Kind.SERVER
      else -> McpError.Kind.BAD }
    return McpError(kind, reason.filter { it.isLetter() }.take(40)) }

  /** The tools Google offers here, asked for once and kept for six hours. */
  private suspend fun schemas(t: Tokens): Map<String, Schema> { tools?.takeIf { now() - listed < 6 * 3_600_000L }?.let { return it }
    val out = mutableMapOf<String, Schema>(); var cursor: String? = null
    // Google answers tools/list without a key, so no access is asked for before the person has said yes to anything
    repeat(5) { val r = rpc(t, "tools/list", JSONObject().apply { cursor?.let { put("cursor", it) } }, false, anonymous = true)
      val a = r.optJSONArray("tools") ?: JSONArray()
      for (i in 0 until a.length()) { val o = a.optJSONObject(i) ?: continue; val s = o.optJSONObject("inputSchema") ?: JSONObject()
        out[o.optString("name")] = Schema(s.optJSONObject("properties")?.keyset() ?: emptySet(), s.optJSONArray("required")?.let { q -> List(q.length()) { q.optString(it) }.toSet() } ?: emptySet()) }
      cursor = r.optString("nextCursor").ifEmpty { null } ?: return out.also { tools = it; listed = now() } }
    return out.also { tools = it; listed = now() } }

  private fun meta() = JSONObject().put("io.modelcontextprotocol/protocolVersion", VERSION)
    .put("io.modelcontextprotocol/clientInfo", JSONObject().put("name", clientName).put("version", clientVersion))
    .put("io.modelcontextprotocol/clientCapabilities", JSONObject().put("elicitation", JSONObject().put("form", JSONObject())))

  /** One JSON-RPC request. A key that ran out is renewed once; a session the server forgot is dropped once; nothing else is retried. */
  private suspend fun rpc(t: Tokens, method: String, params: JSONObject, unsure: Boolean, anonymous: Boolean = false): JSONObject {
    val id = synchronized(this) { ++n }
    val body = JSONObject().put("jsonrpc", "2.0").put("id", id).put("method", method).put("params", JSONObject(params.toString()).put("_meta", meta())).toString()
    var token: String? = if (anonymous) null else t.get(); var renewed = false; var fresh = false
    while (true) {
      val sent = session
      val reply = post(body, token, sent, id, unsure); val code = reply.code; val head = reply.head; val msg = reply.msg
      head("mcp-session-id")?.takeIf { it.isNotBlank() && it.all { c -> c.code in 0x21..0x7e } }?.let { session = it }
      when {
        code == 404 && sent != null && !fresh -> { session = null; fresh = true; continue }   // the server forgot the session: start again once
        code == 401 && token == null -> { token = t.get(); continue }
        code == 401 && !renewed -> { renewed = true; token = t.renew(); continue }
        code == 401 -> throw McpError(McpError.Kind.AUTH)
        code == 403 -> throw McpError(if (head("www-authenticate").orEmpty().contains("insufficient_scope")) McpError.Kind.SCOPE else McpError.Kind.FORBIDDEN)
        code == 429 -> throw McpError(McpError.Kind.BUSY)
        code == 404 -> throw McpError(McpError.Kind.GONE)
        code >= 500 -> throw McpError(McpError.Kind.SERVER)
        code !in 200..299 && msg == null -> throw McpError(McpError.Kind.BAD, "http $code")
      }
      // the answer never came in full (a stream that ended early, a body cut off): it may have happened if it was a change
      val m = msg ?: throw McpError(McpError.Kind.DROPPED, "no answer")
      m.optJSONObject("error")?.let { e -> val c = e.optInt("code"); val words = e.optString("message").lowercase()
        if (c == -32602 || c == -32601) tools = null
        throw McpError(when { c == -32021 -> McpError.Kind.CAPABILITY; c == -32601 -> McpError.Kind.CHANGED
          c == -32602 && (words.contains("tool") || words.contains("unknown")) -> McpError.Kind.CHANGED; c == -32602 -> McpError.Kind.BAD
          c == -32001 || c == -32002 -> McpError.Kind.NOT_FOUND; else -> McpError.Kind.SERVER }, "rpc $c") }
      return m.optJSONObject("result") ?: throw McpError(McpError.Kind.PROTOCOL, "no result") } }

  private class Reply(val code: Int, val head: (String) -> String?, val msg: JSONObject?)
  private suspend fun post(body: String, token: String?, session: String?, id: Int, unsure: Boolean): Reply = withContext(Dispatchers.IO) {
    val req = Request.Builder().url(url).post(body.toRequestBody("application/json".toMediaType()))
      .apply { if (token != null) header("Authorization", "Bearer $token") }.header("Accept", "application/json, text/event-stream").header("MCP-Protocol-Version", VERSION)
      .header("Accept-Language", language()).apply { if (session != null) header("Mcp-Session-Id", session) }.build()
    val r = try { http.newCall(req).execute() } catch (e: IOException) { throw McpError(if (!unsure || e is UnknownHostException || e is ConnectException || e is NoRouteToHostException) McpError.Kind.OFFLINE else McpError.Kind.DROPPED) }
    r.use { val type = r.header("Content-Type").orEmpty().lowercase()
      val msg = try { if (type.startsWith("text/event-stream")) sse(r.body.source(), id) else json(r.body.byteStream()) } catch (e: IOException) { null }
      Reply(r.code, { k -> r.header(k) }, msg) } }

  /** A plain JSON answer, read no further than 3 MB. */
  private fun json(s: java.io.InputStream): JSONObject? { val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192)
    while (out.size() < 3_000_000) { val k = s.read(buf); if (k < 0) break; out.write(buf, 0, k) }
    val text = out.toString("UTF-8"); return if (text.isBlank()) null else runCatching { JSONObject(text) }.getOrNull() }
  /** Server-sent events: the first JSON-RPC answer with our id. Notifications in between are passed over. A stream that ends first gives null. */
  private fun sse(src: okio.BufferedSource, id: Int): JSONObject? { val data = StringBuilder(); var read = 0L
    while (read < 3_000_000) { val line = src.readUtf8Line() ?: return null; read += line.length + 1
      if (line.isEmpty()) { if (data.isNotEmpty()) { val m = runCatching { JSONObject(data.toString()) }.getOrNull(); data.clear()
          if (m != null && m.has("id") && m.opt("id").toString() == id.toString() && (m.has("result") || m.has("error"))) return m }
        continue }
      if (line.startsWith("data:")) { if (data.isNotEmpty()) data.append('\n'); data.append(line.removePrefix("data:").removePrefix(" ")) } }
    return null }
}
