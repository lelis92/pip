package com.arbos.pip

import android.view.HapticFeedbackConstants as Hap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

/*
 * The calm parts every settings page, sheet and group of options is built from. The rules are in DESIGN.md at the
 * root of the repository: one thing per page matters most, a setting is a title, at most one short line and one
 * control, longer words wait behind a small info button, and options are equal cells in a symmetrical grid.
 */

/** The only spaces between things. A page uses Gap.m between settings and Gap.xl before a new group. */
object Gap { val xs = 4.dp; val s = 8.dp; val m = 16.dp; val l = 24.dp; val xl = 32.dp }
/** One border weight, one corner, one touch size. */
object Calm { val BORDER = 2.dp; val ROW = 54.dp; val TOUCH = 48.dp; val ICON = 26.dp; val EDGE = RoundedCornerShape(8.dp); const val PAD = 12f; const val BIG_FONT = 1.6f }
/** The type scale. Nothing on a settings page uses another size. */
fun Skin.page() = t(34, 800, lh = 1.1f)
fun Skin.entry() = t(26, 800, lh = 1.12f)
fun Skin.title() = t(20, 800, lh = 1.2f)
fun Skin.line() = t(17, 500, lh = 1.3f)
fun Skin.label(color: Color = ink) = t(18, 700, color, 1.2f)

