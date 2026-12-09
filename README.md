# AEVYRA MUSIC · 0.1.0

Proyecto Android nativo de código fuente. Nombre e identificador provisionales: `com.aevyra.music`. Android 10+ (API 29), SDK de compilación 35, JDK 17, Gradle 8.9, Kotlin 2.0.21, Compose y Media3 1.5.1. Versiones fijadas deliberadamente para esta base; no se afirma que sean las últimas.

## Estado real

Código escrito, **no compilado ni ejecutado en Android**. El entorno de creación no tiene Gradle/SDK y no resuelve los servidores de descarga. No se incluye APK ni binarios de Gradle. Las pruebas de funciones Kotlin independientes sí se ejecutaron (9 comprobaciones). El proyecto necesita sincronización, compilación, y pruebas físicas antes de publicarse. No contiene anuncios, analíticas, permisos de internet ni servidores propios. La instalación inicial de herramientas y dependencias sí requiere internet.

## Funciones implementadas en código (pendientes de validación en dispositivo)

- Biblioteca MediaStore, refresco por observador de cambios y por apertura de la app; búsqueda de título/artista/álbum/carpeta.
- Vista de carpetas indexadas y explorador de una carpeta autorizada mediante SAF; creación real de carpetas y subcarpetas. No se borra ni modifica ningún archivo musical en esta versión.
- Favoritos, creación de listas, adición y retirada de canciones de listas; almacenamiento local. Las canciones descubiertas con SAF se recuerdan para acceder a listas y favoritos fuera de su carpeta.
- Reproducción Media3 de formatos soportados por el dispositivo (MP3, FLAC, WAV, AAC, OGG, etc.), cola editable, anterior/siguiente, pausa, búsqueda temporal, repetición y aleatorio, velocidad.
- Servicio de reproducción en segundo plano con sesión multimedia, integración con notificaciones, pantalla de bloqueo y botones multimedia; audio focus y desconexión de auriculares. Debe verificarse en dispositivos reales.
- Restauración de cola, canción, posición, velocidad, repetición y aleatorio; posición guardada aproximadamente cada cinco segundos, sin reanudar automáticamente.
- Reloj parlante en español mediante voz local de Android, intervalos configurables (1/5/15/30/60 minutos) y volumen; atenuación temporal de música. Requiere un motor de voz española que no necesite conexión y esté instalado. No elige voces en línea. Temporizador de pausa (5–90 min).
- Interfaz oscura en español, cuatro colores de acento, ocultar/mostrar accesos del reloj y temporizador y restaurar apariencia básica.

## Compilar en Windows con Android Studio

1. Instala Android Studio desde https://developer.android.com/studio y, en SDK Manager, instala Android SDK Platform 35 y Android SDK Build-Tools 35.0.0. Usa JDK 17 para Gradle (puede ser el JDK de Android Studio si es compatible). Si no tienes JDK 17, instala uno y configura `JAVA_HOME`.
2. Extrae todo el ZIP en una carpeta, por ejemplo `C:\Proyectos\AevyraMusic`. La carpeta que abres debe contener `settings.gradle.kts`.
3. Abre PowerShell en esa carpeta. Ejecuta `powershell -ExecutionPolicy Bypass -File .\preparar-gradle.ps1`. Esta orden prepara el wrapper oficial de Gradle 8.9 y verifica el SHA-256 del archivo descargado. Revisa el script antes de ejecutarlo. Si ya tienes Gradle 8.9 instalado, también puedes generar el wrapper mediante `gradle wrapper --gradle-version 8.9`.
4. Android Studio > Open > selecciona la carpeta del proyecto. Espera a que termine Gradle Sync. Selecciona JDK 17 en Settings > Build, Execution, Deployment > Build Tools > Gradle > Gradle JDK. Si el SDK no se detecta, usa SDK Manager para asignarlo. Android Studio genera `local.properties` automáticamente.
5. Para pruebas unitarias: ` .\gradlew.bat :app:testDebugUnitTest ` en la terminal del proyecto.
6. Para compilar: ` .\gradlew.bat :app:assembleDebug ` (sin los espacios exteriores). APK esperado en `app\build\outputs\apk\debug\app-debug.apk` si finaliza con BUILD SUCCESSFUL.
7. Conecta el móvil con depuración USB y pulsa Run, o transfiere el APK e instálalo autorizando esa fuente en Android. Concede permiso para leer la música. Para carpetas reales, entra en Archivos > Elegir y selecciona una carpeta que permita escritura.
8. Para distribución en Google Play necesitarás revisar requisitos vigentes de API objetivo, permisos, privacidad y pruebas, elegir identificador definitivo y generar un AAB firmado desde Android Studio. El APK debug no es para publicación. No se incluye clave de firma.

