<#
Smoke test on a connected tablet: (re)starts USB Deck, opens every page from the navigation rail and fails if
the app crashes or loses focus. Optionally installs an APK first and saves a screenshot of each page.

  .\android\Test-Pages.ps1                                   # test what is installed
  .\android\Test-Pages.ps1 -Apk .\downloads\USB-Ses.apk      # install, then test
  .\android\Test-Pages.ps1 -Screenshots C:\temp\deck         # also save one PNG per page

Pages are found by their rail button's content description, so the test does not depend on screen size.
It starts the app on Pano ("--ei page 7", see MainActivity.openRequested) to read the rail while the screen is quiet.
This file is ASCII only: Windows PowerShell 5.1 reads files without a BOM in the system code page.
#>
param([string]$Apk, [string]$Screenshots)
$ErrorActionPreference = 'Stop'
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if (-not (Test-Path $adb)) { $adb = 'adb' }
$package = 'local.usbses'
# Rail labels; [char]0x131 is the Turkish dotless i.
$pages = @('Ana sayfa', 'Ses', ('K' + [char]0x131 + 'sayollar'), 'Pano')
$work = Join-Path ([IO.Path]::GetTempPath()) 'usb-deck-test'
New-Item -ItemType Directory -Force $work | Out-Null
if ($Screenshots) { New-Item -ItemType Directory -Force $Screenshots | Out-Null }

function Invoke-Adb([string[]]$Arguments) {
    $previous = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    try { $output = & $adb @Arguments 2>&1 | ForEach-Object { "$_" } } finally { $ErrorActionPreference = $previous }
    if ($LASTEXITCODE) { throw "adb $($Arguments -join ' ') failed: $output" }
    $output
}
function Get-Crash { (Invoke-Adb @('logcat', '-d', '-s', 'AndroidRuntime:E')) | Where-Object { $_ -match 'FATAL|Exception|at local\.usbses' } }
function Test-Focus { "$(Invoke-Adb @('shell', 'dumpsys', 'window', 'windows') | Select-String 'mCurrentFocus')" -match $package }
function Get-Screen([string]$Name) {
    if (-not $Screenshots) { return }
    Invoke-Adb @('shell', 'screencap', '-p', '/data/local/tmp/usb-deck-test.png') | Out-Null
    Invoke-Adb @('pull', '/data/local/tmp/usb-deck-test.png', (Join-Path $Screenshots "$Name.png")) | Out-Null
}
# Centre of each rail button (found by its content-desc), from one UI Automator dump. The dump needs a quiet
# screen: Home changes every second while media plays, and the "waiting for the computer" screen pulses, so the
# test opens the Pano page first and retries until the dump succeeds.
function Get-Tabs {
    $file = Join-Path $work 'ui.xml'
    for ($try = 1; ; $try++) {
        Invoke-Adb @('shell', 'rm', '-f', '/data/local/tmp/usb-deck-ui.xml') | Out-Null
        Invoke-Adb @('shell', 'uiautomator', 'dump', '/data/local/tmp/usb-deck-ui.xml') | Out-Null
        if ("$(Invoke-Adb @('shell', 'ls', '/data/local/tmp/usb-deck-ui.xml'))" -notmatch 'No such file') { break }
        if ($try -ge 15) { throw 'UI Automator could not read the screen' }
        Start-Sleep -Seconds 1
    }
    Invoke-Adb @('pull', '/data/local/tmp/usb-deck-ui.xml', $file) | Out-Null
    [xml]$ui = [IO.File]::ReadAllText($file, [Text.Encoding]::UTF8)
    $tabs = @{}
    foreach ($label in $pages) {
        $node = $ui.SelectNodes('//node') | Where-Object { $_.'content-desc' -eq $label } | Select-Object -First 1
        if (-not $node) { throw "No rail button '$label' on screen" }
        if ($node.bounds -notmatch '^\[(\d+),(\d+)\]\[(\d+),(\d+)\]$') { throw "Unreadable bounds for '$label'" }
        $tabs[$label] = @([int](([int]$Matches[1] + [int]$Matches[3]) / 2), [int](([int]$Matches[2] + [int]$Matches[4]) / 2))
    }
    $tabs
}
if ($Apk) {
    $result = Invoke-Adb @('install', '-r', $Apk)
    if (-not ($result -match 'Success')) { throw "Install failed: $result" }
    Write-Host "Installed $Apk"
}
Invoke-Adb @('logcat', '-c') | Out-Null
Invoke-Adb @('shell', 'am', 'start', '-a', 'android.intent.action.MAIN', '-c', 'android.intent.category.LAUNCHER', '-n', "$package/.MainActivity", '--ei', 'page', '7') | Out-Null
Start-Sleep -Seconds 4
$tabs = Get-Tabs

$failed = $false
foreach ($page in $pages) {
    if (-not (Test-Focus)) { Write-Host "FAIL  USB Deck is not in front before '$page'"; $failed = $true; break }
    $point = $tabs[$page]
    Invoke-Adb @('shell', 'input', 'tap', $point[0], $point[1]) | Out-Null
    Start-Sleep -Seconds 2
    $crash = Get-Crash
    if ($crash -or -not (Test-Focus)) { Write-Host "FAIL  $page"; $crash | Select-Object -First 8 | ForEach-Object { Write-Host "      $_" }; $failed = $true; break }
    Get-Screen ($pages.IndexOf($page).ToString() + '-' + ($page -replace '[^A-Za-z]', ''))
    Write-Host "ok    $page"
}
# Back to Home, as the app opens.
if (-not $failed) { $point = $tabs[$pages[0]]; Invoke-Adb @('shell', 'input', 'tap', $point[0], $point[1]) | Out-Null }
Invoke-Adb @('shell', 'rm', '-f', '/data/local/tmp/usb-deck-test.png', '/data/local/tmp/usb-deck-ui.xml') | Out-Null
if ($failed) { Write-Host 'TEST-FAILED'; exit 1 }
Write-Host 'TEST-OK'
