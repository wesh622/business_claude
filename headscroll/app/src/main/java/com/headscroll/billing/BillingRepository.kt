package com.headscroll.billing

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.headscroll.BuildConfig
import com.headscroll.core.Entitlements
import com.headscroll.core.PremiumSource
import com.headscroll.core.PremiumStatus
import com.headscroll.core.Products
import com.headscroll.core.PurchaseRecord
import com.headscroll.core.PurchaseStatus
import com.headscroll.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Offres affichées sur l'écran Premium (prix localisés fournis par Google Play). */
data class PremiumOffers(
    val monthly: ProductDetails?,
    val monthlyOfferToken: String?,
    val monthlyPrice: String?,
    val monthlyHasFreeTrial: Boolean,
    val lifetime: ProductDetails?,
    val lifetimePrice: String?,
)

enum class PremiumProduct { MONTHLY, LIFETIME }

enum class BillingProblem {
    /** Google Play absent, compte non connecté ou service indisponible. */
    PLAY_UNAVAILABLE,

    /**
     * Google Play répond mais ne connaît pas les produits : app non installée depuis le Play Store
     * (build Android Studio), produits pas encore créés/activés dans la Play Console, ou compte non testeur.
     */
    PRODUCTS_NOT_FOUND,
}

/**
 * Google Play Billing : produits, achat, restauration et expiration (§7).
 * Pas de backend en v1 : la vérification passe par [PurchaseVerifier].
 */
