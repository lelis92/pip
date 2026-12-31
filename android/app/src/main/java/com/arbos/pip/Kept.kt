package com.arbos.pip

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.*
import java.io.File
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.random.Random

/**
 * What we made together in the pastimes: the garden, the sky, the sand, the tunes and the breathing pace.
 * Its own small versioned file in the app's storage, written whole and swapped in, so a killed process leaves the old or the new copy, never half of one.
 * Nothing here ever leaves the phone by itself; the agent hears a summary only when it asks.
 */
object Kept {
  const val VERSION = 1
  private val file get() = File(Store.app.filesDir, "play.json")
  private val writer = Executors.newSingleThreadExecutor { Thread(it, "pip-kept").apply { isDaemon = true } }
  private var loaded = false

  /** The clock the pastimes use. A debug build can be moved forward with a file, to test growth over days; a release build uses the phone's own clock. */
  fun now(): Long = System.currentTimeMillis() + if (BuildConfig.DEBUG) runCatching { File(Store.app.filesDir, "clock_shift").readText().trim().toLong() }.getOrDefault(0L) else 0L
  fun today(ms: Long = now()) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

  /** A plant: what kind, which spot, when it went in, and the days it had rain. seen is the stage last shown, so growth overnight can be shown when we look again. */
  data class Plant(val id: String, val kind: String, val plot: Int, val at: Long, val rain: List<Long>, val seen: Int, val bloomAt: Long) {
    /** The first rain sprouts a seed at once; every later day with rain shows the next morning. Nothing ever goes backwards, even when the phone's clock does. */
    fun stage(day: Long = today()): Int = maxOf(seen, if (rain.isEmpty()) 0 else minOf(4, 1 + rain.count { it < day }))
  }
  data class Shape(val id: String, val name: String, val at: Long, val stars: List<Pair<Float, Float>>)
  data class Tune(val id: String, val at: Long, val notes: List<Pair<Int, Int>>)

  var plants by mutableStateOf(listOf<Plant>()); private set
  var shapes by mutableStateOf(listOf<Shape>()); private set
  var tunes by mutableStateOf(listOf<Tune>()); private set
  var pace by mutableIntStateOf(2); private set
  var breathAt by mutableLongStateOf(0L); private set
  /** The sand, as heights, if they chose to keep it; and an unkept drawing in progress, so a killed process does not lose it. */
  var sand by mutableStateOf<ByteArray?>(null); private set
  var draft: ByteArray? = null; private set
  private var toldDay = -1L; private val told = mutableSetOf<String>()

  fun ensure() { if (!loaded) load() }
  private fun load() { loaded = true
    val f = file; if (!f.exists()) return
    // an unreadable copy is put aside rather than written over, so nothing is lost for good
    val o = runCatching { JSONObject(f.readText()) }.getOrNull() ?: run { if (f.length() > 0) f.renameTo(File(f.parentFile, "play.unreadable-${System.currentTimeMillis()}.json")); return }
    if (o.optInt("v", 0) > VERSION) android.util.Log.w("PipKept", "a newer version wrote this; reading what I know")
    plants = o.optJSONArray("plants").objs().mapNotNull { p -> runCatching { Plant(p.getString("id"), p.getString("kind"), p.getInt("plot"), p.getLong("at"), p.optJSONArray("rain").longs(), p.optInt("seen"), p.optLong("bloomAt")) }.getOrNull() }
    shapes = o.optJSONArray("shapes").objs().mapNotNull { p -> runCatching { val a = p.getJSONArray("stars"); Shape(p.getString("id"), p.optString("name"), p.getLong("at"), List(a.length()) { a.getJSONArray(it).let { xy -> xy.getDouble(0).toFloat() to xy.getDouble(1).toFloat() } }) }.getOrNull() }
    tunes = o.optJSONArray("tunes").objs().mapNotNull { p -> runCatching { val a = p.getJSONArray("notes"); Tune(p.getString("id"), p.getLong("at"), List(a.length()) { a.getJSONArray(it).let { n -> n.getInt(0) to n.getInt(1) } }) }.getOrNull() }
    pace = o.optInt("pace", 2); breathAt = o.optLong("breathAt")
    sand = o.optString("sand").takeIf { it.isNotEmpty() }?.let { runCatching { android.util.Base64.decode(it, 0) }.getOrNull() }
    draft = o.optString("draft").takeIf { it.isNotEmpty() }?.let { runCatching { android.util.Base64.decode(it, 0) }.getOrNull() }
    toldDay = o.optLong("toldDay", -1); o.optJSONArray("told")?.let { a -> repeat(a.length()) { told += a.getString(it) } } }
  private fun JSONArray?.objs(): List<JSONObject> = if (this == null) emptyList() else List(length()) { getJSONObject(it) }
  private fun JSONArray?.longs(): List<Long> = if (this == null) emptyList() else List(length()) { getLong(it) }

