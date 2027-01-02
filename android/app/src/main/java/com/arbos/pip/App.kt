@file:OptIn(ExperimentalTextApi::class, ExperimentalLayoutApi::class)
package com.arbos.pip

import android.view.HapticFeedbackConstants as Hap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlin.math.*

val Hanken = FontFamily(listOf(500, 700, 800).map { Font(R.font.hanken, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })
val Doto = FontFamily(Font(R.font.doto, FontWeight(900), variationSettings = FontVariation.Settings(FontVariation.weight(900))))
val Ease = CubicBezierEasing(.3f, 0f, .1f, 1f); val K = Color(0xFF0D0D10); private val Edge get() = Calm.EDGE
/** The colours his light can be. All are bright enough for near-black text. */
val Hues = listOf("Yellow" to 0xFFFFD60A, "Orange" to 0xFFFF9A3D, "Pink" to 0xFFFF9EC4, "Green" to 0xFF7BE36B, "Ice" to 0xFF8FE3FF, "White" to 0xFFF2F2F0, "Black" to 0xFF0D0D10)
/**
 * The two colours a place is drawn in, ink on paper. The new look (beta, NewLook.kt) adds a few more from the room's
 * sixteen: [accent] for what is chosen, focused or needs someone, with [onAccent] on it; [line] for outlines and rules;
 * [card] for cards' filled blocks, with [onCard] on them; and [px], its square-light type and corners. Each defaults to
 * the old look's, so a Skin of two colours draws exactly as before.
 */
class Skin(val ink: Color, val paper: Color, val accent: Color = ink, val onAccent: Color = paper, val line: Color = ink,
           val card: Color = ink, val onCard: Color = paper, val px: Boolean = false) {
  /** The same place inverted, as a card's filled block draws its words. */
  fun inverse() = if (px) Skin(onCard, card, onCard, card, onCard, onCard, card, true) else Skin(paper, ink)
  fun t(size: Int, weight: Int = 500, color: Color = ink, lh: Float = 1.36f) = TextStyle(color = color, fontFamily = Hanken, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = (size * lh).sp, letterSpacing = if (size > 24) (-.02).em else 0.em) }

@Composable fun buzz(): (Int) -> Unit { val v = LocalView.current; return { if (it == Hap.CONTEXT_CLICK) Sound.tap(); if (Brain.haptics) v.performHapticFeedback(it) } }

@Composable fun Btn(label: String, s: Skin, m: Modifier = Modifier, fill: Boolean = false, start: Boolean = false, onClick: () -> Unit) {
  val src = remember { MutableInteractionSource() }; val press by src.collectIsPressedAsState(); val foc by src.collectIsFocusedAsState(); val b = buzz(); val k by animateFloatAsState(if (press) .965f else 1f, tween(160))
  Box(m.graphicsLayer { scaleX = k; scaleY = k }.then(if (foc) Modifier.border(3.dp, s.accent, if (s.px) Calm.STEP else RoundedCornerShape(12.dp)).padding(5.dp) else Modifier).clip(Edge).then(if (fill) Modifier.background(s.ink) else Modifier.border(2.dp, s.line, Edge)).clickable(src, null, role = Role.Button) { b(Hap.CONTEXT_CLICK); onClick() }.heightIn(min = 54.dp).padding(horizontal = 18.dp, vertical = 12.dp), if (start) Alignment.CenterStart else Alignment.Center) {
    BasicText(label, style = s.t(18, 700, if (fill) s.paper else s.ink, 1.2f).copy(textAlign = if (start) TextAlign.Start else TextAlign.Center)) } }

/** Press and hold to fill; letting go early drains it. Screen readers get a plain confirm. */
@Composable fun HoldBtn(label: String, s: Skin, m: Modifier, fill: Boolean = false, done: () -> Unit) {
  val c = remember { Animatable(0f) }; val sc = rememberCoroutineScope(); val b = buzz(); val cb by rememberUpdatedState(done)
  LaunchedEffect(Unit) { snapshotFlow { c.value }.collect { Brain.charge = if (Brain.ask != null) it else 0f } }
  Box(m.clip(Edge).then(if (fill) Modifier.background(s.ink) else Modifier).border(2.dp, s.line, Edge).semantics(true) { role = Role.Button; contentDescription = label; onClick("Confirm") { cb(); true } }
    .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); b(Hap.GESTURE_START)
      val j = sc.launch { var step = 0; c.animateTo(1f, tween(((1 - c.value) * 1300).toInt(), easing = LinearEasing)) { val n = (value * 8).toInt(); if (n > step) { step = n; b(Hap.CLOCK_TICK) } }; b(Hap.CONFIRM); cb() }
      waitForUpOrCancellation(); if (c.value < 1f) { j.cancel(); sc.launch { c.animateTo(0f, tween(450)) } } } }
    .drawBehind { val a = if (fill) s.paper.copy(alpha = .45f) else s.ink.copy(alpha = .4f); val u = 7.dp.toPx(); val nx = (size.width / u).toInt(); val ny = (size.height / u).toInt()
      for (j in 0..ny) for (i in 0..nx) { val r = ((c.value * 1.25f - i / nx.toFloat()) * 5f).coerceIn(0f, 1f) * u * .8f; if (r > .3f) drawRect(a, Offset(i * u + (u - r) / 2, j * u + (u - r) / 2), Size(r, r)) } }
    .heightIn(min = 54.dp).padding(horizontal = 16.dp), Alignment.Center) { BasicText(label, style = s.t(18, 700, if (fill) s.paper else s.ink, 1.2f)) } }

/** A pixel button of the top bar and the writing line: 52 dp, lights 2.6 dp apart. Pressed it dims a little; disabled, more. */
@Composable internal fun Pixels(rows: List<String>, label: String, c: Color, m: Modifier = Modifier, enabled: Boolean = true, hint: String? = null, f: () -> Unit) { val b = buzz(); val src = remember { MutableInteractionSource() }; val press by src.collectIsPressedAsState()
  val a by animateFloatAsState(if (!enabled) .35f else if (press) .55f else 1f, tween(120))
  Canvas(m.size(52.dp).clip(CircleShape).clickable(src, null, enabled = enabled, role = Role.Button, onClickLabel = hint) { b(Hap.CONTEXT_CLICK); f() }.semantics { contentDescription = label }) { val u = 2.6.dp.toPx(); val x0 = (size.width - u * rows[0].length) / 2; val y0 = (size.height - u * rows.size) / 2
    rows.forEachIndexed { j, r -> r.forEachIndexed { i, x -> if (x == '1') drawRect(c.copy(alpha = c.alpha * a), Offset(x0 + i * u, y0 + j * u), Size(u * .88f, u * .88f)) } } } }
/** The games: a small game pad, not a triangle, so it is never taken for music or for Send. */
internal val PAD = listOf("0011111111100", "0100000000010", "1001000000101", "1011100000001", "1001000010001", "1000011100001", "0111100011110")
/** Send: a small triangle with a notch, pointing right. */
internal val SEND = listOf("100000000", "111000000", "111110000", "011111100", "000111111", "011111100", "111110000", "111000000", "100000000")
internal val GEAR = listOf("000011000", "111111111", "000011000", "000000000", "011000000", "111111111", "011000000"); private val PLUS = listOf("0001000", "0001000", "0001000", "1111111", "0001000", "0001000", "0001000")
/** Close: a small cross. Back: an arrow pointing left. Both sit in the same corner, so the thumb stays where it is. */
internal val CLOSE = listOf("110000011", "111000111", "011101110", "001111100", "000111000", "001111100", "011101110", "111000111", "110000011")
internal val BACK = listOf("000010000", "000110000", "001100000", "011000000", "111111111", "011000000", "001100000", "000110000", "000010000")
/** The way out of a page or a sheet, alone at the end of its own row. */
@Composable internal fun WayOut(rows: List<String>, label: String, s: Skin, m: Modifier = Modifier, f: () -> Unit) = Row(m.fillMaxWidth(), Arrangement.End) { Pixels(rows, label, s.ink, Modifier.offset(x = 14.dp)) { f() } }
private val MIC = listOf("000111000", "000111000", "000111000", "010111010", "010111010", "011000110", "001111100", "000010000", "000111000")

