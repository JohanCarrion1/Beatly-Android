# Versiones y actualizaciones de Mellow

La versión actual es **1.1.43** (código Android **44**). Mantiene el paquete
`com.beatly.app` y la firma de compatibilidad de **1.1.42**.
`version.properties` es la fuente de versión para Gradle y Actions.

Para preparar cada versión siguiente:

```sh
python3 scripts/version.py --bump
```

El comando incrementa el último número y el código Android juntos. Volver a
compilar el mismo código no cambia de versión.

## 1.1.43

- La búsqueda y el perfil de artista usan identificadores y créditos de catálogo. Una segunda fuente puede identificar grabaciones mal atribuidas a un homónimo.
- La foto del artista se coteja con las portadas de su discografía. Mellow recurre al avatar de un canal con canciones coincidentes cuando encuentra una portada en lugar del retrato.
- Los nombres exactos también destacan a artistas con pocos seguidores y las colaboraciones se muestran cuando el catálogo confirma el crédito.

## 1.1.42

- Ajustes agrupa Cuenta, Reproducción, Descargas y Datos y audio. La configuración de catálogos está en Avanzado.
- Reproducción permite usar el temporizador, cambiar la velocidad, saltar silencios y elegir los colores de la portada.
- El reproductor y el minirreproductor comparten el color de la portada, con dorado como color predeterminado.
- La precarga en redes sin límite se puede desactivar y el borrado de descargas requiere confirmación.

## 1.1.41

- La Biblioteca muestra colecciones de favoritos, playlists, álbumes y artistas con filtros, búsqueda y vista de lista o cuadrícula.
- Desde Tus favoritas, el botón Descargar procesa en lote los archivos disponibles en el dispositivo para escuchar en la app o exportar en MP3.
- El icono estrena una onda dorada sobre negro con margen para las máscaras de Android.
- La migración local conserva las colecciones y añade campos opcionales para los metadatos de álbum y artista.

## 1.1.37

- Restablece NewPipe Extractor 0.27.1, el extractor de la 1.1.32.
- Da prioridad a la canción cuando su título coincide con el nombre de un artista y filtra resultados ajenos a la consulta.
- Guarda automáticamente las canciones con audio completo en caché. En Ajustes puedes elegir Beatly, exportación MP3 con portada si está disponible o desactivar el guardado.

## 1.1.36

- Resuelve colaboraciones como «París» con el canal del artista principal y permite probar el mismo video en otra fuente de audio.
- Si se agotan las fuentes disponibles, conserva la canción y permite reintentarlo desde el reproductor.

## 1.1.35

- Conserva la primera pantalla y las secciones del reproductor de 1.1.34.
- Incorpora MetrolistExtractor, apertura de enlaces de YouTube, importación de playlists y descargas por lote con calidad configurable.

## 1.1.34

- La primera pantalla del reproductor muestra solo lo esencial (portada, controles, acciones y pestañas); la portada se ajusta al alto disponible.
- La información (letra, siguiente, artista, créditos) aparece al hacer scroll, a pantalla completa con margen a cada lado.

## 1.1.33

- Reproductor estilo Spotify: al hacer scroll aparecen tarjetas ordenadas de Letra, A continuación, Acerca del artista (foto, fans y biografía), Créditos, Más del artista y Canciones similares.
- Conserva Me gusta, añadir a playlist, velocidad, temporizador y las pestañas Cola, Letra y Similares.
- Sin "Eventos en vivo": no hay una fuente gratuita y legal de conciertos.

## 1.1.23

- Firma explícita v1, v2 y v3 para mejorar compatibilidad con instaladores que rechazan APK con solo firma v2.
- Actions verifica los tres esquemas además del certificado fijo, paquete y versión antes de publicar.
- Conserva el mismo certificado y todas las funciones de 1.1.22.

## 1.1.22

- La radio añade recomendaciones del Mix de la canción que escuchas, además del grafo de artistas y tus gustos locales.
- Conserva la continuación de cada estación para buscar más canciones y mantiene los filtros de duplicados y contenido no musical.
- Si el servicio falla o tarda demasiado, conserva la alternativa del catálogo. La tanda rápida sigue sin esperar al Mix.
- Revisión de la arquitectura de radio de SimpMusic documentada en `SIMPMUSIC_REVIEW.md`; integración independiente mediante NewPipe.
- Conserva el paquete y certificado de firma de las versiones anteriores.

## 1.1.21

- «Siguiente» ya siempre funciona (en la app, en la notificación y en la pantalla de bloqueo):
  con aleatorio activado el reproductor se quedaba sin «siguiente» al llegar al final del orden
  aleatorio aunque hubiera más canciones en la cola; ahora salta a la siguiente de la lista.
