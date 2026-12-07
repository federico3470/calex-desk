# Compila CalexDesk-PC.exe con el compilador que ya trae Windows.
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
# si la app está abierta, csc no puede pisar el .exe: se aparta el viejo primero
if (Test-Path ..\dist\CalexDesk-PC.exe) {
    New-Item -ItemType Directory -Force ..\build | Out-Null
    Move-Item ..\dist\CalexDesk-PC.exe "..\build\PC-viejo-$([DateTimeOffset]::UtcNow.ToUnixTimeSeconds()).exe" -Force
}
$fw = "C:\Windows\Microsoft.NET\Framework64\v4.0.30319"
& "$fw\csc.exe" /nologo /optimize /utf8output /codepage:65001 /target:winexe /platform:x64 /win32icon:icono.ico /win32manifest:app.manifest /out:..\dist\CalexDesk-PC.exe `
  /r:"$fw\WPF\PresentationFramework.dll" /r:"$fw\WPF\PresentationCore.dll" /r:"$fw\WPF\WindowsBase.dll" /r:System.Xaml.dll /r:System.Windows.Forms.dll /r:System.Drawing.dll /r:System.Management.dll /r:System.Web.Extensions.dll `
  /r:"$fw\System.Runtime.dll" /r:"$fw\System.Runtime.WindowsRuntime.dll" /r:"$fw\System.Runtime.InteropServices.WindowsRuntime.dll" /r:C:\Windows\System32\WinMetadata\Windows.Foundation.winmd /r:C:\Windows\System32\WinMetadata\Windows.Media.winmd /r:C:\Windows\System32\WinMetadata\Windows.Storage.winmd `
  CalexDesk.cs Enlace.cs Suena.cs Actividad.cs Novedad.cs Opciones.cs Extras.cs Luces.cs Mas.cs
if ($LASTEXITCODE -ne 0) { throw "no compiló" }
Get-Item ..\dist\CalexDesk-PC.exe | Select-Object FullName, Length
