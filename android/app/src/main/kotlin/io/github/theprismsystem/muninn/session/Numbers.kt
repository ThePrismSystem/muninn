package io.github.theprismsystem.muninn.session

/** The slowest typed average a running run may have; a slower one is a crash, typed as 0. */
private const val MIN_TYPED_FPS = 1.0

/** Whole or decimal digits only, so "NaN", "1e2" and "30f" never pass as numbers. */
private val FPS = Regex("""\d+([.,]\d+)?""")

/** A frame rate as typed, with "," read as the decimal mark; null when it isn't one. */
fun parseFps(text: String): Double? =
    text
        .trim()
        .takeIf(FPS::matches)
        ?.replace(',', '.')
        ?.toDouble()

/** What stops a run's typed numbers from being saved, mirroring scoring/src/rules.ts. */
sealed interface NumbersIssue {
    data object AverageMissing : NumbersIssue

    data object AverageTooHigh : NumbersIssue

    data object AverageTooLow : NumbersIssue

    data object ZeroNotCrashed : NumbersIssue

    data object LowAboveAverage : NumbersIssue

    data object LowInvalid : NumbersIssue

    data object PickGlitches : NumbersIssue
}

private fun averageIssues(
    average: Double?,
    glitches: Glitches?,
): List<NumbersIssue> =
    listOfNotNull(
        NumbersIssue.AverageMissing.takeIf { average == null },
        NumbersIssue.AverageTooHigh.takeIf { average != null && average > MAX_TARGET_FPS },
        NumbersIssue.AverageTooLow.takeIf { average != null && average > 0.0 && average < MIN_TYPED_FPS },
        NumbersIssue.ZeroNotCrashed.takeIf { average == 0.0 && glitches != null && glitches != Glitches.CRASHED },
    )

/** Everything wrong with one run's numbers; the 1% low may be left empty. */
fun numbersIssues(
    average: String,
    low: String,
    glitches: Glitches?,
): List<NumbersIssue> {
    val averageFps = parseFps(average)
    val lowFps = parseFps(low)
    return averageIssues(averageFps, glitches) +
        listOfNotNull(
            NumbersIssue.LowInvalid.takeIf { low.isNotBlank() && lowFps == null },
            NumbersIssue.LowAboveAverage.takeIf { averageFps != null && lowFps != null && lowFps > averageFps },
            NumbersIssue.PickGlitches.takeIf { glitches == null },
        )
}
