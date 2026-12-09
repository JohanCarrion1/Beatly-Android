# Beatly

Aplicación Android **100% nativa** (sin WebView) para buscar y reproducir música, con reproductor completo, cola, playlists, "Me gusta", biblioteca y descargas para reproducción offline.

## Funcionalidades

- **Bloqueo local** con el PIN, patrón o contraseña de Android. Beatly pide desbloquearse al iniciar un nuevo proceso. Para volver a bloquearlo durante el uso, toca **Bloquear Beatly** en Ajustes.
- **Inicio (Descubrir)**: recomendaciones con "Reproducir todo".
- **Búsqueda unificada**: resultados combinados de Pixabay y Uppbeat, sin exponer la fuente, con paginación infinita y debounce.
- **Reproductor (Media3/ExoPlayer)**: servicio en primer plano, notificación de medios, mini-reproductor, pantalla completa, aleatorio, repetición y cola de reproducción visible (saltar/eliminar pistas).
- **Persistencia de reproducción**: aleatorio, repetición y última cola se restauran al abrir la app (reanuda en pausa).
- **Biblioteca**: pestañas de Me gusta, Playlists (crear/eliminar, detalle con añadir/quitar pistas) y Descargados.
- **Descargas**: a almacenamiento privado interno o externo; reproducción offline mediante `localUri`; progreso, cancelación y borrado.
- **Ajustes**: bloqueo de la app, almacenamiento (borrar descargas) y "Acerca de".

## Stack

- Kotlin + Jetpack Compose + Material 3
- Media3 / ExoPlayer
- Room + DataStore
- Koin (DI)
- Retrofit + OkHttp + kotlinx.serialization
- Coil
- SplashScreen API
- MVVM + Clean Architecture por features

## Tema

- Fondo oscuro puro `#121212`
- Color principal `#1DB954`

## Requisitos

- JDK 17+
- Android SDK (platform 35, build-tools 35.0.0)
- Gradle wrapper incluido

