---
name: Muninn
description: Driver results for the AYN Thor, read like speedrun splits against stock.
colors:
  timer-black: "#0A0C0F"
  rail-black: "#07080A"
  panel: "#12151A"
  chip-fill: "#181C22"
  seam: "#1C2129"
  seam-strong: "#2A313C"
  outline: "#3A414C"
  chalk: "#E8ECF0"
  text-soft: "#C3CAD2"
  text-on-focus: "#A7B0BA"
  muted: "#8A939D"
  disabled-text: "#6B7682"
  focus-blue: "#2FA8FF"
  focus-fill: "#0E2236"
  best-gold: "#E2B02A"
  ahead-green: "#2BD46A"
  behind-red: "#FF5A47"
  glitch-orange: "#FF8A3D"
  paper: "#F5F6F7"
  paper-panel: "#FFFFFF"
  paper-seam: "#DADDE1"
  paper-seam-strong: "#C3C8CE"
  paper-ink: "#15181C"
  paper-soft: "#3A4048"
  paper-muted: "#5A626C"
  paper-blue: "#0B6FC4"
  paper-focus-fill: "#DCEEFF"
  paper-gold: "#8F6500"
  paper-green: "#18793A"
  paper-red: "#C42B1C"
  paper-orange: "#B04A00"
typography:
  timer-live:
    fontFamily: "Azeret Mono, monospace"
    fontSize: "104px"
    fontWeight: 700
    lineHeight: 0.9
    letterSpacing: "-0.04em"
  timer-readout:
    fontFamily: "Azeret Mono, monospace"
    fontSize: "60px"
    fontWeight: 700
    lineHeight: 0.9
    letterSpacing: "-0.04em"
  timer-readout-web:
    fontFamily: "Azeret Mono, monospace"
    fontSize: "64px"
    fontWeight: 700
    lineHeight: 0.9
    letterSpacing: "-0.04em"
  timer-readout-web-wide:
    fontFamily: "Azeret Mono, monospace"
    fontSize: "88px"
    fontWeight: 700
    lineHeight: 0.9
    letterSpacing: "-0.04em"
  delta-large:
    fontFamily: "Azeret Mono, monospace"
    fontSize: "22px"
    fontWeight: 700
    letterSpacing: "-0.02em"
  display-web:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "clamp(32px, 5vw, 48px)"
    fontWeight: 800
    lineHeight: 1
    fontVariation: "'wdth' 112"
  headline:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "24px"
    fontWeight: 800
    lineHeight: 1.15
    fontVariation: "'wdth' 108"
  screen-title:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "20px"
    fontWeight: 800
    fontVariation: "'wdth' 112"
  title:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "17px"
    fontWeight: 700
    lineHeight: 1.3
  title-web:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "18px"
    fontWeight: 700
    lineHeight: 1.3
  closing-title-web:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "18px"
    fontWeight: 800
    lineHeight: 1.3
  player-name-web:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "16px"
    fontWeight: 700
    lineHeight: 1.3
  intro-web:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "16px"
    fontWeight: 400
    lineHeight: 1.55
  split-name:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "15px"
    fontWeight: 700
  delta:
    fontFamily: "Azeret Mono, monospace"
    fontSize: "15px"
    fontWeight: 700
  body:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "14px"
    fontWeight: 400
    lineHeight: 1.45
  label:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "13px"
    fontWeight: 400
  caption:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "12px"
    fontWeight: 400
  data-small:
    fontFamily: "Azeret Mono, monospace"
    fontSize: "12px"
    fontWeight: 400
  type-tag:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "11px"
    fontWeight: 600
    lineHeight: 1.4
  key-cap:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "10px"
    fontWeight: 800
  wordmark:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "14px"
    fontWeight: 800
    fontVariation: "'wdth' 112"
  panel-heading:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "18px"
    fontWeight: 700
    lineHeight: 1.22
  card-title:
    fontFamily: "Archivo, system-ui, sans-serif"
    fontSize: "16px"
    fontWeight: 700
  number:
    fontFamily: "Azeret Mono, monospace"
    fontSize: "14px"
    fontWeight: 400
  graph-label:
    fontFamily: "Azeret Mono, monospace"
    fontSize: "10px"
    fontWeight: 400
rounded:
  tag: "4px"
  key-cap: "5px"
  row: "6px"
  control: "8px"
  choice: "10px"
  indicator: "16px"
  pill: "22px"
spacing:
  xs: "4px"
  sm: "8px"
  md: "12px"
  lg: "20px"
  xl: "24px"
  section: "48px"
