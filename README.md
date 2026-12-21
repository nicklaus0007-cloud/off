# ODF — Offline Dossier Flow

Version de test 0.4 · Rust et Tauri 2 · Android 10 ou ultérieur, ARM64 · [Inventaire fonctionnel et priorités](FONCTIONS.md)

La 0.4 utilise un espace privé distinct des versions 0.2 et 0.3. Pour reprendre des PDF, synchroniser chaque version avec le même dossier dédié. Les brouillons restent dans leur application d’origine.

## Nouveautés de la version 0.4

Après le cadrage, toucher **Aperçu et filtres**. Comparer les couleurs d’origine, les niveaux de gris, la couleur améliorée et le noir et blanc. Le traitement Rust estime la luminosité du papier par zone. Les ombres douces se corrigent mieux que les ombres aux bords nets. Vérifier les signatures et les petits caractères avant de valider, le mode texte peut effacer les traits pâles. Le choix du filtre est mémorisé.

Dans **Voir et ordonner les pages**, exporter la page courante en JPEG avant de finaliser le PDF. Pour le PDF, choisir entre haute qualité et format compact. Le format compact limite le grand côté à 1 200 pixels. La réduction dépend des dimensions de départ. Le PDF final remplace le brouillon.

Les fonctions de [nettoyage et d’export de MakeACopy](https://github.com/egdels/makeacopy/tree/e9fba15db2ba3ede4621a21848f9f20ee6ab5585/app/src/main/java/de/schliweb/makeacopy/utils) ont servi de référence fonctionnelle. ODF utilise sa propre implémentation en Rust et Android. Aucun code ni modèle de MakeACopy n’est embarqué.

Dans [GitHub Actions](https://github.com/nicklaus0007-cloud/odf/actions), choisir la dernière compilation réussie de la branche et télécharger l’artefact ODF-arm64. Essais sur téléphone à réaliser. Employer des documents fictifs pour cette première version. Les PDF et les brouillons sont privés à l’application. Exporter les PDF avant de désinstaller ODF ou de changer de version. Chaque compilation utilise une nouvelle clé de test.

## Premier essai en mode avion

1. Extraire ODF-arm64.apk de l’archive et ouvrir le fichier avec le gestionnaire de fichiers Android. Suivre la demande d’installation si l’appareil l’autorise.
2. Activer le mode avion avant la première ouverture. Créer le dossier « Essai », choisir **Scanner une page** et photographier une feuille avec l’application photo du téléphone.
3. Poser une feuille claire sur une table sombre. Vérifier les coins proposés par Rust et les ajuster si nécessaire. Sur fond peu contrasté, placer les points à la main. Choisir éventuellement les niveaux de gris et appuyer sur **Ajouter au brouillon**. Une rotation relance la détection. Importer une deuxième image locale.
4. Dans **Voir et ordonner les pages**, passer à la deuxième page puis choisir **Déplacer avant**. Revenir au dossier, fermer et relancer ODF. Vérifier la persistance du brouillon.
5. Choisir **Créer le PDF**, saisir un titre et ouvrir le résultat. Vérifier l’ordre des pages. La création du PDF A4 remplace le brouillon. Les photos sources ne sont pas archivées dans ODF.
6. Choisir **Exporter une copie** et enregistrer dans Téléchargements. Vérifier le fichier dans un autre lecteur.

## Export et synchronisation avec un drive

Le [sélecteur de fichiers Android](https://developer.android.com/training/data-storage/shared/documents-files) présente les fournisseurs installés et compatibles. Le compte est géré par le fournisseur. ODF ne demande aucun identifiant ni permission Internet. Un fournisseur peut accepter l’export individuel sans permettre l’accès à un dossier en lecture et écriture.

- Pour envoyer un seul PDF, ouvrir le document puis choisir **Exporter une copie** et la destination souhaitée.
- Pour essayer les deux sens, préparer un dossier distant dédié avec un PDF différent. Rétablir la connexion, ouvrir « Essai », toucher **Choisir un dossier et synchroniser**, choisir le dossier distant et confirmer. Vérifier qu’il y a deux PDF de chaque côté après le transfert du fournisseur.
- Relancer la synchronisation avec le même dossier. Un contenu identique doit être ignoré. Une modification produit une version distincte, y compris si le nom est identique. Un fichier supprimé d’un côté peut revenir depuis l’autre.
- Seuls les PDF du premier niveau sont comparés. Chaque lancement relit les PDF distants. Utiliser un petit dossier de test et garder ODF ouvert. En cas d’interruption, vérifier les éventuels fichiers incomplets chez le fournisseur avant de recommencer. Le fournisseur peut différer son transfert réseau.
- Si le drive ne permet pas la sélection de dossier, tester d’abord avec deux dossiers locaux distincts. Une intégration supplémentaire sera nécessaire pour ce fournisseur.

## Suite proposée

1. Valider les prises de vue, les gros lots, les conflits et les interruptions sur plusieurs téléphones et fournisseurs.
2. Ajouter la conservation des originaux et la corbeille.
3. Intégrer la [reconnaissance de texte embarquée](https://developers.google.com/ml-kit/vision/text-recognition/v2/android) et la recherche locale. Tester sans téléchargement dès l’installation.
4. Mémoriser les associations de dossiers avec accord explicite, afficher l’historique, permettre une synchronisation planifiée et ajouter des connecteurs selon les besoins.

## Architecture

Rust gère la création et l’inventaire des dossiers, les tailles et les brouillons visibles depuis l’accueil Tauri. La recherche se fait dans les titres. Le module Android Java/Kotlin fournit la capture, la correction de perspective, la génération PDF et le dialogue avec les fournisseurs Android. L’interface web est embarquée. La procédure complète de compilation ARM64 est dans [.github/workflows/android.yml](.github/workflows/android.yml).

## Prototype Java antérieur

Code Java natif dans src. Le script build.ps1 utilise JDK 17, Android Build Tools 35 et Android Platform 35 extraits dans un dossier temporaire. Pour le reconstruire, exécuter .\build.ps1 -Tools CHEMIN avec les sous-dossiers jdk-17*, android-15 (outils) et android-35 (plateforme). La clé de test temporaire peut changer entre deux compilations. Elle ne convient pas à la diffusion publique.
