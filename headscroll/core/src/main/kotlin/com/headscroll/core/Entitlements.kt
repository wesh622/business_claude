package com.headscroll.core

/** Identifiants des produits Play Console. À créer avec exactement ces identifiants. */
object Products {
    /** Abonnement mensuel (2,99 €/mois, essai gratuit de 7 jours configuré sur l'offre). */
    const val PREMIUM_MONTHLY = "headscroll_premium_monthly"

    /** Achat unique à vie (14,99 €). */
    const val PREMIUM_LIFETIME = "headscroll_premium_lifetime"
}

enum class PurchaseStatus { PURCHASED, PENDING, OTHER }

/** Vue indépendante de la Play Billing Library d'un achat. */
data class PurchaseRecord(
    val productIds: List<String>,
    val status: PurchaseStatus,
    val isAcknowledged: Boolean,
    val isAutoRenewing: Boolean,
    val purchaseToken: String,
)

enum class PremiumSource { NONE, SUBSCRIPTION, LIFETIME }

data class PremiumStatus(
    val isPremium: Boolean,
    val source: PremiumSource,
    /** Un achat attend un paiement (ex. paiement en espèces) : pas encore de Premium. */
    val hasPendingPurchase: Boolean,
    /** Abonnement actif mais renouvellement annulé : Premium jusqu'à la fin de la période. */
    val subscriptionCancelled: Boolean = false,
) {
    companion object {
        val FREE = PremiumStatus(false, PremiumSource.NONE, hasPendingPurchase = false)
    }
}

/**
 * Calcule le statut Premium à partir des achats renvoyés par Play Billing (queryPurchasesAsync ne
 * renvoie que les abonnements actifs : un abonnement expiré disparaît, donc le Premium s'arrête).
 * Seuls les achats acceptés par le vérificateur doivent être passés ici.
 */
object Entitlements {
    fun resolve(purchases: List<PurchaseRecord>): PremiumStatus {
        val purchased = purchases.filter { it.status == PurchaseStatus.PURCHASED }
        val pending = purchases.any { it.status == PurchaseStatus.PENDING }
        val lifetime = purchased.any { Products.PREMIUM_LIFETIME in it.productIds }
        if (lifetime) return PremiumStatus(true, PremiumSource.LIFETIME, pending)
        val sub = purchased.firstOrNull { Products.PREMIUM_MONTHLY in it.productIds }
        if (sub != null) return PremiumStatus(true, PremiumSource.SUBSCRIPTION, pending, subscriptionCancelled = !sub.isAutoRenewing)
        return PremiumStatus(false, PremiumSource.NONE, pending)
    }
}
