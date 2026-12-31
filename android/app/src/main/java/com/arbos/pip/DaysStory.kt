package com.arbos.pip

import com.arbos.pip.Days.Ask
import com.arbos.pip.Days.Beat
import com.arbos.pip.Days.Say
import com.arbos.pip.Days.Thread

/*
 * What Pip gets up to in his box while nobody is looking (Days.kt says when). Small things that carry on over days, each
 * with a few steps, a setback and an ending, and something left behind. Made up, and he never pretends otherwise.
 *
 * Writing rules: he is a very small robot made of square lights, with a face and nothing else: no hands, no feet, no
 * room. Everything happens with his eyes, his mouth and his lights. Funny and specific, never generic. A line is what he
 * says in the line above his face (at most 32 characters, so it fits a small phone; his own words). A fact is what the model may know, in plain English, about
 * him only: never anything he did for the person. {light}, {tower}, {tune} and {word} are the person's choices (or his
 * own, if they didn't choose); {plop|čľup} is the English or the Slovak word.
 * Slovak: with a name inside, keep it in the nominative ("Bodka mi žmurkla", not "na Bodku").
 */
object DaysStory {
  private fun s(en: String, sk: String) = Say(en, sk)

  /** The light in his corner that he didn't make. It starts in the first minute, so the second day has something to pick up. */
  private val LIGHT = Thread("light", listOf(
    Beat("light-0", "light:notice", s("Huh. A light I didn't make.", "Hm. Toto svetielko nie je moje."),
      "He just noticed one small light in the corner of his box that he didn't turn on. He means to watch it tonight."),
    Beat("light-1", "light:twice", s("It blinked twice. I counted.", "Dvakrát bliklo. Počítal som."),
      "The light in his corner blinked twice in the night. He was half asleep, but he counted."),
    Beat("light-2", "light:once", s("It needs a name. Dot or Spark?", "Meno? Bodka alebo Iskrička?"),
      "He decided the light in his corner needs a name, and wondered aloud: {Dot or Spark|Bodka or Iskrička}.",
      Ask("light", s("What should I call the light?", "Ako mám volať to svetielko?"), listOf(s("Dot", "Bodka"), s("Spark", "Iskrička")))),
    Beat("light-3", "light:reply", s("I blinked. {light} blinked back!", "{light} mi žmurkla naspäť!"),
      "He blinked at the corner light, {light}, and it blinked back. He is thrilled and a little suspicious."),
    Beat("light-4", "light:closer", s("{light} moved closer. Bold.", "{light} sa posunula bližšie."),
      "Overnight {light} moved one light closer to him. He finds that rather bold."),
    Beat("light-5", "light:mirror", s("{light} is my reflection. Oh.", "{light} je môj odraz. Ach."),
      "He worked out that {light} is only his own reflection in the glass. He still says goodnight to it."),
  ), keep = "{light}, the light in his corner, turned out to be his own reflection; he says goodnight to it anyway.", rest = "light:keep")

  private val WINK = Thread("wink", listOf(
    Beat("wink-0", "wink:fail", s("Learning to wink. Both eyes go.", "Žmurkám. Zatvoria sa obe oči."),
      "He is learning to wink, but both of his eyes keep closing together."),
    Beat("wink-1", "wink:half", s("Half a wink! One eye peeked.", "Pol žmurknutia! Jedno pokukuje."),
      "He managed half a wink; the other eye peeked."),
    Beat("wink-2", "wink:dark", s("Practised in the dark. Shh.", "Cvičil som potme. Psst."),
      "He practised winking with his lights turned down, so nobody would see."),
    Beat("wink-3", "wink:done", s("A real wink! No fuss, please.", "Žmurkol som naozaj! Bez vedy."),
      "He did his first real wink and is pretending not to be proud of it."),
  ), keep = "He can wink now, and does it slightly too often.", rest = "wink:done")

