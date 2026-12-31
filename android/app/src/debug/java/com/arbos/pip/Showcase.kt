package com.arbos.pip

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*

/**
 * Debug builds only: every settings page, sheet and group of options on its own, so all of them can be photographed in one go
 * (android/tools/calm-shots.sh).
 *   adb shell am start -n com.arbos.pip/.Showcase --es page LOOK --ei hue 0 --ef scale 1.3
 * page: index, menu, a Page name (PIP, CHARACTER, SERVICE, ...), grids, icons, or a sheet: sheet-connect, sheet-info, sheet-ability, sheet-news.
 * His own life (Life.kt): page life plays a scene on his real face (--es scene pebbles, pebbles-fall, lenses, reading,
 *   goodnight, morning); page life-strip draws one as a frame strip of eight moments (--es scene ..., --ez calm true for reduced motion).
 * service: gmail or gcal for SERVICE. state: a comma list of agent, unpaired, data, connected, lost.
 */
class Showcase : ComponentActivity() {
  override fun onCreate(b: Bundle?) { super.onCreate(b); enableEdgeToEdge(); show() }
  override fun onNewIntent(i: android.content.Intent) { super.onNewIntent(i); setIntent(i); show() }
  private fun show() { val i = intent; val page = i.getStringExtra("page") ?: "index"
    if (page == "life") { Life.demo(i.getStringExtra("scene") ?: "pebbles"); startActivity(android.content.Intent(this, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)); finish(); return }
    val state = (i.getStringExtra("state") ?: "").split(",").filter { it.isNotBlank() }.toSet()
    Brain.hue = i.getIntExtra("hue", 0).coerceIn(0, Hues.lastIndex); if (Colours.follow) Colours.followPhone(false)
    Brain.paired = "unpaired" !in state; if (Brain.host.isBlank() || Brain.host == "your computer") Brain.host = "the laptop"
    if ("data" in state && Bells.all.none { it.id == "showcase-bell" }) Bells.set(Bell("showcase-bell", System.currentTimeMillis() + 26 * 3_600_000L, "Water the basil", false, true, "none"))
    ConnectSay.check = false
    if (Connected.ready) { Connected.accounts.all().forEach { Connected.accounts.drop(it.service, it.email) }
      if ("connected" in state || "lost" in state) { Connected.accounts.put(Linked("gmail", "anna@example.org", Level.LOOK, emptySet(), lost = "lost" in state)); Connected.accounts.put(Linked("gcal", "anna@example.org", Level.DO, emptySet())) }
      Connected.changed++ }
    val scale = i.getFloatExtra("scale", 1f); val service = i.getStringExtra("service")
    setContent { val d = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) { val s = Colours.skin(); val sheet = Colours.skin(Colours.Place.SHEET)
        Box(Modifier.fillMaxSize().background(s.paper)) {
          @Composable fun Scrim(c: @Composable () -> Unit) = Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0x99000000))) { Box(Modifier.align(Alignment.BottomCenter)) { c() } }
          when (page) {
            "index" -> Index(s)
            "watch" -> Watching(s, state)
            "morning" -> Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp), Arrangement.spacedBy(Gap.m)) { MorningShow(s, state) }
            "bar" -> Bar(s)
            "lights" -> LightsBoth(s, i.getStringExtra("pattern") ?: "face")
            "life-strip" -> LifeStrip(s, i.getStringExtra("scene") ?: "pebbles", i.getBooleanExtra("calm", false))
            "lightcheck" -> LightCheck(s)
            "grids" -> Column(Modifier.fillMaxSize().background(sheet.paper).statusBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp), Arrangement.spacedBy(Gap.m)) { Groups(sheet) }
            "icons" -> Column(Modifier.fillMaxSize().background(sheet.paper).statusBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp), Arrangement.spacedBy(Gap.m)) { Icons(sheet) }
            "menu" -> Scrim { Prefs(s.paper, null, {}) {} }
            "sheet-connect" -> { Scrim { Prefs(s.paper, Page.CAN, {}) {} }; Connected.all.firstOrNull()?.let { c -> Connecting(c, Level.LOOK, sheet) { } } }
            "sheet-info" -> { Scrim { Prefs(s.paper, Page.LOOK, {}) {} }; InfoSheet(Info("Dancing", listOf("When music plays on this phone, I have a little dance in my lights.", "Not for podcasts, videos or calls.", "To see music from other apps, I need notification access."))) { } }
            "sheet-ability" -> { Scrim { Prefs(s.paper, Page.HANDS, {}) {} }; Acts.abilities().firstOrNull { !it.on && it.need != null }?.let { AbilitySheet(it, sheet) { } } }
            else -> { val p = Page.entries.firstOrNull { it.name == page }; Scrim { Prefs(s.paper, p, {}, service) {} } }
          } } } } }
}

