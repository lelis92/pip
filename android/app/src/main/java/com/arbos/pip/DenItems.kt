package com.arbos.pip

/*
 * The things Pip brings into the den and takes out again while the app is closed (DenRoom.kt, DenLife.kt), drawn by
 * Aphrodite in the reference's letters at its scale and light (beta2/den-items.txt). Made by tools/den_items.py; edit
 * the sprites there or here, keeping every row the same width.
 */

object DenItems {
  /** kind: loose (falls), furniture (heavy), wall (hangs from its string); season: 0 winter .. 3 autumn, or -1. */
  class Item(val id: String, val name: String, val kind: String, val season: Int, rows: List<String>) { val sprite = DenSprite(rows) }
  val ALL = listOf(
    Item("stool", "stool", "furniture", -1, listOf("..kkkkkkkkkkkkkkkk..", ".klyyyyyyyyyydddddk.", "klaaaaaaaaaaaddddddk", "kkkkkkkkkkkkkkkkkkkk", "klkkkddddddddddkkkdk", ".klddkkkkkkkkkkaddk.", ".kyddk........kdddk.", ".kyddkkkkkkkkkkdddk.", ".kydklyyydddddkdddk.", ".kyddkkkkkkkkkkdddk.", ".kyddk........kdddk.", ".kyddk........kdddk.", ".kyddk........kdddk.", ".kyddk........kdddk.", "..kkk..........kkk..")),
    Item("floor_cushion", "floor cushion", "loose", -1, listOf("...kkkkkkkkkkkkkkkk...", "..klyyyyyyyyyddddddk..", ".klaaaaaaaaaaaddddddk.", "klaaaaaaaaaaaadddddddk", "kyaaaaadddkkdddddddddk", "kydaaadddddddddddddddk", ".kydddddddddddddddddk.", "..kydddddddddddddddk..", "...kkkkkkkkkkkkkkkk...")),
    Item("wooden_crate", "wooden crate", "furniture", -1, listOf(".kkkkkkkkkkkkkkkkkk.", "klyyyyyyyyyyyydddddk", "kkkkkkkkkkkkkkkkkkkk", "klklyyyyyyydddddkadk", "kykyaaaaaaadddddkddk", "kykkkkkkkkkkkkkkkddk", "kyklyyyyyyddddddkddk", "kykyaaaaaaddddddkddk", "kykkkkkkkkkkkkkkkddk", "kyklyyyyydddddddkddk", "kykyadddddddddddkddk", "kykkkkkkkkkkkkkkkddk", "kyklyyyyddddddddkddk", "kykyadddddddddddkddk", "kkkkkkkkkkkkkkkkkkkk", "kadddddddddddddddddk", "kddddddddddddddddddk", ".kkkkkkkkkkkkkkkkkk.")),
    Item("teapot", "teapot", "loose", -1, listOf(".......kk........", "......kkkk.......", "....kkkkkkkk.....", ".kkklyyyddddk.kk.", "kaklaaaaaddddkldk", "kdkyaaaaadddkldk.", "kdkyaaaaadddkyk..", "kdkydaaaaddddk...", ".kkkydddddddk....", "....kydddddk.....", ".....kkkkkk......")),
    Item("cup", "cup", "loose", -1, listOf(".kkkk...", "klyydkk.", "kyaakadk", "kyaadkdk", "kyaakadk", ".kydkkk.", "..kk....")),
    Item("little_radio", "little radio", "loose", -1, listOf("...............l....", "..............k.....", ".............k......", ".kkkkkkkkkkkkkkkkkk.", "klyyyyyyyyyyyddddddk", "kyaaaaaaaaaaakkkdddk", "kyakakakakddkldkyddk", "kyaaaaaaadddkydkyddk", "kyakakdkdkddkkkkyddk", "kyaaaadddddddddddddk", "kydkdkdkdkdddddddddk", "kykkddddddddddddkkdk", ".kadkkkkkkkkkkkkadk.", "..kk............kk..")),
    Item("ball", "ball", "loose", -1, listOf("...kkkk...", "..klyddk..", ".kldddddk.", "kkkkkkkkkk", "klyyyyyddk", "kkkkkkkkkk", "kldyyyyddk", ".kydddddk.", "..kydddk..", "...kkkk...")),
    Item("watering_can", "watering can", "loose", -1, listOf("......kkkkkkkk........", ".....klyyyyyyyk....kk.", "....klkkkkkkkklk..kldk", ".kkkkkkkkkkkkkkk.kkydk", "klyyyyyyyyydddddkldkk.", "kyaaaaaaaaaddddkldk...", "kyaaaaaaaaaddddkyk....", "kyaaaaaaaaadddddk.....", "kyaaaaddddddddddk.....", "kyaaaaddddddddddk.....", "kyddddddddddddddk.....", ".kyddddddddddddk......", "..kkkkkkkkkkkkk.......")),
    Item("globe", "globe", "loose", -1, listOf("...kkkkk...", "..klydddk..", ".klaaddddk.", "kladdaadddk", "kyadddadddk", "kyaaddadddk", "kydaadadddk", ".kyddddddk.", "..kydkddk..", "...kkakk...", "....kdk....", "..kkkkkkk..", ".klyyydddk.", "klddddddddk", ".kkkkkkkkk.")),
    Item("framed_picture", "framed picture", "wall", -1, listOf(".........kk.........", ".......kk..kk.......", ".kkkkkkkkkkkkkkkkkk.", "klyddddddddddddddddk", "kyakkkkkkkkkkkkkkddk", "kykaddddddddddddkydk", "kykddddkddddkdddkydk", "kykddddkkkkkkdddkydk", "kykddddkykkykdddkydk", "kykddddkkkkkkdddkydk", "kyaaaaakkkkkkaaaaddk", "kyaaaaaaaaaaaaaaaddk", "kydddddddddddddddddk", "kydddddddddddddddddk", ".kkkkkkkkkkkkkkkkkk.")),
    Item("winter", "little fir with a star", "loose", 0, listOf("......y......", ".....yly.....", "......y......", ".....klk.....", "....klddk....", "...kladddk...", "..kldkkkddk..", "...kklddkk...", "...kladddk...", "..klaladddk..", ".kldkkkkkddk.", "..kklddddkk..", "..klaaddddk..", ".klaaaadlddk.", "klddddkdddddk", ".kkkkkkkkkkk.", "...klyyddk...", "...kyaaddk...", "....kyddk....", ".....kkk.....")),
    Item("spring", "tulips in a jug", "loose", 1, listOf(".k.k...k.k.", "klklk.klklk", "kyadk.kyddk", "kyadk.kyddk", ".kyk...kyk.", "..d.....d..", "...d...d...", "...kdkdkk..", "..kkkkkkkk.", "..klyydddk.", ".klaaaadddk", ".kyaaaadddk", ".kyaaaadddk", "..kydddddk.", "...kkkkkk..")),
    Item("summer", "straw sun hat", "loose", 2, listOf(".......kkkkkk.......", "......klyyyddk......", ".....klaaaaaddk.....", ".....kkkkkkkkkk.....", "...kkkkkkkkkkkkkk...", ".kklyyyyyyyyyddddkk.", "klyaaaaaaaaaaadddddk", ".kydddddddddddddddk.", "..kkkkkkkkkkkkkkkk..")),
    Item("autumn", "pumpkin", "loose", 3, listOf(".......kk........", "......klykyy.....", "....kkkkkyyyk....", "..kklklyklyklkk..", ".klyakyakyakyddk.", "klaaakyakyakydddk", "kyaaakyakyakydddk", "kyaaakyakyakydddk", ".kydakyakyakyddk.", "..kkykydkydkykk..", "....kkkkkkkkk...."))
  )
  fun of(id: String) = ALL.firstOrNull { it.id == id }
  /** The season's own thing (0 winter .. 3 autumn). */
  fun season(s: Int) = ALL.first { it.season == s }
  /** What he may bring in: everything but the season's things. */
  val CHOICE = ALL.filter { it.season < 0 }
}
