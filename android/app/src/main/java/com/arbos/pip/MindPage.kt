package com.arbos.pip

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable fun MindPage(s: Skin, close: () -> Unit) {
  var switching by remember { mutableStateOf(false) }; var memory by remember { mutableStateOf(false) }; var forget by remember { mutableStateOf(false) }; var error by remember { mutableStateOf("") }
  LaunchedEffect(Minds.isOwn) { if (Minds.isOwn) runCatching { OwnMind.service.refresh() } }
  BasicText(Minds.label, style = s.t(26, 800))
  BasicText(if (Minds.isOwn) "${Minds.days} free ${if (Minds.days == 1) "day" else "days"} left. No card needed." else if (Brain.online == true) "We can reach each other." else "Waiting for my connection.", style = s.t(22, 700))
  if (Minds.isOwn) {
    BasicText("Thinking today", style = s.t(22, 800))
    Row(Modifier.semantics { contentDescription = if (Minds.limited) "Thinking allowance is used up" else "Thinking allowance: ${(Minds.fraction * 100).toInt()} percent left" }, horizontalArrangement = Arrangement.spacedBy(7.dp)) { repeat(7) { Box(Modifier.size(18.dp).border(2.dp, s.ink).then(if (it < (Minds.fraction * 7).toInt()) Modifier.background(s.ink) else Modifier)) } }
    BasicText(if (Minds.limited) "All used for today. It comes back tomorrow. Reminders still work." else if (Minds.fraction < .25f) "A little thinking left. It fills back up with time." else "Plenty of thinking left. It fills back up with time.", style = s.t(18, 700))
    if (Minds.days == 0) BasicText("I'm still here. Thinking needs a plan or your own agent. Plans aren't ready yet. Your chat, memories and reminders stay.", style = s.t(24, 700))
    Btn("What I remember", s, Modifier.fillMaxWidth()) { memory = !memory }
    if (memory) {
      BasicText("Only on this phone. You can change any of these.", style = s.t(18))
      if (Minds.notes.isEmpty()) BasicText("No notes yet.", style = s.t(24, 700))
      Minds.notes.toList().forEachIndexed { i, note ->
        Field(note, { Minds.notes[i] = it.take(2000); Minds.saveNotes() }, "A note", s, Modifier.fillMaxWidth()) { Minds.saveNotes() }
        HoldBtn("Hold to remove this note", s, Modifier.fillMaxWidth()) { if (i < Minds.notes.size) { Minds.notes.removeAt(i); Minds.saveNotes() } }
      }
      Btn("Add a note", s, Modifier.fillMaxWidth()) { Minds.notes.add(""); Minds.saveNotes() }
    }
    Btn("Forget everything", s, Modifier.fillMaxWidth()) { forget = !forget }
    if (forget) {
      BasicText("This removes my saved notes and this chat, and deletes my online account if I have one. It can't be undone. Your standing reminders stay.", style = s.t(22, 700))
      HoldBtn("Hold to forget everything", s, Modifier.fillMaxWidth()) { Brain.scope.launch { try { OwnMind.forget(); close() } catch (_: Exception) { error = "I couldn't finish forgetting. Your things are still here. Try again when we're online." } } }
    }
  } else {
    BasicText("Your agent looks after its own thinking allowance. Pip adds no limit.", style = s.t(18, 700))
    Btn("Name this computer", s, Modifier.fillMaxWidth()) { error = ""; memory = !memory }
    if (memory) Field(Store.prefs.getString("name", "") ?: "", { Brain.rename(it) }, Brain.host, s, Modifier.fillMaxWidth()) { memory = false }
  }
  if (Minds.isOwn || BuildConfig.OWN_MIND) Btn(if (Minds.isOwn) "Use my own AI agent" else "Switch to Just Pip", s, Modifier.fillMaxWidth()) { switching = !switching }
  // Even the release without Own Mind can change agents, without erasing history.
  if (!Minds.isOwn) Btn("Connect another agent", s, Modifier.fillMaxWidth()) { switching = !switching }
  if (switching) {
    BasicText("Your chat and reminders stay on this phone. Saved notes stay here too; I won't pass them to the other way of thinking. Things your agent remembers stay with that agent. Nothing is copied or deleted behind your back.", style = s.t(22, 700))
    if (Minds.isOwn) {
      if (Store.device != null) Btn("Use my saved connection", s, Modifier.fillMaxWidth(), fill = true) { Minds.startAgent(); close() }
      Btn("Choose my agent", s, Modifier.fillMaxWidth()) { Welcome.route("agent"); close() }
    }
    else {
      if (BuildConfig.OWN_MIND) Btn("Tell me about Just Pip", s, Modifier.fillMaxWidth(), fill = true) { Welcome.route("privacy"); Welcome.go(3); close() }
      Btn("Choose another agent", s, Modifier.fillMaxWidth()) { Welcome.route("agent"); close() }
    }
    Btn("Stay as I am", s, Modifier.fillMaxWidth()) { switching = false }
  }
  if (error.isNotEmpty()) BasicText(error, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, s.t(20, 700))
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
