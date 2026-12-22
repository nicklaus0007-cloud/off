from pathlib import Path
import hashlib
import shutil
import urllib.request
import xml.etree.ElementTree as ET

base = Path('src-tauri/gen/android/app/src/main')
src = base / 'java/app/off/local'
src.mkdir(parents=True, exist_ok=True)
for path in [*Path('src').glob('*.java'), *Path('android').glob('*.kt')]:
    shutil.copy(path, src)
ns = 'http://schemas.android.com/apk/res/android'
ET.register_namespace('android', ns)
attr = '{' + ns + '}'
manifest = base / 'AndroidManifest.xml'
tree = ET.parse(manifest)
root = tree.getroot()
for permission in root.findall('uses-permission'):
    root.remove(permission)
app = root.find('application')
app.set(attr+'label','OFF')
app.find('activity').set(attr+'label','OFF')
app.set(attr+'allowBackup','false')
# Android 16 n'appelle plus onBackPressed sans cette option : Retour quitterait le dossier
app.set(attr+'enableOnBackInvokedCallback','false')
ours = ET.parse('AndroidManifest.xml').getroot()
for tag in ('uses-permission', 'uses-feature'):
    for node in ours.findall(tag):
        root.append(node)
for node in ours.find('application'):
    app.append(node)
shutil.copytree('res', base/'res', dirs_exist_ok=True)
app.set(attr+'icon','@mipmap/off_launcher')
app.set(attr+'roundIcon','@mipmap/off_launcher')
tree.write(manifest, encoding='utf-8')

# Reconnaissance de texte embarquée : aucun téléchargement par l'application
models = {
    'fra': 'ced037562e8c80c13122dece28dd477d399af80911a28791a66a63ac1e3445ca',
    'eng': '7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2',
}
data = base / 'assets/tessdata'
data.mkdir(parents=True, exist_ok=True)
for lang, digest in models.items():
    url = f'https://github.com/tesseract-ocr/tessdata_fast/raw/4.1.0/{lang}.traineddata'
    body = urllib.request.urlopen(url, timeout=60).read()
    if hashlib.sha256(body).hexdigest() != digest:
        raise SystemExit(f'Empreinte inattendue pour {lang} : {hashlib.sha256(body).hexdigest()}')
    (data / f'{lang}.traineddata').write_bytes(body)

android = Path('src-tauri/gen/android')
gradle = android / 'app/build.gradle.kts'
text = gradle.read_text(encoding='utf-8')
libraries = [
    'androidx.camera:camera-camera2:1.5.0', 'androidx.camera:camera-lifecycle:1.5.0', 'androidx.camera:camera-view:1.5.0',
    'com.tom-roush:pdfbox-android:2.0.27.0', 'cz.adaptech.tesseract4android:tesseract4android:4.9.0',
]
assert text.count('\ndependencies {') == 1
text = text.replace('\ndependencies {', '\ndependencies {' + ''.join(f'\n    implementation("{x}")' for x in libraries))
gradle.write_text(text, encoding='utf-8')
project = android / 'build.gradle.kts'
text = project.read_text(encoding='utf-8')
head, tail = text.split('allprojects {', 1)
# JitPack ne sert que pour Tesseract
tail = tail.replace('mavenCentral()', 'mavenCentral()\n        maven { url = uri("https://jitpack.io"); content { includeGroup("cz.adaptech.tesseract4android") } }', 1)
project.write_text(head + 'allprojects {' + tail, encoding='utf-8')
with Path('src-tauri/gen/android/app/proguard-rules.pro').open('a') as rules:
    rules.write('\n-keep class app.off.local.Scan { *; }\n')
    rules.write('\n-keep class app.off.local.ScannerPlugin { *; }\n-keep class app.off.local.RunArgs { *; }\n')
    rules.write('-keep class com.googlecode.tesseract.** { *; }\n-keep class com.googlecode.leptonica.** { *; }\n-keep class com.tom_roush.** { *; }\n-dontwarn com.gemalto.jp2.**\n-dontwarn org.bouncycastle.**\n-dontwarn javax.naming.**\n')

