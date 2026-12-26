package com.arbos.pip

import android.accounts.Account
import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.security.keystore.*
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.runtime.*
import com.google.android.gms.auth.api.identity.*
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import org.json.*
import java.security.KeyStore
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec

/**
 * The connections on this phone, and the one path both ways of thinking use: Hands.acts "mail" and "calendar".
 * Without a Google client ID in local.properties (google.client) none of this is shown or offered.
 */
object Connected {
  val ready get() = BuildConfig.GOOGLE_CLIENT.isNotBlank()
  private val fake get() = BuildConfig.DEBUG && BuildConfig.GOOGLE_FAKE.startsWith("http://127.0.0.1:")
  val book = Book()
  val accounts by lazy { Accounts(KeyShelf) }
  val auth: GoogleAuth by lazy { if (fake) DevAuth(BuildConfig.GOOGLE_FAKE) else PlayAuth }
  val api by lazy { GoogleApi(auth, accounts, if (fake) BuildConfig.GOOGLE_FAKE.let { Bases("$it/gmail/mcp/v1", "$it/calendar/mcp/v1", it) } else Bases(), GoogleAsks, BuildConfig.VERSION_NAME).also { a -> a.what = { s -> all.firstNotNullOfOrNull { c -> c.what(s).takeIf { it != "do that" } } ?: "do that" } } }
  val gmail by lazy { Gmail(api, book, Asking, brief = { Minds.isOwn }) }
  val gcal by lazy { GCal(api, book, Asking) }
  /** Only finished connections are listed; the others are written up in CONNECTIONS.md. */
  val all: List<Connection> get() = listOf(gmail, gcal)
  /** Bumped when accounts change, so the page redraws. */
  var changed by mutableIntStateOf(0)
  /** A connection he offered once, because a request needed it. */
  var offer by mutableStateOf<Connection?>(null)

  // ---- the hands
  val patient = setOf("mail", "calendar")
  fun acts(): Map<String, suspend (JSONObject) -> Did> = if (ready) mapOf("mail" to { o -> offered(gmail.act(o)) }) else emptyMap()
  private fun google(o: JSONObject) = o.optString("where") == "google" || o.optString("do") in setOf("free", "change", "delete")
  suspend fun calendar(o: JSONObject): Did {
    if (!google(o)) return Acts.calendar(o)
    if (!ready) return Did(false, "This version of Pip can use only the calendar on the phone: list and add.", data("unsupported" to true))
    return offered(gcal.act(o)) }
  /** Read-only, or shows its own card with the exact content: the generic card of Just Pip would only be in the way. */
  fun guarded(act: String, args: JSONObject) = ready && (act == "mail" || act == "calendar" && google(args))
  fun abilities(): Did { val d = Acts.abilitiesDid(); if (!ready) return d
    val l = all.map { c -> val a = accounts.of(c.id); "${c.title}: " + if (a.isEmpty()) "not connected (they can connect it in Settings, Connections)." else a.joinToString { "${it.email}, ${it.level.words.lowercase()}" + if (it.lost) ", needs them again" else "" } + "." }
    return Did(true, d.text + "\n" + l.joinToString("\n"), d.data.put("connections", JSONArray(l))) }
  private fun offered(d: Did): Did { val s = d.data.optString("not_connected"); if (s.isEmpty() || Store.prefs.getBoolean("offered_$s", false)) return d
    Store.prefs.edit().putBoolean("offered_$s", true).apply(); Brain.scope.launch { offer = all.firstOrNull { it.id == s } }; return d }

  // ---- the page: the rules are in Connector, so that they can be tried on a computer
  private object Prefs : Later { override fun load() = runCatching { JSONArray(Store.prefs.getString("revokeLater", "[]")).let { a -> List(a.length()) { a.getJSONObject(it) } } }.getOrDefault(emptyList())
    override fun save(l: List<JSONObject>) { Store.prefs.edit().putString("revokeLater", JSONArray(l).toString()).apply() } }
  private val connector by lazy { Connector(auth, api, accounts, Prefs) { all } }
  suspend fun connect(c: Connection, level: Level): String = connector.connect(c, level).also { changed++ }
  fun level(a: Linked, l: Level) { accounts.put(a.copy(level = l)); changed++ }
  suspend fun disconnect(c: Connection, a: Linked): String { changed++; return connector.disconnect(c, a).also { changed++ } }
  suspend fun check() { if (ready) { connector.check(); changed++ } }
}

