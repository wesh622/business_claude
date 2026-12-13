package com.headscroll.ui.premium

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.headscroll.BuildConfig
import com.headscroll.appContainer
import com.headscroll.billing.BillingProblem
import com.headscroll.billing.PremiumProduct
import com.headscroll.core.PremiumSource
import com.headscroll.core.Products
import com.headscroll.ui.common.GradientButton
import com.headscroll.ui.common.IconBadge
import com.headscroll.ui.common.Pill
import com.headscroll.ui.common.ScreenScaffold
import com.headscroll.ui.common.SectionCard
import com.headscroll.ui.common.findActivity
import com.headscroll.ui.theme.HsBrushes
import com.headscroll.ui.theme.HsColors
import kotlinx.coroutines.launch

/** Premium (§6.5, §7) : avantages, choix de l'offre, achat via Google Play, restauration. */
@Composable
fun PremiumScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = context.appContainer
    val billing = container.billing
    val scope = rememberCoroutineScope()
    val status by billing.status.collectAsStateWithLifecycle()
    val offers by billing.offers.collectAsStateWithLifecycle()
    val connected by billing.connected.collectAsStateWithLifecycle()
    val problem by billing.billingProblem.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf(PremiumProduct.MONTHLY) }

    fun buy(product: PremiumProduct) {
        val activity = context.findActivity() ?: return
        val result = billing.launchPurchase(activity, product)
        if (result == null) Toast.makeText(context, "Offre indisponible pour le moment. Réessayez plus tard.", Toast.LENGTH_LONG).show()
    }

    ScreenScaffold(title = "", onBack = onBack) {
        Hero(isPremium = status.isPremium)

        SectionCard {
            Feature(Icons.Rounded.Visibility, HsColors.Pink, "Contrôle par les yeux", "La tête reste immobile, un regard suffit pour changer de vidéo.")
            Feature(Icons.Rounded.Tune, HsColors.Cyan, "Réglage fin de la détection", "Durée minimale du mouvement, zone neutre du regard.")
            Feature(Icons.Rounded.AllInclusive, HsColors.Mint, "Toutes les nouveautés Premium", "Les prochaines fonctions avancées incluses.")
            Feature(Icons.Rounded.Favorite, HsColors.Amber, "Soutenir un développeur indépendant", "Sans publicité, sans traceur, pour de bon.")
        }

        if (status.isPremium) {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = HsColors.Mint)
                    Text("Premium actif", style = MaterialTheme.typography.titleMedium, color = HsColors.Mint)
                }
                Text(
                    when {
                        status.source == PremiumSource.LIFETIME -> "Achat à vie. Merci pour votre soutien !"
                        status.subscriptionCancelled -> "Abonnement résilié : Premium reste actif jusqu'à la fin de la période payée."
                        status.source == PremiumSource.SUBSCRIPTION -> "Abonnement mensuel actif."
                        else -> "Premium actif sur cet appareil."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (status.source == PremiumSource.SUBSCRIPTION) {
                    OutlinedButton(
                        onClick = {
                            val uri = Uri.parse("https://play.google.com/store/account/subscriptions?sku=${Products.PREMIUM_MONTHLY}&package=${context.packageName}")
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                            } catch (_: ActivityNotFoundException) {
                                Toast.makeText(context, "Ouvrez Google Play > Paiements et abonnements.", Toast.LENGTH_LONG).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Gérer l'abonnement") }
                }
            }
        } else {
            val o = offers
            if (status.hasPendingPurchase) {
                Pill("Achat en attente de paiement", HsColors.Amber)
            }
            PlanCard(
                title = "Mensuel",
                price = "${o?.monthlyPrice ?: "2,99 €"} / mois",
                detail = if (o?.monthlyHasFreeTrial != false) "7 jours gratuits, puis renouvellement mensuel" else "Sans engagement, résiliable à tout moment",
                badge = if (o?.monthlyHasFreeTrial != false) "Essai gratuit" else null,
                selected = selected == PremiumProduct.MONTHLY,
                onClick = { selected = PremiumProduct.MONTHLY },
            )
            PlanCard(
                title = "À vie",
                price = o?.lifetimePrice ?: "14,99 €",
                detail = "Un seul paiement, Premium pour toujours",
                badge = "Meilleure offre",
                selected = selected == PremiumProduct.LIFETIME,
                onClick = { selected = PremiumProduct.LIFETIME },
            )
            val available = when (selected) {
                PremiumProduct.MONTHLY -> o?.monthly != null
                PremiumProduct.LIFETIME -> o?.lifetime != null
            }
            GradientButton(
                text = when {
                    selected == PremiumProduct.MONTHLY && o?.monthlyHasFreeTrial == true -> "Commencer l'essai gratuit"
                    selected == PremiumProduct.MONTHLY -> "S'abonner"
                    else -> "Acheter Premium à vie"
                },
                subtitle = if (!available) "Indisponible pour le moment" else null,
                enabled = available,
                onClick = { buy(selected) },
            )
            BillingHelp(connected = connected, problem = problem)
            Text(
                "Paiement sécurisé par Google Play. L'abonnement se renouvelle automatiquement chaque mois au prix indiqué " +
                    "et peut être résilié à tout moment dans Google Play > Paiements et abonnements, au moins 24 h avant le " +
                    "renouvellement. L'essai gratuit est réservé aux nouveaux abonnés ; sans résiliation pendant l'essai, " +
                    "l'abonnement payant démarre à sa fin.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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

        if (BuildConfig.DEBUG) DebugPremiumCard()
    }
}

@Composable
private fun Hero(isPremium: Boolean) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(HsBrushes.BrandWide),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Visibility, contentDescription = null, tint = Color.White, modifier = Modifier.size(44.dp))
        }
        Pill("HeadScroll Premium", HsColors.Pink)
        Text(
            if (isPremium) "Merci, vous êtes Premium" else "Un regard suffit",
            style = MaterialTheme.typography.headlineLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            "Faites défiler vos vidéos avec les yeux, sans bouger la tête ni toucher l'écran.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Feature(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, title: String, detail: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon, tint)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PlanCard(title: String, price: String, detail: String, badge: String?, selected: Boolean, onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.large
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) HsColors.Violet.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) HsColors.Violet else MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .border(2.dp, if (selected) HsColors.Violet else MaterialTheme.colorScheme.outline, CircleShape)
                .padding(5.dp)
                .clip(CircleShape)
                .background(if (selected) HsColors.Violet else Color.Transparent),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (badge != null) Pill(badge, HsColors.Mint)
            }
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(price, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

/** Explique pourquoi l'achat est impossible (cas typique : app installée depuis Android Studio). */
@Composable
private fun BillingHelp(connected: Boolean, problem: BillingProblem?) {
    val text = when {
        problem == BillingProblem.PRODUCTS_NOT_FOUND ->
            "Les offres ne sont pas encore disponibles. Les achats fonctionnent uniquement avec l'application installée depuis le Google Play Store."
        problem == BillingProblem.PLAY_UNAVAILABLE ->
            "Google Play est indisponible : vérifiez que le Play Store est installé et qu'un compte Google est connecté."
        !connected -> "Connexion à Google Play…"
        else -> return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Uniquement dans les builds debug : simuler Premium pour tester le mode regard sans Google Play. */
@Composable
private fun DebugPremiumCard() {
    val context = LocalContext.current
    val settings = context.appContainer.settings
    val scope = rememberCoroutineScope()
    val simulated by settings.debugPremium.collectAsStateWithLifecycle(initialValue = false)
    SectionCard(title = "Développeur (build debug)", icon = Icons.Rounded.BugReport, accent = HsColors.Amber) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Simuler Premium", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Pour tester le mode regard. Absent de la version publiée.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = simulated, onCheckedChange = { v -> scope.launch { settings.setDebugPremium(v) } })
        }
    }
}