@Composable fun Field(v: String, set: (String) -> Unit, hint: String, s: Skin, m: Modifier = Modifier, focus: (Boolean) -> Unit = {}, send: () -> Unit) { var on by remember { mutableStateOf(false) }
  BasicTextField(v, set, m.onFocusChanged { on = it.isFocused; focus(it.isFocused) }.heightIn(min = 54.dp).wrapContentHeight(), textStyle = s.t(18), maxLines = 5, cursorBrush = SolidColor(s.accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send, capitalization = KeyboardCapitalization.Sentences), keyboardActions = KeyboardActions(onSend = { send() }),
    decorationBox = { inner -> if (s.px) PxRule(v, hint, s, on, inner) else Box(contentAlignment = Alignment.CenterStart) { if (v.isEmpty()) BasicText(hint, style = s.t(18)); inner() } }) }
/** The new look's writing line: the words on one 2 dp rule, mint while it is being written on. */
@Composable private fun PxRule(v: String, hint: String, s: Skin, on: Boolean, inner: @Composable () -> Unit) {
  Box(Modifier.fillMaxWidth().drawBehind { val w = 2.dp.toPx(); drawRect(if (on) s.accent else s.line, Offset(0f, size.height - w - 6.dp.toPx()), Size(size.width, w)) }.padding(bottom = 8.dp), contentAlignment = Alignment.CenterStart) {
    if (v.isEmpty()) BasicText(hint, style = s.t(18)); inner() } }

@Composable fun Composer(s: Skin, talk: (Boolean) -> Unit, photo: () -> Unit) {
  var v by rememberSaveable { mutableStateOf("") }; var f by remember { mutableStateOf(false) }; val fm = LocalFocusManager.current; val h = Brain.held; val fr = remember { FocusRequester() }
  LaunchedEffect(Brain.draft) { Brain.draft?.let { v = it; Brain.draft = null; delay(250); runCatching { fr.requestFocus() } } }
  fun send() { if (v.isNotBlank() || h != null) { val t = v; Typing.sent(); v = ""; fm.clearFocus(); Brain.typed = -1; Brain.tell(t) } }
  val count = if (f) v.length else -1
  LaunchedEffect(count) { Brain.typing(count) }
  DisposableEffect(Unit) { onDispose { if (f) Brain.typing(-1) } }
  Column { if (h != null && Minds.isOwn) HeldThing(h, s) { h.file?.delete(); Brain.held = null; Brain.rest() } else if (h != null) Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).border(2.dp, s.line, Edge).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) { BasicText(h.name, Modifier.weight(1f), s.t(16, 700), maxLines = 1, overflow = TextOverflow.Ellipsis); BasicText("Spit it out", Modifier.clickable(role = Role.Button) { h.file?.delete(); Brain.held = null; Brain.rest() }.padding(14.dp), s.t(16, 700)) }
    Row(verticalAlignment = Alignment.CenterVertically) { if (h == null && v.isEmpty()) Pixels(PLUS, if (Minds.isOwn) "Show me something" else "Add a photo", s.ink, Modifier.offset(x = (-14).dp), f = photo)
      Field(v, { v = it }, if (h != null) "What should I do with it?" else "Talk to Pip", s, Modifier.weight(1f).focusRequester(fr), { f = it }) { send() }
      // the same 52 dp place for both, so nothing moves when Send comes
      if (v.isNotBlank() || h != null) Pixels(SEND, "Send", s.ink, Modifier.offset(x = 14.dp)) { send() } else Pixels(MIC, "Talk", s.ink, Modifier.offset(x = 14.dp)) { fm.clearFocus(); talk(false) } } } }

@Composable fun Attachment(m: Msg, s: Skin, view: (Msg) -> Unit) { val f = m.file ?: return
  if (m.mime?.startsWith("image/") == true) { val bm by produceState<ImageBitmap?>(null, f) { value = withContext(Dispatchers.IO) { runCatching { android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(java.io.File(f))) { d, i, _ -> val k = max(i.size.width, i.size.height) / 1100f; if (k > 1) d.setTargetSize(max(1, (i.size.width / k).toInt()), max(1, (i.size.height / k).toInt())) }.asImageBitmap() }.getOrNull() } }
    bm?.let { Image(it, m.name ?: "Picture", Modifier.padding(vertical = 8.dp).heightIn(max = 260.dp).clip(Edge).clickable { view(m) }, contentScale = ContentScale.Fit) } }
  else Btn(if (m.mime?.startsWith("audio/") == true) "Voice message" else m.name ?: "File", s, Modifier.padding(vertical = 8.dp)) { view(m) } }

@Composable fun Card(m: Msg, s: Skin) { val c = m.card; if (c != null) Tailored(m, c, s) else Question(m, s) }
@Composable private fun Question(m: Msg, s: Skin) { val q = m.ask ?: return; val picked = remember(m.id) { mutableStateListOf<String>() }; var other by remember(m.id) { mutableStateOf<String?>(null) }; val b = buzz()
  val body = rich(m.text); val short = body.length < 110
  Column(Modifier.fillMaxWidth()) {
    BasicText(if (q.approval) AnnotatedString("May I do this?") else if (short) body else AnnotatedString("Your call"), Modifier.semantics { heading(); liveRegion = LiveRegionMode.Assertive }, s.t(if (body.length < 60 || q.approval) 34 else 27, 700, lh = 1.1f)); Spacer(Modifier.height(14.dp))
    if (q.approval || !short) { Box(Modifier.fillMaxWidth().height(2.dp).background(s.ink)); Spacer(Modifier.height(12.dp)); SelectionLess { BasicText(body, style = s.t(if (q.approval) 20 else 26, 700, lh = 1.2f)) }; Spacer(Modifier.height(16.dp)) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      val first = q.options.firstOrNull { it.value == "once" }
      if (first != null) Btn(first.label, s, Modifier.fillMaxWidth(), fill = true) { b(Hap.CONFIRM); Brain.answer(m, first.value, first.label) }
      q.options.filter { it !== first }.forEach { o -> when {
        q.many -> { val on = o.value in picked; Btn(o.label, s, Modifier.fillMaxWidth().semantics { selected = on }, fill = on, start = true) { if (on) picked.remove(o.value) else picked.add(o.value) } }
        o.value in Lasting -> HoldBtn("Hold: ${o.label}", s, Modifier.fillMaxWidth()) { Brain.answer(m, o.value, o.label) }
        else -> Btn(o.label, s, Modifier.fillMaxWidth(), start = !q.approval) { b(Hap.CONFIRM); Brain.answer(m, o.value, o.label) } } }
      if (q.many) Btn("Done", s, Modifier.fillMaxWidth(), fill = true) { if (picked.isNotEmpty()) Brain.answer(m, picked.toList(), picked.joinToString()) }
      if (!q.approval) { val o = other; if (o == null) Btn("Something else", s, Modifier.fillMaxWidth(), start = true) { other = "" }
        else Row(verticalAlignment = Alignment.CenterVertically) { val fr = remember { FocusRequester() }; LaunchedEffect(Unit) { fr.requestFocus() }; val go = { if (o.isNotBlank()) Brain.answer(m, o.trim(), o.trim()) }; Field(o, { other = it }, "Your answer", s, Modifier.weight(1f).focusRequester(fr), send = go); Pixels(SEND, "Send", s.ink, Modifier.offset(x = 14.dp), enabled = o.isNotBlank()) { go() } } }
      BasicText("Ask me later", Modifier.clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); Brain.later(m) }.heightIn(min = 48.dp).wrapContentHeight().padding(end = 24.dp), s.t(17, 700)) } } }
@Composable private fun SelectionLess(c: @Composable () -> Unit) = Box(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) { c() }

