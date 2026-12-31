package com.arbos.pip

import com.arbos.pip.LifeRules.Kind
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.random.Random

/**
 * Four weeks of his days for three kinds of people, opening the app as they really might: every hour, once a day, twice
 * a week. The same rules as the app (Days.kt, LifeRules.kt), with the person's own habits: whether they answer his
 * questions, say hello, ask what he has been up to. Checked for repeats and contradictions, and printed to read
 * (PIP_DAYS_OUT=folder) the way a person would live it.
 */
class DaysWeeksTest {
  private val Z = ZoneId.of("Europe/Bratislava")
  private val start = ZonedDateTime.of(2027, 1, 4, 0, 0, 0, 0, Z)  // a Monday

  /** What one person does. [opens]: the times they open the app over four weeks. [answers]: whether they pick, and how.
   *  [hello], [asks]: what they say on an opening, if anything. */
  class Person(val name: String, val lang: String, val seed: Long, val opens: List<ZonedDateTime>, val answer: (Days.Ask, Random) -> Int?, val say: (ZonedDateTime, Int, Random) -> String?)

  data class Row(val at: ZonedDateTime, val face: String?, val line: String?, val ask: String?, val picked: String?, val said: String?, val block: String?, val step: String?)

  private fun simulate(p: Person): Pair<List<Row>, Days.State> {
    var s = Days.State(p.seed); var past = LifeRules.Past(debut = true); val r = Random(p.seed); val rows = mutableListOf<Row>(); var last = 0L; var conv = 0L; var lastTurn = 0L
    for ((n, at) in p.opens.withIndex()) {
      val before = s.log.size; s = Days.open(s, at); val step = if (s.log.size > before) s.log[before] else null
      val away = if (last == 0L) 3 * 3_600_000L else at.toInstant().toEpochMilli() - last; last = at.toInstant().toEpochMilli()
      val now = LifeRules.Now(at, true, false, true, 22, 8, away, false, reveal = Days.pending(s) != null)
      val k = LifeRules.opening(now, past, r.nextFloat()); var face: String? = null; var line: String? = null
      when (k) { Kind.DAYS -> { val b = Days.pending(s)!!; face = b.scene; line = Days.line(s, b, p.lang); s = Days.reveal(s); past = LifeRules.played(past, k, at) }
        Kind.PEBBLES -> { face = "(busy) " + Days.doing(s); past = LifeRules.played(past, k, at) }
        Kind.MORNING, Kind.GOODNIGHT, Kind.LENSES, Kind.READING, null -> {} }
      // the question shows under the chat; some people pick, some don't
      val a = Days.openAsk(s); var picked: String? = null
      if (a != null) p.answer(a, r)?.let { i -> s = Days.answer(s, a.key, i); picked = Days.question(a, p.lang).second[i] }
      // what they say, and what the phone block would carry about his days
      val said = p.say(at, n, r); var block: String? = null
      if (said != null) { val t = at.toInstant().toEpochMilli(); conv = if (lastTurn == 0L || t - lastTurn > 45 * 60_000L) t else conv; lastTurn = t
        val talk = Days.Talk(Days.asked(said), Days.greeting(said), false, false, false, "", false, said.split(' ').size, offer = false, answered = picked != null)
        Days.mode(s, talk, at, conv)?.let { m -> block = m.name + ":" + Days.told(s, p.lang, m, at); s = Days.said(s, at) } }
      rows += Row(at, face, line, a?.let { Days.question(it, p.lang).let { (q, o) -> "$q [${o.joinToString(" | ")}]" } }, picked, said, block, step)
      // after a long absence a second step waits; it plays once the app has been quiet a few seconds (Life.idle)
      Days.pending(s)?.let { b -> val t = at.plusMinutes(2); rows += Row(t, b.scene, Days.line(s, b, p.lang), null, null, null, null, b.id); s = Days.reveal(s) } }
    return rows to s }

  private fun days(n: Int, f: (Int) -> List<ZonedDateTime>) = (0 until n).flatMap(f)
  private val hourly = Person("Mira opens Pip every hour, 8:00 to 21:00, and picks as soon as he asks", "en", 11,
    days(28) { d -> (8..21).map { h -> start.plusDays(d.toLong()).withHour(h).withMinute((d * 7 + h * 3) % 50) } }, { _, r -> r.nextInt(2) },
    { at, _, _ -> when { at.hour == 8 -> "Morning Pip"; at.hour == 19 && at.dayOfMonth % 3 == 0 -> "What have you been up to?"; at.hour == 13 -> "Remind me to call the bank at 3"; else -> null } })
  private val daily = Person("Tomáš opens Pip once a day, at a different time, says ahoj, and never answers his questions", "sk", 22,
    days(28) { d -> listOf(start.plusDays(d.toLong()).withHour(7 + (d * 5) % 14).withMinute((d * 13) % 60)) }, { _, _ -> null },
    { _, n, _ -> if (n % 4 == 3) "Čo si robil?" else "Ahoj Pip" })
  private val twice = Person("Ann comes twice a week, Tuesday and Saturday evening, asks what he has been doing, and sometimes types an answer", "en", 33,
    days(4) { w -> listOf(start.plusDays(w * 7L + 1).withHour(20).withMinute(10), start.plusDays(w * 7L + 5).withHour(19).withMinute(40)) }, { _, r -> if (r.nextBoolean()) 1 else null },
    { _, _, _ -> "Hi Pip! What have you been doing?" })
  private val people = listOf(hourly, daily, twice)

