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
rounded:
  tag: "4px"
  row: "6px"
  control: "8px"
  choice: "10px"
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
- **Focus Blue** (focus-blue): where you are. The focus border on rows, chips and choice cards, the ring around a focused primary button, the active tab underline, the nav rail's active icon, and the current split during recording. On the website it is also the link color.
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

**The Gold Is Earned Rule.** Gold marks the best driver for the scope shown (the player, or one game) and never decorates a heading, button or icon.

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

### Named Rules

**The Measured In Mono Rule.** Any number that was measured is set in Azeret Mono. Counts in running prose ("6 devices", "all 9 games") stay in Archivo.

**The Size Is Hierarchy Rule.** Rank comes from size and weight alone. No eyebrows, kickers, all caps labels or letter-spaced captions; every label is sentence case.

## Layout

The top screen is a fixed 960 x 540 dp canvas: an 84 dp navigation rail on the left, then a main column with 24 dp side padding and 14 dp top padding. The main column stacks a 34 dp title row (console switcher, GPU group, data status), the player tabs, a content band, and a 36 dp face-button legend pinned to the bottom edge. In the content band, the splits list takes the flexible width and the readout sits in a fixed column of about 286 dp on the right, separated by a seam and 20 dp gaps. That gives the two thirds and one third split.

The bottom screen is 620 x 540 dp with 16 dp top and 20 to 22 dp side padding. It holds the focused driver's heading and delta graph over a numbered game list, or the live split timer while recording, with a 36 to 40 dp status line pinned to the bottom.

Row heights set the rhythm: 42 dp for top-screen split rows, 48 for live splits and website splits, 50 for form rows in setup, 34 for compact game and console lists, 68 for choice cards. Spacing steps are 4, 8, 12, 20, 24 and 48.

The website is a single column at a 1200px max width with clamp(16px, 4vw, 40px) side padding. The readout and the splits list wrap in a row-reversed flex, so the readout comes first on a phone and sits to the right of the splits on desktop, as in the app. Sections are 48px apart. Wide tables scroll sideways inside their own container on small screens.

### Named Rules

**The Answer Owns The Right Third Rule.** On a results screen, the recommendation and its readout number live in the right column, and nothing else competes with it there.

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
- **Outline:** transparent with a 1 dp outline stroke and chalk text, for the second action.
- **Tonal:** panel fill, 1 dp strong seam outline, 13 at weight 600. Used for small actions like "Change device" and "Release page".

### Segmented controls and chips

- **Segmented:** a 1 dp strong seam outline with 8 dp corners. The selected segment takes a strong seam fill and weight 700; others are transparent in muted text. Selection is neutral, never blue.
- **Driver chips:** 32 dp tall, 8 dp corners. Selected: chip fill, strong seam outline, check icon. Focused: focus fill with a 2 dp focus-blue border. Add: dashed outline with a plus icon in muted text.

### Split row (signature)

- Unboxed: transparent background with a 1 dp seam below. Driver name in split-name on the left with its device count in muted caption; delta on the right in mono 700 with a triangle and sign, colored by the signal rules.
- **Focused:** focus fill, 2 dp focus-blue border, 6 dp corners; metadata lifts to text-on-focus.
- **Stock:** "reference run" in muted, 0.0% in chalk with no arrow.
- **Not ranked:** the whole row in muted, with the reason in the caption ("needs 1 more device", "built for Adreno 8xx").
- **Glitch flag:** inline after the name: glitch-orange text and 1 dp border, 4 dp corners, warning triangle icon, 11 to 12 at weight 600.

### Timer readout (signature)

A title line "Use [driver]", the readout number in gold under it, one soft-text sentence on what backs it, then a seam and the next best driver with its green delta. A "How these scores work" link sits at the bottom of the column.

### Live split timer (signature, bottom screen while recording)

Finished drivers as split rows with mono fps detail and their deltas, stock marked "reference", the driver now running as the focused blue split showing "fps so far". Under them, the run time in the live timer style, centered, then one sentence of guidance and a status line with the driver count and temperatures in mono.

### Delta graph (signature)

One driver's lead over stock, game by game. A 1.5 dp muted stock line labeled "stock" in chalk Archivo 700; seam gridlines at 10% steps labeled in mono; a 2 dp green line with a 14% green fill down to the stock line (red below it); 3.5 dp points in green or red, 5 dp gold points where the driver is the best for that game. Games are numbered on the x axis in mono, matching the numbered list or table.

### Navigation

- **Rail (app):** 84 dp, rail-black with a seam on the right. Muninn wordmark at the top, then Results, Record and Data as 22 dp line icons over 12 dp labels. Active: focus-fill pill indicator, focus-blue icon, chalk label at 700. Inactive: muted.
- **Player tabs:** 15 at 700 for the active tab with a 3 dp focus-blue underline; inactive tabs in muted at 600. The player type ("Emulator", "Native port") follows each tab label in 11 muted.
- **Website header:** wordmark, three text links, and the GPU group switch (see Website components).

