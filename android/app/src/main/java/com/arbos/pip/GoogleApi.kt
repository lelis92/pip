package com.arbos.pip

import kotlinx.coroutines.*
import okhttp3.*
import org.json.*
import java.util.concurrent.TimeUnit

/**
 * Google's addresses. Mail and calendar go only through Google's Workspace MCP servers (/mcp/v1, the endpoint with Google's own
 * approval questions); Google requires that of AI agents from 1 February 2027 (see CONNECTIONS.md). people is Google's sign-in
 * service, asked once for the account's address when Google's sign-in result doesn't carry it. Tests and the debug fake point
 * these at a computer on the same desk.
 */
class Bases(val gmail: String = "https://gmailmcp.googleapis.com/mcp/v1", val calendar: String = "https://calendarmcp.googleapis.com/mcp/v1", val people: String = "https://www.googleapis.com")

/**
 * Calls to Google from the phone. Each call asks the phone for a fresh key for just the scopes it needs, so that access is
 * asked for at the moment it is first needed. Failures come back as plain words (Stop). Google's own approval questions go to
 * [googleAsks], which shows them to the person; the AI never sees them.
 */
class GoogleApi(val auth: GoogleAuth, val accounts: Accounts, val bases: Bases = Bases(), var googleAsks: GoogleAsker = GoogleAsker { null },
                private val version: String = "1", private val language: () -> String = { java.util.Locale.getDefault().toLanguageTag() + ", en;q=0.8" },
                private val http: OkHttpClient = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).callTimeout(45, TimeUnit.SECONDS).followRedirects(false).build()) {
  /** What a scope lets Pip do, for the sentence that says what was not allowed. */
  var what: (String) -> String = { "that" }
  val gmail = McpClient(bases.gmail, Tools.GMAIL, http, "Pip", version, language)
  val calendar = McpClient(bases.calendar, Tools.CALENDAR, http, "Pip", version, language)

  /** A key with these scopes, or a Stop. ask: Google's page may be shown, because the person asked for something that needs it. */
  suspend fun key(a: Linked, scopes: List<String>, ask: Boolean = true): String {
    val g = auth.authorize(a.email, scopes, ask)
    return when (g) {
      is Grant.Ok -> { val missing = scopes.filter { it !in g.granted }
        accounts.put(a.copy(granted = a.granted + g.granted, lost = false))
        if (missing.isNotEmpty()) stop("${a.email} let me in, but not to ${what(missing.first())}. Nothing more happened. They can allow it in Connections.", "narrow" to true, "missing" to JSONArray(missing))
        g.token }
      Grant.Refused -> stop("They said no on Google's page, so I left it alone.", "refused" to true)
      Grant.Away -> stop("Google wants their yes on the phone first, and I'm not on the screen. I've put up a notice: once they tap it and agree, ask again.", "needs_person" to true)
      Grant.Offline -> stop("I can't reach Google right now. Nothing was changed.", "offline" to true)
      is Grant.Broken -> lost(a)
    }
  }
  private fun lost(a: Linked): Nothing { accounts.put(a.copy(lost = true)); stop("Google stopped letting me into ${a.email}. They can connect it again in Connections. Nothing was changed.", "lost" to true) }

  private fun tokens(a: Linked, scopes: List<String>) = object : Tokens {
    var last: String? = null
    override suspend fun get() = key(a, scopes).also { last = it }
    // the key stopped working early: forget it and get a new one, without showing Google's page
    override suspend fun renew(): String { last?.let { auth.forget(it) }; return key(a, scopes, ask = false).also { last = it } }
  }

  /** Checks before a card is shown that Google still offers exactly this, so nobody holds yes for something that can't be done. */
  suspend fun check(a: Linked, scopes: List<String>, mcp: McpClient, name: String, args: JSONObject) {
    try { mcp.check(tokens(a, scopes), name, args) } catch (e: McpError) { words(a, mcp, e, false) } }

  /** One tool on Google's MCP server. unsure: a change that may already have happened if the line drops; it is never retried. */
  suspend fun tool(a: Linked, scopes: List<String>, mcp: McpClient, name: String, args: JSONObject, unsure: Boolean = false): JSONObject =
    try { mcp.call(tokens(a, scopes), name, args, googleAsks, unsure) } catch (e: McpError) { words(a, mcp, e, unsure) }

  private fun words(a: Linked, mcp: McpClient, e: McpError, unsure: Boolean): Nothing {
    val where = if (mcp === calendar) "the calendar" else "Gmail"
    when (e.kind) {
      McpError.Kind.OFFLINE -> stop("I can't reach Google right now. Nothing was changed.", "offline" to true)
      McpError.Kind.DROPPED -> if (unsure) stop("The line dropped while I was doing it, so I can't tell whether it happened. Look in $where before trying again.", "unsure" to true)
        else stop("The line to Google dropped before its answer came. Nothing was changed. Try again in a moment.", "offline" to true, "dropped" to true)
      McpError.Kind.AUTH -> lost(a)
      McpError.Kind.SCOPE -> stop("${a.email} hasn't let me do that. Nothing more happened.", "narrow" to true)
      McpError.Kind.FORBIDDEN -> stop("Google didn't let me use $where for ${a.email}. Nothing was changed. If it keeps happening, Pip's Google project may need setting up.", "forbidden" to true)
      McpError.Kind.BUSY -> stop("Google asked me to slow down. Nothing was changed. Try again in a little while.", "busy" to true)
      McpError.Kind.SERVER -> if (unsure) stop("Google had trouble while I was doing it, so I can't tell whether it happened. Look in $where before trying again.", "unsure" to true)
        else stop("Google is having trouble just now. Nothing was changed. Try again in a little while.", "busy" to true)
      McpError.Kind.GONE -> stop("Google's service for $where isn't answering here. Nothing was changed. Pip's Google project may need setting up.", "setup" to true)
      McpError.Kind.CHANGED, McpError.Kind.CAPABILITY -> stop("Google has changed how $where works for assistants, so I left it alone. Nothing was changed. Updating Pip should fix this.", "changed" to true)
      McpError.Kind.BAD -> stop("Google didn't accept that. Nothing was changed.", "bad" to true)
      McpError.Kind.PROTOCOL -> if (unsure) stop("Google answered in a way I don't understand, so I can't tell whether it happened. Look in $where before trying again.", "unsure" to true)
        else stop("Google answered in a way I don't understand, so I left it alone. Nothing was changed.", "bad" to true)
      McpError.Kind.DENIED -> stop("They said no when Google asked them on the phone, so nothing happened. Don't try again unless they ask.", "refused" to true, "google" to true)
      McpError.Kind.ADMIN -> stop("The administrator of ${a.email} doesn't let assistants do that, so nothing happened.", "admin" to true)
      McpError.Kind.NOT_FOUND -> stop("I couldn't find that one. It may have been moved or removed.", "missing" to true)
      McpError.Kind.UNANSWERED -> stop("Google asked them to confirm on the phone, and no answer came in time, so nothing happened.", "unanswered" to true, "google" to true)
      McpError.Kind.REFUSED -> stop("That isn't something I do with $where.", "unsupported" to true)
    } }

  /** Who this key belongs to: asked once, when connecting, if Google's sign-in result didn't say. Google's sign-in service, not Gmail. */
  suspend fun whoIs(token: String): String? = withContext(Dispatchers.IO) { runCatching {
    http.newCall(Request.Builder().url(bases.people + "/oauth2/v3/userinfo").header("Authorization", "Bearer $token").build()).execute().use { r -> if (r.isSuccessful) JSONObject(r.body.string()).optString("email").takeIf { it.contains('@') } else null } }.getOrNull() }
}

fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")

/** The same text for the same JSON, whatever order it was built in: what a yes is bound to. */
fun canon(v: Any?): String = when (v) {
  is JSONObject -> v.keyset().sorted().joinToString(",", "{", "}") { JSONObject.quote(it) + ":" + canon(v.opt(it)) }
  is JSONArray -> (0 until v.length()).joinToString(",", "[", "]") { canon(v.opt(it)) }
  is String -> JSONObject.quote(v)
  null, JSONObject.NULL -> "null"
  else -> v.toString() }
