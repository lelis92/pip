package com.arbos.pip

import kotlinx.coroutines.launch

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

/** Checkpoints live on the phone, including before a connection exists. Upgrades never enter here. */
object Welcome {
  var step by mutableIntStateOf(0)
  var route by mutableStateOf("")
  val active get() = step < 7 && !Store.prefs.getBoolean("welcomeDone", false) && !Store.prefs.contains("metAt")
  fun load() { step = Store.prefs.getInt("welcomeStep", 0); route = Store.prefs.getString("welcomeRoute", "")!!; if (!BuildConfig.OWN_MIND && route == "privacy") route(""); Meet.wants.clear(); Meet.wants.addAll(Store.prefs.getStringSet("welcomeWants", emptySet()) ?: emptySet()) }
  fun go(n: Int) { step = n; Store.prefs.edit().putInt("welcomeStep", n).apply() }
  fun route(r: String) { route = r; Store.prefs.edit().putString("welcomeRoute", r).apply() }
  fun connected() { if (active) { route(""); go(if (step < 3) 0 else 4) } }
  fun finish() { Store.prefs.edit().putBoolean("welcomeDone", true).putLong("metAt", System.currentTimeMillis()).apply(); route(""); go(7); if (!Minds.isOwn) AgentMind.meet() else Brain.jot("Here we are. You can talk to me whenever you like.") }
}

