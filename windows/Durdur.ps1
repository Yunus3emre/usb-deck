$bridge = Join-Path $PSScriptRoot 'Bridge.ps1'
$escaped = [regex]::Escape($bridge)
$matches = Get-CimInstance Win32_Process -Filter "Name = 'powershell.exe'" -ErrorAction SilentlyContinue |
  Where-Object { $_.CommandLine -match $escaped }
foreach ($process in $matches) { Stop-Process -Id $process.ProcessId -Force -ErrorAction SilentlyContinue }
