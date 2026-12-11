# KONG LCD — juego Android estilo Game & Watch

Proyecto Android nativo en Kotlin. Es un pequeño homenaje a las consolas LCD de los años 80: carcasa retro, dos paneles verdes, gráficos monocromos y botones táctiles.

El juego incluye una carcasa naranja de doble pantalla inspirada en las portátiles abatibles de los años 80, dos paneles LCD verdes, grúa superior, gancho móvil, cuatro cables, plataformas, escaleras, barriles, saltos, vidas y puntuación. Incorpora efectos sonoros electrónicos originales sintetizados para saltos, barriles, escaleras, grúa, cortes de cable, golpes y victoria. Los gráficos se dibujan mediante formas originales; no se incluyen sprites, sonidos ni marcas oficiales de Nintendo.

## IMPORTANTE: subirlo a GitHub aunque no puedas subir `.github`

Algunas ventanas de selección de archivos ocultan las carpetas cuyo nombre empieza por un punto. Por eso el proyecto incluye una copia visible del workflow llamada `WORKFLOW_GITHUB_ACTIONS.txt`.

### Método A — desde la web de GitHub (sin subir carpetas ocultas)

1. Crea un repositorio nuevo en GitHub.
2. Sube el contenido de esta carpeta al repositorio (los archivos y carpetas normales). **No hace falta subir `.github`**.
3. En el repositorio, pulsa **Add file → Create new file**.
4. En el campo del nombre/ruta del archivo escribe exactamente:

   `.github/workflows/android.yml`

5. Abre `WORKFLOW_GITHUB_ACTIONS.txt` de este proyecto, copia todo su contenido y pégalo en el editor de GitHub.
6. Pulsa **Commit changes** para guardar el archivo.
7. Entra en la pestaña **Actions**. Se iniciará **Build Android APK** automáticamente. También podrás usar **Run workflow**.
8. Cuando termine correctamente, abre esa ejecución, baja a **Artifacts** y descarga `kong-lcd-debug-apk`.
9. Descomprime el artefacto descargado. Dentro estará `app-debug.apk`, listo para instalar en Android.

GitHub crea automáticamente las carpetas `.github` y `workflows` al guardar un archivo con esa ruta. No intentes crear esas carpetas desde el selector de archivos.

### Método B — si tienes el proyecto en tu ordenador y Git instalado

- **Windows:** ejecuta `CREAR_WORKFLOW_WINDOWS.ps1` con PowerShell desde esta carpeta.
- **Mac/Linux:** ejecuta `bash CREAR_WORKFLOW_MAC_LINUX.sh` desde esta carpeta.

Los scripts crean `.github/workflows/android.yml`. Después añade y sube todos los archivos del proyecto con Git, GitHub Desktop o GitHub CLI.

## Compilar el APK desde GitHub

El workflow usa Java 17, Gradle 8.7 y Android SDK 35. El APK generado es una compilación *debug*, instalable y firmada con la clave de depuración automática de Android. No es una versión de publicación para Google Play.

Si la pestaña **Actions** está desactivada, entra en **Settings → Actions → General** y permite las acciones del repositorio.

## Compilar en local

Requisitos: JDK 17, Android SDK con la plataforma 35 y Gradle 8.7.

Desde la carpeta del proyecto:

```bash
gradle assembleDebug
```

El APK quedará en:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Controles

- **LEFT / RIGHT**: caminar.
- **CRUCETA ARRIBA / ABAJO**: subir o bajar por una escalera cuando el personaje esté junto a ella.
- **A / JUMP**: saltar los barriles y alcanzar el gancho cuando pase por el extremo izquierdo.
- **LEFT en el interruptor de la pantalla superior**: activar la grúa.
- **START**: pausar; **SOUND ON/OFF**: silenciar o activar los efectos.
- En el teclado, también funcionan las flechas, WASD, barra espaciadora y P para pausar.

Para ganar, asciende por las plataformas hasta la pantalla superior. Activa la grúa desde el interruptor y salta hacia el gancho cuando oscile a la izquierda; corta los cuatro cables para completar el rescate. Tienes tres vidas y se conceden vidas extra al alcanzar determinados puntos.

## Versiones usadas

- Android Gradle Plugin 8.6.1
- Kotlin Android 2.0.20
- Gradle 8.7
- Android compileSdk 35 / minSdk 23