/** Pip's own small pictures, on one 12 by 12 grid, drawn the way GEAR and the microphone are: square lights with a gap. */
object Glyphs {
  private fun g(vararg r: String) = r.toList()
  val SMILE = g("............", "...######...", "..#......#..", ".#........#.", ".#..#..#..#.", ".#........#.", ".#.#....#.#.", ".#..####..#.", "..#......#..", "...######...", "............", "............")
  val CHAT = g("............", ".##########.", ".#........#.", ".#........#.", ".#........#.", ".#........#.", ".#........#.", ".#........#.", ".#.########.", ".##.........", ".#..........", "............")
  val BELL = g("............", ".....##.....", "....####....", "...#....#...", "...#....#...", "...#....#...", "..#......#..", ".#........#.", ".##########.", "............", ".....##.....", "............")
  val ALARM = g("............", ".##......##.", ".#..####..#.", "...#....#...", "..#..#...#..", "..#..#...#..", "..#..###.#..", "..#......#..", "...#....#...", "..#.####.#..", "............", "............")
  val HEART = g("............", "..##...##...", ".#..#.#..#..", "#....#....#.", "#.........#.", "#.........#.", ".#.......#..", "..#.....#...", "...#...#....", "....#.#.....", ".....#......", "............")
  val SPARKLES = g(".....#...#..", ".....#..###.", "....#.#..#..", "....#.#.....", "..##...##...", "##.......##.", "..##...##...", "....#.#.....", ".#..#.#.....", "#.#..#......", ".#...#......", "............")
  val SWATCH = g("............", ".......###..", "......#...#.", "...##.#...#.", "..#..##...#.", "..#...#...#.", "...#..#...#.", "..#####...#.", ".#....#.#.#.", ".#....#...#.", "..########..", "............")
  val BULB = g("............", "....####....", "...#....#...", "..#......#..", "..#......#..", "..#......#..", "...#....#...", "....#..#....", "....####....", "....####....", ".....##.....", "............")
  val PHONE = g("............", "...######...", "...#....#...", "...#....#...", "...#....#...", "...#....#...", "...#....#...", "...#....#...", "...#.##.#...", "...######...", "............", "............")
  val PLUG = g("............", "....#..#....", "....#..#....", "..########..", "..#......#..", "..#......#..", "...#....#...", "....####....", ".....##.....", ".....##.....", ".....##.....", "............")
  val CARDS = g("............", "............", ".##########.", ".#........#.", ".#........#.", ".#........#.", ".#........#.", ".##########.", "............", ".##########.", "............", "............")
  val HAND = g("............", "....#.#.....", "...#.#.#....", "...#.#.#.#..", "...#.#.#.#..", ".#.#.....#..", ".##......#..", "..#......#..", "...#.....#..", "....#...#...", "....#####...", "............")
  val DOWNLOAD = g("............", ".....#......", ".....#......", ".....#......", ".....#......", "...#####....", "....###.....", ".#...#...#..", ".#.......#..", "..#######...", "............", "............")
  val INFO = g("............", "...######...", "..#......#..", ".#...##...#.", ".#........#.", ".#...##...#.", ".#...##...#.", ".#...##...#.", ".#...##...#.", "..#......#..", "...######...", "............")
  val LINK_OUT = g("............", "......####..", "..###...##..", ".#.....#.#..", ".#....#..#..", ".#...#......", ".#..#...#...", ".#......#...", ".#......#...", "..######....", "............", "............")
  val MUSIC = g("............", "............", ".....####...", "....#....#..", "....#....#..", "....#....#..", "..###..###..", ".#..#.#..#..", ".#..#.#..#..", "..##...##...", "............", "............")
  val CALENDAR = g("............", "...#...#....", "..#######...", ".#.......#..", ".#########..", ".#.......#..", ".#.......#..", ".#.......#..", ".#.......#..", ".#.......#..", "..#######...", "............")
  val ZAP = g("............", "......###...", ".....###....", "....###.....", "...###......", "..########..", "......###...", ".....###....", "....###.....", "...##.......", "..#.........", "............")
  val POINTER = g("............", "............", "...##.......", "...#.#......", "...#..#.....", "...#...#....", "...#....#...", "...#..###...", "...#.#......", "...##.......", "............", "............")
  val MIC = g("............", ".....##.....", "....####....", "....####....", "....####....", "..#.####.#..", "..#......#..", "...#....#...", "....####....", ".....##.....", "....####....", "............")
  val LEAF = g("............", ".........#..", ".......##.#.", "....###...#.", "...#......#.", "..#.......#.", "..#...#...#.", "...###....#.", "..#......#..", ".#.##..##...", ".#...##.....", "............")
  val MOON = g("............", "...####..#..", "..#..#..###.", ".#..#....#..", ".#..#.......", ".#..#.....#.", ".#...#...##.", ".#....###.#.", "..#.......#.", "...#.....#..", "....#####...", "............")
  val WAVES = g("............", "............", "..##....##..", ".#..#..#..#.", "#....##....#", "............", "..##....##..", ".#..#..#..#.", "#....##....#", "............", "............", "............")
  val CHECK = g("............", "............", "..........#.", ".........#..", "........#...", ".#.....#....", "..#...#.....", "...#.#......", "....#.......", "............", "............", "............")
  val ALERT = g("............", ".....##.....", "....#..#....", "....#..#....", "...#.##.#...", "...#.##.#...", "..#..##..#..", "..#......#..", ".#...##...#.", ".#........#.", ".##########.", "............")
  val NOTE = g("............", "..########..", ".#........#.", ".#........#.", ".#........#.", ".#........#.", ".#.....####.", ".#....#...#.", ".#....#..#..", ".#....#.#...", "..######....", "............")
  val TRASH = g("............", "....####....", "....#..#....", ".##########.", "..#......#..", "..#......#..", "..#......#..", "..#......#..", "..#......#..", "..#......#..", "..########..", "............")
  val LAPTOP = g("............", "............", "..########..", "..#......#..", "..#......#..", "..#......#..", "..#......#..", "..########..", "............", ".##########.", "............", "............")
  val LEFT = g("............", "............", ".......#....", "......#.....", ".....#......", "....#.......", ".....#......", "......#.....", ".......#....", "............", "............", "............")
  val RIGHT = g("............", "............", "....#.......", ".....#......", "......#.....", ".......#....", "......#.....", ".....#......", "....#.......", "............", "............", "............")
  val MAIL = g("............", "............", "..########..", ".#........#.", ".#.#....#.#.", ".#..#..#..#.", ".#...##...#.", ".#........#.", ".#........#.", "..########..", "............", "............")
  val EYE = g("............", "............", "....####....", "..##....##..", ".#...##...#.", "#...##.#...#", "#...####...#", ".#...##...#.", "..##....##..", "....####....", "............", "............")
  val IMAGE = g("............", "..########..", ".#........#.", ".#..#.....#.", ".#.#.#....#.", ".#..#.....#.", ".#......#.#.", ".#...#.#.##.", ".#..#.#...#.", ".#.#...#..#.", "..########..", "............")
  /** The arrow at the end of a line that opens something. */
  val NEXT = listOf("10000", "01000", "00100", "00010", "00100", "01000", "10000").map { it.replace('1', '#').replace('0', '.') }
}
@Composable fun Glyph(rows: List<String>, c: Color, m: Modifier = Modifier.size(Calm.ICON)) = Canvas(m) { val n = maxOf(rows.size, rows[0].length); val u = size.minDimension / n
  val x0 = (size.width - u * rows[0].length) / 2; val y0 = (size.height - u * rows.size) / 2
  rows.forEachIndexed { j, r -> r.forEachIndexed { i, x -> if (x == '#' || x == '1') drawRect(c, Offset(x0 + i * u, y0 + j * u), androidx.compose.ui.geometry.Size(u * .88f, u * .88f)) } } }

