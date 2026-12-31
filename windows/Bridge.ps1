param([string]$Serial = $env:USB_DECK_SERIAL)
$ErrorActionPreference = 'Stop'
$version = '8.0'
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
 Add-Type -Path (Join-Path $PSScriptRoot 'Native.cs'),(Join-Path $PSScriptRoot 'Mixer.cs'),(Join-Path $PSScriptRoot 'ClipboardStore.cs'),(Join-Path $PSScriptRoot 'Macro.cs') -ReferencedAssemblies System.Security
 Add-Type -Path (Join-Path $PSScriptRoot 'ComputerStatus.cs') -ReferencedAssemblies System.Management
 Add-Type -Path (Join-Path $PSScriptRoot 'MediaStore.cs') -ReferencedAssemblies System.Drawing
 [UsbDeck.ComputerStatus]::Start()
 Add-Type -AssemblyName System.Windows.Forms
 # Together, because the tray menu adds and removes Wi-Fi devices.
 Add-Type -Path (Join-Path $PSScriptRoot 'UsbAuth.cs'),(Join-Path $PSScriptRoot 'Exchange.cs'),(Join-Path $PSScriptRoot 'WifiLink.cs'),(Join-Path $PSScriptRoot 'WifiDevices.cs'),(Join-Path $PSScriptRoot 'PairForm.cs'),(Join-Path $PSScriptRoot 'Tray.cs') -ReferencedAssemblies System.Windows.Forms,System.Drawing,System.Security
 [UsbDeck.WifiDevices]::Load((Join-Path $env:LOCALAPPDATA 'UsbDeck\wifi-devices.dat'))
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
 $catalogVersion=1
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
 $usbKeys=@{}; $usbRows=@{}; $lastRetry=''
 function Get-UsbKey([string]$Device) {
  if ($usbKeys.ContainsKey($Device)) { return $usbKeys[$Device] }
  $output = (& $adb -s $Device shell ('content query --uri ' + [UsbDeck.UsbAuth]::KeyUri)) | Out-String
  $key = [UsbDeck.UsbAuth]::ParseKey($output)
  if (-not $key) { throw 'USB Deck key unavailable: install USB Deck 7.1 or newer on the tablet' }
  $usbKeys[$Device] = $key
  $usbRows[$Device] = $output
  return $key
 }
 # The serial to use over USB: the only ready device or the requested one; nothing when it is not plugged in.
 function Select-UsbDevice {
  $devices = & $adb devices
  if ($LASTEXITCODE -ne 0) { throw 'ADB devices failed' }
  $ready = @($devices | ForEach-Object { if ($_ -match '^(\S+)\s+device\s*$') { $Matches[1] } })
  if ($requestedSerial) { if ($ready -contains $requestedSerial) { return $requestedSerial }; return }
  if ($ready.Count -gt 1) { throw 'Multiple devices connected. Set USB_DECK_SERIAL or pass -Serial.' }
  if ($ready.Count -eq 1) { return $ready[0] }
 }
 # Connects through the cable. Returns the session, or nothing when no tablet is plugged in; throws when one is but fails.
 function Connect-Usb {
  $serial = Select-UsbDevice
  if (-not $serial) { $script:openedFor = ''; $usbKeys.Clear(); return } # the key and address are read again next time
  if ($serial -ne $script:openedFor) { Open-TabletApp $serial; $script:openedFor = $serial }
  & $adb -s $serial forward tcp:18765 tcp:18765 | Out-Null
  if ($LASTEXITCODE -ne 0) { throw 'ADB forward failed' }
  # Both sides prove the USB key (see android/UsbKey.java) before any state or command is exchanged.
  $key = Get-UsbKey $serial
  $line = New-Object UsbDeck.UsbLine 18765
  try {
   $clientNonce = [UsbDeck.UsbAuth]::Nonce()
   $line.WriteLine('HELLO5|' + $clientNonce)
   $hello = $line.ReadLine()
   if ($null -eq $hello) { throw 'Tablet closed the connection: open USB Deck 7.1 or newer on the tablet' }
   $parts = $hello.Split('|')
   if ($parts.Count -ne 3 -or $parts[0] -ne 'AUTH5' -or -not [UsbDeck.UsbAuth]::IsHex64($parts[1])) { throw 'Invalid handshake from tablet' }
   $serverNonce = $parts[1]
   if (-not [UsbDeck.UsbAuth]::Matches($parts[2], [UsbDeck.UsbAuth]::Proof($key, 'server', $clientNonce, $serverNonce))) {
    $usbKeys.Remove($serial)
    throw 'Tablet failed the USB key check; no data was sent'
   }
   # The app serves one connection at a time, and the cable goes before Wi-Fi.
   foreach ($other in @($sessions)) { if ($other.Key -eq $key) { Remove-Session $other } }
   [UsbDeck.WifiDevices]::SetBusy($key, $true)
   $line.WriteLine('AUTH5|' + [UsbDeck.UsbAuth]::Proof($key, 'client', $clientNonce, $serverNonce))
  } catch { $line.Close(); [UsbDeck.WifiDevices]::SetBusy($key, $false); throw }
  $row = $usbRows[$serial]; $name = [UsbDeck.UsbAuth]::ParseName($row)
  # From now on this tablet may also connect over Wi-Fi, for when the cable is out (version 8.0 gives its name).
  if ($name) { try { [UsbDeck.WifiDevices]::Remember($key, $name, $serial, [UsbDeck.UsbAuth]::ParseAddress($row)) } catch { Write-Log ('Wi-Fi device could not be saved: ' + $_.Exception.Message) } }
  return New-Session 'USB' $(if ($name) { $name } else { 'Tablet' }) $key $line
 }

 # ---- Sessions: one per connected device, each with what that device has been sent already.
 $sessions = New-Object Collections.ArrayList
 function New-Session([string]$Kind, [string]$Name, [string]$Key, $Line) {
  @{ Kind=$Kind; Name=$Name; Key=$Key; Link=(New-Object UsbDeck.Exchange $Line); NextSend=[datetime]::MinValue
     View=-1; ClipRevision=-1; NextClips=[datetime]::MinValue; Catalog=-1; Artwork=-1; NextTime=[datetime]::MinValue; Icons=@{}
     PasteAck=0; ErrorId=0; Error='' }
 }
 function Add-Session($Session) { [void]$sessions.Add($Session); Write-Log ($Session.Name + ' connected over ' + $Session.Kind); Update-Status }
 function Remove-Session($Session) {
  $Session.Link.Close(); $sessions.Remove($Session); [UsbDeck.WifiDevices]::SetBusy($Session.Key, $false)
  Write-Log ($Session.Name + ' disconnected from ' + $Session.Kind); Update-Status
 }
 function Update-Status {
  if ($sessions.Count) { [UsbDeck.Tray]::SetStatus($true, ('Bağlı: ' + ((@($sessions) | ForEach-Object { $_.Name + ' (' + $_.Kind + ')' }) -join ', '))) }
  elseif ($lastRetry) { [UsbDeck.Tray]::SetStatus($false, (Get-StatusText $lastRetry)) }
  else { [UsbDeck.Tray]::SetStatus($false, 'Cihaz bekleniyor') }
 }

 $apps=@(); $outputs=@(); $nextScan=[datetime]::MinValue; $nextUsbTry=[datetime]::MinValue
 $powerKind=''; $powerDeadline=[datetime]::MinValue; $powerDelay=20
 # Runs shutdown.exe; it reports a failure (no right to shut down, nothing to cancel) only through its exit code.
 function Invoke-Shutdown([string[]]$Arguments) {
  $previous = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { & (Join-Path $env:WINDIR 'System32\shutdown.exe') @Arguments *> $null; return $LASTEXITCODE } finally { $ErrorActionPreference = $previous }
 }
 # Sound devices, sound-using apps and the user's lists, once a second for all devices.
 function Update-Shared {
  if([datetime]::UtcNow -lt $nextScan){return}
  try { $script:apps=@([UsbDeck.Mixer]::Apps()); $script:outputs=@([UsbDeck.Mixer]::Outputs()) } catch { $script:apps=@(); $script:outputs=@(); Write-Log ('Audio scan failed: '+$_.Exception.Message) }
  $script:nextScan=[datetime]::UtcNow.AddSeconds(1)
  $stamp=Get-CatalogStamp
  if($stamp -ne $catalogStamp){
   try{$fresh=@(Read-AppCatalog);$tiles=@(Get-AppTiles $fresh);$keys=@(Read-HotkeyCatalog);$keyTiles=@(Get-HotkeyTiles $keys);$script:appEntries=$fresh;$script:launchers=$tiles;$script:hotkeyEntries=$keys;$script:hotkeys=$keyTiles;$script:catalogStamp=$stamp;$script:catalogVersion++}catch{Write-Log 'Application or hotkey list could not be refreshed'}
  }
 }
 # The state for one device: what its open page needs, and what it has not been sent yet.
 function Get-StateMessage($Session) {
  $audio=[UsbDeck.Audio]::State().Split('|')
  $state=@{Volume=[int]$audio[1];Mute=[int]$audio[2];Mic=[int]$audio[3];Apps=$apps;Outputs=$outputs;ErrorId=$Session.ErrorId;Error=$Session.Error;PasteAck=$Session.PasteAck;HistoryStatus=[UsbDeck.ClipboardStore]::HistoryStatus}
  # The computer's clock for the tablet header (the tablet's own date can be far off): on connect, then every 30 s.
  if([datetime]::UtcNow -ge $Session.NextTime){$state.Time=[datetime]::Now.ToString('yyyy-MM-ddTHH:mm:ss',[Globalization.CultureInfo]::InvariantCulture);$Session.NextTime=[datetime]::UtcNow.AddSeconds(30)}
  if($Session.Catalog -ne $catalogVersion){$state.Launchers=$launchers;$state.Hotkeys=$hotkeys;$Session.Catalog=$catalogVersion}
  # A restart or shutdown asked from a device waits $powerDelay seconds; every device counts down and can cancel it.
  if($powerKind){$left=[int][math]::Ceiling(($powerDeadline-[datetime]::UtcNow).TotalSeconds);if($left -gt 0){$state.Power=@{Kind=$powerKind;Seconds=$left}}else{$script:powerKind=''}}
  # Program icons for the Sound page's app list: each once per connection, two per poll at most.
  $newIcons=@{}
  foreach($a in $apps){ if($a.Icon -and -not $Session.Icons.ContainsKey($a.Icon) -and $newIcons.Count -lt 2){ $Session.Icons[$a.Icon]=$true; try{ $path=[UsbDeck.Mixer]::IconPath($a.Icon); if($path){ $newIcons[$a.Icon]=[UsbDeck.AppIcons]::Read($path,0) } }catch{} } }
  if($newIcons.Count){$state.AppIcons=$newIcons}
  if($Session.View -eq 6){
   $state.Computer=[UsbDeck.ComputerStatus]::Read()
   # Now playing, only while the Home page is open; the artwork goes once per track.
   $media=[UsbDeck.MediaStore]::Snapshot(); $state.Media=$media
   if($media -and $media.ArtworkId -ne $Session.Artwork){$state.Artwork=[UsbDeck.MediaStore]::Artwork($media.ArtworkId);$Session.Artwork=$media.ArtworkId}
  }
  if($Session.View -eq 7){
   $revision=[UsbDeck.ClipboardStore]::Revision
   if($Session.ClipRevision -ne $revision -or [datetime]::UtcNow -ge $Session.NextClips){$state.Clips=@([UsbDeck.ClipboardStore]::Snapshot());$Session.ClipRevision=$revision;$Session.NextClips=[datetime]::UtcNow.AddSeconds(1)}
  } else { $Session.ClipRevision=-1 }
  return 'POLL4|'+($state | ConvertTo-Json -Depth 5 -Compress)
 }
 function Invoke-DeckCommand($Session, [string]$command) {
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
     $note=if($kind -eq 'RESTART'){'USB Deck: yeniden başlatma istendi.'}else{'USB Deck: kapatma istendi.'}
     if((Invoke-Shutdown @($flag,'/t',"$powerDelay",'/c',$note)) -ne 0){throw 'shutdown.exe refused'}
     $script:powerKind=$kind; $script:powerDeadline=[datetime]::UtcNow.AddSeconds($powerDelay); break
    }
    '^POWER:CANCEL$' { [void](Invoke-Shutdown @('/a')); $script:powerKind=''; break }
    '^CLIP:([a-f0-9]{32})$' {
     $text=[UsbDeck.ClipboardStore]::Read($Matches[1])
     [System.Windows.Forms.Clipboard]::SetText($text,[System.Windows.Forms.TextDataFormat]::UnicodeText)
     [UsbDeck.Keys]::Shortcut(0x56); $Session.PasteAck++; break
    }
    '^CLIPREMOVE:([a-f0-9]{32})$' { [UsbDeck.ClipboardStore]::Remove($Matches[1]); break }
    '^CLIPPIN:([a-f0-9]{32})$' { [UsbDeck.ClipboardStore]::TogglePin($Matches[1]); break }
    '^CLIPHIDE:([a-f0-9]{32})$' { [UsbDeck.ClipboardStore]::ToggleHidden($Matches[1]); break }
    '^APPSET:([a-f0-9]{64}):(100|[0-9]{1,2})$' { [UsbDeck.Mixer]::SetApp($Matches[1],[int]$Matches[2]); $script:nextScan=[datetime]::MinValue; break }
    '^APPMUTE:([a-f0-9]{64})$' { [UsbDeck.Mixer]::MuteApp($Matches[1]); $script:nextScan=[datetime]::MinValue; break }
    '^OUTPUT:([a-f0-9]{64})$' { [UsbDeck.Mixer]::SelectOutput($Matches[1]); $script:nextScan=[datetime]::MinValue; break }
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
  } catch { $Session.ErrorId++; $Session.Error=if($command -like 'HOTKEY:*'){if($_.Exception.InnerException -is [InvalidOperationException] -or $_.Exception -is [InvalidOperationException]){'busy'}else{'hotkey'}}elseif($command -like 'POWER:*'){'power'}elseif($command -like 'CLIPPIN:*'){'pin'}elseif($command -like 'CLIP*'){'clipboard'}elseif($command -like 'LAUNCH:*' -or $command -eq 'EDITAPPS' -or $command -eq 'EDITKEYS'){'launcher'}else{'action'}; Write-Log ('Command failed: ' + $command + ' ' + $_.Exception.GetType().Name) }
 }
 # One step for one device, never waiting for it: take its reply and run its command, or send it the next state.
 function Step-Session($Session) {
  if ($Session.Link.Failed) { Remove-Session $Session; return }
  if ($Session.Kind -eq 'Wi-Fi' -and -not [UsbDeck.WifiDevices]::Knows($Session.Key)) { Remove-Session $Session; return } # removed in the tray menu
  $reply = $Session.Link.Take()
  if ($null -ne $reply) {
   if($reply -notmatch '^VIEW:([0-8])\|(.+)$'){ Write-Log 'Invalid client response'; Remove-Session $Session; return }
   $Session.View=[int]$Matches[1]
   Invoke-DeckCommand $Session $Matches[2]
   $Session.NextSend=[datetime]::UtcNow.AddMilliseconds(100)
  } elseif ($Session.Link.Idle -and [datetime]::UtcNow -ge $Session.NextSend) { $Session.Link.Send((Get-StateMessage $Session)) }
 }

 Update-Status
 while (-not [UsbDeck.Tray]::ExitRequested) {
  # The cable: one tablet, looked for every two seconds while none is connected by USB.
  if ([datetime]::UtcNow -ge $nextUsbTry -and -not (@($sessions) | Where-Object { $_.Kind -eq 'USB' })) {
   try {
    $session = Connect-Usb
    if ($lastRetry) { $lastRetry = ''; Update-Status }
    if ($session) { Add-Session $session }
   } catch {
    # The same failure repeats every two seconds while it lasts (no tablet app, several devices): log it once.
    $message = $_.Exception.Message
    if ($message -ne $lastRetry) { Write-Log ('Connection retry: ' + $message); $lastRetry = $message; Update-Status }
   }
   $nextUsbTry = [datetime]::UtcNow.AddSeconds(2)
  }
  [UsbDeck.WifiDevices]::Start() # after the first look at the cable, which goes before Wi-Fi
  # Wi-Fi: WifiDevices looks for the paired devices on its own thread and hands them over connected.
  while ($found = [UsbDeck.WifiDevices]::Take()) {
   if (@($sessions) | Where-Object { $_.Key -eq $found.Device.Key }) { $found.Link.Close() }
   else { Add-Session (New-Session 'Wi-Fi' $found.Device.Name $found.Device.Key $found.Link) }
  }
  if (-not $sessions.Count) { Start-Sleep -Milliseconds 200; continue }
  Update-Shared
  foreach ($session in @($sessions)) { try { Step-Session $session } catch { Write-Log ('Connection failed: ' + $_.Exception.Message); Remove-Session $session } }
  Start-Sleep -Milliseconds 15
 }
 Write-Log 'USB Deck stopped'
} catch { Write-Log ('Fatal: ' + $_.Exception.Message) } finally { if($sessions){foreach($session in @($sessions)){$session.Link.Close()}}; if ('UsbDeck.WifiDevices' -as [type]){[UsbDeck.WifiDevices]::Stop()}; if ('UsbDeck.Tray' -as [type]){[UsbDeck.Tray]::Stop()}; if ('UsbDeck.ComputerStatus' -as [type]){[UsbDeck.ComputerStatus]::Stop()}; if($mediaWorker){[UsbDeck.MediaStore]::Running=$false;$mediaWorker.Stop();$mediaWorker.Dispose();$mediaRunspace.Dispose()}; if($clipWorker){[UsbDeck.ClipboardStore]::Running=$false;$clipWorker.Stop();$clipWorker.Dispose();$clipRunspace.Dispose()}; $mutex.ReleaseMutex(); $mutex.Dispose() }
