# How Pip's screens look

These rules apply to every settings page, sheet and group of options, and to every new screen. They come from the oldest pages (the menu, Writing first, Look and sound, Reminders), which people liked: big bold words, one control per line, almost nothing else. The parts are in `android/app/src/main/java/com/arbos/pip/Calm.kt`; use them instead of drawing your own.

Pip's voice still applies: small, warm, plain (`addon/soul.py`). No hand-drawn vector art: pictures are made of Pip's own square lights.

## 1. The menu: five groups, two taps

The first page has at most five lines: Pip, Notifications, What I can do, Our things, How I think. Each line has a pixel icon, a name and one short state. It all fits on one screen at font scale 1.0, without scrolling. Each group opens a short list of pages, and each page holds the settings. No setting is more than two taps from the first page. Back always goes up one level. A deep link (`Prefs(first = Page.X)`) opens that page, and Back from there goes to its group.

**A new feature joins a group. It never gets its own line on the first page.** If no group fits, rethink the groups; don't add a sixth. Add the new setting to `Menu.index` too: the tests check that every setting has a home and is at most two taps deep.

When something needs the person, a small filled square appears after its name, on the first page and on each level down to it. It says "Needs you" to TalkBack.

- Good: `Pip` / "Natural, Chatty, Yellow". Tap it, then `Character`.
- Bad: thirteen lines on the first page, one per feature, so it has to scroll.

## 2. One thing per page matters most

A page has a title and settings. A setting is **a title, at most one short line under it, and one control** (`Setting`, `Toggle`). The line says what the current choice means. It changes with the choice, and it is a single sentence of about ten words or fewer. A page has no paragraphs, no headings inside it, and no boxes inside boxes. A group of settings is separated by space (`Section()`), not by a heading or a frame.

- Good: **Quiet hours** [On | Off] / "Reminders you asked for still come."
- Bad: a framed "Before you connect" box holding four paragraphs, with framed account boxes under it.

## 3. Longer words go behind the info button

When a setting really needs more explanation, put a small pixel "i" next to its title (`InfoButton`, 48 dp touch area). It opens one calm sheet with a title, three or four short points and the Close cross (`InfoSheet`). Points are sentences of about twelve words or fewer.

**What someone must know before they agree stays visible, or appears at the moment they agree, never only behind the button.** Connecting Gmail is the example. Pressing Connect opens one short sheet *before* Google's page, listing the few things that matter: Google asks on its own page; where what is read goes; the risk of tricks aimed at AI, and that continuing accepts it (`Consent.RISK`); and that nothing goes out without a held yes. "Read more" there shows the full screening text (`SCREENING`), which Google's rules require to be reachable before the person accepts.

- Good: **Dance to music** [On | Off] (i) / "When music plays on this phone."
- Bad: "When music plays on this phone, I have a little dance in my lights. Not for podcasts, videos or calls. I can't see music from other apps until..." under the switch.

## 4. Options are equal cells in a symmetrical grid

Every group of options uses one component, `Options`. Each cell has the same width and height, one line per label, and the chosen ones are filled.

- Two or three short values of one setting form a segmented bar (Writing first: Quiet | Normal | Chatty).
- Everything else is a grid of two or three columns. The longest label, measured at the current font size, decides the count: three if it fits on one line, else two, else one. A count that fills every row wins (eight as four rows of two, not 3+3+2), then the fuller last row, then more columns (six as two rows of three).
- An odd count is handled on purpose. Either a default option leads on a row of its own (`lead = true`: the default on a row of its own above an even grid), or the short last row keeps the same cell width and sits in the middle (seeds: three, then two centred).
- `Choice.ONE` for one answer, `Choice.MANY` for any number, `Choice.DO` when each cell is an action (our tunes).
- Never use FlowRow with buttons as wide as their words. Never shrink the text to make a grid fit: use fewer columns.

- Good: the five seeds as Sunflower Tulip Daisy / Fern Cactus, all cells 112 dp wide.
- Bad: [Natural] [Sunny] [Calm] [Cheeky] / [Dry] [Curious], each as wide as its word. (Good: the six temperaments as Natural Sunny Calm / Cheeky Dry Curious.)

## 5. Pictures: one family on one grid

Every menu line, group line, ability and service has a picture, in one column 40 dp wide at the left.

- Icons are `Glyphs`: 12 by 12 square lights drawn with `Glyph`, one ink colour, the same family as GEAR and the microphone. Most are halved from Pixelarticons in `addon/icons.json` (MIT, see `addon/THIRD_PARTY.md`); a few are redrawn on the same grid.
- Service rows show the installed app’s own icon, unmodified, loaded at run time with PackageManager. No recolouring, pixel filter or added badge. If the app is missing or disabled, use our plain one-colour MAIL or CALENDAR glyph in the theme’s ink. No service logo files belong in the repository.
- Buttons in the top bar and the writing line are pixel icons, not words: settings (GEAR), Play (a small game pad, `PAD`), Talk (the microphone), Send (a small notched triangle pointing right, `SEND`). They are drawn with `Pixels`: lights 2.6 dp apart, 52 dp touch area, and one spoken name each ("Play", "Send"). They dim when pressed and more when disabled. Send takes the microphone's place, so nothing moves when it appears. A triangle means Send and nothing else, so Play is never a triangle.
- Words stay where words matter: approvals ("Send it" on a mail card), first-minute steps and anything that sends mail or money keep their labels.

