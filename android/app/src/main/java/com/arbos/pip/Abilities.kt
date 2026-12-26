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
  Sheet("My switch is still off", { PermissionReturn.dismiss() }) { k ->
    BasicText("If Android said ‘App was denied access’, or my switch is grey, it needs one more yes from you.", style = k.line())
    Points(GREY.split("\n").map { it.trim() }.filter { it.isNotEmpty() } + if (n == Need.MEDIA) listOf(MUSIC_ACCESS) else emptyList(), k)
    Btn("Open my App info", k, Modifier.fillMaxWidth(), fill = !PermissionReturn.infoOpened) { PermissionReturn.info(a) }
    if (PermissionReturn.infoOpened) Btn("Back to the switch", k, Modifier.fillMaxWidth(), fill = true) { Acts.fix(a, n) }
    Btn("Not now", k, Modifier.fillMaxWidth()) { PermissionReturn.dismiss() } } }

/** He needs a yes before he can do what was asked. It goes away by itself once it is switched on. */
@Composable fun NeedLine(s: Skin) { val n = Hands.need ?: return; val a = LocalContext.current as? android.app.Activity
  LaunchedEffect(n) { while (true) { delay(1000); if (Acts.granted(n)) { Hands.need = null; if (n == Need.MEDIA) Tunes.start(); Brain.feel(Mood.GLAD, 1600, "Thank you"); break } } }
  Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).border(2.dp, s.ink, RoundedCornerShape(8.dp)).padding(14.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(10.dp)) {
    BasicText(n.say, style = s.t(18, 700, lh = 1.28f))
    if (n != Need.CALENDAR) BasicText(GREY, style = s.t(16, lh = 1.3f))
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Btn(n.fix, s, Modifier.weight(1f), fill = true) { a?.let { Acts.fix(it, n) } }; Btn("Not now", s) { Hands.need = null } }
    if (n != Need.CALENDAR) Btn("Open my App info", s, Modifier.fillMaxWidth()) { a?.let(Acts::appInfo) } } }

/** Settings, On this phone: each thing he can do here, On or Off, in one short line. Tap one for what it means and the fix. */
@Composable fun HandsPage(s: Skin) { var l by remember { mutableStateOf(Acts.abilities()) }; var open by remember { mutableStateOf<String?>(null) }
  LaunchedEffect(PermissionReturn.revision) { while (true) { l = Acts.abilities(); delay(1000) } }
  BasicText(if (Minds.isOwn) "When you ask, I can do these here." else "When you ask, your agent can do these here, through me.", style = s.line())
  l.forEach { x -> Setting(x.title, s, short(x), icon = abilityIcon(x.title), state = if (x.on) "On" else "Off", open = { open = x.title }) }
  l.firstOrNull { it.title == open }?.let { x -> AbilitySheet(x, s) { open = null } } }

private fun abilityIcon(t: String) = when { t.startsWith("Open") -> Glyphs.LINK_OUT; t == "Music" -> Glyphs.MUSIC; t.startsWith("Alarms") -> Glyphs.ALARM; t == "Calendar" -> Glyphs.CALENDAR
  t.contains("battery") -> Glyphs.ZAP; t.startsWith("Using apps") -> Glyphs.POINTER; t.startsWith("Call me") -> Glyphs.MIC; else -> Glyphs.PHONE }
/** The one short line. The full words, which the agent hears too, are in the sheet. */
private fun short(x: Ability) = when {
  x.title.startsWith("Open") -> "Any app, any link"
  x.title == "Music" -> if (x.on) "I can see and steer it" else "Needs notification access"
  x.title.startsWith("Alarms") -> if (x.on) x.state else "No clock app takes alarms"
  x.title == "Calendar" -> if (x.on) "Calendars on this phone" else "Needs your yes"
  x.title.contains("battery") -> "Always"
  x.title.startsWith("Using apps") -> if (!Screen.supported) "Not in this version" else if (x.on) "Only when you ask" else if (Screen.enabled()) "Waiting for Android" else "Needs Accessibility"
  x.title.startsWith("Call me") -> if (x.on) "Hold home or power" else "Make me your assistant"
  else -> x.state }

@Composable internal fun AbilitySheet(x: Ability, s: Skin, close: () -> Unit) { val a = LocalContext.current as? android.app.Activity; val n = x.need
  val points = listOf(x.state.trimEnd('.') + ".") + (if (!x.on && n != null) listOf(n.say) else emptyList()) +
    (if (!x.on && n == Need.MEDIA && MUSIC_ACCESS !in n.say) listOf(MUSIC_ACCESS) else emptyList()) +
    (if (!x.on && (n == Need.MEDIA || n == Need.SCREEN)) listOf("If my switch is grey, Android wants one more yes:") + GREY.split("\n").map { it.trim() }.filter { it.isNotEmpty() } else emptyList()) +
    (if (x.title.startsWith("Using apps") && Screen.on) listOf("A small sign with Stop sits at the bottom while I work.", "I never touch settings, the lock screen or password fields.", "Before anything that pays, sends, posts or deletes, I ask you with a held press.") else emptyList())
  Sheet(x.title, close) { k -> Points(points, k)
    if (!x.on && n != null && a != null) Btn(n.fix, k, Modifier.fillMaxWidth(), fill = true) { Acts.fix(a, n) }
    if (!x.on && x.title.startsWith("Call me") && a != null) Btn("Choose me as assistant", k, Modifier.fillMaxWidth(), fill = true) { Acts.pickAssistant(a) }
    if (!x.on && (n == Need.MEDIA || n == Need.SCREEN) && a != null) Btn("Open my App info", k, Modifier.fillMaxWidth()) { Acts.appInfo(a) }
    Btn("Close", k, Modifier.fillMaxWidth(), fill = x.on || (n == null && !x.title.startsWith("Call me"))) { close() } } }
