package io.github.theprismsystem.muninn.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// Line icons drawn from the comps' paths at DESIGN.md's 2 to 2.6 stroke. Tinted where used.

private const val ICON_BOX = 24f
private const val TRIANGLE_BOX = 12f
private const val STROKE = 2f
private const val STROKE_HEAVY = 2.6f

private fun lineIcon(
    name: String,
    stroke: Float,
    vararg paths: String,
): ImageVector {
    val builder = ImageVector.Builder(name, ICON_BOX.dp, ICON_BOX.dp, ICON_BOX, ICON_BOX)
    paths.forEach { data ->
        builder.addPath(
            pathData = addPathNodes(data),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = stroke,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    return builder.build()
}

private fun solidTriangle(
    name: String,
    path: String,
) = ImageVector
    .Builder(name, TRIANGLE_BOX.dp, TRIANGLE_BOX.dp, TRIANGLE_BOX, TRIANGLE_BOX)
    .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black))
    .build()

/** The comp's Record icon: a ring with a filled dot. */
private fun recordIcon(): ImageVector =
    ImageVector
        .Builder("record", ICON_BOX.dp, ICON_BOX.dp, ICON_BOX, ICON_BOX)
        .addPath(
            pathData = addPathNodes("M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0"),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = STROKE,
        ).addPath(pathData = addPathNodes("M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0"), fill = SolidColor(Color.Black))
        .build()

object MuninnIcons {
    val record = recordIcon()
    val plus = lineIcon("plus", STROKE_HEAVY, "M12 5v14M5 12h14")
    val results = lineIcon("results", STROKE, "M4 6h16M4 12h11M4 18h7")
    val data =
        lineIcon(
            "data",
            STROKE,
            "M5 6a7 3 0 1 0 14 0a7 3 0 1 0 -14 0",
            "M5 6v12c0 1.7 3.1 3 7 3s7-1.3 7-3V6M5 12c0 1.7 3.1 3 7 3s7-1.3 7-3",
        )
    val warning = lineIcon("warning", STROKE_HEAVY, "M12 3l10 18H2z", "M12 10v5")
    val chevronDown = lineIcon("chevron down", STROKE_HEAVY, "M6 9l6 6 6-6")
    val check = lineIcon("check", STROKE_HEAVY, "M5 12.5l4.5 4.5L19 7.5")
    val external = lineIcon("external", STROKE_HEAVY, "M14 4h6v6M20 4l-9 9M18 14v6H4V6h6")
    val up = solidTriangle("up", "M6 1.5l5 8H1z")
    val down = solidTriangle("down", "M6 10.5l5-8H1z")
}
