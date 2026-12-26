package io.github.theprismsystem.muninn.results

import io.github.theprismsystem.muninn.data.PlayerKind

// The views the screens draw, named as in site/src/lib/view.ts. The app navigates by ids,
// so these carry no hrefs, link previews or group links.

/** A player under a console on the consoles screen. */
data class PlayerRow(
    val player: String,
    val name: String,
    val kind: PlayerKind?,
    val line: String,
    val delta: Delta?,
    /** The delta is the recommended driver's lead, so it takes gold. */
    val best: Boolean,
)

data class ConsoleSection(
    val console: String,
    val name: String,
    /** "2 players", or the one player's name. */
    val summary: String,
    val players: List<PlayerRow>,
)

data class Source(
    val repository: String,
    val url: String,
)

/** The next driver down, with its glitch flag, which says why it isn't the answer. */
data class RunnerUp(
    val label: String,
    val delta: Delta,
    val flag: String?,
)

data class Readout(
    val title: String,
    val delta: Delta?,
    /** The delta is a driver's lead, so it takes gold. */
    val best: Boolean,
    val sentence: String,
    val source: Source?,
    val runnerUp: RunnerUp?,
)

data class SplitRow(
    val driver: String,
    val label: String,
    val devices: Int,
    val delta: Delta,
    val best: Boolean,
    val stock: Boolean,
    val maintainerTested: Boolean,
    val unverified: Boolean,
    val flag: String?,
    val releaseUrl: String?,
)

/** A driver that is listed but not ranked, with why; its delta, if any, is drawn muted. */
data class UnrankedRow(
    val driver: String,
    val label: String,
    val caption: String,
    val delta: Delta?,
    /** Its glitch flag, as a ranked driver's row shows it. */
    val flag: String?,
)

data class Column(
    val driver: String,
    val short: String,
    val label: String,
)

data class GameCell(
    val driver: String,
    val delta: Delta?,
    val flagged: Boolean,
    val best: Boolean,
)

data class GameRow(
    val number: Int,
    val game: String,
    val title: String,
    /** The best driver's short name, "Stock", or "Not ranked yet". */
    val best: String,
    val cells: List<GameCell>,
)

data class GraphSeries(
    val driver: String,
    val label: String,
    val short: String,
    val points: List<GraphPoint>,
)

/** A player tab on a player screen: the console's players in this GPU group. */
data class Tab(
    val player: String,
    val name: String,
    val kind: PlayerKind?,
    val current: Boolean,
)

data class PlayerView(
    val console: String,
    val consoleName: String,
    val gpu: String,
    val groupLabel: String,
    val player: String,
    val name: String,
    val kind: PlayerKind?,
    val tabs: List<Tab>,
    val meta: String,
    val splits: List<SplitRow>,
    val unranked: List<UnrankedRow>,
    val readout: Readout,
    val columns: List<Column>,
    val games: List<GameRow>,
    val graphs: List<GraphSeries>,
    /** The graph shown first: the recommendation when it has one, else the first column. */
    val selected: String?,
    val devices: Int,
    val updated: String,
)

data class GameDriverRow(
    val driver: String,
    val label: String,
    val devices: Int,
    val delta: Delta,
    val best: Boolean,
    val stock: Boolean,
    val flagged: Boolean,
    val maintainerTested: Boolean,
    val unverified: Boolean,
    val minorGlitches: String?,
    val averageFps: String,
    val onePercentLowFps: String,
    val stuttersPerMinute: String,
    val releaseUrl: String?,
)

data class GameView(
    val game: String,
    val title: String,
    val breadcrumb: String,
    val meta: String,
    val rows: List<GameDriverRow>,
    val unranked: List<UnrankedRow>,
    val readout: Readout,
    val updated: String,
)
