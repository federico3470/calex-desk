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

## Novedades de la 1.25

- **Mismo diseño que Auralis OS**: Calex Desk adopta la paleta Aurora de Material You 3 Expressive. Fondo violeta oscuro, tarjetas en capas, acento lila (#B4A0FF) con texto tinta y vidrio más translúcido. La PC usa los mismos colores y radios en la ventana, los avisos y el reproductor.
- **Colores nuevos en Ajustes**: Aurora (por defecto), Océano, Coral, Bosque, Ámbar, Rosa y Menta, las paletas de Auralis. El tinte que sigue a la tapa de la canción sigue igual.

## Novedades de la 1.24

- **Vuelve el cursor**: pasar el cursor y el teclado de la PC al celular funciona otra vez (en la 1.23 se había quitado por un malentendido).
- **Sin el nombre del monitor**: el ajuste ahora dice «tu monitor» en vez del modelo (GA241).
- Sigue el botón **Menú** y los puntitos para cambiar de apartado.

## Novedades de la 1.23

- **Navegación más clara**: un botón **Menú** arriba a la izquierda y puntitos abajo para saltar entre el robot, la música, la PC y lo demás. Ya no hace falta adivinar los gestos.
- **Fuera el cursor de la PC**: se quitó pasar el cursor y el teclado al celular, y con eso el nombre del monitor en los ajustes de la app de PC.

## Novedades de la 1.22

- **Texturas limpias**: vidrio más translúcido con brillo fuerte en el borde, luz diagonal y sombra interior. Sin grano: se ve nítido, no sucio.
- **Fondo con más color**: el resplandor que sigue la canción o tu color elegido ahora se nota de verdad, con la parte de abajo más oscura para dar profundidad.
- **Robot con aura más grande**, que ilumina el fondo.

## Novedades de la 1.20

- **Texturas**: vidrio más profundo en tarjetas y botones, con grano fino de papel, brillo de borde y sombra interior.
- **Fondo con degradé**: un resplandor suave arriba que sigue el color de la canción o el que elegiste.
- **Robot con más volumen**: aura de color, costados hundidos, visor con penumbra y reflejo interno.
- Todo lo de la 1.14 sigue igual (menú rápido, letras, vidrio líquido, memoria de Calex, PC y portapapeles).

## Novedades de la 1.14

- **Menú rápido**: deslizá hacia abajo desde arriba (en el robot, la música o la PC). Tiene fichas grandes para Calex, música, letra, cámara, PC, lámpara y concentración.
- **Menú de letras** en la música: mostrar u ocultar la letra, verla en pantalla completa, elegir el tamaño y adelantarla o atrasarla si no coincide.
- **Vidrio líquido** y **letras grandes** en toda la app (se cambian en Ajustes → Pantalla).
- **Calex con el color** de la canción o del que elegiste.
- **Memoria de Calex**: «Calex, acordate que…» guarda un dato y «Calex, olvidate de…» lo borra. Se ve en Ajustes → Calex, queda en tus celulares y viaja con cada mensaje.
- **Notificaciones en la PC**, con respuesta desde la PC cuando la app lo permite.
- **Portapapeles compartido** entre la PC y los dos celulares (las contraseñas no salen del celular).
- **Cámara para la PC**: el celular manda su cámara por Wi-Fi. Para Zoom, Meet o Discord, usala con la cámara virtual de OBS.
- **Control de la PC**: bloquear, volumen, suspender, reiniciar, apagar y **prenderla estando apagada** (Wake on LAN: hay que activarlo en la BIOS, tener la PC con cable de red y tocar *Preparar* en la configuración de la app de PC).

## Compilar

- Celulares: `powershell -File build.ps1 -Version 1.25 -VersionCode 26` (JDK 17 y SDK de Android 34)
- PC: `powershell -File pc\build.ps1`

El oído del robot usa [Vosk](https://alphacephei.com/vosk) y su modelo en español (Apache 2.0), y [JNA](https://github.com/java-native-access/jna) (Apache 2.0).
