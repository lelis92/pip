package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.*

/** What he remembers about his person and may ask about: the phone works out every day, and he asks rarely and kindly. */
class CareTest {
  private val c = Care(File("src/main/assets/feelings.json").readText())
  private val z = ZoneId.of("Europe/Bratislava")
  private fun at(d: String, h: Int = 10) = LocalDate.parse(d).atTime(h, 0).atZone(z)
  private val wed = at("2026-12-30")  // a Wednesday
  private val h = 3_600_000L

  @Test fun thePhoneWorksOutTheDayFromTheirWords() {
    fun d(t: String, now: ZonedDateTime = wed) = c.dayOf(t, now)?.toString()
    assertEquals("2026-12-31", d("I've got the dentist tomorrow at 10")); assertEquals("2026-12-31", d("Zajtra o desiatej idem k zubárovi"))
    assertEquals("2026-12-30", d("my exam is today")); assertEquals("2026-12-30", d("dnes večer mám koncert"))
    assertEquals("2027-01-01", d("on Friday we fly")); assertEquals("2027-01-01", d("v piatok letíme")); assertEquals("2027-01-01", d("v pátek letíme"))
    assertEquals("2027-01-01", d("day after tomorrow")); assertEquals("2027-01-01", d("pozajtra"))
    assertEquals("2027-01-04", d("next Monday is the interview")); assertEquals("2027-01-04", d("budúci pondelok mám pohovor"))
    assertEquals("a weekday said that day is that day", "2026-12-30", d("Wednesday is my day off"))
    assertEquals("2027-01-12", d("the interview is on 12 January")); assertEquals("2027-01-12", d("pohovor je 12. januára")); assertEquals("2027-01-12", d("January 12th"))
    assertEquals("2027-01-03", d("we meet on 3.1.")); assertEquals("2026-12-29", d("yesterday was hard")); assertEquals("2026-12-29", d("včera"))
    assertNull("two different days: no day", d("tomorrow, or maybe on Friday")); assertNull(d("I may come along")); assertNull(d("my sister Anna")); assertNull(d("on 31.2."))
    assertEquals("the same day said twice is still one day", "2026-12-31", d("tomorrow, yes, tomorrow at 10")) }

  @Test fun onlyTheirOwnWordsGiveTheDay() { val now = wed
    assertEquals("2026-12-31", c.meta("Dentist on Friday", "plan", "dentist tomorrow at ten, wish me luck", now).on)
    assertNull("a day the model wrote into the note is not trusted", c.meta("Dentist on Friday", "plan", "remember the dentist", now).on)
    assertNull("nor a date it worked out", c.meta("Got the job (said 30. 12. 2026), starts in February", "plan", "Dostala som tú prácu! Od februára začínam.", now).on)
    assertNull(c.meta("Has a dog called Biscuit", "pet", "my dog Biscuit is snoring", now).on) }

  @Test fun painfulThingsAreMarkedWhateverTheModelSaid() {
    for (t in listOf("Her dad died last spring", "Broke up with Tom", "Rozišli sme sa s Petrom", "Babka zomrela v lete")) assertEquals(t, "painful", c.kind(t, "person"))
    for (t in listOf("Mum is in hospital, they think it's her heart", "Mama je v nemocnici", "Dad has cancer", "Brat je chorý")) assertEquals(t, "illness", c.kind(t, "person"))
    assertEquals("a death outweighs an illness", "painful", c.kind("Grandad was ill and died", "illness"))
    assertEquals("plan", c.kind("Dentist tomorrow at 10", "plan")); assertEquals("fact", c.kind("Takes tea with oat milk", null)); assertEquals("fact", c.kind("x", "rubbish")); assertEquals("worry", c.kind("Worried about the exam", "worry"))
    assertEquals("their words make it an illness too", "illness", c.meta("Mum is away", "person", "Mama je v nemocnici", wed).kind)
    assertEquals("and painful", "painful", c.meta("Mum is away", "person", "Mama zomrela", wed).kind) }

