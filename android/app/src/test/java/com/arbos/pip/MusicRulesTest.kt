package com.arbos.pip

import org.junit.Assert.*
import org.junit.Test

class MusicRulesTest {
  private val pl = "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc123"
  private fun book(): MusicBook { var s: String? = null; var t = 1L; return MusicBook({ s }, { s = it }, { t++ }) }

  @Test fun spotifyLinksBecomeUris() {
    assertEquals("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M", MusicLinks.spotifyUri(pl))
    assertEquals("spotify:album:4aawyAB9vmqN3uQ7FjRGTy", MusicLinks.spotifyUri("https://open.spotify.com/intl-nl/album/4aawyAB9vmqN3uQ7FjRGTy"))
    assertEquals("spotify:playlist:abc", MusicLinks.spotifyUri("spotify:user:someone:playlist:abc"))
    assertNull(MusicLinks.spotifyUri("https://music.youtube.com/playlist?list=PL1")); assertEquals("playlist", MusicLinks.kind(pl)); assertEquals("song", MusicLinks.kind("https://open.spotify.com/track/1"))
    assertEquals("playlist", MusicLinks.kind("https://music.youtube.com/playlist?list=PL1"))
  }
  @Test fun theOriginalLinkStaysAsSecondTryAndSearchFollows() {
    val s = Plan.steps(pl, "my sunday mix", "playlist", null)
    assertEquals(listOf("uri", "uri", "mediaId", "search", "search"), s.map { it.how })
    assertEquals("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M", s[0].arg); assertEquals(pl, s[1].arg)
    assertEquals("vnd.android.cursor.item/playlist", s[3].extras["android.intent.extra.focus"]); assertEquals("my sunday mix", s[3].extras["android.intent.extra.playlist"])
    assertEquals("vnd.android.cursor.item/*", s[4].extras["android.intent.extra.focus"])
  }
  @Test fun aMissingFlagOnlyMovesARequestLater() {
    val onlySearch = Plan.steps(pl, "mix", "playlist", Plan.FROM_SEARCH)
    assertEquals(5, onlySearch.size); assertEquals(listOf("search", "search"), onlySearch.take(2).map { it.how }); assertTrue(onlySearch.drop(2).all { it.advertised == false })
    assertEquals(5, Plan.steps(pl, "mix", "playlist", 0L).size)
    assertEquals(listOf("mediaId"), Plan.steps(pl, "", "", null, "mediaId").take(1).map { it.how })
  }
  @Test fun wordsAloneSearchWithTheRightFocus() {
    assertEquals("vnd.android.cursor.item/audio", Plan.steps("", "smile again", "song", null)[0].extras["android.intent.extra.focus"])
    assertEquals("vnd.android.cursor.item/album", Plan.steps("", "grid", "album", null)[0].extras["android.intent.extra.focus"])
    assertEquals(1, Plan.steps("", "grid", "", null).size)
  }
  @Test fun shuffleButtonsAreReadByWhatTheyDo() {
    assertEquals(Modes.Press.ON, Modes.reading("TURN_SHUFFLE_ON", "Turn shuffle on", "shuffle")); assertEquals(Modes.Press.OFF, Modes.reading("x", "Disable shuffle", "shuffle"))
    assertEquals(Modes.Press.OFF, Modes.reading("com.x.shuffleOff", "", "shuffle")); assertEquals(Modes.Press.TOGGLE, Modes.reading("shuffle", "Shuffle", "shuffle")); assertNull(Modes.reading("like", "Like", "shuffle"))
    assertEquals("a" to "sets", Modes.choose(listOf("a" to "Turn shuffle on", "r" to "Repeat"), "shuffle", true))
    assertEquals(null to "already", Modes.choose(listOf("a" to "Turn shuffle off"), "shuffle", true))
    assertEquals("t" to "toggle", Modes.choose(listOf("t" to "Shuffle"), "shuffle", false)); assertEquals(null to "none", Modes.choose(listOf("like" to "Like"), "shuffle", true))
    assertEquals("r" to "toggle", Modes.choose(listOf("r" to "Repeat"), "repeat", true))
  }
  @Test fun actionFlagsHaveNames() { assertEquals(listOf("pause", "play from uri"), Modes.actionNames((1L shl 1) or (1L shl 13))); assertTrue(Modes.actionNames(0).isEmpty()) }

  @Test fun aSharedTextGivesAName() {
    assertEquals("Sunday Morning", MusicLinks.nameFrom("Check out my playlist \"Sunday Morning\" on Spotify\n$pl"))
    assertEquals("Road trip", MusicLinks.nameFrom(pl, "Road trip")); assertNull(MusicLinks.nameFrom(pl)); assertEquals(pl, MusicLinks.find("Listen: $pl."))
    assertEquals("Mix", MusicLinks.nameFrom("Mix - $pl"))
  }
  @Test fun knownMusicIsKeptRenamedAndForgotten() {
    val b = book(); assertEquals("I need a name for it.", b.add("", pl)); assertEquals("That doesn't look like a music link.", b.add("x", "https://example.com/a"))
    assertTrue(b.add("Sunday Morning", pl).startsWith("Kept")); assertEquals(1, b.kept().size); assertEquals("playlist", b.kept()[0].kind)
    assertTrue(b.add("Sunday Morning", pl.replace("abc123", "zzz")).startsWith("Updated")); assertEquals(1, b.kept().size)
    assertEquals("Renamed \"Sunday Morning\" to \"Gym\".", b.rename("sunday", "Gym")); assertEquals("Gym", b.kept()[0].name)
    assertTrue(b.remove("nothing").startsWith("I don't know")); assertEquals("Forgot \"Gym\".", b.remove("gym")); assertTrue(b.all().isEmpty())
  }
  @Test fun aPlaylistIsFoundByTheWordsAPersonUses() {
    val b = book(); b.add("Sunday Morning", pl); b.add("Gym Hard", "https://open.spotify.com/playlist/AAA"); b.add("Gym Chill", "https://open.spotify.com/playlist/BBB")
    for (q in listOf("play my sunday morning playlist", "sunday morning", "Please play Sunday Morning shuffled")) { val (m, many) = b.match(q); assertEquals(q, listOf("Sunday Morning"), m.map { it.name }); assertFalse(many) }
    val (g, many) = b.match("my gym playlist"); assertEquals(2, g.size); assertTrue(many)
    assertEquals(listOf("Gym Hard"), b.match("gym hard").first.map { it.name }); assertTrue(b.match("jazz").first.isEmpty()); assertTrue(b.match("play my playlist").first.isEmpty())
  }
  @Test fun aLinkThatWorkedIsRememberedWithHowAndLinksWithoutNameAreWaiting() {
    val b = book(); assertTrue(b.pending(pl)); assertEquals("", b.all()[0].name); assertTrue(b.kept().isEmpty())
    b.worked(pl, "mediaId", "com.spotify.music", "x"); assertEquals("mediaId", b.via(pl.substringBefore('?'))?.via)
    assertTrue(b.add("Sunday", pl).startsWith("Updated") || b.add("Sunday", pl).startsWith("Kept")); assertEquals("mediaId", b.kept()[0].via); assertEquals("com.spotify.music", b.kept()[0].pkg)
    repeat(30) { b.worked("https://open.spotify.com/track/$it", "uri", "p", "t$it") }; assertTrue(b.all().count { !it.kept } <= 20); assertEquals(1, b.kept().size)
  }
}