package com.arbos.pip

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

/** The pages an answer used: small underlined names under his big words, each opening in the browser (DESIGN.md: one type scale, 48 dp to touch). */
@Composable fun Sources(m: Msg, s: Skin) { val l = m.links?.takeIf { it.isNotEmpty() } ?: return; val open = LocalUriHandler.current
  Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = Gap.s), Arrangement.spacedBy(Gap.l), Alignment.CenterVertically) {
    l.forEach { x -> BasicText(Web.host(x.url), Modifier.heightIn(min = 48.dp).wrapContentHeight().clickable(role = Role.Button) { runCatching { open.openUri(x.url) } }.semantics { contentDescription = "Open " + x.title.ifBlank { Web.host(x.url) } },
      s.t(17, 700).copy(textDecoration = TextDecoration.Underline)) } } }
