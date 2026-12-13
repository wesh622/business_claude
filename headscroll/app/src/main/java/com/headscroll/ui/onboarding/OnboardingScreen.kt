package com.headscroll.ui.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.headscroll.accessibility.AccessibilityBridge
import com.headscroll.appContainer
import com.headscroll.ui.common.rememberResumeKey
import com.headscroll.ui.privacy.LegalTexts
import kotlinx.coroutines.launch

private enum class Page { WELCOME, CAMERA, ACCESSIBILITY, NOTIFICATIONS }

/**
 * Onboarding (§6.1) : explication, caméra, service d'accessibilité (divulgation + consentement
 * explicite, exigence Google Play), notifications. Se termine par la calibration.
 */
@Composable
fun OnboardingScreen(onFinished: () -> Unit, accessibilityOnly: Boolean = false) {
    val pages = remember(accessibilityOnly) {
        if (accessibilityOnly) return@remember listOf(Page.ACCESSIBILITY)
        buildList {
            add(Page.WELCOME); add(Page.CAMERA); add(Page.ACCESSIBILITY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Page.NOTIFICATIONS)
        }
    }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val next: () -> Unit = { if (index < pages.lastIndex) index++ else onFinished() }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
    ) {
        LinearProgressIndicator(progress = { (index + 1f) / pages.size }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(24.dp))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (pages[index]) {
                Page.WELCOME -> WelcomePage(next)
                Page.CAMERA -> CameraPage(next)
                Page.ACCESSIBILITY -> AccessibilityPage(next)
                Page.NOTIFICATIONS -> NotificationsPage(next)
            }
        }
    }
}

@Composable
private fun WelcomePage(next: () -> Unit) {
    Text("Bienvenue dans HeadScroll", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    Text("Faites défiler TikTok, YouTube Shorts et Instagram Reels sans toucher l'écran, avec de simples mouvements de tête.")
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CommandRow("Tête vers le bas", "Vidéo suivante")
            CommandRow("Tête vers le haut", "Vidéo précédente")
            CommandRow("Tête à droite (maintenue)", "Accélérer ×2")
            CommandRow("Tête à gauche", "Pause / lecture")
        }
    }
    Text(
        "Tout est traité sur votre téléphone : aucune image ne quitte l'appareil.",
        style = MaterialTheme.typography.bodyMedium,
    )
    Button(onClick = next, modifier = Modifier.fillMaxWidth()) { Text("Commencer") }
}

@Composable
private fun CommandRow(move: String, action: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(move, fontWeight = FontWeight.SemiBold)
        Text(action)
    }
}

@Composable
private fun CameraPage(next: () -> Unit) {
    val context = LocalContext.current
    val resumeKey = rememberResumeKey()
    var denied by remember { mutableStateOf(false) }
    val granted = remember(resumeKey, denied) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) next() else denied = true
    }
    Text("Caméra frontale", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text("HeadScroll a besoin de la caméra frontale pour voir l'orientation de votre tête.")
    Text("• Analyse image par image, directement sur le téléphone\n• Aucune photo ni vidéo enregistrée\n• Caméra allumée seulement dans les applications compatibles, avec une notification visible")
    if (granted) {
        Text("✓ Autorisation accordée", color = MaterialTheme.colorScheme.secondary)
        Button(onClick = next, modifier = Modifier.fillMaxWidth()) { Text("Continuer") }
    } else {
        if (denied) {
            Text(
                "Sans la caméra, HeadScroll ne peut pas fonctionner. Vous pouvez l'autoriser plus tard dans les paramètres de l'application.",
                color = MaterialTheme.colorScheme.error,
            )
        }
        Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }, modifier = Modifier.fillMaxWidth()) { Text("Autoriser la caméra") }
        TextButton(onClick = next, modifier = Modifier.fillMaxWidth()) { Text("Plus tard") }
    }
}

@Composable
private fun AccessibilityPage(next: () -> Unit) {
    val context = LocalContext.current
    val settings = context.appContainer.settings
    val scope = rememberCoroutineScope()
    val resumeKey = rememberResumeKey()
    val enabled = remember(resumeKey) { AccessibilityBridge.isServiceEnabled(context) }
    var checked by rememberSaveable { mutableStateOf(false) }
    var consented by rememberSaveable { mutableStateOf(false) }

    Text("Service d'accessibilité", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Card {
        Text(LegalTexts.ACCESSIBILITY_DISCLOSURE, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
    }

    when {
        enabled -> {
            Text("✓ Service activé", color = MaterialTheme.colorScheme.secondary)
            Button(onClick = next, modifier = Modifier.fillMaxWidth()) { Text("Continuer") }
        }
        !consented -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = checked, onCheckedChange = { checked = it })
                Text("J'ai lu ces informations et j'accepte que HeadScroll utilise le service d'accessibilité pour ces seules fonctions.")
            }
            Button(
                onClick = {
                    consented = true
                    scope.launch { settings.setAccessibilityConsent(true) }
                },
                enabled = checked,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("J'accepte") }
            OutlinedButton(
                onClick = {
                    scope.launch { settings.setAccessibilityConsent(false) }
                    next()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Refuser") }
            Text(
                "Si vous refusez, HeadScroll ne pourra pas agir sur les vidéos. Vous pourrez changer d'avis plus tard.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        else -> {
            Text("Dans l'écran qui s'ouvre : touchez « HeadScroll », puis activez le service.")
            Button(
                onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Ouvrir les réglages d'accessibilité") }
            TextButton(onClick = next, modifier = Modifier.fillMaxWidth()) { Text("Plus tard") }
        }
    }
}

@Composable
private fun NotificationsPage(next: () -> Unit) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { next() }
    Text("Notifications", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text("Une notification permanente indique quand HeadScroll utilise la caméra, avec des boutons « Pause » et « Arrêter ».")
    Button(
        onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else next()
        },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Autoriser les notifications") }
    TextButton(onClick = next, modifier = Modifier.fillMaxWidth()) { Text("Plus tard") }
}