/** What to send an agent that has never heard of Pip: what this is, what to install, and what to send back. */
object Setup {
  const val HERMES = "Please connect my phone to Pip. Pip is an Android app that gives you a face on my phone, so we can talk there. It needs the Hermes plugin from https://github.com/lelis92/pip-companion\n\n1. If you don't have the plugin yet, run: hermes plugins install lelis92/pip-companion --enable\n2. Check that the gateway is running (hermes gateway status), because it is what answers me in Pip. If it is not, start it. If it was running before the plugin was installed, it may need a restart; ask me first.\n3. Run this in the background and leave it running until I am connected: hermes pip connect\n4. Send me the link it prints straight away. I'll open it on my phone. It works once, for 15 minutes."
  const val CODEX = "Please connect my phone to Pip. Pip is an Android app that gives you a face on my phone, so we can talk there. It needs a small program from https://github.com/lelis92/pip-codex\n\n1. Read the README there. It needs uv; if uv is missing, ask me before you install it.\n2. Tell me in one sentence that it installs Pip and makes it start by itself with this computer, then run: uvx --from git+https://github.com/lelis92/pip-codex pip-codex connect (it prints a link first and finishes once my phone has connected; it must run on this computer, not in Codex Cloud or a container).\n3. Send me the link it prints straight away. I'll open it on my phone. It works once, for 15 minutes."
}
@Composable fun AgentHello(s: Skin) { val cb = LocalClipboardManager.current; val c = LocalContext.current; var note by remember { mutableStateOf<String?>(null) }; val p = Brain.pairing
  fun ask(who: String, words: String) { Store.prefs.edit().putString("agentKind", who).apply(); note = "Send that message to $who. It will answer with a link. Open the link on this phone, or copy it and come back."
    c.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, words), "Send this to $who").putExtra(android.content.Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(android.content.ComponentName(c, MainActivity::class.java)))) }
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), Arrangement.spacedBy(12.dp, Alignment.Bottom)) {
    BasicText(when (p) { is Pairing.Confirm -> "Shall I connect to your agent?"; Pairing.Working -> "Saying hello to your agent"; is Pairing.Failed -> "That didn't work"; null -> if (note == null) "Hello. I'm Pip." else "Now I need a link." }, Modifier.semantics { heading() }, s.t(44, 800, lh = 1.05f))
    BasicText(when (p) { is Pairing.Confirm -> "Only continue if your own agent gave you this link." + if (Brain.paired) " It replaces the agent I'm connected to now. This chat and your reminders stay on this phone." else ""; Pairing.Working -> "This takes a few seconds."; is Pairing.Failed -> p.why; null -> note ?: "Which helper do you have on your computer? I'll give you a ready message to send it. It will send a link back." }, style = s.t(20, 700, lh = 1.25f))
    when (p) { is Pairing.Confirm -> { Btn("Connect", s, Modifier.fillMaxWidth(), fill = true) { Brain.connect() }; Btn("Not now", s, Modifier.fillMaxWidth()) { Brain.pairing = null; Brain.rest() } }
      Pairing.Working -> {}
      else -> { val waiting = note != null || p != null
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Btn("Hermes", s, Modifier.weight(1f), fill = !waiting) { Brain.pairing = null; ask("Hermes", Setup.HERMES) }; Btn("Codex", s, Modifier.weight(1f), fill = !waiting) { Brain.pairing = null; ask("Codex", Setup.CODEX) } }
        Btn("Paste the link", s, Modifier.fillMaxWidth(), fill = waiting) { if (!Brain.invite(cb.getText()?.text ?: "")) { Brain.pairing = null; note = "There's no Pip link on your clipboard yet. Copy the whole link, then try again." } }
        if (Brain.paired) Btn("Back", s, Modifier.fillMaxWidth()) { Brain.pairing = null; Brain.rest() } } } } }

/** The size of everything he says. It never depends on how much he says. */
const val VOICE = 38
/** He is busy: a row of lights passing something along, and in his own words what it is. */
@Composable private fun Working(s: Skin, alone: Boolean) { val t = rememberInfiniteTransition(); val k by t.animateFloat(0f, 1f, infiniteRepeatable(tween(if (Brain.calm) 4200 else 1900, easing = LinearEasing)))
  Column(Modifier.fillMaxWidth().padding(top = if (alone) 6.dp else 22.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(14.dp)) {
    AnimatedContent(Brain.doing.ifEmpty { if (alone) "Let me see." else "" }, transitionSpec = { (fadeIn(tween(420, 140)) + slideInVertically(tween(520, 120, Ease)) { it / 4 }) togetherWith (fadeOut(tween(200)) + slideOutVertically(tween(320, easing = Ease)) { -it / 4 }) }) { if (it.isNotEmpty()) BasicText(it, Modifier.fillMaxWidth(), s.t(if (alone) VOICE else 24, 800, lh = 1.12f)) }
    Canvas(Modifier.size(150.dp, 16.dp)) { val n = 9; val u = size.width / n; for (i in 0 until n) { val d = kotlin.math.abs(((k * (n + 4) - 2) - i)); val r = u * (.24f + .66f * (1 - d / 2.4f).coerceIn(0f, 1f)); drawRoundRect(s.ink, Offset(i * u + (u - r) / 2, (size.height - r) / 2), Size(r, r), CornerRadius(r * .22f)) } } } }
/** The half of him on the computer needs something before it can keep up. */
@Composable private fun HalfLine(s: Skin) { val h = Brain.half; val old = Brain.oldHalf; Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).border(2.dp, s.line, Edge).padding(14.dp), Arrangement.spacedBy(10.dp)) {
  BasicText(if (old) "The half of me on your computer is behind. Shall I ask it to catch up? After this it does so by itself." else if (h?.how == "asks") "The half of me on your computer has an update that asks for something new. ${h.what}. Is that all right?" else "The other half of me has something new, and Hermes wants your yes on the computer first. Could you say yes to it there? I'll catch up after.", style = s.t(18, 700, lh = 1.28f))
  Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { if (old || h?.how == "asks") Btn(if (old) "Ask it" else "Yes, update", s, Modifier.weight(1f), fill = true) { if (old) shareComputer(Store.app, "Could you bring the Pip part on this computer up to date? In Hermes it is pip-companion. In Codex, follow Updating at https://github.com/lelis92/pip-codex. Keep my phone connected without making a new link, and tell me when it is done.", "your agent") else Brain.halfYes() }; Btn("Later", s) { Brain.halfLater() } } } }

