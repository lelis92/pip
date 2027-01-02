package com.arbos.pip

import android.view.HapticFeedbackConstants as Hap
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.*

/** The first minute together. Not a tour of buttons: he says something, you do something, and he is already useful at the end. Every step can be passed over. */
object Meet {
  var step by mutableIntStateOf(-1); private set; var name by mutableStateOf(""); val wants = mutableStateListOf<String>(); private var began = 0
  val on get() = step >= 0
  val WANTS = listOf("Remembering", "Mail", "What's next", "Waiting for replies", "Looking things up", "Company")
  val SAY get() = listOf("Oh! Someone's there. Hello, I'm Pip. What should I call you?", if (introduced) "Hello, ${Brain.you}. I'm Pip. Go on, touch my face." else if (name.isBlank()) "That's all right. Go on, touch my face." else "${name.trim()}. I'll remember that. Go on, touch my face.", "What colour should my light be?", "What would you like off your mind?", "May I write to you first, when it matters?", "Last thing. Hold my face and tell me something.")
  fun load() { val p = Store.prefs; if (Store.device != null && !p.contains("metAt")) { if (Brain.log.isEmpty()) begin() else p.edit().putLong("metAt", System.currentTimeMillis()).apply() } }
  private var introduced = false; private var shy = false
  /** The name comes first, unless it is known already. */
  fun begin(again: Boolean = false) { introduced = Brain.you.isNotEmpty() && !again; shy = false; step = if (introduced) 1 else 0; began = Brain.touches; name = Brain.you; wants.clear(); say(); Life.meet() }
  /** The agent turned out to know it. */
  fun known() { if (step == 0 && name.isBlank()) { name = Brain.you; introduced = true; began = Brain.touches; step = 1 } }
  private fun say() { Brain.status = "Nice to meet you" }
  fun touched() = step == 1 && Brain.touches > began
  fun next() { if (!on) return; if (step == SAY.lastIndex) return end(); step++; if (step == 1) { began = Brain.touches; shy = name.isBlank(); if (!shy) { Brain.call(name); Brain.feel(Mood.GLAD, 1600, "Hello, ${Brain.you}") } } else if (step == 2 || step == 4) Brain.feel(Mood.GLAD, 1200); Heart.felt(j = .05f) }
  /** He hands what he learned to the agent, whose first words then come from knowing it. */
  fun end(quiet: Boolean = false) { if (!on) return; step = -1; Store.prefs.edit().putLong("metAt", System.currentTimeMillis()).apply(); Link.send(JSONObject().put("k", "met").put("name", name.trim().take(40)).put("wants", JSONArray(wants)).put("spoke", quiet).put("shy", shy)); if (!quiet) { Brain.await(); Heart.felt(j = .1f) } }
}
@Composable fun MeetPanel(s: Skin, talk: (Boolean) -> Unit) { val b = buzz(); val at = Meet.step.coerceAtLeast(0); val hearing = Brain.mood == Mood.HEAR
  Column(Modifier.fillMaxSize()) {
    AnimatedContent(at, Modifier.weight(1f).fillMaxWidth(), transitionSpec = { (fadeIn(tween(450, 260)) + slideInVertically(tween(600, 240, Ease)) { it / 10 }) togetherWith fadeOut(tween(180)) }, contentAlignment = Alignment.BottomStart) { n ->
      Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(18.dp, Alignment.Bottom)) { val words = if (n == 1 && Meet.touched()) "Hey! That's how you say hello to me." else Meet.SAY[n]
        var k by remember(words) { mutableIntStateOf(if (Brain.calm) 9999 else 0) }; LaunchedEffect(words) { val e = Speech.beats(words); if (k == 0) { delay(if (n == 0) 700 else 420); if (n == 0) withTimeoutOrNull(2600) { while (Life.meeting) delay(80) }; if (Brain.mood == Mood.IDLE || Brain.mood == Mood.GLAD) Brain.mood = Mood.SPEAK; Brain.words = 0; while (k < e.size) { val from = if (k == 0) 0 else e[k - 1]; Brain.vowel = Speech.vowel(words.substring(from, e[k])); Brain.mark = Speech.mood(words, from); Brain.fresh = k == 0; k++; Brain.words = k; delay(Speech.pause(words, e[k - 1], e.size)) }; Brain.words = 9999; k = 9999; if (Brain.mood == Mood.SPEAK) Brain.mood = Mood.IDLE } }
        BasicText(unfolding(androidx.compose.ui.text.AnnotatedString(words), k, s.ink), Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, s.t(44, 800, lh = 1.06f))
        when (n) {
          2 -> ColourPicker(s)
          0 -> Box(Modifier.fillMaxWidth().border(2.dp, s.line, Calm.EDGE).padding(horizontal = 16.dp)) { Field(Meet.name, { Meet.name = it.take(40) }, "Your name", s, Modifier.fillMaxWidth()) { Meet.next() } }
          3 -> Options(Meet.WANTS, s, { Meet.WANTS[it] in Meet.wants }, kind = Choice.MANY) { val w = Meet.WANTS[it]; if (w in Meet.wants) Meet.wants.remove(w) else Meet.wants.add(w) }
          4 -> { val l = listOf("quiet", "normal", "chatty"); Pick(listOf("Rarely", "Sometimes", "Often"), l.indexOf(Brain.reach), s) { Brain.reach = l[it]; Brain.tellPrefs() }
            BasicText(when (Brain.reach) { "quiet" -> "Only what can't wait."; "chatty" -> "Small thoughts and questions too."; else -> "When something is worth it." } + if (Brain.quiet) " Never between %02d:00 and %02d:00.".format(Brain.from, Brain.to) else "", style = s.t(17)) }
          5 -> if (hearing) BasicText(Brain.heard.ifEmpty { "I'm listening." }, style = s.t(24, 700)) else BasicText("What's on your mind, or what tomorrow looks like. You can also just type later.", style = s.t(17)) } } }
    Spacer(Modifier.height(20.dp))
    if (at == 5) Btn(if (hearing) "Send it" else "Talk", s, Modifier.fillMaxWidth(), fill = true) { if (hearing) Voice.end() else talk(false) }
    else Btn(when { at == 0 -> if (Meet.name.isBlank()) "I'd rather not say" else "That's me"; at == 1 -> "Hello, Pip"; at == 3 && Meet.wants.isEmpty() -> "We'll see"; else -> "That's it" }, s, Modifier.fillMaxWidth(), fill = if (at == 0) Meet.name.isNotBlank() else at != 1 || Meet.touched()) { Meet.next() }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Row(Modifier.semantics { contentDescription = "Step ${at + 1} of ${Meet.SAY.size}" }, Arrangement.spacedBy(6.dp)) { repeat(Meet.SAY.size) { i -> Box(Modifier.size(10.dp).then(if (i <= at) Modifier.background(s.accent, RoundedCornerShape(if (s.px) 0.dp else 2.dp)) else Modifier.border(1.5.dp, s.line, RoundedCornerShape(if (s.px) 0.dp else 2.dp)))) } }
      BasicText(if (at == 5) "Not now" else "Skip all this", Modifier.clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); Voice.cancel(); Meet.end() }.heightIn(min = 48.dp).wrapContentHeight(), s.t(17, 700)) } } }

