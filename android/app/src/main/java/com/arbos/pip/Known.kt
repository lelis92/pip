package com.arbos.pip

import android.provider.MediaStore
import android.app.SearchManager
import org.json.JSONArray
import org.json.JSONObject

/** What a music link is, and the forms of it that a player may understand. Plain text work only, so that it can be tested without a phone. */
object MusicLinks {
  private val spotifyWeb = Regex("""https?://open\.spotify\.com/(?:intl-[a-z]+/)?(?:embed/)?(?:user/[^/?#]+/)?(track|album|playlist|artist|episode|show)/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
  private val spotifyUri = Regex("""^spotify:(?:user:[^:]+:)?(track|album|playlist|artist|episode|show):([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
  private val url = Regex("""(?:https?://|spotify:)[^\s<>"']+""", RegexOption.IGNORE_CASE)

  /** The first link in some shared text, without the punctuation that sentences put after it. */
  fun find(text: String): String? = url.find(text)?.value?.trimEnd('.', ',', ';', ')', ']', '!', '?', '»', '”')

  /** song, album, playlist, artist, or "" when it is not clear. */
  fun kind(link: String): String {
    spotifyWeb.find(link)?.let { return word(it.groupValues[1]) }; spotifyUri.find(link)?.let { return word(it.groupValues[1]) }
    val l = link.lowercase()
    return when { "music.youtube.com/playlist" in l || "youtube.com/playlist" in l -> "playlist"; "music.youtube.com/watch" in l || "youtu.be/" in l -> "song"; "music.youtube.com/browse" in l -> "album"
      "/playlist/" in l || "/playlist?" in l -> "playlist"; "/album/" in l -> "album"; "/track/" in l || "/song/" in l -> "song"; "/artist/" in l -> "artist"; else -> "" } }
  private fun word(k: String) = when (k.lowercase()) { "track" -> "song"; "episode" -> "song"; "show" -> "album"; else -> k.lowercase() }

  fun isMusic(link: String) = (link.startsWith("http", true) || link.startsWith("spotify:", true)) && (kind(link).isNotEmpty() || "spotify" in link.lowercase() || "music" in link.lowercase())

  /** spotify:kind:id for an open.spotify.com link, which is what a Spotify player is asked with. Null when the link has no such form. */
  fun spotifyUri(link: String): String? {
    spotifyWeb.find(link)?.let { return "spotify:${it.groupValues[1].lowercase()}:${it.groupValues[2]}" }
    spotifyUri.find(link)?.let { return "spotify:${it.groupValues[1].lowercase()}:${it.groupValues[2]}" }
    return null }

  /** The app that normally plays this link, when the link says so. */
  fun appFor(link: String): List<String> { val l = link.lowercase()
    return when { "spotify" in l -> listOf("com.spotify.music", "com.spotify.lite"); "music.youtube" in l -> listOf("com.google.android.apps.youtube.music"); "deezer" in l -> listOf("deezer.android.app")
      "tidal" in l -> listOf("com.aspiro.tidal"); "music.apple" in l -> listOf("com.apple.android.music"); "soundcloud" in l -> listOf("com.soundcloud.android"); "music.amazon" in l -> listOf("com.amazon.mp3"); else -> emptyList() } }

  /** A name for what was shared, from the words round the link or a title the sharing app gave. Null when there is none to trust. */
  fun nameFrom(text: String, subject: String? = null): String? {
    fun clean(s: String): String { var t = s.replace(url, " ").replace(Regex("""[\r\n\t]+"""), " ")
      t = t.replace(Regex("""(?i)\b(check out|listen to|have a look at|take a look at|here'?s|here is|my|this|the|a)\b"""), " ").replace(Regex("""(?i)\b(playlist|album|song|track|artist)\b"""), " ")
      t = t.replace(Regex("""(?i)\b(on|via|in|from)\s+(spotify|youtube music|deezer|apple music|tidal|soundcloud)\b"""), " ").replace(Regex("""(?i)\b(spotify|youtube music|deezer|apple music|tidal|soundcloud)\b"""), " ")
      t = t.replace(Regex("""[“”"«»]"""), "").replace(Regex("""\s+"""), " ").trim().trim('-', '–', '—', ':', '·', '|', '.', ',', '!', '?', ' ')
      return t }
    for (s in listOfNotNull(subject, text)) { val c = clean(s).take(60).trim(); if (c.length >= 2 && c.any { it.isLetterOrDigit() } && !c.startsWith("http")) return c }
    return null }

  /** The extras Android documents for asking a player to find something: https://developer.android.com/media/implement/assistant (play from search). */
  fun searchExtras(kind: String, q: String): Map<String, String> = when (kind) {
    "playlist" -> mapOf(MediaStore.EXTRA_MEDIA_FOCUS to MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE, MediaStore.EXTRA_MEDIA_PLAYLIST to q, SearchManager.QUERY to q)
    "album" -> mapOf(MediaStore.EXTRA_MEDIA_FOCUS to MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE, MediaStore.EXTRA_MEDIA_ALBUM to q, SearchManager.QUERY to q)
    "artist" -> mapOf(MediaStore.EXTRA_MEDIA_FOCUS to MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE, MediaStore.EXTRA_MEDIA_ARTIST to q, SearchManager.QUERY to q)
    "genre" -> mapOf(MediaStore.EXTRA_MEDIA_FOCUS to MediaStore.Audio.Genres.ENTRY_CONTENT_TYPE, MediaStore.EXTRA_MEDIA_GENRE to q, SearchManager.QUERY to q)
    "song" -> mapOf(MediaStore.EXTRA_MEDIA_FOCUS to "vnd.android.cursor.item/audio", MediaStore.EXTRA_MEDIA_TITLE to q, SearchManager.QUERY to q)
    else -> mapOf(MediaStore.EXTRA_MEDIA_FOCUS to "vnd.android.cursor.item/*", SearchManager.QUERY to q) }

  fun kindWord(k: String) = when (k.trim().lowercase()) { "song", "track", "tune", "title" -> "song"; "album", "record" -> "album"; "playlist", "list", "mix" -> "playlist"; "artist", "band", "singer" -> "artist"; "genre", "style" -> "genre"; else -> "" }
}

/** One thing to ask a player, in the order of trying. */
class Step(val how: String, val arg: String, val extras: Map<String, String>, val advertised: Boolean?, val words: String)

/** The requests to send for one play, in order. A player's published actions only decide the order: a missing flag never removes a request, because players often handle what they do not list. */
object Plan {
  const val FROM_ID = 1L shl 10; const val FROM_SEARCH = 1L shl 11; const val FROM_URI = 1L shl 13   // PlaybackState.ACTION_PLAY_FROM_MEDIA_ID, _SEARCH, _URI
  fun steps(link: String, query: String, kind: String, actions: Long?, worked: String? = null): List<Step> {
    val out = mutableListOf<Step>(); fun adv(f: Long) = actions?.let { it and f != 0L }
    val focus = if (kind.isNotEmpty()) MusicLinks.searchExtras(kind, query.ifEmpty { kind }).filterKeys { it == MediaStore.EXTRA_MEDIA_FOCUS } else emptyMap()
    if (link.isNotEmpty()) { val sp = MusicLinks.spotifyUri(link)
      if (sp != null) out += Step("uri", sp, focus, adv(FROM_URI), "its own link form"); if (link != sp) out += Step("uri", link, focus, adv(FROM_URI), if (sp != null) "the link as shared" else "the link")
      if (sp != null) out += Step("mediaId", sp, focus, adv(FROM_ID), "its media id") }
    if (query.isNotEmpty()) { val k = kind
      if (k.isNotEmpty()) out += Step("search", query, MusicLinks.searchExtras(k, query), adv(FROM_SEARCH), "a search for the $k")
      out += Step("search", query, MusicLinks.searchExtras("", query), adv(FROM_SEARCH), "a plain search") }
    // what worked last time for this player goes first; then what the player lists; the rest keep their order
    val first = worked?.let { w -> out.indexOfFirst { it.how == w } } ?: -1
    val ranked = out.withIndex().sortedWith(compareBy({ if (it.index == first) 0 else 1 }, { if (it.value.advertised == false) 1 else 0 }, { it.index })).map { it.value }
    return ranked }
}

/** Shuffle and repeat. Players publish them as custom actions in their playback state; the names say what pressing does, when they do. */
object Modes {
  enum class Press { ON, OFF, TOGGLE }
  private fun tokens(s: String) = s.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
  /** What pressing a custom action named [id] / [label] does to [feature] ("shuffle" or "repeat"), or null when it is about something else. */
  fun reading(id: String, label: String, feature: String): Press? { val t = tokens("$id $label").toMutableList()
    // run-together ids such as TURN_SHUFFLE_OFF are split already; also catch "shuffleOff"
    tokens(id.replace(Regex("([a-z])([A-Z])"), "$1 $2")).let { t += it }
    val words = if (feature == "repeat") listOf("repeat", "loop") else listOf("shuffle")
    if (words.none { w -> t.any { it.startsWith(w) } }) return null
    val on = t.any { it in setOf("on", "enable", "activate", "start") }; val off = t.any { it in setOf("off", "disable", "deactivate", "stop", "unshuffle") }
    return when { on && !off -> Press.ON; off && !on -> Press.OFF; else -> Press.TOGGLE } }
  /** Which of the player's actions to press, and whether it already is in the wanted state. [actions] is (id, label). */
  fun choose(actions: List<Pair<String, String>>, feature: String, wantOn: Boolean): Pair<String?, String> {
    val seen = actions.mapNotNull { (id, l) -> reading(id, l, feature)?.let { Triple(id, l, it) } }
    if (seen.isEmpty()) return null to "none"
    seen.firstOrNull { it.third == (if (wantOn) Press.ON else Press.OFF) }?.let { return it.first to "sets" }
    seen.firstOrNull { it.third == (if (wantOn) Press.OFF else Press.ON) }?.let { return null to "already" }   // the player offers only the opposite: it is in the wanted state
    return seen.first().first to "toggle" }
  private val names = listOf(1L shl 0 to "stop", 1L shl 1 to "pause", 1L shl 2 to "play", 1L shl 3 to "rewind", 1L shl 4 to "skip to previous", 1L shl 5 to "skip to next", 1L shl 6 to "fast forward", 1L shl 7 to "set rating",
    1L shl 8 to "seek", 1L shl 9 to "play and pause", 1L shl 10 to "play from media id", 1L shl 11 to "play from search", 1L shl 12 to "skip to queue item", 1L shl 13 to "play from uri",
    1L shl 14 to "prepare", 1L shl 15 to "prepare from media id", 1L shl 16 to "prepare from search", 1L shl 17 to "prepare from uri")
  fun actionNames(flags: Long) = names.filter { flags and it.first != 0L }.map { it.second }
  fun on(s: String) = s.trim().lowercase() in setOf("on", "true", "yes", "1", "all", "shuffle")
}

/** Music the person gave names to, and links that worked, kept on this phone. */
class Entry(val name: String, val link: String, val kind: String, val pkg: String, val via: String, val kept: Boolean, val at: Long)

class MusicBook(private val load: () -> String?, private val save: (String) -> Unit, private val now: () -> Long = System::currentTimeMillis) {
  private fun read(): MutableList<Entry> = runCatching { val a = JSONArray(load() ?: "[]"); MutableList(a.length()) { val o = a.getJSONObject(it); Entry(o.optString("n"), o.optString("l"), o.optString("k"), o.optString("p"), o.optString("v"), o.optBoolean("kept"), o.optLong("t")) } }.getOrDefault(mutableListOf())
  private fun write(l: List<Entry>) = save(JSONArray(l.map { JSONObject().put("n", it.name).put("l", it.link).put("k", it.kind).put("p", it.pkg).put("v", it.via).put("kept", it.kept).put("t", it.at) }).toString())
  fun all() = read().sortedWith(compareBy({ !it.kept }, { -it.at }))
  fun kept() = all().filter { it.kept }
  private fun same(a: String, b: String) = key(a) == key(b)
  /** Links that differ only in their tracking tail are the same link. */
  fun key(link: String) = link.trim().substringBefore('?').substringBefore('#').trimEnd('/').lowercase()
  fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

  /** Keeps a link under a name. A link already kept without a name takes the name; the same name takes the new link. Returns what it did in words. */
  fun add(name: String, link: String, kind: String = "", pkg: String = ""): String { val n = name.trim().take(60); val l = link.trim().take(400)
    if (n.isEmpty() || n.none { it.isLetterOrDigit() }) return "I need a name for it."
    if (!MusicLinks.isMusic(l)) return "That doesn't look like a music link."
    val k = kind.ifEmpty { MusicLinks.kind(l) }; val list = read()
    val i = list.indexOfFirst { same(it.link, l) }.takeIf { it >= 0 } ?: list.indexOfFirst { it.kept && norm(it.name) == norm(n) }
    val old = list.getOrNull(i); val e = Entry(n, l, k, pkg.ifEmpty { old?.pkg.orEmpty() }, if (old != null && same(old.link, l)) old.via else "", true, now())
    if (i >= 0) list[i] = e else list += e
    write(list.filter { it === e || !(!it.kept && same(it.link, l)) }.let(::cap)); return if (old == null) "Kept \"$n\" as known music." else "Updated \"$n\"." }
  /** A shared link without a name yet. */
  fun pending(link: String): Boolean { val l = link.trim(); val list = read(); if (list.any { same(it.link, l) && it.kept }) return false
    list.removeAll { same(it.link, l) }; list += Entry("", l, MusicLinks.kind(l), "", "", false, now()); write(cap(list)); return true }
  fun rename(label: String, to: String): String { val list = read(); val i = find(list, label).let { if (it.size == 1) it[0] else return if (it.isEmpty()) "I don't know any music called \"$label\"." else "Several fit \"$label\": ${it.joinToString { j -> "\"" + list[j].name + "\"" }}." }
    val e = list[i]; val t = to.trim().take(60); if (t.isEmpty()) return "I need the new name."
    list[i] = Entry(t, e.link, e.kind, e.pkg, e.via, true, e.at); write(list); return "Renamed \"${e.name}\" to \"$t\"." }
  fun remove(label: String): String { val list = read(); val f = find(list, label); if (f.isEmpty()) return "I don't know any music called \"$label\"."; if (f.size > 1) return "Several fit \"$label\": ${f.joinToString { "\"" + list[it].name + "\"" }}."
    val e = list.removeAt(f[0]); write(list); return "Forgot \"${e.name}\"." }
  private fun find(list: List<Entry>, label: String): List<Int> { val n = norm(label); if (n.isEmpty()) return emptyList()
    val exact = list.indices.filter { norm(list[it].name) == n }; if (exact.isNotEmpty()) return exact
    return list.indices.filter { list[it].name.isNotEmpty() && (norm(list[it].name).contains(n) || n.contains(norm(list[it].name))) } }

