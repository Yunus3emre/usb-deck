param([string]$Serial = $env:USB_DECK_SERIAL)
$ErrorActionPreference = 'Stop'
$version = '7.9'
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
 Add-Type -Path (Join-Path $PSScriptRoot 'Native.cs'),(Join-Path $PSScriptRoot 'Mixer.cs'),(Join-Path $PSScriptRoot 'ClipboardStore.cs'),(Join-Path $PSScriptRoot 'UsbAuth.cs'),(Join-Path $PSScriptRoot 'Macro.cs') -ReferencedAssemblies System.Security
 Add-Type -Path (Join-Path $PSScriptRoot 'ComputerStatus.cs') -ReferencedAssemblies System.Management
 Add-Type -Path (Join-Path $PSScriptRoot 'MediaStore.cs') -ReferencedAssemblies System.Drawing
 [UsbDeck.ComputerStatus]::Start()
 Add-Type -AssemblyName System.Windows.Forms
 Add-Type -Path (Join-Path $PSScriptRoot 'Tray.cs') -ReferencedAssemblies System.Windows.Forms,System.Drawing
 [UsbDeck.Tray]::Start($PSScriptRoot, $version)
 . (Join-Path $PSScriptRoot 'AppCatalog.ps1')
 Initialize-AppIcons
 try { $appEntries=@(Read-AppCatalog) } catch { $appEntries=@(); Write-Log ('Application list could not be read: '+$_.Exception.Message) }
 $launchers=@(Get-AppTiles $appEntries)
 try { $hotkeyEntries=@(Read-HotkeyCatalog) } catch { $hotkeyEntries=@(); Write-Log ('Hotkey list could not be read: '+$_.Exception.Message) }
 $hotkeys=@(Get-HotkeyTiles $hotkeyEntries)
 # Applications.json and Kisayollar.json are watched together: a change to either sends both lists again.
 function Get-CatalogStamp { (@($script:CatalogPath,$script:HotkeyPath) | ForEach-Object { if(Test-Path $_){(Get-Item $_).LastWriteTimeUtc.Ticks}else{0} }) -join '|' }
 $catalogStamp=Get-CatalogStamp
 $catalogVersion=1; $lastCatalogSent=-1
 # Pinned clipboard items, kept encrypted for this Windows user (see ClipboardStore.Load).
 [UsbDeck.ClipboardStore]::Load((Join-Path $env:LOCALAPPDATA 'UsbDeck\clipboard-pins.dat'))
 $clipRunspace=[runspacefactory]::CreateRunspace(); $clipRunspace.ApartmentState='STA'; $clipRunspace.ThreadOptions='ReuseThread'; $clipRunspace.Open()
 $clipWorker=[powershell]::Create(); $clipWorker.Runspace=$clipRunspace
 [void]$clipWorker.AddCommand((Join-Path $PSScriptRoot 'ClipboardWorker.ps1'))
 $clipAsync=$clipWorker.BeginInvoke()
 $mediaRunspace=[runspacefactory]::CreateRunspace(); $mediaRunspace.Open()
 $mediaWorker=[powershell]::Create(); $mediaWorker.Runspace=$mediaRunspace
 [void]$mediaWorker.AddCommand((Join-Path $PSScriptRoot 'MediaWorker.ps1'))
 $mediaAsync=$mediaWorker.BeginInvoke()
 $requestedSerial = $Serial
 Write-Log "USB Deck $version started"
 # Opens USB Deck on the tablet (and wakes its screen) once each time the tablet appears on adb.
 $openedFor = ''
 function Open-TabletApp([string]$Device) {
  $previous = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { & $adb -s $Device shell 'am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n local.usbses/.MainActivity' *> $null }
  finally { $ErrorActionPreference = $previous }
 }
 # Short Turkish status for the tray icon, from the English reason in the log.
 function Get-StatusText([string]$Message) {
  if ($Message -like 'Multiple devices*') { return 'Birden fazla cihaz bağlı' }
  if ($Message -like '*key unavailable*') { return 'Tablette USB Deck 7.1+ kurulu değil' }
  if ($Message -like 'Tablet closed*') { return 'Tablette USB Deck açık değil' }
  if ($Message -like '*USB key check*') { return 'Tablet doğrulanamadı' }
  return 'Bağlantı bekleniyor'
 }
 # The tablet app's USB key, read over adb (only the adb shell may read it); cached per device serial.
 $usbKeys=@{}; $lastRetry=''
 function Get-UsbKey([string]$Device) {
  if ($usbKeys.ContainsKey($Device)) { return $usbKeys[$Device] }
  $output = (& $adb -s $Device shell ('content query --uri ' + [UsbDeck.UsbAuth]::KeyUri)) | Out-String
  $key = [UsbDeck.UsbAuth]::ParseKey($output)
  if (-not $key) { throw 'USB Deck key unavailable: install USB Deck 7.1 or newer on the tablet' }
  $usbKeys[$Device] = $key
  return $key
 }
 $apps=@(); $outputs=@(); $nextScan=[datetime]::MinValue; $errorId=0; $errorMessage=''
 $view=-1; $pasteAck=0; $lastClipRevision=-1; $nextClipSend=[datetime]::MinValue
 $powerKind=''; $powerDeadline=[datetime]::MinValue; $powerDelay=20
 # Runs shutdown.exe; it reports a failure (no right to shut down, nothing to cancel) only through its exit code.
 function Invoke-Shutdown([string[]]$Arguments) {
  $previous = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { & (Join-Path $env:WINDIR 'System32\shutdown.exe') @Arguments *> $null; return $LASTEXITCODE } finally { $ErrorActionPreference = $previous }
 }
 while (-not [UsbDeck.Tray]::ExitRequested) {
  $tcp = $null
  try {
   $devices = & $adb devices
   if ($LASTEXITCODE -ne 0) { throw 'ADB devices failed' }
   $ready = @($devices | ForEach-Object { if ($_ -match '^(\S+)\s+device\s*$') { $Matches[1] } })
   if (($requestedSerial -and $ready -notcontains $requestedSerial) -or (-not $requestedSerial -and $ready.Count -eq 0)) {
    $openedFor = ''
    [UsbDeck.Tray]::SetStatus($false, 'Tablet bağlı değil')
    Start-Sleep -Seconds 2; continue
   }
   if ($requestedSerial) { $serial = $requestedSerial } else {
    if ($ready.Count -gt 1) { throw 'Multiple devices connected. Set USB_DECK_SERIAL or pass -Serial.' }
    $serial = $ready[0]
   }
   if ($serial -ne $openedFor) { Open-TabletApp $serial; $openedFor = $serial }
   & $adb -s $serial forward tcp:18765 tcp:18765 | Out-Null
   if ($LASTEXITCODE -ne 0) { throw 'ADB forward failed' }
   $tcp = New-Object Net.Sockets.TcpClient
   $tcp.Connect('127.0.0.1',18765)
   $tcp.ReceiveTimeout=3000; $tcp.SendTimeout=3000
   $stream=$tcp.GetStream()
   $reader=New-Object IO.StreamReader($stream)
   $writer=New-Object IO.StreamWriter($stream)
   $writer.AutoFlush=$true
   # Both sides prove the USB key (see android/UsbKey.java) before any state or command is exchanged.
   $key = Get-UsbKey $serial
   $clientNonce = [UsbDeck.UsbAuth]::Nonce()
   $writer.WriteLine('HELLO5|' + $clientNonce)
   $hello = $reader.ReadLine()
   if ($null -eq $hello) { throw 'Tablet closed the connection: open USB Deck 7.1 or newer on the tablet' }
   $parts = $hello.Split('|')
   if ($parts.Count -ne 3 -or $parts[0] -ne 'AUTH5' -or -not [UsbDeck.UsbAuth]::IsHex64($parts[1])) { throw 'Invalid handshake from tablet' }
   $serverNonce = $parts[1]
   if (-not [UsbDeck.UsbAuth]::Matches($parts[2], [UsbDeck.UsbAuth]::Proof($key, 'server', $clientNonce, $serverNonce))) {
    $usbKeys.Remove($serial)
    throw 'Tablet failed the USB key check; no data was sent'
   }
   $writer.WriteLine('AUTH5|' + [UsbDeck.UsbAuth]::Proof($key, 'client', $clientNonce, $serverNonce))
   if ($lastRetry) { Write-Log 'Tablet authenticated'; $lastRetry = '' }
   [UsbDeck.Tray]::SetStatus($true, 'Tablet bağlı')
   $view=-1; $lastClipRevision=-1; $lastCatalogSent=-1; $lastArtworkSent=-1; $nextTimeSend=[datetime]::MinValue; $sentIcons=@{}
   while (-not [UsbDeck.Tray]::ExitRequested) {
    if([datetime]::UtcNow -ge $nextScan){
     try { $apps=@([UsbDeck.Mixer]::Apps()); $outputs=@([UsbDeck.Mixer]::Outputs()) } catch { $apps=@(); $outputs=@(); Write-Log ('Audio scan failed: '+$_.Exception.Message) }
     $nextScan=[datetime]::UtcNow.AddSeconds(1)
     $stamp=Get-CatalogStamp
     if($stamp -ne $catalogStamp){
      try{$fresh=@(Read-AppCatalog);$tiles=@(Get-AppTiles $fresh);$keys=@(Read-HotkeyCatalog);$keyTiles=@(Get-HotkeyTiles $keys);$appEntries=$fresh;$launchers=$tiles;$hotkeyEntries=$keys;$hotkeys=$keyTiles;$catalogStamp=$stamp;$catalogVersion++}catch{Write-Log 'Application or hotkey list could not be refreshed'}
     }
    }
    $audio=[UsbDeck.Audio]::State().Split('|')
    $state=@{Volume=[int]$audio[1];Mute=[int]$audio[2];Mic=[int]$audio[3];Apps=$apps;Outputs=$outputs;ErrorId=$errorId;Error=$errorMessage;PasteAck=$pasteAck;HistoryStatus=[UsbDeck.ClipboardStore]::HistoryStatus}
    # The computer's clock for the tablet header (the tablet's own date can be far off): on connect, then every 30 s.
    if([datetime]::UtcNow -ge $nextTimeSend){$state.Time=[datetime]::Now.ToString('yyyy-MM-ddTHH:mm:ss',[Globalization.CultureInfo]::InvariantCulture);$nextTimeSend=[datetime]::UtcNow.AddSeconds(30)}
    if($lastCatalogSent -ne $catalogVersion){$state.Launchers=$launchers;$state.Hotkeys=$hotkeys;$lastCatalogSent=$catalogVersion}
    # A restart or shutdown asked from the tablet waits $powerDelay seconds; the tablet counts down and can cancel it.
    if($powerKind){$left=[int][math]::Ceiling(($powerDeadline-[datetime]::UtcNow).TotalSeconds);if($left -gt 0){$state.Power=@{Kind=$powerKind;Seconds=$left}}else{$powerKind=''}}
    # Program icons for the Sound page's app list: each once per connection, two per poll at most.
    $newIcons=@{}
    foreach($a in $apps){ if($a.Icon -and -not $sentIcons.ContainsKey($a.Icon) -and $newIcons.Count -lt 2){ $sentIcons[$a.Icon]=$true; try{ $path=[UsbDeck.Mixer]::IconPath($a.Icon); if($path){ $newIcons[$a.Icon]=[UsbDeck.AppIcons]::Read($path,0) } }catch{} } }
    if($newIcons.Count){$state.AppIcons=$newIcons}
    if($view -eq 6){$state.Computer=[UsbDeck.ComputerStatus]::Read()}
    if($view -eq 6){
     # Now playing, only while the Home page is open; the artwork goes once per track.
     $media=[UsbDeck.MediaStore]::Snapshot(); $state.Media=$media
     if($media -and $media.ArtworkId -ne $lastArtworkSent){$state.Artwork=[UsbDeck.MediaStore]::Artwork($media.ArtworkId);$lastArtworkSent=$media.ArtworkId}
    }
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
      '^EDITKEYS$' { Start-Process -FilePath (Join-Path $PSScriptRoot 'Uygulamalar.exe') -ArgumentList '/kisayollar'; break }
      '^HOTKEY:([a-f0-9]{32})$' {
       $id=$Matches[1];$entry=$hotkeyEntries | Where-Object Id -eq $id | Select-Object -First 1
       if(-not $entry){throw 'Hotkey unavailable'}
       [UsbDeck.Macro]::Run($entry.Steps); break
      }
      '^POWER:SLEEP$' { [UsbDeck.Power]::Sleep(); break }
      '^POWER:(RESTART|SHUTDOWN)$' {
       $kind=$Matches[1]; $flag=if($kind -eq 'RESTART'){'/r'}else{'/s'}
       $note=if($kind -eq 'RESTART'){'USB Deck: tabletten yeniden başlatma istendi.'}else{'USB Deck: tabletten kapatma istendi.'}
       if((Invoke-Shutdown @($flag,'/t',"$powerDelay",'/c',$note)) -ne 0){throw 'shutdown.exe refused'}
       $powerKind=$kind; $powerDeadline=[datetime]::UtcNow.AddSeconds($powerDelay); break
      }
      '^POWER:CANCEL$' { [void](Invoke-Shutdown @('/a')); $powerKind=''; break }
      '^CLIP:([a-f0-9]{32})$' {
       $text=[UsbDeck.ClipboardStore]::Read($Matches[1])
       [System.Windows.Forms.Clipboard]::SetText($text,[System.Windows.Forms.TextDataFormat]::UnicodeText)
       [UsbDeck.Keys]::Shortcut(0x56); $pasteAck++; break
      }
      '^CLIPREMOVE:([a-f0-9]{32})$' { [UsbDeck.ClipboardStore]::Remove($Matches[1]); break }
      '^CLIPPIN:([a-f0-9]{32})$' { [UsbDeck.ClipboardStore]::TogglePin($Matches[1]); break }
      '^CLIPHIDE:([a-f0-9]{32})$' { [UsbDeck.ClipboardStore]::ToggleHidden($Matches[1]); break }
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
      '^LOCK$' { [UsbDeck.Keys]::Lock(); break }
      '^TASKMGR$' { Start-Process taskmgr.exe; break }
      '^BROWSER$' { Start-Process 'https://www.google.com'; break }
      '^FILES$' { Start-Process explorer.exe; break }
      '^NOTEPAD$' { Start-Process notepad.exe; break }
      '^CALC$' { Start-Process calc.exe; break }
      '^NONE$' { break }
      default { throw 'Unknown command rejected' }
     }
     if ($command -ne 'NONE') { Write-Log $command }
    } catch { $errorId++; $errorMessage=if($command -like 'HOTKEY:*'){if($_.Exception.InnerException -is [InvalidOperationException] -or $_.Exception -is [InvalidOperationException]){'busy'}else{'hotkey'}}elseif($command -like 'POWER:*'){'power'}elseif($command -like 'CLIPPIN:*'){'pin'}elseif($command -like 'CLIP*'){'clipboard'}elseif($command -like 'LAUNCH:*' -or $command -eq 'EDITAPPS' -or $command -eq 'EDITKEYS'){'launcher'}else{'action'}; Write-Log ('Command failed: ' + $command + ' ' + $_.Exception.GetType().Name) }
    Start-Sleep -Milliseconds 100
   }
   [UsbDeck.Tray]::SetStatus($false, 'Bağlantı bekleniyor')
  } catch {
   # The same failure repeats every two seconds while it lasts (no tablet app, several devices): log it once.
   $message = $_.Exception.Message
   [UsbDeck.Tray]::SetStatus($false, (Get-StatusText $message))
   if ($message -ne $lastRetry) { Write-Log ('Connection retry: ' + $message); $lastRetry = $message }
   Start-Sleep -Seconds 2
  } finally { if($tcp){$tcp.Close()} }
 }
 Write-Log 'USB Deck stopped'
} catch { Write-Log ('Fatal: ' + $_.Exception.Message) } finally { if ('UsbDeck.Tray' -as [type]){[UsbDeck.Tray]::Stop()}; if ('UsbDeck.ComputerStatus' -as [type]){[UsbDeck.ComputerStatus]::Stop()}; if($mediaWorker){[UsbDeck.MediaStore]::Running=$false;$mediaWorker.Stop();$mediaWorker.Dispose();$mediaRunspace.Dispose()}; if($clipWorker){[UsbDeck.ClipboardStore]::Running=$false;$clipWorker.Stop();$clipWorker.Dispose();$clipRunspace.Dispose()}; $mutex.ReleaseMutex(); $mutex.Dispose() }
