package com.arbos.pip

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*

/** Only called from a person's tap. Never submits a message to the connected agent. */
fun shareComputer(context: Context, words: String, who: String) {
  context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words), "Send this to $who").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable fun ComputerLine(s: Skin) {
  val context = LocalContext.current
  val away = Brain.online != true
  val trouble = Brain.computerKind == ComputerState.Kind.UNREACHABLE
  val codex = Brain.half?.of == "Codex" || Store.prefs.getString("agentKind", "") == "Codex"
  val who = if (codex) "Codex" else "Hermes"
  Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(Gap.s)) {
    if (away) {
      if (Brain.status != Brain.computerLine) BasicText(Brain.computerLine, style = s.title())  // the top line says it already, unless he dozes
      if (Brain.computerSince.isNotEmpty()) BasicText(Brain.computerSince, style = s.line())
      if (Brain.computerKind == ComputerState.Kind.UPDATING) BasicText("A little change. I'm waiting here.", style = s.line())
      if (trouble) {
        BasicText("If it's on, $who can help me find it.", style = s.line())
        Btn("Ask $who", s, Modifier.fillMaxWidth()) { shareComputer(context, if (codex) ComputerHelp.REPAIR else ComputerHelp.HERMES, who) }
      }
    } else if (Brain.keepTip.isNotEmpty()) {
      BasicText(Brain.keepTip, style = s.line())
      Btn("Ask Codex", s, Modifier.fillMaxWidth()) { shareComputer(context, ComputerHelp.PERMANENT, "Codex"); Brain.hushKeepTip() }
      Btn("Not now", s, Modifier.fillMaxWidth()) { Brain.hushKeepTip() }
    }
  }
}