/** One of his scenes as eight moments side by side, worked out frame by frame at 60 a second: the strips the versions are compared by. */
@Composable private fun LifeStrip(s: Skin, name: String, calm: Boolean) {
  val (sc, times) = remember(name, calm) { when (name) {
    "pebbles-fall" -> Pebbles(calm, false, walkIn = true).let { it to listOf(.3f, 3.7f, 4.6f, 5.6f, 5.95f, 6.25f, 6.5f, it.lineAt + .3f) }
    "lenses" -> Lenses(calm) to listOf(.2f, .6f, 1f, 1.6f, 2.3f, 3.3f, 4.5f, 6.3f)
    "reading" -> Reading(calm, listOf(1f, .85f, 1f, .6f, .95f, 1f, .7f, 1f, .9f, .5f)) to listOf(.3f, .9f, 1.6f, 4f, 7f, 10f, 13f, 16f)
    "goodnight" -> Goodnight(calm) to listOf(.3f, .8f, 1.6f, 2.3f, 2.9f, 3.6f, 4.6f, 5.2f)
    "morning" -> Morning(calm) to listOf(.3f, 1f, 1.9f, 2.4f, 2.85f, 3.2f, 3.66f, 4.6f)
    // a scene of his days by its story name (light:notice, hum:tune), eight moments across it
    else -> if (':' in name || name == "meet") (DaysScenes.make(name, calm) ?: DayMeet(calm)).let { sc -> sc to List(8) { (it + .5f) * sc.length / 8.5f } }
    else Pebbles(calm, true, walkIn = true) to listOf(.3f, 1f, 1.35f, 2.3f, 3.7f, 4.6f, 5.4f, 6.6f) } }
  // one panel per picture: a panel's shader is shared by everything it has drawn in a frame
  val frames = remember(sc) { LightFace().strip(sc, times) }; val panels = remember { List(8) { LightPanel() } }
  Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp), Arrangement.spacedBy(Gap.s)) {
    BasicText(name + if (calm) ", reduced motion" else "", style = s.t(20, 800))
    frames.chunked(2).forEachIndexed { r, pair -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap.s)) { pair.forEachIndexed { c, f -> Column(Modifier.weight(1f)) {
      Canvas(Modifier.fillMaxWidth().aspectRatio(COLS / ROWS.toFloat())) { panels[r * 2 + c].draw(this, s.ink, f) }
      BasicText("%.1f s".format(times.sorted()[r * 2 + c]), style = s.t(13, 700)) } } } } } }

/** The same lights drawn the old way (one rounded square at a time, above) and by LightPanel (below), to compare pixels.
 *  pattern: face (a still, settled face) or ramp (every brightness from 0 to 1 once). */
@Composable private fun LightsBoth(s: Skin, pattern: String) {
  val out = remember(pattern) { if (pattern == "ramp") FloatArray(COLS * ROWS) { it / (COLS * ROWS - 1f) } else LightFace().still(Pose()) }
  val panel = remember { LightPanel() }
  Column(Modifier.fillMaxSize().statusBarsPadding().padding(22.dp), Arrangement.spacedBy(Gap.m)) {
    Canvas(Modifier.fillMaxWidth().aspectRatio(COLS / ROWS.toFloat())) { val sz = kotlin.math.min(size.width / COLS, size.height / ROWS); val ox = (size.width - sz * COLS) / 2; val oy = (size.height - sz * ROWS) / 2
      for (j in 0 until ROWS) for (k in 0 until COLS) { val r = sz * .90f * out[j * COLS + k]; drawRoundRect(s.ink, androidx.compose.ui.geometry.Offset(ox + k * sz + (sz - r) / 2, oy + j * sz + (sz - r) / 2), androidx.compose.ui.geometry.Size(r, r), androidx.compose.ui.geometry.CornerRadius(r * .22f)) } }
    Canvas(Modifier.fillMaxWidth().aspectRatio(COLS / ROWS.toFloat())) { panel.draw(this, s.ink, out) } } }

/** Proof that the face's shortcuts (the feature bound, the air tables) change no light: many expressions at several
 *  times, worked out with and without them. */