/** A coloured picture of our own on a 14 by 14 grid. One letter per light: I ice, W white, Y yellow, O orange, P pink, G green. */
class Pic(val rows: List<String>)
object Pics {
  val ENVELOPE = Pic(listOf("..............", "..............", ".IIIIIIIIIIII.", ".kIIIIIIIIIIk.", ".IkIIIIIIIIkI.", ".IIkIIIIIIkII.", ".IIIkIIIIkIII.", ".IIIIkYYkIIII.", ".IIIIIYYIIIII.", ".IIIIIIIIIIII.", ".IIIIIIIIIIII.", ".IIIIIIIIIIII.", "..............", ".............."))
  val CALENDAR_PAGE = Pic(listOf("..............", "...W......W...", ".OOWOOOOOOWOO.", ".OOOOOOOOOOOO.", ".WWWWWWWWWWWW.", ".WkWkWkWkWkWW.", ".WWWWWWWWWWWW.", ".WkWkWGGWkWkW.", ".WWWWWGGWWWWW.", ".WkWkWkWkWkWW.", ".WWWWWWWWWWWW.", ".WWWWWWWWWWWW.", "..............", ".............."))
  val TRAY = Pic(listOf("..............", "..............", "...WWWWWWWW...", "...WkkkkkkW...", "...WWWWWWWW...", "...WkkkkWWW...", ".IIWWWWWWWWII.", ".IIIIIIIIIIII.", ".IIIIWWWWIIII.", ".IIIIIIIIIIII.", ".IIIIIIIIIIII.", "..............", "..............", ".............."))
  val FOLDER = Pic(listOf("..............", "..............", ".YYYYY........", ".YYYYYY.......", ".YYYYYYYYYYYY.", ".OOOOOOOOOOOO.", ".YYYYYYYYYYYY.", ".YYYYYYYYYYYY.", ".YYYYYYYYYYYY.", ".YYYYYYYYYYYY.", ".YYYYYYYYYYYY.", "..............", "..............", ".............."))
  val NOTEBOOK = Pic(listOf("..............", "..PPWWWWWWWW..", "..PPWWWWWWWW..", "..PPWkkkkkWW..", "..PPWWWWWWWW..", "..PPWkkkkWWW..", "..PPWWWWWWWW..", "..PPWkkkkkWW..", "..PPWWWWWWWW..", "..PPWkkkWWWW..", "..PPWWWWWWWW..", "..PPWWWWWWWW..", "..............", ".............."))
  val CHECKLIST = Pic(listOf("..............", "..WWWWWWWWWW..", "..WWWWWWWWWW..", "..WWWWWWWWGW..", "..WkkkkWWGWW..", "..WWWWWGWGWW..", "..WWWWWWGWWW..", "..WWWWWWWWWW..", "..WkkkkkkkWW..", "..WWWWWWWWWW..", "..WkkkkkWWWW..", "..WWWWWWWWWW..", "..............", ".............."))
  val TUNE = Pic(listOf("..............", "......PPPPPP..", "......PPPPPP..", "......P....P..", "......P....P..", "......P....P..", "......P....P..", "....PPP..PPP..", "...PPPP.PPPP..", "...PPPP.PPPP..", "....PP...PP...", "..............", "..............", ".............."))
  val colours = mapOf('I' to Color(0xFF8FE3FF), 'W' to Color(0xFFF2F2F0), 'Y' to Color(0xFFFFD60A), 'O' to Color(0xFFFF9A3D), 'P' to Color(0xFFFF9EC4), 'G' to Color(0xFF7BE36B))
}
@Composable fun Picture(p: Pic, m: Modifier = Modifier.size(42.dp)) = Canvas(m.clearAndSetSemantics { }) { val u = size.minDimension / 14
  p.rows.forEachIndexed { j, r -> r.forEachIndexed { i, x -> Pics.colours[x]?.let { drawRect(it, Offset(i * u, j * u), androidx.compose.ui.geometry.Size(u * .88f, u * .88f)) } } } }

