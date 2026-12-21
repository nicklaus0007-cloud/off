<p align="center"><img src="android/off.png" alt="OFF — Offline File Flow" width="220"></p>

# OFF — Offline File Flow

Scanner de documents pour Android 10 ou ultérieur (ARM64). Version 0.7 · Rust et Tauri 2 · [Inventaire fonctionnel](FONCTIONS.md)

**[Télécharger OFF.apk](https://github.com/nicklaus0007-cloud/off/releases/latest)**

## Confidentialité

OFF ne demande aucune autorisation Android : ni notifications, ni stockage, ni appareil photo, ni Internet. Sans l'autorisation Internet, l'application ne peut envoyer aucune donnée. Chaque compilation vérifie l'APK signé et échoue si une autorisation apparaît.

- **Photo** : prise par l'application photo du téléphone, qui gère ses propres autorisations.
- **Documents** : gardés dans le stockage privé de OFF.
- **Cloud, uniquement si vous le choisissez** : « Enregistrer vers… » et « Partager » ouvrent les écrans d'Android. Google Drive, OneDrive ou un autre service y apparaît si son application est installée et connectée sur le téléphone. C'est elle qui se charge de l'envoi. OFF ne connaît ni compte ni mot de passe.

## Utilisation

1. Créer un dossier, puis **Scanner une page** ou **Importer des images** (plusieurs à la fois).
2. Ajuster les quatre coins si nécessaire, puis choisir un rendu : couleur d'origine, gris, couleur améliorée ou noir et blanc. Vérifier les signatures et les traits pâles avant de valider en noir et blanc.
3. **Ajouter et scanner** enchaîne directement avec la page suivante.
4. Ordonner les pages, puis **Créer le PDF** en haute qualité ou en format compact. Le brouillon n'est effacé qu'après relecture du PDF.
5. Ouvrir le PDF pour l'enregistrer dans Téléchargements/OFF, le partager, le renommer ou le supprimer.

OFF suit le thème clair ou sombre du téléphone.

Désinstaller OFF efface ses documents. Utiliser d'abord **Enregistrer tous les PDF** dans chaque dossier.

## Mise à jour depuis la version 0.6

Les versions d'essai étaient signées avec une clé différente à chaque compilation. Il faut enregistrer ses PDF, désinstaller l'ancienne version, puis installer la nouvelle. À partir de la 0.7, la clé est permanente : les mises à jour s'installent par-dessus et gardent les documents.

## Architecture

| Élément | Rôle |
|---|---|
| `ui/` et `src-tauri/src/lib.rs` | Accueil, recherche et dossiers |
| `src-tauri/src/detect.rs` | Détection des quatre coins |
| `src-tauri/src/cleanup.rs` | Correction des ombres, noir et blanc |
| `src/Main.java`, `src/Scan.java` | Capture, cadrage, brouillon et documents |
| `src/Pdf.java` | Écriture des PDF, images JPEG conservées telles quelles |
| `src/Files.java` | Prêt d'un PDF en lecture seule à l'application choisie |

## Compilation et publication

[.github/workflows/android.yml](.github/workflows/android.yml) teste le moteur et les PDF, compile, contrôle les autorisations, puis exécute un parcours complet sur des émulateurs Android 11 et 16 (`tests/phone.py`).

La publication demande deux secrets GitHub Actions : `OFF_KEYSTORE_BASE64` et `OFF_KEYSTORE_PASSWORD`. Sans eux, l'APK est signé avec une clé jetable et n'est pas publié. Pour publier une version, augmenter le numéro dans `src-tauri/tauri.conf.json`, `src-tauri/Cargo.toml`, `package.json` et `AndroidManifest.xml`.

Le script `build.ps1` reconstruit l'ancien prototype Java sans Tauri.

## Référence

Les fonctions de [nettoyage et d'export de MakeACopy](https://github.com/egdels/makeacopy/tree/e9fba15db2ba3ede4621a21848f9f20ee6ab5585/app/src/main/java/de/schliweb/makeacopy/utils) ont servi de référence fonctionnelle. Aucun code ni modèle de MakeACopy n'est embarqué.