/** How the thinking learns to use mail and Google Calendar. The add-on's guide (hands.py) says the same to an agent. */
const val CONNECT_HELP = " mail (Gmail, if connected): do new (unread lately), search with query in Gmail's own words, read with an id from those, draft, or send, with to, cc, subject, body, and id to reply; account when there are several." +
  " Sending shows them the exact mail on the phone and waits for their held yes: just call send, never make your own card for it, and never send again after a no." +
  " Google may also ask them itself on the phone; a no there is a no too, and you never see or answer Google's question." +
  " calendar with where google (Google Calendar, if connected): do list or free (at, days, minutes) and add, change or delete (text, at, end or minutes, place, guests, zone, calendar, id from list). Each change shows them its own card." +
  " Without where, calendar uses the phone's own calendars, the simple default for list and add."

/** The accounts, sealed with a key that never leaves the phone's keystore, the same way Store keeps the pairing. */
object KeyShelf : Shelf {
  private val key: SecretKey get() { val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    return ks.getKey("pip-connect", null) as SecretKey? ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run { init(KeyGenParameterSpec.Builder("pip-connect", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build()); generateKey() } }
  private var cache: List<Linked>? = null
  override fun load(): List<Linked> = cache ?: (Store.prefs.getString("connections", null)?.let { s -> runCatching { val r = Seal.unb64(s)
    val a = JSONArray(String(Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, r, 0, 12)); doFinal(r, 12, r.size - 12) })); List(a.length()) { Linked.of(a.getJSONObject(it)) } }.getOrNull() } ?: emptyList()).also { cache = it }
  override fun save(all: List<Linked>) { cache = all; if (all.isEmpty()) { Store.prefs.edit().remove("connections").apply(); return }
    Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, key); Store.prefs.edit().putString("connections", Seal.b64(iv + doFinal(JSONArray(all.map { it.json() }).toString().toByteArray()))).apply() } }
}

/**
 * The held yes: a card made by the phone itself from the exact content, never by the model. Google's own questions are shown the
 * same way (choose), so the AI never sees them and nothing but a press of the person answers them.
 */
object Asking : Asker {
  private class Open(val digest: String, val answer: CompletableDeferred<String>)
  private val open = mutableMapOf<String, Open>()
  fun waiting(id: String) = id in open
  override suspend fun ask(card: JSONObject): Boolean = show(card, card.getString("digest"), 170_000) { it == "hold" } == "hold"
  /** One of the card's buttons, by its style, or null when nobody pressed one in time. */
  suspend fun choose(card: JSONObject, ms: Long, yes: (String?) -> Boolean): String? = show(card, "", ms, yes)
  private suspend fun show(card: JSONObject, digest: String, ms: Long, yes: (String?) -> Boolean): String? = withContext(Dispatchers.Main) {
    val id = "consent-" + Seal.id(); val o = Open(digest, CompletableDeferred()); open[id] = o
    Brain.take(id, JSONObject().put("k", "card").put("card", JSONObject(card.toString()).apply { remove("digest") }))
    var got: String? = null
    try { got = withTimeoutOrNull(ms) { o.answer.await() }; got }
    finally { open.remove(id); if (!yes(got)) { val i = Brain.log.indexOfFirst { it.id == id }; if (i >= 0 && Brain.log[i].done == null) { Brain.log[i] = Brain.log[i].copy(done = "Not done"); Store.save(Brain.log); Brain.rest() } } } }
  /** A held press on a yes card is the yes for its content, and only for it. Google's question cards carry no digest and grant nothing here. */
  fun answer(id: String, style: String) { val o = open[id] ?: return; if (style == "hold" && o.digest.isNotEmpty()) Connected.book.grant(o.digest); o.answer.complete(style) }
}

/**
 * Google's own question, when its MCP server asks the person before doing something (form elicitation). Shown as Google sent it,
 * with Google's choices as one-tap buttons. Pip never answers it for them: a held yes on Pip's own card doesn't count here.
 */
