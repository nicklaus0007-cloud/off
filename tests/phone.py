"""Parcours complet sur un émulateur. Usage : phone.py APK IMAGE SORTIE"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

apk, image, out = sys.argv[1], sys.argv[2], Path(sys.argv[3])
out.mkdir(parents=True, exist_ok=True)
PKG = "app.off.local"
shots = 0

def adb(*args, check=True, binary=False):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=120)
    if check and r.returncode:
        raise RuntimeError(f"adb {args}: {r.stderr.decode()[-300:]}")
    return r.stdout if binary else r.stdout.decode("utf-8", "replace")

def shot(name):
    global shots
    shots += 1
    (out / f"{shots:02}-{name}.png").write_bytes(adb("exec-out", "screencap", "-p", binary=True))

def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
    text = adb("shell", "cat", "/sdcard/ui.xml", check=False)
    try:
        return list(ET.fromstring(text[text.index("<?xml"):]).iter("node"))
    except (ValueError, ET.ParseError):
        return []

def visible():
    return [t for n in nodes() for t in (n.get("text"), n.get("content-desc"), n.get("hint")) if t]

def find(label, wait=25, scroll=False):
    """Centre de l'élément : libellé exact de préférence, sinon libellé contenu."""
    end = time.time() + wait
    while time.time() < end:
        partial = None
        for n in nodes():
            texts = [(n.get(k) or "").strip().lower() for k in ("text", "content-desc", "hint")]
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds") or "0 0 0 0"))
            if x2 <= x1 or y2 <= y1:
                continue
            if label.lower() in texts:
                return (x1 + x2) // 2, (y1 + y2) // 2
            if not partial and any(label.lower() in t for t in texts):
                partial = (x1 + x2) // 2, (y1 + y2) // 2
        if partial:
            return partial
        if scroll:
            adb("shell", "input", "swipe", "20", "1500", "20", "900", "300")
        time.sleep(1)
    shot("echec")
    raise RuntimeError(f"« {label} » introuvable. À l'écran : {visible()[:30]}")

def tap(label, **kw):
    x, y = find(label, **kw)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(1.5)

def back():
    adb("shell", "input", "keyevent", "BACK")
    time.sleep(1.5)

def has(text):
    return any(text.lower() in t.lower() for t in visible())

def pick(name, opener, expected):
    """Choisit un fichier dans le sélecteur d'Android : appui, clavier, puis appui long."""
    for attempt in range(6):
        if has(expected):
            return True
        if not has(name):
            # Liste vide : la rouvrir pour qu'Android la relise
            if not has(opener):
                back()
            tap(opener)
            time.sleep(4)
            if not has(name) and has("Show roots"):
                # « Recent » reste parfois vide sur un émulateur neuf : passer par Téléchargements
                tap("Show roots")
                tap("Downloads")
                time.sleep(3)
            if not has(name):
                continue
        x, y = find(name)
        if attempt % 3 == 0:
            adb("shell", "input", "tap", str(x - 40), str(y + 60))
        elif attempt % 3 == 1:
            for key in ("DPAD_DOWN", "DPAD_DOWN", "ENTER"):
                adb("shell", "input", "keyevent", key)
        else:
            adb("shell", "input", "swipe", str(x), str(y), str(x), str(y), "900")
            time.sleep(2)
            action = next((t for t in visible() if t.lower() in ("open", "select")), None)
            if action:
                tap(action)
        time.sleep(5)
    return has(expected)

def open_camera(opener):
    """Appareil photo intégré, avec l'autorisation d'Android la première fois."""
    tap(opener)
    end = time.time() + 60
    while time.time() < end and not has("Prendre la photo"):
        for label in ("While using the app", "Only this time"):
            if has(label):
                shot("autorisation")
                tap(label)
                break
        time.sleep(1)
    find("Prendre la photo")
    time.sleep(6)

def camera():
    open_camera("Scanner")
    shot("appareil-photo")
    tap("Prendre la photo")
    find("Terminer (1)", wait=40)
    time.sleep(5)
    tap("Terminer (1)")
    find("Vérifier", wait=60)
    time.sleep(4)
    shot("photo-recue")