Linux/macOS: con JDK 17, SDK y Gradle 8.9 instalados, `gradle wrapper --gradle-version 8.9`, luego `./gradlew :app:testDebugUnitTest :app:assembleDebug`. Si la tarea wrapper no puede configurar el proyecto por falta de SDK, ejecútala en un directorio temporal con `settings.gradle` vacío y copia `gradlew`, `gradlew.bat` y `gradle/wrapper` al proyecto.

## Pruebas realizadas

`kotlinc app/src/main/java/com/aevyra/music/PlayerMath.kt tests/Smoke.kt -include-runtime -d smoke.jar` y `java -jar smoke.jar`: nueve verificaciones pasaron (formato de duración, redondeo del temporizador, cambio de velocidad). XML revisado por parser. No se han ejecutado las pruebas JUnit vía Gradle ni pruebas de integración.

## Checklist de validación física

- [ ] Compilación y pruebas de Gradle; revisar advertencias.
- [ ] Android 10, 13 y 14/15: permisos concedidos, denegados y revocados.
- [ ] Biblioteca con MP3, FLAC, WAV, AAC y OGG; archivos dañados, vacíos o borrados.
- [ ] Crear carpeta/subcarpeta en SAF; persistencia del permiso tras cerrar la app.
- [ ] Favoritos/listas/cola y restauración al cerrar/abrir; quitar de cola no borra el archivo.
- [ ] Segundo plano, Bluetooth, pantalla apagada y pérdida de audio focus.
- [ ] Reloj con voz local en modo avión y recuperación del volumen.
- [ ] Temporizador con pantalla apagada; detener y volver a iniciar el servicio.
- [ ] Interfaz en pantallas pequeñas y cambios de orientación.

## Limitaciones y próximos módulos

- Archivos: mover, copiar, renombrar, borrar con confirmación, edición de etiquetas/portadas y duplicados por hash aún no implementados. El explorador usa una raíz seleccionada; Android impide seleccionar ciertas carpetas protegidas. Las vistas MediaStore y SAF pueden representar el mismo archivo con URI diferentes. Las entradas SAF recordadas pueden quedar obsoletas si se borran/mueven externamente o revocan permisos. No es un sistema de sincronización de archivos.
- Organización: clasificación por artista/álbum automática como vista separada, clasificación inteligente y carpetas privadas cifradas pendientes. Listas sin edición de nombres/reordenación ni borrado completo todavía.
- Audio: ecualizador, graves, normalización, crossfade, letras sincronizadas pendientes. La lista activa se repite entera, equivalente a repetir carpeta si la cola fue creada desde una carpeta.
- Automatización: selección manual de voz, alarmas musicales, horarios programados, reducción gradual y modos de trabajo pendientes. El temporizador usa tiempo monotónico del arranque: no garantiza continuar tras reinicio del teléfono o terminación forzada del servicio. El reloj usa intervalos relativos a reproducción, no horas exactas del reloj del sistema; su ejecución en segundo plano debe comprobarse.
- Herramientas: recorte de audio, comandos de voz, historial, estadísticas, recomendaciones, backups, widgets e importación/exportación pendientes.
- Editor visual: solo cuatro acentos y dos accesos configurables. Posiciones, fuentes, iconos, imágenes, degradados, visualizador, animaciones, temas por carpeta/horario, exportación/importación y editor completo pendientes.
- Arquitectura: un módulo Gradle con clases separadas de biblioteca, servicio, interfaz y lógica; todavía no está dividida en módulos Gradle independientes. La privacidad de archivos privados requiere diseño y pruebas adicionales. No se ha medido rendimiento ni consumo energético.

No hay botones para funciones pendientes. El siguiente módulo prioritario es gestión segura de archivos con confirmación y verificación de copia antes de borrar el original.
