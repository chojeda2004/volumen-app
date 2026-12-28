# Volumen Ultra Bajo (Android)

Aplicación Android en Kotlin para ofrecer un control de volumen alternativo y probar atenuación de audio adicional.

## Novedades de la barra personalizada
- Panel flotante al pulsar los botones físicos de volumen.
- Control virtual de 0 a 100 %: 0 % silencio, 1–35 % tramo ultra bajo y 36–100 % volumen normal.
- Deslizador dentro de la aplicación para ajustar el mismo valor.
- Guarda el último porcentaje utilizado.
- Captura las teclas físicas con un servicio de Accesibilidad. No lee el contenido de la pantalla ni los controles de otras apps.

## Activar en el celular
1. Instala `app-debug.apk`.
2. Abre **Volumen Ultra Bajo**.
3. En **Barra de volumen personalizada**, pulsa **Activar barra personalizada**.
4. En los ajustes de Android, entra en **Aplicaciones descargadas / Servicios instalados** (el nombre varía según el fabricante) y activa **Barra de volumen personalizada**.
5. Vuelve a la aplicación y pulsa los botones físicos de volumen. Debe aparecer el panel propio de la app.
6. Desliza la barra: el primer tramo está diseñado para volúmenes mucho más bajos que el primer paso normal.

## Importante: compatibilidad de audio
La barra personalizada puede sustituir el panel visual al capturar las teclas, pero Android no ofrece a aplicaciones normales una API universal para reducir el audio de todas las demás aplicaciones por debajo del mínimo del sistema.

El proyecto intenta hacerlo con efectos globales de audio (sesión 0). El soporte depende del fabricante, versión y pila de audio. Android documenta como obsoleto el uso de la sesión 0 para insertar un Equalizer en la mezcla global; por eso la app muestra advertencias cuando el motor no obtiene el efecto. No se debe asumir que la atenuación global funcionará en todos los celulares.

El servicio de Accesibilidad solo se usa para filtrar las teclas de volumen y mostrar la barra. No solicita leer el contenido de las ventanas. Android puede no entregar los eventos si otro servicio de accesibilidad ya tiene prioridad para filtrar teclas.

## Compilar el APK
El workflow de GitHub Actions está en `.github/workflows/build-apk.yml`. En el repositorio, abre **Actions**, selecciona **Build Android APK** y descarga el artifact `UltraLowVolume-debug-apk` cuando termine correctamente. Incluye JDK 17 y Gradle 8.10.2.