- Al final de la cola, «siguiente» pide música parecida en ese momento y salta a la primera en
  cuanto llega (antes quedaba desactivado). «Anterior» también funciona siempre y reinicia la
  canción si ya pasaron unos segundos.
- Si la radio no encuentra música por un fallo de conexión, reintenta sola (3 veces) en lugar de
  rendirse hasta que cambie la canción.

## 1.1.20

- Al tocar una canción buscada la cola se llena al instante, como en Spotify: primero otras
  canciones del mismo artista que salieron en la búsqueda y enseguida una tanda rápida de música
  parecida (antes había que esperar varios segundos y «siguiente» no hacía nada). La tanda completa
  llega después.
- El reproductor dice «Reproduciendo desde Buscar» y el nombre de tu búsqueda.
- En la búsqueda ya no aparecen las subidas de fans repetidas de una canción que el catálogo ya
  tiene (p. ej. «Someone I Used to know - Morat ft. James TW» del canal Moratlandia).

## 1.1.19

- Búsqueda: los resultados se ordenan por parecido a lo que escribes (la canción exacta primero,
  luego «artista + canción», luego lo parecido) y se descartan los que no tienen nada que ver
  (ya no sale «Una Noche…» al buscar «Un año»). Aguanta errores de tipeo y palabras a medio escribir.
- Más canciones: se pide a Deezer también la búsqueda exacta por título y hasta 50 resultados.
- Si buscas una canción cuyo nombre coincide con un artista, ya no te abre el artista.
- Radio y autoplay: se descartan karaokes, covers, versiones aceleradas/ralentizadas y sonidos
  para dormir; los remix y en vivo salen después del original en la búsqueda.

## 1.1.18

- El ID del cliente Web de Google ya viene dentro de la app: el selector de cuentas nativo queda activo.

## 1.1.17

- «Continuar con Google» ahora abre el selector de cuentas dentro de la app (sin pasar por el
  navegador). Si no está disponible o falla, usa el navegador como antes.
- Necesita el cliente de Google tipo Android (paquete `com.beatly.app` + SHA-1 de la firma) y el ID
  del cliente Web en la compilación.

## 1.1.16

- Tus músicas ya no se pierden: los «Me gusta» y las listas se guardan en la base de datos
  (Supabase) ligados a tu cuenta de Google y se mantienen sincronizados.
- La primera vez se juntan las del teléfono con las de la nube (no se borra nada); después los
  cambios y borrados viajan en los dos sentidos. Se sincroniza al abrir la app y poco después de cada cambio.
- Hay que cerrar sesión y volver a entrar con Google una vez para activar la copia. El menú de perfil
  muestra el estado. Las descargas no se sincronizan (son archivos del teléfono).

## 1.1.15

- Inicio de sesión con Google real, a través de Supabase (proyecto «beatly»): «Continuar con Google»
  abre el navegador, eliges tu cuenta y vuelves a la app con tu nombre, correo y foto.
- Se quitó el selector de cuentas de prueba. Requiere activar el proveedor Google en Supabase
  (pasos en el chat) y añadir `beatly://auth-callback` a las Redirect URLs.

## 1.1.14

- Canciones ya reproducidas: la app recuerda el enlace que funcionó (también tras cerrarla) y no
  vuelve a buscar ni extraer la canción mientras siga vigente.
- Sin internet, las canciones ya reproducidas suenan desde la memoria; las que no, se saltan.
- Inicio de sesión: ya no se muestra unos segundos si ya habías ingresado; el logo de arranque
  espera a leer la sesión guardada.

## 1.1.13

- Reproducción: si una canción no se puede reproducir (por ejemplo en Me gusta), la app pasa a la
  siguiente en vez de apagarse. Antes se detenía tras 3 saltos o con ciertos errores.
- Búsqueda de respaldo: encuentra más canciones cuando la duración exacta no coincide, sin aceptar
  clips cortos ni a otro artista.
- Sin internet no se saltan canciones: se queda en la actual para reintentar.

## 1.1.12

- Descarga Local: corregido un error que podía dañar el audio de canciones M4A al guardarlas.
- La portada, el título, el artista y el álbum quedan dentro del archivo en Música/Beatly (M4A
  y MP3). Los M4A de YouTube se convierten a M4A normal para que otros reproductores los abran.
- Descarga Interna: la portada se guarda en el teléfono y se ve sin conexión. Las descargas
  anteriores completan su portada al abrir la app.
- Aviso en pantalla al terminar una descarga o si falla, con el motivo.
- Los nombres de archivo conservan tildes y eñes; al repetir una descarga no queda la copia anterior.
- Las canciones descargadas en Local con versiones anteriores hay que eliminarlas y volver a
  descargarlas.

