# ODF — Offline Dossier Flow

[APK de test 0.1](ODF-test.apk) · Android 10 ou ultérieur · [Inventaire fonctionnel et priorités](FONCTIONS.md)

Compilation et signature vérifiées. Essais sur téléphone à réaliser. Employer des documents fictifs pour cette première version. Les PDF et les brouillons sont privés à l’application. Exporter les PDF avant de désinstaller ODF ou de changer de version.

## Premier essai en mode avion

1. Transférer ODF-test.apk sur un téléphone Android et ouvrir le fichier avec le gestionnaire de fichiers. Suivre la demande d’installation Android si l’appareil l’autorise.
2. Activer le mode avion avant la première ouverture. Créer le dossier « Essai », choisir **Scanner une page** et photographier une feuille avec l’application photo du téléphone.
3. Déplacer les quatre points pour redresser la feuille, choisir éventuellement les niveaux de gris et appuyer sur **Ajouter au brouillon**. Une rotation réinitialise les coins. Importer une deuxième image locale.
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
2. Ajouter la détection automatique des bords, les filtres de contraste, la conservation des originaux et la corbeille.
3. Intégrer la [reconnaissance de texte embarquée](https://developers.google.com/ml-kit/vision/text-recognition/v2/android) et la recherche locale. Tester sans téléchargement dès l’installation.
4. Mémoriser les associations de dossiers avec accord explicite, afficher l’historique, permettre une synchronisation planifiée et ajouter des connecteurs selon les besoins.

## Compilation Windows

Code Java natif dans src. Le script build.ps1 utilise JDK 17, Android Build Tools 35 et Android Platform 35 extraits dans un dossier temporaire. Pour le reconstruire, exécuter .\build.ps1 -Tools CHEMIN avec les sous-dossiers jdk-17*, android-15 (outils) et android-35 (plateforme). La clé de test temporaire peut changer entre deux compilations. Elle ne convient pas à la diffusion publique.
