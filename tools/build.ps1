param(
    [switch]$SkipDex
)
$ErrorActionPreference = 'Continue'
$root = Split-Path $PSScriptRoot -Parent
if (-not $env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT = 'E:\AndroidSdk' }
$sdk = $env:ANDROID_SDK_ROOT
$bt = Join-Path $sdk 'build-tools\37.0.0'
$platformJar = Join-Path $sdk 'platforms\android-37.0\android.jar'
if (-not (Test-Path $platformJar)) { $platformJar = Join-Path $sdk 'platforms\android-37\android.jar' }
if (-not (Test-Path $platformJar)) { throw "Android platform jar not found under $sdk" }
$aapt2 = Join-Path $bt 'aapt2.exe'
$aidl = Join-Path $bt 'aidl.exe'
$d8 = Join-Path $bt 'd8.bat'
$zipalign = Join-Path $bt 'zipalign.exe'
$apksigner = Join-Path $bt 'apksigner.bat'
$out = Join-Path $root 'build'
if (Test-Path $out) { Remove-Item -Recurse -Force $out }
New-Item -ItemType Directory -Force -Path $out, (Join-Path $out 'classes'), (Join-Path $out 'gen'), (Join-Path $out 'dex') | Out-Null
$libs = @('shizuku-api.jar','shizuku-provider.jar','shizuku-shared.jar','shizuku-aidl.jar') | ForEach-Object { Join-Path $root "libs\$_" }
$cp = (@($platformJar) + $libs) -join ';'

Write-Host '== [1/7] aapt2 compile'
& $aapt2 compile --dir (Join-Path $root 'app\res') -o (Join-Path $out 'res.zip')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile failed' }

Write-Host '== [2/7] aapt2 link'
& $aapt2 link -o (Join-Path $out 'base.apk') -I $platformJar --manifest (Join-Path $root 'app\AndroidManifest.xml') --java (Join-Path $out 'gen') --min-sdk-version 34 --target-sdk-version 36 --version-code 1 --version-name '1.0.0' --auto-add-overlay (Join-Path $out 'res.zip')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link failed' }

Write-Host '== [3/7] aidl'
$aidlFile = Join-Path $root 'app\aidl\com\shadedeck\app\IDeckService.aidl'
& $aidl -I(Join-Path $root 'app\aidl') -I(Join-Path $root 'app\aidl\framework') -o (Join-Path $out 'gen') $aidlFile
if ($LASTEXITCODE -ne 0) { throw 'aidl failed' }

Write-Host '== [4/7] javac'
$sources = Get-ChildItem (Join-Path $root 'app\java'), (Join-Path $out 'gen') -Recurse -Filter '*.java' | ForEach-Object { $_.FullName }
$srcList = Join-Path $out 'sources.txt'
Set-Content -Path $srcList -Value ($sources | ForEach-Object { '"' + ($_ -replace '\\','/') + '"' }) -Encoding Ascii
& javac -nowarn -encoding UTF-8 -source 17 -target 17 -classpath $cp -d (Join-Path $out 'classes') "@$srcList"
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

Write-Host '== [5/7] d8'
$classFiles = Get-ChildItem (Join-Path $out 'classes') -Recurse -Filter '*.class' | ForEach-Object { $_.FullName }
$classList = Join-Path $out 'classes.txt'
Set-Content -Path $classList -Value ($classFiles | ForEach-Object { $_ -replace '\\','/' }) -Encoding Ascii
$d8log = Join-Path $out 'd8.log'
$libArgs = ($libs | ForEach-Object { '"' + $_ + '"' }) -join ' '
$d8cmd = '"' + $d8 + '" --lib "' + $platformJar + '" --min-api 34 --output "' + (Join-Path $out 'dex') + '" "@' + $classList + '" ' + $libArgs + ' > "' + $d8log + '" 2>&1'
cmd /c $d8cmd
if ($LASTEXITCODE -ne 0) { Get-Content $d8log -TotalCount 25; throw "d8 failed - see $d8log" }

Write-Host '== [6/7] package + zipalign'
$unsigned = Join-Path $out 'unsigned.apk'
Copy-Item (Join-Path $out 'base.apk') $unsigned -Force
$dexFiles = Get-ChildItem (Join-Path $out 'dex') -Filter '*.dex' | ForEach-Object { $_.FullName }
$python = 'E:\PyCharm\爬虫解释器\python3.10.11版本\python.exe'
if (Test-Path $python) {
    $env:SD_APK = $unsigned
    $env:SD_DEXDIR = Join-Path $out 'dex'
    & $python -c "import os,zipfile; z=zipfile.ZipFile(os.environ['SD_APK'],'a',zipfile.ZIP_DEFLATED); d=os.environ['SD_DEXDIR']; [z.write(os.path.join(d,f),f) for f in sorted(os.listdir(d)) if f.endswith('.dex')]; z.close()"
    if ($LASTEXITCODE -ne 0) { throw 'dex zip append failed' }
} else {
    & jar uf $unsigned -C (Join-Path $out 'dex') classes.dex
    if ($LASTEXITCODE -ne 0) { throw 'jar update failed' }
}
& $zipalign -f -p 4 $unsigned (Join-Path $out 'aligned.apk')
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

Write-Host '== [7/7] apksigner'
$keys = Join-Path $root 'keys'
New-Item -ItemType Directory -Force -Path $keys, (Join-Path $root 'dist') | Out-Null
$ks = Join-Path $keys 'shadedeck.keystore'
$ksPass = 'ShadeDeck#2026'
if (-not (Test-Path $ks)) {
    & keytool -genkeypair -keystore $ks -storepass $ksPass -keypass $ksPass -alias shadedeck -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=ShadeDeck, O=ShadeDeck, C=CN' 2>&1 | Out-File (Join-Path $out 'keytool.log') -Encoding UTF8
    if ($LASTEXITCODE -ne 0) { throw 'keytool failed' }
}
$final = Join-Path $root 'dist\ShadeDeck-v1.0.0.apk'
& $apksigner sign --ks $ks --ks-pass "pass:$ksPass" --key-pass "pass:$ksPass" --ks-key-alias shadedeck --min-sdk-version 34 --out $final (Join-Path $out 'aligned.apk')
if ($LASTEXITCODE -ne 0) { throw 'apksigner sign failed' }
& $apksigner verify --verbose --print-certs $final
if ($LASTEXITCODE -ne 0) { throw 'apksigner verify failed' }
Write-Host "`nBuilt: $final ($([math]::Round((Get-Item $final).Length / 1KB)) KB)" -ForegroundColor Green
