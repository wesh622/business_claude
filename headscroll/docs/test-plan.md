# Plan de tests sur appareil (§11)

Les tests automatiques (`core`) couvrent la logique de détection. Ce plan couvre ce qui ne peut être vérifié que sur un vrai téléphone.

## 0. Vérifications à faire en premier (points non vérifiables sans appareil)

| # | Vérification | Comment |
|---|---|---|
| 0.1 | Sens des axes ML Kit | Mode test : lever la tête doit augmenter « X ». La calibration corrige de toute façon le sens, mais les valeurs par défaut (avant calibration) en dépendent. |
| 0.2 | Indices des points MediaPipe (yeux/iris) | Mode test en mode regard : regarder à gauche puis à droite doit faire varier « H » de façon nette (≈ ±0,1). |
| 0.3 | Appui long continu (`continueStroke`) | Mode test → « Accélérer 3 s » puis ouvrir YouTube Shorts : la vidéo doit passer en ×2 pendant 3 s puis revenir. |
| 0.4 | Caméra relancée en arrière-plan | Activer, aller sur l'écran d'accueil du téléphone, puis ouvrir TikTok : la caméra doit se rallumer (Android 14 et 15). |

## 1. Commandes (lumière normale)

Pour **TikTok**, **YouTube Shorts** et **Instagram Reels** :

| Mouvement | Attendu | TikTok | Shorts | Reels |
|---|---|---|---|---|
| Tête en bas | Vidéo suivante | ☐ | ☐ | ☐ |
| Tête en haut | Vidéo précédente | ☐ | ☐ | ☐ |
| Tête à droite maintenue | ×2 tant que tenue | ☐ | ☐ | ☐ |
| Tête à gauche | Pause / lecture | ☐ | ☐ | ☐ (voir limite Instagram dans le README) |

## 1 bis. Gestes personnalisés

- [ ] Réglages → Mes gestes : mettre « Tête à gauche » sur « J'aime » et vérifier dans TikTok/Reels qu'un cœur apparaît.
- [ ] Mettre une direction sur « Aucune action » : ce mouvement ne fait plus rien.
- [ ] Préréglage « Inversé » : tête en haut = vidéo suivante.
- [ ] L'accueil affiche bien le mapping choisi ; il reste après redémarrage de l'app.

## 2. Fiabilité

- [ ] Moins d'1 faux déclenchement par 5 min de visionnage normal (chronométrer 3 × 5 min, compter).
- [ ] Hocher la tête une fois = une seule vidéo passée (pas de double).
- [ ] Personne absente du cadre : aucune action.
- [ ] Option « plusieurs visages » : avec une 2ᵉ personne dans le cadre, aucune action.
- [ ] Latence ressentie < 300 ms (filmer l'écran et la tête au ralenti si doute).

## 3. Caméra et batterie

- [ ] Quitter l'app compatible → la notification passe à « en attente » et l'indicateur caméra d'Android (point vert) disparaît.
- [ ] Écran éteint → caméra coupée.
- [ ] Notification : « Pause » coupe la caméra, « Arrêter » arrête le service.
- [ ] Batterie : 1 h de TikTok avec HeadScroll vs sans (Paramètres → Batterie). Objectif < 5 %/h de surcoût.

## 4. Premium (comptes de test Play Console)

Prérequis : app publiée en test interne, compte de test ajouté dans *Configuration → Test de licence*.

- [ ] Abonnement : achat avec essai gratuit → mode Yeux débloqué.
- [ ] Achat à vie → débloqué, persiste après réinstallation (« Restaurer mes achats »).
- [ ] Expiration : avec un compte de test, les abonnements se renouvellent toutes les 5 minutes et s'arrêtent après 6 renouvellements ; résilier → après expiration et relance de l'app, Premium désactivé et retour au mode tête.
- [ ] Paiement en attente (« carte de test : paiement lent ») → message « achat en attente », pas de Premium avant confirmation.
- [ ] Hors ligne : un utilisateur Premium garde le Premium (cache) jusqu'à la prochaine vérification réussie.

## 5. Mode regard (Premium)

Sans achat : build debug → écran Premium → « Simuler Premium » (en bas), puis accueil → mode Yeux → calibrer.

- [ ] Calibration regard complète, puis 4 commandes avec la tête immobile.
- [ ] Avec des lunettes / en faible lumière : si le regard devient peu fiable, message « repli sur la tête » et la tête fonctionne.
