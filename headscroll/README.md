# HeadScroll

Application Android pour naviguer dans TikTok, YouTube Shorts et Instagram Reels **sans toucher l'écran** : mouvements de tête (gratuit) ou du regard (Premium), détectés en local par la caméra frontale.

| Mouvement | Action | Geste simulé |
|---|---|---|
| Tête en bas | Vidéo suivante | Swipe vers le haut |
| Tête en haut | Vidéo précédente | Swipe vers le bas |
| Tête à droite (maintenue) | Accélérer ×2 | Appui long sur la moitié droite, tant que la tête reste tournée |
| Tête à gauche | Pause / lecture | Tap au centre |

## État du projet

| Étape (§12) | État |
|---|---|
| 1. Squelette, onboarding, permissions | ✅ écrit |
| 2. AccessibilityService + gestes, boutons de test | ✅ écrit (boutons dans « Mode test ») |
| 3. CameraX + ML Kit + mode test | ✅ écrit |
| 4. `CommandDetector` + calibration → MVP gratuit | ✅ écrit, **logique testée** (38 tests) |
| 5. Réglages, optimisation batterie | ✅ écrit |
| 6. Mode regard MediaPipe | ✅ écrit |
| 7. Play Billing, écran Premium | ✅ écrit |
| 8. Confidentialité, divulgation, Play Store | ✅ textes et formulaires prêts (`docs/`) |

**Ce qui a été vérifié :** le module `core` (toute la logique de détection, calibration, maths du regard, gestes, statut Premium) compile et ses 38 tests passent, dont :
- pas de double déclenchement, cooldown, zone morte, hystérésis, durée minimale ;
- **0 faux déclenchement sur 5 minutes** de visionnage simulé (dérive + bruit réalistes, avec le vrai filtre de lissage) ;
- **latence < 300 ms** entre le début du mouvement et la commande, lissage compris.

**Ce qui n'a pas encore été vérifié :** le module `app` n'a **pas encore été compilé** (l'environnement de développement n'avait pas accès au SDK Android). Il faut l'ouvrir dans Android Studio, corriger les éventuelles erreurs de compilation, puis suivre [`docs/test-plan.md`](docs/test-plan.md) sur un vrai téléphone.

## Démarrer

1. Android Studio récent, JDK 17.
2. Ouvrir le dossier `headscroll/`. Android Studio crée `local.properties` (chemin du SDK).
3. Lancer sur un téléphone (Android 8+). Le premier build télécharge le modèle MediaPipe (`face_landmarker.task`, ≈ 3,6 Mo) dans `app/src/main/assets/` (tâche `downloadFaceModel`).
4. Mettre à jour les dépendances : les versions de `gradle/libs.versions.toml` sont volontairement des versions stables éprouvées ; utiliser l'assistant de mise à jour d'Android Studio et passer `compileSdk`/`targetSdk` à la dernière API stable.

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
3. **« Vitesse d'accélération » (Premium)** : non réalisable de façon générique — l'appui long donne la vitesse choisie par chaque app (×2). Remplacé par « gestes personnalisés » + réglage de la durée minimale du mouvement. À valider.
4. **Versions des bibliothèques** : stables mais pas les toutes dernières (voir « Démarrer » point 4). Play Billing 7.1.1 : Google impose régulièrement une version minimale ; passer à la 8.x demandera d'adapter `queryProductDetails` (nouveau type de résultat) dans `BillingRepository`.
5. **Adresse de contact** à renseigner dans `LegalTexts.kt` et `docs/privacy-policy.md`.
6. **Textes en français uniquement** (dans le code Compose) ; à extraire dans `strings.xml` pour traduire.
