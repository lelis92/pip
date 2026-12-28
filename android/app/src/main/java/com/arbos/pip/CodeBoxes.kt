package com.arbos.pip

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.*
import androidx.compose.foundation.text.input.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop

/**
 * An invitation code, one box for each character, with the dashes already there. It is one text field underneath, so
 * typing, pasting and screen readers work as usual. Whatever goes in is tidied: capitals, no dashes, twelve at most.
 */
@Composable fun CodeBoxes(v: String, s: Skin, m: Modifier = Modifier, set: (String) -> Unit) {
  val field = remember { TextFieldState(Invite.typed(v)) }; val code = Invite.typed(field.text.toString()); var focused by remember { mutableStateOf(false) }; val put by rememberUpdatedState(set)
  LaunchedEffect(v) { val n = Invite.typed(v); if (n != Invite.typed(field.text.toString())) field.setTextAndPlaceCursorAtEnd(n) } // filled in by a link
  LaunchedEffect(field) { snapshotFlow { Invite.typed(field.text.toString()) }.drop(1).collect { put(it) } }
  BasicTextField(field, m.fillMaxWidth().onFocusChanged { focused = it.isFocused }.semantics { contentDescription = "Invitation code, twelve letters and digits" },
    // only dashes, strays and extra letters are taken out here; capitals are just how it is shown, as rewriting every key loses quick ones
    inputTransformation = { val raw = asCharSequence().toString(); val n = Invite.typed(raw); if (n.length != raw.length) replace(0, length, n); if (changes.changeCount > 0 || selection.collapsed) placeCursorAtEnd() },
    textStyle = s.t(18, color = Color.Transparent), lineLimits = TextFieldLineLimits.SingleLine, cursorBrush = SolidColor(Color.Transparent),
    // the password kind only means: no word guesses, which fight the tidying and drop letters. Nothing is hidden.
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
    decorator = { inner -> Box(contentAlignment = Alignment.Center) {
      BoxWithConstraints(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
        val gap = 3.dp; val dash = 10.dp; val w = minOf((maxWidth - gap * 13 - dash * 2) / 12, 40.dp)
        // the letters follow the box, not the font setting, so a full code always fits on one line
        val size = with(LocalDensity.current) { (w * .78f).toSp() }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(gap, Alignment.CenterHorizontally), Alignment.CenterVertically) {
          repeat(12) { i ->
            if (i == 4 || i == 8) Box(Modifier.width(dash).height(2.dp).padding(horizontal = 1.dp).border(1.dp, s.ink))
            val next = focused && i == code.length
            Box(Modifier.width(w).height(50.dp).border(if (next) 4.dp else Calm.BORDER, s.ink, androidx.compose.foundation.shape.RoundedCornerShape(4.dp)), Alignment.Center) {
              BasicText(code.getOrNull(i)?.toString() ?: "", style = s.t(18, 800).copy(fontSize = size, lineHeight = size, textAlign = TextAlign.Center)) } } } }
      Box(Modifier.matchParentSize().alpha(0f)) { inner() } } })
}