class BillingRepository(
    context: Context,
    private val settings: SettingsRepository,
    private val verifier: PurchaseVerifier,
    private val scope: CoroutineScope,
) : PurchasesUpdatedListener {

    private val client: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    /** Statut issu de Google Play (seule source de vérité en release). */
    private val playStatus = MutableStateFlow(PremiumStatus.FREE)

    /**
     * Statut Premium utilisé par l'app. Dans les builds debug uniquement, un interrupteur permet de
     * simuler Premium sans Google Play (l'app installée par Android Studio ne peut pas acheter).
     * En release, BuildConfig.DEBUG est une constante fausse : la branche est supprimée par R8.
     */
    val status: StateFlow<PremiumStatus> = if (BuildConfig.DEBUG) {
        combine(playStatus, settings.debugPremium) { play, simulated ->
            if (simulated && !play.isPremium) PremiumStatus(true, PremiumSource.NONE, hasPendingPurchase = false) else play
        }.stateIn(scope, SharingStarted.Eagerly, PremiumStatus.FREE)
    } else {
        playStatus.asStateFlow()
    }

    /** Problème de connexion à Google Play, à expliquer à l'utilisateur (null = aucun). */
    private val _billingProblem = MutableStateFlow<BillingProblem?>(null)
    val billingProblem: StateFlow<BillingProblem?> = _billingProblem.asStateFlow()

    private val _offers = MutableStateFlow<PremiumOffers?>(null)
    val offers: StateFlow<PremiumOffers?> = _offers.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private var retryDelayMs = 1_000L

    fun start() {
        scope.launch {
            // Statut connu hors ligne en attendant la réponse de Google Play.
            if (settings.cachedPremium.first()) {
                playStatus.value = PremiumStatus(isPremium = true, source = PremiumSource.NONE, hasPendingPurchase = false)
            }
            connect()
        }
    }

    private fun connect() {
        if (client.isReady) return
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    _connected.value = true
                    _billingProblem.value = null
                    retryDelayMs = 1_000L
                    scope.launch {
                        refreshOffers()
                        refreshPurchases()
                    }
                } else {
                    Log.w(TAG, "Billing indisponible : ${result.responseCode}")
                    _billingProblem.value = BillingProblem.PLAY_UNAVAILABLE
                }
            }

            override fun onBillingServiceDisconnected() {
                _connected.value = false
                scope.launch {
                    delay(retryDelayMs)
                    retryDelayMs = (retryDelayMs * 2).coerceAtMost(60_000L)
                    connect()
                }
            }
        })
    }

    suspend fun refreshOffers() {
        val subs = client.queryProductDetails(
            QueryProductDetailsParams.newBuilder().setProductList(
                listOf(product(Products.PREMIUM_MONTHLY, ProductType.SUBS)),
            ).build(),
        ).productDetailsList?.firstOrNull()
        val lifetime = client.queryProductDetails(
            QueryProductDetailsParams.newBuilder().setProductList(
                listOf(product(Products.PREMIUM_LIFETIME, ProductType.INAPP)),
            ).build(),
        ).productDetailsList?.firstOrNull()

        // L'offre d'essai gratuit (7 jours) n'est renvoyée que si l'utilisateur y a encore droit.
        val offersList = subs?.subscriptionOfferDetails.orEmpty()
        val trialOffer = offersList.firstOrNull { offer ->
            offer.pricingPhases.pricingPhaseList.any { it.priceAmountMicros == 0L }
        }
        val chosen = trialOffer ?: offersList.firstOrNull { it.offerId == null } ?: offersList.firstOrNull()
        val recurringPrice = chosen?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice

        _billingProblem.value = if (subs == null && lifetime == null) BillingProblem.PRODUCTS_NOT_FOUND else null
        _offers.value = PremiumOffers(
            monthly = subs,
            monthlyOfferToken = chosen?.offerToken,
            monthlyPrice = recurringPrice,
            monthlyHasFreeTrial = trialOffer != null,
            lifetime = lifetime,
            lifetimePrice = lifetime?.oneTimePurchaseOfferDetails?.formattedPrice,
        )
    }

    /**
     * Relit les achats auprès de Google Play : sert au lancement, à la restauration et détecte
     * l'expiration (un abonnement expiré n'est plus renvoyé). Retourne faux si Play est injoignable.
     */
    suspend fun refreshPurchases(): Boolean {
        if (!client.isReady) {
            connect()
            return false
        }
        val subs = client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(ProductType.SUBS).build())
        val inApp = client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(ProductType.INAPP).build())
        if (subs.billingResult.responseCode != BillingClient.BillingResponseCode.OK ||
            inApp.billingResult.responseCode != BillingClient.BillingResponseCode.OK
        ) {
            return false // on garde le statut en cache
        }
        applyPurchases(subs.purchasesList + inApp.purchasesList)
        return true
    }

    fun launchPurchase(activity: Activity, product: PremiumProduct): BillingResult? {
        val offers = _offers.value ?: return null
        val params = when (product) {
            PremiumProduct.MONTHLY -> {
                val details = offers.monthly ?: return null
                val token = offers.monthlyOfferToken ?: return null
                BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).setOfferToken(token).build()
            }
            PremiumProduct.LIFETIME -> {
                val details = offers.lifetime ?: return null
                BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).build()
            }
        }
        return client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(params)).build())
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        if (result.responseCode == BillingClient.BillingResponseCode.OK ||
            result.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED
        ) {
            // On relit tous les achats pour calculer le statut global.
            scope.launch { refreshPurchases() }
        }
    }

    private suspend fun applyPurchases(purchases: List<Purchase>) {
        val verified = purchases.filter { verifier.verify(it) }
        for (p in verified) {
            if (p.purchaseState == Purchase.PurchaseState.PURCHASED && !p.isAcknowledged) {
                // Sans accusé de réception sous 3 jours, Google rembourse automatiquement l'achat.
                val ack = client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build())
                if (ack.responseCode != BillingClient.BillingResponseCode.OK) Log.w(TAG, "Acknowledge échoué : ${ack.debugMessage}")
            }
        }
        val status = Entitlements.resolve(verified.map { it.toRecord() })
        playStatus.value = status
        settings.setCachedPremium(status.isPremium)
    }

    private fun Purchase.toRecord() = PurchaseRecord(
        productIds = products,
        status = when (purchaseState) {
            Purchase.PurchaseState.PURCHASED -> PurchaseStatus.PURCHASED
            Purchase.PurchaseState.PENDING -> PurchaseStatus.PENDING
            else -> PurchaseStatus.OTHER
        },
        isAcknowledged = isAcknowledged,
        isAutoRenewing = isAutoRenewing,
        purchaseToken = purchaseToken,
    )

    private fun product(id: String, type: String) =
        QueryProductDetailsParams.Product.newBuilder().setProductId(id).setProductType(type).build()

    private companion object {
        const val TAG = "Billing"
    }
}