def card():
    """Recto puis verso : deux photos, une seule feuille."""
    open_camera("Carte d’identité")
    find("Recto")
    tap("Prendre la photo")
    find("Verso", wait=40)
    time.sleep(3)
    shot("carte-verso")
    tap("Prendre la photo")
    find("1 sur 2", wait=60)
    save_pdf()
    time.sleep(3)
    shot("carte-pdf")
    back()

def tool(name):
    tap("Outils")
    tap(name, scroll=True)

def more_tools():
    """Outils essayés sur le document ouvert, puis import d'un fichier Word."""
    tool("Organiser")
    find("Supprimer")
    time.sleep(3)
    tap("Pivoter")
    time.sleep(1)
    shot("organiser")
    tap("Enregistrer")
    find("Pages enregistrées", wait=60)
    time.sleep(5)
    shot("page-pivotee")
    tool("Fusionner")
    find("Choisis au moins 2 documents")
    others = [t for t in visible() if t.startswith("Scan ") and "Mo" in t and "filigrane" not in t]
    tap(others[0])
    shot("fusionner")
    tap("Fusionner 2 documents")
    tap("Valider")
    find("1 / 2", wait=60)
    time.sleep(5)
    tool("Plusieurs pages par feuille")
    tap("2 pages")
    find("Planche créée", wait=60)
    find("1 / 1")
    time.sleep(5)
    shot("planche")
    tool("Compresser")
    find("réduits à", wait=60)
    time.sleep(5)
    back()
    find("Récents")
    adb("push", str(Path(image).with_name("essai.docx")), "/sdcard/Download/essai.docx")
    index("essai.docx")
    tap("Outils")
    find("Convertir un PDF")
    tap("Word en PDF", scroll=True)
    time.sleep(3)
    if not pick("essai.docx", "Word en PDF", "1 / 1"):
        raise RuntimeError(f"Word non importé. À l'écran : {visible()[:25]}")
    time.sleep(3)
    shot("word-en-pdf")
    back()
    tap("Accueil")
    find("Récents")