/** What waits behind an info button: a title and a few short points. */
class Info(val title: String, val points: List<String>)

/** The small pixel "i". It opens one calm sheet. What someone must know before agreeing never lives only here. */
@Composable fun InfoButton(info: Info, s: Skin, m: Modifier = Modifier) { var open by remember { mutableStateOf(false) }; val b = buzz()
  Box(m.size(Calm.TOUCH).clip(CircleShape).clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); open = true }.semantics { contentDescription = "More about ${info.title.lowercase()}" }, Alignment.Center) { Glyph(Glyphs.INFO, s.ink, Modifier.size(22.dp)) }
  if (open) InfoSheet(info) { open = false } }

/** One sheet over everything: a title, then its content. The same frame as What's new. */
@Composable fun Sheet(title: String, close: () -> Unit, content: @Composable ColumnScope.(Skin) -> Unit) = androidx.compose.ui.window.Dialog(close) {
  val s = if (Colours.black) Colours.skin(Colours.Place.SHEET) else Colours.skin()
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(s.paper).then(if (Colours.black) Modifier.border(1.dp, s.ink, RoundedCornerShape(12.dp)) else Modifier).verticalScroll(rememberScrollState()).padding(22.dp), Arrangement.spacedBy(Gap.m)) {
    BasicText(title, Modifier.semantics { heading() }, s.t(30, 800, lh = 1.1f)); content(s) } }
@Composable fun Points(points: List<String>, s: Skin) = Column(verticalArrangement = Arrangement.spacedBy(Gap.s + Gap.xs)) { points.forEach { t -> Row(horizontalArrangement = Arrangement.spacedBy(Gap.s + Gap.xs)) { Box(Modifier.padding(top = 8.dp).size(9.dp).background(s.ink)); BasicText(t, style = s.t(19, 700, lh = 1.25f)) } } }
@Composable fun InfoSheet(info: Info, close: () -> Unit) = Sheet(info.title, close) { s -> Points(info.points, s); Btn("Close", s, Modifier.fillMaxWidth(), fill = true) { close() } }

/** Whether a control sits beside its title, or under it because the words are big. */
@Composable fun roomy() = LocalDensity.current.fontScale < Calm.BIG_FONT

/**
 * One setting: an optional pixel icon, a title, at most one short line, and one control. Tapping the whole line opens it
 * when there is no control. state is the short word at the end (On, Off, Connected).
 */
@Composable fun Setting(title: String, s: Skin, line: String? = null, icon: List<String>? = null, info: Info? = null, state: String? = null, open: (() -> Unit)? = null,
                        control: (@Composable () -> Unit)? = null, wide: Boolean = false, width: Dp? = 168.dp) { val b = buzz(); val beside = control != null && !wide && roomy()
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap.s)) {
    Row(Modifier.fillMaxWidth().then(if (open != null) Modifier.clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); open() } else Modifier).heightIn(min = Calm.ROW).semantics(mergeDescendants = open != null) { }, Arrangement.spacedBy(Gap.s + Gap.xs), Alignment.CenterVertically) {
      if (icon != null) Box(Modifier.size(40.dp), Alignment.Center) { Glyph(icon, s.ink) }
      Column(Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) { BasicText(title, Modifier.weight(1f, fill = false), s.title()); if (info != null) InfoButton(info, s, Modifier.offset(x = (-4).dp)) }
        if (line != null) BasicText(line, style = s.line()) }
      if (state != null) BasicText(state, style = s.label())
      if (beside) Box(if (width != null) Modifier.width(width) else Modifier) { control!!() }
      if (open != null && control == null) Glyph(Glyphs.NEXT, s.ink, Modifier.size(width = 13.dp, height = 18.dp)) }
    if (control != null && !beside) control() } }

/** A setting with two answers, On and Off unless said otherwise. */
@Composable fun Toggle(title: String, on: Boolean, s: Skin, line: String? = null, info: Info? = null, a: String = "On", z: String = "Off", f: (Boolean) -> Unit) =
  Setting(title, s, line, info = info, wide = maxOf(a.length, z.length) > 5, control = { Options(listOf(a, z), s, { (it == 0) == on }, names = { "$title: ${if (it == 0) a else z}" }) { f(it == 0) } })

