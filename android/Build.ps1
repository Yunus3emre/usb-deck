param(
 [Parameter(Mandatory=$true)][string]$SigningKey,
 [string]$SdkPath = $env:ANDROID_HOME,
 [string]$JavaHome = $env:JAVA_HOME,
 [string]$BuildToolsVersion = '36.0.0',
 [int]$PlatformVersion = 35
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$build = Join-Path $root '.build\android'
$output = Join-Path $root 'downloads\USB-Ses.apk'
if (-not $SdkPath) { $SdkPath = $env:ANDROID_SDK_ROOT }
if (-not $SdkPath) { $SdkPath = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
if (-not $JavaHome) { $JavaHome = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr' }
$tools = Join-Path $SdkPath "build-tools\$BuildToolsVersion"
$android = Join-Path $SdkPath "platforms\android-$PlatformVersion\android.jar"
$SigningKey = (Resolve-Path -LiteralPath $SigningKey).Path
if (-not $env:USB_DECK_STORE_PASSWORD) { throw 'Set USB_DECK_STORE_PASSWORD to the keystore password before building.' }
$keyPasswordEnv = if ($env:USB_DECK_KEY_PASSWORD) { 'USB_DECK_KEY_PASSWORD' } else { 'USB_DECK_STORE_PASSWORD' }
foreach ($file in @("$JavaHome\bin\javac.exe",$android,"$tools\d8.bat","$tools\aapt.exe","$tools\zipalign.exe","$tools\apksigner.bat")) {
 if (-not (Test-Path -LiteralPath $file)) { throw "Required build tool missing: $file" }
}
$run = Join-Path $build ([guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force "$run\classes","$run\dex",(Split-Path $output -Parent) | Out-Null
$previousJavaHome = $env:JAVA_HOME
try {
 $env:JAVA_HOME = $JavaHome
 & "$JavaHome\bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath $android -d "$run\classes" (Get-ChildItem "$PSScriptRoot\*.java").FullName
 if ($LASTEXITCODE) { throw 'javac failed' }
 $classes = (Get-ChildItem "$run\classes" -Recurse -Filter *.class).FullName
 & "$tools\d8.bat" --min-api 19 --lib $android --output "$run\dex" $classes
 if ($LASTEXITCODE) { throw 'd8 failed' }
 & "$tools\aapt.exe" package -f -M "$PSScriptRoot\AndroidManifest.xml" -I $android -F "$run\unsigned.apk"
 if ($LASTEXITCODE) { throw 'aapt failed' }
 Push-Location "$run\dex"
 try {
  & "$tools\aapt.exe" add "$run\unsigned.apk" classes.dex
  if ($LASTEXITCODE) { throw 'aapt add failed' }
 } finally { Pop-Location }
 & "$tools\zipalign.exe" -f 4 "$run\unsigned.apk" "$run\aligned.apk"
 if ($LASTEXITCODE) { throw 'zipalign failed' }
 & "$tools\apksigner.bat" sign --ks $SigningKey --ks-pass env:USB_DECK_STORE_PASSWORD --key-pass "env:$keyPasswordEnv" --min-sdk-version 19 --v1-signing-enabled true --out $output "$run\aligned.apk"
 if ($LASTEXITCODE) { throw 'APK signing failed' }
 & "$tools\apksigner.bat" verify --verbose $output
 if ($LASTEXITCODE) { throw 'APK signature verification failed' }
 Write-Host "APK ready: $output"
} finally { $env:JAVA_HOME = $previousJavaHome }