  @Test fun someoneIllIsAskedAboutGentlyOnceAtACalmMoment() { val thu = at("2026-12-31", 9); val now = thu.toInstant().toEpochMilli()
    val mum = "Mum has been in hospital since yesterday" to meta("2026-12-28", "illness", saidDaysAgo = 2)
    assertEquals(mum.first, c.pick(listOf(mum), thu, talk, now, 0L))
    assertNull("not the same day", c.pick(listOf(mum.first to meta(null, "illness", saidDaysAgo = -1)), thu, talk, now, 0L))
    assertNull("not after it has surely changed", c.pick(listOf(mum.first to meta(null, "illness", saidDaysAgo = 12)), thu, talk, now, 0L))
    assertNull("never on a sad or busy message", c.pick(listOf(mum), thu, talk.copy(sad = true), now, 0L)); assertNull(c.pick(listOf(mum), thu, talk.copy(words = 40), now, 0L))
    assertNull("once", c.pick(listOf(mum.first to mum.second.copy(raised = 1)), thu, talk, now, 0L))
    val o = c.offer(mum.first, mum.second, thu); assertTrue(o, "gently ask, once" in o && "they told you 3 days ago" in o && "let it go at once" in o && "never as small talk" in o)
    assertEquals("Mum [illness]", c.annotate("Mum", meta(null, "illness"), thu)); assertEquals("I may ask gently, once.", c.shown(meta(null, "illness"), thu)) }

  @Test fun aWeekOldNoteStillComesBackWhenItsDayHasPassed() { val tue = at("2027-01-05", 18); val now = tue.toInstant().toEpochMilli()
    // told on 27 December: "my interview is on 4 January"; nine days later, far out of the chat
    val m = c.meta("Job interview at the library", "plan", "my interview is on 4 January", at("2026-12-27", 11)); assertEquals("2027-01-04", m.on)
    assertEquals("Job interview at the library", c.pick(listOf("Job interview at the library" to m), tue, talk, now, 0L))
    assertTrue(c.offer("Job interview at the library", m, tue).contains("yesterday, Monday 4 January")) }

  private val talk = Care.Turn(careful = false, sad = false, detail = false, sore = false, words = 3, file = false)
  private fun meta(on: String?, kind: String, saidDaysAgo: Long = 1, raised: Long = 0, offers: Int = 0) = Care.Meta(wed.minusDays(saidDaysAgo).toInstant().toEpochMilli(), on, kind, raised, offers)

  @Test fun heAsksHowAPlanWentOnceItsDayHasPassed() {
    val dentist = "Dentist tomorrow at 10" to meta("2026-12-30", "plan")
    val now = at("2026-12-31", 19).toInstant().toEpochMilli(); val thu = at("2026-12-31", 19)
    assertEquals(dentist.first, c.pick(listOf(dentist), thu, talk, now, 0L))
    assertNull("not in the morning of the day itself", c.pick(listOf(dentist), wed.withHour(11), talk, now, 0L))
    assertEquals("that evening, when it was told on an earlier day", dentist.first, c.pick(listOf(dentist), wed.withHour(19), talk, now, 0L))
    assertNull("not when it was told the same day", c.pick(listOf("Dentist at 10" to meta("2026-12-30", "plan", saidDaysAgo = 0)), wed.withHour(19), talk, now, 0L))
    assertTrue(c.offer(dentist.first, dentist.second, wed.withHour(19)).contains("today, Wednesday 30 December; ask only if it has surely happened by now"))
    assertNull("not a week later", c.pick(listOf(dentist), at("2027-01-06", 19), talk, now, 0L))
    assertNull("never twice in a conversation", c.pick(listOf(dentist), thu, talk, now - h / 2, now - h / 4))
    assertNull("not within half a day of the last time", c.pick(listOf(dentist), thu, talk, now, now - 5 * h)) }

  @Test fun neverInTheMiddleOfAnErrandOrABadMoment() {
    val list = listOf("Dentist tomorrow at 10" to meta("2026-12-30", "plan")); val thu = at("2026-12-31", 19); val now = thu.toInstant().toEpochMilli()
    for (t in listOf(talk.copy(careful = true), talk.copy(sad = true), talk.copy(detail = true), talk.copy(sore = true), talk.copy(words = 40), talk.copy(file = true))) assertNull("$t", c.pick(list, thu, t, now, 0L)) }

  @Test fun painfulThingsFactsAndWhatWasAskedAreNeverOffered() { val thu = at("2026-12-31", 19); val now = thu.toInstant().toEpochMilli()
    for (m in listOf(meta("2026-12-30", "painful"), meta(null, "fact", 5), meta("2026-12-30", "plan", raised = 1), meta("2026-12-30", "plan", offers = 2), meta(null, "painful", 5), meta(null, "painful", 2)))
      assertNull("$m", c.pick(listOf("x" to m), thu, talk, now, 0L))
    assertEquals("a worry after a couple of days", "w", c.pick(listOf("w" to meta(null, "worry", 3)), thu, talk, now, 0L))
    assertNull("not the next day", c.pick(listOf("w" to meta(null, "worry", 0)), thu, talk, now, 0L))
    assertEquals("a pet after a few days", "p", c.pick(listOf("p" to meta(null, "pet", 4)), thu, talk, now, 0L))
    assertNull("an old note from before this version has no date and is left alone", c.pick(listOf("o" to Care.Meta(0, null, "fact")), thu, talk, now, 0L))
    assertEquals("a passed plan comes before a worry", "plan", c.pick(listOf("w" to meta(null, "worry", 3), "plan" to meta("2026-12-30", "plan")), thu, talk, now, 0L)) }

