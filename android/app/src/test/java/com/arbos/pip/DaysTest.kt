package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class DaysTest {
  private val Z = ZoneId.of("Europe/Bratislava")
  private fun at(day: Int, h: Int, m: Int = 0, z: ZoneId = Z) = ZonedDateTime.of(2027, 1, day, h, m, 0, 0, z)
  /** An opening at which his face shows what happened, as it does when nothing is going on. */
  private fun step(s: Days.State, t: ZonedDateTime) = Days.reveal(Days.open(s, t))

  // ---- the story itself

  @Test fun everyBeatIsWrittenInEnglishAndSlovakAndFitsUnderHisFace() {
    // every name they or he might choose: the line above his face is one line on a small phone
    val all = DaysStory.THREADS.mapNotNull { it.ask }.fold(listOf(emptyMap<String, Int>())) { acc, a -> acc.flatMap { m -> a.options.indices.map { m + (a.key to it) } } }.map { Days.State(1, answers = it) }
    for (t in DaysStory.THREADS) for (b in t.beats) for (st in all) {
      for (l in listOf("en", "sk")) { val s = Days.fill(b.line.of(l), st, l)
        assertTrue("${b.id} $l line empty", s.isNotBlank()); assertTrue("${b.id} $l line too long (${s.length}): $s", s.length <= 32)
        assertFalse("${b.id} $l line left a placeholder: $s", '{' in s) }
      assertTrue("${b.id} fact too long", Days.fill(b.fact, Days.State(1), "en").length <= 130)
      assertNotEquals("${b.id}: the Slovak line is the English one", b.line.en, b.line.sk) } }

  @Test fun noLineOrFactIsUsedTwice() {
    val all = DaysStory.THREADS.flatMap { it.beats }
    assertEquals(all.size, all.map { it.id }.toSet().size)
    assertEquals(all.size, all.map { it.line.en }.toSet().size); assertEquals(all.size, all.map { it.line.sk }.toSet().size)
    assertEquals(all.size, all.map { it.fact }.toSet().size) }

  @Test fun thereIsMaterialForMoreThanFourWeeksOfDailyBeats() {
    // the shortest way through every thread (the branch that has fewer beats)
    val n = DaysStory.THREADS.sumOf { t -> t.beats.count { it.only == null } + if (t.beats.any { it.only != null }) t.beats.filter { it.only != null }.groupBy { it.only }.values.minOf { it.size } else 0 }
    assertTrue("only $n beats", n >= 35) }

  @Test fun noNorwegianAndNoCzechSneaksIntoSlovak() {
    for (b in DaysStory.THREADS.flatMap { it.beats }) { val s = b.line.sk.lowercase()
      for (w in listOf("å", "ø", "æ", "ř", "ů", "ě")) assertFalse("${b.id}: $s", w in s) } }

  // ---- what happens in what order

  @Test fun theFirstDayIsTheOddLightAndTheSecondPicksItUp() {
    var s = Days.State(7); s = step(s, at(4, 18)); assertEquals("light-0", s.log.single())
    s = step(s, at(5, 9)); assertEquals(listOf("light-0", "light-1"), s.log) }

  @Test fun atMostTwoThreadsRunAtOnce() {
    for (seed in 1L..40L) { var s = Days.State(seed)
      for (d in 1..90) { s = step(s, at(1, 10).plusDays(d.toLong())) }
      val byThread = s.log.groupBy { it.substringBefore('-') }
      // a thread is running from its first beat to its last
      for (k in s.log.indices) { val running = byThread.filter { (_, ids) -> s.log.indexOf(ids.first()) <= k && s.log.indexOf(ids.last()) >= k }
        assertTrue("seed $seed at $k: ${running.keys}", running.size <= 2) } } }

  @Test fun everyThreadEndsAndBeatsInAThreadComeInOrder() {
    for (seed in 1L..40L) { var s = Days.State(seed); repeat(90) { s = step(s, at(1, 10).plusDays(it.toLong())) }
      for (t in DaysStory.THREADS) { val ids = s.log.filter { it.substringBefore('-') == t.id }
        assertTrue("seed $seed ${t.id} not finished: $ids", Days.finished(t, s))
        assertEquals(ids, ids.sortedBy { id -> t.beats.indexOfFirst { it.id == id } }) }
      assertNull(Days.next(s)) } }

  @Test fun theOrderAfterTheFirstTwoDependsOnTheSeed() {
    val starts = (1L..20L).map { seed -> var s = Days.State(seed); repeat(16) { s = step(s, at(1, 10).plusDays(it.toLong())) }; s.log.map { it.substringBefore('-') }.distinct().take(3) }
    assertTrue(starts.all { it.take(2) == listOf("light", "wink") }); assertTrue(starts.map { it[2] }.toSet().size >= 3) }

  // ---- time passing while the app is closed

  @Test fun openingAgainTheSameDayChangesNothing() {
    var s = step(Days.State(3), at(4, 9)); val a = s
    for (h in 10..23) s = step(s, at(4, h)); assertEquals(a.log, s.log); assertEquals(1, s.days)
    // after midnight it is still the same day for him, until four in the morning
    s = step(s, at(5, 2)); assertEquals(a.log, s.log) }

  @Test fun theFirstWeekHasSomethingNewEveryDayItIsOpened() {
    var s = Days.State(11); for (d in 0 until 7) { val before = s.log.size; s = Days.reveal(step(s, at(1, 18).plusDays(d * 3L))); assertTrue("open-day ${d + 1}", s.log.size > before) } }

  @Test fun aLongAbsenceMovesHimALittleAndNeverMore() {
    var s = step(Days.State(5), at(1, 18)); s = step(s, at(2, 18)); val n = s.log.size
    s = Days.open(s, at(2, 18).plusDays(40)); assertEquals(n + 2, s.log.size)
    // shown one after the other: the older first
    assertEquals(s.log[n], Days.pending(s)!!.id); s = Days.reveal(s); assertEquals(s.log[n + 1], Days.pending(s)!!.id); s = Days.reveal(s); assertNull(Days.pending(s))
    // two days away is one step
    s = Days.open(s, at(2, 18).plusDays(42)); assertEquals(n + 3, s.log.size) }

  @Test fun afterTheFirstWeekNeverTwoQuietDaysInARow() {
    for (seed in 1L..30L) { var s = Days.State(seed); var quiet = 0
      for (d in 0 until 40) { val before = s.log.size; s = step(s, at(1, 18).plusDays(d.toLong()))
        if (s.log.size == before && Days.next(s) != null) quiet++ else quiet = 0; assertTrue("seed $seed day $d", quiet <= 1) } } }

  @Test fun someoneWhoComesTwiceAWeekAlwaysFindsSomethingNew() {
    for (seed in 1L..20L) { var s = Days.State(seed); for (k in 0 until 16) { val before = s.log.size; s = Days.reveal(step(s, at(1, 19).plusDays(k / 2 * 7L + k % 2 * 3L)))
      assertTrue("seed $seed visit $k", s.log.size - before in 1..2) } } }

  @Test fun theClockMovedBackDoesNotRewindOrFreezeHim() {
    var s = step(Days.State(4), at(10, 18)); s = step(s, at(11, 18)); val n = s.log.size
    // a year back: nothing new, nothing lost
    s = step(s, at(11, 18).minusYears(1)); assertEquals(n, s.log.size)
    // and the next day of that clock is a normal new day, not a year of waiting
    s = step(s, at(12, 18).minusYears(1)); assertEquals(n + 1, s.log.size) }

  @Test fun theClockMovedFarForwardGivesOneStepNotABacklog() {
    var s = step(Days.State(4), at(10, 18)); val n = s.log.size
    s = step(s, at(10, 18).plusYears(2)); assertTrue(s.log.size - n in 1..2) }

  @Test fun flyingAcrossTimeZonesIsNotAnExtraDay() {
    // 18:00 in Bratislava, then three hours later 07:00 the next day in Tokyo: not a new day for him yet
    var s = step(Days.State(4), at(10, 18)); val n = s.log.size
    s = step(s, at(10, 21).withZoneSameInstant(ZoneId.of("Asia/Tokyo"))); assertEquals(n, s.log.size)
    s = step(s, at(11, 12).withZoneSameInstant(ZoneId.of("Asia/Tokyo"))); assertEquals(n + 1, s.log.size) }

  @Test fun theStateSurvivesBeingWrittenAndReadBack() {
    var s = Days.State(99); for (d in 0 until 12) s = step(s, at(1, 18).plusDays(d.toLong()))
    s = Days.answer(s, "light", 1); s = Days.reveal(s)
    assertEquals(s, Days.read(Days.write(s))); assertNull(Days.read("not json")); assertNull(Days.read(null)) }

  @Test fun theSameOpeningsGiveTheSameDays() {
    fun run(seed: Long) = (0 until 30).fold(Days.State(seed)) { s, d -> step(s, at(1, 18).plusDays(d.toLong()).plusMinutes(d * 7L)) }
    assertEquals(run(42), run(42)) }

  // ---- the person's answers

  private fun toAsk(seed: Long, thread: String): Days.State { var s = Days.State(seed); var d = 0L
    while (Days.openAsk(s)?.key != thread) { s = Days.reveal(Days.open(s, at(1, 18).plusDays(d++))); check(d < 80) }
    return s }

  @Test fun anAnswerChangesWhatHappensLaterAndIsRemembered() {
    val s = toAsk(3, "light")
    val dot = Days.answer(s, "light", 0); val spark = Days.answer(s, "light", 1)
    fun later(x: Days.State): String { var y = x; var d = 30L; while (y.log.none { it == "light-3" }) y = step(y, at(1, 18).plusDays(d++)); return Days.line(y, Days.beat("light-3")!!, "en") }
    assertTrue(later(dot).contains("Dot")); assertTrue(later(spark).contains("Spark")); assertFalse(later(spark).contains("Dot"))
    assertEquals(1, Days.read(Days.write(spark))!!.answers["light"]) }

  @Test fun theStoryGoesOnWithoutAnAnswer() {
    val s = toAsk(3, "light"); var y = s; var d = 30L; while (y.log.none { it == "light-3" }) y = step(y, at(1, 18).plusDays(d++))
    assertTrue(y.answers.containsKey("light")); assertFalse("light" in y.chosen); assertNull(Days.openAsk(y)) }

  @Test fun aChoiceCanChangeHowManyStepsAThreadTakes() {
    fun steps(i: Int): Int { var s = toAsk(8, "top"); s = Days.answer(s, "top", i); var d = 60L; while (!Days.finished(DaysStory.thread("top"), s)) s = step(s, at(1, 18).plusDays(d++)); return s.log.count { it.startsWith("top-") } }
    assertTrue(steps(1) > steps(0)) }

  @Test fun aTypedAnswerCounts() {
    val s = toAsk(3, "light")
    assertEquals(1, Days.heard(s, "Spark!")?.answers?.get("light")); assertEquals(0, Days.heard(s, "call it dot")?.answers?.get("light"))
    assertEquals(1, Days.heard(s, "Iskrička")?.answers?.get("light")); assertEquals(0, Days.heard(s, "the first one")?.answers?.get("light"))
    // not an answer: both, neither, or a long message that happens to contain it
    assertNull(Days.heard(s, "dot or spark, hmm")); assertNull(Days.heard(s, "What time is it?"))
    assertNull(Days.heard(s, "I need to put a dot at the end of this long sentence for my essay tonight please")) }

  @Test fun anAnswerOnceTheStoryMovedOnIsIgnored() {
    val s = toAsk(3, "light"); var y = s; var d = 30L; while (y.log.none { it == "light-3" }) y = step(y, at(1, 18).plusDays(d++))
    assertEquals(y, Days.answer(y, "light", 1)); assertNull(Days.heard(y, "Spark")) }

  // ---- what reaches the model

  private val plain = Days.Talk(asked = false, greeting = false, careful = false, sad = false, detail = false, sore = "", file = false, words = 4, offer = false)

  @Test fun askedWhatHeHasBeenDoingInEnglishSlovakAndCzech() {
    for (t in listOf("What have you been up to?", "so what've you been doing", "what are you up to, Pip", "Anything new?", "how was your day?", "Čo robíš?", "čo si dnes robil?", "Čo nové, Pip?", "co jsi dělal?", "No a čo si teda robil?", "Čo si celý deň robil v krabičke?"))
      assertTrue(t, Days.asked(t))
    for (t in listOf("What should I cook?", "Remind me to call mum", "Čo mám uvariť?", "what are you?", "Čo mám robiť s tou faktúrou?")) assertFalse(t, Days.asked(t)) }

  @Test fun whenAskedHeAnswersFromTheRealThreadState() {
    var s = Days.State(3); for (d in 0 until 4) s = Days.reveal(Days.open(s, at(1, 18).plusDays(d.toLong())))
    val line = Days.told(s, "en", Days.Mode.ASKED, at(4, 19))
    for (id in s.log.takeLast(2)) assertTrue("$id missing in: $line", line.contains(Days.fill(Days.beat(id)!!.fact, s, "en").take(30)))
    assertFalse(line.contains(Days.fill(Days.beat(s.log.first())!!.fact, s, "en").take(30)))
    assertTrue("too long: ${line.length}", line.length <= 480)
    // a hello carries only the newest
    val hello = Days.told(s, "en", Days.Mode.BRING, at(4, 19)); assertFalse(hello.contains("Before that")); assertTrue("too long: ${hello.length}", hello.length <= 300) }

  @Test fun heBringsItUpOnlyRarelyAndNeverOverThem() {
    var s = Days.State(3); for (d in 0 until 3) s = Days.reveal(Days.open(s, at(1, 18).plusDays(d.toLong())))
    val hi = plain.copy(greeting = true); val now = at(3, 19)
    assertEquals(Days.Mode.BRING, Days.mode(s, hi, now, start = 0))
    for (t in listOf(plain, hi.copy(careful = true), hi.copy(sad = true), hi.copy(detail = true), hi.copy(sore = "cross"), hi.copy(sore = "hurt"), hi.copy(file = true), hi.copy(words = 30), hi.copy(offer = true)))
      assertNull("$t", Days.mode(s, t, now, start = 0))
    // once he has, not again for a while, and not again in the same conversation
    val told = Days.said(s, now); assertNull(Days.mode(told, hi, now.plusHours(3), start = 0)); assertNull(Days.mode(told, hi, now.plusHours(40), start = told.toldAt))
    // nothing new since he last said: nothing to bring up
    assertNull(Days.mode(told, hi, now.plusHours(40), start = told.toldAt + 1))
    // only today's news: yesterday's step is not brought up by him (asked, he still tells it)
    assertNull(Days.mode(s, hi, now.plusDays(1), start = 0)); assertEquals(Days.Mode.ASKED, Days.mode(s, plain.copy(asked = true), now.plusDays(1), start = 0))
    // and not again within two and a half days, even with news
    var t = Days.said(s, now); t = Days.reveal(Days.open(t, now.plusDays(1).withHour(18))); assertNull(Days.mode(t, hi, now.plusDays(1).withHour(19), start = t.toldAt + 1))
    t = Days.reveal(Days.open(t, now.plusDays(3).withHour(18))); assertEquals(Days.Mode.BRING, Days.mode(t, hi, now.plusDays(3).withHour(19), start = t.toldAt + 1)) }

  @Test fun askedStillAnswersButNeverOnSomethingSadOrSerious() {
    val s = Days.reveal(Days.open(Days.State(3), at(1, 18)))
    assertEquals(Days.Mode.ASKED, Days.mode(s, plain.copy(asked = true), at(1, 19), start = 0))
    assertEquals(Days.Mode.CROSS, Days.mode(s, plain.copy(asked = true, sore = "cross"), at(1, 19), start = 0))
    assertNull(Days.mode(s, plain.copy(asked = true, sad = true), at(1, 19), start = 0)); assertNull(Days.mode(s, plain.copy(asked = true, careful = true), at(1, 19), start = 0)) }

  @Test fun onAHelloHeEndsOnThemAndTheTopRowIsNeverTheTower() {
    var s = step(Days.State(1), at(1, 18)); assertTrue(Days.told(s, "en", Days.Mode.BRING, at(1, 19)).contains("end on them"))
    for (b in DaysStory.THREADS.first { it.id == "top" }.beats) assertFalse(b.id, b.fact.contains("tower")) 
    assertTrue(DaysStory.THREADS.first { it.id == "top" }.beats[2].fact.contains("up by the glass")) }

  @Test fun hisQuestionNeverLeansOnThem() {
    for (seed in 1L..30L) { var s = Days.State(seed); repeat(40) { d -> s = step(s, at(1, 18).plusDays(d.toLong()))
      if (Days.openAsk(s) != null) { assertTrue(Days.told(s, "en", Days.Mode.ASKED, at(1, 19).plusDays(d.toLong())).contains("if they don't answer, he chooses", ignoreCase = true)); return } } }
    fail("no question in 30 people") }

  @Test fun theLineIsALineOrTwoWhateverHappened() {
    for (seed in 1L..12L) { var s = Days.State(seed); repeat(70) { d -> s = step(s, at(1, 18).plusDays(d.toLong()))
      for (l in listOf("en", "sk")) for (m in Days.Mode.entries) { val t = Days.told(s, l, m, at(1, 19).plusDays(d.toLong())); assertTrue("seed $seed day $d $m $l ${t.length}: $t", t.length <= Days.MAX_LINE) } } } }

  @Test fun theLineNeverClaimsHeDidAnythingForThem() {
    var s = Days.State(5); repeat(70) { s = Days.reveal(Days.open(s, at(1, 18).plusDays(it.toLong()))) }
    for (id in s.log) { val f = Days.fill(Days.beat(id)!!.fact, s, "en").lowercase()
      for (w in listOf("for you", "your ", "you asked", "reminded", "checked your", "while you")) assertFalse("$id: $f", f.contains(w)) } }

  @Test fun betweenStepsHeIsBusyWithTheNewestThreadAndNeverReplaysAFirstTime() {
    var s = Days.State(3); assertNull(Days.doing(s))
    s = step(s, at(1, 18)); assertEquals("light:keep", Days.doing(s))
    s = step(s, at(2, 18)); s = step(s, at(3, 18)); assertEquals("wink:fail", Days.doing(s))
    // all done: the things he has
    repeat(90) { s = step(s, at(4, 18).plusDays(it.toLong())) }; assertTrue(Days.doing(s) in DaysStory.THREADS.map { it.rest }) }

  @Test fun aStepHisFaceHasNotShownYetHoldsTheStoryUntilItHas() {
    var s = Days.open(Days.State(3), at(1, 18)); s = Days.open(s, at(2, 18)); s = Days.open(s, at(3, 18))
    assertEquals("nothing is skipped: the corner light waits to be seen", listOf("light-0"), s.log)
    assertEquals("light-0", Days.pending(s)!!.id); s = Days.reveal(s); s = Days.open(s, at(4, 18)); assertEquals(listOf("light-0", "light-1"), s.log) }

  @Test fun forgettingStartsAgain() { val s = Days.State(5); assertNotEquals(s.seed, Days.forget(9).seed); assertTrue(Days.forget(9).log.isEmpty()) }
}
