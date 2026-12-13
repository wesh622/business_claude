package com.headscroll.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import com.headscroll.appContainer
import com.headscroll.core.AppCatalog
import com.headscroll.core.Command
import com.headscroll.core.DetectorEvent

/**
 * Service d'accessibilité (§4.3) :
 * - écoute TYPE_WINDOW_STATE_CHANGED pour connaître l'application au premier plan ;
 * - simule les gestes via dispatchGesture().
 * Il ne lit pas le contenu des fenêtres (canRetrieveWindowContent=false).
 */
class HeadScrollAccessibilityService : AccessibilityService() {

    private lateinit var dispatcher: GestureDispatcher
    private lateinit var catalog: AppCatalog
    private var keyboardPackages: Set<String> = emptySet()

    override fun onServiceConnected() {
        super.onServiceConnected()
        dispatcher = GestureDispatcher(this)
        catalog = appContainer.appCatalog
        keyboardPackages = getSystemService(InputMethodManager::class.java)
            ?.enabledInputMethodList?.map { it.packageName }?.toSet().orEmpty()
        instance = this
        AccessibilityBridge.onConnectionChanged(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (catalog.isTransient(pkg) || pkg in keyboardPackages) return
        if (pkg != AccessibilityBridge.foregroundPackage.value) {
            // Changement d'app : on relâche un éventuel appui long en cours.
            if (::dispatcher.isInitialized) dispatcher.releaseHold()
            AccessibilityBridge.onForegroundChanged(pkg)
        }
    }

    /** Exécute un évènement du détecteur. Appelable depuis n'importe quel thread. */
    fun perform(event: DetectorEvent) {
        if (::dispatcher.isInitialized) dispatcher.handle(event)
    }

    /** Pour les boutons de test : déclenche une commande sans passer par la caméra. */
    fun performCommand(command: Command) {
        if (::dispatcher.isInitialized) dispatcher.handle(DetectorEvent.Triggered(command, com.headscroll.core.Direction.DOWN, 0))
    }

    fun releaseHold() {
        if (::dispatcher.isInitialized) dispatcher.releaseHold()
    }

    override fun onInterrupt() {
        releaseHold()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        releaseHold()
        if (instance === this) instance = null
        AccessibilityBridge.onConnectionChanged(false)
    }

    companion object {
        @Volatile
        var instance: HeadScrollAccessibilityService? = null
            private set
    }
}
