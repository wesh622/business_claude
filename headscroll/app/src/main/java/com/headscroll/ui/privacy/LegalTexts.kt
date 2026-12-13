package com.headscroll.ui.privacy

/**
 * Textes légaux affichés dans l'app. Même contenu que docs/privacy-policy.md (lien de la fiche Play Store).
 * Version en ligne : https://wesh622.github.io/business_claude/privacy.html
 */
object LegalTexts {
    /** Contact public. Quand l'adresse dédiée existera : l'ajouter ici, dans docs/privacy-policy.md et sur gh-pages. */
    const val CONTACT = "https://github.com/wesh622/business_claude/issues"

    /**
     * Divulgation « bien visible » exigée par Google Play avant l'activation du service d'accessibilité.
     * Doit être affichée dans l'app, hors description Play Store, et suivie d'un consentement explicite.
     */
    val ACCESSIBILITY_DISCLOSURE = """
HeadScroll utilise l'API des services d'accessibilité d'Android (AccessibilityService).

Pourquoi ?
• Pour simuler des gestes à votre place : glisser vers le haut ou le bas, toucher ou toucher deux fois l'écran, appui long. C'est ce qui permet de passer à la vidéo suivante en bougeant la tête.
• Pour savoir quelle application est ouverte, afin d'allumer la caméra uniquement dans TikTok, YouTube ou Instagram, et de l'éteindre partout ailleurs.

Ce que HeadScroll ne fait pas :
• Il ne lit pas le contenu de votre écran (textes, messages, mots de passe).
• Il ne collecte, ne stocke et ne partage aucune donnée personnelle via ce service.
• Il n'agit dans aucune autre application que celles de la liste.

Vous pouvez désactiver ce service à tout moment dans Paramètres > Accessibilité.
""".trim()

    val PRIVACY_POLICY = """
Politique de confidentialité de HeadScroll

Dernière mise à jour : décembre 2026

1. Caméra et données du visage
HeadScroll utilise la caméra frontale pour détecter l'orientation de votre tête (version gratuite) ou la direction de votre regard (Premium). Tout le traitement est fait sur votre téléphone, image par image, par des modèles embarqués (Google ML Kit et MediaPipe, exécutés localement). Aucune image, aucune vidéo et aucune donnée biométrique n'est enregistrée, envoyée sur Internet ou partagée. Chaque image est supprimée de la mémoire dès qu'elle a été analysée.

La caméra n'est active que lorsque HeadScroll est activé ET qu'une application compatible (TikTok, YouTube, Instagram) est au premier plan. Une notification permanente l'indique.

2. Calibration et réglages
Les résultats de la calibration (quelques angles et ratios numériques, pas d'image) et vos réglages sont enregistrés uniquement sur votre téléphone. Ils sont supprimés si vous désinstallez l'application ou effacez ses données.

3. Service d'accessibilité
Le service d'accessibilité sert uniquement à simuler des gestes (glisser, toucher, double toucher, appui long) et à connaître l'application ouverte. HeadScroll ne lit pas le contenu de l'écran et ne collecte aucune donnée par ce biais.

4. Achats
Les achats (abonnement Premium, achat à vie) sont gérés par Google Play. HeadScroll ne reçoit pas vos informations de paiement ; il reçoit seulement de Google Play la confirmation de l'achat, conservée sur votre téléphone.

5. Statistiques et publicité
HeadScroll ne contient ni publicité, ni outil d'analyse d'audience, ni traceur. L'application ne demande même pas l'autorisation d'accéder à Internet : techniquement, elle ne peut rien envoyer.

6. Enfants
HeadScroll ne collecte aucune donnée, y compris concernant les enfants.

7. Vos droits
Aucune donnée personnelle n'étant collectée sur nos serveurs, il n'y a rien à consulter, rectifier ou supprimer chez nous. Pour toute question : $CONTACT (ou l'adresse email indiquée sur la fiche Google Play).
""".trim()
}
