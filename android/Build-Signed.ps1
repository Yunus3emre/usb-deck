# Builds and signs downloads\USB-Ses.apk without keeping the keystore password in plain text.
#
# The first run asks for the password once, checks it against the keystore and, if you agree, saves it next to the
# keystore as "<keystore>.password", encrypted with Windows DPAPI: only your Windows account on this computer can read
# it. Later runs use it without asking. Delete that file to be asked again.
param(
 [Parameter(Mandatory=$true)][string]$SigningKey,
 [string]$JavaHome = $env:JAVA_HOME
)
$ErrorActionPreference = 'Stop'
$SigningKey = (Resolve-Path -LiteralPath $SigningKey).Path
$secretFile = $SigningKey + '.password'
if (-not $JavaHome) { $JavaHome = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr' }
$keytool = Join-Path $JavaHome 'bin\keytool.exe'
if (-not (Test-Path -LiteralPath $keytool)) { throw "keytool not found: $keytool" }

function Test-KeystorePassword {
 # keytool reads the password from the environment variable, never from the command line.
 $previous = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
 try { & $keytool -list -keystore $SigningKey -storepass:env USB_DECK_STORE_PASSWORD *> $null; return ($LASTEXITCODE -eq 0) }
 finally { $ErrorActionPreference = $previous }
}

try {
 if (Test-Path -LiteralPath $secretFile) {
  $secure = (Get-Content -LiteralPath $secretFile -Raw).Trim() | ConvertTo-SecureString
  $env:USB_DECK_STORE_PASSWORD = [System.Net.NetworkCredential]::new('', $secure).Password
  if (-not (Test-KeystorePassword)) { throw "The saved password no longer opens the keystore. Delete $secretFile and run again." }
 } else {
  $secure = Read-Host 'Keystore parolasi' -AsSecureString
  $env:USB_DECK_STORE_PASSWORD = [System.Net.NetworkCredential]::new('', $secure).Password
  if (-not (Test-KeystorePassword)) { throw 'Keystore password is incorrect.' }
  Write-Host 'Parola dogru.'
  if ((Read-Host 'Parola bu bilgisayarda sifreli kaydedilsin mi? (E/H)') -match '^[EeYy]') {
   $secure | ConvertFrom-SecureString | Set-Content -LiteralPath $secretFile -Encoding ASCII
   Write-Host "Sifreli kaydedildi: $secretFile"
  }
 }
 & (Join-Path $PSScriptRoot 'Build.ps1') -SigningKey $SigningKey -JavaHome $JavaHome
 Write-Host 'BUILD-OK'
} catch {
 Write-Host ('BUILD-FAILED: ' + $_.Exception.Message)
 exit 1
} finally {
 Remove-Item Env:USB_DECK_STORE_PASSWORD -ErrorAction SilentlyContinue
}
