# Déclaration du service d'accessibilité — Play Console

Google examine chaque app qui utilise `AccessibilityService`. C'est le **premier risque de refus** (§13 du cahier des charges). Ce document prépare les deux éléments demandés.

## 1. Ce qui est déjà en place dans l'app

| Exigence Google Play | Où c'est fait |
|---|---|
| Divulgation bien visible **dans l'app**, avant l'activation, distincte de la description Play Store | Onboarding, page « Service d'accessibilité » (`OnboardingScreen.kt`, texte `LegalTexts.ACCESSIBILITY_DISCLOSURE`) |
| Consentement **explicite** (action positive de l'utilisateur) | Case à cocher + bouton « J'accepte » ; bouton « Refuser » toujours disponible |
| L'utilisateur peut refuser et changer d'avis | « Refuser » mène à la suite ; l'accueil propose de recommencer |
| Accès minimal | `canRetrieveWindowContent="false"` : le contenu de l'écran n'est pas lu. Seul l'évènement `typeWindowStateChanged` est écouté |
| `isAccessibilityTool` | Déclaré `false` : HeadScroll n'est pas conçu **principalement** pour les personnes en situation de handicap, d'où l'obligation de divulgation et de déclaration |
| Description du service dans les réglages système | `@string/accessibility_service_description` |

## 2. Formulaire Play Console (Contenu de l'application → Accessibilité)

**Votre application utilise-t-elle l'API AccessibilityService ?** Oui.

**L'application est-elle un outil d'accessibilité (isAccessibilityTool) ?** Non.

**Décrivez la fonctionnalité principale qui utilise l'API (texte proposé) :**

> HeadScroll permet de contrôler les vidéos courtes (TikTok, YouTube Shorts, Instagram Reels) sans toucher l'écran, par des mouvements de tête ou du regard détectés localement par la caméra frontale. L'API AccessibilityService est indispensable à cette fonction principale pour deux usages uniquement : (1) simuler les gestes de l'utilisateur avec dispatchGesture (glisser vers le haut ou le bas pour changer de vidéo, toucher pour mettre en pause, double toucher pour « J'aime », appui long pour accélérer ; l'utilisateur choisit quel mouvement déclenche quel geste) ; (2) recevoir l'évènement TYPE_WINDOW_STATE_CHANGED pour savoir si l'une de ces applications est au premier plan, afin d'allumer la caméra uniquement dans celles-ci et de l'éteindre ailleurs. L'application ne lit pas le contenu des fenêtres (canRetrieveWindowContent=false), ne collecte, ne stocke ni ne partage aucune donnée personnelle ou sensible via cette API. Aucune donnée ne quitte l'appareil.

**Données collectées via l'API :** aucune.

**Vidéo de démonstration** (souvent demandée) : enregistrer l'écran pendant l'onboarding (divulgation → consentement → activation dans les réglages), puis une session TikTok contrôlée par la tête, avec la notification caméra visible. Mettre la vidéo en non répertorié sur YouTube et coller le lien.

## 3. Autres déclarations liées

- **Sécurité des données** : « Aucune donnée collectée », « Aucune donnée partagée ». Les données traitées localement et jamais transmises n'ont pas à être déclarées comme collectées. L'app n'a **pas** la permission `INTERNET` (retirée du manifeste, y compris celle qu'ajoute la télémétrie de ML Kit) : c'est vérifiable par Google.
- **Service au premier plan** (Android 14+, Contenu de l'application → Services de premier plan) : type `camera`. Justification : « Analyse de l'orientation de la tête pendant que l'utilisateur regarde des vidéos dans une autre application ; la caméra est coupée dès que l'utilisateur quitte ces applications ; notification permanente avec boutons Pause et Arrêter. » Joindre la même vidéo.
- **Permission caméra** : justifiée par la fonction principale.

## 4. Si Google refuse

Les motifs habituels et la réponse :
- *« Divulgation insuffisante »* → vérifier que la page apparaît **avant** l'ouverture des réglages d'accessibilité (c'est le cas) et que le texte cite les deux usages.
- *« Usage non essentiel »* → insister : sans gestes simulés, l'app n'a aucune fonction (il n'existe pas d'autre API Android pour agir dans une autre application).
