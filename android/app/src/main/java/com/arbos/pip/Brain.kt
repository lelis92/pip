package com.arbos.pip

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.util.Calendar

enum class Mood { IDLE, LISTEN, HEAR, THINK, SPEAK, ASK, GLAD, SHRUG, SLEEP, POKED, DIZZY, WORRY, PURR, EAT, LIFT, TOUR, PLAY, PEEK }
class Held(val name: String, val mime: String?, val file: File?, val text: String?, val print: String? = null, val secs: Int = 0)
sealed interface Pairing { data class Confirm(val secret: ByteArray, val relay: String) : Pairing; data object Working : Pairing; data class Failed(val why: String) : Pairing }

/** What Pip knows and feels. The screen, the sounds, the widget and the notifications all read from here. */
object Brain {
  val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  val log = mutableStateListOf<Msg>()
  var mood by mutableStateOf(Mood.IDLE); var status by mutableStateOf("")
  var words by mutableIntStateOf(9999); var charge by mutableFloatStateOf(0f); var typed by mutableIntStateOf(-1)
  var sentTick by mutableIntStateOf(0); var tour by mutableIntStateOf(0); var glyph = "mail"
  var paired by mutableStateOf(false); var pairing by mutableStateOf<Pairing?>(null)
  var linked by mutableStateOf(false); var online by mutableStateOf<Boolean?>(null)
  var held by mutableStateOf<Held?>(null); var shown by mutableStateOf<String?>(null)
  var heard by mutableStateOf(""); var level = 0f; var front = false

