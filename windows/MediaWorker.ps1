# Runs in its own runspace: reads what Windows says is playing (Spotify, browsers, media players) about once a
# second and keeps it in [UsbDeck.MediaStore]. Needs Windows 10 1809 or newer; does nothing on older systems.
$ErrorActionPreference = 'Stop'
try {
 Add-Type -AssemblyName System.Runtime.WindowsRuntime
 $asTask = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetGenericArguments().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' } | Select-Object -First 1
 $managerType = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime]
 $propertiesType = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties,Windows.Media.Control,ContentType=WindowsRuntime]
 $streamType = [Windows.Storage.Streams.IRandomAccessStreamWithContentType,Windows.Storage.Streams,ContentType=WindowsRuntime]
 $inputType = [Windows.Storage.Streams.IInputStream,Windows.Storage.Streams,ContentType=WindowsRuntime]
 # PowerShell cannot pick this overload for a WinRT stream by itself.
 $asStream = [System.IO.WindowsRuntimeStreamExtensions].GetMethod('AsStreamForRead', [type[]]@($inputType))
 function Wait-WinRt($Operation, [type]$Type) {
  $task = $asTask.MakeGenericMethod($Type).Invoke($null, @($Operation))
  if (-not $task.Wait(3000)) { throw 'Windows media request timed out' }
  $task.Result
 }
 $manager = Wait-WinRt ($managerType::RequestAsync()) $managerType
} catch { return }

$names = @{}
# "Spotify.exe" -> "Spotify", "Chrome" -> "Google Chrome" (from the running program's description), packaged apps by their short name.
function Get-AppName([string]$Id) {
 if ($names.ContainsKey($Id)) { return $names[$Id] }
 $name = $Id
 if ($Id -match '!(.+)$') { $name = ($Matches[1] -split '\.')[-1] }
 else {
  $process = $Id -replace '\.exe$', ''
  $name = $process
  try {
   $running = Get-Process -Name $process -ErrorAction Stop | Select-Object -First 1
   $description = $running.MainModule.FileVersionInfo.FileDescription
   if ($description) { $name = $description }
  } catch { }
 }
 $names[$Id] = $name
 $name
}

function Read-Artwork($Reference) {
 $stream = Wait-WinRt ($Reference.OpenReadAsync()) $streamType
 $net = $asStream.Invoke($null, @($stream))
 try { [UsbDeck.MediaStore]::Encode($net) } finally { $net.Dispose() }
}

$lastKey = ''; $artworkTries = 0
while ([UsbDeck.MediaStore]::Running) {
 try {
  $session = $manager.GetCurrentSession()
  if (-not $session) { [UsbDeck.MediaStore]::Clear(); $lastKey = '' }
  else {
   $properties = Wait-WinRt ($session.TryGetMediaPropertiesAsync()) $propertiesType
   $playback = $session.GetPlaybackInfo()
   $timeline = $session.GetTimelineProperties()
   $key = $session.SourceAppUserModelId + '|' + $properties.Title + '|' + $properties.Artist + '|' + $properties.AlbumTitle
   $newTrack = $key -ne $lastKey
   if ($newTrack) { $lastKey = $key; $artworkTries = 0 }
   # Browsers often hand over the thumbnail a moment after the title, so a missing one is asked for again a few times.
   $art = $null
   if ($properties.Thumbnail -and $artworkTries -lt 5 -and ($newTrack -or [UsbDeck.MediaStore]::NeedsArtwork)) {
    $artworkTries++
    try { $art = Read-Artwork $properties.Thumbnail } catch { }
   }
   $rate = if ($playback.PlaybackRate) { [double]$playback.PlaybackRate } else { 1.0 }
   $length = ($timeline.EndTime - $timeline.StartTime).TotalSeconds
   $position = ($timeline.Position - $timeline.StartTime).TotalSeconds
   [UsbDeck.MediaStore]::Update((Get-AppName $session.SourceAppUserModelId), $properties.Title, $properties.Artist, $properties.AlbumTitle,
    ($playback.PlaybackStatus.ToString() -eq 'Playing'), $rate, $position, $length, $timeline.LastUpdatedTime.UtcTicks, $newTrack, $art)
  }
 } catch { }
 Start-Sleep -Milliseconds 1000
}