components:
  button-primary:
    backgroundColor: "{colors.chalk}"
    textColor: "{colors.timer-black}"
    typography: "{typography.split-name}"
    rounded: "{rounded.pill}"
    padding: "0 22px"
    height: "44px"
  button-primary-disabled:
    backgroundColor: "{colors.seam}"
    textColor: "{colors.disabled-text}"
    rounded: "{rounded.pill}"
    height: "44px"
  button-outline:
    backgroundColor: "transparent"
    textColor: "{colors.chalk}"
    typography: "{typography.split-name}"
    rounded: "{rounded.pill}"
    padding: "0 22px"
    height: "44px"
  button-tonal:
    backgroundColor: "{colors.panel}"
    textColor: "{colors.chalk}"
    rounded: "{rounded.control}"
    padding: "0 12px"
    height: "32px"
  segmented-selected:
    backgroundColor: "{colors.seam-strong}"
    textColor: "{colors.chalk}"
    rounded: "{rounded.control}"
    padding: "0 14px"
    height: "32px"
  chip-selected:
    backgroundColor: "{colors.chip-fill}"
    textColor: "{colors.chalk}"
    rounded: "{rounded.control}"
    padding: "0 12px 0 8px"
    height: "32px"
  split-row:
    backgroundColor: "transparent"
    textColor: "{colors.chalk}"
    typography: "{typography.split-name}"
    padding: "0 12px"
    height: "42px"
  split-row-focused:
    backgroundColor: "{colors.focus-fill}"
    textColor: "{colors.chalk}"
    rounded: "{rounded.row}"
    padding: "0 10px"
    height: "42px"
  flag-glitch:
    backgroundColor: "transparent"
    textColor: "{colors.glitch-orange}"
    rounded: "{rounded.tag}"
    padding: "1px 6px"
  rail-indicator:
    backgroundColor: "{colors.focus-fill}"
    textColor: "{colors.focus-blue}"
    rounded: "16px"
    width: "56px"
    height: "32px"
  choice-card:
    backgroundColor: "{colors.panel}"
    textColor: "{colors.chalk}"
    rounded: "{rounded.choice}"
    padding: "0 16px"
    height: "68px"
  group-switch:
    backgroundColor: "transparent"
    textColor: "{colors.muted}"
    typography: "{typography.label}"
    rounded: "{rounded.control}"
    padding: "0 12px"
    height: "34px"
  group-switch-selected:
    backgroundColor: "{colors.seam-strong}"
    textColor: "{colors.chalk}"
    typography: "{typography.label}"
    padding: "0 12px"
    height: "34px"
  button-tonal-web:
    backgroundColor: "{colors.panel}"
    textColor: "{colors.chalk}"
    typography: "{typography.label}"
    rounded: "{rounded.control}"
    padding: "0 12px"
    height: "34px"
  graph-chip:
    backgroundColor: "transparent"
    textColor: "{colors.text-soft}"
    typography: "{typography.label}"
    rounded: "{rounded.control}"
    padding: "0 14px"
    height: "34px"
  graph-chip-selected:
    backgroundColor: "{colors.panel}"
    textColor: "{colors.chalk}"
    typography: "{typography.label}"
    rounded: "{rounded.control}"
    padding: "0 13px"
    height: "34px"
  tag-type:
    backgroundColor: "transparent"
    textColor: "{colors.muted}"
    typography: "{typography.type-tag}"
    rounded: "{rounded.tag}"
    padding: "1px 6px"
  tag-sample:
    backgroundColor: "transparent"
    textColor: "{colors.muted}"
    typography: "{typography.caption}"
    rounded: "{rounded.row}"
    padding: "1px 6px"
  tag-sample-app:
    backgroundColor: "transparent"
    textColor: "{colors.muted}"
    typography: "{typography.type-tag}"
    rounded: "{rounded.row}"
    padding: "3px 8px"
  button-tonal-focused:
    backgroundColor: "{colors.focus-fill}"
    textColor: "{colors.chalk}"
    rounded: "{rounded.control}"
    padding: "0 12px"
    height: "32px"
  choice-card-focused:
    backgroundColor: "{colors.focus-fill}"
    textColor: "{colors.chalk}"
    rounded: "{rounded.choice}"
    padding: "0 16px"
    height: "68px"
  title-switcher:
    backgroundColor: "transparent"
    textColor: "{colors.chalk}"
    typography: "{typography.screen-title}"
    rounded: "{rounded.row}"
    padding: "0 6px"
  title-switcher-focused:
    backgroundColor: "{colors.focus-fill}"
    textColor: "{colors.chalk}"
    typography: "{typography.screen-title}"
    rounded: "{rounded.row}"
    padding: "0 6px"
  player-tab:
    backgroundColor: "transparent"
    textColor: "{colors.muted}"
    typography: "{typography.split-name}"
    rounded: "{rounded.row}"
    padding: "8px 14px 9px"
  player-tab-current:
    backgroundColor: "transparent"
    textColor: "{colors.chalk}"
    typography: "{typography.split-name}"
    rounded: "{rounded.row}"
    padding: "8px 14px 9px"
  text-link:
    backgroundColor: "transparent"
    textColor: "{colors.text-soft}"
    typography: "{typography.label}"
    rounded: "{rounded.tag}"
    padding: "1px 6px"
  text-link-focused:
    backgroundColor: "{colors.focus-fill}"
    textColor: "{colors.text-soft}"
    typography: "{typography.label}"
    rounded: "{rounded.tag}"
    padding: "1px 6px"
  delta-muted:
    backgroundColor: "transparent"
    textColor: "{colors.muted}"
    typography: "{typography.delta}"
  console-row:
    backgroundColor: "transparent"
    textColor: "{colors.chalk}"
    typography: "{typography.body}"
    padding: "0 12px"
    height: "34px"
  player-row:
    backgroundColor: "transparent"
    textColor: "{colors.chalk}"
    typography: "{typography.title}"
    padding: "14px 12px"
  game-row:
    backgroundColor: "transparent"
    textColor: "{colors.chalk}"
    typography: "{typography.body}"
    padding: "0 12px"
    height: "34px"
  game-row-open:
    backgroundColor: "transparent"
    textColor: "{colors.focus-blue}"
    typography: "{typography.body}"
    padding: "0 12px"
    height: "34px"
  readout-column:
    width: "286px"
  readout-column-game:
    width: "236px"
  setup-row:
    backgroundColor: "transparent"
    textColor: "{colors.muted}"
    typography: "{typography.body}"
    padding: "8px 12px"
    height: "50px"
  text-field:
    backgroundColor: "{colors.panel}"
    textColor: "{colors.chalk}"
    typography: "{typography.number}"
    rounded: "{rounded.control}"
    padding: "0 12px"
    height: "44px"
    width: "168px"
  text-field-focused:
    backgroundColor: "{colors.focus-fill}"
    textColor: "{colors.chalk}"
    typography: "{typography.number}"
    rounded: "{rounded.control}"
    padding: "0 12px"
    height: "44px"
  chip-add:
    backgroundColor: "transparent"
    textColor: "{colors.muted}"
    rounded: "{rounded.control}"
    padding: "0 12px 0 8px"
    height: "32px"
  live-split:
    backgroundColor: "transparent"
    textColor: "{colors.chalk}"
    typography: "{typography.split-name}"
    padding: "0 12px"
    height: "48px"
---

# Design System: Muninn

## Overview

**Creative North Star: "The Splits Board"**

Muninn reads like a speedrun timer. Stock's driver is the reference run, every other driver is a split against it, and the answer to "which driver should I use" is the clock: one large mono number in the right third of the screen. The ground is timer black, rows sit straight on it with hairline seams between them, and nothing is boxed except the row you are on. Size and weight carry the hierarchy, so the screen stays quiet until a number needs to speak.

Color is a signal system. Each hue has exactly one job, and a hue that appears means that job and nothing else. Gold is the best driver. Green and red are ahead of and behind stock. Blue is where you are. Orange is a glitch or crash. Everything else is chalk white and greys.

