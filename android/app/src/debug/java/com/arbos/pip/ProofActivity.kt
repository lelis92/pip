package com.arbos.pip

import android.appwidget.*
import android.content.*
import android.os.Bundle
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.graphics.toArgb

/** Emulator proof surfaces only; not included in release APKs. */
class ProofActivity : ComponentActivity() {
  companion object { var keep: android.media.session.MediaSession? = null }
  private var host: AppWidgetHost? = null
  override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState)
    when (intent.getStringExtra("proof")) {
      "reminder" -> {
        val at = System.currentTimeMillis() + 180000
        val bell = Bell("proof-reminder", at, "Time for tea", false, true, "none"); Bells.set(bell)
        val raw = org.json.JSONObject().put("kind", "reminder").put("layout", "date").put("title", "Tea in a moment").put("date", java.time.Instant.ofEpochMilli(at).toString()).put("actions", org.json.JSONArray().put(org.json.JSONArray(listOf("Done reading", "main"))))
        CardData.gallery().firstOrNull { it.kind == "reminder" }?.raw?.optString("art")?.let { raw.put("art", it) }
        Brain.take("proof-reminder-card", org.json.JSONObject().put("k", "card").put("card", raw))
        startActivity(Intent(this, MainActivity::class.java).putExtra("show", "proof-reminder-card")); finish()
      }
      "notify" -> {
        (getSystemService(android.app.NotificationManager::class.java)).cancelAll()
        Brain.log.clear(); Brain.front = false
        val gallery = CardData.gallery()
        for (layout in intent.getStringExtra("layouts")!!.split(",")) { val card = gallery.first { it.layout == layout && it.waits == (layout in setOf("choose", "dial", "list") || it.waits) }
          Brain.take("proof-note-$layout", org.json.JSONObject().put("k", "card").put("card", card.raw).put("text", card.title)) }
        if (intent.hasExtra("only")) { finish(); return }
        Brain.take("proof-note-question", org.json.JSONObject().put("k", "ask").put("kind", "clarify").put("ref", "proof-ref").put("text", "Which train should I book?").put("choices", org.json.JSONArray(listOf("Night train", "Morning train"))))
        Bells.set(Bell("proof-due", System.currentTimeMillis() - 1000, "Water the basil", false, true, "none")); Bells.due("proof-due")
        finish()
      }
      "card" -> {
        val src = intent.getStringExtra("src") ?: "gallery"; val i = intent.getIntExtra("i", 0)
        val raw = if (src == "gallery") CardData.gallery()[i].raw else org.json.JSONArray(java.io.File(filesDir, "stress.json").readText()).getJSONObject(i)
        Brain.log.clear(); Brain.aside.clear(); Brain.focus = null; Brain.chatAt = null; Brain.demo = null
        (getSystemService(android.app.NotificationManager::class.java)).cancelAll()
        val id = "proof-$src-$i-" + System.currentTimeMillis()
        Brain.take(id, org.json.JSONObject().put("k", "card").put("card", raw).put("text", raw.optString("title")))
        startActivity(Intent(this, MainActivity::class.java).putExtra("show", id).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)); finish()
      }
      "pair" -> {
        val g = CardData.gallery(); Brain.log.clear(); Brain.aside.clear(); Brain.focus = null; Brain.chatAt = null; Brain.demo = null
        Brain.take("pair-a", org.json.JSONObject().put("k", "card").put("card", g[intent.getIntExtra("i", 0)].raw).put("text", "a"))
        Brain.take("pair-b", org.json.JSONObject().put("k", "card").put("card", g[intent.getIntExtra("j", 1)].raw).put("text", "b"))
        Brain.aside.add("pair-b"); startActivity(Intent(this, MainActivity::class.java).putExtra("show", "pair-a")); finish()
      }
      "lapse" -> {
        val g = CardData.gallery(); Brain.log.clear(); Brain.aside.clear(); Brain.focus = null; Brain.chatAt = null; Brain.demo = null
        fun card(kind: String, patch: org.json.JSONObject.() -> Unit) = org.json.JSONObject(g.first { it.kind == kind }.raw.toString()).apply(patch)
        val zone = java.time.ZoneId.systemDefault()
        Brain.take("lapse-yesterday", org.json.JSONObject().put("k", "card").put("text", "x").put("card", card("hotel") { put("date", java.time.LocalDate.now(zone).minusDays(1).toString()) }))
        Brain.take("lapse-today", org.json.JSONObject().put("k", "card").put("text", "x").put("card", card("restaurant") { put("date", java.time.LocalDate.now(zone).toString()) }))
        Brain.take("lapse-soon", org.json.JSONObject().put("k", "card").put("text", "x").put("card", card("parking") { put("until", java.time.Instant.now().plusSeconds(25).toString()) }))
        Brain.take("lapse-done", org.json.JSONObject().put("k", "card").put("text", "x").put("card", card("medicine") { put("until", java.time.Instant.now().minusSeconds(600).toString()) }))
        startActivity(Intent(this, MainActivity::class.java).putExtra("show", "lapse-soon")); finish()
      }
      "tunes" -> {
        val ms = android.media.session.MediaSession(applicationContext, "proof"); keep = ms
        ms.setMetadata(android.media.MediaMetadata.Builder().putString(android.media.MediaMetadata.METADATA_KEY_TITLE, "Proof song").putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, "Pip's band").putLong(android.media.MediaMetadata.METADATA_KEY_DURATION, 200000).build())
        ms.setPlaybackState(android.media.session.PlaybackState.Builder().setState(android.media.session.PlaybackState.STATE_PLAYING, 30000, 1f).setActions(android.media.session.PlaybackState.ACTION_PAUSE or android.media.session.PlaybackState.ACTION_SKIP_TO_NEXT or android.media.session.PlaybackState.ACTION_PLAY).build())
        ms.isActive = true; startActivity(Intent(this, MainActivity::class.java)); finish()
      }
      "sign" -> { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ Screen.sign(true) }, 2500); finish() }
      "pinw" -> { AppWidgetManager.getInstance(this).requestPinAppWidget(ComponentName(this, Widget::class.java), null, null); finish() }
      "alarm" -> { startActivity(Intent(this, Awake::class.java).putExtra("bell", Bell("proof", System.currentTimeMillis(), "Čas na čaj. Ľahký oddych.", true, true, "none").json().toString())); finish() }
      "widgets" -> {
        val manager = AppWidgetManager.getInstance(this); val h = AppWidgetHost(this, 972); host = h; h.startListening()
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 80, 24, 40); setBackgroundColor(Colours.ground()) }
        for (provider in listOf(Widget::class.java, CardWidget::class.java)) {
          val id = h.allocateAppWidgetId(); val component = ComponentName(this, provider)
          check(manager.bindAppWidgetIdIfAllowed(id, component)) { "Grant bind with adb shell appwidget grantbind --package com.arbos.pip" }
          val view = h.createView(this, id, manager.getAppWidgetInfo(id)); layout.addView(view, LinearLayout.LayoutParams(-1, 850))
          manager.notifyAppWidgetViewDataChanged(id, R.id.ground)
          sendBroadcast(Intent(this, provider).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(id)))
        }
        setContentView(layout)
      }
      else -> setContent {
        val skin = Colours.skin()
        Column(Modifier.fillMaxSize().background(skin.paper).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
          val letters = "á ä č ď é í ĺ ľ ň ó ô ŕ š ť ú ý ž\nÁ Ä Č Ď É Í Ĺ Ľ Ň Ó Ô Ŕ Š Ť Ú Ý Ž"
          for (weight in listOf(500, 700, 800)) { BasicText("Hanken $weight", style = skin.t(18, 700)); BasicText(letters, style = skin.t(24, weight)) }
          BasicText("Doto 900", style = skin.t(18, 700)); BasicText(letters, style = TextStyle(fontFamily = Doto, fontWeight = FontWeight(900), fontSize = 24.sp, color = skin.ink))
        }
      }
    }
  }
  override fun onDestroy() { host?.let { it.stopListening(); it.deleteHost() }; super.onDestroy() }
}