"""Parcours complet sur un émulateur : dossier, import, filtre, PDF, export. Usage : phone.py APK IMAGE SORTIE"""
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
    return [t for n in nodes() for t in (n.get("text"), n.get("content-desc")) if t]

def find(label, wait=25, scroll=False):
    end = time.time() + wait
    while time.time() < end:
        for n in nodes():
            if label.lower() in ((n.get("text") or "") + "|" + (n.get("content-desc") or "")).lower():
                x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
                if x2 > x1 and y2 > y1:
                    return (x1 + x2) // 2, (y1 + y2) // 2
        if scroll:
            adb("shell", "input", "swipe", "20", "1500", "20", "900", "300")
        time.sleep(1)
    shot("echec")
    raise RuntimeError(f"« {label} » introuvable. À l'écran : {visible()[:25]}")

def tap(label, **kw):
    x, y = find(label, **kw)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(1.5)

def pick():
    """Choisit l'image dans le sélecteur d'Android : appui, clavier, puis appui long."""
    for attempt in range(6):
        seen = visible()
        if "Cadrage" in seen:
            return True
        if not any("feuille.jpg" in t for t in seen):
            # Liste vide : la rouvrir pour qu'Android la relise
            if "Importer des images" not in seen:
                adb("shell", "input", "keyevent", "BACK")
            tap("Importer des images")
            time.sleep(4)
            continue
        x, y = find("feuille.jpg")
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
        time.sleep(4)
    return "Cadrage" in visible()

def photo():
    tap("Essai")
    shoot()

def shoot():
    """Prise de vue par l'application photo de l'émulateur : OFF n'a besoin d'aucune autorisation."""
    tap("Scanner une page")
    end = time.time() + 120
    while time.time() < end:
        seen = visible()
        if "Cadrage" in seen:
            shot("photo-cadrage")
            return
        for label in ("While using the app", "Allow", "Next", "Got it", "Done", "OK", "Shutter", "Take photo"):
            hit = next((t for t in seen if t.lower() == label.lower()), None)
            if hit:
                tap(hit, wait=5)
                break
        time.sleep(2)
    shot("photo-echec")
    raise RuntimeError(f"Photo non reçue. À l'écran : {visible()[:25]}")

def night():
    """Passage en mode sombre pendant un cadrage : rien ne doit être perdu."""
    adb("shell", "cmd", "uimode", "night", "yes")
    time.sleep(3)
    find("Cadrage")
    tap("Aperçu et filtres", scroll=True)
    time.sleep(3)
    shot("sombre-filtres")
    tap("Recadrer")
    adb("shell", "input", "keyevent", "BACK")
    find("Scanner une page")
    shot("sombre-dossier")
    adb("shell", "input", "keyevent", "BACK")
    find("Mes dossiers")
    time.sleep(2)
    shot("sombre-accueil")
    adb("shell", "cmd", "uimode", "night", "no")
    time.sleep(3)
    shot("retour-clair")

def run():
    adb("install", "-r", apk)
    adb("push", image, "/sdcard/Download/feuille.jpg")
    adb("shell", "touch", "/sdcard/Download/feuille.jpg")
    seen = ""
    for attempt in range(40):
        adb("shell", "content", "call", "--uri", "content://media", "--method", "scan_volume", "--arg", "external_primary", check=False)
        adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file:///sdcard/Download/feuille.jpg", check=False)
        time.sleep(3)
        seen = adb("shell", "content", "query", "--uri", "content://media/external/images/media", "--projection", "_display_name", check=False)
        if "feuille.jpg" in seen:
            break
    else:
        raise RuntimeError(f"Image de test non indexée par Android : {seen[-300:]}")
    adb("logcat", "-c")
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    find("Mes dossiers", wait=60)
    shot("accueil")
    tap("Nouveau dossier")
    find("Créer et ouvrir")
    adb("shell", "input", "text", "Essai")
    tap("Créer et ouvrir")
    find("Scanner une page")
    shot("dossier")
    tap("Importer des images")
    time.sleep(3)
    shot("selecteur")
    if not pick():
        # Le sélecteur appartient à Android : garder ses traces, puis continuer avec une vraie photo
        (out / "selecteur.txt").write_text(adb("logcat", "-d", "-t", "1500", check=False), encoding="utf-8")
        shot("selecteur-bloque")
        if int(adb("shell", "getprop", "ro.build.version.sdk")) > 30:
            raise RuntimeError(f"Import impossible. À l'écran : {visible()[:25]}")
        print("::warning title=Test téléphone::Sélecteur d'images sans réponse sur cet émulateur : import non vérifié, photo utilisée")
        for attempt in range(4):
            if "Scanner une page" in visible():
                break
            adb("shell", "input", "keyevent", "BACK")
            time.sleep(2)
        shoot()
    find("Cadrage")
    shot("cadrage")
    tap("Aperçu et filtres", scroll=True)
    time.sleep(3)
    shot("filtres")
    find("Ajouter et scanner")
    x, y = next(((int(b[0]) + int(b[2])) // 2, (int(b[1]) + int(b[3])) // 2) for b in
                (re.findall(r"\d+", n.get("bounds")) for n in nodes() if (n.get("text") or "").lower() == "ajouter"))
    adb("shell", "input", "tap", str(x), str(y))
    find("1 page(s)")
    tap("Créer le PDF", scroll=True)
    tap("Valider")
    tap("Haute qualité")
    find("Scan 20", scroll=True)
    shot("pdf-cree")
    tap("Scan 20", scroll=True)
    find("Page 1 / 1", scroll=True)
    shot("lecture")
    tap("Enregistrer le PDF dans", scroll=True)
    find("Scanner une page")
    tap("Scan 20", scroll=True)
    tap("Partager", scroll=True)
    time.sleep(3)
    shot("partage")
    adb("shell", "input", "keyevent", "BACK")
    time.sleep(1)
    tap("Enregistrer vers", scroll=True)
    time.sleep(3)
    shot("enregistrer-vers")
    adb("shell", "input", "keyevent", "BACK")
    time.sleep(2)
    # Retour doit revenir au dossier, puis à l'accueil, sans fermer l'application
    adb("shell", "input", "keyevent", "BACK")
    find("Scanner une page")
    adb("shell", "input", "keyevent", "BACK")
    find("Essai", wait=30)
    shot("accueil-rempli")
    photo()
    night()

try:
    run()
    exported = adb("shell", "ls", "/sdcard/Download/OFF/").strip().splitlines()
    assert len(exported) == 1 and exported[0].endswith(".pdf"), exported
    adb("pull", f"/sdcard/Download/OFF/{exported[0]}", str(out / "exporte.pdf"))
    crash = adb("logcat", "-d", "-b", "crash")
    assert PKG not in crash, crash[-900:]
    asked = re.findall(r"android\.permission\.\w+", adb("shell", "dumpsys", "package", PKG).split("requested permissions:")[-1].split("install permissions:")[0])
    assert not asked, asked
    print("Parcours complet réussi", exported)
except Exception as e:
    crash = adb("logcat", "-d", "-b", "crash", check=False)[-1200:]
    detail = f"{type(e).__name__}: {e}\n{crash}".replace("%", "%25").replace("\r", "").replace("\n", "%0A")
    print(f"::error title=Test téléphone::{detail[:3500]}")
    sys.exit(1)
