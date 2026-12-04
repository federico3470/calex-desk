![Calex Desk](imagenes/portada.png)

# Calex Desk

Un robot de escritorio para tu celular en horizontal. Muestra la música que suena, administra archivos y te da acceso a Calex. Los celulares y la PC se conectan por Bluetooth.

## Descargar

En [la última versión](https://github.com/federico3470/calex-desk/releases/latest):

- `CalexDesk.apk`: celulares con Android 11 o superior
- `CalexDesk-PC.exe`: Windows

## Conectar los equipos

1. Vinculalos por Bluetooth en los ajustes de Android y de Windows.
2. En cada celular, entrá a Ajustes y elegí el otro celular y la PC.
3. Abrí `CalexDesk-PC.exe` y elegí el celular.

## Compilar

- Celulares: `powershell -File build.ps1 -Version 1.11 -VersionCode 12` (JDK 17 y SDK de Android 34)
- PC: `powershell -File pc\build.ps1`

El oído del robot usa [Vosk](https://alphacephei.com/vosk) y su modelo en español (Apache 2.0), y [JNA](https://github.com/java-native-access/jna) (Apache 2.0).
