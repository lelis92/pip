package com.arbos.pip

import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.*
import java.io.File
import java.time.LocalDate

/**
 * Just Pip's lists and trackers, on this phone like the chat and the notes: one small file that survives updates and
 * restarts and goes with Forget everything. Asked for in the chat (the lists and track tools), seen, ticked and
 * corrected on the one Lists page. Ticking there needs no thinking and no internet. One change can be taken back.
 * The rules, and every number, are in ListRules.
 */
object Lists {
  private val file get() = File(Store.app.filesDir, "lists.json")
  private fun read(): Triple<ListRules.Book, ListRules.Book?, String?> = runCatching { val o = JSONObject(file.readText())
    Triple(ListRules.Book.of(o.getJSONObject("book")), o.optJSONObject("undo")?.let(ListRules.Book::of), o.optString("what").ifEmpty { null }) }.getOrDefault(Triple(ListRules.Book(), null, null))
  private val first = read()
  var book by mutableStateOf(first.first); private set
  private var before: ListRules.Book? = first.second
  /** What Undo would take back, in a few words ("ticked milk"), or null. */
  var undoing by mutableStateOf(first.third); private set
  private fun save() { val o = JSONObject().put("book", book.json()).putOpt("undo", before?.json()).putOpt("what", undoing)
    val tmp = File(file.parentFile, "lists.tmp"); tmp.writeText(o.toString()); check(tmp.renameTo(file)) }
  private fun change(next: ListRules.Book, what: String) { before = book; book = next; undoing = what; save() }
  /** Takes back the last change, once. */
  fun undo(): String? { val b = before ?: return null; val what = undoing; book = b; before = null; undoing = null; save(); return what }
  /** Forget everything: every list and tracker goes, with the file. */
  fun forget() { book = ListRules.Book(); before = null; undoing = null; file.delete(); offer = null }

  // ---- the turn: their words, and a tracker offered in the turn before
  private var said = ""
  private var offered: String? = null
  private var offer: String? = null
  fun turn(text: String) { said = text; offered = offer?.takeIf { Store.prefs.getLong("listOfferAt", 0) > System.currentTimeMillis() - 3_600_000L }; offer = null
    // a message about one list: he looks at it while he thinks (often he answers from it without a call), and a change he makes is drawn into it
    if (Minds.isOwn) ListRules.about(book, text).singleOrNull()?.takeIf { it.items.isNotEmpty() }?.let { ListMoment.show(book, ListRules.Show(list = it.id), "show") } }
  /** The phone's lines about lists for the end of this message (names, and a list's words only when it is about it). */
  fun index(text: String) = if (Minds.isOwn) ListRules.index(book, text, LocalDate.now()) else ""
  /** After a turn, a list's words come off the phone's note in the history again; the names stay. */
  fun settle(messages: JSONArray): JSONArray { for (i in 0 until messages.length()) { val c = messages.getJSONObject(i).getJSONArray("content")
    for (j in 0 until c.length()) c.getJSONObject(j).let { if (it.optString("type") == "text" && "<lists>" in it.optString("text")) it.put("text", ListRules.settle(it.getString("text"))) } }
    return messages }

  // ---- asked for in the chat
  private fun tool(name: String, description: String, props: JSONObject) = JSONObject().put("name", name).put("description", description)
    .put("parameters", JSONObject().put("type", "object").put("properties", props).put("required", JSONArray(listOf("do"))).put("additionalProperties", false))
  private fun str() = JSONObject().put("type", "string"); private fun pick(vararg v: String) = JSONObject().put("type", "string").put("enum", JSONArray(v.toList()))
  val tools: List<JSONObject> get() = listOf(
    tool("lists", "Their own lists on this phone (shopping, to do, packing); the phone block names them. add: list and items, each thing on its own, in their words; a new list is made when none has that name; due (YYYY-MM-DD) only if they gave a day. " +
      "tick, untick, remove: list and items. rename: list and to, or list, item and to. clear: takes ticked things off. show: list, or none for all. delete: a whole list. undo: takes back the last change to a list or tracker. No card is needed for these.",
      JSONObject().put("do", pick("add", "tick", "untick", "remove", "rename", "clear", "show", "delete", "undo")).put("list", str()).put("items", JSONObject().put("type", "array").put("items", str())).put("item", str()).put("to", str()).put("due", str())),
    tool("track", "Simple trackers on this phone: dated entries with a number, or only a yes. make: name, kind (count adds up, like cups or km; level is one reading, like weight; yes is only that it happened, like a run), unit; only when they ask you to keep track, or say yes to your one offer. " +
      "log: name, value (none for yes), unit, note, day (YYYY-MM-DD, default today). entries: name, the latest with ids. fix: id, then value, note or day. unlog: id. ask: name, and period (today, week, month, last30, year, all) or from and to; the phone works out totals, counts, averages and changes. delete: a whole tracker.",
      JSONObject().put("do", pick("make", "log", "entries", "fix", "unlog", "ask", "delete")).put("name", str()).put("kind", pick("count", "level", "yes")).put("unit", str()).put("value", JSONObject().put("type", "number"))
        .put("note", str()).put("day", str()).put("id", str()).put("period", pick("today", "week", "month", "last30", "year", "all")).put("from", str()).put("to", str())))

