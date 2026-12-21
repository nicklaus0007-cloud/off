<p align="center"><img src="android/off.png" alt="OFF — Offline File Flow" width="220"></p>

# OFF — Offline File Flow

Version de test 0.6 · Rust et Tauri 2 · Android 10 ou ultérieur, ARM64 · [Inventaire fonctionnel et priorités](FONCTIONS.md)

## Confidentialité de la version 0.6

Aucune demande de notification, aucun compte, aucune télémétrie et aucune synchronisation. Les scans restent dans le stockage privé de cette installation. OFF dispose de son propre stockage. Les versions antérieures et leurs documents restent séparés. Exporter les PDF utiles avant de désinstaller une ancienne version.

La capture ouvre l’appareil photo du téléphone. L’import facultatif lit uniquement l’image locale choisie dans le sélecteur Android. Les fournisseurs de fichiers distants ne sont pas acceptés. L’export crée une copie locale visible dans Téléchargements/OFF. Les autres applications du téléphone gèrent leurs propres autorisations et sauvegardes.

## Nouveautés de la version 0.4

Après le cadrage, toucher **Aperçu et filtres**. Comparer les couleurs d’origine, les niveaux de gris, la couleur améliorée et le noir et blanc. Le traitement Rust estime la luminosité du papier par zone. Les ombres douces se corrigent mieux que les ombres aux bords nets. Vérifier les signatures et les petits caractères avant de valider, le mode texte peut effacer les traits pâles. Le choix du filtre est mémorisé.

Dans **Voir et ordonner les pages**, exporter la page courante en JPEG avant de finaliser le PDF. Pour le PDF, choisir entre haute qualité et format compact. Le format compact limite le grand côté à 1 200 pixels. La réduction dépend des dimensions de départ. Le PDF final remplace le brouillon.

Les fonctions de [nettoyage et d’export de MakeACopy](https://github.com/egdels/makeacopy/tree/e9fba15db2ba3ede4621a21848f9f20ee6ab5585/app/src/main/java/de/schliweb/makeacopy/utils) ont servi de référence fonctionnelle. OFF utilise sa propre implémentation en Rust et Android. Aucun code ni modèle de MakeACopy n’est embarqué.

Dans [GitHub Actions](https://github.com/nicklaus0007-cloud/off/actions), choisir la dernière compilation réussie de la branche et télécharger l’artefact OFF-arm64. Essais sur téléphone à réaliser. Employer des documents fictifs pour cette première version. Les PDF et les brouillons sont privés à l’application. Exporter les PDF avant de désinstaller OFF ou de changer de version. Chaque compilation utilise une nouvelle clé de test.

## Premier essai en mode avion

1. Extraire OFF-arm64.apk de l’archive et ouvrir le fichier avec le gestionnaire de fichiers Android. Suivre la demande d’installation si l’appareil l’autorise.
2. Activer le mode avion avant la première ouverture. Créer le dossier « Essai », choisir **Scanner une page** et photographier une feuille avec l’application photo du téléphone.
3. Poser une feuille claire sur une table sombre. Vérifier les coins proposés par Rust et les ajuster si nécessaire. Sur fond peu contrasté, placer les points à la main. Choisir éventuellement les niveaux de gris et appuyer sur **Ajouter au brouillon**. Une rotation relance la détection. Importer une deuxième image locale.
4. Dans **Voir et ordonner les pages**, passer à la deuxième page puis choisir **Déplacer avant**. Revenir au dossier, fermer et relancer OFF. Vérifier la persistance du brouillon.
5. Choisir **Créer le PDF**, saisir un titre et ouvrir le résultat. Vérifier l’ordre des pages. La création du PDF A4 remplace le brouillon. Les photos sources ne sont pas archivées dans OFF.
6. Choisir **Enregistrer le PDF dans Téléchargements/OFF**. Vérifier la copie locale dans un autre lecteur. OFF ne doit demander aucune autorisation de notification, de stockage ou d’accès aux comptes.

## Architecture

Rust gère la création et l’inventaire des dossiers, les tailles et les brouillons visibles depuis l’accueil Tauri. La recherche se fait dans les titres. Le module Android Java/Kotlin fournit la capture, la correction de perspective, la génération PDF et les exports locaux. L’interface web est embarquée. La procédure complète de compilation ARM64 est dans [.github/workflows/android.yml](.github/workflows/android.yml).

## Prototype Java antérieur

Code Java natif dans src. Le script build.ps1 utilise JDK 17, Android Build Tools 35 et Android Platform 35 extraits dans un dossier temporaire. Pour le reconstruire, exécuter .\build.ps1 -Tools CHEMIN avec les sous-dossiers jdk-17*, android-15 (outils) et android-35 (plateforme). La clé de test temporaire peut changer entre deux compilations. Elle ne convient pas à la diffusion publique.
