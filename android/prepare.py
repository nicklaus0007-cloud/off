from pathlib import Path
import shutil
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
for node in ET.parse('AndroidManifest.xml').find('application'):
    if node.tag == 'activity':
        node.remove(node.find('intent-filter'))
        node.set(attr+'exported','false')
    app.append(node)
shutil.copytree('res', base/'res', dirs_exist_ok=True)
app.set(attr+'icon','@mipmap/off_launcher')
app.set(attr+'roundIcon','@mipmap/off_launcher')
tree.write(manifest, encoding='utf-8')
with Path('src-tauri/gen/android/app/proguard-rules.pro').open('a') as rules:
    rules.write('\n-keep class app.off.local.Scan { *; }\n')
    rules.write('\n-keep class app.off.local.ScannerPlugin { *; }\n-keep class app.off.local.FolderArgs { *; }\n')

