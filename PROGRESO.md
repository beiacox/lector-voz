# Progreso — Lector Voz

## Hecho (v1.0.0, 2026-11-28)
- Investigación de motores de voz sin conexión (ver «Decisiones» en CLAUDE.md): sherpa-onnx 2.0.3 con
  Supertonic 3 (la más natural) y voces Piper en español (rápidas); TTS del sistema como respaldo.
- Importación de EPUB 2/3, PDF con texto, TXT (UTF-8/UTF-16/Windows-1252), Markdown, HTML, FB2/FB2.zip y DOCX.
- Segmentación en frases para español y normalización (abreviaturas, números, ordinales, romanos, monedas, rayas).
- Reproductor neuronal con síntesis adelantada (3 frases) y resaltado sincronizado con el audio real.
- Servicio en primer plano + MediaSession, foco de audio, pausa con auriculares desconectados, temporizador.
- Interfaz Compose accesible: biblioteca, lector, voces (descarga/prueba/ajustes), ajustes.
- 14 pruebas unitarias (formatos y texto). APK release arm64: 45 MB.

## Verificación de las voces (PC, sherpa-onnx 2.0.3, misma configuración que la app)
Ryzen 5 5600, 4 hilos; el OnePlus 8 (A77) se estima ~2,5× más lento por núcleo.
| Voz | PC | OnePlus 8 (estimado) |
|---|---|---|
| Supertonic 3, 5 pasos | 9,0× tiempo real | ~3–4× |
| Piper Claude (es_MX high) | 30,8× tiempo real | ~10× |
Transcripción con Whisper base del audio generado: prácticamente literal en ambas voces
(«Muchos años después, frente al pelotón de fusilamiento…»). Script: `.prueba-voz/probar.py` (no versionado).

## Prueba en teléfono (POCO F8 Pro, núcleo grande limitado a 1 GHz por HyperOS)
- Importar EPUB, índice, voz del sistema con resaltado: bien.
- Supertonic 3: descarga 40 s; 2,1–3,3× tiempo real (4 pasos, 4 hilos); cambio de capítulo y fin de libro bien.
- Piper Ald: 9,5× tiempo real. Carga de modelos: 0,7–1,5 s.
- Fallo encontrado y corregido: callback JNI de sherpa-onnx con lambdas de Kotlin 2 (ver CLAUDE.md).

## Pendiente / ideas
- Medir en el OnePlus 8 real el rendimiento de Supertonic 3 (pasos 4–5, 4 hilos) y de Piper; ajustar
  los valores por defecto si Supertonic va justo.
- OCR para PDF escaneados (no tienen texto).
- Vista de página original para PDF (ahora solo texto refluido).
- Marcadores y notas; búsqueda en el libro.
- MOBI/AZW3 (hoy se pide convertir a EPUB con Calibre).
