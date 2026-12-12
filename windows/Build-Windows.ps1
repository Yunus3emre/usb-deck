$ErrorActionPreference = 'Stop'
$compiler = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
if (-not (Test-Path $compiler)) { $compiler = Join-Path $env:WINDIR 'Microsoft.NET\Framework\v4.0.30319\csc.exe' }
if (-not (Test-Path $compiler)) { throw '.NET Framework C# compiler not found.' }
& $compiler /nologo /target:winexe /optimize+ /debug- /platform:anycpu `
    "/out:$PSScriptRoot\Uygulamalar.exe" `
    /reference:System.Windows.Forms.dll /reference:System.Drawing.dll `
    /reference:System.Web.Extensions.dll /reference:Microsoft.CSharp.dll `
    "$PSScriptRoot\AppEditor.cs" "$PSScriptRoot\HotkeyEditor.cs" "$PSScriptRoot\Macro.cs" "$PSScriptRoot\AppIcons.cs"
if ($LASTEXITCODE) { throw 'Application editor build failed.' }