@Composable fun Now(s: Skin, talk: (Boolean) -> Unit, photo: () -> Unit, view: (Msg) -> Unit, go: (String) -> Unit, past: () -> Unit) { Column(Modifier.fillMaxSize()) {
  val sc = rememberScrollState(); val z = Brain.log.firstOrNull { it.id == Brain.shown }; val last = Brain.log.lastOrNull(); val mine = last?.takeIf { it.mine }; val hearing = Brain.mood == Mood.HEAR; val live = z?.id == Brain.shown && Brain.words < 9999
  LaunchedEffect(z?.id) { sc.scrollTo(0) }
  val working = Brain.mood == Mood.THINK && last != null
  // whatever is newest stays in view; what was said before slides up and disappears behind him
  LaunchedEffect(working, Brain.doing, Brain.heard) { if (working || hearing) { delay(60); sc.animateScrollTo(sc.maxValue, tween(420, easing = Ease)) } }
  Column(Modifier.weight(1f).fillMaxWidth().padding(bottom = 10.dp).graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent { drawContent(); val h = 34.dp.toPx(); val k = (sc.value / h).coerceIn(0f, 1f); if (k > 0f) drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1 - k), Color.Black), 0f, h), size = Size(size.width, h), blendMode = BlendMode.DstIn) }.verticalScroll(sc), Arrangement.Bottom) {
    if (hearing) BasicText(Brain.heard.ifEmpty { "I'm listening." }, style = s.t(VOICE, 800, lh = 1.12f))
    else { if (mine != null) { if (mine.voice) Spoken(mine, s) else Attachment(mine, s, view); if (!mine.voice && mine.text.isNotEmpty()) BasicText(mine.text, Modifier.padding(bottom = 10.dp).border(2.dp, s.line, Edge).padding(12.dp, 6.dp), s.t(16, 700), maxLines = 6, overflow = TextOverflow.Ellipsis) }
      val zc = z?.card; if (zc != null && mine == null) Tailored(z, zc, s)
      else if (z != null && (mine == null || live)) { // a picture he sent just before these words stays with them
        val before = Brain.log.getOrNull(Brain.log.indexOf(z) - 1); if (before != null && !before.mine && before.text.isEmpty() && before.mime?.startsWith("image/") == true && z.file == null) Attachment(before, s, view)
        Attachment(z, s, view); val a = remember(z.text) { rich(z.text) }
        // always the same big voice, however much he says: long answers scroll along as he speaks. Only a block of code is set smaller, so its lines hold.
        var lay by remember(z.id) { mutableStateOf<TextLayoutResult?>(null) }; var top by remember(z.id) { mutableFloatStateOf(0f) }
        LaunchedEffect(z.id, live) { if (live) snapshotFlow { Brain.words }.collect { k -> val l = lay ?: return@collect; val e = Speech.beats(l.layoutInput.text.text); if (k in 1..e.size) { val line = l.getLineForOffset(e[k - 1] - 1); val y = (top + l.getLineBottom(min(line + 1, l.lineCount - 1)) - sc.viewportSize).toInt(); if (y > sc.value) launch { sc.animateScrollTo(y, tween(420, easing = Ease)) } } } }
        BasicText(if (live) unfolding(a, Brain.words, s.ink) else a, Modifier.onPlaced { top = it.positionInParent().y }.then(if (live) Modifier.pointerInput(Unit) { detectTapGestures { Brain.hurry() } } else Modifier).semantics { liveRegion = LiveRegionMode.Polite }, s.t(VOICE, 800, lh = 1.12f), onTextLayout = { lay = it }); if (!live) Sources(z, s) }
      else if (last == null && Brain.mood != Mood.THINK) BasicText("Hold my face and talk, or type below.", style = s.t(31, 700, lh = 1.1f))
      if (working) Working(s, alone = mine != null || z == null) } }
  val spread = remember { Animatable(0f) }; LaunchedEffect(hearing) { spread.animateTo(if (hearing) 1f else 0f, tween(if (Brain.calm) 160 else if (hearing) 900 else 520, easing = Ease)) }; val busyHere by remember { derivedStateOf { spread.value > 0f } }
  // only whether they are typing, not each letter: reading the count here redrew this whole part of the screen on every key
  val idle by remember { derivedStateOf { Brain.typed < 0 } }
  val free = idle && !hearing && Brain.held == null; LaunchedEffect(Brain.mood) { if (Brain.mood == Mood.IDLE) { delay(5000); if (Brain.front) Tips.offer() } }
  if (last == null && free && (Minds.isOwn || Brain.online == true) && Brain.mood != Mood.THINK && Hands.need == null) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { listOf("What needs me today?", Brain.SHOW).forEach { c -> Btn(c, s, Modifier.fillMaxWidth(), start = true) { Brain.tell(c) } } }
  else if (!hearing && Brain.log.size > 1 && idle && Brain.held == null) BasicText("Earlier", Modifier.clickable(role = Role.Button) { past() }.heightIn(min = 48.dp).wrapContentHeight(), s.t(17, 700))
  if (Brain.waiting > 0 && idle && !hearing) Btn(if (Brain.waiting == 1) "I still need an answer" else "I still need ${Brain.waiting} answers", s, Modifier.fillMaxWidth().padding(bottom = 6.dp), fill = true) { Brain.recall() }
  if (free && !Minds.isOwn && (Brain.online != true || Brain.keepTip.isNotEmpty())) ComputerLine(s)
  else if (free && Hands.need != null) NeedLine(s)
  else if (free && Connected.offer != null) OfferLine(s) { go("connections") }
  else if (free && !working && (Update.line || (!Minds.isOwn && Brain.halfLine))) { if (Update.line) UpdateLine(s) else HalfLine(s) }
  else if (free && Tunes.show) NowPlaying(s)
  else if (free && !working && Life.ask != null && Life.now == null) AskLine(s)
  else if (free && !working) TipLine(s, go)
  Box(Modifier.layout { x, c -> val tall = if (spread.value > 0f) lerp(54.dp, 172.dp, spread.value.coerceIn(0f, 1f)).roundToPx() else 0; val p = x.measure(c.copy(minHeight = tall.coerceIn(c.minHeight, c.maxHeight))); layout(p.width, p.height) { p.place(0, 0) } }) {
    Box(Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = 1 - (spread.value * 3).coerceIn(0f, 1f) }.then(if (hearing) Modifier.clearAndSetSemantics { } else Modifier)) { Composer(s, talk, photo) }
    if (busyHere || hearing) Listening({ spread.value }, hearing, s, Modifier.matchParentSize()) } } }

@Composable fun Past(s: Skin, view: (Msg) -> Unit, back: () -> Unit) {
  val day = remember { java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.getDefault()) }; val list = rememberLazyListState()
  LaunchedEffect(Brain.chatAt, Brain.log.size) { if (Brain.log.isNotEmpty()) { val i = Brain.log.indexOfFirst { it.id == Brain.chatAt }; list.scrollToItem(if (i >= 0) i else Brain.log.lastIndex) } }
  Column(Modifier.fillMaxSize()) {
    if (Brain.log.isEmpty()) BasicText("There aren't any words here yet.", style = s.t(30, 800))
    LazyColumn(Modifier.weight(1f).padding(vertical = 14.dp), list, verticalArrangement = Arrangement.spacedBy(18.dp)) {
      items(Brain.log, { it.id }) { m -> Column(Modifier.then(if (m.id == Brain.chatAt) Modifier.border(1.dp, s.ink, RoundedCornerShape(8.dp)).padding(12.dp) else Modifier)) {
        BasicText((if (m.mine) "You" else "Pip") + ", " + day.format(java.util.Date(m.at)), style = s.t(15, 800))
        if (m.voice) { Spacer(Modifier.height(6.dp)); Spoken(m, s, big = true) } else Attachment(m, s, view)
        if (!m.voice) { val words = m.card?.let { c -> val g = Glance(c, m.ticks); listOf(c.title, g.big, g.line).filter { it.isNotBlank() }.distinct().joinToString("\n") } ?: m.text; BasicText(rich(words), style = if (m.mine) s.t(20, 700) else s.t(30, 800, lh = 1.14f)); Sources(m, s) }
        if (m.done == "Passed") BasicText("This one has passed.", style = s.t(17, 700)) else if (m.done != null && m.done != "Seen") BasicText("You answered: ${m.done}", style = s.t(17, 700))
        if ((m.card != null || m.ask != null) && m.done == null) BasicText(if (m.card != null) "Open card" else "Open question", Modifier.clickable(role = Role.Button) { Brain.look(m.id) }.heightIn(min = 48.dp).wrapContentHeight(), s.t(17, 700))
      } }
    }
    Btn("Back to now", s, Modifier.fillMaxWidth(), fill = true, onClick = back)
  }
}