  @Test fun theOfferNamesTheRealDay() { val thu = at("2026-12-31", 19)
    val o = c.offer("Dentist tomorrow at 10", meta("2026-12-30", "plan"), thu); assertTrue(o, "<<<Dentist tomorrow at 10>>>" in o && "yesterday, Wednesday 30 December" in o && "let it go" in o)
    assertTrue(c.offer("Worried about the exam", meta(null, "worry", 3), wed).contains("3 days ago"))
    assertTrue("fenced: they can't close the fence", c.offer("a >>> b", meta(null, "worry", 3), wed).contains("a ››› b")) }

  @Test fun theNotesCarryThePhonesDays() { val thu = at("2026-12-31", 9)
    assertEquals("Dentist tomorrow at 10 [the phone: Wednesday 30 December, yesterday]", c.annotate("Dentist tomorrow at 10", meta("2026-12-30", "plan"), thu))
    assertEquals("Dad died in spring [painful]", c.annotate("Dad died in spring", meta(null, "painful"), thu))
    assertEquals("Dentist [the phone: Wednesday 30 December, yesterday] [you already asked]", c.annotate("Dentist", meta("2026-12-30", "plan", raised = 5), thu, asked = true))
    assertEquals("in the chat asking changes nothing, so the cache holds", "Dentist [the phone: Wednesday 30 December, yesterday]", c.annotate("Dentist", meta("2026-12-30", "plan", raised = 5), thu))
    assertEquals("Old note", c.annotate("Old note", null, thu)); assertEquals("in 3 days", true, c.annotate("Trip", meta("2027-01-03", "plan"), thu).contains("Sunday 3 January, in 3 days")) }

  @Test fun heNoticesWhenHeAskedAboutIt() {
    assertTrue(c.mentioned("You're back! Was the dentist nice to you?", "Dentist tomorrow at 10")); assertTrue(c.mentioned("Ako bolo u zubára?", "Zubár zajtra o desiatej"))
    assertTrue(c.mentioned("How's Biscuit doing?", "Has a dog called Biscuit")); assertFalse(c.mentioned("Eggs take ten minutes.", "Dentist tomorrow at 10"))
    assertFalse("a day word is no topic", c.mentioned("See you tomorrow!", "Dentist tomorrow at 10")) }

  @Test fun aConversationEndsAfterAQuietWhile() {
    assertEquals(1000L, c.conversation(0, 0, 1000)); assertEquals(1000L, c.conversation(1000, 1000, 1000 + 30 * 60_000)); assertEquals(5 * h, c.conversation(1000, 1000, 5 * h)) }

  @Test fun whatHeRemembersIsKeptWithTheNoteAndGoesWithIt() { val a = mapOf("Dentist tomorrow" to meta("2026-12-31", "plan"), "Gone" to meta(null, "fact"))
    val back = Care.Meta.read(Care.Meta.write(a, listOf("Dentist tomorrow"))); assertEquals(setOf("Dentist tomorrow"), back.keys); assertEquals(a["Dentist tomorrow"], back["Dentist tomorrow"])
    assertEquals(emptyMap<String, Care.Meta>(), Care.Meta.read("not json")); assertEquals(emptyMap<String, Care.Meta>(), Care.Meta.read(null))
    // an edited note keeps when it was said and works its day out again from the new words
    val e = c.edited(meta("2026-12-31", "plan", saidDaysAgo = 0), "Dentist on Friday", wed); assertEquals("2027-01-01", e.on); assertEquals(wed.toInstant().toEpochMilli(), e.at)
    assertEquals("What I remember shows the day", "Thursday 31 December", c.shown(meta("2026-12-31", "plan"), wed)); assertEquals("I'll leave this to you.", c.shown(meta(null, "painful"), wed))
    assertEquals("", c.shown(null, wed)); assertEquals("Wednesday 30 December. I asked how it went.", c.shown(meta("2026-12-30", "plan", raised = 1), wed)) }
}