  private val filler = setOf("play", "start", "put", "on", "my", "the", "a", "some", "please", "playlist", "album", "song", "music", "spotify", "from", "i", "want", "to", "listen", "hear", "shuffle", "shuffled", "mix", "me", "pip", "can", "you", "of", "mine", "named", "called")
  private fun core(s: String) = norm(s).split(' ').filter { it.isNotEmpty() && it !in filler }
  /** The kept music a request means: one entry, several that fit (the caller asks which), or none. */
  fun match(query: String): Pair<List<Entry>, Boolean> { val q = core(query); if (q.isEmpty()) return emptyList<Entry>() to false
    val kept = read().filter { it.kept && it.name.isNotEmpty() }; val scored = kept.map { e -> val n = core(e.name); val s = when { n.isEmpty() -> 0; n == q -> 4; q.containsAll(n) -> 3; n.containsAll(q) -> 2; else -> 0 }; e to s }.filter { it.second > 0 }
    if (scored.isEmpty()) return emptyList<Entry>() to false
    val best = scored.maxOf { it.second }; val top = scored.filter { it.second == best }.map { it.first }
    return if (top.size == 1) top to false else top to true }
  /** A link that just worked, kept so that the way that worked is tried first next time. */
  fun worked(link: String, via: String, pkg: String, label: String) { val l = link.trim(); if (l.isEmpty()) return; val list = read(); val i = list.indexOfFirst { same(it.link, l) }
    val old = list.getOrNull(i); val e = Entry(old?.name ?: label.take(60), l, MusicLinks.kind(l), pkg, via, old?.kept == true, now()); if (i >= 0) list[i] = e else list += e; write(cap(list)) }
  fun via(link: String): Entry? = read().firstOrNull { same(it.link, link) }
  private fun cap(list: List<Entry>): List<Entry> { val recent = list.filter { !it.kept }.sortedBy { -it.at }.take(20); return list.filter { it.kept || it in recent } }
}

/** The phone's own book. */
object Known {
  val book by lazy { MusicBook({ Store.prefs.getString("known_music", null) }, { Store.prefs.edit().putString("known_music", it).apply() }) }

  /** Something was shared to Pip. If it holds a music link it is kept at once; the answer is a line for the agent, or null when it is no music link. */
  fun shared(text: String, subject: String? = null): String? { val l = MusicLinks.find(text) ?: return null; if (!MusicLinks.isMusic(l)) return null
    val k = MusicLinks.kind(l).ifEmpty { "music" }; val n = MusicLinks.nameFrom(text, subject)
    return if (n != null) { book.add(n, l, MusicLinks.kind(l)); "[Pip kept this $k link as known music called \"$n\", so it can be played by that name from now on. If the name is wrong, use music rename.]" }
    else { book.pending(l); "[Pip kept this $k link but it has no name yet. Ask what to call it, then use music remember with that label and this link.]" } }
}