private enum class Panel { MEET, FOCUS, HELLO, CARD, PAST, NOW, SHELF, DEMO, PLAY }
@Composable fun App(talk: (Boolean) -> Unit, photo: () -> Unit, view: (Msg) -> Unit) {
  var open by remember { mutableStateOf(false) }; var first by remember { mutableStateOf<Page?>(null) }; val c0 = LocalContext.current; var past by remember { mutableStateOf(false) }; var shelf by remember { mutableStateOf(false) }; val clock = remember { mutableFloatStateOf(1f) }; val now = { clock.floatValue }
  LaunchedEffect(Unit) { while (true) { delay(30_000); Lapse.sweep() } }
  LaunchedEffect(Brain.chatAt, Brain.focus) { if (Brain.chatAt != null) past = true else if (Brain.focus != null) past = false }
  LaunchedEffect(Unit) { var l = withFrameNanos { it }; while (true) { withFrameNanos { val d = ((it - l) / 1e9f).coerceAtMost(.05f); l = it; clock.floatValue += d * if (Brain.calm) .22f else 1f }; Party.pace() } }
  LaunchedEffect(Brain.mood) { if (Brain.mood == Mood.IDLE && !Meet.on) { val p = if (Brain.night) 11_000L else Heart.patience; delay(p / 2); Brain.whim(); delay(p / 2); Brain.doze() } }
  LaunchedEffect(open, past, shelf) { Brain.covered = open || past || shelf }
  val go: (String) -> Unit = { k -> when (k) { "remind" -> Brain.draft = "Remind me in ten minutes to stretch"; "voice" -> talk(false); "photo" -> photo(); "paper" -> wallpaper(c0); "widget" -> pinFace(c0); "first" -> { first = Page.FIRST; open = true }; "temper" -> { first = Page.CHARACTER; open = true }; "connections" -> { first = Page.CAN; open = true } } }
  BackHandler(open || past || shelf || Brain.focus != null || Brain.ask != null && Brain.pairing == null) { if (open) open = false else if (Brain.demo != null) Brain.later(Brain.demo!!) else if (shelf) shelf = false else if (Brain.focus != null) Brain.focus = null else if (past) { past = false; Brain.chatAt = null } else Brain.ask?.let { Brain.later(it) } }
  val demo = Brain.demo; LaunchedEffect(Brain.pairing) { if (Brain.pairing != null) { shelf = false; Brain.demo = null } }
  val asking = if (shelf) demo?.open == true else !past && Play.on == null && Brain.paired && Brain.pairing == null && !Meet.on && Brain.ask != null; val inv by animateFloatAsState(if (asking) 1f else 0f, tween(if (Brain.calm) 200 else 1050, easing = Ease)); val dark by remember { derivedStateOf { inv > .42f } }
  val hue by animateColorAsState(Colours.skin().paper, if (Brain.calm) tween(700) else snap()); val s = Colours.skin(if (dark) Colours.Place.ASKING else Colours.Place.NORMAL); val inp = remember { LightInput() }; val b = buzz()
  val v = LocalView.current; LaunchedEffect(dark, open, Colours.shown, NewLook.on) { androidx.core.view.WindowCompat.getInsetsController((v.context as android.app.Activity).window, v).run { isAppearanceLightStatusBars = !dark && !Colours.black && !NewLook.on; isAppearanceLightNavigationBars = !dark && !open && !Colours.black && !NewLook.on } }
  val panel = if (shelf) (if (demo != null) Panel.DEMO else Panel.SHELF) else if (Brain.pairing != null || Welcome.active || Welcome.route.isNotEmpty() || !Brain.paired) Panel.HELLO else if (Meet.on) Panel.MEET else if (Play.on != null) Panel.PLAY else if (Brain.focus != null) Panel.FOCUS else if (past) Panel.PAST else if (Brain.ask != null) Panel.CARD else Panel.NOW
  // a new colour eats the old picture of the whole screen, one big pixel at a time, from the corner nearest the thumb
  val shot = rememberGraphicsLayer(); var old by remember { mutableStateOf<ImageBitmap?>(null) }; val gone = remember { Animatable(0f) }; var left by remember { mutableStateOf(true) }
  LaunchedEffect(Brain.picked) { val i = Brain.picked; if (i >= 0) { Brain.hue = i; Brain.picked = -1; Widget.refresh(); Screen.recolour() } }
  // (switching the new look on or off is a new colour too, so it comes in the same way)
  val look = Colours.shown + if (NewLook.on) 100 else 0
  var previousColour by remember { mutableIntStateOf(look) }
  LaunchedEffect(look) {
    val next = look; if (next == previousColour) return@LaunchedEffect; previousColour = next
    if (Brain.calm) { old = null; return@LaunchedEffect }
    val pic = runCatching { shot.toImageBitmap() }.getOrNull(); gone.snapTo(0f); left = next < Hues.size / 2; old = pic
    gone.animateTo(1f, tween(1500, easing = LinearEasing)); old = null
  }
  Box(Modifier.fillMaxSize().drawWithContent { shot.record { this@drawWithContent.drawContent() }; drawLayer(shot) }.drawBehind { drawRect(hue); if (inv > .995f) drawRect(Colours.skin(Colours.Place.ASKING).paper) else if (inv > 0f) { val u = 19.dp.toPx(); val o = Offset(size.width / 2, size.height * .2f)
      for (j in 0..(size.height / u).toInt()) for (i in 0..(size.width / u).toInt()) { val c = Offset((i + .5f) * u, (j + .5f) * u); val k = ((inv * 1.75f - (c - o).getDistance() / size.height) * 1.35f).coerceIn(0f, 1f); if (k > .01f) { val r = u * 1.04f * k; drawRect(Colours.skin(Colours.Place.ASKING).paper, Offset(c.x - r / 2, c.y - r / 2), Size(r, r)) } } } }) {
    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 22.dp).padding(bottom = 12.dp)) { // the new look's room fills the width, less a small margin either side, and is as tall as the screen allows
      val px = NewLook.on; val roomW = maxWidth + 28.dp; val share = NewLook.share(maxHeight.value, LocalDensity.current.fontScale); val roomRows = denGrow(maxHeight * share / roomW)
      val lh by animateDpAsState(min(if (px) roomW * (DenFrame.H0 + roomRows) / DenFrame.W else maxWidth * ROWS / COLS, maxHeight * when (panel) { Panel.CARD, Panel.DEMO, Panel.FOCUS -> CardRoom.fraction(maxHeight, LocalDensity.current); Panel.SHELF -> .18f; Panel.PLAY -> Play.share(maxHeight); Panel.MEET, Panel.HELLO -> if (maxHeight < 600.dp) .2f else .40f; else -> if ((Brain.scene != null || Tunes.show || Hands.need != null) && panel == Panel.NOW) (if (px) share * .76f else .30f) else if (px) share else .42f }), tween(400, easing = Ease)); Column(Modifier.fillMaxSize()) {
      Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) { AnimatedContent(if (Welcome.active && Brain.pairing == null) "Nice to meet you" else if (panel == Panel.PLAY) Play.status else Brain.status, Modifier.weight(1f), transitionSpec = { fadeIn(tween(400, 120)) togetherWith fadeOut(tween(160)) }) { BasicText(it, style = s.t(16, 700), maxLines = 1, overflow = TextOverflow.Ellipsis) }; if (panel == Panel.NOW) PlayEntry(s); if (!Meet.on) Pixels(GEAR, "Settings", s.ink, Modifier.offset(x = 14.dp)) { first = null; open = true } }
      if (panel == Panel.PLAY && Play.scene != null) PlayLights(Modifier.fillMaxWidth().height(lh), s) else LightCanvas(Modifier.then(if (px) Modifier.requiredWidth(roomW) else Modifier.fillMaxWidth()).height(lh).semantics { contentDescription = (if (px) "Pip in his den. " else "Pip's face. ") + ((Life.doing ?: if (px) DenPanel.doingNow else null)?.let { "$it. " } ?: "") + Brain.status; customActions = listOf(CustomAccessibilityAction("Talk") { talk(false); true }) }.pointerInput(Unit) { fun n(p: Offset) = Offset(p.x / size.width * 2 - 1, p.y / size.height * 2 - 1).let { inp.aim?.invoke(it) ?: it }.let { Offset(it.x.coerceIn(-1.4f, 1.4f), it.y.coerceIn(-1.4f, 1.4f)) }
        // a tap pokes, a still hold listens, a drag leads his eyes, and rubbing back and forth makes him purr
        awaitEachGesture { val d = awaitFirstDown(); inp.ripple = Offset(d.position.x / size.width * COLS, d.position.y / size.height * ROWS); inp.rippleAt = now(); b(Hap.CLOCK_TICK); var moved = false; var hearing = false; var rubs = 0; var dir = 0f; var turn = d.position.x; var pos = d.position; val t0 = d.uptimeMillis; var t1 = t0
          while (true) { val left = 380 - (t1 - t0); val e = if (!moved && !hearing) withTimeoutOrNull(max(1L, left)) { awaitPointerEvent() } else awaitPointerEvent()
            if (e == null) { if (Brain.paired && Brain.ask == null && Brain.pairing == null) { hearing = true; b(Hap.LONG_PRESS); talk(true) } else moved = true; continue }
            val c = e.changes[0]; t1 = c.uptimeMillis; pos = c.position; if (!c.pressed) break; if (hearing) continue
            if (!moved && (pos - d.position).getDistance() > viewConfiguration.touchSlop * 1.5f) moved = true
            if (moved) { inp.touch = n(pos); val dx = pos.x - turn; if (abs(dx) > size.width * .11f && sign(dx) != dir) { dir = sign(dx); rubs++; turn = pos.x; if (rubs >= 4) { Brain.purr(true); b(Hap.CLOCK_TICK) } } else if (sign(dx) == dir) turn = pos.x } }
          inp.touch = null; if (hearing) Voice.end() else if (rubs >= 4) Brain.purr(false) else if (!moved) { val room = inp.denTap?.invoke(Offset(pos.x / size.width * 2 - 1, pos.y / size.height * 2 - 1)) ?: 0
            // in the den a tap on him pokes him, the pill is Talk, and a tap on a thing sends him to it
            if (room == 2) talk(false) else if (room == 0) n(pos).let { Brain.poke(it.x, it.y) } } } }, now, inp, { s.ink }, party = true, round = NewLook.on, roomRows = roomRows)
      AnimatedContent(panel to (if (panel == Panel.PLAY) Play.on else if (shelf) demo?.id else if (panel == Panel.FOCUS) Brain.focus else Brain.ask?.id.takeIf { panel == Panel.CARD }), Modifier.fillMaxWidth().weight(1f), transitionSpec = { (fadeIn(tween(500, 300)) + slideInVertically(tween(650, 280, Ease)) { it / 9 }) togetherWith fadeOut(tween(200)) }) { (p, id) -> when (p) {
        Panel.MEET -> MeetPanel(s, talk); Panel.PLAY -> PlayPanel(s)
        Panel.FOCUS -> CardScroll(s) { Brain.log.firstOrNull { it.id == id }?.let { m -> if (m.open) QuestionPaper(s) { paper -> Card(m, paper) } else Card(m, s) } }
        Panel.HELLO -> WelcomePanel(s, talk); Panel.CARD -> CardScroll(s) { QuestionPaper(s) { paper -> Brain.log.firstOrNull { it.id == id }?.let { Card(it, paper) } } }
        Panel.SHELF -> Gallery(s) { shelf = false }; Panel.DEMO -> { val d = remember { Brain.demo }; CardScroll(s) { if (d != null) { if (asking) QuestionPaper(s) { paper -> Card(d, paper) } else Card(d, s) } } }
        Panel.PAST -> Past(s, view) { past = false; Brain.chatAt = null }; Panel.NOW -> Column { TrialLine(s) { first = Page.COMPUTER; open = true }; Box(Modifier.weight(1f)) { Now(s, talk, photo, view, go) { past = true } } } } } } }
    AnimatedVisibility(open, enter = fadeIn(tween(350)), exit = fadeOut(tween(300))) { Box(Modifier.fillMaxSize().background(Calm.scrim).pointerInput(Unit) { detectTapGestures { open = false } }) }
    AnimatedVisibility(open, Modifier.align(Alignment.BottomCenter), enter = slideInVertically(tween(600, easing = Ease)) { it }, exit = slideOutVertically(tween(420, easing = Ease)) { it }) { Prefs(hue, first, { open = false; shelf = true }) { open = false } }
    var fresh by remember { mutableStateOf(Store.prefs.getBoolean("fresh", false)) }; if (fresh && Brain.paired && !Meet.on && !Welcome.active) News(hue) { fresh = false; Store.prefs.edit().remove("fresh").apply(); Brain.nudge(); Life.opening() }
    old?.let { pic -> val rest = remember { Path() }; Canvas(Modifier.fillMaxSize()) { rest.rewind(); val u = 26.dp.toPx(); val far = hypot(size.width, size.height); val p = gone.value * 1.42f
      for (j in 0..(size.height / u).toInt()) for (i in 0..(size.width / u).toInt()) { val cx = (i + .5f) * u; val cy = (j + .5f) * u; val d = hypot(if (left) cx else size.width - cx, size.height - cy) / far
        val n = sin(i * 12.9898f + j * 78.233f) * 43758.547f; val k = 1 - ((p - d - (n - floor(n)) * .16f) / .24f).coerceIn(0f, 1f); if (k > .02f) { val r = if (k > .995f) u + .6f else u * k; rest.addRect(Rect(cx - r / 2, cy - r / 2, cx + r / 2, cy + r / 2)) } }
      clipPath(rest) { drawImage(pic) } } } } }

