package com.arbos.pip

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Settings, My agent or Just Pip: who does the thinking, how it stands, and the way to change it. */
@Composable fun MindPage(s: Skin, close: () -> Unit) {
  var switching by remember { mutableStateOf("") }; var memory by remember { mutableStateOf(false) }; var naming by remember { mutableStateOf(false) }; var error by remember { mutableStateOf("") }
  LaunchedEffect(Minds.isOwn) { if (Minds.isOwn) runCatching { OwnMind.service.refresh() } }
  if (Minds.isOwn) {
    if (Minds.plan != "trial") Setting(Minds.label, s, "You're one of my first testers.", info = Info("Just Pip", listOf("Your invitation made you a tester.", "Thinking has a daily allowance.", "Your chat, memories and reminders are kept on this phone.", "What I need to answer you goes to an AI company, my notes about you too.")))
    else Setting(Minds.label, s, if (Minds.days == 0) "Thinking needs a plan or your own agent now." else "No card needed.", info = Info("Just Pip", listOf("After the free days, thinking needs a plan or your own agent.", "Plans aren't ready yet.", "Your chat, memories and reminders stay.")))
    Setting("Thinking today", s, if (Minds.limited) "All used. It comes back tomorrow." else if (Minds.fraction < .25f) "A little left. It fills back up." else "Plenty left. It fills back up.", wide = true, control = {
      Row(Modifier.semantics { contentDescription = if (Minds.limited) "Thinking allowance is used up" else "Thinking allowance: ${(Minds.fraction * 100).toInt()} percent left" }, horizontalArrangement = Arrangement.spacedBy(7.dp)) { repeat(7) { Box(Modifier.size(18.dp).border(2.dp, s.ink).then(if (it < (Minds.fraction * 7).toInt()) Modifier.background(s.ink) else Modifier)) } } })
    Setting("What I remember", s, if (Minds.notes.isEmpty()) "No notes yet" else if (Minds.notes.size == 1) "1 note, kept on this phone" else "${Minds.notes.size} notes, kept on this phone", icon = Glyphs.NOTE, open = { memory = !memory })
    if (memory) {
      Minds.notes.toList().forEachIndexed { i, note ->
        Field(note, { Minds.edit(i, it.take(2000)) }, "A note", s, Modifier.fillMaxWidth().border(Calm.BORDER, s.ink, Calm.EDGE).padding(horizontal = 14.dp)) { Minds.saveNotes() }
        // the day the phone worked out for it, or that he leaves a painful thing to them: kept with the note and gone with it
        Minds.care.shown(Minds.meta[note], java.time.ZonedDateTime.now()).takeIf { it.isNotEmpty() }?.let { BasicText(it, style = s.line()) }
        HoldBtn("Hold to remove this note", s, Modifier.fillMaxWidth()) { if (i < Minds.notes.size) { Minds.meta.remove(Minds.notes.removeAt(i)); Minds.saveNotes() } } }
      Btn("Add a note", s, Modifier.fillMaxWidth()) { Minds.notes.add(""); Minds.saveNotes() } }
  } else {
    Setting(Minds.label, s, if (Brain.online == true) "We can reach each other." else "Waiting for my connection.", info = Info("Your agent", listOf("Your agent looks after its own thinking allowance.", "Pip adds no limit.")))
    Setting("Name this computer", s, Store.prefs.getString("name", "")?.ifBlank { null } ?: Brain.host, icon = Glyphs.LAPTOP, open = { error = ""; naming = !naming })
    if (naming) Field(Store.prefs.getString("name", "") ?: "", { Brain.rename(it) }, Brain.host, s, Modifier.fillMaxWidth().border(Calm.BORDER, s.ink, Calm.EDGE).padding(horizontal = 14.dp)) { naming = false }
  }
  Section()
  // Switching is one line with what happens, then one sheet. The agent's pairing and chat are never touched by it.
  if (Minds.isOwn) {
    if (Store.device != null) Setting("Back to my agent", s, "Its chat comes back. No new link needed.", icon = Glyphs.LAPTOP, open = { switching = "agent" })
    else Btn("Use my own AI agent", s, Modifier.fillMaxWidth()) { switching = "other" }
  } else {
    if (BuildConfig.OWN_MIND) Setting("Switch to Just Pip", s, if (Store.ownAccount != null) "I think online. Your agent's chat waits here." else "By invitation for now. Your agent's chat waits.", icon = Glyphs.BULB, open = { switching = "own" })
    // Even the release without Own Mind can change agents, without erasing history.
    Btn("Connect another agent", s, Modifier.fillMaxWidth()) { switching = "other" }
  }
  when (switching) {
    "own" -> Sheet("Switch to Just Pip?", { switching = "" }) { k ->
      Points(listOfNotNull("I think through our small online service instead.", "Your agent's chat and connection wait here.", "Reminders stay on this phone.", "Switch back here any time, no new link.", if (Store.ownAccount == null) "Just Pip is by invitation for now." else null), k)
      if (Store.ownAccount != null) Btn("Switch now", k, Modifier.fillMaxWidth(), fill = true) { switching = ""; Minds.startOwn(); close() }
      else Btn("I have an invitation", k, Modifier.fillMaxWidth(), fill = true) { switching = ""; Welcome.route("privacy"); Welcome.go(3); close() }
      Btn("Stay as I am", k, Modifier.fillMaxWidth()) { switching = "" } }
    "agent" -> Sheet("Back to your agent?", { switching = "" }) { k ->
      Points(listOf("Your agent's chat comes back, with what it sent meanwhile.", "Just Pip's chat and notes wait here.", "Reminders stay on this phone."), k)
      Btn("Use my saved connection", k, Modifier.fillMaxWidth(), fill = true) { switching = ""; Minds.startAgent(); close() }
      Btn("Stay as I am", k, Modifier.fillMaxWidth()) { switching = "" } }
    "other" -> Sheet("Change how I think", { switching = "" }) { k ->
      Points(listOf("Your chat and reminders stay on this phone.", "Saved notes stay here. I won't pass them on.", "What your agent remembers stays with it.", "Nothing is copied or deleted behind your back."), k)
      Btn(if (Minds.isOwn) "Choose my agent" else "Choose another agent", k, Modifier.fillMaxWidth(), fill = true) { switching = ""; Welcome.route("agent"); close() }
      Btn("Stay as I am", k, Modifier.fillMaxWidth()) { switching = "" } }
  }
  if (error.isNotEmpty()) BasicText(error, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, s.line())
  if (Minds.isOwn) Destructive("Forget everything", "Forget everything?", "forget everything", s, listOfNotNull("My saved notes, our lists and this chat go.", "My online account goes, if I have one.", if (Store.device != null) "Your agent's chat and connection stay." else null, "It can't be undone. Your standing reminders stay."), hold = true) {
    Brain.scope.launch { try { OwnMind.forget(); close() } catch (_: Exception) { error = "I couldn't finish forgetting. Your things are still here. Try again when we're online." } } }
}

@Composable fun TrialLine(s: Skin, settings: () -> Unit) {
  if (!Minds.isOwn) return
  var seen by remember { mutableStateOf(Store.prefs.getBoolean("trialTomorrowSeen", false)) }
  if (Minds.days == 0) { LaunchedEffect(Unit) { Minds.explainTrial() }; Btn("How I think", s, Modifier.fillMaxWidth()) { settings() } }
  else if (Minds.days == 1 && !seen) {
    BasicText("One free day left. I'm not going anywhere. You can see what comes next in How I think.", style = s.t(18, 700))
    Btn("Got it", s) { seen = true; Store.prefs.edit().putBoolean("trialTomorrowSeen", true).apply() }
  }
}
