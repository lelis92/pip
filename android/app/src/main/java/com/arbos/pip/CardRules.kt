package com.arbos.pip

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.abs

object CardRules {
  fun onlySeen(label: String) = label.trim().lowercase().trimEnd('.', '!') in setOf("done reading", "got it", "seen", "read it", "understood", "thanks", "close")
  fun time(c: CardData, created: Long): Long? {
    val word = c.until.ifEmpty { c.date }
    val relative = Regex("^\\+(\\d+):(\\d+)$").find(word)
    return if (relative != null) created + relative.groupValues[1].toLong() * 3600000 + relative.groupValues[2].toLong() * 60000 else moment(word)?.toInstant()?.toEpochMilli()
  }
  fun bell(c: CardData, created: Long): Bell? {
    if (c.kind !in setOf("reminder", "alarm", "timer")) return null
    val at = time(c, created) ?: return null
    return Bells.all.filter { abs(it.at - at) <= 60000 }.minByOrNull { abs(it.at - at) }
  }
}
@Composable fun ReminderTruth(m: Msg, c: CardData, s: Skin) {
  var cancelled by remember(m.id) { mutableStateOf(false) }; val bell = CardRules.bell(c, m.at)
  if (cancelled) { BasicText("I've cancelled this reminder.", Modifier.padding(top = 16.dp), s.t(20, 700)); return }
  if (bell == null) return
  val left by produceState((bell.at - System.currentTimeMillis()).coerceAtLeast(0), bell.id) { while (true) { value = (bell.at - System.currentTimeMillis()).coerceAtLeast(0); delay(1000) } }
  val clock = java.time.Instant.ofEpochMilli(bell.at).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
  Column(Modifier.fillMaxWidth().padding(top = 16.dp).border(if (s.px) Calm.BORDER else 1.dp, s.line, Calm.EDGE).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    BasicText(if (bell.ring) "I'll ring at $clock." else if (bell.write) "I'll write to you at $clock." else "Kept on this phone for $clock.", style = s.t(22, 700))
    val seconds = left / 1000
    BasicText(if (seconds == 0L) "It's time." else if (seconds >= 3600) "%d h %02d min left".format(seconds / 3600, seconds / 60 % 60) else "%d:%02d left".format(seconds / 60, seconds % 60), style = s.t(20, 800))
    HoldBtn(holdWords("Cancel reminder"), s, Modifier.fillMaxWidth()) { Bells.drop(bell.id); cancelled = true }
  }
}