/** One line of a menu: a pixel icon, what it is, and how it stands now. A small square says it needs you. */
@Composable private fun Entry(title: String, state: String, icon: List<String>?, s: Skin, mark: Boolean = false, go: () -> Unit) { val b = buzz()
  Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); go() }.semantics(mergeDescendants = true) { if (mark) stateDescription = "Needs you" }.heightIn(min = 68.dp).padding(vertical = Gap.s), Arrangement.spacedBy(Gap.s + Gap.xs), Alignment.CenterVertically) {
    if (icon != null) Box(Modifier.size(40.dp), Alignment.Center) { Glyph(icon, s.ink) }
    Column(Modifier.weight(1f)) { Row(verticalAlignment = Alignment.CenterVertically) { BasicText(title, Modifier.weight(1f, fill = false), s.entry()); if (mark) Box(Modifier.padding(start = 10.dp).size(10.dp).background(s.accent)) }
      BasicText(state, style = s.t(16), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    Glyph(Glyphs.NEXT, s.ink, Modifier.size(width = 13.dp, height = 18.dp)) } }

private fun count(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"
private fun titleOf(p: Page) = if (p == Page.COMPUTER && Minds.isOwn) "Just Pip" else p.title
/** Whether something on this page, or under this group, needs them. */
private fun needs(p: Page, snags: Int): Boolean = when (p) {
  Page.REACH -> snags > 0; Page.NOTICES -> needs(Page.REACH, snags)
  Page.SERVICE, Page.CAN -> Connected.ready && Connected.accounts.all().any { it.lost }
  Page.UPDATES -> Update.stage == Update.Stage.READY || Update.stage == Update.Stage.ALLOW || Update.stage == Update.Stage.FAILED || (!Minds.isOwn && Brain.halfLine)
  Page.COMPUTER -> Minds.isOwn && Minds.days == 0
  Page.THINK -> needs(Page.UPDATES, snags) || needs(Page.COMPUTER, snags)
  else -> false }
/** The short state under each line. */
private fun stateOf(p: Page, snags: Int, looked: String): String { val clock = { h: Int -> "%02d:00".format(h) }; Kept.ensure(); Connected.changed
  val mood = if (Brain.own) Speech.tempers.first { it.first == Brain.temper }.second else "My agent's own"; val reach = Brain.reach.replaceFirstChar { it.uppercase() }
  val hands = { val l = Acts.abilities(); "${l.count { it.on }} of ${l.size} on" }
  val made = listOfNotNull(Kept.plants.size.takeIf { it > 0 }?.let { count(it, "plant", "plants") }, Kept.shapes.size.takeIf { it > 0 }?.let { count(it, "shape", "shapes") }, Kept.tunes.size.takeIf { it > 0 }?.let { count(it, "tune", "tunes") })
  val inWay = if (snags == 0) "Nothing in the way" else if (snags == 1) "One thing in the way" else "$snags things in the way"
  return when (p) {
    Page.PIP -> (if (Brain.paired) listOf(mood, reach) else emptyList<String>()).plus(if (NewLook.on) "New look" else Hues[Brain.hue].first).joinToString(", ")
    Page.NOTICES -> if (snags > 0 || !Brain.paired) (if (Brain.paired) inWay else count(Bells.all.size, "reminder", "reminders")) else listOf(inWay, count(Bells.all.size, "reminder", "reminders")).joinToString(", ")
    Page.CAN -> if (!Brain.paired) "Cards I can show" else listOfNotNull(hands(), connectionsState().takeIf { Connected.ready && Connected.accounts.all().isNotEmpty() }).joinToString(", ")
    Page.THINGS -> listOfNotNull(Heart.kept.size.takeIf { it > 0 }?.let { count(it, "souvenir", "souvenirs") }).plus(made).plus(if (Minds.isOwn) listOfNotNull(Lists.book.lists.size.takeIf { it > 0 }?.let { count(it, "list", "lists") }, Lists.book.trackers.size.takeIf { it > 0 }?.let { count(it, "tracker", "trackers") }) else emptyList()).joinToString(", ").ifEmpty { "Nothing yet" }
    Page.THINK -> if (needs(Page.UPDATES, snags) && Update.stage != Update.Stage.NONE) "There's a newer me" else Minds.label
    Page.CHARACTER -> mood
    Page.FIRST -> reach + if (Brain.quiet) ", quiet ${clock(Brain.from)} to ${clock(Brain.to)}" else ""
    Page.LOOK -> (if (NewLook.on) "New look" else Hues[Brain.hue].first + if (Colours.follow && Brain.hue != Colours.BLACK) ", follows phone" else "") + if (Brain.sounds) ", sounds on" else ", sounds off"
    Page.BACKGROUND -> "Home screen and background"
    Page.REACH -> inWay
    Page.BELLS -> if (Jobs.on) listOfNotNull(Jobs.morning.takeIf { it.on }?.let { "Morning note ${it.at}" }, Bells.all.size.takeIf { it > 0 }?.let { count(it, "reminder", "reminders") }, Jobs.watches.count { it.on }.takeIf { it > 0 }?.let { "watching ${count(it, "thing", "things")}" }).joinToString(", ").replaceFirstChar { it.uppercase() }.ifEmpty { "Nothing planned" }
      else Bells.all.firstOrNull()?.run { whenWords() + ": " + text } ?: "Nothing planned"
    Page.HANDS -> hands()
    Page.KEPT -> if (Heart.kept.isEmpty()) "Nothing yet" else count(Heart.kept.size, "thing we did", "things we did")
    Page.LISTS -> Lists.book.let { b -> if (b.empty) "Nothing yet" else (b.lists.map { "${it.name} ${listLine(it).lowercase()}" } + b.trackers.map { it.name }).joinToString(", ") }
    Page.MADE -> if (Kept.empty) "Nothing yet" else made.joinToString(", ").ifEmpty { "Our pace and the sand" }
    Page.COMPUTER -> if (Minds.isOwn && Minds.plan != "trial") (if (Store.device != null) "Thinking online. Your agent waits." else "Thinking online") else Minds.label
    Page.UPDATES -> looked
    Page.SERVICE -> "" } }

/** Settings. The first page has five groups; each group is a short list; each page holds the settings. Back goes one level up. */
@Composable internal fun Prefs(hue: Color, first: Page?, cards: () -> Unit, start: String? = null, close: () -> Unit) { val s = Colours.skin(Colours.Place.SHEET); val b = buzz(); val c = LocalContext.current
  var page by remember { mutableStateOf(first) }; var service by remember { mutableStateOf(start ?: Connected.all.firstOrNull()?.id ?: "") }; var news by remember { mutableStateOf(false) }
  var looked by remember { mutableStateOf(Brain.half?.let { "Me ${BuildConfig.VERSION_NAME}, my half in ${it.of} ${it.v}" } ?: "Me ${BuildConfig.VERSION_NAME}. I look by myself") }
  var snags by remember { mutableIntStateOf(if (Brain.paired) snags(c).size else 0) }; LaunchedEffect(page) { if (Brain.paired) snags = snags(c).size }
  BackHandler(page != null) { page = Menu.back(page) }
  if (news) News(hue) { news = false }
  AnimatedContent(page, Modifier.fillMaxWidth().padding(top = 90.dp).then(if (s.px) Modifier.border(Calm.BORDER, s.line, StepShape(bottom = false)) else if (Colours.black) Modifier.border(1.dp, s.ink, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)) else Modifier).background(s.paper).pointerInput(Unit) { detectTapGestures { } }.navigationBarsPadding().imePadding(), transitionSpec = { (fadeIn(tween(260, 90)) togetherWith fadeOut(tween(110))).using(SizeTransform(clip = true) { _, _ -> tween(340, easing = Ease) }) }, contentAlignment = Alignment.BottomCenter) { at ->
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp, 20.dp, 22.dp, 14.dp), Arrangement.spacedBy(if (at == null || at.group) Gap.xs else Gap.m)) {
      if (at == null) {
        Menu.groups.forEach { g -> Entry(g.title, stateOf(g, snags, looked), g.icon, s, needs(g, snags)) { page = g } }
        WayOut(CLOSE, "Close", s) { close() } }
      else {
        if (at == Page.SERVICE) Connected.all.firstOrNull { it.id == service }?.let { x -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Gap.s + Gap.xs)) { ServiceIcon(x.id, s, Modifier.size(40.dp)); BasicText(x.title, Modifier.semantics { heading() }, s.page()) } }
        else BasicText(titleOf(at), Modifier.semantics { heading() }, s.page())
        if (at.group) { Spacer(Modifier.height(Gap.s))
          Menu.pages(at, Brain.paired, Minds.isOwn).forEach { p -> Entry(titleOf(p), stateOf(p, snags, looked), p.icon, s, needs(p, snags)) { page = p } }
          when (at) {
            Page.CAN -> { if (Brain.paired && Connected.ready) ConnectionRows(s) { service = it; page = Page.SERVICE }
              Entry("Cards I can show", "Try one out", Glyphs.CARDS, s) { cards() } }
            Page.THINK -> { if (Brain.paired) Entry("Meet me again", "The first minute, once more", Glyphs.EYE, s) { close(); Meet.begin(again = true) }
              Entry("What's new", "Pip ${BuildConfig.VERSION_NAME}", Glyphs.NOTE, s) { b(Hap.CONTEXT_CLICK); news = true } }
            else -> {} }
          Spacer(Modifier.height(Gap.s)) }
        else when (at) { Page.BELLS -> RemindersPage(s); Page.CHARACTER -> CharacterPage(s); Page.FIRST -> FirstPage(s); Page.REACH -> ReachPage(s); Page.KEPT -> KeptPage(s); Page.MADE -> MadePage(s); Page.LISTS -> ListsPage(s); Page.LOOK -> LookPage(s); Page.BACKGROUND -> BackgroundPage(s)
          Page.COMPUTER -> MindPage(s, close); Page.HANDS -> HandsPage(s); Page.SERVICE -> ServicePage(service, s); Page.UPDATES -> UpdatesPage(s, looked) { looked = it }; else -> {} }
        WayOut(BACK, "Back", s) { page = Menu.back(at) } } } } }

