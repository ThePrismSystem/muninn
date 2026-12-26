package io.github.theprismsystem.muninn.ui.theme

import androidx.compose.ui.unit.dp

// DESIGN.md's spacing, radii and sizes, named once. Screens use these names, never literals.

object Space {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 20.dp
    val xl = 24.dp
    val section = 48.dp

    /** Between a delta's triangle and its number. */
    val triangleGap = 5.dp

    /** Between a key cap and its label in the legend. */
    val keyLabelGap = 6.dp

    /** Between hints in the legend. */
    val hintGap = 18.dp

    /** Between the title row and the tabs, and between a game's headline and its lines. */
    val titleGap = 6.dp

    /** Tab padding, as in the comp: 8 above, 9 below the label, 14 at the sides. */
    val tabTop = 8.dp
    val tabBottom = 9.dp
    val tabSide = 14.dp

    /** Above the readout's number and below it. */
    val readoutGap = 10.dp

    /** Above the next-best line's seam, and inside it. */
    val runnerUpGap = 16.dp

    /** Between a supporting line and the name above it. */
    val lineGap = 5.dp

    /** Above and below the content of a player row on the consoles screen. */
    val playerRowPadding = 14.dp

    /** Between the console list and its seam. */
    val consoleListEnd = 16.dp
}

object Radius {
    val tag = 4.dp
    val keyCap = 5.dp
    val row = 6.dp
    val control = 8.dp
    val choice = 10.dp
    val railIndicator = 16.dp
    val pill = 22.dp
}

object Size {
    val seam = 1.dp
    val focusBorder = 2.dp

    /** The gap between a primary button and its focus ring. */
    val focusGap = 2.dp
    val tabUnderline = 3.dp

    val railWidth = 84.dp
    val railTop = 18.dp
    val railGap = 18.dp
    val railIcon = 22.dp
    val railIndicatorWidth = 56.dp
    val railIndicatorHeight = 32.dp
    val railLabelGap = 4.dp

    val mainSide = 24.dp
    val mainTop = 14.dp
    val titleRow = 34.dp
    val legend = 36.dp
    val keyCap = 18.dp
    val keyCapStroke = 1.5.dp
    val keyCapPadding = 4.dp

    val splitRow = 42.dp
    val compactRow = 34.dp
    val choiceCard = 68.dp
    val cardPadding = 16.dp
    val segmentPadding = 14.dp
    val rowPadding = 12.dp

    val consoleList = 250.dp
    val readoutColumn = 286.dp
    val gameReadoutColumn = 236.dp

    /** The comparison's two measures, and the labels beside a top run's settings. */
    val lowColumn = 64.dp
    val stuttersColumn = 72.dp
    val averageColumn = 88.dp
    val factLabel = 112.dp
    val buttonIcon = 13.dp
    val fade = 28.dp
    val graphHeight = 172.dp
    val graphLabelColumn = 36.dp
    val graphTop = 10.dp
    val graphRight = 8.dp
    val graphTicks = 24.dp
    val graphTickRoom = 28.dp
    val graphLine = 2.dp
    val graphStockLine = 1.5.dp
    val point = 3.5.dp
    val bestPoint = 5.dp
    val panelRow = 34.dp
    val gameNumber = 20.dp
    val bottomTop = 16.dp
    val bottomSide = 20.dp
    val choiceCardWidth = 360.dp
    val breadcrumbRow = 24.dp
    val chevron = 16.dp
    val check = 20.dp
    val noteWidth = 460.dp
    val statusWidth = 520.dp

    val runBar = 44.dp
    val runBarButton = 32.dp
    val runBarDot = 8.dp
    val runBarLabel = 240.dp
    val primaryButton = 44.dp
    val primaryButtonPadding = 22.dp
    val tonalButton = 32.dp
    val tagPaddingX = 6.dp
    val tagPaddingY = 1.dp
    val sampleTagPaddingX = 8.dp
    val sampleTagPaddingY = 3.dp
    val dash = 3.dp

    val triangle = 10.dp
    val flagIcon = 11.dp

    /** Setup's form rows, and the session screens' fields and chips. */
    val formRow = 50.dp
    val chip = 32.dp
    val field = 44.dp
    val fieldWidth = 168.dp
    val shortField = 88.dp
    val stepNumber = 20.dp
    val liveSplit = 48.dp
}

object Motion {
    /** Focus moves with a short fade. */
    const val FOCUS_FADE_MS = 120

    /** Numbers settle to their value on load. */
    const val SETTLE_MS = 300
}
