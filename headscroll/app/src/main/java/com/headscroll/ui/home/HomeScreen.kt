package com.headscroll.ui.home

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.headscroll.accessibility.AccessibilityBridge
import com.headscroll.appContainer
import com.headscroll.camera.TrackingService
import com.headscroll.camera.TrackingServiceState
import com.headscroll.core.TrackingMode
import com.headscroll.core.UserSettings
import com.headscroll.core.labelFr
import com.headscroll.ui.common.ActionRow
import com.headscroll.ui.common.GestureList
import com.headscroll.ui.common.IconBadge
import com.headscroll.ui.common.Pill
import com.headscroll.ui.common.ScreenBackground
import com.headscroll.ui.common.SectionCard
import com.headscroll.ui.common.rememberResumeKey
import com.headscroll.ui.theme.HsBrushes
import com.headscroll.ui.theme.HsColors
import kotlinx.coroutines.launch

/** Accueil (§6.3) : gros bouton ON/OFF, statut, mode, gestes actifs. */
@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenTest: () -> Unit,
    onOpenPremium: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAccessibilitySetup: () -> Unit,
    onCalibrate: (TrackingMode) -> Unit,
) {
    val context = LocalContext.current
    val container = context.appContainer
    val scope = rememberCoroutineScope()
    val service by TrackingService.state.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = UserSettings())
    val calibrations by container.settings.calibrations.collectAsStateWithLifecycle(initialValue = null)
    val premium by container.billing.status.collectAsStateWithLifecycle()
    val resumeKey = rememberResumeKey()
    val accessibilityOn = remember(resumeKey) { AccessibilityBridge.isServiceEnabled(context) }
    val cameraGranted = remember(resumeKey) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }
    val mode = settings.effectiveMode(premium.isPremium)
    val missingCalibration = calibrations != null && calibrations?.forMode(mode) == null
    val ready = accessibilityOn && cameraGranted

    ScreenBackground {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .safeDrawingPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Header(isPremium = premium.isPremium, onOpenPremium = onOpenPremium, onOpenSettings = onOpenSettings)

            PowerButton(
                on = service.running,
                enabled = service.running || ready,
                onToggle = { if (service.running) TrackingService.stop(context) else TrackingService.start(context) },
            )
            StatusLine(service, accessibilityOn, cameraGranted)

            if (!ready || missingCalibration) {
                SectionCard(title = "Encore une étape", icon = Icons.Rounded.AutoAwesome, accent = HsColors.Amber) {
                    if (!accessibilityOn) {
                        SetupStep(Icons.Rounded.AccessibilityNew, "Activer le service d'accessibilité", "Pour envoyer les gestes aux vidéos", onOpenAccessibilitySetup)
                    }
                    if (!cameraGranted) {
                        SetupStep(Icons.Rounded.Videocam, "Autoriser la caméra", "Analyse locale, rien n'est enregistré") {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                    if (missingCalibration) {
                        SetupStep(Icons.Rounded.CenterFocusStrong, "Calibrer (30 s)", "Pour une détection précise") { onCalibrate(mode) }
                    }
                }
            }

            ModeSelector(
                mode = mode,
                isPremium = premium.isPremium,
                onSelect = { selected ->
                    if (selected == TrackingMode.GAZE && !premium.isPremium) {
                        onOpenPremium()
                    } else {
                        scope.launch { container.settings.updateSettings { it.copy(mode = selected) } }
                    }
                },
            )
            if (service.gazeFallback) {
                Pill("Regard peu fiable : contrôle par la tête", HsColors.Amber)
            }

            SectionCard(title = "Mes gestes", icon = Icons.Rounded.Face) {
                GestureList(settings.mapping(), mode)
                TextButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Personnaliser")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                QuickTile(Icons.Rounded.Science, "Mode test", HsColors.Cyan, Modifier.weight(1f), onOpenTest)
                QuickTile(Icons.Rounded.CenterFocusStrong, "Calibrer", HsColors.Mint, Modifier.weight(1f)) { onCalibrate(mode) }
                QuickTile(Icons.Rounded.Settings, "Réglages", HsColors.VioletSoft, Modifier.weight(1f), onOpenSettings)
            }

            if (!premium.isPremium) PremiumBanner(onOpenPremium)

            TextButton(onClick = onOpenPrivacy, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("  Confidentialité : tout reste sur votre téléphone", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun Header(isPremium: Boolean, onOpenPremium: () -> Unit, onOpenSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("HeadScroll", style = MaterialTheme.typography.headlineMedium)
            Text("Vos vidéos, sans les mains", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (isPremium) {
            Pill("Premium", HsColors.Pink, filled = true)
        } else {
            Pill("Gratuit", HsColors.VioletSoft, modifier = Modifier.clickable(onClick = onOpenPremium))
        }
        IconButton(onClick = onOpenSettings) { Icon(Icons.Rounded.Settings, contentDescription = "Réglages") }
    }
}

@Composable
private fun PowerButton(on: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "pulse")
    val glow by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (on) 1.08f else 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow",
    )
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        // Halo
        Box(
            Modifier
                .size(230.dp)
                .scale(glow)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf((if (on) HsColors.Mint else HsColors.Violet).copy(alpha = if (on) 0.30f else 0.12f), Color.Transparent),
                    ),
                ),
        )
        // Anneau dégradé + disque
        Box(
            Modifier
                .size(184.dp)
                .clip(CircleShape)
                .background(if (on) HsBrushes.Active else HsBrushes.BrandWide)
                .padding(5.dp)
                .clip(CircleShape)
                .background(if (on) Color(0xFF0E2A24) else HsColors.Surface)
                .clickable(enabled = enabled, role = Role.Switch, onClick = onToggle)
                .semantics {
                    contentDescription = "Contrôle sans les mains"
                    stateDescription = if (on) "Activé" else "Désactivé"
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    tint = when {
                        on -> HsColors.Mint
                        enabled -> HsColors.TextPrimary
                        else -> HsColors.TextSecondary
                    },
                    modifier = Modifier.size(56.dp),
                )
                Text(
                    if (on) "ACTIVÉ" else "ACTIVER",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    color = if (on) HsColors.Mint else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun StatusLine(service: TrackingServiceState, accessibilityOn: Boolean, cameraGranted: Boolean) {
    val (color, title, detail) = when {
        !cameraGranted -> Triple(HsColors.Danger, "Caméra non autorisée", "HeadScroll a besoin de la caméra frontale.")
        !accessibilityOn -> Triple(HsColors.Danger, "Service d'accessibilité désactivé", "Nécessaire pour envoyer les gestes.")
        !service.running -> Triple(HsColors.TextSecondary, "Désactivé", "Touchez le bouton pour commencer.")
        service.paused -> Triple(HsColors.Amber, "En pause", "Reprenez depuis la notification.")
        service.limitReached -> Triple(HsColors.Amber, "Limite quotidienne atteinte", "Passez à Premium pour un usage illimité.")
        service.cameraActive -> Triple(HsColors.Mint, "Actif sur ${service.foregroundApp}", "Bougez la tête pour contrôler les vidéos.")
        else -> Triple(HsColors.Cyan, "Prêt", "Ouvrez TikTok, YouTube ou Instagram : la caméra s'allumera seule.")
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        service.lastCommand?.takeIf { service.running }?.let {
            Text("Dernière action : ${it.command.labelFr}", style = MaterialTheme.typography.bodySmall, color = HsColors.VioletSoft)
        }
    }
}

@Composable
private fun SetupStep(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    ActionRow(
        icon = icon, title = title, subtitle = subtitle, tint = HsColors.Amber, onClick = onClick,
        trailing = { Pill("Faire", HsColors.Amber) },
    )
}

@Composable
private fun ModeSelector(mode: TrackingMode, isPremium: Boolean, onSelect: (TrackingMode) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        ModeCard(
            icon = Icons.Rounded.Face, title = "Tête", subtitle = "Gratuit",
            selected = mode == TrackingMode.HEAD, locked = false, modifier = Modifier.weight(1f),
        ) { onSelect(TrackingMode.HEAD) }
        ModeCard(
            icon = Icons.Rounded.Visibility, title = "Yeux", subtitle = if (isPremium) "Premium" else "Premium · bêta",
            selected = mode == TrackingMode.GAZE, locked = !isPremium, modifier = Modifier.weight(1f),
        ) { onSelect(TrackingMode.GAZE) }
    }
}

@Composable
private fun ModeCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    locked: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    Row(
        modifier
            .clip(shape)
            .background(if (selected) HsColors.Violet.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) HsColors.Violet else MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IconBadge(icon, if (selected) HsColors.VioletSoft else HsColors.TextSecondary, size = 36.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (locked) Icon(Icons.Rounded.Lock, contentDescription = "Premium", tint = HsColors.Pink, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun QuickTile(icon: ImageVector, label: String, tint: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconBadge(icon, tint, size = 40.dp)
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun PremiumBanner(onOpenPremium: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(HsBrushes.Brand)
            .clickable(onClick = onOpenPremium)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.WorkspacePremium, contentDescription = null, tint = Color.White)
            Text("HeadScroll Premium", style = MaterialTheme.typography.titleMedium, color = Color.White)
        }
        Text(
            "Contrôlez vos vidéos d'un simple regard, la tête immobile. 7 jours gratuits.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.9f),
        )
    }
}
