# Volumen Ultra Bajo (Android)

Aplicación Android (Kotlin) diseñada para reducir el volumen multimedia **por debajo del nivel mínimo del sistema** usando los efectos globales de Android (`DynamicsProcessing` y `Equalizer` sobre la mezcla global `audioSessionId = 0`) dentro de un servicio en primer plano.

## Qué incluye
- **Atenuación extra de 0 a -45 dB** con presets rápidos (`Noche`, `Cuarto`, `Susurro`, `Extremo`).
- **3 motores intercambiables**:
  - `Preciso` (`DynamicsProcessing`, Android 9+): ganancia negativa limpia sin distorsionar el tono.
  - `EQ` (`Equalizer`): respaldo universal para equipos donde el fabricante restringe `DynamicsProcessing`.
  - `Doble`: combina ambos motores para parlantes extremadamente fuertes.
- **Notificación persistente** con botones rápidos (`-5 dB`, `+5 dB`, `Apagar`).
- **Acceso rápido (Quick Settings Tile)** para encender/apagar desde la barra superior de Android.
- **Botón "Probar sonido"** para comprobar el nivel en tiempo real.

## Cómo compilar el APK en GitHub Actions
1. Crea un repositorio nuevo en GitHub y sube el contenido de esta carpeta (incluyendo `.github/workflows/build-apk.yml`).
2. Ve a la pestaña **Actions** en GitHub y espera a que termine el workflow **Build Android APK** (usa Gradle `8.10.2` y JDK 17).
3. Descarga el artifact `UltraLowVolume-debug-apk`, descomprímelo e instala `app-debug.apk` en tu celular.

## Consejos de uso en Android
- Pon el volumen del sistema en **1** (puedes usar el botón `Sistema al mínimo (1)` dentro de la app) y regula la atenuación en `-20 dB` a `-35 dB`.
- En celulares Xiaomi/Redmi/Samsung/Realme, desactiva la optimización de batería para **Volumen Ultra Bajo** (Ajustes > Aplicaciones > Volumen Ultra Bajo > Batería > Sin restricciones) para que el sistema no cierre el servicio al bloquear la pantalla.
