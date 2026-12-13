# HeadScroll

Application Android pour naviguer dans TikTok, YouTube Shorts et Instagram Reels **sans toucher l'écran** : mouvements de tête (gratuit) ou du regard (Premium), détectés en local par la caméra frontale.

| Mouvement | Action | Geste simulé |
|---|---|---|
| Tête en bas | Vidéo suivante | Swipe vers le haut |
| Tête en haut | Vidéo précédente | Swipe vers le bas |
| Tête à droite (maintenue) | Accélérer ×2 | Appui long sur la moitié droite, tant que la tête reste tournée |
| Tête à gauche | Pause / lecture | Tap au centre |

Ce sont les gestes par défaut : dans **Réglages → Mes gestes**, chaque mouvement peut déclencher n'importe quelle action (vidéo suivante/précédente, pause, accélérer, **J'aime** par double tap, ou rien), avec trois préréglages. C'est gratuit, et le mapping s'applique aussi au mode Yeux.

## État du projet

| Étape (§12) | État |
|---|---|
| 1. Squelette, onboarding, permissions | ✅ écrit |
| 2. AccessibilityService + gestes, boutons de test | ✅ écrit (boutons dans « Mode test ») |
| 3. CameraX + ML Kit + mode test | ✅ écrit |
| 4. `CommandDetector` + calibration → MVP gratuit | ✅ écrit, **logique testée** (38 tests) |
| 5. Réglages, optimisation batterie | ✅ écrit |
| 6. Mode regard MediaPipe | ✅ écrit |
| 7. Play Billing, écran Premium | ✅ Billing 8, simulation Premium en debug |
| 8. Confidentialité, divulgation, Play Store | ✅ release conforme, guide [`docs/release.md`](docs/release.md) |

**Ce qui a été vérifié :**
- le module `core` (détection, calibration, maths du regard, gestes, mapping, statut Premium) : 40 tests passent, dont **0 faux déclenchement sur 5 minutes** de visionnage simulé et une **latence < 300 ms** ;
- l'app compile (debug et release R8) et **fonctionne sur téléphone en mode tête** ;
- la release respecte les exigences Google Play actuelles : API 36, bibliothèques natives alignées sur 16 Ko, Billing 8, aucune permission réseau (voir [`docs/release.md`](docs/release.md)).

**Reste à tester sur appareil :** le mode Yeux (utiliser « Simuler Premium » dans un build debug), le double tap « J'aime », et les achats réels via la piste de test interne ([`docs/release.md`](docs/release.md) §3–4).

## Démarrer

1. Android Studio récent, JDK 17.
2. Ouvrir le dossier `headscroll/`. Android Studio crée `local.properties` (chemin du SDK).
3. Lancer sur un téléphone (Android 8+). Le premier build télécharge le modèle MediaPipe (`face_landmarker.task`, ≈ 3,6 Mo) dans `app/src/main/assets/` (tâche `downloadFaceModel`).
4. Publier : suivre [`docs/release.md`](docs/release.md) (signature, Play Console, produits Premium, déclarations).

Tests de la logique (sans SDK Android, quelques secondes) :

```bash
./gradlew coreTest        # depuis la racine (nécessite le SDK pour configurer :app)
cd core && ../gradlew test   # build indépendant, aucun SDK requis
```

## Architecture

```
core/                      Kotlin pur, sans Android — toute la logique testable
  CommandDetector.kt       seuils, zone morte, hystérésis, durée min., cooldown, appui long
  Filters.kt               Kalman 1D / moyenne glissante
  CalibrationSession.kt    calibration guidée (machine à états)
  GazeMath.kt              ratio iris / coins de l'œil, pose de tête, compensation
  Support.kt               repli regard→tête, limite quotidienne, géométrie des gestes, catalogue d'apps
  Entitlements.kt          statut Premium à partir des achats
  UserSettings.kt          réglages → configuration du détecteur
app/
  accessibility/           AccessibilityService, gestes (dispatchGesture), app au premier plan
  camera/                  CameraX + service au premier plan (type camera) + notification
  detection/head/          ML Kit (angles d'Euler)
  detection/gaze/          MediaPipe Face Landmarker (iris)
  detection/TrackingPipeline.kt   image → moteur → lissage → détecteur
  billing/                 Play Billing + interface PurchaseVerifier (serveur plus tard)
  data/                    DataStore (réglages, calibration), catalogue d'apps
  ui/                      Compose : onboarding, calibration, accueil, réglages, premium, test, confidentialité
  assets/compatible_apps.json   liste des apps compatibles (extensible)
```