  @Test fun nothingRepeatsInFourWeeks() {
    for (p in people) { val (rows, _) = simulate(p); val lines = rows.mapNotNull { it.line }; assertEquals(p.name, lines.size, lines.toSet().size)
      assertEquals(p.name, rows.mapNotNull { it.step }.size, rows.mapNotNull { it.step }.toSet().size) } }

  @Test fun everyStepIsSeenTheDayItHappensWhenTheyLook() {
    for (p in people) { val (rows, s) = simulate(p); assertEquals(p.name, s.log.size, rows.count { it.line != null }) } }

  @Test fun somethingNewOnEveryDayOfTheFirstWeekTheyOpen() {
    for (p in people) { val (rows, _) = simulate(p); val byDay = rows.groupBy { it.at.minusHours(4).toLocalDate() }.values.take(7)
      assertTrue(p.name, byDay.count { d -> d.any { it.line != null } } >= 6) } }

  @Test fun stillSomethingNewOnMostDaysAfterwards() {
    for (p in people) { val (rows, _) = simulate(p); val byDay = rows.groupBy { it.at.minusHours(4).toLocalDate() }.values.drop(7)
      assertTrue(p.name, byDay.count { d -> d.any { it.line != null } } * 10 >= byDay.size * 6) } }

  @Test fun noContradictions() {
    for (p in people) { val (rows, s) = simulate(p)
      // a name, once it is decided, is the same everywhere afterwards, and never appears before it was asked for
      for (t in DaysStory.THREADS) { val a = t.ask ?: continue; val names = a.options.map { it.of(p.lang) }; val askAt = rows.indexOfFirst { it.step == t.beats.first { b -> b.ask != null }.id }
        val used = rows.withIndex().filter { (_, r) -> r.line != null && names.any { n -> r.line.contains(n, ignoreCase = true) } && r.step?.startsWith(t.id) == true && r.step != t.beats.first { b -> b.ask != null }.id }
        if (used.isNotEmpty()) { assertTrue("${p.name} ${t.id} named before it was asked", used.all { it.index > askAt })
          assertEquals("${p.name} ${t.id} has two names", 1, used.map { (_, r) -> names.first { n -> r.line!!.contains(n, ignoreCase = true) } }.toSet().size) } }
      // what he says he has from before is only from finished threads
      for (r in rows) r.block?.let { b -> if ("From before:" in b) for (t in DaysStory.THREADS) if (b.substringAfter("From before:").contains(Days.fill(t.keep, s, p.lang).take(25))) assertTrue(Days.finished(t, s)) }
      // he never brings it up twice in one day by himself, and never on an errand
      val brought = rows.filter { it.block?.startsWith("BRING") == true }; assertEquals(brought.size, brought.map { it.at.toLocalDate() }.toSet().size)
      assertTrue(rows.none { it.said?.startsWith("Remind") == true && it.block != null }) } }

  @Test fun printTheWeeks() {
    val out = System.getenv("PIP_DAYS_OUT") ?: return; val dir = File(out).apply { mkdirs() }
    val f = DateTimeFormatter.ofPattern("EEE d MMM HH:mm", Locale.ENGLISH)
    for ((k, p) in people.withIndex()) { val (rows, s) = simulate(p); val b = StringBuilder("# ${p.name}\n\nLanguage ${p.lang}, seed ${p.seed}. Opens: ${rows.size}. Steps: ${s.log.size}.\n")
      var week = -1
      for (r in rows) { if (r.face == null && r.line == null && r.picked == null && r.block == null) continue
        val w = Duration.between(start, r.at).toDays().toInt() / 7; if (w != week) { week = w; b.append("\n## Week ${w + 1}\n\n") }
        b.append("- **${r.at.format(f)}**")
        r.face?.let { b.append("  face: `$it`") }; r.line?.let { b.append("  “$it”") }; b.append("\n")
        r.ask?.let { if (r.line != null || r.picked != null) b.append("    - under the chat: $it" + (r.picked?.let { " → they pick **$it**" } ?: "") + "\n") }
        r.said?.let { if (r.block != null) b.append("    - they say “$it” → the phone block adds (${r.block!!.substringBefore(':')}):${r.block!!.substringAfter(':')}\n") } }
      b.append("\nAt the end he has: " + DaysStory.THREADS.filter { Days.finished(it, s) }.joinToString(" ") { Days.fill(it.keep, s, p.lang) } + "\n")
      File(dir, "week-${k + 1}-${listOf("hourly", "daily", "twice-a-week")[k]}.md").writeText(b.toString()) } }
}