- Good: Gmail’s installed launcher icon beside "Gmail", or our plain MAIL glyph when it is absent.
- Bad: a bundled, imitated, recoloured or pixel-filtered product logo.

## 6. One scale for everything

- Space: `Gap` 4, 8, 16, 24, 32 dp. Settings are 16 apart; a new group starts 32 down (`Section`).
- Type, all Hanken: page title 34/800; menu line 26/800; setting title 20/800; line 17/500; button and option 18/700; state under a menu line 16/500. Sheet titles are 30/800 and their points 19/700.
- One border weight, 2 dp, with 8 dp corners. Touch targets are at least 48 dp, and rows at least 54 dp tall.
- **Leaving is an icon, not a button.** Close is a small pixel cross and Back a pixel arrow pointing left (`WayOut`), both alone in the bottom right corner, without a box. TalkBack says "Close" and "Back".
- **At most one main (filled) button per page**, and only when the page has an action of its own (Connect, Update and restart).
- **Destructive actions are quiet and last**: an outlined button at the bottom after a space, which asks again in a sheet (`Destructive`). Hold-to-confirm when it can't be undone.

- Good: "Forget all of it" outlined at the bottom; a sheet asks "Forget what we made?" with two short points.
- Bad: a filled "Disconnect" in the middle of a page, with its warning paragraph above.

## 7. Works for everyone

Every screen must:

- work in all seven colours (the settings sheet is dark with coloured ink; sheets over it use the day colour, or white on dark in Black);
- read well at font scale 1.0, 1.3 and 2.0. At 1.6 and above, a control moves under its title instead of beside it, and grids drop columns;
- be read by TalkBack in a sensible order: title, line, control. Options say "selected". The info button says "More about ...". A mark says "Needs you";
- fit a small phone (360 dp wide);
- respect reduced motion (`Brain.calm`): no movement that carries meaning only by moving;
- work in the new look (beta) too: since 0.30 it is his den (`Den*.kt`, NEWLOOK.md), and it brings the den's own
  colours (`Colours.Room`: black night behind everything, dark-teal sheets, cream questions, lemon for what is chosen,
  amber lines and cards), stepped corners and Doto page titles. Take every colour from the Skin
  (`ink`, `paper`, `accent`, `line`, `card`) and every corner from `Calm.EDGE`, never a fixed colour or shape, and it
  follows by itself.

## 8. Before a new screen ships

1. Does it join an existing group? Is it at most two taps deep, and is it in `Menu.index`?
2. Can you say the most important thing on it in one sentence?
3. Is every setting a title, at most one short line and one control? Is there no paragraph, no heading inside the page and no box in a box?
4. Is anything longer than one line behind an info button, unless it must be seen before someone agrees?
5. Is every group of options an `Options`, with equal cells and no FlowRow?
6. Does every line that opens something have a `Glyph`, in the icon column? Is no brand logo imitated?
7. Is there only one filled button? Is any destructive action outlined, last, and confirmed?
8. Is only the `Gap` scale, the type scale and the 2 dp border used?
9. Have you looked at it in Yellow, Black and one more colour, at 1.0, 1.3 and 2.0, on a small screen and with TalkBack? Use the debug Showcase: `android/tools/calm-shots.sh`.
10. Read every word aloud in Pip's voice. Cut what he wouldn't say.

## Codes

A code someone has to enter gets one box per character with the dashes already drawn (CodeBoxes.kt), never a free text field. Pasting works, capitals and dashes are Pip's job.

## 9. Every feature is designed, not only tidy

The rules above keep a screen calm. This one makes it Pip's. The owner's words: "beautiful, unique, artistic, modern", with every page and feature designed on purpose. A correct, tidy screen that could belong to any app is not finished.

- **Design before code.** Write one sentence: what should this feel like? Make at least two different versions of the main moment, look at both on the phone's screen, keep the better one and say why.
- **Pip is the interface.** A feature shows itself first in his face and his lights, then in words. He does the thing: he watches, reads, waits, finds. A list or a form comes second, and only if someone needs it.
- **One signature moment per feature,** made of his square lights and found nowhere else. For example, a photo he is given turns into his own lights before he answers, or a watched price is a small line of lights. One moment, done well; everything around it stays quiet.
- **Design every state:** empty, waiting, working, found, failed, finished. Never a bare spinner, a blank page or a system error.
- **Motion and sound mean something.** One thing moves at a time, with weight and an ending. His own beeps, short, and silent when he is muted. Reduced motion gets a still picture that is just as good.
- **Composition.** Large type, generous empty space, one clear focus, strong alignment. The colour and the ink do the work: no gradients, soft shadows, glass, stacked cards, emoji or stock pictures.
- **Cute comes from behaviour,** not decoration. If a detail would be annoying the tenth time, make it rarer or cut it.

The last check: cover the word Pip. Would someone still know whose app this is? If not, it goes back to the first step.