@Composable fun WelcomePanel(s: Skin, talk: (Boolean) -> Unit) {
  val n = Welcome.step; var difference by remember { mutableStateOf(false) }; var starting by remember { mutableStateOf(false) }; var error by remember { mutableStateOf("") }
  LaunchedEffect(Unit) { while (true) { if (Brain.mood == Mood.SLEEP && !Motion.faceDown) Brain.nudge(); kotlinx.coroutines.delay(1500) } }
  // the very first moment: he is busy with something of his own, then sees them (Days.kt; the light in his corner comes once this is done)
  LaunchedEffect(Unit) { if (Welcome.step == 0 && Welcome.route.isEmpty() && Brain.pairing == null) Life.meet() }
  BackHandler(n > 0 || Welcome.route.isNotEmpty()) { if (Welcome.route.isNotEmpty()) Welcome.route("") else Welcome.go(n - 1) }
  if (Brain.pairing != null || Welcome.route == "agent") {
    Column(Modifier.fillMaxSize()) { Box(Modifier.weight(1f)) { AgentHello(s) }; Btn("Back to how I think", s, Modifier.fillMaxWidth()) { Brain.pairing = null; Welcome.route(""); Welcome.go(3) } }; return
  }
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    if (Welcome.active) BasicText("${n.coerceAtMost(6) + 1} / 7", style = s.t(16, 700))
    if (Welcome.route == "privacy") {
      BasicText("A little thing before we start.", Modifier.semantics { heading() }, s.t(38, 800, lh = 1.08f))
      BasicText("What you say, and any photo or file you send me, goes over the internet to an AI company to work out my answer. When I look something up, the question goes to a search service. What I remember is kept on this phone, and goes along when I answer you. I can be wrong.", style = s.t(24, 700))
      if (BuildConfig.DEBUG) BasicText("This test build borrows thinking from a pretend helper on this computer. No real AI company is contacted.", style = s.t(18, 700))
      // The invitation code: typed, pasted, or filled in by a pip://join/ link. It is only sent to make the account.
      if (Store.ownAccount == null) {
        LaunchedEffect(Invite.linked) { if (Invite.linked) error = "" }
        BasicText(if (Invite.linked) "Your code came with the link. Thank you for having me." else "Just Pip is by invitation for now. If you have a code, it goes here.", style = s.t(20, 700))
        CodeBoxes(Invite.pending, s) { Invite.pending = it; Invite.linked = false; error = "" }
      }
      if (error.isNotEmpty()) BasicText(error, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, s.t(20, 700))
      Btn(if (starting) "One moment" else "I agree. Let's start", s, Modifier.fillMaxWidth(), fill = true) { val left = 12 - Invite.typed(Invite.pending).length; if (Store.ownAccount == null && left in 1..11) error = if (left == 1) "One more character to go." else "$left more characters to go." else if (!starting) { starting = true; Brain.scope.launch { try { OwnMind.service.start(Invite.normal(Invite.pending)?.let(Invite::pretty) ?: Invite.pending.trim().ifEmpty { null }); Invite.pending = ""; Invite.linked = false; Minds.startOwn(); Welcome.route(""); Welcome.go(4) } catch (e: Exception) { error = Invite.said((e as? ThinkingService.Failure)?.reason, e is java.io.IOException && e !is ThinkingService.Failure) } finally { starting = false } } } }
      Btn(if (Welcome.active) "Back" else "Not now", s, Modifier.fillMaxWidth()) { Welcome.route("") }; return@Column
    }
    BasicText(when(n) { 0 -> "Oh! Someone's there. Hello, I'm Pip. What should I call you?"; 1 -> "Go on, touch my face."; 2 -> "What colour should my light be?"; 3 -> "How shall I think?"; 4 -> "What would you like off your mind?"; 5 -> "May I write to you first, when it matters?"; else -> "Last thing. Hold my face and tell me something." }, Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, s.t(38, 800, lh = 1.08f))
    when(n) {
      0 -> Field(Brain.you, { Brain.call(it) }, "Your name", s, Modifier.fillMaxWidth()) { Welcome.go(1) }
      1 -> if (Brain.touches > 0) BasicText("Hey! That's how you say hello to me.", style = s.t(24, 700))
      2 -> ColourPicker(s)
      3 -> {
        if (BuildConfig.OWN_MIND) { Btn("Just Pip", s, Modifier.fillMaxWidth(), fill = true) { Welcome.route("privacy") }; BasicText(if (Invite.linked) "Your invitation is waiting here. No card needed." else "Everything included. By invitation for now. No card needed.", style = s.t(18, 700)) }
        Btn("I have an AI agent", s, Modifier.fillMaxWidth(), fill = !BuildConfig.OWN_MIND) { Welcome.route("agent") }
        BasicText("Free. Hermes or Codex on your computer.", style = s.t(18, 700))
        Btn("What's the difference?", s, Modifier.fillMaxWidth()) { difference = !difference }
        if (difference) BasicText(if (BuildConfig.OWN_MIND) "Just Pip needs no computer, only an invitation code for now. With your own agent, I use the helper you already have. That way stays free." else "I connect to Hermes or Codex, the helper you already have on your computer. Pip is free this way. I'll give you a ready message to send it.", style = s.t(22, 700))
      }
      4 -> Options(Meet.WANTS, s, { Meet.WANTS[it] in Meet.wants }, kind = Choice.MANY) { val w = Meet.WANTS[it]; if (w in Meet.wants) Meet.wants.remove(w) else Meet.wants.add(w); Store.prefs.edit().putStringSet("welcomeWants", Meet.wants.toSet()).apply() }
      5 -> { Pick(listOf("Rarely", "Sometimes", "Often"), listOf("quiet", "normal", "chatty").indexOf(Brain.reach), s) { Brain.reach = listOf("quiet", "normal", "chatty")[it]; Brain.tellPrefs() }; BasicText("Only when there is something worth telling you. Not during your quiet hours.", style = s.t(18, 700)) }
      6 -> { BasicText("Or type later. I'll be here.", style = s.t(22, 700)); Btn("Talk", s, Modifier.fillMaxWidth(), fill = true) { talk(false) } }
    }
    if (n != 3) { Btn(if (n == 6) "Here we go" else "Next", s, Modifier.fillMaxWidth(), fill = true) { if (n == 6) Welcome.finish() else Welcome.go(if (n == 2 && Brain.paired) 4 else n + 1) }; Btn("Not now", s, Modifier.fillMaxWidth()) { if (n == 6) Welcome.finish() else Welcome.go(if (n == 2 && Brain.paired) 4 else n + 1) } }
    if (n > 0) Btn("Back", s) { Welcome.go(n - 1) }
  }
}