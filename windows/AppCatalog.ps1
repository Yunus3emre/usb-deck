$script:CatalogPath=Join-Path $PSScriptRoot 'Applications.json'
# The user's key shortcuts and macros (HotkeyEditor.cs writes it, Macro.cs runs it).
$script:HotkeyPath=Join-Path $PSScriptRoot 'Kisayollar.json'
function Initialize-AppIcons {
 if(-not ('UsbDeck.AppIcons' -as [type])){Add-Type -Path (Join-Path $PSScriptRoot 'AppIcons.cs') -ReferencedAssemblies System.Drawing}
}
function Get-AppIcon([string]$Path){
 Initialize-AppIcons
 $iconPath=$Path; $index=0
 if([IO.Path]::GetExtension($Path) -eq '.lnk'){
  $shell=$null;$link=$null
  try{
   $shell=New-Object -ComObject WScript.Shell;$link=$shell.CreateShortcut($Path)
   $iconPath=$link.TargetPath
   if($link.IconLocation -match '^(.*),(-?\d+)$' -and $Matches[1]){$iconPath=$Matches[1].Trim('"');$index=[int]$Matches[2]}
  }finally{if($link){[void][Runtime.InteropServices.Marshal]::ReleaseComObject($link)};if($shell){[void][Runtime.InteropServices.Marshal]::ReleaseComObject($shell)}}
 }elseif([IO.Path]::GetExtension($Path) -eq '.url'){
  foreach($line in (Get-Content -LiteralPath $Path)){
   if($line -match '^IconFile=(.+)$'){$iconPath=$Matches[1]}
   if($line -match '^IconIndex=(-?\d+)$'){$index=[int]$Matches[1]}
  }
 }
 return [UsbDeck.AppIcons]::Read([Environment]::ExpandEnvironmentVariables($iconPath),$index)
}
function Get-BrowserIcon {
 Initialize-AppIcons
 try {
  $progId=(Get-ItemProperty 'HKCU:\Software\Microsoft\Windows\Shell\Associations\UrlAssociations\https\UserChoice' -ErrorAction Stop).ProgId
  $command=(Get-Item -LiteralPath "Registry::HKEY_CLASSES_ROOT\$progId\shell\open\command" -ErrorAction Stop).GetValue('')
  if($command -match '^\s*"([^"]+\.exe)"' -or $command -match '^\s*(.+?\.exe)(?:\s|$)'){
   $executable=[Environment]::ExpandEnvironmentVariables($Matches[1])
   if(Test-Path -LiteralPath $executable -PathType Leaf){return [UsbDeck.AppIcons]::Read($executable,0)}
  }
  $location=(Get-Item -LiteralPath "Registry::HKEY_CLASSES_ROOT\$progId\DefaultIcon" -ErrorAction Stop).GetValue('')
  $iconPath=$location; $index=0
  if($location -match '^(.*),\s*(-?\d+)$'){$iconPath=$Matches[1];$index=[int]$Matches[2]}
  $iconPath=[Environment]::ExpandEnvironmentVariables($iconPath.Trim().Trim('"'))
  if(Test-Path -LiteralPath $iconPath -PathType Leaf){return [UsbDeck.AppIcons]::Read($iconPath,$index)}
 } catch {}
 return [UsbDeck.AppIcons]::Read("$env:WINDIR\System32\shell32.dll",14)
}
function Test-AppEntry($Item){
 if($null -eq $Item -or $Item.Id -isnot [string] -or $Item.Id -notmatch '^[a-f0-9]{32}$'){return 'invalid id'}
 if($Item.Name -isnot [string] -or [string]::IsNullOrWhiteSpace($Item.Name) -or $Item.Name.Length -gt 60){return 'invalid name'}
 if($Item.Path -isnot [string]){return 'missing path'}
 try{$extension=[IO.Path]::GetExtension($Item.Path).ToLowerInvariant()}catch{return 'invalid path'}
 if($extension -notin @('.exe','.lnk','.url')){return 'unsupported app type'}
 if($null -ne $Item.Icon -and ($Item.Icon -isnot [string] -or $Item.Icon.Length -gt 65536)){return 'icon too large'}
 return $null
}
function Read-AppCatalog {
 if(-not(Test-Path -LiteralPath $script:CatalogPath)){return}
 $data=Get-Content -LiteralPath $script:CatalogPath -Raw -Encoding UTF8 | ConvertFrom-Json
 $index=0
 foreach($item in @($data.Apps)){
  $index++
  # A single bad entry is skipped so the remaining apps (and the bridge) keep working.
  $problem=Test-AppEntry $item
  if($problem){
   if(Get-Command Write-Log -ErrorAction SilentlyContinue){Write-Log ("Skipped app entry #$index`: $problem")}
   continue
  }
  $item
 }
}
function Save-AppCatalog([object[]]$Entries){
 if($Entries.Count -gt 48){throw 'At most 48 apps are allowed'}
 $json=@{Version=1;Apps=@($Entries)} | ConvertTo-Json -Depth 5
 $temp=$script:CatalogPath+'.tmp'
 [IO.File]::WriteAllText($temp,$json,(New-Object Text.UTF8Encoding($false)))
 Move-Item -LiteralPath $temp -Destination $script:CatalogPath -Force
}
function Get-AppTiles([object[]]$Entries){
 $builtin=@(
  @{Id='browser';Name='Tarayıcı';Command='BROWSER';Path="$env:WINDIR\System32\shell32.dll"},
  @{Id='files';Name='Dosyalar';Command='FILES';Path="$env:WINDIR\explorer.exe"},
  @{Id='notepad';Name='Not Defteri';Command='NOTEPAD';Path="$env:WINDIR\System32\notepad.exe"},
  @{Id='calc';Name='Hesap Makinesi';Command='CALC';Path="$env:WINDIR\System32\calc.exe"}
 )
 foreach($item in $builtin){$icon=if($item.Id -eq 'browser'){Get-BrowserIcon}else{Get-AppIcon $item.Path};[pscustomobject]@{Id=$item.Id;Name=$item.Name;Command=$item.Command;Icon=$icon;Available=$true}}
 foreach($item in $Entries){[pscustomobject]@{Id=$item.Id;Name=$item.Name;Command=('LAUNCH:'+$item.Id);Icon=$item.Icon;Available=(Test-Path -LiteralPath $item.Path -PathType Leaf)}}
}
function Read-HotkeyCatalog {
 if(-not(Test-Path -LiteralPath $script:HotkeyPath)){return}
 $data=Get-Content -LiteralPath $script:HotkeyPath -Raw -Encoding UTF8 | ConvertFrom-Json
 $index=0
 foreach($item in @($data.Hotkeys)){
  $index++
  if($index -gt 30){break}
  $steps=@($item.Steps | ForEach-Object { [string]$_ })
  $problem=if($item.Id -isnot [string] -or $item.Id -notmatch '^[a-f0-9]{32}$'){'invalid id'}elseif($item.Name -isnot [string] -or [string]::IsNullOrWhiteSpace($item.Name) -or $item.Name.Length -gt 40){'invalid name'}else{[UsbDeck.Macro]::Problem([string[]]$steps)}
  if($problem){
   if(Get-Command Write-Log -ErrorAction SilentlyContinue){Write-Log ("Skipped hotkey #$index`: $problem")}
   continue
  }
  [pscustomobject]@{Id=$item.Id;Name=$item.Name.Trim();Steps=[string[]]$steps}
 }
}
# What the tablet shows: the name, and the combination or "Makro · 3 adım" below it.
function Get-HotkeyTiles([object[]]$Entries){
 foreach($item in $Entries){[pscustomobject]@{Id=$item.Id;Name=$item.Name;Detail=[UsbDeck.Macro]::Describe($item.Steps);Macro=($item.Steps.Count -gt 1);Command=('HOTKEY:'+$item.Id)}}
}
