package com.headscroll.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SwipeVertical
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.headscroll.appContainer
import com.headscroll.core.Direction
import com.headscroll.core.MappingPresets
import com.headscroll.core.TrackingMode
import com.headscroll.core.UserSettings
import com.headscroll.ui.common.ActionRow
import com.headscroll.ui.common.GestureList
import com.headscroll.ui.common.GradientButton
import com.headscroll.ui.common.Pill
import com.headscroll.ui.common.ScreenScaffold
import com.headscroll.ui.common.SectionCard
import com.headscroll.ui.theme.HsColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Réglages (§6.4). Les gestes sont personnalisables par tous ; le regard et le réglage fin sont Premium. */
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
    val mode = s.effectiveMode(premium.isPremium)

    ScreenScaffold(title = "Réglages", onBack = onBack) {
        GesturesCard(s, mode, update)

        SectionCard(title = "Détection", icon = Icons.Rounded.Tune) {
            LabeledSlider(
                label = "Sensibilité",
                valueText = "${(s.sensitivity * 100).roundToInt()} %",
                hint = "Plus elle est haute, plus un petit mouvement suffit.",
                value = s.sensitivity, range = 0f..1f,
                onChange = { v -> update { it.copy(sensitivity = v) } },
            )
            LabeledSlider(
                label = "Zone neutre (tête)",
                valueText = "±${s.headDeadZoneDeg.roundToInt()}°",
                hint = "Mouvements ignorés autour de la position de repos.",
                value = s.headDeadZoneDeg, range = 5f..20f, steps = 14,
                onChange = { v -> update { it.copy(headDeadZoneDeg = v.roundToInt().toFloat()) } },
            )
            LabeledSlider(
                label = "Délai entre deux commandes",
                valueText = "${s.cooldownMs} ms",
                value = s.cooldownMs.toFloat(), range = 300f..1500f, steps = 11,
                onChange = { v -> update { it.copy(cooldownMs = (v / 100).roundToInt() * 100L) } },
            )
            SwitchRow("Ignorer si plusieurs visages", "Aucune action quand quelqu'un regarde avec vous.", s.ignoreMultipleFaces) { v ->
                update { it.copy(ignoreMultipleFaces = v) }
            }
        }

        SectionCard(title = "Calibration", icon = Icons.Rounded.CenterFocusStrong, accent = HsColors.Cyan) {
            ActionRow(
                icon = Icons.Rounded.Face, title = "Recalibrer la tête", subtitle = "30 secondes, à refaire si la détection se dérègle",
                tint = HsColors.Cyan, onClick = { onCalibrate(TrackingMode.HEAD) },
                trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
            )
            ActionRow(
                icon = Icons.Rounded.Visibility, title = "Recalibrer les yeux",
                subtitle = if (premium.isPremium) "Mode regard" else "Premium",
                tint = HsColors.Pink,
                onClick = { if (premium.isPremium) onCalibrate(TrackingMode.GAZE) else onOpenPremium() },
                trailing = { Icon(if (premium.isPremium) Icons.Rounded.ChevronRight else Icons.Rounded.Lock, contentDescription = null) },
            )
        }

        SectionCard(title = "Applications", icon = Icons.Rounded.Apps, accent = HsColors.Mint) {
            container.appCatalog.apps.distinctBy { it.label }.forEach { app ->
                val packages = container.appCatalog.apps.filter { it.label == app.label }.map { it.packageName }.toSet()
                SwitchRow(app.label, null, packages.none { it in s.disabledApps }) { on ->
                    update { it.copy(disabledApps = if (on) it.disabledApps - packages else it.disabledApps + packages) }
                }
            }
        }

        SectionCard(title = "Batterie", icon = Icons.Rounded.BatteryChargingFull, accent = HsColors.Amber) {
            SwitchRow("Mode économie", "10 images par seconde au lieu de 15.", s.batterySaver) { v -> update { it.copy(batterySaver = v) } }
            LabeledSlider(
                label = "Images analysées par seconde",
                valueText = "${s.analysisFps}",
                value = s.analysisFps.toFloat(), range = UserSettings.MIN_FPS.toFloat()..UserSettings.MAX_FPS.toFloat(),
                steps = UserSettings.MAX_FPS - UserSettings.MIN_FPS - 1,
                onChange = { v -> update { it.copy(analysisFps = v.roundToInt()) } },
            )
        }

        SectionCard(title = "Réglage fin", icon = Icons.Rounded.WorkspacePremium, accent = HsColors.Pink) {
            if (premium.isPremium) {
                LabeledSlider(
                    label = "Durée minimale du mouvement",
                    valueText = "${s.minHoldMs} ms",
                    hint = "Plus long = moins de déclenchements involontaires.",
                    value = s.minHoldMs.toFloat(), range = 80f..400f, steps = 15,
                    onChange = { v -> update { it.copy(minHoldMs = (v / 20).roundToInt() * 20L) } },
                )
                LabeledSlider(
                    label = "Zone neutre (yeux)",
                    valueText = "±${(s.gazeDeadZone * 100).roundToInt()} %",
                    value = s.gazeDeadZone, range = 0.01f..0.10f,
                    onChange = { v -> update { it.copy(gazeDeadZone = v) } },
                )
            } else {
                Text(
                    "Contrôle par les yeux, durée minimale du mouvement et zone neutre du regard.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                GradientButton("Découvrir Premium", onClick = onOpenPremium)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GesturesCard(s: UserSettings, mode: TrackingMode, update: ((UserSettings) -> UserSettings) -> Unit) {
    val mapping = s.mapping()
    SectionCard(title = "Mes gestes", icon = Icons.Rounded.SwipeVertical) {
        Text(
            "Choisissez l'action de chaque mouvement. Touchez une action pour la changer.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        GestureList(mapping, mode) { direction: Direction, command ->
            update { it.withMapping(direction, command) }
        }
        Text("Préréglages", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "Standard" to MappingPresets.STANDARD,
                "Inversé" to MappingPresets.INVERTED,
                "Défilement + J'aime" to MappingPresets.SCROLL_AND_LIKE,
            ).forEach { (name, preset) ->
                FilterChip(
                    selected = mapping == preset,
                    onClick = { update { it.withPreset(preset) } },
                    label = { Text(name) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = HsColors.Violet.copy(alpha = 0.25f),
                        selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                    ),
                )
            }
        }
        if (mapping.isEmpty()) {
            Pill("Aucun geste actif", HsColors.Amber)
        }
    }
}

@Composable
private fun SwitchRow(label: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = HsColors.Violet),
        )
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    hint: String? = null,
    steps: Int = 0,
) {
    // État local pendant le glissement, écriture DataStore à la fin du geste.
    var local by remember(value) { mutableFloatStateOf(value) }
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Pill(valueText, HsColors.VioletSoft, uppercase = false)
        }
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onChange(local) },
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(thumbColor = HsColors.VioletSoft, activeTrackColor = HsColors.Violet),
        )
    }
}