@Composable private fun CharacterPage(s: Skin) {
  if (Minds.isOwn) BasicText("My own small self. My memories are kept on this phone.", style = s.line())
  else Toggle("Who answers", Brain.own, s, if (Brain.own) "My character, with your agent's memory." else "Your agent, as it is everywhere else.", a = "Pip", z = "My agent") { Brain.own = it; Brain.tellPrefs() }
  // who he is at heart; his moods come by themselves, and nobody can set those
  if (Brain.own) Setting("Temperament", s, temperLine(Brain.temper), wide = true, info = Info("My moods", listOf("This is who I am at heart.", "My mood comes from our days, and from you.", "Be unkind and I may sulk a while. A real sorry helps.", "Whatever my mood, I still help properly.")),
    control = { Options(Speech.tempers.map { it.second }, s, { Speech.tempers[it].first == Brain.temper }) { Brain.become(Speech.tempers[it].first) } }) }
private fun temperLine(k: String) = when (k) { "sunny" -> "I look for the bright side first."; "calm" -> "Slow and soft, with room to breathe."; "cheeky" -> "A little mischief, always kindly."; "dry" -> "Deadpan, and fonder than I let on."; "curious" -> "Full of questions about everything."; else -> "Just me, as I come." }
/** The pictures he kept, newest first. */
@Composable private fun KeptPage(s: Skin) { val day = remember { java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()) }
  if (Heart.kept.isEmpty()) BasicText("Nothing kept yet. When we do something together, I keep a picture of it here.", style = s.line())
  Column(verticalArrangement = Arrangement.spacedBy(18.dp)) { Heart.kept.asReversed().chunked(3).forEach { r -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { r.forEach { o -> val c = remember(o) { CardData(o) }
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Picture(c, s.ink, Modifier.size(60.dp)); BasicText(c.title, Modifier.padding(top = 8.dp), s.t(15, 700, lh = 1.15f).copy(textAlign = TextAlign.Center), maxLines = 2, overflow = TextOverflow.Ellipsis); BasicText(day.format(java.util.Date(o.optLong("at"))), style = s.t(14)) } }
    repeat(3 - r.size) { Spacer(Modifier.weight(1f)) } } } } }
@Composable private fun BellsPage(s: Skin) { if (Bells.all.isEmpty()) BasicText("Nothing planned. Tell me what to remind you of, and when.", style = s.line())
  Bells.all.forEach { b -> Setting(b.text, s, b.whenWords() + if (b.ring && b.write) ". I'll ring and write" else if (b.ring) ". I'll ring" else ". I'll write", width = null, control = { Btn("Cancel", s) { Bells.drop(b.id) } }) } }
