# Versiones y actualizaciones de Beatly

La siguiente versión es **1.1.1** (código Android **2**). El paquete sigue siendo
`com.beatly.app`. Las siguientes versiones son 1.1.2, 1.1.3, etc.
`version.properties` es la única fuente de versión para Gradle y Actions.

Para preparar cada versión siguiente:

```sh
python3 scripts/version.py --bump
```

El comando incrementa el último número y el código Android juntos. Volver a
compilar el mismo código no cambia de versión.

## 1.1.7

- Buscar un artista muestra solo canciones interpretadas por él (incluye colaboraciones).
- El comparador reconoce «feat.», «Remastered», nombres de álbum y videos oficiales con
  introducción, y prueba videos normales cuando YouTube Music no tiene la canción.
- Si una canción no tiene audio disponible, se avisa y pasa a la siguiente (máximo 3 seguidas).
- Reproducción automática: radio por género, artistas parecidos y gustos guardados en el teléfono.

## Firma y descarga del APK

Actions compila el APK `debug` con la firma automática de Android y no requiere
secretos. Guarda el keystore debug en la caché `beatly-debug-signing-v1` para
reutilizarlo en las siguientes compilaciones.

La primera instalación de este APK puede requerir desinstalar una versión
firmada con una clave anterior. Android no permite actualizar entre firmas
distintas. Si GitHub elimina la caché, la próxima compilación generará una
firma nueva y también requerirá reinstalación. El APK de depuración sirve para
instalación directa y pruebas; no es una publicación de Play Store.

## Reproducción y verificación

La selección de audio valida título, artista, versión y duración conocida.
Los covers, remixes y grabaciones en vivo se mantienen separados. El resolver
prueba un pequeño rango de audio antes de elegir una fuente, y puede probar
otra coincidencia si una URL responde con un error.

La cola conserva la identidad del catálogo y resuelve las URLs temporales al
cargar cada tema; también migra las colas guardadas con URLs antiguas. Ante un
fallo de red se permite una renovación del enlace. Un fallo no salta
silenciosamente a otra canción.

Las APIs externas pueden retirar o restringir grabaciones. Si ninguna fuente
ofrece audio completo verificable para la canción y artista seleccionados,
Beatly informa que no está disponible. No presenta otra grabación ni una
vista previa de 30 segundos como si fueran la canción completa.

Comprobaciones automatizadas:

```sh
python3 -m unittest discover -s scripts -p 'test_*.py' -v
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Las pruebas de HTTP usan respuestas locales controladas. La disponibilidad del
catálogo y la reproducción en un teléfono requieren comprobación con la red y
las canciones del usuario; no se afirma una cobertura del 100% del catálogo.
