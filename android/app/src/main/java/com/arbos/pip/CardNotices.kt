package com.arbos.pip

import android.app.*
import android.content.*
import android.graphics.drawable.Icon
import android.view.View
import android.widget.RemoteViews
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.*

object NotificationOptions {
  var small by mutableStateOf(true); private set
  var cardOnTap by mutableStateOf(true); private set
  fun load() { small = Store.prefs.getBoolean("smallCardNotices", true); cardOnTap = Store.prefs.getBoolean("noticeOpensCard", true) }
  fun small(on: Boolean) { small = on; Store.prefs.edit().putBoolean("smallCardNotices", on).apply() }
  fun opensCard(on: Boolean) { cardOnTap = on; Store.prefs.edit().putBoolean("noticeOpensCard", on).apply() }
}
object CardNotices {
  fun target(m: Msg) = openApp(Store.app, (if (NotificationOptions.cardOnTap) "" else "chat/") + m.id)
  fun visual(m: Msg): CardData {
    m.card?.let { return it }
    val raw = JSONObject().put("kind", "question").put("layout", "note").put("title", "A question for you").put("body", plain(m.text)).put("actions", JSONArray().put(JSONArray(listOf("Open question", "main"))))
    CardData.gallery().firstOrNull { it.kind == "question" }?.raw?.optString("art")?.let { raw.put("art", it) }
    return CardData(raw)
  }
  /** What matters most about a card, in one short line and one under it. */
  fun summary(card: CardData, g: Glance, ticks: List<Boolean>?, created: Long = System.currentTimeMillis()): Pair<String, String> {
    val zone = java.time.ZoneId.systemDefault()
    return when (card.layout) {
      "ticket" -> listOf(card.start, card.end).filter { it.isNotBlank() }.joinToString(" to ") to listOf(card.startNote, card.endNote.takeIf { it.isNotBlank() }?.let { "arrives $it" }).filterNotNull().filter { it.isNotBlank() }.joinToString(" · ")
      "date" -> { val d = moment(card.date); if (d == null) g.big to g.line else (d.dayOfMonth.toString() + " " + d.format(java.time.format.DateTimeFormatter.ofPattern("MMM", java.util.Locale.ENGLISH)) + if (d.hour + d.minute > 0) ", " + d.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")) else "") to g.line }
      "timer" -> { val t = CardRules.time(card, created); if (t == null) g.big to g.line else java.time.Instant.ofEpochMilli(t).atZone(zone).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")) to java.time.Instant.ofEpochMilli(t).atZone(zone).format(java.time.format.DateTimeFormatter.ofPattern("EEEE", java.util.Locale.ENGLISH)) }
      "list" -> { val next = card.items.filterIndexed { i, x -> !(ticks?.getOrNull(i) ?: x.on) }.firstOrNull()?.label ?: card.items.firstOrNull()?.label ?: ""; next to "${card.items.size} ${if (card.items.size == 1) "thing" else "things"}" }
      "choose" -> "Choose one" to card.items.joinToString(", ") { it.label }
      "letter" -> card.subtitle.ifEmpty { "A draft" } to plain(card.body).replace('\n', ' ')
      else -> g.big to g.line }
  }
  fun hidden(c: Context): Notification = Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_note).setContentTitle("Pip has something for you").setVisibility(Notification.VISIBILITY_PUBLIC).build()
  fun apply(b: Notification.Builder, m: Msg) {
    val c = Store.app; val card = visual(m); val g = Glance(card, m.ticks)
    Lapse.at(m)?.let { val left = it - System.currentTimeMillis(); if (left > 0) b.setTimeoutAfter(left) }
    b.setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(hidden(c)).setContentIntent(target(m)).setContentTitle(card.title).setContentText(listOf(summary(card, g, m.ticks, m.at).first, summary(card, g, m.ticks, m.at).second).filter { it.isNotBlank() }.joinToString(" · "))
    if (!NotificationOptions.small) { b.setStyle(Notification.BigTextStyle().bigText(listOf(card.title, summary(card, g, m.ticks, m.at).first, summary(card, g, m.ticks, m.at).second).plus(g.rows.map { it.first }).filter { it.isNotBlank() }.joinToString("\n"))); return }
    val skin = Colours.skin(if (m.open && Colours.black) Colours.Place.QUESTION else if (m.open) Colours.Place.ASKING else Colours.Place.NORMAL)
    val ink = skin.ink.toArgb(); val ground = skin.paper.toArgb()
    val small = RemoteViews(c.packageName, R.layout.notification_card)
    small.setInt(R.id.ground, "setBackgroundColor", ground); small.setImageViewBitmap(R.id.art, Keep.art(card, ink)); small.setTextViewText(R.id.title, card.title)
    val roomy = c.resources.configuration.fontScale <= 1.15f
    val (bigT, lineT) = summary(card, g, m.ticks, m.at)
    small.setTextViewText(R.id.note_big, bigT.ifEmpty { lineT }); small.setTextViewText(R.id.note_line, if (bigT.isNotEmpty()) lineT else "")
    small.setViewVisibility(R.id.title, if (roomy) View.VISIBLE else View.GONE)
    small.setViewVisibility(R.id.note_line, if (bigT.isNotEmpty() && lineT.isNotEmpty()) View.VISIBLE else View.GONE)
    for (id in listOf(R.id.title, R.id.note_big, R.id.note_line)) small.setTextColor(id, ink)
    small.setOnClickPendingIntent(R.id.ground, target(m))
    val big = Keep.view(c, m.copy(card = card), 0, 180, notice = true)
    big.setViewLayoutHeight(R.id.ground, 180f, android.util.TypedValue.COMPLEX_UNIT_DIP)
    big.setOnClickPendingIntent(R.id.ground, target(m))
    b.setStyle(Notification.DecoratedCustomViewStyle()).setCustomContentView(small).setCustomHeadsUpContentView(small).setCustomBigContentView(big)
  }
  fun due(m: Msg): Bell? = m.card?.raw?.optJSONObject("localBell")?.takeIf { m.id.startsWith("bell-") }?.let { runCatching { Bell.of(it) }.getOrNull() }
  fun bellAction(m: Msg, bell: Bell, what: String): PendingIntent = PendingIntent.getBroadcast(Store.app, (m.id + what).hashCode(), Intent(Store.app, Ring::class.java).setAction(what).putExtra("id", bell.id).putExtra("bell", bell.json().toString()).putExtra("message", m.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}
@Composable fun NotificationChoices(s: Skin) {
  Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
    BasicText("Cards in notifications", style = s.t(22, 800)); Pick(listOf("Small card", "Just words"), if (NotificationOptions.small) 0 else 1, s) { NotificationOptions.small(it == 0) }
    BasicText(if (NotificationOptions.small) "A tiny version of the card: picture, title and the main thing." else "Only the card's words. No picture.", style = s.t(17))
    BasicText("When I tap one", style = s.t(22, 800)); Pick(listOf("Open the card", "Open the chat"), if (NotificationOptions.cardOnTap) 0 else 1, s) { NotificationOptions.opensCard(it == 0) }
    BasicText(if (NotificationOptions.cardOnTap) "Pip opens on that card or question." else "Pip opens the chat at that moment.", style = s.t(17))
  }
}