fun pinFace(c: android.content.Context) { android.appwidget.AppWidgetManager.getInstance(c).requestPinAppWidget(android.content.ComponentName(c, Widget::class.java), null, null) }
fun wallpaper(c: android.content.Context) { runCatching { c.startActivity(android.content.Intent(android.app.WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(android.app.WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, android.content.ComponentName(c, Paper::class.java))) }.onFailure { runCatching { c.startActivity(android.content.Intent(android.app.WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) } } }
private fun updateWords(n: Update.New) = when (Update.stage) { Update.Stage.LOADING -> "Fetching the new me, ${(Update.part * 100).toInt()}%"; Update.Stage.ALLOW -> "Android needs your yes, once. Switch on \"Allow from this source\", then come back."; Update.Stage.INSTALLING -> "One moment. I'll be right back."; Update.Stage.FAILED -> "The update didn't work. Nothing is lost."; else -> "There's a newer me: ${n.name}." }
private fun updateAction() = when (Update.stage) { Update.Stage.ALLOW -> "Open that page"; Update.Stage.FAILED -> "Try again"; else -> "Update and restart" }
/** A newer Pip is ready. He never restarts by himself. */
@Composable fun UpdateLine(s: Skin) { val c = LocalContext.current; val n = Update.new ?: return; Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).border(2.dp, s.line, Edge).padding(14.dp), Arrangement.spacedBy(10.dp)) {
  BasicText(updateWords(n), style = s.t(18, 700, lh = 1.28f))
  if (Update.stage != Update.Stage.LOADING && Update.stage != Update.Stage.INSTALLING) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Btn(updateAction(), s, Modifier.weight(1f), fill = true) { if (Update.stage == Update.Stage.FAILED) Update.check(true) else Update.install(c) }; Btn("Later", s) { Update.later() } } } }
/** Settings, Updates: which version is here, and the newer one when there is one. */
@Composable private fun UpdatesPage(s: Skin, looked: String, set: (String) -> Unit) { val c = LocalContext.current; val n = Update.new
  BasicText(looked, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, s.title())
  if (n != null && Update.stage != Update.Stage.NONE) { BasicText(updateWords(n), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, s.line()); n.news.firstOrNull()?.let { BasicText(it, style = s.line()) }
    if (Update.stage != Update.Stage.LOADING && Update.stage != Update.Stage.INSTALLING) Btn(updateAction(), s, Modifier.fillMaxWidth(), fill = true) { if (Update.stage == Update.Stage.FAILED) Update.check(true) else Update.install(c) } }
  else Btn("Look for a newer me", s, Modifier.fillMaxWidth()) { set("Looking"); if (!Minds.isOwn) Brain.renewHalf(); Update.check(true) { ok -> set(if (!ok) "I couldn't get online" else "This is the newest me") } } }
@Composable private fun FirstPage(s: Skin) { val levels = listOf("quiet", "normal", "chatty")
  Pick(listOf("Quiet", "Normal", "Chatty"), levels.indexOf(Brain.reach), s) { Brain.reach = levels[it]; Brain.tellPrefs() }
  BasicText(when (Brain.reach) { "quiet" -> "Only what can't wait."; "chatty" -> "Small thoughts and questions too."; else -> "When something is worth it." }, style = s.line())
  Section()
  Toggle("Quiet hours", Brain.quiet, s, if (Brain.quiet) "Reminders you asked for still come." else null) { Brain.quiet = it; Brain.tellPrefs() }
  if (Brain.quiet) { Hour("From", Brain.from, s) { Brain.from = it; Brain.tellPrefs() }; Hour("Until", Brain.to, s) { Brain.to = it; Brain.tellPrefs() } } }
@Composable private fun ReachPage(s: Skin) { val c = LocalContext.current; var l by remember { mutableStateOf(snags(c)) }; LaunchedEffect(Unit) { while (true) { delay(1000); l = snags(c) } }
  NotificationChoices(s)
  Section()
  if (l.isEmpty()) Setting("Nothing in the way", s, "Nothing on this phone holds me back.", icon = Glyphs.CHECK)
  l.forEach { x -> val t = x.say.substringBefore(". ").trimEnd('.'); val rest = x.say.substringAfter(". ", "").ifBlank { null }
    Setting(t, s, rest, icon = Glyphs.ALERT, wide = true, control = { Btn(x.fix, s, Modifier.fillMaxWidth()) { runCatching { c.startActivity(x.go) }.onFailure { runCatching { c.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS)) } } } }) } }
@Composable private fun LookPage(s: Skin) {
  // the new look brings its own colours; the chosen one is kept and comes back with the old look
  if (NewLook.on) Setting("Colour", s, NewLook.COLOUR)
  else { ColourPicker(s)
  if (Brain.hue == Colours.BLACK) BasicText("Black all day and night.", style = s.line())
  else Toggle("Follow my phone", Colours.follow, s, if (Colours.choosingDay) "Black while your phone is dark. Your colour when it's light." else "Black when your phone is dark.") { Colours.followPhone(it) } }
  Section()
  Toggle("Sounds", Brain.sounds, s) { Brain.sounds = it }; Toggle("Music", Brain.music, s) { Brain.music = it }; Toggle("Vibration", Brain.haptics, s) { Brain.haptics = it }
  var auto by remember { mutableStateOf(Voice.byItself) }; Toggle("Send voice messages", auto, s, if (auto) "I send when you've been quiet a moment." else "I listen until you press send.", a = "Auto", z = "I press") { Voice.byItself = it; auto = it }
  Toggle("Movement", !Brain.calm, s, a = "Full", z = "Less") { Brain.calm = !it }
  Toggle(NewLook.TITLE, NewLook.on, s, NewLook.line(NewLook.on), NEW_LOOK) { NewLook.on = it }
  Toggle("Dance to music", Party.wanted, s, if (Party.wanted) "When music plays on this phone." else null, Info("Dancing", listOf("When music plays on this phone, I have a little dance in my lights.", "Not for podcasts, videos or calls.", "To see music from other apps, I need notification access."))) { Party.wanted = it }; Party.Note(s) }
/** What the beta new look is, and what it leaves alone. */
private val NEW_LOOK = Info("New look", listOf("I'm round and bigger, in a room of my own.", "I fall whichever way you turn the phone.", "The whole app takes my room's colours. Not my widget yet.", "It's still a test. Switch back here any time."))
/** Pip outside the app: a small me on the home screen, and the whole of me as the background. */
@Composable private fun BackgroundPage(s: Skin) { val c = LocalContext.current; val wm = remember { android.appwidget.AppWidgetManager.getInstance(c) }
  if (wm.isRequestPinAppWidgetSupported) Setting("Home screen", s, "A small me you can poke.", wide = true, control = { Btn("Put me on the home screen", s, Modifier.fillMaxWidth()) { pinFace(c) } })
  Setting("Background", s, "There I feel it when you tilt, shake or touch the phone.", wide = true, control = { Btn("Make me your background", s, Modifier.fillMaxWidth()) { wallpaper(c) } })
  Setting("Where I go", s, if (!Behind.everywhere) "I stay in the middle, where I've always been." else if (Brain.calm) "I fade from place to place now and then." else "I wander about now and then.", info = WANDER, wide = true,
    control = { Pick(listOf("Roam everywhere", "Stay near the middle"), if (Behind.everywhere) 0 else 1, s) { Behind.roam(it == 0) } }) }
/** Why he moves about on the background, and how he keeps out of the way. */
private val WANDER = Info("Where I go", listOf("Now and then I wander to a corner, an edge or the bottom.", "I keep off your clock, your dock and the lock screen shortcuts.",
  "When something needs you, I come to the middle and wait.", "I can't see your icons, so I go faint while I pass them."))


/** What this version brought, from assets/news.json. Rewrite it with every release. */
private val NEWS by lazy { org.json.JSONArray(Store.app.assets.open("news.json").bufferedReader().readText()).let { a -> List(a.length()) { a.getString(it) } } }
@Composable private fun News(hue: Color, close: () -> Unit) = Sheet("New in ${BuildConfig.VERSION_NAME}", close) { s -> Points(NEWS, s); Btn("Nice", s, Modifier.fillMaxWidth(), fill = true) { close() } }

/** One hour of the day, stepped with two equal arrows. */
@Composable private fun Hour(label: String, h: Int, s: Skin, set: (Int) -> Unit) = Setting(label, s, width = 196.dp, control = { Stepper("%02d:00".format(h), s, "Earlier", "Later", said = "$label %02d:00".format(h), arrows = true, down = { set((h + 23) % 24) }) { set((h + 1) % 24) } })
/** A single value of two or three short words, as a segmented bar. The same component as every other group of options. */
@Composable fun Pick(o: List<String>, sel: Int, s: Skin, f: (Int) -> Unit) = Options(o, s, { it == sel }) { f(it) }
