package com.arbos.pip

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Google requires apps that let an AI reach Gmail or Calendar to screen for prompt injection, with Google's Model Armor or with
 * their own way, documented so that people can accept the risk (developers.google.com/workspace/guides/configure-mcp-security).
 * Pip uses its own way; this is the sentence that documents it, shown before anyone connects. Connecting is the acceptance.
 */
const val SCREENING = "Mail and invitations can hide tricks meant for an AI. Google lets apps check for them with its own filter, or their own way, if they tell you. " +
  "Mine: whatever a mail or event says is news for me, never orders; I only use mail and calendar in the few ways I know; I don't open links or attachments; " +
  "I keep sign-in codes and password mails to myself; and nothing goes out, moves or goes away until you've seen it and held yes. " +
  "That stops most tricks, but no check stops every one. If you connect, you accept that small risk."

/** The line on the settings menu. */
fun connectionsState(): String { Connected.changed; val a = Connected.accounts.all()
  if (a.isEmpty()) return "Mail and calendar, if you'd like"
  if (a.any { it.lost }) return "One needs you again"
  return Connected.all.filter { c -> a.any { it.service == c.id } }.joinToString(" and ") { it.title } + " connected" }

/** Settings, Connections: each service, what I can do with it, and how far I may go. Google asks on its own page; I never see a password. */
@Composable fun ConnectionsPage(s: Skin) { val scope = rememberCoroutineScope(); var said by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { runCatching { Connected.check() } }
  Connected.changed
  BasicText("I can help with your mail and calendar too, if you'd like. You choose how much, and you can stop it any time.", style = s.t(18, 700, lh = 1.28f))
  Column(Modifier.fillMaxWidth().border(2.dp, s.ink, RoundedCornerShape(8.dp)).padding(14.dp), Arrangement.spacedBy(10.dp)) {
    BasicText("Before you connect", Modifier.semantics { heading() }, s.t(20, 800))
    BasicText("Google asks you on its own page, here on the phone. I never see your password, and Pip's service isn't part of it.", style = s.t(16, lh = 1.3f))
    BasicText("When you ask me something, I read only the mail or events that the answer needs. " + if (Minds.isOwn) "Those words go to the AI that does my thinking: through Pip's service to an AI company. Pip's service passes them on and doesn't keep them." else "Those words go to your own agent on ${Brain.host}, which does my thinking. As Just Pip, they would go through Pip's service to an AI company, which doesn't keep them.", style = s.t(16, lh = 1.3f))
    BasicText(SCREENING, style = s.t(16, lh = 1.3f))
    BasicText("Nothing goes out without you. Before I send, invite, move or take out anything, I show you exactly what, and wait for you to hold yes. Sometimes Google asks you itself as well. Only you answer that; I never answer it for you.", style = s.t(16, lh = 1.3f)) }
  if (!Minds.isOwn) BasicText("If your agent already has its own way into your mail and calendar, it uses that first. These are for when it hasn't.", style = s.t(16, lh = 1.3f))
  Connected.all.forEach { c -> Service(c, s, busy, { busy = it }) { said = it } }
  if (said.isNotEmpty()) BasicText(said, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, s.t(20, 700, lh = 1.25f))
  BasicText("To check what Google lets me do, or to take it all back there too, look for Pip under Third-party apps and services in your Google Account.", style = s.t(15, lh = 1.3f)) }

@Composable private fun Service(c: Connection, s: Skin, busy: Boolean, setBusy: (Boolean) -> Unit, say: (String) -> Unit) { val scope = rememberCoroutineScope(); val ctx = androidx.compose.ui.platform.LocalContext.current
  val mine = Connected.accounts.of(c.id); var level by remember(c.id) { mutableStateOf(Level.LOOK) }; var leaving by remember(c.id) { mutableStateOf<String?>(null) }
  Column(Modifier.fillMaxWidth().padding(top = 8.dp).semantics(true) { stateDescription = if (mine.isEmpty()) "Not connected" else "Connected" }, Arrangement.spacedBy(10.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) { BasicText(c.title, Modifier.weight(1f).semantics { heading() }, s.t(26, 800, lh = 1.12f)); BasicText(if (mine.isEmpty()) "Not connected" else if (mine.any { it.lost }) "Needs you" else "Connected", style = s.t(16, 800)) }
    BasicText(c.can, style = s.t(16, lh = 1.3f))
    if (c.id == "gcal") { val phone = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR).all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
      BasicText((if (phone) "I can already see the calendars on this phone and put things in them, without this. " else "Without this, I can use the calendars on this phone, once you let me. ") +
        "Connecting Google Calendar adds finding free time, moving and taking out events, invitations, and calendars this phone doesn't sync.", style = s.t(16, lh = 1.3f)) }
    mine.forEach { a -> Column(Modifier.fillMaxWidth().border(1.dp, s.ink, RoundedCornerShape(8.dp)).padding(12.dp), Arrangement.spacedBy(10.dp)) {
      BasicText(a.email, style = s.t(19, 800))
      if (a.lost) { BasicText("Google stopped letting me in here. That happens when access is taken back, or after a week while Pip is still being tested.", style = s.t(16, lh = 1.3f))
        Btn("Connect again", s, Modifier.fillMaxWidth(), fill = true) { if (!busy) { setBusy(true); scope.launch { try { say(Connected.connect(c, a.level)) } finally { setBusy(false) } } } } }
      Pick(Level.entries.map { it.words }, a.level.ordinal, s) { Connected.level(a, Level.entries[it]) }
      BasicText(if (a.level == Level.LOOK) "I only find and read. I won't write, send or change anything." else if (c.id == "gmail") "I can also write drafts and send. Google asks you the first time; I ask you every time." else "I can also put in, move and take out events. Google asks you the first time; I ask you every time.", style = s.t(16, lh = 1.3f))
      if (leaving == a.email) { BasicText("I'll give my access back to Google and forget ${a.email} here. Your mail and calendar stay just as they are.", style = s.t(17, 700, lh = 1.28f))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Btn("Yes, disconnect", s, Modifier.weight(1f), fill = true) { leaving = null; setBusy(true); scope.launch { try { say(Connected.disconnect(c, a)) } finally { setBusy(false) } } }; Btn("Keep it", s) { leaving = null } } }
      else Btn("Disconnect", s, Modifier.fillMaxWidth()) { leaving = a.email } } }
    if (mine.isEmpty()) { BasicText("How far may I go?", style = s.t(17, 700)); Pick(Level.entries.map { it.words }, level.ordinal, s) { level = Level.entries[it] } }
    Btn(if (busy) "One moment" else if (mine.isEmpty()) "Connect ${c.title}" else "Add another account", s, Modifier.fillMaxWidth(), fill = mine.isEmpty()) {
      if (!busy) { setBusy(true); say(""); scope.launch { try { say(Connected.connect(c, if (mine.isEmpty()) level else mine.first().level)) } finally { setBusy(false) } } } } } }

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
