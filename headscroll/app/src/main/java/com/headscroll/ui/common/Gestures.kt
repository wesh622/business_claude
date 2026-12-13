package com.headscroll.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.East
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.North
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.South
import androidx.compose.material.icons.rounded.West
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.headscroll.core.Command
import com.headscroll.core.Direction
import com.headscroll.core.TrackingMode
import com.headscroll.core.labelFr
import com.headscroll.ui.theme.HsColors

val Command?.icon: ImageVector
    get() = when (this) {
        Command.NEXT_VIDEO -> Icons.Rounded.SkipNext
        Command.PREVIOUS_VIDEO -> Icons.Rounded.SkipPrevious
        Command.PLAY_PAUSE -> Icons.Rounded.PlayArrow
        Command.FAST_FORWARD -> Icons.Rounded.FastForward
        Command.LIKE -> Icons.Rounded.Favorite
        null -> Icons.Rounded.Block
    }

val Command?.tint: Color
    get() = when (this) {
        Command.NEXT_VIDEO, Command.PREVIOUS_VIDEO -> HsColors.Violet
        Command.PLAY_PAUSE -> HsColors.Cyan
        Command.FAST_FORWARD -> HsColors.Amber
        Command.LIKE -> HsColors.Pink
        null -> HsColors.TextSecondary
    }

val Command?.label: String get() = this?.labelFr ?: "Aucune action"

val Direction.icon: ImageVector
    get() = when (this) {
        Direction.UP -> Icons.Rounded.North
        Direction.DOWN -> Icons.Rounded.South
        Direction.LEFT -> Icons.Rounded.West
        Direction.RIGHT -> Icons.Rounded.East
    }

/** « Tête en haut », « Yeux à gauche »… */
fun Direction.movementLabel(mode: TrackingMode): String {
    val who = if (mode == TrackingMode.HEAD) "Tête" else "Yeux"
    return when (this) {
        Direction.UP -> "$who en haut"
        Direction.DOWN -> "$who en bas"
        Direction.LEFT -> "$who à gauche"
        Direction.RIGHT -> "$who à droite"
    }
}

/** Ordre d'affichage naturel : bas (le plus utilisé), haut, gauche, droite. */
val DisplayDirections = listOf(Direction.DOWN, Direction.UP, Direction.LEFT, Direction.RIGHT)

/** Ligne « mouvement → action », éditable si [onChange] est fourni. */
@Composable
fun GestureRow(
    direction: Direction,
    command: Command?,
    mode: TrackingMode,
    onChange: ((Command?) -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconBadge(direction.icon, HsColors.VioletSoft, size = 36.dp)
        Text(
            direction.movementLabel(mode),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        Box {
            Row(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(command.tint.copy(alpha = 0.14f))
                    .then(if (onChange != null) Modifier.clickable { open = true } else Modifier)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .widthIn(max = 200.dp)
                    .semantics { contentDescription = "${direction.movementLabel(mode)} : ${command.label}" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(command.icon, contentDescription = null, tint = command.tint, modifier = Modifier.size(18.dp))
                Text(
                    command.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (onChange != null) {
                    Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
            if (onChange != null) {
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    (Command.entries.map<Command, Command?> { it } + null).forEach { option ->
                        DropdownMenuItem(
                            leadingIcon = { Icon(option.icon, contentDescription = null, tint = option.tint) },
                            text = { Text(option.label, fontWeight = if (option == command) FontWeight.Bold else FontWeight.Normal) },
                            onClick = {
                                open = false
                                onChange(option)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Les 4 mouvements et leur action. */
@Composable
fun GestureList(
    mapping: Map<Direction, Command>,
    mode: TrackingMode,
    onChange: ((Direction, Command?) -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DisplayDirections.forEach { d ->
            GestureRow(d, mapping[d], mode, onChange?.let { cb -> { c: Command? -> cb(d, c) } })
        }
    }
}