The app is built for a controller in the hand on the AYN Thor: a top screen at 960 x 540 dp and a bottom screen at 620 x 540 dp. Every control shows a blue focus state, and a strip of face-button hints runs along the bottom edge of the top screen. The website uses the same world, phone first, with a light theme on cool paper white for visitors whose system asks for it.

**Key Characteristics:**

- Timer black ground, one panel step, hairline seams, no shadows.
- Unboxed split rows with mono deltas, a drawn arrow and a sign.
- One large mono readout per screen carries the answer.
- Five signal hues, one job each.
- Archivo for words, Azeret Mono for every measured number.
- Blue focus visible on every control; face-button legend on the top screen.

## Colors

A near-black instrument palette with five signal hues, each reserved for one meaning.

### Primary

- **Chalk** (chalk): primary text, and the fill of the primary button with timer black text on it. The primary action is never blue.

### Signal colors

- **Best Gold** (best-gold): the best or recommended driver and nothing else. The readout number, the best row's delta, the best cell per game in the table, and the large points on the delta graph.
- **Ahead Green** (ahead-green): a driver ahead of stock. Always paired with an up triangle and a plus sign. Also the line and 14% area fill above the stock line on the delta graph.
- **Behind Red** (behind-red): a driver behind stock. Always paired with a down triangle and a minus sign (the true minus, U+2212).
- **Focus Blue** (focus-blue): where you are. The focus border on rows, chips and choice cards, the ring around a focused primary button, the active tab underline, the nav rail's active icon, and the current split during recording. On the bottom screen's game list it also marks, in text at weight 700, the game open on the top screen: that game is the current split. On the website it is also the link color.
- **Focus Fill** (focus-fill): the deep blue fill behind a focused row, chip or choice card, and the nav rail's active indicator.
- **Glitch Orange** (glitch-orange): glitch and crash flags. Always with the warning triangle icon and words such as "Crashes in 1 game".

### Neutral

- **Timer Black** (timer-black): the ground of both screens and the website's dark theme.
- **Rail Black** (rail-black): the navigation rail, one step darker than the ground.
- **Panel** (panel): the one raised step: tonal buttons and unselected choice cards.
- **Chip Fill** (chip-fill): selected driver chips in session setup.
- **Seam** (seam): hairlines between rows, under the tab bar, above the legend, and the graph's gridlines.
- **Strong Seam** (seam-strong): outlines on tonal buttons and segmented controls, and the fill of the selected segment.
- **Outline** (outline): outline buttons, the dashed "Add driver" chip and the dashed "Sample data" tag.
- **Soft Text** (text-soft): supporting sentences under the readout and in body copy.
- **Muted** (muted): metadata, device counts, column headers, axis labels, inactive tabs and rail items, legend text.
- **Text on Focus** (text-on-focus): metadata inside a focused row, lifted so it reads on the blue fill.
- **Disabled Text** (disabled-text): text on a disabled primary button.

### Light theme (website only)

The website follows the visitor's system setting. Light swaps each role for a darker partner on cool paper white: paper, paper-panel, paper-seam, paper-seam-strong, paper-ink, paper-soft, paper-muted, paper-blue, paper-focus-fill, paper-gold, paper-green, paper-red, paper-orange. The roles and their single jobs do not change. The app ships dark only for now; whether it gets a light scheme is still open.

### Material 3 mapping (app)

- `background`, `surface`: timer-black. `surfaceContainerLowest`: rail-black. `surfaceContainer`: panel. `surfaceContainerHigh`: chip-fill.
- `onSurface`: chalk. `onSurfaceVariant`: muted. `outlineVariant`: seam. `outline`: outline.
- `primary`: chalk. `onPrimary`: timer-black.
- `secondaryContainer`: focus-fill. `onSecondaryContainer`: focus-blue (drives the nav rail indicator).
- Best, ahead, behind, glitch and focus are not Material roles. Carry them in an app-level `SplitsColors` object provided through a CompositionLocal. Do not map behind-red to `error`; red here means slower than stock, not a failure.

### Named Rules

**The One Job Rule.** Each signal hue means one thing. If a hue appears, it means that thing, and nothing else on the screen uses it.

**The Gold Is Earned Rule.** Gold marks the best driver for the scope shown (the player, one game, or one game across players) and never decorates a heading, button or icon.

**The Arrow And Sign Rule.** Green and red never appear on a number without a drawn triangle and a sign. Stock and zero deltas stay chalk with no arrow.

## Typography

**Word Font:** Archivo, variable, with the width axis in use (system-ui, sans-serif fallback)
**Number Font:** Azeret Mono (monospace fallback)

**Character:** Archivo carries names and sentences, stretched wide (wdth 108 to 112) at weight 800 for titles. Azeret Mono carries every measured value: deltas, frame rates, temperatures, times, game numbers and axis labels. Sizes below are the same numbers in sp on the app and px on the site.

### Hierarchy

