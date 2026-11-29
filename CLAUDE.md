# Lector Voz (apps/lector-voz)

Lector de libros Android con lectura en voz alta natural en español, pensado para el **OnePlus 8**
(Snapdragon 865, Android 13). Kotlin + Compose, paquete `app.lectorvoz`. Interfaz y comentarios en español.

## Comandos
- `cd android && ./gw.sh testDebugUnitTest assembleRelease` → `android/dist/lector-voz-<ver>.apk`
  (JDK 21 + caché Gradle de `apps/ffmpeg-android/.tools`; la 1.ª vez descarga dependencias y tarda >10 min:
  lanzar en segundo plano). `gw.sh` descarga el AAR de sherpa-onnx a `app/libs/` si falta (no se versiona).
- `./gw.sh instalar` → compila e instala por ADB.
- Firma: `android/keystore/lector-voz.jks` **solo en local** (repo público; contraseña en el gestor del usuario /
  `LECTOR_VOZ_CLAVE`, por defecto `lector-voz`). Sin ella se firma con la clave de depuración.
- Repo público `beiacox/lector-voz` (GPL-3.0). Release: `gh release create vX.Y.Z android/dist/lector-voz-X.Y.Z.apk`.
- Pruebas en el POCO del usuario: `tools/phone.sh shot|tap|xy|logcat…` (HyperOS pide aceptar cada `adb install`).

## Decisiones
- Voz: sherpa-onnx 2.0.3 (CPU, ONNX Runtime). **Supertonic 3** = la más natural (129 MB, `extra["lang"]`,
  pasos 4–5 en el SD865); **Piper** = rápida (fonemas con `piper-phonemize` de JitPack: en 2.x sherpa-onnx ya
  no trae espeak-ng). Kokoro descartado: más lento que tiempo real en móvil y 350 MB. TTS del sistema como respaldo.
- Voces: se descargan en la app desde `github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models` (.tar.bz2,
  se omite `espeak-ng-data/`). Catálogo en `voz/CatalogoVoces.kt`.
- Formatos: EPUB (jsoup), PDF (pdfbox-android, solo PDFs con texto), TXT, MD, HTML, FB2, DOCX. MOBI/AZW no.
  El texto se extrae una vez al importar y se guarda en `files/libros/<id>/c<n>.txt`.
- Accesibilidad: objetivos ≥ 48 dp (reproducir 80 dp), descripciones en todos los iconos, encabezados
  semánticos, regiones vivas para avisos, tema de alto contraste, resaltado con color **y** subrayado.

## Trampas
- **Callback de sherpa-onnx**: el JNI busca `invoke([F)Ljava/lang/Integer;`. Las lambdas de Kotlin 2 no lo tienen
  (crash `NoSuchMethodError`): usar la clase `AvisoProgreso` (y su regla `-keep`). Solo se ve en el teléfono.
- Frases cortas (< 40 car.) se unen con la siguiente en voz neuronal; Supertonic baja de pasos solo si va < 1,2×.
- `MotorNeural` no es seguro entre hilos: todo pasa por el hilo único de `LocutorNeural` (también `liberar`).
- AudioTrack en modo stream: `stop()` deja sonar el búfer; el resaltado sigue `playbackHeadPosition`.
- Sin emulador con buen rendimiento: probar velocidad real en el teléfono (la app muestra «N× tiempo real»).