@Composable private fun LightCheck(s: Skin) {
  val poses = listOf(Pose(), Pose(joy = 1f, mw = 5.2f, curve = 2.4f, open = .7f), Pose(spin = 1f, mw = 3.4f), Pose(lx = 6f, ly = 4f, brow = 1f, bL = 1.5f, bR = -1f),
    Pose(lx = -6.2f, ly = -3.4f, tilt = .3f, brow = 1f, bL = 1.3f, bR = 1.3f), Pose(hL = 4.5f, hR = 4.5f, w = 3f, open = 2.8f, mw = 5.4f, curve = -1.5f), Pose(lid = .42f, slope = .42f, mw = 3.6f),
    Pose(x = -6.5f, y = -3.4f, tilt = -.13f, lx = 4.6f), Pose(hL = .42f, hR = .42f, joy = .85f), Pose(mx = 2.4f, my = 1f, curve = 2.6f, open = 1.9f, mw = 4.8f), Pose(joy = .5f, spin = .5f, brow = 1f, bL = -.9f, bR = 1.2f))
  val result = remember { var worst = 0f; var n = 0
    for (p in poses) for (t in listOf(2f, 517.3f, 4031.9f)) { val a = LightFace().still(p, t); val b = LightFace().apply { exhaustive = true }.still(p, t)
      for (q in a.indices) worst = kotlin.math.max(worst, kotlin.math.abs(a[q] - b[q])); n++ }
    "$n faces, largest difference in any light: ${"%.7f".format(worst)}" }
  Column(Modifier.fillMaxSize().statusBarsPadding().padding(22.dp)) { BasicText(result, style = s.t(30, 800)) } }

@Composable private fun Index(s: Skin) = Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp), Arrangement.spacedBy(Gap.s)) {
  BasicText("Showcase", Modifier.semantics { heading() }, s.page())
  BasicText("Open with --es page NAME: menu, grids, icons, sheet-connect, sheet-info, sheet-ability, " + Page.entries.joinToString { it.name }, style = s.line()) }

/** Every group of options in the games, the first minute and the settings, drawn with the one shared component. */
@Composable private fun Groups(s: Skin) { var mood by remember { mutableIntStateOf(3) }; var seed by remember { mutableIntStateOf(1) }; val wants = remember { mutableStateListOf("Mail") }; var shape by remember { mutableIntStateOf(1) }
  Setting("Temperament", s, "Six, two rows of three.", wide = true, control = { Options(Speech.tempers.map { it.second }, s, { it == mood }) { mood = it } })
  Setting("Next seed", s, "Five: three and two in the middle.", wide = true, control = { Options(Garden.KINDS.map { it.second }, s, { it == seed }) { seed = it } })
  Setting("Off your mind", s, "Six, any number on.", wide = true, control = { Options(Meet.WANTS, s, { Meet.WANTS[it] in wants }, kind = Choice.MANY) { val w = Meet.WANTS[it]; if (w in wants) wants.remove(w) else wants.add(w) } })
  Setting("Our tunes", s, "Things to do, not choices.", wide = true, control = { Options(listOf("3 Dec", "12 Dec", "20 Dec", "Yesterday", "Today").map { "From $it" }, s, { false }, kind = Choice.DO) { } })
  Setting("Our shapes", s, "Names people gave.", wide = true, control = { Options(listOf("Kite", "The little bear", "No name yet", "Ladle"), s, { it == shape }) { shape = it } })
  Setting("Breathing", s, wide = true, control = { Stepper("4 in\n6 out", s, "Slower", "Quicker", down = { }) { } })
  Setting("Quiet from", s, width = 196.dp, control = { Stepper("22:00", s, "Earlier", "Later", arrows = true, down = { }) { } })
  Setting("Colours", s, wide = true, control = { ColourPicker(s) })
  Toggle("A setting with two answers", true, s, "One short line.") { } }

@Composable private fun Icons(s: Skin) {
  BasicText("Pip's pictures", style = s.page())
  listOf(Glyphs.SMILE, Glyphs.BELL, Glyphs.HAND, Glyphs.HEART, Glyphs.BULB, Glyphs.CHAT, Glyphs.SWATCH, Glyphs.IMAGE, Glyphs.ALARM, Glyphs.PHONE, Glyphs.SPARKLES, Glyphs.LAPTOP, Glyphs.DOWNLOAD, Glyphs.CARDS, Glyphs.EYE, Glyphs.NOTE,
    Glyphs.LINK_OUT, Glyphs.MUSIC, Glyphs.CALENDAR, Glyphs.ZAP, Glyphs.POINTER, Glyphs.MIC, Glyphs.LEAF, Glyphs.MOON, Glyphs.WAVES, Glyphs.CHECK, Glyphs.ALERT, Glyphs.INFO, Glyphs.MAIL, Glyphs.PLUG).chunked(6).forEach { r ->
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { r.forEach { Box(Modifier.size(44.dp), Alignment.Center) { Glyph(it, s.ink) } } } }
  BasicText("Services on this phone", style = s.title())
  Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { listOf("gmail", "gcal").forEach { ServiceIcon(it, s, Modifier.size(40.dp)) } } }