  private fun json() = JSONObject().put("v", VERSION)
    .put("plants", JSONArray(plants.map { p -> JSONObject().put("id", p.id).put("kind", p.kind).put("plot", p.plot).put("at", p.at).put("rain", JSONArray(p.rain)).put("seen", p.seen).put("bloomAt", p.bloomAt) }))
    .put("shapes", JSONArray(shapes.map { p -> JSONObject().put("id", p.id).put("name", p.name).put("at", p.at).put("stars", JSONArray(p.stars.map { JSONArray(listOf(it.first.toDouble(), it.second.toDouble())) })) }))
    .put("tunes", JSONArray(tunes.map { p -> JSONObject().put("id", p.id).put("at", p.at).put("notes", JSONArray(p.notes.map { JSONArray(listOf(it.first, it.second)) })) }))
    .put("pace", pace).put("breathAt", breathAt).putOpt("sand", sand?.let { android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP) }).putOpt("draft", draft?.let { android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP) })
    .put("toldDay", toldDay).put("told", JSONArray(told.toList()))
  /** Written at once, in the background, whole: a new file, synced, then swapped in. */
  private fun save() { val text = json().toString(); val f = file
    writer.execute { runCatching { val t = File(f.parentFile, "play.tmp"); java.io.FileOutputStream(t).use { it.write(text.toByteArray()); it.fd.sync() }; if (!t.renameTo(f)) error("rename") }.onFailure { android.util.Log.w("PipKept", "couldn't save", it) } } }
  /** Waits for the writes so far; for leaving and for tests. */
  fun flush() { runCatching { writer.submit { }.get() } }

  // ---- changes, each saved at once. Nothing old is ever dropped to make room; when full, the pastime says so.
  const val MAX_PLANTS = 60; const val MAX_SHAPES = 80; const val MAX_TUNES = 60
  fun plant(kind: String, plot: Int): Plant { ensure(); val p = Plant(Seal.id(), kind, plot, now(), emptyList(), 0, 0); plants = plants + p; save(); return p }
  /** Rain reached it today. True if this was the day's first drink. */
  fun rained(id: String): Boolean { val d = today(); var first = false
    plants = plants.map { if (it.id == id && d !in it.rain) { first = true; it.copy(rain = it.rain + d) } else it }; if (first) save(); return first }
  fun looked(id: String, stage: Int) { plants = plants.map { if (it.id == id) it.copy(seen = stage, bloomAt = if (stage >= 4 && it.bloomAt == 0L) now() else it.bloomAt) else it }; save() }
  fun shape(name: String, stars: List<Pair<Float, Float>>): Shape { ensure(); val s = Shape(Seal.id(), name.trim().take(40), now(), stars); shapes = shapes + s; save(); return s }
  fun rename(id: String, name: String) { shapes = shapes.map { if (it.id == id) it.copy(name = name.trim().take(40)) else it }; save() }
  fun unshape(id: String) { shapes = shapes.filter { it.id != id }; save() }
  fun tune(notes: List<Pair<Int, Int>>): Tune { ensure(); val t = Tune(Seal.id(), now(), notes); tunes = tunes + t; save(); return t }
  fun pace(i: Int) { pace = i; save() }
  fun breathed() { breathAt = now(); save() }
  fun keepSand(h: ByteArray?) { sand = h; draft = null; save() }
  fun sandDraft(h: ByteArray?) { draft = h; save() }
  fun forget() { plants = emptyList(); shapes = emptyList(); tunes = emptyList(); pace = 2; breathAt = 0; sand = null; draft = null; toldDay = -1; told.clear(); save() }
  val empty get() = plants.isEmpty() && shapes.isEmpty() && tunes.isEmpty() && sand == null && breathAt == 0L

  // ---- words
  fun day(ms: Long): String { val d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate(); val n = today() - d.toEpochDay()
    return when (n) { 0L -> "today"; 1L -> "yesterday"; in 2..6 -> "on " + d.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)); else -> "on " + d.format(DateTimeFormatter.ofPattern(if (d.year == LocalDate.now().year) "d MMMM" else "d MMMM yyyy", Locale.ENGLISH)) } }
  /** The day without "on", for "from Tuesday". */
  fun bare(ms: Long) = day(ms).removePrefix("on ")
  fun stageWords(kind: String, s: Int) = when (s) { 0 -> "a seed"; 1 -> "a sprout"; 2 -> "growing"; 3 -> if (kind == "fern") "unfurling" else "in bud"; else -> if (kind == "fern") "all unfurled" else "in flower" }
  fun kindName(k: String) = Garden.KINDS.firstOrNull { it.first == k }?.second ?: k

  /** For the agent, only when it asks: what is really kept, so it can talk about it truthfully. */
  fun summary(): Did { ensure(); val iso = { ms: Long -> Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().toString() }
    val lines = mutableListOf<String>()
    lines += if (plants.isEmpty()) "Garden: nothing planted yet." else "Garden, ${plants.size} plant${if (plants.size == 1) "" else "s"}: " + plants.joinToString("; ") { "a ${kindName(it.kind).lowercase()} planted ${iso(it.at)}, ${stageWords(it.kind, it.stage())}" } + "."
    val named = shapes.filter { it.name.isNotBlank() }; val nameless = shapes.size - named.size
    lines += if (shapes.isEmpty()) "Sky: no shapes yet." else "Sky: " + (if (named.isEmpty()) "" else "named shapes ${named.joinToString { "\"${it.name}\" (${iso(it.at)})" }}") + (if (nameless > 0) (if (named.isEmpty()) "" else ", and ") + "$nameless without a name" else "") + "."
    lines += if (tunes.isEmpty()) "Tunes: none kept yet." else "Tunes: ${tunes.size} kept, the newest from ${iso(tunes.last().at)}."
    lines += if (breathAt == 0L) "Breathing: not done together yet." else "Breathing: last done together ${iso(breathAt)}, at ${Breath.words(pace)}."
    lines += if (sand != null) "Sand: one kept pattern." else "Sand: nothing kept."
    val data = data("plants" to JSONArray(plants.map { JSONObject().put("kind", it.kind).put("planted", iso(it.at)).put("stage", stageWords(it.kind, it.stage())) }),
      "shapes" to JSONArray(shapes.map { JSONObject().put("name", it.name).put("made", iso(it.at)) }), "tunes" to tunes.size, "breathing_pace" to Breath.words(pace), "sand_kept" to (sand != null))
    return Did(true, lines.joinToString("\n") + "\nThis stays on the phone; mention it only if it fits. Never invent anything that isn't listed here.", data) }

  /**
   * Now and then, in a quiet moment inside the app, he brings up something real from what we made. At most once a day, never as a notification.
   * The first thing worth mentioning is not left to chance; after that it is a coin toss. True when he did.
   */
  fun mention(): Boolean { ensure(); val d = today(); if (d == toldDay || empty) return false
    val bloom = plants.firstOrNull { it.stage() >= 4 && "bloom:${it.id}" !in told }
    val fresh = bloom != null || shapes.any { it.name.isNotBlank() && "shape:${it.id}" !in told } || tunes.any { "tune:${it.id}" !in told }
    if (!fresh && Random.nextFloat() > .4f) return false
    val ideas = mutableListOf<() -> Unit>()
    if (bloom != null) ideas += { told += "bloom:${bloom.id}"; show(Garden.picture(bloom), "Our ${kindName(bloom.kind).lowercase()} opened!", "In our garden") }
    else plants.filter { it.stage() > 0 }.randomOrNull()?.let { p -> ideas += { show(Garden.picture(p), "Our ${kindName(p.kind).lowercase()} is ${stageWords(p.kind, p.stage())}", "Planted ${day(p.at)}") } }
    (shapes.filter { it.name.isNotBlank() && "shape:${it.id}" !in told }.ifEmpty { shapes.filter { it.name.isNotBlank() } }).randomOrNull()?.let { s -> ideas += { told += "shape:${s.id}"; show(Sky.picture(s), "Looking at ${s.name}", "In our sky") } }
    (tunes.filter { "tune:${it.id}" !in told }.ifEmpty { tunes }).randomOrNull()?.let { t -> ideas += { told += "tune:${t.id}"; Hum.hum(t); Brain.tone = "tender"; Brain.toneAt = System.currentTimeMillis(); Brain.status = "Humming our tune from ${bare(t.at)}" } }
    val go = ideas.randomOrNull() ?: return false
    toldDay = d; go(); save(); return true }
  /** An old picture taken out to look at, the way he looks at kept cards. */
  private fun show(art: List<String>, first: String, then: String) { val c = CardData(JSONObject().put("kind", "drawing").put("layout", "note").put("motion", "rise").put("title", first).put("art", Drawing.encode(art)))
    Brain.memory = c; Brain.status = first; Brain.scope.launch { delay(2800); if (Brain.memory === c) Brain.status = then; delay(2600); if (Brain.memory === c) { Brain.memory = null; delay(700); Brain.settle() } } }
}

