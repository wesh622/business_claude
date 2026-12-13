package com.headscroll.accessibility

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.text.TextUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lien entre le service d'accessibilité et le reste de l'app (même processus). */
object AccessibilityBridge {
    private val _foregroundPackage = MutableStateFlow<String?>(null)

    /** Application au premier plan (hors fenêtres transitoires : volet, clavier…). */
    val foregroundPackage: StateFlow<String?> = _foregroundPackage.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    internal fun onForegroundChanged(packageName: String) {
        _foregroundPackage.value = packageName
    }

    internal fun onConnectionChanged(connected: Boolean) {
        _connected.value = connected
        if (!connected) _foregroundPackage.value = null
    }

    /** Lit le réglage système : utile quand le service n'est pas encore lié (après activation). */
    fun isServiceEnabled(context: Context): Boolean {
        val expected = ComponentName(context, HeadScrollAccessibilityService::class.java)
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':').apply { setString(enabled) }
        return splitter.any { ComponentName.unflattenFromString(it) == expected }
    }
}
