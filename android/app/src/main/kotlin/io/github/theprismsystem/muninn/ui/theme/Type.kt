package io.github.theprismsystem.muninn.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.theprismsystem.muninn.R

// Archivo carries words, Azeret Mono every measured number. Both are variable fonts; each
// family pins the weights (and for Archivo the width) the type scale uses.

private const val NORMAL_WIDTH = 100f
private const val HEADLINE_WIDTH = 108f
private const val TITLE_WIDTH = 112f

private fun archivo(
    weight: Int,
    width: Float = NORMAL_WIDTH,
) = Font(
    R.font.archivo,
    FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width)),
)

private fun azeret(weight: Int) =
    Font(
        R.font.azeret_mono,
        FontWeight(weight),
        variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
    )

private val Archivo = FontFamily(archivo(400), archivo(500), archivo(600), archivo(700), archivo(800))
private val ArchivoHeadline = FontFamily(archivo(800, HEADLINE_WIDTH))
private val ArchivoTitle = FontFamily(archivo(800, TITLE_WIDTH))
private val AzeretMono = FontFamily(azeret(400), azeret(500), azeret(700))

private val Tight = (-0.04).em
private val Snug = (-0.02).em

/** DESIGN.md's type scale, in sp so it follows the system font size. */
object MuninnType {
    val readout =
        TextStyle(
            fontFamily = AzeretMono,
            fontWeight = FontWeight.Bold,
            fontSize = 60.sp,
            lineHeight = 54.sp,
            letterSpacing = Tight,
        )

    /** The run clock on the bottom screen during a recorded run; one per screen. */
    val liveTimer =
        TextStyle(
            fontFamily = AzeretMono,
            fontWeight = FontWeight.Bold,
            fontSize = 104.sp,
            lineHeight = 94.sp,
            letterSpacing = Tight,
        )
    val largeDelta =
        TextStyle(fontFamily = AzeretMono, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = Snug)
    val headline =
        TextStyle(fontFamily = ArchivoHeadline, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, lineHeight = 28.sp)
    val screenTitle = TextStyle(fontFamily = ArchivoTitle, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
    val wordmark = screenTitle.copy(fontSize = 14.sp)
    val title = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 22.sp)
    val panelHeading =
        TextStyle(fontFamily = Archivo, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp)
    val cardTitle = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    val splitName = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    val delta = TextStyle(fontFamily = AzeretMono, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    val body = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp)
    val label = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp)
    val caption = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.Normal, fontSize = 12.sp)
    val dataSmall = TextStyle(fontFamily = AzeretMono, fontWeight = FontWeight.Normal, fontSize = 12.sp)
    val number = TextStyle(fontFamily = AzeretMono, fontWeight = FontWeight.Normal, fontSize = 14.sp)
    val typeTag =
        TextStyle(fontFamily = Archivo, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 15.sp)
    val keyCap = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp)
}

/** Material components read these; the screens use [MuninnType] by name. */
val MuninnTypography =
    Typography(
        headlineSmall = MuninnType.headline,
        titleLarge = MuninnType.screenTitle,
        titleMedium = MuninnType.title,
        bodyLarge = MuninnType.body,
        bodyMedium = MuninnType.body,
        labelLarge = MuninnType.label,
        labelMedium = MuninnType.caption,
        labelSmall = MuninnType.typeTag,
    )