/** The top bar and the writing line on the main screen: Play and settings, then Send and Talk. */
@Composable private fun Bar(s: Skin) { LaunchedEffect(Unit) { Brain.draft = "See you at eight" }
  Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 22.dp), Arrangement.spacedBy(24.dp)) {
    Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) { BasicText("Here", Modifier.weight(1f), s.t(16, 700)); PlayEntry(s); Pixels(GEAR, "Settings", s.ink, Modifier.offset(x = 14.dp)) { } }
    Spacer(Modifier.height(200.dp))
    Composer(s, { }, { })
    Composer(s, { }, { }) } }

/** Watching, in every state, through the real chat card (Tailored). state: empty, waiting, found, failed, finished, words, sk; b for the rejected version. */
@Composable private fun Watching(s: Skin, state: Set<String>) { val sk = "sk" in state
  val seen = listOf(189.0, 184.0, 184.0, 179.0, 176.0, 176.0, 172.0, 169.0, 166.0, 162.0)
  val now = System.currentTimeMillis(); val base = WatchRules.Watch("wshow", if (sk) "modrá lampa" else "the blue lamp", "https://shop.example/lamp", null, "below", 150.0, null, "€", 6, now + 20 * 86_400_000L, now - 10 * 86_400_000L, if (sk) "sk" else "en", now, "162", null, 0, emptyList(), "on", 10, 1, now, seen)
  val (w, kind) = when { "found" in state -> base.copy(value = "149", seen = seen + listOf(158.0, 149.0), state = "met", checks = 12) to "met"
    "failed" in state -> base.copy(state = "stuck", fails = 3, checks = 13) to "stuck"
    "finished" in state -> base.copy(value = "157", seen = listOf(166.0, 164.0, 165.0, 161.0, 159.0, 162.0, 160.0, 158.0, 161.0, 157.0, 159.0, 157.0, 158.0, 157.0), state = "ended", checks = 14) to "ended"
    "words" in state -> base.copy(what = if (sk) "lístky na koncert" else "concert tickets", cond = "appears", target = null, word = if (sk) "V predaji" else "Tickets on sale", unit = "", value = "yes", seen = emptyList(), state = "met", checks = 9) to "met"
    "changed" in state -> base.copy(what = if (sk) "lístky na koncert" else "Lumo tickets", cond = "changes", target = null, unit = "", value = if (sk) "V predaji od dnes" else "Tickets on sale now", seen = emptyList(), checks = 6) to "changed"
    "empty" in state -> base.copy(value = null, seen = emptyList(), checks = 0, cond = "appears", target = null, word = "x", unit = "") to "on"
    else -> base to "on" }
  val said = if (kind == "on") (if (sk) "Sledujem: ${w.what}." else "Watching ${w.what} for you.") else WatchRules.message(kind, w, w.lang)
  val m = Msg("show-" + kind, false, said, card = CardData(WatchArt.card(w, kind, said)))
  Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp), Arrangement.spacedBy(Gap.l)) {
    if ("b" in state) { BasicText(w.what, style = s.t(36, 700, lh = 1.08f)); WatchArt.BoardB(WatchArt.Board.of(w).copy(moment = kind), s, w.lang) }
    else if ("empty" in state) { BasicText("Reminders", style = s.page()); WatchArt.Line(WatchArt.Board("appears", null, "", emptyList(), "on", null, null, 0, "on"), s, small = true); BasicText("Nothing planned or watched. Ask me, and I'll keep it here.", style = s.line()) }
    else Tailored(m, m.card!!, s) } }

@Composable private fun MorningShow(s: Skin, state: Set<String>) { val sk = "sk" in state; val z = java.time.ZonedDateTime.now().withHour(7).withMinute(30)
  val rem = if ("free" in state) emptyList() else listOf(z.withHour(9).withMinute(0) to (if (sk) "vyniesť smeti" else "put the bins out"), z.withHour(18).withMinute(0) to (if (sk) "zavolať mame" else "call Mum"))
  val day = MorningRules.Day("Sam", rem, null, null, listOf("the blue lamp"))
  val text = if ("plain" in state || true) MorningRules.plain(day, if (sk) "sk" else "en") else ""
  val m = Msg("show-morning", false, text, card = CardData(WatchArt.morningCard(day, z, if (sk) "sk" else "en", text)))
  Tailored(m, m.card!!, s) }
