package com.headscroll

import android.app.Application
import android.content.Context
import com.headscroll.billing.BillingRepository
import com.headscroll.billing.LocalPurchaseVerifier
import com.headscroll.core.AppCatalog
import com.headscroll.data.AppCatalogLoader
import com.headscroll.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class HeadScrollApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Vérification du statut d'achat au lancement (§7).
        container.billing.start()
    }
}

/** Dépendances partagées (injection manuelle, suffisante pour la taille du projet). */
class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings = SettingsRepository(context)
    val appCatalog: AppCatalog = AppCatalogLoader.load(context)
    val billing = BillingRepository(
        context = context,
        settings = settings,
        verifier = LocalPurchaseVerifier(BuildConfig.PLAY_LICENSE_KEY),
        scope = appScope,
    )
}

val Context.appContainer: AppContainer
    get() = (applicationContext as HeadScrollApp).container