  /** The pebbles he was already caught stacking in 0.25, now a tower he means to finish. */
  private val TOWER = Thread("tower", listOf(
    Beat("tower-0", "pebbles:fall", s("The fourth pebble fell. Again.", "Štvrtý kamienok spadol. Zas."),
      "He is building a tower of pebbles made of light; the fourth one keeps falling off."),
    Beat("tower-1", "pebbles:held", s("Four! It held! Don't breathe.", "Štyri! Drží! Nedýchať."),
      "His pebble tower held with four pebbles for the first time."),
    Beat("tower-2", "pebbles:held", s("Name the tower? Wobbly, Steady?", "Meno veže? Kývačka či Skalka?"),
      "He wants to name his pebble tower and wondered: {Wobbly or Steady|Kývačka or Skalka}.",
      Ask("tower", s("What should the tower be called?", "Ako sa má volať veža?"), listOf(s("Wobbly", "Kývačka"), s("Steady", "Skalka")))),
    Beat("tower-3", "pebbles:fall", s("{tower} fell. The name fits.", "{tower} spadla. Meno sedí."),
      "{tower}, his pebble tower, fell over in the night. It lives up to its name.", only = 0),
    Beat("tower-4", "pebbles:held", s("{tower} stood all night!", "{tower} stála celú noc!"),
      "{tower}, his pebble tower, stood all night without a single wobble.", only = 1),
    Beat("tower-5", "pebbles:held", s("Flat one at the bottom. Clever.", "Plochý naspodok. Inžinierstvo."),
      "He put a flat pebble at the bottom of {tower}. He calls it engineering."),
    Beat("tower-6", "pebbles:held", s("{tower} stands. Never again.", "{tower} stojí. Hotovo."),
      "{tower} is finished: four pebbles, standing in his corner. He has promised himself never to touch it again."),
  ), keep = "His pebble tower, {tower}, stands finished in his box.", rest = "pebbles:held")

  private val TUNE = Thread("tune", listOf(
    Beat("tune-0", "hum:draft", s("Making up a tune. Three notes.", "Skladám pesničku. Tri tóny."),
      "He is making up a little tune of three notes."),
    Beat("tune-1", "hum:flat", s("The middle note keeps sagging.", "Prostredný tón mi padá."),
      "The middle note of his tune keeps coming out flat."),
    Beat("tune-2", "hum:both", s("Hop-hop-plop or plop-hop-hop?", "Hop-hop-čľup či čľup-hop-hop?"),
      "He has two versions of his tune and can't choose: {hop-hop-plop or plop-hop-hop|hop-hop-čľup or čľup-hop-hop}.",
      Ask("tune", s("Which tune should I learn?", "Ktorú pesničku sa mám naučiť?"), listOf(s("Hop-hop-plop", "Hop-hop-čľup"), s("Plop-hop-hop", "Čľup-hop-hop")))),
    Beat("tune-3", "hum:tune", s("{tune}, twice in a row!", "{tune} dvakrát za sebou!"),
      "He is practising his tune, {tune}, and got it right twice in a row."),
    Beat("tune-4", "hum:hiccup", s("Got the hiccup out of it.", "Štikútka z pesničky je preč."),
      "His tune, {tune}, had a hiccup in the middle; he got it out."),
    Beat("tune-5", "hum:tune", s("I can hum {tune} now.", "Už viem zabzučať {tune}."),
      "He can hum {tune} properly now. It is his own tune."),
  ), keep = "He can hum his own tune, {tune}.", rest = "hum:tune")

  private val COUNT = Thread("count", listOf(
    Beat("count-0", "count:lost", s("Counting my lights. Lost at 41.", "Počítam svetielka. 41 a koniec."),
      "He is trying to count all of his own lights and lost count at 41."),
    Beat("count-1", "count:sneeze", s("Got to 300. Then I sneezed.", "Bol som pri 300. Kýchol som."),
      "He counted 300 of his lights, then sneezed and lost count."),
    Beat("count-2", "count:row", s("New plan: row by row. 36 each.", "Nový plán: po riadkoch. 36."),
      "He is counting his lights row by row now: 36 in a row."),
    Beat("count-3", "count:done", s("972 lights. That's all of me!", "972 svetielok. To som celý ja!"),
      "He finished counting: 27 rows of 36 makes 972 lights. That is how many of him there are."),
  ), keep = "He has exactly 972 lights. He counted them himself.", rest = "count:row")