### Choix techniques notables

- **Le sens des axes vient de la calibration.** ML Kit, MediaPipe et l'image miroir de la caméra frontale n'ont pas les mêmes conventions de signe ; plutôt que de les deviner, le détecteur apprend « où est le haut, la droite… » pendant la calibration.
- **Seuil relatif à l'amplitude calibrée** (60 % par défaut, réglé par le curseur « Sensibilité »), toujours au-dessus de la zone morte.
- **Appui long de durée inconnue** : segments de 400 ms enchaînés avec `StrokeDescription.continueStroke` (API 26+), le doigt virtuel reste posé jusqu'au relâchement (sécurité : 2 min max).
- **Compensation tête en mode regard** : coefficients mesurés pendant la calibration (« fixez le centre et tournez légèrement la tête »), donc sans hypothèse sur les conventions de l'appareil. Si la tête bouge trop (> 15°), la mesure est marquée non fiable.
- **Repli automatique regard → tête** si plus de 50 % des images sont non fiables sur 2 s ; nouvel essai du regard après 30 s.
- **Batterie** : 480×360, 15 i/s max (10 en mode économie), caméra coupée hors apps compatibles, écran éteint ou en pause.
- **Limite quotidienne gratuite** : codée, désactivée (`FeatureFlags.FREE_DAILY_LIMIT_ENABLED = false`).
- **Sécurité** : seule l'activité de lancement est exportée ; services non exportés ; `PendingIntent` immuables ; aucune permission réseau ; pas de sauvegarde cloud ; signature des achats vérifiable (clé de licence) ; secrets de signature hors du dépôt (`keystore.properties`, `*.jks` ignorés) ; journaux de débogage retirés en release.

## Configuration Play Console

| Produit | Type | Identifiant (exact) | Prix cible |
|---|---|---|---|
| Premium mensuel | Abonnement, forfait de base mensuel à renouvellement automatique + **offre « essai gratuit 7 jours »** (nouveaux clients) | `headscroll_premium_monthly` | 2,99 €/mois |
| Premium à vie | Produit intégré (unique) | `headscroll_premium_lifetime` | 14,99 € |

- Optionnel : coller la clé publique de licence (*Monétiser → Configuration des licences*) dans `~/.gradle/gradle.properties` : `headscroll.playLicenseKey=MIIB…` → la signature des achats est vérifiée localement.
- Vérification serveur plus tard : implémenter `PurchaseVerifier` (le jeton d'achat est envoyé à votre serveur, qui interroge l'API Google Play Developer).
- Déclarations : voir [`docs/play-console-accessibility.md`](docs/play-console-accessibility.md). Politique de confidentialité : [`docs/privacy-policy.md`](docs/privacy-policy.md) (à héberger, puis mettre l'URL dans la fiche).

## Limites connues et décisions à prendre

1. **Instagram : un tap coupe le son**, il ne met pas en pause (c'est l'appui long qui met en pause). Le cahier des charges impose un tap générique ; à décider : accepter, ou ajouter un profil de geste par app dans `compatible_apps.json`.
2. **YouTube entier est « compatible »**, pas seulement Shorts : sans lire le contenu de l'écran (ce qu'on s'interdit pour la conformité), on ne peut pas distinguer Shorts d'une vidéo classique. L'utilisateur peut mettre en pause via la notification.
3. **« Vitesse d'accélération » (Premium)** : impossible de façon générique, parce que l'appui long donne la vitesse choisie par chaque app (×2). Premium = mode Yeux + réglage fin ; les gestes personnalisés sont gratuits.
4. **Play Billing** : version 8.3.0, valable jusqu'en août 2027. Google impose ensuite une version minimale plus récente.
5. **Adresse de contact** à renseigner dans `LegalTexts.kt` et `docs/privacy-policy.md` (obligatoire avant publication).
6. **J'aime (double tap)** : sur TikTok et Reels, un double tap ajoute un « J'aime » mais ne l'enlève jamais. Sur YouTube Shorts, le comportement dépend de la version de l'app.
6. **Textes en français uniquement** (dans le code Compose) ; à extraire dans `strings.xml` pour traduire.