- **Live Timer** (Azeret Mono 700, 104, line height 0.9, tracking -0.04em): the run timer on the bottom screen during recording. Only one per screen.
- **Readout** (Azeret Mono 700, 60 in the app; 64 on phone and 88 from 900px on the site; line height 0.9, tracking -0.04em): the answer number under "Use [driver]". Also the cooldown temperature between runs.
- **Large Delta** (Azeret Mono 700, 22, tracking -0.02em): the best driver's gain per player in the console overview.
- **Web Display** (Archivo 800, clamp 32 to 48, wdth 112, line height 1): the player name on a website page.
- **Headline** (Archivo 800, 24 to 26, wdth 108, line height 1.15): a game name or an interrupting state such as "Shizuku isn't running". Website section heads use 22.
- **Screen Title** (Archivo 800, 20, wdth 112): the console switcher and screen names in the top row. The wordmark uses the same face and width.
- **Title** (Archivo 700, 17 to 18, line height 1.3): "Use [driver]" over the readout, and the driver name heading the bottom screen. The site sets the readout title at 18 (title-web) and the closing headings ("How these scores work", "Add your runs") at 18 in weight 800 (closing-title-web).
- **Web Player Name / Intro** (Archivo 16; 700 at line height 1.3 for player names in the home page's console lists, 400 at 1.55 in soft text for the home intro).
- **Split Name / Delta** (Archivo 700 and Azeret Mono 700, both 15): a split row. The tab label uses the same size.
- **Body** (Archivo 400, 14, line height 1.45 to 1.5; the site uses 15 at 1.5 to 1.6): sentences, game lists, form rows.
- **Label** (Archivo, 13): context lines, metadata, button text on tonal and segmented controls.
- **Caption / Small Data** (Archivo or Azeret Mono 400, 12): device counts, legend text, fps detail, table headers.
- **Type Tag** (Archivo 600, 11, line height 1.4): "Emulator" or "Native port" in the player type tag.
- **Key Cap** (Archivo 800, 10): the letter inside a face-button glyph in the legend.

The app adds a few named styles of its own:

- **Wordmark** (Archivo 800, 14, wdth 112): "Muninn" at the top of the rail.
- **Panel Heading** (Archivo 700, 18, line height 22): the driver name heading the driver panel.
- **Card Title** (Archivo 700, 16): the name on a choice card.
- **Number** (Azeret Mono 400, 14): the frame rate and stutter columns in the game table.
- **Graph Label** (Azeret Mono 400, 10): the delta graph's axis labels. Its "stock" label is Archivo 700 at 10 in chalk.

### Named Rules

**The Measured In Mono Rule.** Any number that was measured is set in Azeret Mono. Counts in running prose ("6 devices", "all 9 games") stay in Archivo.

**The Count Holds Its Noun Rule.** A count and its noun ("6 devices", "of 30 games") are joined by a no-break space (U+00A0), so a line never ends between them.

**The Size Is Hierarchy Rule.** Rank comes from size and weight alone. No eyebrows, kickers, all caps labels or letter-spaced captions; every label is sentence case.

## Layout

The top screen is a fixed 960 x 540 dp canvas: an 84 dp navigation rail on the left, then a main column with 24 dp side padding and 14 dp top padding. The main column stacks a 34 dp title row (console switcher, GPU group, data status), the player tabs, a content band, and a 36 dp face-button legend pinned to the bottom edge. In the content band, the splits list takes the flexible width and the readout sits in a fixed column of about 286 dp on the right, separated by a seam and 20 dp gaps. That gives the two thirds and one third split. The game screen narrows the readout column to 236 dp so the driver table has room for its measures.

The top screen runs immersive: the system bars are hidden and a swipe from the edge shows them, so the 960 x 540 dp canvas is the whole display.

The app's results screens:

- **Consoles:** the title row ("Results", the GPU line, the Sample tag, "Change device"), then a 250 dp console list with a seam on its right and the focused console's players on the right. Console rows are 34 dp: the name in body at 600 (700 for the selected console) and the player count or the one player's name in a muted caption. Player rows have 14 dp above and below: the name in title with its type tag, the recommended driver and device count in soft body under it, and the best driver's gain in large delta on the right. A "Compare players by game" row follows the last player, and a muted note on missing players ends the list, at most 460 dp wide.
- **Player:** the title row with the console switcher, the player tabs 6 dp below, then a 14 dp gap to the content band: a muted meta line ("Splits against stock · Vulkan · 30 games · 7 devices") over the split rows, and the readout column on the right.
- **Game:** a 24 dp breadcrumb row ("Switch · Eden Duo · Adreno 740") with the Sample tag at its right, the game name as a headline (two lines at most) with a tonal "Compare players" button at its right when other players have the game, a muted meta line, then the driver table and the 236 dp readout column.
- **Games to compare:** the breadcrumb row ("Switch · Adreno 740"), the headline "Compare players by game", then one row per game, 42 dp or taller: the title in splitName, and at the right in muted label text who leads it ("3 players · Asterwake leads at 35.1 fps"). Games several players have come first. The rest follow under the muted label "Only one player so far".
- **Comparison:** the game screen's header with the meta line "Average fps with each player's best driver", then a table of players and a 286 dp column behind a seam. A row holds the player's name with its type tag over its driver and device count, the 1% low (64 dp) and the average fps in largeDelta (88 dp). The leader's fps is gold. A player without a rank keeps its place at the end with its numbers muted. The column is the selected player's fastest run: its fps at readout size in chalk, the driver, then its measurements and settings as a muted 112 dp label beside each value.
- **Device:** no title row. "Which Thor is this?" is the screen's headline and title, then a soft sentence and one 360 dp choice card per GPU group, the current one focused and checked. The column is at most 520 dp wide.
- **Data:** the "Data" title row, then 48 dp down a column at most 520 dp wide in three groups 12 dp apart: when the results were built (title) and last checked (soft body) with "Check now" as the primary button; the license line and the data page link; and, in debug builds only, a Sample or Live segmented control.

The bottom screen is 620 x 540 dp with 16 dp top and 20 to 22 dp side padding. It holds the focused driver's heading and delta graph over a numbered game list, or the live split timer while recording, with a 36 to 40 dp status line pinned to the bottom. On the results screens that line is a 36 dp footer that counts the games below the fold and says how to open one from where you are: "touch a game or press Y to pick one" under a player, "press A to open the highlighted game" during a pick, and "touch a game to open it" under a game. With no driver focused, the bottom screen shows when the results were built and points to the players, centered.

At large font sizes (130%) nothing is cut off: a split row's caption flows to a second line, the game table's headers take two lines, and the readout column scrolls. A number too wide for its space, such as a lead past 100% in one game, steps down in size until it fits: the readout's 60 sp number and the game table's lead both do.

Row heights set the rhythm: 42 dp for top-screen split rows, 48 for live splits and website splits, 50 for form rows in setup, 34 for compact game and console lists, 68 for choice cards. Spacing steps are 4, 8, 12, 20, 24 and 48.

The website is a single column at a 1200px max width with clamp(16px, 4vw, 40px) side padding. The readout and the splits list wrap in a row-reversed flex, so the readout comes first on a phone and sits to the right of the splits on desktop, as in the app. Sections are 48px apart. Wide tables scroll sideways inside their own container on small screens.

### Named Rules

**The Answer Owns The Right Third Rule.** On a results screen, the recommendation and its readout number live in the right column, and nothing else competes with it there.

**The Flow Not Truncate Rule.** When a row runs out of width, its caption moves to a second line rather than being cut short. A driver name may end in an ellipsis; a device count never does.

## Elevation & Depth

Flat. There are no shadows anywhere. Depth comes from three tonal steps (rail-black below, timer-black ground, panel above) and from hairline seams. The only ring drawn outside an element is the focus ring around a primary button, and that is a state, not elevation. The recording status pill over the game screen uses an 88% timer-black fill so it reads over any game, still without a shadow.

### Named Rules

**The Seams Not Shadows Rule.** Separate things with a 1 dp seam or a tonal step. If something seems to need a shadow, it probably needs a seam.

## Shapes

Small radii that grow with the size of the hit area. Tags and flags use 4 dp corners, the focused row uses 6, tonal buttons, chips and segmented controls use 8, choice cards use 10. Primary and outline buttons are full pills (44 dp tall, 22 dp radius), as is the recording status pill. The nav rail indicator is a 56 x 32 pill. Face-button glyphs are circles (18 dp, 1.5 dp stroke) for A, B, X and Y, and 5 dp rounded rectangles for shoulder and Start buttons.

Icons are drawn line icons at 2 to 2.6 stroke. Delta arrows are solid triangles in a 12 unit box, drawn at 10 or 11 dp.

## Components

### Buttons

- **Shape:** full pill for primary and outline (44 dp tall); 8 dp corners for tonal (32 dp tall).
- **Primary:** chalk fill, timer black text, Archivo 700 at 15. One per screen, placed at the bottom of the right column.
- **Focus:** a 2 dp timer-black gap and then a 2 dp focus-blue ring outside the pill. In Compose, draw the ring with a border on an outset shape, not a shadow.
- **Disabled:** seam fill and disabled-text, with a sentence that says what it is waiting for ("Ready when it's cool").
- **Outline:** transparent with a 1 dp outline stroke and chalk text, for the second action. In the app it reserves the same focus ring and gap as the primary: "Check again" beside a readiness button, "Start a typed session", and "It crashed" under "Record it again".
- **Tonal:** panel fill, 1 dp strong seam outline, 13 at weight 600. Used for small actions like "Change device" and "Release page". It can carry a 13 dp trailing icon, 6 dp after the label; "Release page" takes the external link icon. Focused, it swaps to the focus fill and a 2 dp focus-blue border.
- **App primary:** the button reserves the ring and gap around itself at all times, so focus never moves the layout. A screen whose only job is one action (a status screen, the data screen) puts focus on it when it opens.

### Segmented controls and chips

- **Segmented:** a 1 dp strong seam outline with 8 dp corners. The selected segment takes a strong seam fill and weight 700; others are transparent in muted text. Selection is neutral, never blue. In the app each segment is 32 dp tall with 14 dp side padding and 13 text; a focused segment takes the focus fill and 2 dp border inside its own 8 dp corners. The app uses it for Sample or Live on the data screen.
- **Driver chips:** 32 dp tall, 8 dp corners. Selected: chip fill, strong seam outline, check icon. Focused: focus fill with a 2 dp focus-blue border. Add: dashed outline with a plus icon in muted text.

### Split row (signature)

- Unboxed: transparent background with a 1 dp seam below. Driver name in split-name on the left with its device count in muted caption; delta on the right in mono 700 with a triangle and sign, colored by the signal rules.
- **Focused:** focus fill, 2 dp focus-blue border, 6 dp corners; metadata lifts to text-on-focus.
- **Stock:** "reference run" in muted, 0.0% in chalk with no arrow.
- **Not ranked:** the whole row in muted, with the reason in the caption ("needs 1 more device", "built for Adreno 8xx").
- **Glitch flag:** inline after the name: glitch-orange text and 1 dp border, 4 dp corners, warning triangle icon, 11 to 12 at weight 600. In the app: 11 at weight 600 with an 11 dp icon 4 dp before the words, padding 1 by 6 dp.
- **App frame:** one split row frame draws every list row in the app: split rows, console rows, player rows on the consoles screen, game table rows and the driver panel's game list. 12 dp side padding; the 2 dp focus border draws inside that padding, so the content stays put when focus lands, and the seam below is hidden while the row is focused.
- **App layout:** a split row is at least 42 dp tall. The name, the glitch flag and the caption sit in a flowing row, so a flagged row or a large font puts the caption on its own second line ("4 devices · maintainer-tested") instead of cutting it. The caption joins the device count (or "reference run"), "maintainer-tested" and "unverified" with middle dots. The delta sits 12 dp to the right of the text.
- **App not ranked:** the name drops to weight 400 in muted, the delta is muted at weight 500 with no triangle, and a driver with no delta reads "n/a" in muted mono at weight 500.
- **Game table (app):** the game screen's split rows grow columns: driver 40%, then average fps, 1% low and stutters per minute at 14% each in number style, right aligned, and the lead at 18%. Headers are muted captions over a seam and may take two lines. Every driver carries its device count under its name, and a driver that breaks the game shows the glitch flag there.

### Delta text

The lead over stock in mono 700 at 15 (22 for the large delta on the consoles screen), with a 10 dp solid triangle 5 dp before it. Gold for the best driver in scope, green ahead, red behind, chalk for even with no triangle. On a not ranked row the delta is muted at weight 500 and drops the triangle: without a color it has nothing to say about direction.

### Timer readout (signature)

A title line "Use [driver]", the readout number in gold under it, one soft-text sentence on what backs it, then a seam and the next best driver with its green delta. A "How these scores work" link sits at the bottom of the column.

The app's readout column, 286 dp on the player screen and 236 dp on the game screen, has a seam on its left and 20 dp inside it:

- "Use [driver]" in title, then the number at readout size 10 dp below, gold when it is the best driver's lead and chalk for stock. The mono decimal point is pulled in with -0.44 em of letter spacing on the point alone, the app's equal of the site's -0.2 em margins. When the answer changes, the number settles over 300 ms: it fades up from 40% and rises the last 10 dp, easing out.
- The soft sentence in body, then "Get it from [repository]" as a text link.
- A seam 16 dp down, then "Next best: [driver], [delta]" as one muted 13 sentence that wraps as text does, its delta in mono 700 with an inline triangle. The runner-up's glitch flag sits under it.
- "How these scores work" is pinned at the foot of the column. Everything above it scrolls when a large font runs it long, and a 28 dp fade to the ground covers the bottom edge while more lies below, so the column never ends mid-line without a sign.

### Live split timer (signature, bottom screen during a session)

Finished drivers as split rows with their mono fps detail ("26.7 fps · low 18.8"), a crashed run as "Crashed" with the glitch flag, the driver now running as the focused blue split, and the drivers still to come with "after that" in muted. On the bottom screen each run is a 48 dp row. With one display the same list sits in the right column of the top screen, where the run now is focus-blue text instead of a focused split. Under the runs, a 36 dp status line with a top seam gives the driver count and the temperatures, with only the numbers in mono.

During a recorded run's search, warm-up and capture, the bottom screen shows the live panel instead. "[game] · [player]" in title sits over a seam with "target [n] fps" muted at its end. The runs follow as above, the current one reading "warming up" and then "[n] fps so far". Under them, 24 dp down, the clock in the live timer style, centered and chalk, with its colon and point pulled in as the readout pulls in its point; the warm-up counts down from 0:30.0 and the capture counts up to 1:00.0, in tenths. One sentence of guidance follows in soft body, and the status line adds "warming up" or "warm-up done" after the driver count. The panel is display only and hides while Muninn's activity is started. It draws as an overlay, which Android holds to 80% opacity so touches reach the app under it: a dual-screen game stays playable through it.

Before the first run, the bottom screen lists what to check: whether the player is installed (with its version), and the battery level and temperature. Under them, "Pick a spot you can get back to" and a sentence on why.

### Run bar (app, over the game)

A pill on the top screen while a recorded run is armed or going. It opens at the top left, 12 dp from both edges and measured from the display's edge, so it stays put when a game shows or hides the status bar. The owner can drag it anywhere, and Muninn opens it there for that player next time. 44 dp tall, 88% timer black with a 1 dp strong seam, 20 dp in at the start. It holds a label in 13 at weight 700 (240 dp at most; the clock and the button get their width first, and the label ends in an ellipsis), the clock in mono 700 at 15 in whole seconds, and one 32 dp pill button inset 6 dp. Armed, the label is the driver and the button "Start warm-up", chalk with timer black text. Warming up and recording, an 8 dp focus-blue dot leads, the label reads "Warming up" or "Recording [driver]", and an outlined "Stop" ends it. When the game can't be found or Shizuku doesn't answer, the label says so and the button is "Try again". The bar is touch only and never takes focus, so the game keeps the controller, and it hides while Muninn is on the top screen. A drag that starts on the button moves the bar without pressing it. When the bar grows at an edge, it moves in just enough to stay on screen, and goes back when it shrinks.

### Delta graph (signature)

One driver's lead over stock, game by game. A 1.5 dp muted stock line labeled "stock" in chalk Archivo 700; seam gridlines at 10% steps labeled in mono; a 2 dp green line with a 14% green fill down to the stock line (red below it); 3.5 dp points in green or red, 5 dp gold points where the driver is the best for that game. Games are numbered on the x axis in mono, matching the numbered list or table.

In the app the graph is drawn on a Canvas 172 dp tall, under a muted caption ("Lead over stock, game by game · gold where it's the best driver"). The 3.5 and 5 dp sizes are point radii. Axis labels use the graph label style in a 36 dp column on the left; x axis numbers are thinned so they stay at least 28 dp apart. The graph speaks a one-line summary to TalkBack in place of its drawing.

### Driver panel

One driver for one player: the driver name in panel heading with its source line ("K11MCH1/AdrenoToolsDrivers · release v26.1.0") in a muted caption under it, and a "Release page" tonal button with the external icon at the right. Then the delta graph, or a soft sentence where there is nothing to plot, then the player's games as a numbered list. Each game row is 34 dp with a seam above: the number in muted small data in a 20 dp column, the name in body (one line, with an ellipsis), the delta on the right, "n/a" in muted mono where there is none.

The panel is the bottom screen when the top screen has a driver focused. On one display it opens as its own top-screen screen, with a 24 dp breadcrumb row ("Switch · Eden Duo · Adreno 740") and the Sample tag above it, and the first game takes focus.

### Bottom screen

The second display follows the top screen. It shows the driver panel for the driver focused on top, and changes as focus moves. The game open on the top screen is marked in the list in focus blue at weight 700 and kept in view. While the player picks a game with Y, the picked row draws focused, the D-pad moves it and A opens it, and the list keeps the pick in view. A 36 dp footer with a top seam counts the games below the fold. Touching a game opens it on the top screen.

### Status screen

What a results screen shows in place of results: loading, a failure with its way out, or no results yet. It sits under the Results title row, 48 dp down, at most 520 dp wide: a headline ("Couldn't reach the results"), one soft body sentence, and a primary button ("Try again" or "Get the update") when there is something to do, which takes focus. It is announced politely to TalkBack.

### Focus and selection (app)

- **Controls take focus in touch mode.** The Thor starts in touch mode, where Compose's clickable can't take focus, so every Muninn control can always hold focus and presses on A, the D-pad center, Enter or a tap. No control draws a ripple; the blue focus treatment is the only pressed or current state.
- **Focus fades.** Focus fill and border fade in and out over 120 ms.
- **One selection across both screens.** While the bottom screen's game picker holds the D-pad, the top screen keeps its focus but draws it at rest, so only one place on the two screens looks selected.
- **Focus lands on the answer.** A screen puts focus where the answer is: the current console on the consoles screen, the focused driver (or the first split) on the player and game screens, the current card on the device screen.

### Navigation

- **Rail (app):** 84 dp, rail-black with a seam on the right. Muninn wordmark at the top, then Results, Record and Data as 22 dp line icons over 12 dp labels. Record's icon is a ring around a dot. Active: focus-fill pill indicator, focus-blue icon, chalk label at 700. Inactive: muted at 400. Focus draws the focus fill and 2 dp border on the 56 x 32 indicator pill. Moving into the rail from the screen lands on the current destination, wherever focus left from. Under Data, Ko-fi opens the maintainer's Ko-fi page in the browser. Its icon is Ko-fi's solid cup from Simple Icons in the same muted tint, never Ko-fi's own blue and red, which mean focus and behind stock here. As a link, it never takes the indicator.
- **Title row (app):** 34 dp at the top of the main column. The screen title in screen title style, then a muted 13 context line (the GPU group, "Adreno 740 · Thor Base, Pro, Max") on the same baseline, and at the right the Sample tag and any action, such as "Change device". When the cached results are older than this version of Muninn can read, "Get the update" joins them on the results and player screens, linking to Muninn's releases on GitHub. On the player screen the title is the console switcher: the console name with a 16 dp chevron, a control that goes back to the consoles list. It shifts left by its 6 dp padding so its words, not its focus frame, line up with the column, and focus draws the fill and border with 6 dp corners.
- **Player tabs:** 15 at 700 for the active tab with a 3 dp focus-blue underline; inactive tabs in muted at 600. The player type ("Emulator", "Native port") follows each tab label in 11 muted. In the app the type is a bare type label at weight 500, without the tag's outline. Tabs sit 4 dp apart over a seam with 8 dp above, 9 below and 14 at the sides; a focused tab takes the focus fill and border with 6 dp corners. L1 and R1 move between players, and a tap or A picks one. When the players don't fit, the row scrolls sideways and keeps the current tab in view.
- **Website header:** wordmark, three text links, and the GPU group switch (see Website components).

### Face-button legend

A 36 dp strip with a top seam along the bottom of the top screen. Each hint is a key cap glyph in a 1.5 dp muted stroke with a chalk letter, followed by the action in 12 muted text, 18 dp apart. It lists only the actions live on the current screen: "A Release page" only while a driver row has focus, and only "A Open game" and "B Cancel" while the bottom screen picks a game.

In the app the label sits 6 dp after its cap. A shoulder pair shares one hint, its caps 4 dp apart ("L1 R1 Player"). The Back hint names where it goes when that is not obvious ("Back to Eden Duo").

### Choice cards

68 dp tall, 10 dp corners, a 16 bold name over a 13 muted description. Unfocused: panel fill with a 1 dp strong seam border. Focused: focus fill with a 2 dp focus-blue border. Used for the per-run glitch report, in a 2 by 2 grid under "How did it look?", and for the device screen's GPU groups, 360 dp wide. The chosen card carries a 20 dp check icon at its right. The card grows past 68 dp when its text needs it, with 8 dp above and below.

### Setup rows (app)

The new session screen is a list of rows over seams, each at least 50 dp tall. Player and game are split row frames: the label in muted body on the left, the choice on the right in split name, or "Choose" in muted while empty. A press opens a picker in place of the form, and closing it puts focus back on the row that opened it. While nothing is typed, the game picker starts with the owner's games in the player under "Your games" in muted label: the games it has started, newest first, or for Cemu the games in its library. The rest follow under "All games". Focus starts on the first of the owner's games, so Up reaches the search field. If the player's list arrives after the picker opens, focus moves to it only from the empty search field. Typing searches every game and hides the group. A player that keeps no list, or whose list Muninn can't read, shows the search alone. A row with its own control (renderer, target frame rate, performance mode, fan) puts a segmented control at its right, and the control drops under its label when the two don't fit. Performance mode and fan show the value Muninn read from the Thor in split name in place of the control ("Custom · 55%"). They keep the control only when Muninn couldn't read the value. The clock caps row comes next: the tuning app's profile, or the caps themselves ("CPU 2.02, 2.80, 2.59 GHz · GPU 550 MHz"), with notes under it in muted caption and a tonal "Use ClusterTune" button while ClusterTune hasn't let Muninn in. "Couldn't read" stays muted, like "Choose". The drivers row puts its chips in a flowing row under its label, stock first and chosen from the start, with Add driver last. Adding a driver is two steps: the source, then its release.

The player list ends with "Other app", with "Not in this list" at its right. It opens the installed apps that can load a driver and that the catalog lacks. Each app has its package name at the right in caption, which moves under the name when the two don't fit. A muted label under the list says what it holds, and an "Ask on GitHub" text link follows. With no app to list, that note is soft body text and focus goes to the link. The console comes after the app. Back goes from the consoles to the apps, then to the players.

The right column is the run order: the drivers in the order chosen, "About 6 minutes, cooldowns included.", a soft label saying Muninn reads the Thor's settings at the start and before each run once it has read any, then the first thing still missing ("Choose the fan setting.") over Start session, which stays disabled until nothing is.

### Text fields (app)

44 dp tall with 8 dp corners and 12 dp side padding. At rest, the panel fill and a 1 dp strong seam; focused, the focus fill and a 2 dp focus-blue border, with a focus-blue cursor and selection. A number field is 168 dp wide with its label above in muted 13 and the value in number style. The label names the field, so the box carries no placeholder. The target frame rate's Other field is 88 dp and sits in its row. The game search field uses body text with a muted placeholder ("Search games"). A problem with what was typed shows as one sentence under the fields.

### Switch steps (app)

How to change the driver in this player, from the catalog: a title ("Switch Eden Duo to the stock driver"), the steps numbered in a 20 dp muted column with body text, and "Steps for Eden Duo 1.4.1." in a muted caption. For stock, one sentence above the steps says which entry to choose. The run list sits at the foot of the column.

The right column waits for the Thor to cool to within one degree of where the session started. It shows the battery temperature at readout size in chalk, one sentence on what it is waiting for, the primary button disabled as "Ready when it's cool", and a "Skip the wait" text link under it. Focus goes to the button when it can start, and to the link while it can't.

When a setting Muninn read at Start has moved, the right column holds the run instead, here and while a recorded run waits: "Set the Thor back" in title, one body sentence per change ("Performance mode is Standard now. This session runs in High performance."), a soft label saying the run starts once they match, and "Check again" as the primary button with focus. Muninn reads again every 5 seconds and brings the cooldown back on its own once everything matches. A value is joined to its unit, or to the word before it, by a no-break space, so "55%" never sits alone on a line.

Under the right column's button on the switch and numbers screens, a "Discard session" text link throws the session away. Its first press turns it into "Press again to discard", and any other step clears that. Until two drivers have run, Select does the same and the legend names it; after that, Select ends the session on the switch screen.

### Session summary (app)

When the last run is in, a table of every run in the game table's frame: driver 32%, average fps and 1% low at 12% each, how it looked at 24% (the glitch flag wraps to two lines there instead of cutting), and the lead at 20%. Each row is a button that reopens its run to change the answer. The right column is a readout: "[driver] was fastest", the lead in gold (chalk when stock was fastest), and where the session counts, or what it waits for when the catalog lacks its app. Submit session sits at its foot with focus, and a Discard text link under it asks once more ("Press again to discard").

The notes sit under the table in muted label, at most 460 dp wide: how typed sessions are weighed, what Muninn sends, and what it posts on GitHub about an app the catalog lacks. They end in a "What Muninn sends" text link to the README. The D-pad scrolls to a link but not to plain text, so the link also brings the notes into view.

### Your sessions (app)

The Record screen lists sent sessions as rows: the game in split name, then the player and the local date and time in a muted caption, then the status as one sentence ("Sent. Checked within the hour."). A session that couldn't go says why and carries a Discard text link. While sessions wait, a tonal "Send now" button sits beside the heading.

### Text link

An underlined link in soft text at 13: the method, a repository, the data page. In the app it has 6 dp of side padding and shifts left by that much, so its words line up with the text above it and only its focus frame overhangs. Focus draws the fill and border with 4 dp corners.

### Player type tag

"Emulator" or "Native port" in 11 to 12 muted text at weight 500 to 600, inside a 1 dp strong seam outline with 4 dp corners, after the player name. The app sets it at 11 and weight 600 with 1 by 6 dp padding, on the consoles screen's player rows. A player the catalog doesn't know gets no tag. The player tabs use the bare type label instead (see Navigation).

### Data status tag

"Sample data" in 11 muted text inside a 1 dp dashed outline with 6 dp corners, at the right of the title row. The dashed stroke marks data that is not live. The app sets it at 11 and weight 600 with 3 by 8 dp padding and 3 dp dashes. Where a screen has no title row (the game screen, the top-screen game list), it sits at the right of the breadcrumb row. On the website the same tag (12px, 1px dashed outline stroke, 6px corners) appears only on sample builds.

### Website components

The site carries the app's components into a browser: links and native inputs replace focus traversal, and every switch works without client JavaScript.

- **GPU group switch:** links styled as a segmented control in the header. A 1px strong seam outline with 8px corners and strong seam dividers between segments, 34px tall, 13px text. The current group carries `aria-current="page"` and takes the neutral strong seam fill, chalk text at weight 700; others are muted and lift to chalk on hover. The focus outline sits inside the segment.
- **By-game table:** a numbered list of games as a table under a 22px section head and a muted caption. Each row leads with the game number in muted mono and the game name as a link in text color with a strong seam underline. The Best column leads with the best driver's gold delta, then its short name; a column per ranked driver follows, right aligned. A missing value is "n/a" in muted mono at 13. A flagged cell shows "Breaks" with the warning icon in glitch orange, without the flag's border so the column stays quiet. Rows sit on 1px seams. Past the first 6 games, the rest hide behind a "Show all [n] games" checkbox drawn as a web tonal button (panel fill, 1px strong seam, 34px, 13 at weight 600; the border lifts to outline on hover) that flips to "Show the first 6".
- **Table scroll:** the table scrolls sideways inside its own focusable box. With two or more driver columns it takes a minimum width (480px plus 110px per driver) and a muted "Swipe the table sideways" hint shows below 900px; with one driver column it fits a phone and shows no hint.
- **Driver graph switch:** a row of radio chips above the delta graph, 34px tall with 8px corners, 13 at weight 600. Unselected: transparent with a 1px strong seam border and soft text; hover lifts to chalk and an outline border. Selected: a 2px text color border on panel fill, chalk text at weight 700. CSS sibling selectors show one SVG graph per driver; the page ships no script. Focus draws the blue ring around the chip.
- **Web split row:** 48px minimum, unboxed on 1px seams. After the name, a muted 13 detail line joins the device count (or "reference run"), "unverified" and "maintainer-tested" with middle dots, and ends with a blue "release page" link. A glitch flag sits inline after the name. A row with no delta shows "n/a" in muted mono.
- **Web readout:** "Use [driver]" at title-web, then the number at 64 (88 from 900px) with no triangle; the number is gold for a recommended driver and chalk for stock. The mono decimal point is pulled in by -0.2em on each side so it does not take a whole cell. Under it, the soft sentence, a "Get it from [repository]" link, then a seam and a "Next best" row: a 12 muted label over the driver name, its glitch flag when it has one, and its delta on the right. The column ends there: the header's "How scores work" sits in the same view and the closing note links the method again, so the web readout leaves out the app's method link.
- **Games to compare (web):** one link per game on 1px seams, at most 820px wide. The title is 15 at weight 700, and who leads it sits at the right in muted 13, or under the title when a phone has no room. Games several players have come first; the rest follow under an 18px "Only one player so far" heading.
- **Comparison row (web):** the player's name at 16 as a link to its own page for the game, with its type tag and any glitch flag, over its driver and devices in soft 14 and its 1% low and stutters at 12. The average fps sits at the right as a Large Delta: gold for the leader, muted without a rank. Below it, or in a 440px right column from 900px, a native disclosure reads "Top run 37.2 fps with [driver]" behind a drawn chevron. Every one starts closed so the players stay close enough to compare. Open, it lists the driver's repository link, then the run's measurements and settings as muted labels in a 136px column beside their values, and the date it was recorded.

## Do's and Don'ts

### Do:

- **Do** put every measured value in Azeret Mono, with deltas at weight 700.
- **Do** draw a solid triangle and a sign (+ or U+2212 minus) with every green or red delta.
- **Do** give every focusable control the blue focus treatment: focus fill plus a 2 dp focus-blue border on rows, chips and cards, and a 2 dp ring with a 2 dp gap on pill buttons.
- **Do** show the face-button legend along the bottom of the top screen, listing only the live actions.
- **Do** keep split rows unboxed, separated by 1 dp seams; only the focused row gets a fill and border.
- **Do** pair every glitch-orange mark with the warning triangle icon and words.
- **Do** keep the primary button chalk white with timer black text.
- **Do** keep one selection across both screens: while the bottom screen holds the D-pad, the top screen's focus draws at rest.
- **Do** join a count and its noun with a no-break space.
- **Do** let a row's caption flow to a second line rather than cut it short.

### Don't:

- **Don't** use gold for anything except the best or recommended driver.
- **Don't** use blue for primary buttons, selection or decoration. Selected segments use a neutral fill.
- **Don't** add shadows. Use a seam or a tonal step.
- **Don't** put results in cards or draw progress bars for scores.
- **Don't** use uppercase labels, eyebrows or kickers above titles.
- **Don't** map behind-red to the Material error role or use it for errors.
- **Don't** draw ripples on app controls. The blue focus treatment is the state Muninn shows.
