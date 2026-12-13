package com.headscroll.billing

import android.util.Base64
import android.util.Log
import com.android.billingclient.api.Purchase
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * Vérifie qu'un achat est authentique avant d'accorder le Premium.
 *
 * v1 : vérification locale. Pour ajouter un backend plus tard, implémenter cette interface en
 * envoyant `purchase.purchaseToken` à votre serveur, qui interroge l'API Google Play Developer
 * (purchases.subscriptionsv2.get / purchases.products.get), puis la passer à [BillingRepository].
 */
interface PurchaseVerifier {
    suspend fun verify(purchase: Purchase): Boolean
}

/**
 * Vérification locale : si la clé publique de licence Play Console est fournie, contrôle la signature
 * RSA de l'achat (protège contre les faux achats injectés). Sans clé, fait confiance à Play Billing.
 */
class LocalPurchaseVerifier(base64PublicKey: String) : PurchaseVerifier {
    private val publicKey: PublicKey? = base64PublicKey.takeIf { it.isNotBlank() }?.let { key ->
        runCatching {
            val bytes = Base64.decode(key, Base64.DEFAULT)
            KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(bytes))
        }.onFailure { Log.e(TAG, "Clé de licence invalide", it) }.getOrNull()
    }

    override suspend fun verify(purchase: Purchase): Boolean {
        if (purchase.purchaseState == Purchase.PurchaseState.UNSPECIFIED_STATE) return false
        val key = publicKey ?: return true
        return runCatching {
            val sig = Signature.getInstance("SHA1withRSA")
            sig.initVerify(key)
            sig.update(purchase.originalJson.toByteArray())
            sig.verify(Base64.decode(purchase.signature, Base64.DEFAULT))
        }.getOrDefault(false)
    }

    private companion object {
        const val TAG = "PurchaseVerifier"
    }
}