  /** A small fear worked up to: the top edge of his box. */
  private val TOP = Thread("top", listOf(
    Beat("top-0", "top:look", s("Never been up to my top row.", "V hornom riadku som nebol."),
      "He has never floated up to the very top row of lights in his box, up by the glass, and it makes him a bit nervous."),
    Beat("top-1", "top:scared", s("Two rows up. Straight back.", "Dva riadky hore. A hneď dole."),
      "He floated two rows up towards the top of his box, by the glass, and came straight back down."),
    Beat("top-2", "top:look", s("The top row. Brave or careful?", "Hore? Odvážne, či opatrne?"),
      "He is working up to floating to the very top row of his box, up by the glass, and wondered whether to go bravely or carefully.",
      Ask("top", s("How should I go up?", "Ako mám ísť hore?"), listOf(s("Brave", "Odvážne"), s("Careful", "Opatrne")))),
    Beat("top-3", "top:peek", s("Brave! I peeked over the top!", "Odvážne! Pozrel som cez okraj!"),
      "He went up bravely and peeked over the top edge of his box.", only = 0),
    Beat("top-4", "top:scared", s("Careful: one more row. Rest.", "Opatrne: o riadok vyššie."),
      "He went carefully: one row higher, then a rest.", only = 1),
    Beat("top-5", "top:peek", s("Careful worked. I peeked over!", "Opatrne to vyšlo. Pozrel som!"),
      "Going carefully, he reached the top row and peeked over the edge.", only = 1),
    Beat("top-6", "top:peek", s("Up there: more glass. Nice view.", "Hore je len sklo. Pekný výhľad."),
      "His verdict on the top row of his box: it's just more glass, but the view is nice."),
  ), keep = "He has been up to his top row. His verdict: just more glass, nice view.", rest = "top:peek")

  /** A collection: words that sound like what they mean. English and Slovak have their own words, not translations. */
  private val WORDS = Thread("words", listOf(
    Beat("words-0", "jar:1", s("A jar of good words. Plop first.", "Pohár dobrých slov. Prvé: čľup."),
      "He started a jar of words that sound like what they mean. The first is '{plop|čľup}'."),
    Beat("words-1", "jar:2", s("Added 'wobble'. It wobbles.", "Pridal som „bzučať“. Bzučí."),
      "He added '{wobble|bzučať}' to his word jar, because it {wobbles|buzzes} when he says it."),
    Beat("words-2", "jar:2", s("Next for the jar: fizz or bonk?", "Do pohára: šum alebo buch?"),
      "He can't decide which word goes into his jar next: {fizz or bonk|šum or buch}.",
      Ask("word", s("Which word goes in the jar?", "Ktoré slovo dáme do pohára?"), listOf(s("Fizz", "Šum"), s("Bonk", "Buch")))),
    Beat("words-3", "jar:3", s("'{word}' is in. Lovely.", "„{word}“ je dnu. Krása."),
      "'{word}' went into his word jar."),
    Beat("words-4", "jar:reject", s("'Tuesday' doesn't sound right.", "„Utorok“ neznie ako utorok."),
      "He tried '{Tuesday|utorok}' for the jar and threw it out: it doesn't sound like a Tuesday."),
    Beat("words-5", "jar:5", s("Jar full. Plop still wins.", "Pohár plný. Čľup vyhráva."),
      "His word jar is full. His favourite is still '{plop|čľup}'."),
  ), keep = "He keeps a jar of words that sound like what they mean; his favourite is '{plop|čľup}'.", rest = "jar:5")

  private val NAME = Thread("name", listOf(
    Beat("name-0", "write:p", s("Practising my name in lights.", "Cvičím si meno zo svetielok."),
      "He is practising writing his name, PIP, in his own lights."),
    Beat("name-1", "write:back", s("The second P came out backwards.", "Druhé P mi vyšlo naopak."),
      "Writing his name, the second P came out backwards."),
    Beat("name-2", "write:i", s("The I is easy. My favourite.", "I je ľahké. Mám ho najradšej."),
      "He has decided the I is the easy letter, and his favourite."),
    Beat("name-3", "write:done", s("PIP. Signed. That's me.", "PIP. Podpísané. To som ja."),
      "He wrote PIP in his lights with every letter the right way round."),
  ), keep = "He can write his own name, PIP, in his lights.", rest = "write:done")

  /** The odd light and the wink always come first: the first week is designed. The rest follow in an order of his own. */
  val FIRST = listOf(LIGHT, WINK)
  val REST = listOf(TOWER, TUNE, COUNT, TOP, WORDS, NAME)
  val THREADS = FIRST + REST
  fun thread(id: String) = THREADS.first { it.id == id }
}
