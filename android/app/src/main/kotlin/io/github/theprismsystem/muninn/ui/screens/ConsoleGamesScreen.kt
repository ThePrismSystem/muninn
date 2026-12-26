package io.github.theprismsystem.muninn.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.github.theprismsystem.muninn.R
import io.github.theprismsystem.muninn.results.GameChoice
import io.github.theprismsystem.muninn.results.GameChoices
import io.github.theprismsystem.muninn.ui.components.SplitRowFrame
import io.github.theprismsystem.muninn.ui.theme.LocalSplitsColors
import io.github.theprismsystem.muninn.ui.theme.MuninnType
import io.github.theprismsystem.muninn.ui.theme.Size
import io.github.theprismsystem.muninn.ui.theme.Space

/** Rows kept in view above the game that takes focus. */
private const val ROWS_ABOVE = 2

/** A console's games with results: the ones several players have, then the ones only one has. */
@Composable
fun ConsoleGamesScreen(
    breadcrumb: String,
    /** What the numbers are and when they were built, as on the site. */
    meta: String,
    choices: GameChoices,
    /** The game just compared, which takes focus again; null for the first. */
    from: String?,
    sample: Boolean,
    onGame: (String) -> Unit,
) {
    val games = choices.shared + choices.single
    val start = games.find { it.game == from } ?: games.first()
    val first = remember { FocusRequester() }
    // The label over the single games is a row of the list too.
    val label = if (choices.single.any { it == start }) 1 else 0
    val row = games.indexOf(start) + label
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (row - ROWS_ABOVE).coerceAtLeast(0))
    Column {
        Breadcrumb(breadcrumb, sample)
        Text(
            stringResource(R.string.compare_by_game),
            style = MuninnType.headline,
            modifier = Modifier.padding(top = Space.titleGap).semantics { heading() },
        )
        Text(
            meta,
            style = MuninnType.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Space.titleGap, bottom = Space.md),
        )
        LazyColumn(state = list) {
            items(choices.shared, key = { it.game }) { choice ->
                GameChoiceRow(choice, onGame, if (choice == start) Modifier.focusRequester(first) else Modifier)
            }
            if (choices.single.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.one_player_games),
                        style = MuninnType.label,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = Size.rowPadding, top = Space.lg, bottom = Space.xs),
                    )
                }
            }
            items(choices.single, key = { it.game }) { choice ->
                GameChoiceRow(choice, onGame, if (choice == start) Modifier.focusRequester(first) else Modifier)
            }
        }
    }
    LaunchedEffect(Unit) { first.requestFocus() }
}

@Composable
private fun GameChoiceRow(
    choice: GameChoice,
    onGame: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    SplitRowFrame(
        onClick = { onGame(choice.game) },
        vertical = Space.sm,
        modifier = modifier.heightIn(min = Size.splitRow),
    ) { focused ->
        Text(
            choice.title,
            style = MuninnType.splitName,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = Space.lg),
        )
        Text(
            choice.line,
            style = MuninnType.label,
            color =
                if (focused) {
                    LocalSplitsColors.current.textOnFocus
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
        )
    }
}