### Face-button legend

A 36 dp strip with a top seam along the bottom of the top screen. Each hint is a key cap glyph in a 1.5 dp muted stroke with a chalk letter, followed by the action in 12 muted text, 18 dp apart. It lists only the actions live on the current screen.

### Choice cards

68 dp tall, 10 dp corners, a 16 bold name over a 13 muted description. Unfocused: panel fill with a 1 dp strong seam border. Focused: focus fill with a 2 dp focus-blue border. Used for the per-run glitch report.

### Player type tag

"Emulator" or "Native port" in 11 to 12 muted text at weight 500 to 600, inside a 1 dp strong seam outline with 4 dp corners, after the player name.

### Data status tag

"Sample data" in 11 muted text inside a 1 dp dashed outline with 6 dp corners, at the right of the title row. The dashed stroke marks data that is not live. On the website the same tag (12px, 1px dashed outline stroke, 6px corners) appears only on sample builds.

### Website components

The site carries the app's components into a browser: links and native inputs replace focus traversal, and every switch works without client JavaScript.

- **GPU group switch:** links styled as a segmented control in the header. A 1px strong seam outline with 8px corners and strong seam dividers between segments, 34px tall, 13px text. The current group carries `aria-current="page"` and takes the neutral strong seam fill, chalk text at weight 700; others are muted and lift to chalk on hover. The focus outline sits inside the segment.
- **By-game table:** a numbered list of games as a table under a 22px section head and a muted caption. Each row leads with the game number in muted mono and the game name as a link in text color with a strong seam underline. The Best column leads with the best driver's gold delta, then its short name; a column per ranked driver follows, right aligned. A missing value is "n/a" in muted mono at 13. A flagged cell shows "Breaks" with the warning icon in glitch orange, without the flag's border so the column stays quiet. Rows sit on 1px seams. Past the first 6 games, the rest hide behind a "Show all [n] games" checkbox drawn as a web tonal button (panel fill, 1px strong seam, 34px, 13 at weight 600; the border lifts to outline on hover) that flips to "Show the first 6".
- **Table scroll:** the table scrolls sideways inside its own focusable box. With two or more driver columns it takes a minimum width (480px plus 110px per driver) and a muted "Swipe the table sideways" hint shows below 900px; with one driver column it fits a phone and shows no hint.
- **Driver graph switch:** a row of radio chips above the delta graph, 34px tall with 8px corners, 13 at weight 600. Unselected: transparent with a 1px strong seam border and soft text; hover lifts to chalk and an outline border. Selected: a 2px text color border on panel fill, chalk text at weight 700. CSS sibling selectors show one SVG graph per driver; the page ships no script. Focus draws the blue ring around the chip.
- **Web split row:** 48px minimum, unboxed on 1px seams. After the name, a muted 13 detail line joins the device count (or "reference run"), "unverified" and "maintainer-tested" with middle dots, and ends with a blue "release page" link. A glitch flag sits inline after the name. A row with no delta shows "n/a" in muted mono.
- **Web readout:** "Use [driver]" at title-web, then the number at 64 (88 from 900px) with no triangle; the number is gold for a recommended driver and chalk for stock. The mono decimal point is pulled in by -0.2em on each side so it does not take a whole cell. Under it, the soft sentence, a "Get it from [repository]" link, then a seam and a "Next best" row: a 12 muted label over the driver name, its glitch flag when it has one, and its delta on the right. The column ends there: the header's "How scores work" sits in the same view and the closing note links the method again, so the web readout leaves out the app's method link.

## Do's and Don'ts

### Do:

- **Do** put every measured value in Azeret Mono, with deltas at weight 700.
- **Do** draw a solid triangle and a sign (+ or U+2212 minus) with every green or red delta.
- **Do** give every focusable control the blue focus treatment: focus fill plus a 2 dp focus-blue border on rows, chips and cards, and a 2 dp ring with a 2 dp gap on pill buttons.
- **Do** show the face-button legend along the bottom of the top screen, listing only the live actions.
- **Do** keep split rows unboxed, separated by 1 dp seams; only the focused row gets a fill and border.
- **Do** pair every glitch-orange mark with the warning triangle icon and words.
- **Do** keep the primary button chalk white with timer black text.

### Don't:

- **Don't** use gold for anything except the best or recommended driver.
- **Don't** use blue for primary buttons, selection or decoration. Selected segments use a neutral fill.
- **Don't** add shadows. Use a seam or a tonal step.
- **Don't** put results in cards or draw progress bars for scores.
- **Don't** use uppercase labels, eyebrows or kickers above titles.
- **Don't** map behind-red to the Material error role or use it for errors.