  /** Runs one call for the chat. The result is what the phone really did, in plain words for the model. */
  suspend fun act(name: String, a: JSONObject): Pair<String, Boolean> = withContext(Dispatchers.Main) {
    if (name == "lists" && a.optString("do") == "undo") { val w = undo(); return@withContext (if (w != null) "Undone: $w. It is as it was before." else "There is nothing to undo.") to (w != null) }
    val d = ListRules.run(book, name, a, LocalDate.now(), said, offered)
    d.offer?.let { offer = it; Store.prefs.edit().putLong("listOfferAt", System.currentTimeMillis()).apply() }
    d.book?.let { change(it, short(name, a)) }
    if (d.ok) d.show?.let { ListMoment.show(book, it, a.optString("do")) }
    android.util.Log.i("PipLists", "$name ${a.optString("do")} -> ${if (d.ok) "ok" else "no"}${if (d.book != null) " changed" else ""}")
    d.said to d.ok
  }
  /** What Undo would take back, said the way the page says it. */
  private fun short(name: String, a: JSONObject): String { val items = a.optJSONArray("items")?.let { x -> List(x.length()) { x.optString(it) } }?.joinToString(", ").orEmpty().take(40)
    return when (a.optString("do")) { "add" -> "added $items"; "tick" -> "ticked $items"; "untick" -> "unticked $items"; "remove" -> "removed $items"; "rename" -> "the new name"; "clear" -> "cleared the ticked things"
      "delete" -> "deleted ${a.optString(if (name == "track") "name" else "list")}"; "make" -> "the new tracker"; "log" -> "the new entry"; "fix" -> "the correction"; "unlog" -> "the removed entry"; else -> "the last change" }.trim() }

  // ---- on the page: offline, free, and one change can be taken back
  fun tick(listId: String, itemId: String, done: Boolean) { val l = book.lists.firstOrNull { it.id == listId } ?: return; val i = l.items.firstOrNull { it.id == itemId } ?: return
    if (i.done == done) return
    change(book.copy(lists = book.lists.map { if (it.id == listId) it.copy(items = it.items.map { x -> if (x.id == itemId) x.copy(done = done) else x }) else it }), (if (done) "ticked " else "unticked ") + i.text.take(30)) }
  fun removeItem(listId: String, itemId: String) { val l = book.lists.firstOrNull { it.id == listId } ?: return; val i = l.items.firstOrNull { it.id == itemId } ?: return
    change(book.copy(lists = book.lists.map { if (it.id == listId) it.copy(items = it.items - i) else it }), "removed " + i.text.take(30)) }
  fun renameItem(listId: String, itemId: String, to: String) { val t = ListRules.clean(to, ListRules.WORDS); if (t.isEmpty()) return
    val i = book.lists.firstOrNull { it.id == listId }?.items?.firstOrNull { it.id == itemId } ?: return; if (i.text == t) return
    change(book.copy(lists = book.lists.map { if (it.id == listId) it.copy(items = it.items.map { x -> if (x.id == itemId) x.copy(text = t) else x }) else it }), "the new words for ${i.text.take(30)}") }
  fun clearTicked(listId: String) { val l = book.lists.firstOrNull { it.id == listId } ?: return; if (l.items.none { it.done }) return
    change(book.copy(lists = book.lists.map { if (it.id == listId) it.copy(items = it.items.filter { x -> !x.done }) else it }), "cleared the ticked things") }
  fun deleteList(id: String) { val l = book.lists.firstOrNull { it.id == id } ?: return; change(book.copy(lists = book.lists - l), "deleted ${l.name}") }
  fun deleteTracker(id: String) { val t = book.trackers.firstOrNull { it.id == id } ?: return; change(book.copy(trackers = book.trackers - t), "deleted ${t.name}") }
  fun fixEntry(trackerId: String, entryId: String, value: Double?, note: String?) { val t = book.trackers.firstOrNull { it.id == trackerId } ?: return; val e = t.entries.firstOrNull { it.id == entryId } ?: return
    val ne = e.copy(value = if (t.kind == ListRules.Kind.YES) null else value ?: e.value, note = if (note == null) e.note else ListRules.clean(note, ListRules.NOTE).ifEmpty { null }); if (ne == e) return
    change(book.copy(trackers = book.trackers.map { if (it.id == trackerId) it.copy(entries = it.entries.map { x -> if (x.id == entryId) ne else x }) else it }), "the correction") }
  fun removeEntry(trackerId: String, entryId: String) { val t = book.trackers.firstOrNull { it.id == trackerId } ?: return; val e = t.entries.firstOrNull { it.id == entryId } ?: return
    change(book.copy(trackers = book.trackers.map { if (it.id == trackerId) it.copy(entries = it.entries - e) else it }), "the removed entry") }
  /** Everything as plain text, through the share menu (Copy is one of its choices). */
  fun share(c: android.content.Context) { val t = ListRules.text(book)
    c.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_SUBJECT, "Pip's lists").putExtra(android.content.Intent.EXTRA_TEXT, t), "Your lists as text")) }

  /** The phone's note when the reply says a list or tracker changed but nothing did this turn, or null. */
  fun recheck(text: String, happened: Set<String>, lang: String): String? = if (ListRules.claimsChange(text, happened))
    "Your last reply says a list or tracker changed, but nothing changed on this phone in this turn. If they asked for it, call lists or track now; otherwise say plainly in one sentence, in ${Rules.shared.name(lang)}, that it didn't change." else null
  fun excused(text: String, happened: Set<String>, claims: (String) -> Set<String>) = ListRules.excused(text, happened, claims)
}
