# Runs in a dedicated STA runspace; history and clipboard text never go to a file or log.
$ErrorActionPreference='Stop'
Add-Type -AssemblyName System.Windows.Forms
$lastSequence=[uint32]0
try {
 Add-Type -AssemblyName System.Runtime.WindowsRuntime
 [Windows.ApplicationModel.DataTransfer.Clipboard,Windows.ApplicationModel.DataTransfer,ContentType=WindowsRuntime] | Out-Null
 if([Windows.ApplicationModel.DataTransfer.Clipboard]::IsHistoryEnabled()){
  $asTask=[System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetGenericArguments().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' } | Select-Object -First 1
  $resultType=[Windows.ApplicationModel.DataTransfer.ClipboardHistoryItemsResult,Windows.ApplicationModel.DataTransfer,ContentType=WindowsRuntime]
  $op=[Windows.ApplicationModel.DataTransfer.Clipboard]::GetHistoryItemsAsync()
  $task=$asTask.MakeGenericMethod($resultType).Invoke($null,@($op))
  if(-not $task.Wait(3000)){throw 'History timeout'}
  $result=$task.Result
  if($result.Status.ToString() -ne 'Success'){throw 'History unavailable'}
  $items=@($result.Items) | Sort-Object Timestamp
  foreach($item in $items){
   if(-not [UsbDeck.ClipboardStore]::Running){break}
   try {
    if($item.Content.Contains('Text')){
     $textTask=$asTask.MakeGenericMethod([string]).Invoke($null,@($item.Content.GetTextAsync()))
     if($textTask.Wait(1500)){[UsbDeck.ClipboardStore]::Add($textTask.Result)}
    }
   } catch { }
  }
  [UsbDeck.ClipboardStore]::HistoryStatus='enabled'
 } else { [UsbDeck.ClipboardStore]::HistoryStatus='disabled' }
} catch { [UsbDeck.ClipboardStore]::HistoryStatus='unavailable' }
while([UsbDeck.ClipboardStore]::Running){
 try {
  $sequence=[UsbDeck.ClipboardStore]::GetClipboardSequenceNumber()
  if($sequence -ne $lastSequence){
   $data=[System.Windows.Forms.Clipboard]::GetDataObject()
   if($null -ne $data -and -not $data.GetDataPresent('ExcludeClipboardContentFromMonitorProcessing') -and $data.GetDataPresent([System.Windows.Forms.DataFormats]::UnicodeText)){
    [UsbDeck.ClipboardStore]::Add([string]$data.GetData([System.Windows.Forms.DataFormats]::UnicodeText))
   }
   $lastSequence=$sequence
  }
 } catch { }
 Start-Sleep -Milliseconds 200
}
