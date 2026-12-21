from pathlib import Path
import shutil
import xml.etree.ElementTree as ET

base = Path('src-tauri/gen/android/app/src/main')
src = base / 'java/app/odf/local'
src.mkdir(parents=True, exist_ok=True)
for path in [*Path('src').glob('*.java'), Path('android/ScannerPlugin.kt')]:
    shutil.copy(path, src)
ns = 'http://schemas.android.com/apk/res/android'
ET.register_namespace('android', ns)
attr = '{' + ns + '}'
manifest = base / 'AndroidManifest.xml'
tree = ET.parse(manifest)
root = tree.getroot()
for permission in root.findall('uses-permission'):
    if permission.get(attr+'name') == 'android.permission.INTERNET':
        root.remove(permission)
app = root.find('application')
app.set(attr+'label','ODF 0.4')
app.find('activity').set(attr+'label','ODF 0.4')
gradle = base.parents[1] / 'build.gradle.kts'
config = gradle.read_text()
assert 'defaultConfig {' in config
gradle.write_text(config.replace('defaultConfig {', 'defaultConfig {\n        applicationIdSuffix = ".preview04"', 1))
capture = src / 'Capture.java'
capture.write_text(capture.read_text().replace('app.odf.local.capture','app.odf.local.preview04.capture'))
app.set(attr+'allowBackup','false')
for node in ET.parse('AndroidManifest.xml').find('application'):
    if node.tag == 'provider':
        node.set(attr+'authorities','app.odf.local.preview04.capture')
    if node.tag == 'activity':
        node.remove(node.find('intent-filter'))
        node.set(attr+'exported','false')
        node.set(attr+'theme','@android:style/Theme.Material.Light.NoActionBar')
    app.append(node)
shutil.copy('res/drawable/icon.xml',base/'res/drawable/odf.xml')
app.set(attr+'icon','@drawable/odf')
app.set(attr+'roundIcon','@drawable/odf')
tree.write(manifest, encoding='utf-8')
with Path('src-tauri/gen/android/app/proguard-rules.pro').open('a') as rules:
    rules.write('\n-keep class app.odf.local.Scan { *; }\n')
    rules.write('\n-keep class app.odf.local.ScannerPlugin { *; }\n-keep class app.odf.local.FolderArgs { *; }\n')