/** His open question about his days (Days.kt): the two answers as equal cells, and "you choose". Nothing depends on it:
 *  with no answer the story goes on, and he chooses himself. */
@Composable fun AskLine(s: Skin) { val a = Life.ask ?: return; val b = buzz(); val sk = Life.lang == "sk"; val (q, o) = Days.question(a, Life.lang)
  Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).border(2.dp, s.line, Calm.EDGE).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp), Arrangement.spacedBy(10.dp)) {
    BasicText(q, Modifier.semantics { heading() }, style = s.t(18, 700, lh = 1.28f))
    Options(o, s, { false }, kind = Choice.DO) { b(Hap.CONTEXT_CLICK); Life.choose(it) }
    BasicText(if (sk) "Vyber ty" else "You choose", Modifier.clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); Life.choose(-1) }.heightIn(min = 48.dp).wrapContentHeight(), s.t(18, 700)) } }

/** One small discovery at a time, in the first weeks. Only when nothing is going on, at most one a day, each twice at most, and never one that has already been found. No notifications. */
object Tips {
  class Tip(val id: String, val say: String, val go: String?, val ripe: () -> Boolean = { true })
  private val all = listOf(
    Tip("hands", "I can do things on this phone for you. Ask me to play a song, set an alarm, or open an app.", null) { Brain.log.count { it.mine } >= 1 },
    Tip("remind", "I can keep a moment for you. Say \"remind me in ten minutes to stretch\" and I'll be on time.", "Try it"),
    Tip("voice", "You don't have to type. Hold my face, or tap the microphone, and just talk.", "Try it") { Brain.log.count { it.mine } >= 2 },
    Tip("keep", "This card can stay in view, on your home screen or your lock screen.", null) { Brain.log.lastOrNull()?.card != null },
    Tip("rub", "Rub my cheek a little, back and forth. No reason. I like it.", null),
    Tip("paper", "I could live on your background. I'd feel it when you tilt or shake the phone.", "Show me"),
    Tip("photo", "Give me a photo. A letter, a label, a screenshot. I'll tell you what to do with it.", "Pick one"),
    Tip("share", "In any other app, tap Share and pick me. Links, text, pictures and PDFs all go down well.", null),
    Tip("first", "Too much from me, or too little? You decide how often I write first.", "Set it") { Brain.log.count { !it.mine } > 8 },
    Tip("temper", "My moods come and go by themselves. Who I am at heart, you can choose.", "Choose"),
    Tip("widget", "There's a small me for your home screen. You can poke that one as well.", "Put it there"))
  var now by mutableStateOf<Tip?>(null); private set
  private val p get() = Store.prefs
  fun used(id: String) { if (!p.getBoolean("tip_$id", false)) p.edit().putBoolean("tip_$id", true).apply(); if (now?.id == id) now = null }
  fun offer() { val t = System.currentTimeMillis(); val met = p.getLong("metAt", 0); if (now != null || met == 0L || t - met > 30 * 86_400_000L || t - p.getLong("tipAt", met - 72_000_000L) < 20 * 3_600_000L || Brain.log.size < 2 || Brain.waiting > 0 || Brain.covered || Brain.night) return
    val x = all.firstOrNull { !p.getBoolean("tip_${it.id}", false) && p.getInt("tipN_${it.id}", 0) < 2 && it.ripe() } ?: return; p.edit().putLong("tipAt", t).putInt("tipN_${x.id}", p.getInt("tipN_${x.id}", 0) + 1).apply(); now = x }
  fun shut(for0: Boolean = false) { val x = now ?: return; now = null; if (for0) p.edit().putBoolean("tip_${x.id}", true).apply() }
}
@Composable fun TipLine(s: Skin, go: (String) -> Unit) { val x = Tips.now; val b = buzz(); var last by remember { mutableStateOf(x) }; if (x != null) last = x
  AnimatedVisibility(x != null, enter = fadeIn(tween(500)) + expandVertically(tween(500, easing = Ease)), exit = fadeOut(tween(160)) + shrinkVertically(tween(320, easing = Ease))) { val t = last ?: return@AnimatedVisibility
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).border(2.dp, s.line, Calm.EDGE).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) { BasicText(t.say, style = s.t(18, 700, lh = 1.28f))
      Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) { if (t.go != null) BasicText(t.go, Modifier.clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); Tips.shut(true); go(t.id) }.heightIn(min = 48.dp).wrapContentHeight(), s.t(18, 800).copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))
        BasicText(if (t.go == null) "Good to know" else "Not now", Modifier.clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); Tips.shut(t.go == null) }.heightIn(min = 48.dp).wrapContentHeight(), s.t(18, 700)) } } } }