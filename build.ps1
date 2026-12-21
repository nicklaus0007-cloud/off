param($Tools="$HOME\AppData\Local\Temp\odf-build")
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$jdk=(Get-ChildItem $Tools -Directory -Filter 'jdk-17*' | Select-Object -First 1).FullName
$b="$Tools\android-15"
$api="$Tools\android-35\android.jar"
function Invoke-BuildTool($exe){ & $exe @args; if($LASTEXITCODE){throw "Échec $exe"} }
$out="build\$([guid]::NewGuid().ToString('N'))"
New-Item -ItemType Directory "$out\classes" | Out-Null
Invoke-BuildTool "$b\aapt2.exe" compile --dir res -o "$out\res.zip"
Invoke-BuildTool "$b\aapt2.exe" link -I $api --manifest AndroidManifest.xml -o "$out\base.apk" "$out\res.zip"
$src=(Get-ChildItem src -Filter *.java).FullName
Invoke-BuildTool "$jdk\bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath "$api;$b\core-lambda-stubs.jar" -d "$out\classes" @src
Invoke-BuildTool "$jdk\bin\jar.exe" cf "$out\code.jar" -C "$out\classes" .
Invoke-BuildTool "$jdk\bin\java.exe" -cp "$b\lib\d8.jar" com.android.tools.r8.D8 --min-api 29 --lib $api --output $out "$out\code.jar"
Invoke-BuildTool "$jdk\bin\jar.exe" uf "$out\base.apk" -C $out classes.dex
Invoke-BuildTool "$b\zipalign.exe" -f 4 "$out\base.apk" "$out\aligned.apk"
$key="$env:TEMP\odf-test.jks"
if(!(Test-Path $key)){
 Invoke-BuildTool "$jdk\bin\keytool.exe" -genkeypair -keystore $key -storepass android -keypass android -alias debug -keyalg RSA -validity 3650 -dname "CN=ODF Test"
}
Invoke-BuildTool "$jdk\bin\java.exe" -jar "$b\lib\apksigner.jar" sign --ks $key --ks-pass pass:android --out ODF-test.apk "$out\aligned.apk"
Invoke-BuildTool "$jdk\bin\java.exe" -jar "$b\lib\apksigner.jar" verify --verbose ODF-test.apk
Invoke-BuildTool "$b\aapt.exe" dump badging ODF-test.apk
