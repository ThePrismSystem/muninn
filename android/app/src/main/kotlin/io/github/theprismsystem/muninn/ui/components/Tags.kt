package io.github.theprismsystem.muninn.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.data.PlayerKind
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnIcons
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Radius
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

private val TagShape = RoundedCornerShape(Radius.tag)

/** "Emulator" or "Native port" after a player's name. Nothing for a player the catalog doesn't know. */
@Composable
fun TypeTag(
    kind: PlayerKind?,
    modifier: Modifier = Modifier,
) {
    val label =
        when (kind) {
            PlayerKind.EMULATOR -> stringResource(R.string.kind_emulator)
            PlayerKind.NATIVE_PORT -> stringResource(R.string.kind_native_port)
            null -> return
        }
    Text(
        label,
        style = MuninnType.typeTag,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier =
            modifier
                .border(Size.seam, LocalSplitsColors.current.seamStrong, TagShape)
                .padding(horizontal = Size.tagPaddingX, vertical = Size.tagPaddingY),
    )
}

/** The player's type as a bare muted label, as the player tabs set it. */
@Composable
fun TypeLabel(
    kind: PlayerKind?,
    modifier: Modifier = Modifier,
) {
    val label =
        when (kind) {
            PlayerKind.EMULATOR -> stringResource(R.string.kind_emulator)
            PlayerKind.NATIVE_PORT -> stringResource(R.string.kind_native_port)
            null -> return
        }
    Text(
        label,
        style = MuninnType.typeTag,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** "Sample data" in a dashed outline: the dash marks data that isn't live. */
@Composable
fun SampleTag(modifier: Modifier = Modifier) {
    val outline = MaterialTheme.colorScheme.outline
    Text(
        stringResource(R.string.sample_data),
        style = MuninnType.typeTag,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier =
            modifier
                .drawBehind {
                    val dash = Size.dash.toPx()
                    drawRoundRect(
                        outline,
                        cornerRadius = CornerRadius(Radius.row.toPx()),
                        style =
                            Stroke(
                                Size.seam.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)),
                            ),
                    )
                }.padding(horizontal = Size.sampleTagPaddingX, vertical = Size.sampleTagPaddingY),
    )
}

/** A glitch or crash flag: orange, always with the warning icon and words. */
@Composable
fun GlitchFlag(
    text: String,
    modifier: Modifier = Modifier,
    /** Two where a narrow table cell would otherwise cut the words. */
    maxLines: Int = 1,
) {
    val glitch = LocalSplitsColors.current.glitch
    Row(
        modifier
            .border(Size.seam, glitch, TagShape)
            .padding(horizontal = Size.tagPaddingX, vertical = Size.tagPaddingY),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Icon(MuninnIcons.warning, contentDescription = null, tint = glitch, modifier = Modifier.size(Size.flagIcon))
        Text(text, style = MuninnType.typeTag, color = glitch, maxLines = maxLines)
    }
}