/** The space before a new group of settings. Groups need no headings when this is enough. */
@Composable fun Section() = Spacer(Modifier.height(Gap.m))

/** One service: its picture, its name, how it stands, and one button. The rest of the line opens its page. */
@Composable fun ServiceRow(pic: Pic, name: String, state: String, action: String?, s: Skin, open: () -> Unit, act: () -> Unit) { val b = buzz()
  Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open $name") { b(Hap.CONTEXT_CLICK); open() }.heightIn(min = 72.dp).padding(vertical = Gap.xs), Arrangement.spacedBy(Gap.s + Gap.xs), Alignment.CenterVertically) {
    Picture(pic)
    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }) { BasicText(name, style = s.title()); BasicText(state, style = s.line()) }
    if (action != null) Btn(action, s) { act() } else Glyph(Glyphs.NEXT, s.ink, Modifier.size(width = 13.dp, height = 18.dp)) } }

/** A value stepped down and up with two equal buttons; arrows when the value is a time. */
@Composable fun Stepper(value: String, s: Skin, less: String, more: String, said: String = value, arrows: Boolean = false, down: () -> Unit, up: () -> Unit) {
  @Composable fun Step(name: String, rows: List<String>, m: Modifier, f: () -> Unit) { if (arrows) { val b = buzz(); Box(m.size(Calm.ROW).clip(Calm.EDGE).border(Calm.BORDER, s.ink, Calm.EDGE).clickable(role = Role.Button) { b(Hap.CONTEXT_CLICK); f() }.semantics { contentDescription = name }, Alignment.Center) { Glyph(rows, s.ink, Modifier.size(18.dp)) } } else Btn(name, s, m.semantics { stateDescription = said }, onClick = f) }
  Row(if (arrows) Modifier else Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap.s), Alignment.CenterVertically) {
    Step(less, Glyphs.LEFT, if (arrows) Modifier else Modifier.weight(1f), down)
    BasicText(value, Modifier.widthIn(min = 64.dp).semantics { contentDescription = said; liveRegion = LiveRegionMode.Polite }, s.t(19, 800, lh = 1.2f).copy(textAlign = TextAlign.Center))
    Step(more, Glyphs.RIGHT, if (arrows) Modifier else Modifier.weight(1f), up) } }

/** How a group of options behaves. ONE: one is chosen. MANY: any number are on. DO: each is something to do. */
enum class Choice { ONE, MANY, DO }

/** The column count for a group of equal option cells. Pure, so it can be tried on a computer. */
object OptionGrid {
  /**
   * n options whose longest label is [longest] wide, in [width], with [gap] between cells and [pad] inside each side of a cell.
   * With lead, the first option takes a whole row of its own and the rest form the grid. Three or two columns when the
   * longest word fits on one line, else one; a count that fills every row wins, then the fuller last row, then more columns.
   */
  fun columns(n: Int, longest: Float, width: Float, gap: Float, pad: Float, lead: Boolean = false): Int {
    val m = if (lead) n - 1 else n; if (m <= 1) return 1
    fun fits(c: Int) = (width - gap * (c - 1)) / c >= longest + pad * 2
    if (m <= 3 && fits(m)) return m
    val can = listOf(3, 2).filter { it <= m && fits(it) }; if (can.isEmpty()) return 1
    return can.maxWith(compareBy<Int>({ m % it == 0 }, { (m % it).toFloat() / it }, { it })) }
  /** The rows, as lists of option indexes. A short last row keeps the same cell width and sits in the middle. */
  fun rows(n: Int, columns: Int, lead: Boolean = false): List<List<Int>> { val start = if (lead && n > 1) 1 else 0
    return (if (start == 1) listOf(listOf(0)) else emptyList()) + (start until n).chunked(columns.coerceAtLeast(1)) }
  /** Whether the group fits as one segmented bar: two or three values of one setting, each on one line. */
  fun bar(n: Int, longest: Float, width: Float, pad: Float) = n in 2..3 && (width - 8f) / n >= longest + pad * 2
}

/**
 * The one way to show a group of options. Every cell has the same width and height, one line each, and the chosen ones are
 * filled. A single value of two or three short words is a segmented bar, like Writing first; everything else a grid.
 */
