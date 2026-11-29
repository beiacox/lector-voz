# Lector Voz

Aplicación Android para **leer libros y escucharlos en voz alta** con voces neuronales que suenan
naturales en español, sin conexión. Optimizada para el **OnePlus 8** (Snapdragon 865, Android 13),
funciona en cualquier Android 10 o superior (arm64).

## Qué hace
- Abre **EPUB, PDF, TXT, FB2, DOCX, HTML y Markdown** (también con «Abrir con…» desde el gestor de archivos).
- Lee en voz alta resaltando y siguiendo la frase actual; toca cualquier párrafo para leer desde ahí.
- Voces:
  | Voz | Tipo | Tamaño | Notas |
  |---|---|---|---|
  | Supertonic 3 | neuronal (difusión) | 129 MB | La más natural, 10 voces F/M, 31 idiomas |
  | Claude (México), Sharvard / Davefx / Miro (España) | Piper (VITS) | 67–80 MB | Muy rápidas, poco consumo |
  | Voz del sistema | Google/Samsung… | — | Respaldo, sin descargas |
- Síntesis por adelantado (hasta 3 frases) para que no haya silencios; botón **«Medir velocidad en este teléfono»**.
- Voces elegidas por pruebas de inteligibilidad (audio transcrito con Whisper); se descartaron Daniela y Ald.
- Español natural: abreviaturas («Sr.», «pág.», «EE. UU.»), números, ordinales, romanos de capítulos,
  monedas (RD$, US$, €), rayas de diálogo convertidas en pausas.
- Sigue leyendo con la pantalla apagada: notificación con controles, pantalla de bloqueo, botones de
  auriculares, pausa al desconectarlos y al recibir llamadas; temporizador para dormir.
- Accesible: compatible con TalkBack, botones grandes, letra de 14 a 40 pt, tema claro / sepia / oscuro /
  alto contraste, interlineado y tipo de letra ajustables.

## Instalar
Descarga el APK de la [última versión](https://github.com/beiacox/lector-voz/releases/latest) e instálalo
(Android pedirá permitir «instalar apps desconocidas»). Dentro de la app, en **Voces**, descarga
**Supertonic 3** (la más natural) o una voz Piper.

## Compilar
```bash
cd android
./gw.sh testDebugUnitTest assembleRelease   # → dist/lector-voz-1.0.0.apk
./gw.sh instalar                             # instala en el teléfono conectado por ADB
```
Requiere el Android SDK (plataforma 36) y JDK 17–21 (`JAVA_HOME`). `gw.sh` descarga sherpa-onnx la primera vez.
Sin la clave oficial (no está en el repositorio) el APK se firma con la clave de depuración.

## Estructura
- `android/app/src/main/java/app/lectorvoz/`
  - `formatos/` lectores de EPUB, PDF, FB2, TXT/MD, HTML, DOCX e importador
  - `texto/` segmentación en frases y normalización del español
  - `voz/` catálogo y descarga de voces, motor sherpa-onnx, reproductores (neuronal y sistema)
  - `Lectura.kt` controlador de la lectura · `LecturaService.kt` servicio en primer plano + MediaSession
  - `ui/` pantallas Compose (biblioteca, lector, voces, ajustes)
- Estado y pendientes: [PROGRESO.md](PROGRESO.md)

## Licencia
GPL-3.0 (ver [LICENSE](LICENSE)), compatible con espeak-ng, que va incluido.

## Licencias de terceros
sherpa-onnx y ONNX Runtime (Apache 2.0), piper-phonemize / espeak-ng (GPL 3), voces Piper (cada una
la suya), Supertonic 3 (OpenRAIL-M), PdfBox-Android (Apache 2.0), jsoup (MIT), Commons Compress (Apache 2.0).
