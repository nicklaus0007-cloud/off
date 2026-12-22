<p align="center"><img src="android/off.png" alt="OFF — Offline File Flow" width="220"></p>

# OFF — Offline File Flow

Scanner de documents et boîte à outils PDF pour Android 10 ou ultérieur (ARM64). Version 0.8 · Rust et Tauri 2 · [Inventaire fonctionnel](FONCTIONS.md)

**[Télécharger OFF.apk](https://github.com/nicklaus0007-cloud/off/releases/latest)**

## Ce que fait OFF

- **Scanner** : document, carte d'identité (recto et verso sur une feuille A4), livre (double page séparée), tableau blanc, photo. Le cadre suit la feuille en direct. Déclenchement automatique et flash au choix.
- **Recadrer** : les quatre bords sont repérés seuls, même sur une table claire. Une loupe s'ouvre pendant le déplacement d'un coin.
- **Filtres** : éclaircir, améliorer, magique, sans ombre, noir et blanc, gris, éco, inverser, sans filigrane, sans stylo couleur. Vignettes d'aperçu et bouton « Comparer ».
- **Lire le texte** : reconnaissance du français et de l'anglais sur le téléphone. Le PDF devient sélectionnable et ses mots sont trouvés par la recherche.
- **Convertir** : PDF vers Word, Excel, PowerPoint, JPG et texte ; Word, Excel, PowerPoint et images vers PDF.
- **Modifier un PDF** : fusionner, extraire, réordonner, pivoter, supprimer ou ajouter des pages, annoter, filigrane, compresser, plusieurs pages par feuille.
- **Signer et protéger** : signature manuscrite, mot de passe (AES 256 bits).

Tout s'exécute sur le téléphone, sans compte ni publicité. Thème clair, sombre ou identique au téléphone, au choix dans les réglages.

### Limites connues

- Les conversions vers Word et Excel reprennent le texte et les colonnes, pas la mise en page exacte. En PowerPoint, chaque page devient une image.
- Word, Excel et PowerPoint vers PDF : texte et tableaux, sans images ni styles avancés. Les anciens formats `.doc`, `.xls` et `.ppt` ne sont pas lus.
- La recherche dans le contenu porte sur les documents déjà passés par « Texte ».
- La détection a besoin d'un bord visible : une feuille blanche sur une nappe blanche se recadre à la main.
- « Sans filigrane » efface les marques pâles et peut affaiblir un texte gris clair. « Sans stylo couleur » efface les encres de couleur, y compris un tampon ou un logo, mais pas le stylo noir.
- La signature est un dessin ajouté à la page, pas une signature électronique certifiée.

## Confidentialité

OFF demande une seule autorisation Android : **l'appareil photo**, au premier scan. En cas de refus, l'import d'images reste possible. OFF n'a ni accès à Internet, ni notifications, ni accès général au stockage. Sans l'autorisation Internet, l'application ne peut envoyer aucune donnée. Chaque compilation vérifie l'APK signé et échoue si une autre autorisation apparaît.

- **Documents** : gardés dans le stockage privé de OFF.
- **Cloud, uniquement si vous le choisissez** : « Partager » et « Choisir l'emplacement » ouvrent les écrans d'Android. Google Drive, OneDrive ou un autre service y apparaît si son application est installée et connectée. C'est elle qui se charge de l'envoi. OFF ne connaît ni compte ni mot de passe.

Désinstaller OFF efface ses documents. Utiliser d'abord **Réglages, Sauvegarder tous mes documents**.

## Mise à jour

Depuis la 0.7, la nouvelle version s'installe par-dessus et garde les documents. Un brouillon non terminé devient un PDF « Brouillon récupéré ». Depuis la 0.6 ou avant, enregistrer ses PDF et désinstaller d'abord : la clé de signature était différente.

## Architecture

| Élément | Rôle |
|---|---|
| `ui/` | Interface complète |
| `src-tauri/src/lib.rs`, `android/ScannerPlugin.kt` | Liaison entre l'interface et Android |
| `src-tauri/src/detect.rs`, `cleanup.rs` | Détection des coins, correction des ombres, noir et blanc |
| `src/Camera.java` | Appareil photo et cadre en direct |
| `src/Session.java`, `src/Scan.java` | Scan en cours et traitement des images |
| `src/Engine.java`, `src/Store.java` | Opérations et rangement des fichiers |
| `src/Docs.java`, `src/Pdf.java` | Outils et écriture des PDF |
| `src/Ocr.java`, `src/Office.java` | Reconnaissance de texte, fichiers Office |
| `src/Files.java`, `src/Exchange.java` | Prêt en lecture seule et enregistrement dans Téléchargements |

Bibliothèques embarquées : [CameraX](https://developer.android.com/media/camera/camerax), [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android) et [Tesseract4Android](https://github.com/adaptech-cz/Tesseract4Android) (licence Apache 2.0), modèles [tessdata_fast](https://github.com/tesseract-ocr/tessdata_fast) (Apache 2.0), vérifiés par empreinte à la compilation.

## Compilation et publication

[.github/workflows/android.yml](.github/workflows/android.yml) teste le moteur, les PDF et les fichiers Office, compile, contrôle les autorisations, puis exécute un parcours complet sur des émulateurs Android 11 et 16 (`tests/phone.py`).

`python tests/preview.py` affiche l'interface dans un navigateur, avec un faux moteur.

La publication demande deux secrets GitHub Actions : `OFF_KEYSTORE_BASE64` et `OFF_KEYSTORE_PASSWORD`. Sans eux, l'APK est signé avec une clé jetable et n'est pas publié. Pour publier une version, augmenter le numéro dans `src-tauri/tauri.conf.json`, `src-tauri/Cargo.toml`, `package.json` et `AndroidManifest.xml`.

## Référence

Les fonctions de [nettoyage et d'export de MakeACopy](https://github.com/egdels/makeacopy/tree/e9fba15db2ba3ede4621a21848f9f20ee6ab5585/app/src/main/java/de/schliweb/makeacopy/utils) ont servi de référence fonctionnelle. Aucun code ni modèle de MakeACopy n'est embarqué.