@Composable fun Options(labels: List<String>, s: Skin, chosen: (Int) -> Boolean, m: Modifier = Modifier, kind: Choice = Choice.ONE, lead: Boolean = false, names: ((Int) -> String)? = null, pick: (Int) -> Unit) {
  val b = buzz(); val tm = rememberTextMeasurer(); val style = s.label(); val d = LocalDensity.current
  val longest = remember(labels, d.fontScale, d.density) { labels.maxOfOrNull { tm.measure(it, style, maxLines = 1, softWrap = false).size.width } ?: 0 }
  BoxWithConstraints(m.fillMaxWidth()) { val w = constraints.maxWidth.toFloat(); val pad = with(d) { Calm.PAD.dp.toPx() }; val gap = with(d) { Gap.s.toPx() }
    val role = when (kind) { Choice.ONE -> Role.RadioButton; Choice.MANY -> Role.Checkbox; Choice.DO -> Role.Button }
    if (kind == Choice.ONE && !lead && OptionGrid.bar(labels.size, longest.toFloat(), w - with(d) { 8.dp.toPx() }, pad)) {
      Row(Modifier.fillMaxWidth().clip(Calm.EDGE).border(Calm.BORDER, s.ink, Calm.EDGE).padding(4.dp).semantics { selectableGroup() }) { labels.forEachIndexed { i, x -> val on = chosen(i); val c by animateColorAsState(if (on) s.ink else s.ink.copy(alpha = 0f), tween(300))
        Box(Modifier.weight(1f).clip(RoundedCornerShape(5.dp)).background(c).semantics { selected = on; names?.let { contentDescription = it(i) } }.clickable(role = role) { b(Hap.CONTEXT_CLICK); pick(i) }.heightIn(min = Calm.TOUCH), Alignment.Center) {
          BasicText(x, if (names != null) Modifier.clearAndSetSemantics { } else Modifier, style = s.t(16, 700, if (on) s.paper else s.ink), maxLines = 1, overflow = TextOverflow.Ellipsis) } } }
      return@BoxWithConstraints }
    val cols = OptionGrid.columns(labels.size, longest.toFloat(), w, gap, pad, lead); val cell = with(d) { ((w - gap * (cols - 1)) / cols).toDp() }
    Column(Modifier.fillMaxWidth().semantics { if (kind == Choice.ONE) selectableGroup() }, Arrangement.spacedBy(Gap.s)) { OptionGrid.rows(labels.size, cols, lead).forEach { r ->
      Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Gap.s, Alignment.CenterHorizontally)) { r.forEach { i -> val on = kind != Choice.DO && chosen(i); val c by animateColorAsState(if (on) s.ink else s.ink.copy(alpha = 0f), tween(300))
        Box(Modifier.then(if (r.size == 1 && lead && i == 0) Modifier.fillMaxWidth() else Modifier.width(cell)).heightIn(min = Calm.ROW).clip(Calm.EDGE).background(c).border(Calm.BORDER, s.ink, Calm.EDGE)
          .semantics { if (kind != Choice.DO) selected = on; names?.let { contentDescription = it(i) } }.clickable(role = role) { b(Hap.CONTEXT_CLICK); pick(i) }.padding(horizontal = Calm.PAD.dp), Alignment.Center) {
          BasicText(labels[i], if (names != null) Modifier.clearAndSetSemantics { } else Modifier, style = s.label(if (on) s.paper else s.ink).copy(textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis) } } } } } } }

/** Something that can't be undone: quiet, last on the page, and asked once more in a sheet. */
@Composable fun Destructive(label: String, ask: String, yes: String, s: Skin, points: List<String> = emptyList(), hold: Boolean = false, f: () -> Unit) { var sure by remember { mutableStateOf(false) }
  Section(); Btn(label, s, Modifier.fillMaxWidth()) { sure = true }
  if (sure) Sheet(ask, { sure = false }) { k -> if (points.isNotEmpty()) Points(points, k)
    if (hold) HoldBtn("Hold: $yes", k, Modifier.fillMaxWidth(), fill = true) { sure = false; f() } else Btn(yes, k, Modifier.fillMaxWidth(), fill = true) { sure = false; f() }
    Btn("Keep it", k, Modifier.fillMaxWidth()) { sure = false } } }
