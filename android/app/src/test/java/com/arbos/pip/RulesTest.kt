package com.arbos.pip

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.OffsetDateTime
import java.time.ZoneId

/** The rules Just Pip enforces in code, against the same cases the reference loop and the service are tested with. */
class RulesTest {
  private val rules = Rules(File("src/main/assets/mind.json").readText())
  private val cases = JSONObject(javaClass.classLoader!!.getResource("rules-fixtures.json")!!.readText())
  private fun rows(k: String) = cases.getJSONArray(k).let { a -> (0 until a.length()).map { a.getJSONArray(it) } }

  @Test fun answerLanguageIsDecidedByThePhone() {
    for (r in rows("language")) assertEquals(r.getString(0), r.getString(2), rules.language(r.getString(0), r.optString(1).takeIf { !r.isNull(1) }))
  }
  @Test fun carefulTopicsAndTheMessageAfterThemThinkHard() {
    for (r in rows("careful")) assertEquals(r.getString(0), r.getBoolean(2), rules.careful(r.getString(0), r.getString(1)))
  }
  @Test fun thanksIsNotAQuestion() {
    for (r in rows("ack")) assertEquals(r.getString(0), r.getBoolean(1), rules.ack(r.getString(0)))
    cases.getJSONArray("how").let { for (i in 0 until it.length()) { val c = it.getJSONArray(i); assertEquals(c.getString(0), c.getString(1), rules.how(c.getString(0))) } }
    assertEquals("ack", rules.how("OK, thanks!")); assertEquals("detail", rules.how("Explain step by step please")); assertEquals("short", rules.how("What's for dinner?"))
  }
  @Test fun claimsOfFinishedActionsAreFound() {
    for (r in rows("claims")) assertEquals(r.getString(0), r.getJSONArray(1).let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }, rules.claims(r.getString(0)))
  }
  @Test fun aReplyClearlyInAnotherLanguageIsCaught() {
    for (r in rows("off_language")) assertEquals(r.getString(0), r.getBoolean(2), rules.offLanguage(r.getString(0), r.getString(1)))
    assertTrue(rules.recheck(setOf("language"), "sk").contains("only in Slovak"))
  }
  @Test fun aClaimNeedsTheMatchingActionThisTurn() {
    assertEquals(setOf("remind"), rules.wrongClaims("Got it! I'll remind you at eight.", emptySet()))
    assertEquals(emptySet<String>(), rules.wrongClaims("Got it! I'll remind you at eight.", setOf("remind")))
    assertEquals(emptySet<String>(), rules.wrongClaims("Got it, I'll remind you in ten minutes.", setOf("phone:time")))
    assertEquals(setOf("remember"), rules.wrongClaims("Zubárka je zapísaná.", setOf("remind")))
    assertEquals(setOf("send"), rules.wrongClaims("I've sent it to Sam.", setOf("remember")))
  }
  @Test fun wordsBeforeAToolResultAreShownOnlyIfEveryToolWorked() {
    assertEquals("It's on your phone.", rules.shown("It's on your phone.", listOf("Got it! Eight o'clock."), false, "en"))
    assertEquals("Got it! Eight o'clock.", rules.shown("", listOf("Got it! Eight o'clock."), true, "en"))
    assertEquals("Hm, that didn't work, so nothing changed.", rules.shown("", listOf("Got it! Eight o'clock."), false, "en"))
    assertEquals("Hm, to nevyšlo, takže sa nič nezmenilo.", rules.shown("", emptyList(), true, "sk"))
  }
  @Test fun thePhoneBlockIsTheSameAsTheReferenceLoops() {
    for (r in rows("phone_block")) {
      val now = OffsetDateTime.parse(r.getString(0)).atZoneSameInstant(ZoneId.of(r.getString(1)))
      assertEquals(r.getString(4), rules.phoneBlock(now, r.getString(2), r.getString(3)))
    }
  }
  @Test fun theFirstLanguageIsThePhones() {
    assertEquals("sk", rules.startLanguage(java.util.Locale.forLanguageTag("sk-SK")))
    assertEquals("en", rules.startLanguage(java.util.Locale.forLanguageTag("nb-NO")))
  }
  @Test fun invitationCodesReadLikeTheService() {
    for (r in rows("invite")) assertEquals(r.getString(0), r.optString(1).takeIf { !r.isNull(1) }, Invite.normal(r.getString(0)))
    assertEquals("ABCDEFGHJKMN", Invite.typed("abcd-efgh-jkmn")); assertEquals("ABCDEFGHJKMN", Invite.typed("Here you go!\nCode: ABCD-EFGH-JKMN\nLink: pip://join/x"))
    assertEquals("ABCDEFGHJKMN", Invite.typed(" pip://join/abcdefghjkmn ")); assertEquals("0101", Invite.typed("oi-0l")); assertEquals("ABCDE", Invite.typed("ab cd-e")); assertEquals(12, Invite.typed("A".repeat(40)).length); assertEquals("", Invite.typed("-- "))
    assertEquals("ABCD-EFGH-JKMN", Invite.fromLink("pip://join/abcdefghjkmn")?.let(Invite::pretty))
    assertNull(Invite.fromLink("pip://pair/abcdefghjkmn")); assertNull(Invite.fromLink("https://example.com/join/ABCDEFGHJKMN"))
  }
  @Test fun everySetUpFailureHasItsOwnFriendlySentenceButWrongUsedAndOldShareOne() {
    val offline = Invite.said(null, true); val wrong = Invite.said("invite_invalid", false)
    val all = listOf(offline, wrong, Invite.said("invite_required", false), Invite.said("try_later", false), Invite.said("global_limit", false), Invite.said("unavailable", false), Invite.said("paused", false))
    assertEquals(6, all.toSet().size)   // service down and paused say the same
    assertTrue(wrong.contains("used up") && wrong.contains("too old"))
    for (t in all) { assertFalse(t, t.contains("error", true) || t.contains("invalid", true) || t.contains("_")); assertTrue(t, t.length < 140) }
  }
  @Test fun aTrimmedChatStartsWithTheirWordsNeverWithAToolResult() {
    fun msg(role: String, type: String) = JSONObject().put("role", role).put("content", JSONArray().put(JSONObject().put("type", type).put("text", "x")))
    val chat = JSONArray(listOf(msg("user", "text"), msg("assistant", "tool_call"), msg("user", "tool_result"), msg("assistant", "text"), msg("user", "text"), msg("assistant", "text")))
    val t = trimHistory(chat, 4)!!
    assertEquals(2, t.length()); assertEquals("user", t.getJSONObject(0).getString("role")); assertEquals("text", t.getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("type"))
    assertNull(trimHistory(JSONArray(listOf(msg("user", "text"), msg("assistant", "text"))), 1))
    val withBlock = JSONArray(listOf(JSONObject().put("role", "user").put("content", JSONArray().put(JSONObject().put("type", "text").put("text", "Hello")).put(JSONObject().put("type", "text").put("text", "<phone>Now</phone>")))))
    assertEquals("Hello", lastSaid(withBlock))
  }
  @Test fun theRulesTheAppSendsAreTheSharedOnes() {
    val text = File("src/main/assets/mind-rules.md").readText()
    for (must in listOf("Lactose-free is not milk-free", "Something is done only when its tool result says so", "Say a warning once", "replaces", "<phone>")) assertTrue(must, text.contains(must))
    // he cares: no more "don't bring it up", but bounded, never painful small talk, never an invented memory or day (FEELINGS.md)
    assertFalse(text.contains("don't bring it up otherwise")); for (must in listOf("Caring", "only when the phone block offers it", "let it go", "Never invent a memory, a detail or a day", "ask gently, once", "A death or a break-up: only when they bring it up", "Meeting someone new")) assertTrue(must, text.contains(must))
    val ts = File("src/main/java/com/arbos/pip/ThinkingService.kt").readText(); assertTrue("remember says what kind of thing it is", ts.contains("\"painful\"") && ts.contains("Minds.memory()"))
    assertFalse("the time must not be in the system text, or every call misses the cache", File("src/main/java/com/arbos/pip/ThinkingService.kt").readText().contains("ZonedDateTime.now()"))
  }
}
