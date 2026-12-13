package com.headscroll.ui.privacy

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.headscroll.ui.common.ScreenScaffold

/** Politique de confidentialité intégrée à l'app (§8). */
@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    ScreenScaffold(title = "Confidentialité", onBack = onBack) {
        Text(LegalTexts.PRIVACY_POLICY, style = MaterialTheme.typography.bodyMedium)
        Text("Service d'accessibilité", style = MaterialTheme.typography.titleMedium)
        Text(LegalTexts.ACCESSIBILITY_DISCLOSURE, style = MaterialTheme.typography.bodyMedium)
    }
}
