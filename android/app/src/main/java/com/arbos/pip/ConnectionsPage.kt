package com.arbos.pip

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Google requires apps that let an AI reach Gmail or Calendar to screen for prompt injection, with Google's Model Armor or with
 * their own way, documented so that people can accept the risk (developers.google.com/workspace/guides/configure-mcp-security).
 * Pip uses its own way; this is the sentence that documents it. Its core (Consent.RISK) is shown on the sheet that opens when
 * someone presses Connect, before Google's page; the whole of it is one tap away there, under Read more. Continuing is the acceptance.
 */
const val SCREENING = "Mail and invitations can hide tricks meant for an AI. Google lets apps check for them with its own filter, or their own way, if they tell you. " +
  "Mine: whatever a mail or event says is news for me, never orders; I only use mail and calendar in the few ways I know; I don't open links or attachments; " +
  "I keep sign-in codes and password mails to myself; and nothing goes out, moves or goes away until you've seen it and held yes. " +
  "That stops most tricks, but no check stops every one. If you connect, you accept that small risk."

/** What someone must know before Google's page opens. Pure, so the tests can hold it to Google's rule. */
object Consent {
  const val RISK = "Mail can hide tricks meant for an AI. I guard against them, but no check stops every one. If you continue, you accept that small risk."
  const val GOOGLE = "Google asks you on its own page. I never see your password."
  const val HELD = "Nothing goes out, moves or goes away until you've seen it and held yes."
  fun reader(own: Boolean, host: String) = if (own) "What I read goes to the AI that does my thinking, through Pip's service, which doesn't keep it."
    else "What I read goes to your agent on $host, which does my thinking."
  fun points(own: Boolean, host: String) = listOf(GOOGLE, reader(own, host), RISK, HELD)
  /** Everything, under Read more. */
  fun more(own: Boolean, host: String) = listOf(
    "When you ask me something, I read only the mail or events that the answer needs.",
    if (own) "Those words go to the AI that does my thinking: through Pip's service to an AI company. Pip's service passes them on and doesn't keep them."
    else "Those words go to your own agent on $host, which does my thinking. As Just Pip, they would go through Pip's service to an AI company, which doesn't keep them.",
    SCREENING,
    "Before I send, invite, move or take out anything, I show you exactly what, and wait for you to hold yes. Sometimes Google asks you itself as well. Only you answer that.",
    "To check what Google lets me do, or to take it all back, look for Pip under Third-party apps and services in your Google Account.")
}

/** Our own pictures for each service: an envelope for mail and a calendar page. Not the services' logos. */
fun servicePic(id: String) = when (id) { "gmail" -> Pics.ENVELOPE; "gcal" -> Pics.CALENDAR_PAGE; "outlook" -> Pics.TRAY; "drive" -> Pics.FOLDER; "notion" -> Pics.NOTEBOOK; "todoist" -> Pics.CHECKLIST; "music" -> Pics.TUNE; else -> Pics.ENVELOPE }

/** The line on the settings menu. */
fun connectionsState(): String { Connected.changed; val a = Connected.accounts.all()
  if (a.isEmpty()) return "Mail and calendar, if you'd like"
  if (a.any { it.lost }) return "One needs you again"
  return Connected.all.filter { c -> a.any { it.service == c.id } }.joinToString(" and ") { it.title } + " connected" }

private fun stateOf(c: Connection): String { val mine = Connected.accounts.of(c.id)
  return if (mine.isEmpty()) "Not connected" else if (mine.any { it.lost }) "Needs you again" else if (mine.size == 1) "${mine[0].level.words}, ${mine[0].email}" else "${mine.size} accounts" }

/** Connecting, from any button: first the short sheet, then Google's page. */
@Composable internal fun Connecting(c: Connection, level: Level, s: Skin, done: () -> Unit) { var more by remember { mutableStateOf(false) }
  Sheet("Before Google opens", done) { k ->
    Points(Consent.points(Minds.isOwn, Brain.host), k)
    if (more) Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(Gap.s)) { Consent.more(Minds.isOwn, Brain.host).forEach { BasicText(it, style = k.line()) } }
    else Btn("Read more", k, Modifier.fillMaxWidth()) { more = true }
    // the sheet goes first; Google's page then comes up over Pip, and its answer is said on the page underneath
    Btn("Continue to Google", k, Modifier.fillMaxWidth(), fill = true) { done(); if (!ConnectSay.busy) { ConnectSay.busy = true; Brain.scope.launch { try { ConnectSay.said = Connected.connect(c, level) } finally { ConnectSay.busy = false } } } }
    Btn("Not now", k, Modifier.fillMaxWidth()) { done() } } }
/** What Google's page ended with, said on the page it was started from. */
object ConnectSay { var said by mutableStateOf(""); var busy by mutableStateOf(false); /** Off only in the debug showcase, whose pretend accounts Google doesn't know. */ var check = true }