  /** The colour that has been picked; the screen lets it take over and then sets hue. */
  var picked by mutableIntStateOf(-1)
  var calm by mutableStateOf(false); var haptics by mutableStateOf(true); var sounds by mutableStateOf(true); var music by mutableStateOf(true); var hue by mutableIntStateOf(0)
  /** How often Pip may write first, and when not. The agent keeps the real copy. */
  var reach by mutableStateOf("normal"); var quiet by mutableStateOf(true); var from by mutableIntStateOf(22); var to by mutableIntStateOf(8); var host by mutableStateOf("")
  /** Who answers and in what temperament; the feeling of the last thing said; and the syllable being said now. */
  var own by mutableStateOf(true); var temper by mutableStateOf("pip"); var tone by mutableStateOf(""); var toneAt = 0L; var vowel = 'a'; var mark = '.'; var fresh = false
  private var telling: Job? = null
  fun tellPrefs() { keepPrefs(); Looks.plan(); telling?.cancel(); telling = scope.launch { delay(900); telling = null; Link.send(JSONObject().put("k", "prefs").put("reach", reach).put("quiet", quiet).put("from", from).put("to", to).put("own", own).put("temper", temper)) } }
  fun become(k: String) { temper = feelings.temper(k); Tips.used("temper"); tone = ""; tellPrefs(); if (mood == Mood.SLEEP) mood = Mood.IDLE; feeling?.cancel(); status = Speech.hello(k) }
  private fun keepPrefs() = Store.prefs.edit().putString("reach", reach).putBoolean("quiet", quiet).putInt("from", from).putInt("to", to).putBoolean("own", own).putString("temper", temper).apply()
  fun rename(n: String) { Store.prefs.edit().apply { if (n.isBlank()) remove("name") else putString("name", n.trim().take(40)) }.apply(); nameHost(); rest() }
  private fun nameHost() { host = computerName(Store.prefs.getString("name", null) ?: Store.device?.host ?: "your computer") }
  /** Questions put off with "Not now". They stay open, and one button brings them back. */
  val aside = mutableStateListOf<String>()
  val waiting by derivedStateOf { log.count { it.open && it.id in aside } }
  /** An example being tried out from the card browser. Nothing it does leaves the phone. */
  var demo by mutableStateOf<Msg?>(null); val shelf = androidx.compose.foundation.lazy.grid.LazyGridState()
  val ask: Msg? by derivedStateOf { demo?.takeIf { it.open } ?: if (focus != null) log.firstOrNull { it.id == focus && it.open } else log.firstOrNull { it.open && it.id !in aside } }
  /** The card whose picture the lights are showing, and how it left. */
  val scene: CardData? by derivedStateOf { (demo ?: log.firstOrNull { it.id == focus } ?: ask ?: log.lastOrNull()?.takeIf { it.id == shown })?.card }
  var leaving by mutableIntStateOf(0); var refused = false
  fun tryOut(c: CardData) { feeling?.cancel(); reveal?.cancel(); words = 9999; demo = Msg("demo-" + Seal.id(), false, c.title, card = c); if (c.waits) { mood = Mood.ASK; rest() } else { mood = Mood.IDLE; feel(Mood.GLAD, 1500, "Like this") } }
  fun tick(m: Msg, t: List<Boolean>) { if (demo == null) log.firstOrNull { it.id == m.id }?.let { put(it.copy(ticks = t)) } }
  fun act(m: Msg, label: String, style: String, value: Double?, ticked: List<String>?) { if (m.done != null) return; val consent = m.id.startsWith("consent-"); if (Minds.isOwn && m.id.startsWith("own-phone-") && !OwnMind.waiting(m.id) || consent && !Asking.waiting(m.id)) { put(m.copy(done = "Too late")); jot("That request closed while I was away. Please ask me again."); return }; charge = 0f; refused = style == "no"; leaving++; glyph = "check"
    if (refused) { mood = Mood.SHRUG; status = "Left alone" } else { sentTick++; mood = Mood.GLAD; status = "Done" }; val fake = demo != null
    if (!fake) { Heart.felt(j = if (refused) 0f else .12f); if (!refused && !consent) m.card?.let(Heart::keep) }
    // a held press is the yes the phone asks for before a button that pays, sends, posts or deletes
    // a card the phone made for one exact mail or event is a yes for that alone, not for any button
    if (!fake && consent) Asking.answer(m.id, style)
    if (!fake && style == "hold" && !consent) m.card?.let { c -> Hands.approve(listOf(c.title, c.subtitle, c.body, c.start, c.end, c.total, label).plus(c.rows.flatMap { listOf(it.first, it.second) }).plus(c.items.map { it.label }).joinToString(" ")) }
    if (!fake && Minds.isOwn && m.id.startsWith("own-phone-")) OwnMind.confirm(m.id, style)
    if (!fake) { Notes.clear(m); if (!consent) Link.send(JSONObject().put("k", "act").put("card", m.id).put("title", m.card?.title).put("label", label).putOpt("value", value).putOpt("ticked", ticked?.let { org.json.JSONArray(it) })) }
    feeling?.cancel(); feeling = scope.launch { delay(1100); if (fake) demo = null else (log.firstOrNull { it.id == m.id } ?: m).let { put(it.copy(done = label)) }; Widget.refresh(); delay(900); if (!fake && online != false) work(true); rest() } }
  /** A question about something that has passed closes itself. Nobody is answered for; the agent is only told. */
  fun lapse(id: String) { val m = log.firstOrNull { it.id == id } ?: return; if (m.done != null) return
    val viewing = ask?.id == id || focus == id; put(m.copy(done = "Passed")); Notes.clear(m); aside.remove(id); focus = if (viewing) id else if (focus == id) null else focus
    if (!Minds.isOwn) Link.send(JSONObject().put("k", "act").put("card", m.id).put("title", m.card?.title).put("label", "(Nobody answered. This card passed on its own, so it was closed.)"))
    rest(); Widget.refresh() }
  /** A telling card is closed locally. It never sends an answer or changes a reminder. */
  fun closeCard(m: Msg) { if (m.done == null) put(m.copy(done = "Seen")); Notes.clear(m); if (focus == m.id) focus = null; if (shown == m.id) shown = log.lastOrNull { it.id != m.id && !it.mine && !it.open && it.done != "Seen" }?.id; rest(); Widget.refresh() }
  fun later(m: Msg) { if (demo != null) { demo = null; mood = Mood.IDLE; return rest() }; aside.add(m.id); if (focus == m.id) focus = null; charge = 0f; mood = Mood.IDLE; rest() }
  fun recall() { aside.clear(); glyph = if (ask?.ask?.approval == true) "key" else "ask"; rest() }

  fun wake() { if (log.isEmpty()) { log.addAll(Store.load()); mend() }; Minds.load(); NotificationOptions.load(); Lapse.sweep(); Colours.start(); paired = Store.device != null || Minds.isOwn; Store.prefs.run { reach = getString("reach", "normal")!!; quiet = getBoolean("quiet", true); from = getInt("from", 22); to = getInt("to", 8); own = if (Minds.isOwn) true else getBoolean("own", true); temper = feelings.temper(getString("temper", "pip")); if (temper != getString("temper", "pip")) edit().putString("temper", temper).apply(); you = getString("you", "")!!; halfHush = getLong("halfHush", 0) }; nameHost(); Heart.load(); Heart.loadKept(); shown = log.lastOrNull { !it.mine && it.ask == null && !it.open && it.done != "Seen" }?.id; rest(); if (!Welcome.active) Meet.load() }
  val night get() = Calendar.getInstance().get(Calendar.HOUR_OF_DAY).let { it >= 23 || it < 6 }
  private val calmMoods = listOf(Mood.IDLE, Mood.PEEK, Mood.SLEEP, Mood.POKED, Mood.GLAD, Mood.DIZZY, Mood.WORRY, Mood.LIFT, Mood.EAT, Mood.PURR, Mood.SHRUG, Mood.PLAY)
  fun rest() { charge = 0f
    mood = when { mood == Mood.HEAR && Voice.on -> Mood.HEAR; ask != null -> Mood.ASK; busy -> Mood.THINK; typed >= 0 -> Mood.LISTEN; else -> Mood.IDLE }
    status = when { Minds.isOwn -> if (busy) "Thinking" else Heart.line(); !paired -> "Pip"; Meet.on -> "Nice to meet you"; ask != null -> "Waiting for you"; busy -> "Working on it"; !linked || online != true -> computerLine; night -> "Up late, are we"; else -> Heart.line() }; Heart.drift() }

