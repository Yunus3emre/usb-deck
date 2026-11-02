$script:CatalogPath=Join-Path $PSScriptRoot 'Applications.json'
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
function Read-AppCatalog {
 if(-not(Test-Path -LiteralPath $script:CatalogPath)){return}
 $data=Get-Content -LiteralPath $script:CatalogPath -Raw -Encoding UTF8 | ConvertFrom-Json
 foreach($item in @($data.Apps)){
  if($item.Id -notmatch '^[a-f0-9]{32}$' -or [string]::IsNullOrWhiteSpace($item.Name) -or $item.Name.Length -gt 60){throw 'Invalid app entry'}
  if([IO.Path]::GetExtension($item.Path).ToLowerInvariant() -notin @('.exe','.lnk','.url')){throw 'Unsupported app type'}
  if($item.Icon -and $item.Icon.Length -gt 65536){throw 'App icon too large'}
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
