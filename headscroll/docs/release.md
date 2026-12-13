# Publier HeadScroll sur Google Play et activer le Premium

Les achats Google Play **ne marchent jamais** dans une app installée depuis Android Studio : Google Play ne connaît que les apps qu'il a lui-même distribuées. Pour que le bouton « Commencer l'essai gratuit » fonctionne, il faut passer par la Play Console (piste de **test interne**, gratuite et validée en quelques minutes).

En attendant, les builds **debug** ont un interrupteur « Simuler Premium » en bas de l'écran Premium. Il sert à tester le mode Yeux. Il est absent de la version publiée : R8 supprime ce code, ce qui a été vérifié dans le `.dex` de la release.

## 1. Clé de signature (une seule fois, à ne jamais perdre)

> ✅ Déjà générée le 13/12/2026 : `headscroll-upload.jks` + `keystore.properties` (ignorés par git), avec une copie de sauvegarde dans `~/HeadScroll-release/`. Les commandes ci-dessous ne servent qu'à la recréer.

```bash
cd headscroll
keytool -genkeypair -v -keystore headscroll-upload.jks -alias upload \
  -keyalg RSA -keysize 4096 -validity 10000
```

Créer `headscroll/keystore.properties`. Le fichier est ignoré par git, ne jamais le committer :

```properties
storeFile=headscroll-upload.jks
storePassword=…
keyAlias=upload
keyPassword=…
```

Sauvegarder le `.jks` et les mots de passe hors du dépôt, dans un gestionnaire de mots de passe. Activer **Play App Signing** à la première mise en ligne : Google garde la clé de distribution et ce fichier n'est que la clé d'*upload*, qui peut être réinitialisée en cas de perte.

## 2. Construire le bundle

```bash
./gradlew :app:bundleRelease
# → app/build/outputs/bundle/release/app-release.aab
```

Avant chaque nouvelle version, incrémenter `versionCode` (et `versionName`) dans `app/build.gradle.kts`.

Ce que la release respecte déjà, vérifié sur le build :

| Exigence Google Play (déc. 2026) | État |
|---|---|
| `targetSdk` 36 (Android 16) pour les nouvelles apps | ✅ |
| Bibliothèques natives alignées sur 16 Ko (Android 15+) | ✅ (MediaPipe 0.10.33, `zipalign -P 16` OK) |
| Play Billing Library ≥ 8 | ✅ 8.3.0 |
| R8 + réduction des ressources, `debuggable=false` | ✅ |
| Aucune permission réseau | ✅ (`INTERNET` retirée, y compris celle de ML Kit) |
| Sauvegarde cloud / transfert désactivés (données locales uniquement) | ✅ |
| Divulgation + consentement avant le service d'accessibilité | ✅ |

## 3. Play Console : créer l'app

1. **Créer l'application** : nom « HeadScroll », langue par défaut français, *Application*, *Gratuite* (les achats intégrés restent possibles).
2. **Tester et publier → Test interne** : créer une version, envoyer `app-release.aab`, ajouter une liste de testeurs avec ton adresse Gmail, publier. Ouvrir le **lien d'inscription** sur le téléphone, accepter, puis installer depuis le Play Store. Désinstaller d'abord la version Android Studio, sinon les signatures sont différentes.
3. **Paramètres → Test de licence** : ajouter la même adresse. Les achats deviennent fictifs (carte de test, aucun débit), et l'abonnement se renouvelle toutes les 5 minutes au lieu de tous les mois.

## 4. Play Console : créer les produits Premium

Il faut un compte marchand (*Monétiser → Configuration des paiements*). Il est gratuit.

| Où | Identifiant (exact, non modifiable ensuite) | Réglage |
|---|---|---|
| Monétiser → Abonnements | `headscroll_premium_monthly` | Forfait de base « mensuel », renouvellement automatique, 2,99 €. Ajouter une **offre** « essai gratuit », phase gratuite de 7 jours, éligibilité « nouveaux clients ». **Activer** le forfait et l'offre. |
| Monétiser → Produits intégrés | `headscroll_premium_lifetime` | Produit unique, 14,99 €. **Activer**. |

Les produits mettent parfois quelques heures à apparaître. Si l'écran Premium affiche « Les offres ne sont pas encore disponibles… », c'est l'une de ces trois causes : app non installée depuis le Play Store, produits pas encore actifs, ou compte non inscrit au test.

Facultatif, mais recommandé : copier la clé publique (*Monétiser → Configuration des licences*) dans `~/.gradle/gradle.properties` :

```properties
headscroll.playLicenseKey=MIIBIjANBgkqh…
```

L'app vérifie alors la signature RSA de chaque achat, ce qui rejette les faux achats injectés.

## 5. Contenu de l'application (obligatoire avant la production)

- **Politique de confidentialité** : https://wesh622.github.io/business_claude/privacy.html (branche `gh-pages`). Fiche Play Store prête dans [`store/listing.md`](store/listing.md).
- **Accessibilité**, **Services de premier plan** (type `camera`) et **Sécurité des données** : textes prêts dans [`play-console-accessibility.md`](play-console-accessibility.md).
- **Classification du contenu** : questionnaire, sans violence ni contenu généré par d'autres utilisateurs, donc PEGI 3.
- **Public cible** : 13 ans et plus. Les apps vidéo visées ne s'adressent pas aux enfants, ce qui évite les règles « Familles ».
- **Publicités** : non.
- **Fiche Play Store** : icône 512×512, bannière 1024×500, au moins 2 captures d'écran (accueil, réglages des gestes, Premium), description courte et description complète. La description ne remplace pas la divulgation dans l'app.

## 6. Nouveau compte développeur personnel

Les comptes personnels créés après novembre 2023 doivent faire un **test fermé avec au moins 12 testeurs pendant 14 jours** avant de pouvoir demander l'accès à la production. Le test interne (point 3) ne compte pas : il faut créer une piste « Test fermé » en parallèle.

## 7. Plus tard : vérification serveur

Pour une protection plus forte contre la fraude, implémenter `PurchaseVerifier` : envoyer `purchaseToken` à un petit serveur qui interroge l'API Google Play Developer (`purchases.subscriptionsv2.get`). Ce serveur demandera de rajouter la permission `INTERNET` et de mettre à jour la politique de confidentialité et la fiche « Sécurité des données ».
