package com.headscroll.ui.premium

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.headscroll.appContainer
import com.headscroll.billing.PremiumProduct
import com.headscroll.core.PremiumSource
import com.headscroll.core.Products
import com.headscroll.ui.common.ScreenScaffold
import com.headscroll.ui.common.findActivity
import kotlinx.coroutines.launch

/** Premium (§6.5, §7) : avantages, achat, restauration. */
@Composable
fun PremiumScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val billing = context.appContainer.billing
    val scope = rememberCoroutineScope()
    val status by billing.status.collectAsStateWithLifecycle()
    val offers by billing.offers.collectAsStateWithLifecycle()
    val connected by billing.connected.collectAsStateWithLifecycle()

    fun buy(product: PremiumProduct) {
        val activity = context.findActivity() ?: return
        val result = billing.launchPurchase(activity, product)
        if (result == null) Toast.makeText(context, "Offre indisponible pour le moment. Réessayez plus tard.", Toast.LENGTH_LONG).show()
    }

    ScreenScaffold(title = "HeadScroll Premium", onBack = onBack) {
        Text("Contrôlez vos vidéos avec les yeux", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("👁  Mode regard : la tête reste immobile, seuls les yeux bougent")
                Text("🎛  Gestes personnalisés : choisissez l'action de chaque mouvement")
                Text("⚙️  Réglages avancés de la détection")
                Text("♾  Aucune limite d'utilisation")
            }
        }

        if (status.isPremium) {
            Text("✓ Premium actif", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
            when {
                status.source == PremiumSource.LIFETIME -> Text("Achat à vie. Merci !")
                status.subscriptionCancelled -> Text("Abonnement résilié : Premium reste actif jusqu'à la fin de la période payée.")
                status.source == PremiumSource.SUBSCRIPTION -> Text("Abonnement mensuel actif.")
            }
            if (status.source == PremiumSource.SUBSCRIPTION) {
                OutlinedButton(
                    onClick = {
                        val uri = Uri.parse("https://play.google.com/store/account/subscriptions?sku=${Products.PREMIUM_MONTHLY}&package=${context.packageName}")
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Gérer l'abonnement") }
            }
        } else {
            val o = offers
            if (status.hasPendingPurchase) {
                Text("Un achat est en attente de paiement. Premium s'activera dès sa confirmation.", color = MaterialTheme.colorScheme.tertiary)
            }
            Button(
                onClick = { buy(PremiumProduct.MONTHLY) },
                enabled = o?.monthly != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                val price = o?.monthlyPrice ?: "2,99 €"
                Text(if (o?.monthlyHasFreeTrial == true) "7 jours gratuits, puis $price/mois" else "S'abonner – $price/mois")
            }
            OutlinedButton(
                onClick = { buy(PremiumProduct.LIFETIME) },
                enabled = o?.lifetime != null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Acheter à vie – ${o?.lifetimePrice ?: "14,99 €"}") }
            if (!connected) {
                Text("Connexion à Google Play…", style = MaterialTheme.typography.bodySmall)
            }
            Text(
                "Abonnement renouvelé automatiquement chaque mois, résiliable à tout moment dans Google Play. " +
                    "L'essai gratuit est réservé aux nouveaux abonnés.",
                style = MaterialTheme.typography.bodySmall,
            )
        }

        TextButton(
            onClick = {
                scope.launch {
                    val ok = billing.refreshPurchases()
                    val msg = when {
                        !ok -> "Google Play est injoignable. Réessayez plus tard."
                        billing.status.value.isPremium -> "Achats restaurés : Premium actif."
                        else -> "Aucun achat trouvé pour ce compte Google."
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Restaurer mes achats") }
    }
}
