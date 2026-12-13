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
import kotlinx.coroutines.flow.asStateFlow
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
        .build()

    private val _status = MutableStateFlow(PremiumStatus.FREE)
    val status: StateFlow<PremiumStatus> = _status.asStateFlow()

    private val _offers = MutableStateFlow<PremiumOffers?>(null)
    val offers: StateFlow<PremiumOffers?> = _offers.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private var retryDelayMs = 1_000L

    fun start() {
        scope.launch {
            // Statut connu hors ligne en attendant la réponse de Google Play.
            if (settings.cachedPremium.first()) {
                _status.value = PremiumStatus(isPremium = true, source = PremiumSource.NONE, hasPendingPurchase = false)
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
                    retryDelayMs = 1_000L
                    scope.launch {
                        refreshOffers()
                        refreshPurchases()
                    }
                } else {
                    Log.w(TAG, "Billing indisponible : ${result.debugMessage}")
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
        _status.value = status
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