def dark():
    """Vrai si le bord gauche de l'écran, à mi-hauteur, est sombre."""
    raw = adb("exec-out", "screencap", binary=True)
    width, height = int.from_bytes(raw[0:4], "little"), int.from_bytes(raw[4:8], "little")
    start = len(raw) - width * height * 4 + (height // 2 * width + 6) * 4
    return sum(raw[start:start + 3]) < 300

def themes():
    """Clair et sombre imposés, contre le réglage du téléphone, puis retour au téléphone."""
    assert dark(), "Le mode sombre du téléphone n'est pas suivi"
    tap("Clair")
    shot("clair-impose")
    assert not dark(), "Clair imposé sans effet"
    adb("shell", "cmd", "uimode", "night", "no")
    time.sleep(3)
    tap("Sombre")
    assert dark(), "Sombre imposé sans effet"
    adb("shell", "am", "force-stop", PKG)
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    find("Accès rapide", wait=60)
    time.sleep(2)
    shot("sombre-impose")
    assert dark(), "Choix du thème oublié après redémarrage"
    tap("Réglages")
    tap("Comme le téléphone")
    assert not dark(), "Retour au thème du téléphone sans effet"

def save_pdf():
    tap("Enregistrer")
    time.sleep(1)
    shot("nom-du-pdf")
    try:
        tap("Enregistrer le PDF", wait=10)
    except RuntimeError:
        # Clavier ouvert, l'outil de test reçoit parfois des positions vides : le fermer, puis toucher le bouton
        if "mInputShown=true" in adb("shell", "dumpsys", "input_method"):
            back()
            time.sleep(3)
        tap("Enregistrer le PDF")
    find("1 / 1", wait=60)

def look(name):
    """Touche un filtre, en faisant défiler la bande de vignettes si besoin."""
    for way in ("", "left", "left", "left", "right", "right", "right", "right"):
        if way:
            y = strip()
            a, b = ("900", "250") if way == "left" else ("250", "900")
            adb("shell", "input", "swipe", a, y, b, y, "400")
            time.sleep(1.5)
        for n in nodes():
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds") or "0 0 0 0"))
            if name in (n.get("text"), n.get("content-desc")) and x2 - x1 > 60 and y2 - y1 > 30:
                adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
                time.sleep(5)
                return
    raise RuntimeError(f"Filtre « {name} » introuvable. À l'écran : {visible()[:30]}")

def strip():
    """Hauteur de la bande de vignettes : juste au-dessus des boutons du bas."""
    return str(find("Pivoter")[1] - 260)

def loupe():
    """Déplace lentement le premier coin et capture la loupe pendant le geste."""
    x, y = find("Coin 1")
    move = subprocess.Popen(["adb", "shell", "input", "swipe", str(x), str(y), str(x + 60), str(y + 60), "6000"])
    time.sleep(3)
    shot("loupe")
    move.wait(timeout=30)

def index(name):
    adb("shell", "touch", f"/sdcard/Download/{name}")
    for _ in range(40):
        adb("shell", "content", "call", "--uri", "content://media", "--method", "scan_volume", "--arg", "external_primary", check=False)
        adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", f"file:///sdcard/Download/{name}", check=False)
        time.sleep(3)
        if name in adb("shell", "content", "query", "--uri", "content://media/external/file", "--projection", "_display_name", check=False):
            return
    raise RuntimeError(f"{name} non indexé par Android")

def download(label):
    """Conversion depuis l'écran du texte, puis enregistrement dans Téléchargements/OFF."""
    tap(label)
    tap("Enregistrer sur le téléphone", wait=90)
    find("Enregistré dans Téléchargements")
    time.sleep(5)

def run():
    adb("install", "-r", apk)
    adb("push", image, "/sdcard/Download/feuille.jpg")
    index("feuille.jpg")
    adb("logcat", "-c")
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    find("Accès rapide", wait=60)
    shot("accueil")

    # Import d'une image, recadrage, filtre, PDF
    tap("Importer")
    time.sleep(3)
    shot("selecteur")
    if not pick("feuille.jpg", "Importer", "Vérifier"):
        # Le sélecteur appartient à Android : garder ses traces, puis continuer avec une photo
        (out / "selecteur.txt").write_text(adb("logcat", "-d", "-t", "1500", check=False), encoding="utf-8")
        shot("selecteur-bloque")
        raise RuntimeError(f"Import impossible. À l'écran : {visible()[:25]}")
    time.sleep(3)
    shot("verifier")
    tap("Recadrer")
    find("Détecter les bords")
    time.sleep(2)
    shot("recadrer")
    loupe()
    tap("Détecter les bords")
    time.sleep(4)
    shot("bords-detectes")
    tap("Valider")
    find("Vérifier")
    time.sleep(4)
    shot("vignettes")
    for name in ("Noir et blanc", "Inverser", "Sans filigrane", "Original", "Magique", "Améliorer"):
        look(name)
        shot("filtre-" + name.lower().replace(" ", "-"))
    save_pdf()
    time.sleep(4)
    shot("document")

    # Reconnaissance de texte et conversions
    tap("Texte")
    find("Texte reconnu", wait=120)
    time.sleep(1)
    shot("texte-reconnu")
    seen = " ".join(visible())
    assert "Ligne" in seen and "document" in seen, f"Texte mal reconnu : {seen[:500]}"
    download("Word")
    download("Excel")
    back()

    # Outils PDF
    tap("Outils")
    time.sleep(1)
    shot("outils-du-document")
    tap("PDF en PowerPoint", scroll=True)
    tap("Enregistrer sur le téléphone", wait=60)
    find("Enregistré dans Téléchargements")
    time.sleep(5)
    tap("Outils")
    tap("Filigrane")
    find("Texte du filigrane")
    adb("shell", "input", "text", "COPIE")
    tap("Ajouter")
    find("Filigrane ajouté", wait=60)
    time.sleep(5)
    shot("filigrane")

    # Signature
    tap("Signer")
    find("Ta signature")
    time.sleep(1)
    x, y = find("Zone de signature")
    adb("shell", "input", "swipe", str(x - 250), str(y - 60), str(x + 250), str(y + 80), "500")
    adb("shell", "input", "swipe", str(x - 200), str(y + 80), str(x + 200), str(y - 80), "500")
    shot("signature")
    tap("Enregistrer la signature")
    time.sleep(2)
    shot("signature-posee")
    tap("Enregistrer")
    find("Page enregistrée", wait=60)
    time.sleep(5)
    shot("document-signe")

    # Sorties
    tap("Partager")
    time.sleep(1)
    shot("partager")
    tap("Partager")
    time.sleep(4)
    shot("partage-android")
    assert not has("Select a printer"), "Partager a ouvert l'impression"
    back()
    tap("Partager")
    tap("Choisir l’emplacement")
    time.sleep(4)
    shot("emplacement")
    back()
    if has("OFF") and not has("Annoter"):
        back()
    tap("Partager")
    tap("Enregistrer sur le téléphone")
    find("Enregistré dans Téléchargements")
    time.sleep(5)

    # Mot de passe : la copie doit être refusée sans lui, acceptée avec
    tap("Outils")
    tap("Mot de passe")
    find("Choisis un mot de passe")
    adb("shell", "input", "text", "essai123")
    tap("Protéger")
    find("Document protégé", wait=60)
    shot("protege")
    tap("Retirer le mot de passe")
    adb("shell", "input", "text", "faux")
    tap("Retirer")
    find("incorrect", wait=60)
    time.sleep(5)
    tap("Retirer le mot de passe")
    adb("shell", "input", "text", "essai123")
    tap("Retirer")
    find("1 / 1", wait=60)

    # Retour ramène à l'accueil sans fermer l'application
    back()
    find("Récents")
    time.sleep(2)
    shot("accueil-rempli")

    # Recherche dans le texte reconnu
    if has("Rechercher un nom"):
        tap("Rechercher un nom")
    else:
        # L'ancienne WebView d'Android 11 ne donne pas le nom du champ : il est juste au-dessus
        x, y = find("Accès rapide")
        adb("shell", "input", "tap", "540", str(y - 168))
        time.sleep(1.5)
    adb("shell", "input", "text", "ligne")
    find("Résultats")
    time.sleep(2)
    shot("recherche")
    assert not has("Aucun résultat"), "Texte reconnu introuvable par la recherche"
    back()
    if has("Résultats"):
        adb("shell", "input", "keyevent", "MOVE_END")
        for _ in range(6):
            adb("shell", "input", "keyevent", "DEL")
        back()

    # Appareil photo, puis passage en sombre pendant la vérification
    # Retour a mis OFF en arrière-plan : il doit revenir, puis repartir proprement après un arrêt complet
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    find("Tout reste sur ce téléphone")
    adb("shell", "am", "force-stop", PKG)
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    find("Récents", wait=60)
    time.sleep(3)
    tap("filigrane")
    find("1 / 1", wait=60)
    more_tools()
    card()
    camera()
    adb("shell", "cmd", "uimode", "night", "yes")
    time.sleep(4)
    find("Vérifier")
    shot("sombre-verifier")
    back()
    find("Scan non enregistré")
    shot("sombre-accueil")
    tap("Outils")
    find("Créer un PDF", scroll=True)
    shot("sombre-outils")
    tap("Réglages")
    find("Confidentialité")
    shot("sombre-reglages")
    themes()

try:
    run()
    exported = adb("shell", "ls", "/sdcard/Download/OFF/").strip().splitlines()
    kinds = sorted(name.rsplit(".", 1)[-1] for name in exported)
    assert kinds == ["docx", "pdf", "pptx", "xlsx"], exported
    for kind, name in ((n.rsplit(".", 1)[-1], n) for n in exported):
        # Une seule chaîne entre guillemets : les noms contiennent des espaces
        adb("pull", f"/sdcard/Download/OFF/{name}", str(out / f"exporte.{kind}"))
    crash = adb("logcat", "-d", "-b", "crash")
    assert PKG not in crash, crash[-900:]
    asked = set(re.findall(r"android\.permission\.\w+", adb("shell", "dumpsys", "package", PKG).split("requested permissions:")[-1].split("install permissions:")[0]))
    assert asked == {"android.permission.CAMERA"}, asked
    print("Parcours complet réussi", exported)
except Exception as e:
    (out / "journal.txt").write_text(adb("logcat", "-d", "-t", "4000", check=False), encoding="utf-8")
    ours = "\n".join(l for l in adb("logcat", "-d", "-s", "OFF", check=False).splitlines()[-25:])
    crash = adb("logcat", "-d", "-b", "crash", check=False)[-1200:]
    detail = f"{type(e).__name__}: {e}\n{ours[-1200:]}\n{crash}".replace("%", "%25").replace("\r", "").replace("\n", "%0A")
    print(f"::error title=Test téléphone::{detail[:3500]}")
    sys.exit(1)
