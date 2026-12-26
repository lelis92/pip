package com.arbos.pip

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val GREY = "1. Open my App info.\n2. Tap the three dots at the top, then Allow restricted settings.\n3. Come back and switch me on."
const val MUSIC_ACCESS = "Android’s switch covers all notifications. I only use it for the music player, never your messages."

/** Every route to these two Android switches shares this return path, including a recreated activity. */
object PermissionReturn {
  var revision by mutableIntStateOf(0)
  var showing by mutableStateOf<Need?>(null)
  var infoOpened by mutableStateOf(false)
  fun leaving(n: Need) { if (n == Need.CALENDAR) return
    Store.prefs.edit().putString("switch_pending", n.name).apply(); showing = null }
  fun resume() { revision++; val n = runCatching { Need.valueOf(Store.prefs.getString("switch_pending", "")!!) }.getOrNull() ?: return
    if (Acts.granted(n)) { dismiss(); if (n == Need.MEDIA) Tunes.start() }
    else { infoOpened = Store.prefs.getBoolean("switch_info_opened", false); showing = n } }
  fun info(a: android.app.Activity) { infoOpened = true; Store.prefs.edit().putBoolean("switch_info_opened", true).apply(); Acts.appInfo(a) }
  fun dismiss() { showing = null; infoOpened = false; Store.prefs.edit().remove("switch_pending").remove("switch_info_opened").apply() }
}
@Composable fun PermissionHelp() { val n = PermissionReturn.showing ?: return; val a = LocalContext.current as? android.app.Activity ?: return
  val s = Colours.skin(Colours.Place.SHEET)
  androidx.compose.ui.window.Dialog({ PermissionReturn.dismiss() }) {
    Column(Modifier.fillMaxWidth().background(s.paper, RoundedCornerShape(12.dp)).verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(14.dp)) {
      BasicText("My switch is still off", style = s.t(26, 800))
      BasicText("If Android said ‘App was denied access’, or my switch is grey, it needs one more yes from you.", style = s.t(18, 700))
      BasicText(GREY, style = s.t(18, 700))
      if (n == Need.MEDIA) BasicText(MUSIC_ACCESS, style = s.t(17))
      Btn("Open my App info", s, Modifier.fillMaxWidth(), fill = !PermissionReturn.infoOpened) { PermissionReturn.info(a) }
      if (PermissionReturn.infoOpened) Btn("Back to the switch", s, Modifier.fillMaxWidth(), fill = true) { Acts.fix(a, n) }
      Btn("Not now", s, Modifier.fillMaxWidth()) { PermissionReturn.dismiss() }
    }
  }
}

/** He needs a yes before he can do what was asked. It goes away by itself once it is switched on. */
@Composable fun NeedLine(s: Skin) { val n = Hands.need ?: return; val a = LocalContext.current as? android.app.Activity
  LaunchedEffect(n) { while (true) { delay(1000); if (Acts.granted(n)) { Hands.need = null; if (n == Need.MEDIA) Tunes.start(); Brain.feel(Mood.GLAD, 1600, "Thank you"); break } } }
  Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).border(2.dp, s.ink, RoundedCornerShape(8.dp)).padding(14.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(10.dp)) {
    BasicText(n.say, style = s.t(18, 700, lh = 1.28f))
    if (n != Need.CALENDAR) BasicText(GREY, style = s.t(16, lh = 1.3f))
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Btn(n.fix, s, Modifier.weight(1f), fill = true) { a?.let { Acts.fix(it, n) } }; Btn("Not now", s) { Hands.need = null } }
    if (n != Need.CALENDAR) Btn("Open my App info", s, Modifier.fillMaxWidth()) { a?.let(Acts::appInfo) } } }

/** Settings: each thing he can do on this phone, and whether it is on. */
@Composable fun HandsPage(s: Skin) { val a = LocalContext.current as? android.app.Activity; var l by remember { mutableStateOf(Acts.abilities()) }
  LaunchedEffect(Unit) { while (true) { delay(1000); l = Acts.abilities() } }
  BasicText(if (Minds.isOwn) "When you ask, I can help with these things on this phone. Each one asks you the first time it's needed." else "When you ask, your agent can do these things on this phone through me. Each one asks you the first time it's needed.", style = s.t(17, lh = 1.3f))
  l.forEach { x -> Column(Modifier.fillMaxWidth().semantics(true) { stateDescription = if (x.on) "On" else "Off" }, Arrangement.spacedBy(8.dp)) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { BasicText(x.title, Modifier.weight(1f), s.t(22, 800, lh = 1.15f)); BasicText(if (x.on) "On" else "Off", style = s.t(17, 800)) }
    BasicText(x.state, style = s.t(16, lh = 1.3f))
    val n = x.need; if (n == Need.MEDIA && !x.on) BasicText(MUSIC_ACCESS, style = s.t(16, lh = 1.3f))
    if (!x.on && n != null && a != null) Btn(n.fix, s, Modifier.fillMaxWidth()) { Acts.fix(a, n) }
    if (!x.on && x.title.startsWith("Call me") && a != null) Btn("Choose me as assistant", s, Modifier.fillMaxWidth()) { Acts.pickAssistant(a) } } }
  if (l.any { !it.on && (it.need == Need.MEDIA || it.need == Need.SCREEN) }) { BasicText(GREY, style = s.t(16, lh = 1.3f)); if (a != null) Btn("Open my App info", s, Modifier.fillMaxWidth()) { Acts.appInfo(a) } }
  if (Screen.on) BasicText("While I use an app for you, a small sign with Stop sits at the bottom of the screen. I never touch settings, the lock screen or password fields, and I ask you with a held press before anything that pays, sends, posts or deletes.", style = s.t(16, lh = 1.3f)) }