# ODF · Offline Dossier Flow

## Inventaire fonctionnel

La [fiche Android de CamScanner](https://play.google.com/store/apps/details?hl=fr&id=com.intsig.camscanner) décrit l’application mobile. Le [site de l’éditeur](https://www.camscanner.com/) présente aussi des outils web et des services payants. Cet inventaire couvre les fonctions annoncées publiquement. Les réglages internes et la disponibilité de chaque option selon la version n’ont pas été vérifiés dans un APK.

| Domaine | Fonctions annoncées par CamScanner | Proposition pour ODF |
|---|---|---|
| Prise de vue | Documents et lots de pages | V1 · photo, reprise, ajout continu, import d’images |
| Modes dédiés | Livre et pièce d’identité | V2 · séparer la double page, réunir recto et verso sur une feuille |
| Cadrage | Détection des bords, redressement, suppression de l’arrière-plan | V1 · détecter les quatre coins, les déplacer à la main et corriger la perspective |
| Lisibilité | Amélioration d’image et réglages manuels | V1 · original, couleur, gris, noir et blanc, rotation et contraste. V2 · atténuation des ombres |
| Pages | Réorganisation, fusion et division | V1 · déplacer, remplacer, retirer, ajouter. V2 · importer, fusionner et scinder des PDF existants |
| Export | JPEG, PDF et compression | V1 · JPEG par page, PDF multipage, choix qualité ou taille réduite |
| Reconnaissance de texte | Recherche dans les scans, extraction, copie et partage TXT, 41 langues annoncées | V1 · lecture locale des caractères latins, recherche et copie. V2 · TXT et PDF avec texte sélectionnable |
| Bibliothèque | Classement, étiquettes et notes | V1 · dossiers, titres, dates, recherche et corbeille. V2 · étiquettes, favoris et notes |
| Édition | Annotations, filigrane, signature, édition du texte reconnu | V2 · dessin, surlignage, signature manuscrite, filigrane et correction du texte extrait |
| Bureautique | Conversions Word, Excel, PowerPoint, PDF et images | Étude ultérieure de l’export hors ligne des tableaux et du texte mis en forme |
| Diffusion | Partage, impression sans fil, fax | V1 · partage Android. V2 · impression. Fax hors périmètre |
| Accès distant | Sauvegarde, synchronisation entre appareils | Export individuel et synchronisation bidirectionnelle des PDF avec un dossier choisi chez un fournisseur compatible |
| Travail en équipe | Liens, invitations et commentaires | Hors périmètre initial. L’utilisateur peut partager une copie depuis son propre Drive |

## Réglages propres à ODF

- **Capture** — flash, grille, recadrage automatique, filtre par défaut, avertissement en cas de flou.
- **Classement** — dossier de destination, modèle de nom, tri par titre ou date.
- **Export** — format A4 ou proportions d’origine, qualité, nom et destination avant écriture.
- **Confidentialité** — aucune connexion obligatoire, aucun envoi automatique par défaut, choix explicite des dossiers copiés.
- **Stockage** — espace occupé, sauvegarde locale, restauration et vidage manuel de la corbeille.

Les lots V1 et V2 sont des objectifs. Voir le [guide de la version 0.1](README.md) pour les fonctions incluses dans l’APK de test.