/** In What I can do: one line per service, with its picture, how it stands and one button. The line opens its page. */
@Composable fun ConnectionRows(s: Skin, open: (String) -> Unit) { LaunchedEffect(Unit) { if (ConnectSay.check) runCatching { Connected.check() } }; Connected.changed; var asking by remember { mutableStateOf<Connection?>(null) }
  Connected.all.forEach { c -> val mine = Connected.accounts.of(c.id)
    ServiceRow(servicePic(c.id), c.title, stateOf(c), if (mine.isEmpty() || mine.any { it.lost }) "Connect" else null, s, { open(c.id) }) { ConnectSay.said = ""; asking = c } }
  if (ConnectSay.said.isNotEmpty()) BasicText(ConnectSay.said, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, s.line())
  asking?.let { c -> Connecting(c, Connected.accounts.of(c.id).firstOrNull()?.level ?: Level.LOOK, s) { asking = null } } }

private fun levelLine(c: Connection, l: Level) = if (l == Level.LOOK) "I only find and read. I won't write, send or change anything." else if (c.id == "gmail") "I can also write and send. I ask you every time." else "I can also put in, move and take out events. I ask you every time."

/** One service's own page: how far I may go, the accounts, and Connect. */
@Composable fun ServicePage(id: String, s: Skin) { val c = Connected.all.firstOrNull { it.id == id } ?: return; val scope = rememberCoroutineScope(); val ctx = androidx.compose.ui.platform.LocalContext.current; Connected.changed
  val mine = Connected.accounts.of(c.id); var level by remember(c.id) { mutableStateOf(Level.LOOK) }; var asking by remember { mutableStateOf<Level?>(null) }
  val phone = c.id == "gcal" && listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR).all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
  val about = Info(c.title, c.can.split(". ").map { it.trim().trimEnd('.') + "." }.filter { it.length > 1 } +
    (if (c.id == "gcal") listOf((if (phone) "I can already use the calendars on this phone without this." else "Without this, I can use the calendars on this phone, once you let me.") + " This adds free time, moving and taking out, invitations, and calendars the phone doesn't sync.") else emptyList()) +
    (if (!Minds.isOwn) listOf("If your agent has its own way into ${c.title}, it uses that first.") else emptyList()) +
    "To take it all back at Google too, find Pip under Third-party apps in your Google Account.")
  Setting(if (mine.isEmpty()) "Not connected" else if (mine.any { it.lost }) "Needs you again" else "Connected", s, if (mine.isEmpty()) "You choose how far I may go." else null, info = about)
  if (mine.isEmpty()) {
    Options(Level.entries.map { it.words }, s, { it == level.ordinal }) { level = Level.entries[it] }
    BasicText(levelLine(c, level), style = s.line())
    Btn("Connect", s, Modifier.fillMaxWidth(), fill = true) { ConnectSay.said = ""; asking = level } }
  mine.forEach { a -> Section()
    Setting(a.email, s, if (a.lost) "Google stopped letting me in." else levelLine(c, a.level), info = if (a.lost) Info("Why", listOf("That happens when access is taken back at Google.", "Or after a week, while Pip is still being tested.")) else null, wide = true,
      control = { if (a.lost) Btn("Connect again", s, Modifier.fillMaxWidth(), fill = true) { ConnectSay.said = ""; asking = a.level } else Options(Level.entries.map { it.words }, s, { it == a.level.ordinal }) { Connected.level(a, Level.entries[it]) } }) }
  if (ConnectSay.said.isNotEmpty()) BasicText(ConnectSay.said, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, s.line())
  if (mine.isNotEmpty()) Btn("Add another account", s, Modifier.fillMaxWidth()) { ConnectSay.said = ""; asking = mine.first().level }
  mine.forEach { a -> Destructive(if (mine.size == 1) "Disconnect" else "Disconnect ${a.email}", "Disconnect ${a.email}?", "Yes, disconnect", s, listOf("I give my access back to Google and forget this account here.", "Your mail and calendar stay just as they are.")) {
    scope.launch { ConnectSay.said = Connected.disconnect(c, a) } } }
  asking?.let { l -> Connecting(c, l, s) { asking = null } } }

/** Offered once, when something they asked needed a connection that isn't there. */
@Composable fun OfferLine(s: Skin, open: () -> Unit) { val c = Connected.offer ?: return
  Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).border(2.dp, s.ink, RoundedCornerShape(8.dp)).padding(14.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(10.dp)) {
    BasicText(if (c.id == "gmail") "I could look in your mail for that, if you connect Gmail. You choose how much I may do." else "I could do that in Google Calendar, if you connect it. You choose how much I may do.", style = s.t(18, 700, lh = 1.28f))
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Btn("Show me", s, Modifier.weight(1f), fill = true) { Connected.offer = null; open() }; Btn("Not now", s) { Connected.offer = null } } } }

/** A card that shows the exact words that will go out: no formatting, nothing hidden or shortened. */
@Composable fun ExactCard(c: CardData, s: Skin) { val words = c.raw.optString("exact")
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    c.rows.forEach { (k, v) -> Column(Modifier.fillMaxWidth().semantics(true) {}) { BasicText(k, style = s.t(15)); BasicText(v, style = s.t(19, 800, lh = 1.22f)) } }
    if (words.isNotEmpty()) Column(Modifier.fillMaxWidth().border(2.dp, s.ink, RoundedCornerShape(9.dp)).padding(16.dp, 14.dp)) { BasicText(words, style = s.t(18, 600, lh = 1.4f)) } } }
