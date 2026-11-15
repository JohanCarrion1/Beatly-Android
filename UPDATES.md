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

## Conservar la firma instalada

El APK de Actions del 8 de noviembre (run 42498590133) usa este certificado:

```text
6cda3fbaec58aecd2d0d9e5f99a4a94ed1e957b900547739ab52d75e8881fbcf
```

La clave privada no se puede recuperar del APK. Una caché de GitHub puede
desaparecer; no debe ser el único respaldo del archivo de firma.

Guardar el **keystore original** como secretos del repositorio en Settings →
Secrets and variables → Actions:

- `BEATLY_KEYSTORE_BASE64`: el archivo original codificado como Base64.
- `BEATLY_KEYSTORE_PASSWORD`: contraseña del archivo.
- `BEATLY_KEY_ALIAS`: alias de la clave.
- `BEATLY_KEY_PASSWORD`: contraseña de la clave (opcional si coincide).

Para el keystore debug antiguo, el alias suele ser `androiddebugkey` y ambas
contraseñas `android`. Confirmarlo con el propietario del respaldo.
Conservar también una copia privada permanente fuera de la caché de Actions.
No subir keystores ni contraseñas al repositorio.

Actions intenta restaurar la caché antigua por compatibilidad, pero solo
publica si la firma coincide con `ci/signing.sha256`. Si falta la clave o es
otra, la validación del código sigue disponible y la publicación del APK se
detiene. No genera silenciosamente una firma nueva.

Si el teléfono tiene una versión anterior con otro certificado, hace falta
la clave de **esa instalación** para actualizarla conservando sus datos.
El código no puede eliminar esta condición de Android.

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