## 1.1.11

- Logo nuevo, en vector: icono de la app (también para iconos temáticos) y pantalla de arranque.
- Inicio de sesión, cabecera de Inicio y notificaciones muestran solo el logo, sin fondo.
- Notificación y pantalla de bloqueo: botón «Me gusta» (guarda en Tus me gusta) y botón de
  modo aleatorio junto a los controles de anterior y siguiente.

## 1.1.10

- Interfaz rediseñada al estilo de YouTube Music, conservando el logo y el verde de Beatly:
  fondo negro con un degradado según la portada, filas de canciones y portadas grandes.
- Inicio: chips de estado de ánimo (reemplazan a los de Música, Podcasts y Audiolibros),
  «Selección rápida» en páginas de cuatro canciones con «Reproducir todo» y estantes nuevos.
- Menú ⋮ (o pulsación larga) en cada canción: radio, reproducir a continuación, añadir a la
  cola, me gusta, playlist, descarga, ir al artista o álbum y compartir.
- Barra inferior propia que ya no queda debajo de la barra de gestos, y mini reproductor con
  progreso y botón de siguiente.
- Búsqueda con filtros (Canciones, Artistas, Álbumes, Playlists), Biblioteca, artista, álbum,
  playlists, cola y reproductor rediseñados. La letra se abre desde el reproductor.

## 1.1.9

- Radio rehecha: lo que sigue sale de artistas parecidos al que suena (artistas relacionados
  en dos niveles y la radio del artista en el catálogo). Tus gustos solo ordenan esas canciones;
  el chart del género queda como último recurso cuando no se conoce ningún artista parecido.
- La radio recuerda la canción que elegiste para no irse alejando, y reconoce al artista aunque
  el audio venga de un canal de video (por ejemplo «…VEVO» o «… - Topic»).
- Tocar una canción en Inicio continúa con música parecida a ella (con la reproducción
  automática apagada se respeta la fila).
- Artistas: se descartan karaokes, covers, tributos y artistas distintos con el mismo nombre
  (salvo en artistas con menos de 5 000 seguidores, cuyas canciones suelen estar repartidas).
- Al tocar o mezclar canciones de un artista suenan todas las suyas antes de pasar a otros.
- El buscador de audio ya no acepta versiones ajenas como sustituto de la original.

## 1.1.8

- Identidad visual común para el launcher, sesión, arranque y notificaciones.
- Reproductor con margen seguro y desplazamiento para pantallas pequeñas.
- Letras automáticas de LRCLIB, línea activa, búsqueda por duración real y caché local.
  Cuando la fuente solo ofrece texto se muestra sin tiempos; la disponibilidad varía.
- Inicio con accesos a Tus me gusta, descargas, playlists, artistas y álbumes.
- Mantiene la radio, recomendaciones y búsqueda estricta de la rama de 1.1.7.
- El perfil del artista muestra las mismas canciones que el buscador (incluye las que el
  catálogo guarda en otro perfil del mismo nombre y las colaboraciones) e indica mientras carga.
- Reproducción más resistente: extracciones en paralelo, más margen con internet lento,
  la copia en caché ya no frena al reproductor, reintento del mismo enlace si se corta la red
  y último recurso para la misma canción con introducción o final distintos (hasta 90 s).

## 1.1.7

- Buscar un artista muestra solo canciones interpretadas por él (incluye colaboraciones).
- El comparador reconoce «feat.», «Remastered», nombres de álbum y videos oficiales con
  introducción, y prueba videos normales cuando YouTube Music no tiene la canción.
- Si una canción no tiene audio disponible, se avisa y pasa a la siguiente (máximo 3 seguidas).
- Reproducción automática: radio por género, artistas parecidos y gustos guardados en el teléfono.

## Firma y descarga del APK

Actions compila y valida un único APK `debug` con la clave fija versionada en
`ci/beatly-debug.keystore`. Su certificado SHA-256 está fijado en
`ci/signing-certificate.sha256`. La verificación rechaza una firma o paquete distintos
antes de publicar. Las compilaciones locales usan esa misma clave por defecto.

El instalador se entrega como único archivo del artefacto de Actions, con retención
limitada a 7 días. Si la cuota de artefactos está agotada, el mismo APK se publica solo
en Releases como versión preliminar. Las instalaciones firmadas con esta misma clave se actualizan con
un código Android mayor. La clave es de desarrollo y tiene los valores públicos
estándar de Android; no requiere configurar secretos.

## Reproducción y verificación

La selección de audio valida título, artista, versión y duración conocida. Solo si ninguna
fuente coincide en duración acepta la misma canción, artista y versión con hasta 90 s de
diferencia.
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
