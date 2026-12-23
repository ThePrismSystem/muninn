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

/** A solid mark drawn on the 24 unit box, such as another service's logo. */
private fun solidIcon(
    name: String,
    path: String,
) = ImageVector
    .Builder(name, ICON_BOX.dp, ICON_BOX.dp, ICON_BOX, ICON_BOX)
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

    /** Ko-fi's cup with its heart, from Simple Icons (CC0). */
    val koFi =
        solidIcon(
            "ko-fi",
            "M11.351 2.715c-2.7 0-4.986.025-6.83.26C2.078 3.285 0 5.154 0 8.61c0 3.506.182 6.13" +
                " 1.585 8.493 1.584 2.701 4.233 4.182 7.662 4.182h.83c4.209 0 6.494-2.234 7.637-4" +
                "a9.5 9.5 0 0 0 1.091-2.338C21.792 14.688 24 12.22 24 9.208v-.415c0-3.247-2.13-5.507" +
                "-5.792-5.87-1.558-.156-2.65-.208-6.857-.208m0 1.947c4.208 0 5.09.052 6.571.182 2.624.311" +
                " 4.13 1.584 4.13 4v.39c0 2.156-1.792 3.844-3.87 3.844h-.935l-.156.649c-.208 1.013" +
                "-.597 1.818-1.039 2.546-.909 1.428-2.545 3.064-5.922 3.064h-.805c-2.571 0-4.831-.883" +
                "-6.078-3.195-1.09-2-1.298-4.155-1.298-7.506 0-2.181.857-3.402 3.012-3.714 1.533-.233" +
                " 3.559-.26 6.39-.26m6.547 2.287c-.416 0-.65.234-.65.546v2.935c0 .311.234.545.65.545" +
                " 1.324 0 2.051-.754 2.051-2s-.727-2.026-2.052-2.026m-10.39.182c-1.818 0-3.013 1.48" +
                "-3.013 3.142 0 1.533.858 2.857 1.949 3.897.727.701 1.87 1.429 2.649 1.896a1.47 1.47" +
                " 0 0 0 1.507 0c.78-.467 1.922-1.195 2.623-1.896 1.117-1.039 1.974-2.364 1.974-3.897" +
                " 0-1.662-1.247-3.142-3.039-3.142-1.065 0-1.792.545-2.338 1.298-.493-.753-1.246-1.298" +
                "-2.312-1.298",
        )
}