  // ---- a passing feeling, then back to whatever is true
  private var feeling: Job? = null
  /** A line that goes into the chat without being announced: the phone is already ringing for it. */
  fun jot(t: String) { val m = Msg("bell-" + Seal.id(), false, t); put(m); shown = m.id; words = 9999; Widget.refresh() }
  /** Something has been asked of the agent without a message in the chat. */
  fun await() = work(true)
  /** He has come into view outside the app. */
  fun surface() { if (mood in calmMoods && mood != Mood.SLEEP) settle() }
  /** A card opened from the home or lock screen, and words put ready in the text field. */
  var covered = false
  var focus by mutableStateOf<String?>(null); var chatAt by mutableStateOf<String?>(null); var draft by mutableStateOf<String?>(null)
  fun look(id: String) {
    val chat = id.startsWith("chat/"); val target = if (chat) id.removePrefix("chat/") else id
    val m = log.firstOrNull { it.id == target }
    if (!chat && m != null && m.done == null && (m.card != null || m.ask != null)) { chatAt = null; aside.remove(target); focus = target }
    else { focus = null; chatAt = target }
    rest()
  }
  /** Settles, unless a feeling is still playing out; that one settles by itself. */
  fun settle() { if (feeling?.isActive != true) rest() }
  fun feel(m: Mood, ms: Long, say: String? = null) { if (mood !in calmMoods) return; feeling?.cancel(); mood = m; if (say != null) status = say; feeling = scope.launch { delay(ms); if (mood == m) rest() } }

  // ---- what he is doing, in his own words, for as long as he is doing it
  var doing by mutableStateOf(""); private set; private var next: String? = null; private var turning: Job? = null
  /** Each line stands long enough to be read; of several that come at once, the last one counts. */
  private fun does(t: String) { if (t.isBlank()) return; work(true); if (t == doing) { next = null; return }; next = t; if (turning?.isActive != true) turning = scope.launch { while (true) { doing = next ?: break; next = null; delay(2200) } } }
  /** The part of him that lives on the computer: its version, what it is part of, and whether it needs something. */
  class Half(val v: String, val of: String, val new: String, val how: String, val what: String)
  var half by mutableStateOf<Half?>(null); private set; var oldHalf by mutableStateOf(false); private set; private var asking: Job? = null; private var halfHush by mutableLongStateOf(0L)
  /** Newer halves answer at once. One that never does is from before they could keep themselves up to date. */
  private fun askHalf() { if (asking != null) return; asking = scope.launch { Link.send(JSONObject().put("k", "half")); delay(45_000); if (half == null && online == true) oldHalf = true } }
  fun renewHalf() = Link.send(JSONObject().put("k", "half").put("go", true))
  val halfLine get() = System.currentTimeMillis() > halfHush && !busy && (oldHalf || half?.how in listOf("asks", "look"))
  fun halfLater() { halfHush = System.currentTimeMillis() + 20 * 3_600_000L; Store.prefs.edit().putLong("halfHush", halfHush).apply() }
  fun halfYes() { val h = half; halfLater(); if (!oldHalf && h != null) { Link.send(JSONObject().put("k", "half").put("yes", h.new)); feel(Mood.GLAD, 1800, "Thank you") } }
  /** What he calls the person he belongs to. */
  var you by mutableStateOf(""); fun call(n: String) { you = n.trim().take(40); Store.prefs.edit().putString("you", you).apply() }
  private fun dear(s: String) = if (you.isEmpty()) s else "$s, $you"