/** Settings, What we made: one line for each pastime, the whole list behind it, and one way to forget it all. */
@Composable fun MadePage(s: Skin) { Kept.ensure(); var open by remember { mutableStateOf<Info?>(null) }
  val p = Kept.plants; val sh = Kept.shapes; val tu = Kept.tunes
  if (Kept.empty && Life.days.log.isEmpty()) { BasicText("Nothing yet. What we make in Play stays here, on this phone.", style = s.line()); return }
  BasicText("All of this stays on this phone.", style = s.line())
  val garden = Info("Our garden", if (p.isEmpty()) listOf("Nothing planted yet") else p.take(30).map { "${Kept.kindName(it.kind)}, planted ${Kept.day(it.at)}. ${Kept.stageWords(it.kind, it.stage()).replaceFirstChar { c -> c.uppercase() }}" })
  val sky = Info("Our sky", if (sh.isEmpty()) listOf("No shapes yet") else sh.take(30).map { (it.name.ifBlank { "A shape without a name" }) + ", made ${Kept.day(it.at)}" })
  Setting("Our garden", s, if (p.isEmpty()) "Nothing planted yet" else if (p.size == 1) "1 plant" else "${p.size} plants", icon = Glyphs.LEAF, open = if (p.isEmpty()) null else ({ open = garden }))
  Setting("Our sky", s, if (sh.isEmpty()) "No shapes yet" else if (sh.size == 1) "1 shape" else "${sh.size} shapes", icon = Glyphs.MOON, open = if (sh.isEmpty()) null else ({ open = sky }))
  Setting("Our tunes", s, if (tu.isEmpty()) "None yet" else if (tu.size == 1) "One, from ${Kept.bare(tu[0].at)}" else "${tu.size}, the newest from ${Kept.bare(tu.last().at)}", icon = Glyphs.MUSIC)
  // his own days (Days.kt): what is kept of them, on this phone; Forget all of it below starts them again
  val d = Life.days; val names = DaysStory.THREADS.mapNotNull { it.ask }.filter { it.key in d.chosen }.map { a -> a.options[d.answers[a.key]!!].en }
  val days = Info("My days", listOfNotNull("What I get up to in my box. Made up, and kept on this phone.", if (d.log.isEmpty()) null else "${d.log.size} small things so far, one or two at a time.",
    if (names.isEmpty()) null else "Names and choices from you: ${names.joinToString(", ")}.", "Forget all of it starts my days again."))
  Setting("My days", s, if (d.log.isEmpty()) "Nothing yet" else if (names.isNotEmpty()) names.joinToString(", ") else if (d.log.size == 1) "One small thing" else "${d.log.size} small things", icon = Glyphs.SPARKLES, open = { open = days })
  Setting("Sand and breathing", s, listOfNotNull(if (Kept.sand != null) "A sand pattern" else null, if (Kept.breathAt == 0L) null else Breath.short(Kept.pace)).joinToString(", ").ifEmpty { "Nothing kept yet" }, icon = Glyphs.WAVES)
  open?.let { InfoSheet(it) { open = null } }
  Destructive("Forget all of it", "Forget what we made?", "Yes, forget them", s, listOf("Our garden, our sky, our tunes, the sand and my days.", "They can't come back.")) { Kept.forget(); Life.forgetDays() } }
