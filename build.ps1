# Compila CalexDesk.apk sin Gradle. Se adapta solo a cada celular.
# La clave de firma vive FUERA de esta carpeta. Guardala: sin ella no se pueden instalar actualizaciones encima.
param(
    [string]$AndroidRoot = "D:\Android",
    [string]$KeyDir = "D:\herramientas\firma",
    [string]$Vosk = "D:\herramientas\vosk",   # motor de voz: vosk-android 0.3.70, jna 5.13.0 y vosk-model-small-es-0.42
    [string]$Companero = "D:\calex-acompanante\assets\companion.js",   # interfaz de Calex: se usa tal cual y no se guarda en este repositorio
    [string]$Salida = "$PSScriptRoot\dist\CalexDesk.apk",
    [string]$Equipo = "", [string]$Otro = "", [int]$Hz = 0,   # vacío o cero: lo averigua la app
    [string]$Version = "1.15",
    [int]$VersionCode = 16
)
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
$jh = (Get-ChildItem "$AndroidRoot\jdk" -Directory | Select-Object -First 1).FullName
$env:JAVA_HOME = $jh
$env:Path = "$jh\bin;$env:Path"
$bt = "$AndroidRoot\Sdk\build-tools\34.0.0"
$jar = "$AndroidRoot\Sdk\platforms\android-34\android.jar"
function Run($exe, $a) { & $exe @a; if ($LASTEXITCODE -ne 0) { throw "fallo: $exe" } }
$utf8 = New-Object Text.UTF8Encoding $false

$ks = "$KeyDir\calex-desk.jks"
$passFile = "$KeyDir\clave-desk.txt"
if (-not (Test-Path $ks)) {
    $bytes = New-Object byte[] 24
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    ([Convert]::ToBase64String($bytes) -replace '[+/=]', 'x') | Set-Content $passFile -Encoding ascii
    Run "keytool" @("-genkeypair", "-keystore", $ks, "-alias", "desk", "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000", "-storepass:file", $passFile, "-keypass:file", $passFile, "-dname", "CN=Calex Desk")
}
New-Item -ItemType Directory -Force dist | Out-Null

# piezas del motor de voz
$voz = "$PSScriptRoot\build\voz"
New-Item -ItemType Directory -Force "$voz\plano", "$voz\lib\arm64-v8a" | Out-Null
# sin carpetas: aapt2 en Windows las guarda con barras al revés y Android no las encuentra
$idioma = "$Vosk\modelo\vosk-model-small-es-0.42\"
Get-ChildItem $idioma -Recurse -File | ForEach-Object { Copy-Item $_.FullName ("$voz\plano\voz~" + $_.FullName.Substring($idioma.Length).Replace("\", "~")) -Force }
if (-not (Test-Path $Companero)) { throw "Falta la interfaz de Calex Compañero en $Companero. Sin ella la pestaña de Calex abre la página web." }
Copy-Item $Companero "$voz\plano\companion.js" -Force
Copy-Item "$Vosk\motor\jni\arm64-v8a\libvosk.so", "$Vosk\jna\jni\arm64-v8a\libjnidispatch.so" "$voz\lib\arm64-v8a" -Force
$libs = "$Vosk\motor\classes.jar", "$Vosk\jna\classes.jar"

$b = "$PSScriptRoot\build\apk"
if (Test-Path -LiteralPath $b) { Remove-Item -LiteralPath $b -Recurse -Force }
New-Item -ItemType Directory -Force "$b\gen\ar\calex\desk", "$b\classes", "$b\test" | Out-Null
[IO.File]::WriteAllText("$b\gen\ar\calex\desk\Version.java", @"
package ar.calex.desk;

/** Lo escribe build.ps1. Lo que queda vacío o en cero lo averigua la app. */
final class Version {
    static final String NUMERO = "$Version", EQUIPO = "$Equipo", OTRO = "$Otro";
    static final int HZ = $Hz;
}
"@, $utf8)

Run "$bt\aapt2.exe" @("compile", "--dir", "res", "-o", "$b\res.zip")
Run "$bt\aapt2.exe" @("link", "-o", "$b\base.apk", "-I", $jar, "--manifest", "AndroidManifest.xml", "--min-sdk-version", "30", "--target-sdk-version", "34", "--version-code", "$VersionCode", "--version-name", $Version, "$b\res.zip", "-A", "$voz\plano", "--java", "$b\gen")
$src = @(Get-ChildItem src, "$b\gen" -Recurse -Filter *.java | ForEach-Object FullName)
Run "javac" (@("-encoding", "utf8", "-source", "8", "-target", "8", "-Xlint:-options", "-nowarn", "-bootclasspath", "$jar;$bt\core-lambda-stubs.jar", "-classpath", ($libs -join ";"), "-d", "$b\classes") + $src)
# pruebas de la lógica que no depende de Android
Run "javac" @("-encoding", "utf8", "-cp", "$b\classes", "-d", "$b\test", "test\Pruebas.java")
Run "java" @("-ea", "-cp", "$b\test;$b\classes;$jar", "ar.calex.desk.Pruebas")
Run "jar" @("cf", "$b\clases.jar", "-C", "$b\classes", ".")
Run "$bt\d8.bat" (@("--lib", $jar, "--release", "--output", $b, "--min-api", "30", "$b\clases.jar") + $libs)
Push-Location $b; Run "$bt\aapt.exe" @("add", "base.apk", "classes.dex"); Pop-Location
Push-Location $voz; Run "$bt\aapt.exe" @("add", "$b\base.apk", "lib/arm64-v8a/libvosk.so", "lib/arm64-v8a/libjnidispatch.so"); Pop-Location
Run "$bt\zipalign.exe" @("-f", "-p", "4", "$b\base.apk", "$b\aligned.apk")
Run "$bt\apksigner.bat" @("sign", "--ks", $ks, "--ks-pass", "file:$passFile", "--out", $Salida, "$b\aligned.apk")
Run "$bt\apksigner.bat" @("verify", $Salida)
Get-Item $Salida | Select-Object FullName, Length