  // ---- what arrives
  internal var busy = false; private set
  private var busySince = 0L; private var hush: Job? = null
  private fun work(on: Boolean, how: String = "") { hush?.cancel()
    if (on) { if (!busy) busySince = System.currentTimeMillis(); busy = true; hush = scope.launch { delay(45_000); busy = false; doing = ""; rest() } }
    else { next = null; turning?.cancel(); doing = ""; if (busy && how == "success" && System.currentTimeMillis() - busySince > 60_000) proud = true; busy = false }
    if (mood == Mood.THINK || mood in calmMoods) settle() }
  private var proud = false
  val computer = ComputerState()
  var computerLine by mutableStateOf("Looking for your computer…"); private set
  var computerKind by mutableStateOf(ComputerState.Kind.LOOKING); private set
  var computerSince by mutableStateOf(""); private set
  var keepTip by mutableStateOf(""); private set
  private var connectionWatch: Job? = null
  private var connectionLoaded = false
  private fun loadConnection() { if (connectionLoaded) return; connectionLoaded = true
    computer.restore(Store.prefs.getString("computerBye", "")!!, Store.prefs.getLong("computerByeAt", 0)) }
  private fun saveConnection() { Store.prefs.edit().putString("computerBye", computer.why).putLong("computerByeAt", computer.byeAt).putLong("computerSeen", computer.seen).apply() }
  fun refreshComputer() { val elapsed = android.os.SystemClock.elapsedRealtime()
    computerLine = computer.line(elapsed, host); computerKind = computer.kind(elapsed)
    computerSince = if (computer.longGap(elapsed)) "Since " + java.text.SimpleDateFormat("EEE, d MMM, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(computer.seen)) else "" }
  fun hushKeepTip() { keepTip = ""; Store.prefs.edit().putBoolean("computerTipSeen", true).apply() }
  fun newComputer() { connectionWatch?.cancel(); connectionWatch = null; connectionLoaded = true; computer.peer(true, 0, 0, 0); online = null; linked = false; keepTip = ""; half = null; oldHalf = false; asking?.cancel(); asking = null
    Store.prefs.edit().remove("computerTipSeen").remove("computerSeen").remove("computerBye").remove("computerByeAt").apply(); peer(false) }
  fun peer(on: Boolean, seen: Long = 0) { loadConnection(); val was = online; online = on
    computer.peer(on, seen.takeIf { it > 0 } ?: Store.prefs.getLong("computerSeen", 0), System.currentTimeMillis(), android.os.SystemClock.elapsedRealtime()); saveConnection(); refreshComputer()
    connectionWatch?.cancel(); connectionWatch = if (on) null else scope.launch { while (true) { delay(1000); refreshComputer(); if (mood in calmMoods) settle() } }
    if (on) { asking?.cancel(); asking = null; askHalf() }; if (!on) { busy = false; doing = "" }
    if (mood in calmMoods || mood == Mood.THINK) { if (was == false && on) feel(Mood.GLAD, 1800, "There you are") else settle() } }
  private fun put(m: Msg) { val i = log.indexOfFirst { it.id == m.id }; if (i >= 0) log[i] = m else { log.add(m); while (log.size > 400) log.removeAt(0) }; Store.save(log) }

  fun take(id: String, o: JSONObject) { Heart.heard(o, front); Heart.heardUs(o.optString("of").ifEmpty { id }, o); when (o.optString("k")) {
    "bye" -> { loadConnection(); computer.bye(o.optString("why"), o.optLong("at"), android.os.SystemClock.elapsedRealtime()); saveConnection(); refreshComputer() }
    "doing" -> does(o.getString("text"))
    "half" -> { half = Half(o.getString("v"), o.optString("of"), o.optString("new"), o.optString("how"), o.optString("what")); oldHalf = false; o.optString("of").takeIf { it in listOf("Codex", "Hermes") }?.let { Store.prefs.edit().putString("agentKind", it).apply() }; if (!Store.prefs.getBoolean("computerTipSeen", false)) keepTip = ComputerHelp.tip(o.optString("keep")) }
    "you" -> { val n = o.optString("name"); if (n.isNotBlank()) { call(n); Meet.known() } }
    "busy" -> work(o.getBoolean("on"), o.optString("how"))
    "part" -> File(Store.dir("in"), "${name(o.getString("f"))}.${o.getInt("i")}").writeBytes(android.util.Base64.decode(o.getString("b"), 0))
    // its finished text may have come first, by push
    "say" -> if (log.none { it.id == id }) { val md = o.optJSONObject("media"); val f = md?.takeIf { it.has("f") }?.let { join(it) }
      val m = Msg(id, false, o.optString("text") + (md?.optString("url")?.takeIf { it.isNotEmpty() }?.let { "\n$it" } ?: ""), o.optLong("at", System.currentTimeMillis()), f?.path, md?.optString("name"), md?.optString("mime"), mood = o.optString("mood").ifEmpty { null }); put(m); arrived(m) }
    "edit" -> { val of = o.getString("of"); val old = log.firstOrNull { it.id == of }; val fin = o.optBoolean("final"); val m = (old ?: Msg(of, false, "")).let { it.copy(text = o.getString("text"), mood = o.optString("mood").ifEmpty { it.mood }) }
      if (fin) put(m) else { val i = log.indexOfFirst { it.id == of }; if (i >= 0) log[i] = m }
      growing = if (fin) null else of; if (old != null && front && Play.on == null) unfold() else if (fin) arrived(m) }
    "host" -> Store.device?.let { d -> Store.device = Device(d.secret, d.relay, o.getString("name")); nameHost() }
    "prefs" -> if (telling == null) { reach = o.getString("reach"); quiet = o.getBoolean("quiet"); from = o.getInt("from"); to = o.getInt("to"); own = o.optBoolean("own", true); temper = feelings.temper(o.optString("temper", "pip")); keepPrefs() }
    "card" -> { val c = CardData(o.getJSONObject("card")); val m = Msg(id, false, o.optString("text"), o.optLong("at", System.currentTimeMillis()), card = c); put(m); reveal?.cancel(); queue.clear(); words = 9999; shown = id
      if (c.waits) { Voice.cancel(); mood = Mood.ASK; rest() } else if (front) feel(Mood.GLAD, 1500, "For you"); if (!front) Notes.show(m) }
    "ask" -> { val yes = o.getString("kind") == "approval"; val a = o.getJSONArray(if (yes) "actions" else "choices")
      val opts = List(a.length()) { if (yes) a.getJSONArray(it).run { Option(getString(0), getString(1)) } else Option(a.getString(it), a.getString(it)) }
      // Hermes tells chat apps to type "skip"; here that is a button
      val skip = Regex("""\n*Reply "skip" to skip (this|the) question\.?\s*$"""); val text = o.optString("text"); val can = !yes && skip.containsMatchIn(text)
      val m = Msg(id, false, if (can) text.replace(skip, "") else text, ask = Ask(o.getString("ref"), yes, if (can) opts + Option("Skip", "skip") else opts, o.optBoolean("many"))); glyph = if (yes) "key" else "ask"; Voice.cancel(); put(m); reveal?.cancel(); words = 9999; mood = Mood.ASK; rest(); if (!front) Notes.show(m) }
    "heard" -> log.firstOrNull { it.id == o.getString("of") }?.let { m -> justHeard = m.id; put(m.copy(text = listOf(m.text, o.getString("text").trim()).filter { it.isNotEmpty() }.joinToString("\n"))) }
    "do" -> Hands.take(o)
    "alarm" -> if (o.getString("do") == "drop") Bells.drop(o.getString("id")) else { Bells.set(Bell.of(o)); Tips.used("remind") }
    "settled" -> { val i = log.indexOfFirst { it.ask?.ref == o.optString("ref") }; if (i >= 0 && !o.getBoolean("ok")) { put(log[i].copy(done = "Too late")); feel(Mood.SHRUG, 2200, "That one had already closed") } } }
    Widget.refresh() }
  /** The recording whose words have just come back; they are written out once, then simply stand there. */
  var justHeard: String? = null
  /** Before 0.8 the words came back as a message of their own. Give them to the recording they belong to. */
  private fun mend() { // before 0.10 the list of tools was put in the chat as if he had said it
    val tool = Regex("^[^\\w\\s\"'`(\\[*#>-]+\\s+(Searching (the web|files|past sessions)|Reading|Browsing|Clicking|Typing|Writing|Editing|Running( code)?|Generating (image|video|speech)|Looking at the image|Listing skills|Updating (skill|memory|tasks)|Delegating|Scheduling|terminal|mcp__\\w+|\\w+_\\w+)\\b.*")
    if (log.removeAll { m -> !m.mine && m.card == null && m.ask == null && m.file == null && m.text.replace(Regex("```[\\s\\S]*?```"), "").lines().filter { it.isNotBlank() }.let { l -> l.isNotEmpty() && l.all { tool.matches(it.trim()) } } }) Store.save(log)
    val echo = Regex("^\\uD83C\\uDF99\\uFE0F?\\s*[\"\u201C](.*)[\"\u201D]\\s*$", RegexOption.DOT_MATCHES_ALL); var i = 1; var any = false
    while (i < log.size) { val t = if (log[i].mine) null else echo.find(log[i].text)?.groupValues?.get(1); val k = if (t == null) -1 else (i - 1 downTo maxOf(0, i - 4)).firstOrNull { log[it].voice && log[it].text.isEmpty() } ?: -1
      if (t != null && k >= 0) { log[k] = log[k].copy(text = t); log.removeAt(i); any = true } else i++ }; if (any) Store.save(log) }
  private fun name(s: String) = s.filter { it.isLetterOrDigit() }.take(64)
  private fun join(md: JSONObject): File? { val id = name(md.getString("f")); val parts = Store.dir("in").listFiles { f -> f.name.startsWith("$id.") }?.sortedBy { it.extension.toInt() } ?: return null; if (parts.isEmpty()) return null
    val ext = md.optString("name").substringAfterLast('.', "bin").filter { it.isLetterOrDigit() }.take(8); val out = File(Store.dir("files"), "$id.$ext"); out.outputStream().use { s -> parts.forEach { p -> p.inputStream().use { it.copyTo(s) }; p.delete() } }; return out }

  // ---- speaking: one message at a time, word by word, also while it is still being written
  private val queue = ArrayDeque<String>(); private var reveal: Job? = null; private var growing: String? = null
  private var missed: String? = null
  /** Something came while the app was closed, and is about to be said. */
  val missing get() = missed != null
  /** Something came while the app was closed: say it now that someone is looking. */
  fun catchUp() { val m = missed ?: return; missed = null; if (log.lastOrNull()?.id == m && ask == null) { words = 0; scope.launch { delay(450); if (front) { queue.add(m); unfold() } else words = 9999 } } }
  /** A tap on the words: no need to wait for the rest. */
  fun hurry() { if (mood == Mood.SPEAK && growing == null) { reveal?.cancel(); reveal = null; words = 9999; toneAt = System.currentTimeMillis(); rest(); if (queue.isNotEmpty()) unfold() } }
  /** Pip wrote first (a look): into Just Pip's chat, and a notification, since the app is closed when he does. */
  fun wrote(m: Msg) { if (log.any { it.id == m.id }) return; put(m); arrived(m); Widget.refresh() }
  private fun arrived(m: Msg) { if (!front || Play.on != null) { shown = m.id; words = 9999; missed = m.id; if (!front) Notes.show(m); return }; queue.add(m.id); unfold() }
  private fun unfold() { if (reveal?.isActive == true || ask != null) return
    if (queue.isEmpty()) { val s = growing ?: return; if (shown != s) queue.add(s) else if (words >= 9999) return }
    reveal = scope.launch { while (queue.isNotEmpty()) { shown = queue.removeFirst(); words = 0; tone = ""; if (mood != Mood.HEAR) mood = Mood.SPEAK; status = "Here"; var idle = 0
        while (true) { val m = log.firstOrNull { it.id == shown }; val t = plain(m?.text ?: ""); val n = Speech.beats(t); if (words < n.size) { idle = 0; val from = if (words == 0) 0 else n[words - 1]; tone = m?.mood ?: tone; mark = Speech.mood(t, from); vowel = Speech.vowel(t.substring(from, n[words])); fresh = from == 0 || t.substring(0, from).trimEnd().last() in ".?!\n"; words++; delay(Speech.pause(t, n[words - 1], n.size)) } else if (growing == shown && idle < 200) { idle++; delay(100) } else break }
        words = 9999; if (queue.isNotEmpty()) delay(1300) }
      toneAt = System.currentTimeMillis(); Heart.toned(tone)
      // a real sorry, once he has said so: he comes round, glad, with a small sound
      if (Heart.madeUp && (mood == Mood.SPEAK || mood in calmMoods)) { Heart.madeUp = false; feeling?.cancel(); mood = Mood.GLAD; status = "Friends again"; glyph = "heart"; sentTick++; delay(2800); rest() }
      else if (mood == Mood.SPEAK) { if (proud) { proud = false; mood = Mood.GLAD; status = "That was a big one"; delay(3200) } else delay(400); rest() } } }

  // ---- what goes out
  const val SHOW = "Show me what you can do"
  fun tell(raw: String, print: String? = null, secs: Int = 0) { Life.heard(raw); if (raw == SHOW) return showOff(); if (held == null && Singing.request(raw.trim())) { typed = -1; return }; Hands.resume(); val h = held; if (Minds.isOwn && h?.file != null && !Eyes.can(h)) { held = null; jot(Eyes.rules.said(Minds.lang ?: "en", "cannot")); return }; val t = listOfNotNull(raw.trim().ifEmpty { null }, h?.text).joinToString("\n"); if (t.isEmpty() && h?.file == null) return
    if (Meet.on) Meet.end(quiet = true); Heart.before(t); if (print != null) Tips.used("voice"); if (h?.file != null) Tips.used(if (h.print == null) "photo" else "voice"); focus = null
    val id = Seal.id(); val o = JSONObject().put("k", "say").put("text", t).put("feel", Heart.feel); if (!Minds.isOwn) Life.agentLine(t, h?.file != null)?.let { o.put("life", it) }; if (h?.file != null) o.put("files", org.json.JSONArray().put(Link.sendFile(h.file, h.name, h.mime ?: "application/octet-stream")))
    held = null; typed = -1; queue.clear(); reveal?.cancel(); words = 9999; put(Msg(id, true, t, file = h?.file?.path, name = h?.name, mime = h?.mime, print = h?.print ?: print, secs = h?.secs ?: secs)); if (Minds.isOwn) { OwnMind.tell(t, h); return } else Link.send(o, id)
    if (paired && online != false) work(true) else rest() }
  fun answer(m: Msg, value: Any, label: String) { val q = m.ask ?: return; if (m.done != null) return; charge = 0f; put(m.copy(done = label)); Notes.clear(m)
    Link.send(JSONObject().put("k", "answer").put("ref", q.ref).put("value", if (value is List<*>) org.json.JSONArray(value) else value))
    if (value == "deny") { mood = Mood.SHRUG; status = "Left alone" } else { glyph = "check"; sentTick++; mood = Mood.GLAD; status = "Done"; Heart.felt(j = .06f) }
    feeling?.cancel(); feeling = scope.launch { delay(1700); rest() }; Widget.refresh() }
  fun eat(h: Held) { held = h; Heart.felt(j = .05f, w = .10f); feeling?.cancel(); if (paired) { mood = Mood.EAT; status = "Mm. What should I do with it?"; feeling = scope.launch { delay(2100); if (mood == Mood.EAT) { rest(); status = "What should I do with it?" } } } }
  fun showOff() { scope.launch { mood = Mood.TOUR; status = "Showing off"; for (i in 1..9) { tour = i; delay(1250) }; tour = 0; rest() } }

  // ---- being handled
  private var pokes = 0; private var pokeAt = 0L
  /** The way he is taking the last touch, where it landed, and a count so that every touch is heard. */
  var reaction = "startle"; var reactedAt = 0L; var touchX = 0f; var touchY = 0f; var touches by mutableIntStateOf(0)
  private fun show(k: String) { reaction = k; reactedAt = System.currentTimeMillis(); touches++ }
  fun poke(x: Float = 0f, y: Float = 0f) { if (mood !in calmMoods) return; val t = System.currentTimeMillis(); touchX = x; touchY = y; if (mood == Mood.PLAY) return bat(); if (mood == Mood.IDLE && Party.tap(x, y)) return
    pokes = if (t - pokeAt < 1600) pokes + 1 else 1; pokeAt = t
    // woken gently, he opens one eye and goes back to sleep; a second touch gets him up
    if (mood == Mood.SLEEP && pokes == 1 && !Motion.faceDown) { show("oneeye"); feeling?.cancel(); mood = Mood.POKED; status = "Five more minutes"; feeling = scope.launch { delay(2200); if (mood == Mood.POKED) { mood = Mood.SLEEP; status = "Dozing" } }; return }
    Heart.felt(j = if (pokes < 7) .015f else -.09f, p = if (pokes < 7) .03f else 0f, w = .01f)
    if (pokes == 7) return feel(Mood.DIZZY, 2600)
    val k = Heart.react(x, y, pokes); show(k); feel(Mood.POKED, Heart.lasts(k), Heart.says(k)) }

  // ---- a little life of his own, only when nobody needs anything
  var bats by mutableIntStateOf(0); private var gameAt = 0L; private var hits = 0; private var whimAt = 0L
  /** An old picture he has taken out to look at. */
  var memory by mutableStateOf<CardData?>(null)
  fun game() { hits = 0; gameAt = System.currentTimeMillis(); feel(Mood.PLAY, 11_000, "Look what I found") }
  private fun bat() { bats++; hits++; Heart.felt(j = .02f, p = .03f); if (hits == 1) status = "Yes, like that"; if (System.currentTimeMillis() - gameAt > 60_000) return feel(Mood.GLAD, 1800, "Good game")
    feeling?.cancel(); feeling = scope.launch { delay(9000); if (mood == Mood.PLAY) { if (hits > 2) feel(Mood.GLAD, 1800, "Good game") else rest() } } }
  /** Now and then, in a quiet moment, he finds something to do. It never makes a notification and never waits for an answer. */
  fun whim() { val t = System.currentTimeMillis(); if (Life.now != null || mood != Mood.IDLE || !front || !paired || online == false || calm || night || held != null || scene != null || waiting > 0 || Play.on != null || Party.on || t - whimAt < 150_000) return
    // the first time for each is not left to chance
    if (!met("ball")) { whimAt = t; return game() }; if (Kept.mention()) { whimAt = t; return }; if (Heart.kept.isNotEmpty() && !met("kept")) { whimAt = t; return recollect() }
    val m = Heart.lean; val ball = when (m) { "cheeky", "sunny" -> .6f; "calm", "grumpy", "dry" -> .1f; "cross", "hurt" -> 0f; else -> .35f }; val r = kotlin.random.Random.nextFloat()
    if (r < ball) { whimAt = t; game() } else if (r < ball + .3f && Heart.kept.isNotEmpty()) { whimAt = t; recollect() } }
  private fun met(k: String) = Store.prefs.getBoolean("met_$k", false).also { if (!it) Store.prefs.edit().putBoolean("met_$k", true).apply() }
  fun recollect() { val c = CardData(Heart.kept.random()); feeling?.cancel(); memory = c; status = "I kept this"; feeling = scope.launch { delay(2300); status = c.title; delay(2600); memory = null; delay(700); rest() } }
  /** Opened again after a good while. */
  fun back() { val t = System.currentTimeMillis(); val was = Store.prefs.getLong("seenAt", t); if (t - was > 5 * 3_600_000L && paired && ask == null && missed == null && mood in calmMoods) { Heart.felt(j = .10f); val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY); feel(Mood.GLAD, 1900, dear(if (h in 5..10) "Morning" else if (h in 18..22) "Evening" else "There you are")) } }
  fun away() { memory = null; Store.prefs.edit().putLong("seenAt", System.currentTimeMillis()).apply() }
  fun shaken() { Heart.felt(j = -.05f, p = .1f); feel(Mood.DIZZY, 2600, "Easy") }
  fun purr(on: Boolean) { if (on && mood in calmMoods) { feeling?.cancel(); mood = Mood.PURR; status = "Mmm" } else if (!on && mood == Mood.PURR) { Heart.soothe(); Heart.felt(j = .22f); Tips.used("rub"); feel(Mood.GLAD, 900) } }
  fun lifted() { if (mood == Mood.SLEEP || mood == Mood.IDLE) feel(Mood.LIFT, 2600, if (night) "Still up?" else "Oh, hello") }
  fun faceDown(down: Boolean) { if (down) { if (mood in calmMoods) { feeling?.cancel(); mood = Mood.SLEEP; status = "Hushed" } } else if (mood == Mood.SLEEP) feel(Mood.LIFT, 1200, "I'm up") }
  fun nudge() { if (mood == Mood.SLEEP && !Motion.faceDown) rest() }
  fun typing(n: Int) {
    Typing.count(n)
    typed = n
    if (n >= 0 && mood in calmMoods && mood != Mood.PLAY && Play.on == null && ask == null) { if (mood == Mood.SLEEP) rest() else mood = Mood.LISTEN }  // typing wakes him, top line and all
    else if (n < 0 && mood == Mood.LISTEN) rest()
  }
  fun doze() { if (Life.now == null && !Welcome.active && mood == Mood.IDLE && Play.on == null && !Party.on) { mood = Mood.SLEEP; status = "Dozing" } }

  // ---- connecting
  fun invite(link: String): Boolean { val m = Regex("""(?:pip://pair/|(https://[^\s/#]+)/p#)([A-Za-z0-9_-]{43})(?:\?r=(\S+))?""").find(link) ?: return false
    val relay = (m.groupValues[1].ifEmpty { android.net.Uri.decode(m.groupValues[3]) }).trimEnd('/'); if (!relay.startsWith("https://") && !(BuildConfig.DEBUG && relay.startsWith("http://"))) return false
    pairing = Pairing.Confirm(Seal.unb64(m.groupValues[2]), relay); return true }
  fun connect() { val p = pairing as? Pairing.Confirm ?: return; pairing = Pairing.Working; mood = Mood.THINK; status = "Connecting"
    scope.launch { try { val d = Link.pair(p.secret, p.relay); if (Minds.isOwn) { OwnMind.cancel(); swapChat(false) }; Minds.isOwn = false; Link.adopt(d); Store.prefs.edit().putString("mindWay", "agent").apply(); Welcome.route(""); nameHost(); paired = true; pairing = null; glyph = "heart"; sentTick++; mood = Mood.GLAD; status = "Connected to $host"; Widget.refresh()
        if (Welcome.route == "agent") Welcome.route(""); if (Store.prefs.contains("metAt")) Link.send(JSONObject().put("k", "met").put("name", you).put("wants", org.json.JSONArray()).put("spoke", false)) else Welcome.connected(); delay(2600); if (mood == Mood.GLAD) rest() }
      catch (e: Link.Refused) { fail("That link has been used or is too old. Ask your agent for a new one.") }
      catch (e: TimeoutCancellationException) { fail("Your agent didn't answer. Is it switched on? If it still won't, ask it for a new link.") }
      catch (e: java.io.IOException) { fail("I couldn't get online. Check your connection and try again.") }
      catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("Pip", "pairing", e); fail("Something went wrong on this phone. Ask your agent for a new link and try once more.") } } }
  private fun fail(s: String) { pairing = Pairing.Failed(s); mood = Mood.WORRY; status = "Not connected" }
  /** Who thinks has changed: the chat on screen is kept where it belongs, and the other way's own chat comes back. */
  fun swapChat(own: Boolean) { Store.save(log); Store.prefs.edit().putString("mindWay", if (own) "own" else "agent").commit()
    reveal?.cancel(); reveal = null; queue.clear(); growing = null; missed = null; demo = null; focus = null; chatAt = null
    log.clear(); log.addAll(Store.load()); aside.clear(); words = 9999; shown = log.lastOrNull { !it.mine && it.ask == null && !it.open && it.done != "Seen" }?.id; Widget.refresh() }
  fun cutOff() { if (paired) { Link.part(); reset(); pairing = Pairing.Failed("Your agent disconnected me. Ask it for a new link to connect again.") } }
  fun leave() { Link.part(); reset() }
  private fun reset() { connectionWatch?.cancel(); connectionWatch = null; connectionLoaded = false; keepTip = ""; half = null; oldHalf = false; asking?.cancel(); asking = null; doing = ""; Bells.wipe(); focus = null; log.clear(); aside.clear(); queue.clear(); shown = null; paired = false; online = null; linked = false; busy = false; mood = Mood.IDLE; rest(); Widget.refresh() }
}
