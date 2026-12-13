package com.headscroll.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.headscroll.appContainer
import com.headscroll.core.Command
import com.headscroll.core.DetectorConfig
import com.headscroll.core.Direction
import com.headscroll.core.TrackingMode
import com.headscroll.core.UserSettings
import com.headscroll.core.labelFr
import com.headscroll.ui.common.ScreenScaffold
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

val Command.labelFr: String
    get() = when (this) {
        Command.NEXT_VIDEO -> "Vidéo suivante"
        Command.PREVIOUS_VIDEO -> "Vidéo précédente"
        Command.PLAY_PAUSE -> "Pause / lecture"
        Command.FAST_FORWARD -> "Accélérer ×2"
    }

/** Réglages (§6.4). */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onCalibrate: (TrackingMode) -> Unit,
    onOpenPremium: () -> Unit,
) {
    val context = LocalContext.current
    val container = context.appContainer
    val scope = rememberCoroutineScope()
    val s by container.settings.settings.collectAsStateWithLifecycle(initialValue = UserSettings())
    val premium by container.billing.status.collectAsStateWithLifecycle()
    val update: ((UserSettings) -> UserSettings) -> Unit = { t -> scope.launch { container.settings.updateSettings(t) } }

    ScreenScaffold(title = "Réglages", onBack = onBack) {
        Section("Détection")
        LabeledSlider(
            label = "Sensibilité",
            valueText = "${(s.sensitivity * 100).roundToInt()} %",
            value = s.sensitivity, range = 0f..1f,
            onChange = { v -> update { it.copy(sensitivity = v) } },
        )
        LabeledSlider(
            label = "Zone morte (tête)",
            valueText = "±${s.headDeadZoneDeg.roundToInt()}°",
            value = s.headDeadZoneDeg, range = 5f..20f, steps = 14,
            onChange = { v -> update { it.copy(headDeadZoneDeg = v.roundToInt().toFloat()) } },
        )
        if (premium.isPremium) {
            LabeledSlider(
                label = "Zone morte (regard)",
                valueText = "±${(s.gazeDeadZone * 100).roundToInt()} %",
                value = s.gazeDeadZone, range = 0.01f..0.10f,
                onChange = { v -> update { it.copy(gazeDeadZone = v) } },
            )
        }
        LabeledSlider(
            label = "Délai entre deux commandes",
            valueText = "${s.cooldownMs} ms",
            value = s.cooldownMs.toFloat(), range = 300f..1500f, steps = 11,
            onChange = { v -> update { it.copy(cooldownMs = (v / 100).roundToInt() * 100L) } },
        )
        SwitchRow("Désactiver si plusieurs visages", s.ignoreMultipleFaces) { v -> update { it.copy(ignoreMultipleFaces = v) } }

        Section("Commandes")
        SwitchRow("Inverser haut / bas", s.invertVertical) { v -> update { it.copy(invertVertical = v) } }
        Command.entries.forEach { command ->
            SwitchRow(command.labelFr, command in s.enabledCommands) { on ->
                update { it.copy(enabledCommands = if (on) it.enabledCommands + command else it.enabledCommands - command) }
            }
        }

        Section("Applications actives")
        container.appCatalog.apps.distinctBy { it.label }.forEach { app ->
            val packages = container.appCatalog.apps.filter { it.label == app.label }.map { it.packageName }.toSet()
            SwitchRow(app.label, packages.none { it in s.disabledApps }) { on ->
                update { it.copy(disabledApps = if (on) it.disabledApps - packages else it.disabledApps + packages) }
            }
        }

        Section("Batterie")
        SwitchRow("Mode économie (10 images/s)", s.batterySaver) { v -> update { it.copy(batterySaver = v) } }
        LabeledSlider(
            label = "Images analysées par seconde",
            valueText = "${s.analysisFps}",
            value = s.analysisFps.toFloat(), range = UserSettings.MIN_FPS.toFloat()..UserSettings.MAX_FPS.toFloat(),
            steps = UserSettings.MAX_FPS - UserSettings.MIN_FPS - 1,
            onChange = { v -> update { it.copy(analysisFps = v.roundToInt()) } },
        )

        Section("Calibration")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { onCalibrate(TrackingMode.HEAD) }, modifier = Modifier.weight(1f)) { Text("Recalibrer la tête") }
            if (premium.isPremium) {
                OutlinedButton(onClick = { onCalibrate(TrackingMode.GAZE) }, modifier = Modifier.weight(1f)) { Text("Recalibrer le regard") }
            }
        }

        Section("Avancé (Premium)")
        if (premium.isPremium) {
            LabeledSlider(
                label = "Durée minimale du mouvement",
                valueText = "${s.minHoldMs} ms",
                value = s.minHoldMs.toFloat(), range = 80f..400f, steps = 15,
                onChange = { v -> update { it.copy(minHoldMs = (v / 20).roundToInt() * 20L) } },
            )
            CustomMappingEditor(s, update)
        } else {
            Text("Gestes personnalisés, réglage fin de la détection et contrôle par les yeux.")
            Button(onClick = onOpenPremium, modifier = Modifier.fillMaxWidth()) { Text("Découvrir Premium") }
        }
    }
}

@Composable
private fun CustomMappingEditor(s: UserSettings, update: ((UserSettings) -> UserSettings) -> Unit) {
    val mapping = s.customMapping ?: DetectorConfig.DEFAULT_MAPPING
    Text("Gestes personnalisés", style = MaterialTheme.typography.titleSmall)
    Direction.entries.forEach { direction ->
        var open by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (direction.isVertical) "Vers le ${direction.labelFr}" else "Vers la ${direction.labelFr}")
            Box {
                AssistChip(onClick = { open = true }, label = { Text(mapping[direction]?.labelFr ?: "Aucune action") })
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    (Command.entries.map<Command, Command?> { it } + null).forEach { command ->
                        DropdownMenuItem(
                            text = { Text(command?.labelFr ?: "Aucune action") },
                            onClick = {
                                open = false
                                val newMapping = mapping.toMutableMap().apply {
                                    if (command == null) remove(direction) else put(direction, command)
                                }
                                update { it.copy(customMapping = newMapping) }
                            },
                        )
                    }
                }
            }
        }
    }
    OutlinedButton(onClick = { update { it.copy(customMapping = null) } }, modifier = Modifier.fillMaxWidth()) {
        Text("Revenir aux gestes standard")
    }
}

@Composable
private fun Section(title: String) {
    HorizontalDivider()
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    steps: Int = 0,
) {
    // État local pendant le glissement, écriture DataStore à la fin du geste.
    var local by remember(value) { mutableStateOf(value) }
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label)
            Text(valueText, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onChange(local) },
            valueRange = range,
            steps = steps,
        )
    }
}
