package com.arbos.pip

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

private const val GREY = "If my switch is grey, Android wants one more yes first: open my App info, tap the three dots at the top, choose Allow restricted settings, then come back."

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
    val n = x.need; if (!x.on && n != null && a != null) Btn(n.fix, s, Modifier.fillMaxWidth()) { Acts.fix(a, n) }
    if (!x.on && x.title.startsWith("Call me") && a != null) Btn("Choose me as assistant", s, Modifier.fillMaxWidth()) { Acts.pickAssistant(a) } } }
  if (l.any { !it.on && (it.need == Need.MEDIA || it.need == Need.SCREEN) }) { BasicText(GREY, style = s.t(16, lh = 1.3f)); if (a != null) Btn("Open my App info", s, Modifier.fillMaxWidth()) { Acts.appInfo(a) } }
  if (Screen.on) BasicText("While I use an app for you, a small sign with Stop sits at the bottom of the screen. I never touch settings, the lock screen or password fields, and I ask you with a held press before anything that pays, sends, posts or deletes.", style = s.t(16, lh = 1.3f)) }