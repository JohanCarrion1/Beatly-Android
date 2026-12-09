# Radio por canción: revisión e integración

Referencia revisada: maxrave-dev/SimpMusic, commit
71bf23390e18ff4cc2c9eaa3d182619af56a3cee, y su submódulo core fijado en
1332ef90bfae2bb2f5ab228371aabfef7daef14f.

La revisión se centró en el recorrido de radio y recomendaciones, no constituye una
auditoría completa de todos los archivos. SharedViewModel y NowPlayingBottomSheetViewModel
construyen endpoints RDAMVM por vídeo. SongRepositoryImpl.getRadioFromEndpoint llama a
YouTube.next y conserva una continuación. El cliente next del scraper maneja resultados
siguientes y automix: la selección principal viene del servicio de YouTube Music.

Beatly ya tenía un grafo de artistas, gustos locales, diversidad y exclusiones. Se añade
una señal por grabación mediante la radio musical de YouTube (RDAMVM), con Mix RD
como alternativa, usando el NewPipe Extractor
ya instalado. No es el endpoint WEB_REMIX de SimpMusic ni garantiza resultados idénticos.
La continuación se conserva por estación, limitada a 12 estaciones, 200 descriptores y
30 minutos. Se descargan metadatos; la resolución del audio sigue ocurriendo al reproducir.

La radio del catálogo permanece como alternativa si el Mix no responde. Ambos grupos
pasan por la clasificación existente, que filtra ruido, temas escuchados y saltados y
limita repeticiones por artista. El límite de espera evita bloquear indefinidamente la cola. La tanda rápida omite el Mix
para conservar el arranque inmediato; la tanda completa incorpora esa señal.

SimpMusic está publicado bajo GPL-3.0. Esta integración es implementación independiente:
no se incorporaron archivos ni fragmentos de su código. La dependencia NewPipe conserva
sus obligaciones de licencia existentes. No se han reproducido modelos privados de
YouTube/Spotify ni se ha añadido autenticación o envío del historial local al servidor.

Validación externa: una prueba del extractor con ambas clases de estación fue bloqueada
por el proxy de este entorno antes de llegar a YouTube (CONNECT HTTP 403). Por tanto,
no se afirma haber validado las recomendaciones reales ni su disponibilidad por país.
Las pruebas automáticas comprueban integración, exclusiones, fallo, cancelación y tanda rápida;
la calidad de las selecciones del servicio necesita una comprobación en el dispositivo.
