package com.arbos.pip

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextDecoration

private val MARK = Regex("""\*\*(.+?)\*\*|`([^`\n]+)`|\[([^]\n]+)]\((https?://[^)\s]+)\)|(https?://[^\s<>)]+)""")
/** Light Markdown: bold, code, links, headings and bullets. */
fun rich(src: String): AnnotatedString = buildAnnotatedString { var code = false
  src.trim().lines().forEachIndexed { n, raw -> if (raw.startsWith("```")) { code = !code; return@forEachIndexed }; if (n > 0 && length > 0) append("\n")
    if (code) { withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = androidx.compose.ui.unit.TextUnit(.6f, androidx.compose.ui.unit.TextUnitType.Em))) { append(raw) }; return@forEachIndexed }
    val head = raw.startsWith("#"); val line = raw.trimStart('#').let { if (head) it.trim() else it }.replace(Regex("""^(\s*)[-*] """), "$1• ")
    if (head) pushStyle(SpanStyle(fontWeight = FontWeight(800))); var at = 0
    for (m in MARK.findAll(line)) { append(line.substring(at, m.range.first)); at = m.range.last + 1; val (b, c, t, u, bare) = m.destructured
      when { b.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight(800))) { append(b) }; c.isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(c) }
        else -> withLink(LinkAnnotation.Url(u.ifEmpty { bare }, TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline)))) { append(t.ifEmpty { bare }) } } }
    append(line.substring(at)); if (head) pop() } }
fun plain(s: String) = rich(s).text
/** Shows what has been said so far and lets the newest syllables fade in; the rest already holds its place. */
fun unfolding(a: AnnotatedString, said: Int, ink: Color): AnnotatedString { val e = Speech.beats(a.text); if (said >= e.size) return a
  return buildAnnotatedString { append(a); val hide = if (said == 0) 0 else e[said - 1]; addStyle(SpanStyle(color = Color.Transparent), hide, a.length)
    for (k in 0..1) { val w = said - 1 - k; if (w >= 0) addStyle(SpanStyle(color = ink.copy(alpha = .45f + .3f * k)), if (w == 0) 0 else e[w - 1], e[w]) } } }