object GoogleAsks : GoogleAsker {
  override suspend fun ask(q: GoogleQuestion): String? {
    val product = when { q.server.startsWith("gmailmcp.") -> "Gmail"; q.server.startsWith("calendarmcp.") -> "Google Calendar"; else -> "Google" }
    // Allow once first, the lasting choices after it, Don't allow last
    val order = q.choices.sortedBy { when (it.first) { "ALLOW_ONCE" -> 0; "DENY_ONCE" -> 2; else -> 1 } }
    val styles = order.mapIndexed { i, c -> (when (c.first) { "ALLOW_ONCE" -> "main"; "DENY_ONCE" -> "no"; else -> "g$i" }) to c.first }.toMap()
    val card = JSONObject().put("kind", "question").put("layout", "exact").put("title", "Google asks you too")
      .put("rows", JSONArray().put(JSONArray(listOf("Asked by", "$product (${q.tool})"))).put(JSONArray(listOf("Google's question", q.title.ifEmpty { "Allow this?" }))))
      .put("exact", q.message.replace("**", "").replace(Regex(" {2,}\n"), "\n").replace("\\\n", "\n").trim())
      .put("actions", JSONArray(order.map { c -> JSONArray(listOf(c.second, styles.entries.first { it.value == c.first }.key)) }))
    val style = Asking.choose(card, 90_000) { it != null && styles[it] != "DENY_ONCE" } ?: return null
    return styles[style] }
}

/** Google's recommended way on Android: AuthorizationClient, on the phone, with Google's own page when a yes is needed. */
object PlayAuth : GoogleAuth {
  private val client get() = Identity.getAuthorizationClient(Store.app)
  private var waiting: CompletableDeferred<Grant>? = null
  override suspend fun authorize(email: String?, scopes: List<String>, ask: Boolean): Grant {
    val b = AuthorizationRequest.builder().setRequestedScopes(scopes.map { Scope(it) })
    if (email != null) b.setAccount(Account(email, "com.google")) else b.setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT)
    val r = try { client.authorize(b.build()).await() } catch (e: ApiException) { return failed(e) } catch (e: java.io.IOException) { return Grant.Offline }
    if (!r.hasResolution()) return ok(r)
    // a yes is missing (new, more, or taken back): only a person can give it, on Google's page
    if (!ask) return Grant.Broken("needs them again")
    val pi = r.pendingIntent ?: return Grant.Broken("no page")
    val d = CompletableDeferred<Grant>(); waiting?.complete(Grant.Refused); waiting = d
    val shown = withContext(Dispatchers.Main) { Hands.show(Intent(Store.app, ConnectActivity::class.java).putExtra("pi", pi), "Google's page") }
    if (shown != null) { waiting = null; return Grant.Away }
    return withTimeoutOrNull(300_000) { d.await() } ?: Grant.Refused }
  fun done(code: Int, data: Intent?) { val d = waiting ?: return; waiting = null
    if (code != Activity.RESULT_OK) { d.complete(Grant.Refused); return }
    d.complete(try { ok(client.getAuthorizationResultFromIntent(data)) } catch (e: ApiException) { failed(e) }) }
  private fun ok(r: AuthorizationResult): Grant { val t = r.accessToken ?: return Grant.Broken("no key"); return Grant.Ok(t, runCatching { r.toGoogleSignInAccount()?.email }.getOrNull(), r.grantedScopes.toSet()) }
  private fun failed(e: ApiException): Grant = when (e.statusCode) { CommonStatusCodes.NETWORK_ERROR, CommonStatusCodes.TIMEOUT -> Grant.Offline; CommonStatusCodes.CANCELED -> Grant.Refused; else -> Grant.Broken("code ${e.statusCode}") }
  override suspend fun forget(token: String) { runCatching { client.clearToken(ClearTokenRequest.builder().setToken(token).build()).await() } }
  override suspend fun revoke(email: String, scopes: List<String>): Boolean = runCatching { client.revokeAccess(RevokeAccessRequest.builder().setAccount(Account(email, "com.google")).setScopes(scopes.map { Scope(it) }).build()).await(); true }.getOrDefault(false)
}

/** Shows Google's page and hands the answer back. Nothing else happens here. */
class ConnectActivity : ComponentActivity() {
  private val go = registerForActivityResult(StartIntentSenderForResult()) { r -> PlayAuth.done(r.resultCode, r.data); finish() }
  override fun onCreate(b: Bundle?) { super.onCreate(b); if (b != null) return
    val pi = intent.getParcelableExtra("pi", PendingIntent::class.java) ?: return finish()
    go.launch(IntentSenderRequest.Builder(pi).build()) }
}
