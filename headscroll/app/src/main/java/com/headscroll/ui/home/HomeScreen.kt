package com.headscroll.ui.home

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.headscroll.accessibility.AccessibilityBridge
import com.headscroll.appContainer
import com.headscroll.camera.TrackingService
import com.headscroll.core.TrackingMode
import com.headscroll.core.UserSettings
import com.headscroll.ui.common.ScreenScaffold
import com.headscroll.ui.common.rememberResumeKey
import kotlinx.coroutines.launch

/** Accueil (§6.3) : gros bouton ON/OFF, mode actif, statut. */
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

    ScreenScaffold(title = "HeadScroll", onBack = null) {
        // Bouton principal
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val on = service.running
            Button(
                onClick = {
                    if (on) TrackingService.stop(context) else TrackingService.start(context)
                },
                enabled = on || (accessibilityOn && cameraGranted),
                shape = CircleShape,
                colors = if (on) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier.size(180.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(56.dp))
                    Text(if (on) "ON" else "OFF", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                }
            }
        }

        StatusCard(service, accessibilityOn, cameraGranted)

        if (!accessibilityOn) {
            Button(onClick = onOpenAccessibilitySetup, modifier = Modifier.fillMaxWidth()) { Text("Activer le service d'accessibilité") }
        }
        if (!cameraGranted) {
            OutlinedButton(
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Autoriser la caméra") }
        }
        if (missingCalibration) {
            Button(onClick = { onCalibrate(mode) }, modifier = Modifier.fillMaxWidth()) { Text("Calibrer maintenant (recommandé)") }
        }

        // Mode actif
        Text("Mode", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = mode == TrackingMode.HEAD,
                onClick = { scope.launch { container.settings.updateSettings { it.copy(mode = TrackingMode.HEAD) } } },
                label = { Text("Tête") },
            )
            FilterChip(
                selected = mode == TrackingMode.GAZE,
                onClick = {
                    if (premium.isPremium) {
                        scope.launch { container.settings.updateSettings { it.copy(mode = TrackingMode.GAZE) } }
                    } else {
                        onOpenPremium()
                    }
                },
                label = { Text(if (premium.isPremium) "Yeux" else "Yeux · Premium") },
            )
        }
        if (service.gazeFallback) {
            Text("Regard peu fiable (lumière, lunettes, distance) : contrôle par la tête temporairement.", color = MaterialTheme.colorScheme.tertiary)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onOpenSettings, modifier = Modifier.weight(1f)) { Text("Réglages") }
            OutlinedButton(onClick = onOpenTest, modifier = Modifier.weight(1f)) { Text("Mode test") }
        }
        if (!premium.isPremium) {
            Button(onClick = onOpenPremium, modifier = Modifier.fillMaxWidth()) { Text("Passer à Premium") }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextButton(onClick = onOpenPrivacy) { Text("Confidentialité") }
        }
    }
}

@Composable
private fun StatusCard(
    service: com.headscroll.camera.TrackingServiceState,
    accessibilityOn: Boolean,
    cameraGranted: Boolean,
) {
    val (title, detail) = when {
        !cameraGranted -> "Autorisation caméra manquante" to "HeadScroll a besoin de la caméra frontale."
        !accessibilityOn -> "Service d'accessibilité désactivé" to "Il est nécessaire pour envoyer les gestes."
        !service.running -> "Désactivé" to "Appuyez sur le bouton pour commencer."
        service.paused -> "En pause" to "Reprenez depuis la notification."
        service.limitReached -> "Limite quotidienne atteinte" to "Passez à Premium pour un usage illimité."
        service.cameraActive -> "Actif sur ${service.foregroundApp}" to "Bougez la tête pour contrôler les vidéos."
        else -> "En attente de TikTok, YouTube ou Instagram…" to "La caméra s'allumera automatiquement à l'ouverture d'une app compatible."
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp).fillMaxWidth()) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
