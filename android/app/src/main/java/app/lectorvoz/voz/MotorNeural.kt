package app.lectorvoz.voz

import android.content.Context
import android.util.Log
import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import org.json.JSONObject
import java.io.File

/**
 * Voz neuronal sin conexión con sherpa-onnx (ONNX Runtime en la CPU).
 * - Piper (VITS): los fonemas los calcula piper-phonemize (espeak-ng) y se pasan ya convertidos.
 * - Supertonic 3: trabaja directamente con el texto; el idioma va en `extra["lang"]`.
 * No es seguro usarlo desde varios hilos: [LocutorNeural] lo llama siempre desde el mismo.
 */
class MotorNeural(context: Context, val voz: VozDescargable, dir: File, hilos: Int) {
    private val tts: OfflineTts
    val sampleRate: Int
    private val idiomaFonemas: String

    init {
        val config = when (voz.tipo) {
            TipoVoz.SUPERTONIC -> OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    supertonic = OfflineTtsSupertonicModelConfig(
                        durationPredictor = File(dir, "duration_predictor.int8.onnx").path,
                        textEncoder = File(dir, "text_encoder.int8.onnx").path,
                        vectorEstimator = File(dir, "vector_estimator.int8.onnx").path,
                        vocoder = File(dir, "vocoder.int8.onnx").path,
                        ttsJson = File(dir, "tts.json").path,
                        unicodeIndexer = File(dir, "unicode_indexer.bin").path,
                        voiceStyle = File(dir, "voice.bin").path,
                    ),
                    numThreads = hilos, provider = "cpu",
                ),
            )
            TipoVoz.PIPER -> {
                synchronized(MotorNeural::class.java) {
                    if (!fonemasListos) { piperPhonemizeInitialize(context.applicationContext); fonemasListos = true }
                }
                val modelo = dir.listFiles()?.firstOrNull { it.name.endsWith(".onnx") }
                    ?: throw IllegalStateException("Falta el modelo de la voz ${voz.nombre}")
                // Parámetros recomendados por el autor de cada voz (están en el .onnx.json).
                val inferencia = runCatching {
                    JSONObject(File(modelo.path + ".json").readText()).optJSONObject("inference")
                }.getOrNull()
                OfflineTtsConfig(
                    model = OfflineTtsModelConfig(
                        vits = OfflineTtsVitsModelConfig(
                            model = modelo.path,
                            tokens = File(dir, "tokens.txt").path,
                            noiseScale = inferencia?.optDouble("noise_scale", 0.667)?.toFloat() ?: 0.667f,
                            noiseScaleW = inferencia?.optDouble("noise_w", 0.8)?.toFloat() ?: 0.8f,
                            lengthScale = inferencia?.optDouble("length_scale", 1.0)?.toFloat() ?: 1f,
                        ),
                        numThreads = hilos, provider = "cpu",
                    ),
                )
            }
        }
        val t0 = System.nanoTime()
        tts = OfflineTts(assetManager = null, config = config)
        sampleRate = tts.sampleRate()
        idiomaFonemas = tts.lang().ifEmpty { voz.espeak }
        Log.i("MotorNeural", "${voz.nombre} cargada en ${(System.nanoTime() - t0) / 1_000_000} ms, $sampleRate Hz, $hilos hilos, fonemas=$idiomaFonemas")
    }

    /**
     * Sintetiza una frase. [cancelado] se consulta entre fragmentos para cortar pronto al pausar.
     * Devuelve muestras float en [-1, 1].
     */
    fun sintetizar(texto: String, hablante: Int, velocidad: Float, pasos: Int, idioma: String, cancelado: () -> Boolean): FloatArray {
        val cfg = GenerationConfig(sid = hablante, speed = velocidad, silenceScale = 0.2f)
        var entrada = texto
        when (voz.tipo) {
            TipoVoz.SUPERTONIC -> {
                cfg.numSteps = pasos
                cfg.extra = mapOf("lang" to (if (idioma in CatalogoVoces.IDIOMAS_SUPERTONIC) idioma else "es"))
            }
            TipoVoz.PIPER -> {
                val r = piperPhonemizeText(texto, idiomaFonemas) ?: return FloatArray(0)
                try { cfg.phonemeCodepoints = Array(r.numSentences) { i -> r.getPhonemes(i) } } finally { r.close() }
                if (cfg.phonemeCodepoints!!.isEmpty()) return FloatArray(0)
                entrada = ""
            }
        }
        val audio = tts.generateWithConfigAndCallback(entrada, cfg, AvisoProgreso(cancelado))
        return audio.samples
    }

    fun liberar() = tts.release()

    companion object {
        @Volatile private var fonemasListos = false
    }
}

/**
 * Callback de progreso para sherpa-onnx. Tiene que ser una clase con nombre: el código nativo busca por
 * JNI el método `invoke([F)Ljava/lang/Integer;`, y las lambdas de Kotlin 2 (invokedynamic) solo tienen
 * `invoke(Object)`, lo que tumba la app («NoSuchMethodError» dentro de generateWithConfigImpl).
 * Devuelve 0 para que la síntesis se corte en cuanto se pausa.
 */
class AvisoProgreso(private val cancelado: () -> Boolean) : (FloatArray) -> Int {
    override fun invoke(muestras: FloatArray): Int = if (cancelado()) 0 else 1
}
