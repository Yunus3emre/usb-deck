$bridge = Join-Path $PSScriptRoot 'Bridge.ps1'
$escaped = [regex]::Escape($bridge)
function Get-BridgeProcess {
 Get-CimInstance Win32_Process -Filter "Name = 'powershell.exe'" -ErrorAction SilentlyContinue |
  Where-Object { $_.CommandLine -match $escaped }
}
# Ask the bridge to stop on its own first, so it removes its tray icon and closes the connection cleanly.
try {
 $signal = [System.Threading.EventWaitHandle]::OpenExisting('Local\UsbDeckBridgeExit')
 [void]$signal.Set(); $signal.Dispose()
 $deadline = (Get-Date).AddSeconds(8)
 while ((Get-BridgeProcess) -and (Get-Date) -lt $deadline) { Start-Sleep -Milliseconds 300 }
} catch { }
# Whatever is still running (an older version, or a bridge that did not answer) is stopped forcibly.
foreach ($process in @(Get-BridgeProcess)) { Stop-Process -Id $process.ProcessId -Force -ErrorAction SilentlyContinue }
