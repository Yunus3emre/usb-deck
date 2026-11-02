param([string]$Serial = $env:USB_DECK_SERIAL)
$ErrorActionPreference = 'Stop'
$mutex = New-Object System.Threading.Mutex($false, 'Local\UsbSesBridge')
try { $owned = $mutex.WaitOne(0) } catch [System.Threading.AbandonedMutexException] { $owned = $true }
if (-not $owned) { $mutex.Dispose(); exit }
$log = Join-Path $PSScriptRoot 'bridge.log'
function Write-Log([string]$text) {
 if ((Test-Path $log) -and (Get-Item $log).Length -gt 524288) { Move-Item -LiteralPath $log -Destination "$log.old" -Force }
 Add-Content -LiteralPath $log -Value ((Get-Date).ToString('s') + ' ' + $text)
}
try {
 $adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
 if (-not (Test-Path $adb)) { $adb = (Get-Command adb -ErrorAction Stop).Source }
 Add-Type -Path (Join-Path $PSScriptRoot 'Native.cs'),(Join-Path $PSScriptRoot 'Mixer.cs'),(Join-Path $PSScriptRoot 'ClipboardStore.cs')
 Add-Type -Path (Join-Path $PSScriptRoot 'ComputerStatus.cs') -ReferencedAssemblies System.Management
 [UsbDeck.ComputerStatus]::Start()
 Add-Type -AssemblyName System.Windows.Forms
 . (Join-Path $PSScriptRoot 'AppCatalog.ps1')
 $appEntries=@(Read-AppCatalog); $launchers=@(Get-AppTiles $appEntries)
 $catalogStamp=if(Test-Path $script:CatalogPath){(Get-Item $script:CatalogPath).LastWriteTimeUtc.Ticks}else{0}
 $catalogVersion=1; $lastCatalogSent=-1
 $clipRunspace=[runspacefactory]::CreateRunspace(); $clipRunspace.ApartmentState='STA'; $clipRunspace.ThreadOptions='ReuseThread'; $clipRunspace.Open()
 $clipWorker=[powershell]::Create(); $clipWorker.Runspace=$clipRunspace
 [void]$clipWorker.AddCommand((Join-Path $PSScriptRoot 'ClipboardWorker.ps1'))
 $clipAsync=$clipWorker.BeginInvoke()
 $requestedSerial = $Serial
 Write-Log 'USB Deck 7.0 started'
 $apps=@(); $outputs=@(); $nextScan=[datetime]::MinValue; $errorId=0; $errorMessage=''
 $view=-1; $pasteAck=0; $lastClipRevision=-1; $nextClipSend=[datetime]::MinValue
 while ($true) {
  $tcp = $null
  try {
   $devices = & $adb devices
   if ($LASTEXITCODE -ne 0) { throw 'ADB devices failed' }
   $ready = @($devices | ForEach-Object { if ($_ -match '^(\S+)\s+device\s*$') { $Matches[1] } })
   if ($requestedSerial) {
    if ($ready -notcontains $requestedSerial) { Start-Sleep -Seconds 2; continue }
    $serial = $requestedSerial
   } else {
    if ($ready.Count -eq 0) { Start-Sleep -Seconds 2; continue }
    if ($ready.Count -gt 1) { throw 'Multiple devices connected. Set USB_DECK_SERIAL or pass -Serial.' }
    $serial = $ready[0]
   }
   & $adb -s $serial forward tcp:18765 tcp:18765 | Out-Null
   if ($LASTEXITCODE -ne 0) { throw 'ADB forward failed' }
   $tcp = New-Object Net.Sockets.TcpClient
   $tcp.Connect('127.0.0.1',18765)
   $tcp.ReceiveTimeout=3000; $tcp.SendTimeout=3000
   $stream=$tcp.GetStream()
   $reader=New-Object IO.StreamReader($stream)
   $writer=New-Object IO.StreamWriter($stream)
   $writer.AutoFlush=$true
   $view=-1; $lastClipRevision=-1; $lastCatalogSent=-1
   while ($true) {
    if([datetime]::UtcNow -ge $nextScan){
     try { $apps=@([UsbDeck.Mixer]::Apps()); $outputs=@([UsbDeck.Mixer]::Outputs()) } catch { $apps=@(); $outputs=@(); Write-Log ('Audio scan failed: '+$_.Exception.Message) }
     $nextScan=[datetime]::UtcNow.AddSeconds(1)
     $stamp=if(Test-Path $script:CatalogPath){(Get-Item $script:CatalogPath).LastWriteTimeUtc.Ticks}else{0}
     if($stamp -ne $catalogStamp){
      try{$fresh=@(Read-AppCatalog);$tiles=@(Get-AppTiles $fresh);$appEntries=$fresh;$launchers=$tiles;$catalogStamp=$stamp;$catalogVersion++}catch{Write-Log 'Application list could not be refreshed'}
     }
    }
    $audio=[UsbDeck.Audio]::State().Split('|')
    $state=@{Volume=[int]$audio[1];Mute=[int]$audio[2];Mic=[int]$audio[3];Apps=$apps;Outputs=$outputs;ErrorId=$errorId;Error=$errorMessage;PasteAck=$pasteAck;HistoryStatus=[UsbDeck.ClipboardStore]::HistoryStatus}
    if($lastCatalogSent -ne $catalogVersion){$state.Launchers=$launchers;$lastCatalogSent=$catalogVersion}
    if($view -eq 8){$state.Computer=[UsbDeck.ComputerStatus]::Read()}
    if($view -eq 7){
     $revision=[UsbDeck.ClipboardStore]::Revision
     if($lastClipRevision -ne $revision -or [datetime]::UtcNow -ge $nextClipSend){$state.Clips=@([UsbDeck.ClipboardStore]::Snapshot());$lastClipRevision=$revision;$nextClipSend=[datetime]::UtcNow.AddSeconds(1)}
    } else { $lastClipRevision=-1 }
    $writer.WriteLine('POLL4|'+($state | ConvertTo-Json -Depth 5 -Compress))
    $reply=$reader.ReadLine()
    if ($null -eq $reply) { break }
    if($reply -notmatch '^VIEW:([0-8])\|(.+)$'){throw 'Invalid client response'}
    $view=[int]$Matches[1]; $command=$Matches[2]
    try {
     switch -Regex -CaseSensitive ($command) {
      '^LAUNCH:([a-f0-9]{32})$' {
       $id=$Matches[1];$entry=$appEntries | Where-Object Id -eq $id | Select-Object -First 1
       if(-not $entry -or -not(Test-Path -LiteralPath $entry.Path -PathType Leaf)){throw 'Application shortcut unavailable'}
       Start-Process -FilePath $entry.Path; break
      }
      '^EDITAPPS$' { Start-Process -FilePath (Join-Path $PSScriptRoot 'Uygulamalar.exe'); break }
      '^CLIP:([a-f0-9]{32})$' {
       $text=[UsbDeck.ClipboardStore]::Read($Matches[1])
       [System.Windows.Forms.Clipboard]::SetText($text,[System.Windows.Forms.TextDataFormat]::UnicodeText)
       [UsbDeck.Keys]::Shortcut(0x56); $pasteAck++; break
      }
      '^CLIPREMOVE:([a-f0-9]{32})$' { [UsbDeck.ClipboardStore]::Remove($Matches[1]); break }
      '^APPSET:([a-f0-9]{64}):(100|[0-9]{1,2})$' { [UsbDeck.Mixer]::SetApp($Matches[1],[int]$Matches[2]); $nextScan=[datetime]::MinValue; break }
      '^APPMUTE:([a-f0-9]{64})$' { [UsbDeck.Mixer]::MuteApp($Matches[1]); $nextScan=[datetime]::MinValue; break }
      '^OUTPUT:([a-f0-9]{64})$' { [UsbDeck.Mixer]::SelectOutput($Matches[1]); $nextScan=[datetime]::MinValue; break }
      '^UP$' { [UsbDeck.Audio]::Step(2); break }
      '^DOWN$' { [UsbDeck.Audio]::Step(-2); break }
      '^SET:(100|[0-9]{1,2})$' { [UsbDeck.Audio]::Set([int]$Matches[1]); break }
      '^MUTE$' { [UsbDeck.Audio]::Toggle($false); break }
      '^MIC$' { [UsbDeck.Audio]::Toggle($true); break }
      '^PLAY$' { [UsbDeck.Keys]::Tap(0xB3); break }
      '^PREV$' { [UsbDeck.Keys]::Tap(0xB1); break }
      '^NEXT$' { [UsbDeck.Keys]::Tap(0xB0); break }
      '^COPY$' { [UsbDeck.Keys]::Shortcut(0x43); break }
      '^PASTE$' { [UsbDeck.Keys]::Shortcut(0x56); break }
      '^UNDO$' { [UsbDeck.Keys]::Shortcut(0x5A); break }
      '^SHOT$' { [UsbDeck.Keys]::Screenshot(); break }
      '^BROWSER$' { Start-Process 'https://www.google.com'; break }
      '^FILES$' { Start-Process explorer.exe; break }
      '^NOTEPAD$' { Start-Process notepad.exe; break }
      '^CALC$' { Start-Process calc.exe; break }
      '^NONE$' { break }
      default { throw 'Unknown command rejected' }
     }
     if ($command -ne 'NONE') { Write-Log $command }
    } catch { $errorId++; $errorMessage=if($command -like 'CLIP*'){'clipboard'}elseif($command -like 'LAUNCH:*' -or $command -eq 'EDITAPPS'){'launcher'}else{'action'}; Write-Log ('Command failed: ' + $command + ' ' + $_.Exception.GetType().Name) }
    Start-Sleep -Milliseconds 100
   }
  } catch { Write-Log ('Connection retry: ' + $_.Exception.Message); Start-Sleep -Seconds 2 } finally { if($tcp){$tcp.Close()} }
 }
} catch { Write-Log ('Fatal: ' + $_.Exception.Message) } finally { if ('UsbDeck.ComputerStatus' -as [type]){[UsbDeck.ComputerStatus]::Stop()}; if($clipWorker){[UsbDeck.ClipboardStore]::Running=$false;$clipWorker.Stop();$clipWorker.Dispose();$clipRunspace.Dispose()}; $mutex.ReleaseMutex(); $mutex.Dispose() }
