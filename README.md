# Beatly

Aplicación Android **100% nativa** (sin WebView) para buscar y reproducir música, con reproductor completo, cola, playlists, "Me gusta", biblioteca y descargas para reproducción offline.

## Funcionalidades

- **Bloqueo local** con el PIN, patrón o contraseña de Android. Beatly pide desbloquearse al iniciar un nuevo proceso. Para volver a bloquearlo durante el uso, toca **Bloquear Beatly** en Ajustes.
- **Inicio (Descubrir)**: recomendaciones, acceso a canciones recientes y un mix de repetición ordenado por escuchas.
- **Búsqueda unificada**: resultados combinados de Pixabay y Uppbeat, sin exponer la fuente, con paginación infinita y debounce.
- **Reproductor (Media3/ExoPlayer)**: servicio en primer plano, notificación de medios, mini-reproductor, pantalla completa, aleatorio, repetición y temporizador de apagado por minutos o al terminar la canción.
- **Cola de reproducción**: añade pistas desde Buscar, cambia el orden y quita canciones. Al volver a abrir Beatly, restaura en pausa la última cola, el punto de reproducción y los modos aleatorio y repetición.
- **Biblioteca**: Me gusta, Playlists (crear, eliminar, añadir o quitar pistas), Descargados e Historial. El historial cuenta el tiempo de reproducción activa, muestra la última escucha y puede borrarse desde la app.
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

