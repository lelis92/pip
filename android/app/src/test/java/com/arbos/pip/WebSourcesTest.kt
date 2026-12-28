package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import org.json.*

class WebSourcesTest {
  @Test fun onlyThisTurnsSourcesBecomeTappableAndWordsStayBig() {
    Web.turn.clear(); Web.turn += "https://example.org/weather"
    val (text, links) = Web.sources("Rain, says [Weather](https://example.org/weather). See https://example.org/weather, too.")
    assertEquals("Rain, says Weather. See, too.", text)
    assertEquals(listOf(Source("Weather", "https://example.org/weather")), links)
    assertEquals("[Other](https://other.example/)", Web.sources("[Other](https://other.example/)").first)
    Web.turn.clear(); assertTrue(Web.sources("https://example.org/weather").second.isEmpty())
  }
  @Test fun diskCheckpointsNeverKeepRawResultsEvenBeforeTheAnswerCompletes() {
    val m = JSONArray("""[{"role":"assistant","content":[{"type":"tool_call","id":"w","name":"web","arguments":{}}]},{"role":"user","content":[{"type":"tool_result","id":"w","content":"RAW_SEARCH_CANARY"}]}]""")
    assertFalse(OwnMind.diskHistory(m).toString().contains("RAW_SEARCH_CANARY"))
    assertTrue(m.toString().contains("RAW_SEARCH_CANARY")) // the next model round can still use the in-memory results
  }
  @Test fun aFailedSearchStaysFailedAndAGoodOneSaysTheAnswerStands() {
    val failed = Web.said(Web.WebFailure("search_failed")); assertEquals(failed, Web.cleared(failed))
    assertEquals("Nothing found for \"x\".", Web.cleared("Nothing found for \"x\"."))
    assertTrue(Web.cleared("Page https://example.org: words").contains("stands")); assertEquals(Web.FORGOTTEN, Web.cleared(Web.FORGOTTEN))
  }
  @Test fun aFinishedSearchLeavesTheQuestionTheAnswerAndOneLineFromThePhone() {
    fun turn(result: String) = JSONArray().put(JSONObject("""{"role":"user","content":[{"type":"text","text":"Who won?"}]}""")).put(JSONObject("""{"role":"assistant","content":[{"type":"text","text":"Let me look."},{"type":"tool_call","id":"w","name":"web","arguments":{}}]}"""))
      .put(JSONObject().put("role", "user").put("content", JSONArray().put(JSONObject().put("type", "tool_result").put("id", "w").put("content", result)))).put(JSONObject("""{"role":"assistant","content":[{"type":"text","text":"Kane did."}]}"""))
    val good = OwnMind.settleWeb(turn("RAW_CANARY https://a.example")); val s = good.toString()
    assertEquals(2, good.length()); assertFalse(s.contains("RAW_CANARY")); assertFalse(s.contains("tool_")); assertTrue(s.contains("It stands")); assertTrue(s.contains("Kane did."))
    assertEquals(s, OwnMind.settleWeb(JSONArray(s)).toString())
    val bad = OwnMind.settleWeb(turn(Web.said(Web.WebFailure("search_failed")))); assertEquals(4, bad.length()); assertFalse(bad.toString().contains("It stands"))
  }
  @Test fun aSearchBesideAnotherToolKeepsTheOtherTool() {
    val m = JSONArray("""[{"role":"user","content":[{"type":"text","text":"Q"}]},{"role":"assistant","content":[{"type":"tool_call","id":"w","name":"web","arguments":{}},{"type":"tool_call","id":"r","name":"remember","arguments":{}}]},{"role":"user","content":[{"type":"tool_result","id":"w","content":"RAW"},{"type":"tool_result","id":"r","content":"Saved"}]},{"role":"assistant","content":[{"type":"text","text":"A"}]}]""")
    val s = OwnMind.settleWeb(m); assertEquals(4, s.length()); assertFalse(s.toString().contains("RAW")); assertTrue(s.toString().contains("Saved")); assertTrue(s.toString().contains("It stands"))
  }
  @Test fun rawWebResultsAreRemovedButOtherToolResultsAndAnswerLinksSurvive() {
    val m = JSONArray("""[{"role":"assistant","content":[{"type":"tool_call","id":"w","name":"web","arguments":{}},{"type":"tool_call","id":"r","name":"remember","arguments":{}}]},{"role":"user","content":[{"type":"tool_result","id":"w","content":"RAW_SEARCH_CANARY"},{"type":"tool_result","id":"r","content":"Saved"}]},{"role":"assistant","content":[{"type":"text","text":"See [Weather](https://example.org/weather)."}]}]""")
    val scrubbed = OwnMind.forgetWeb(m).toString()
    assertFalse(scrubbed.contains("RAW_SEARCH_CANARY")); assertTrue(scrubbed.contains("Saved")); assertTrue(scrubbed.contains("https://example.org/weather"))
  }
}
