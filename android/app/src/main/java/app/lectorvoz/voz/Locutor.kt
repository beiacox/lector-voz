package app.lectorvoz.voz

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.Executors

/** Una frase lista para leer y la pausa (ms) que va detrás. */
data class Enunciado(val texto: String, val pausaMs: Int)

/** Parámetros de voz que pueden cambiar en cualquier momento (se leen frase a frase). */
data class ParamsVoz(
    val velocidad: Float = 1f,
    val tono: Float = 1f,
    val hablante: Int = 0,
    val pasos: Int = 5,
    val idioma: String = "es",
)

interface Locutor {
    /** Lee [frases] desde [desde]. Avisa con [alEmpezar] (índice) cuando cada frase empieza a sonar. */
    fun reproducir(frases: List<Enunciado>, desde: Int, alEmpezar: (Int) -> Unit, alTerminar: () -> Unit, alFallar: (String) -> Unit)
    fun detener()
    fun volumen(v: Float)
    fun liberar()
}

/**
 * Reproductor para voces neuronales. Un hilo sintetiza por adelantado (hasta 3 frases) mientras
 * otro las va escribiendo en un AudioTrack: así no hay silencios entre frases aunque la síntesis
 * tarde. El resaltado se sincroniza con la posición real de reproducción, no con la escritura.
 */
class LocutorNeural(
    val motor: MotorNeural,
    private val params: () -> ParamsVoz,
    private val alMedir: (Float) -> Unit,
) : Locutor {
    private val hiloSintesis = Executors.newSingleThreadExecutor { r -> Thread(r, "sintesis").apply { priority = Thread.MAX_PRIORITY - 1 } }
    private val sintesis = hiloSintesis.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var generacion = 0
    private var trabajo: Job? = null
    @Volatile private var track: AudioTrack? = null
    @Volatile private var vol = 1f

    override fun reproducir(frases: List<Enunciado>, desde: Int, alEmpezar: (Int) -> Unit, alTerminar: () -> Unit, alFallar: (String) -> Unit) {
        detener()
        val gen = ++generacion
        val anterior = trabajo
        trabajo = scope.launch {
            anterior?.join()
            val sr = motor.sampleRate
            val canal = Channel<Pair<Int, FloatArray>>(capacity = 3)
            val productor = launch(sintesis) {
                try {
                    for (i in desde until frases.size) {
                        if (gen != generacion) break
                        val p = params()
                        val t0 = System.nanoTime()
                        val audio = motor.sintetizar(frases[i].texto, p.hablante, p.velocidad, p.pasos, p.idioma) { gen != generacion }
                        val seg = (System.nanoTime() - t0) / 1e9f
                        if (audio.size > sr / 10 && seg > 0) {
                            val x = audio.size.toFloat() / sr / seg
                            Log.i("LocutorNeural", "frase $i: %.2f s de audio en %.2f s → %.1f× tiempo real".format(audio.size.toFloat() / sr, seg, x))
                            alMedir(x)
                        }
                        canal.send(i to audio)
                    }
                } catch (e: Throwable) {
                    if (gen == generacion && e !is kotlinx.coroutines.CancellationException) {
                        Log.e("LocutorNeural", "Fallo de síntesis", e); alFallar("La voz falló: ${e.message}")
                    }
                } finally { canal.close() }
            }
            val minimo = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
            val at = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(minimo * 2, sr * 4 / 5))     // ~200 ms
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track = at
            at.setVolume(vol)
            at.play()
            val marcas = ArrayDeque<Pair<Long, Int>>()
            var escritos = 0L
            fun cabeza() = at.playbackHeadPosition.toLong() and 0xFFFFFFFFL
            val vigia = launch {
                while (isActive) {
                    val h = cabeza()
                    while (true) {
                        val m = synchronized(marcas) { marcas.firstOrNull()?.takeIf { it.first <= h }?.also { marcas.removeFirst() } } ?: break
                        if (gen == generacion) alEmpezar(m.second)
                    }
                    delay(30)
                }
            }
            try {
                for ((i, audio) in canal) {
                    if (gen != generacion) break
                    synchronized(marcas) { marcas.addLast(escritos to i) }
                    escribir(at, audio); escritos += audio.size
                    val silencio = FloatArray(sr * frases[i].pausaMs / 1000)
                    escribir(at, silencio); escritos += silencio.size
                }
                if (gen == generacion) {
                    // En modo stream, stop() deja sonar lo que queda en el búfer. Algunas versiones de Android
                    // ponen la posición a 0 al vaciarse: por eso también hay un límite de tiempo.
                    val pendienteMs = (escritos - cabeza()).coerceAtLeast(0) * 1000 / sr
                    val limite = System.currentTimeMillis() + pendienteMs + 1500
                    at.stop()
                    while (isActive && gen == generacion && cabeza() < escritos && System.currentTimeMillis() < limite) delay(40)
                    delay(60)
                }
            } finally {
                vigia.cancel()
                productor.cancel()
                runCatching { at.pause(); at.flush(); at.release() }
                if (track === at) track = null
            }
            if (gen == generacion) {
                synchronized(marcas) { marcas.forEach { alEmpezar(it.second) }; marcas.clear() }
                alTerminar()
            }
        }
    }

    private suspend fun escribir(at: AudioTrack, datos: FloatArray) {
        var off = 0
        while (off < datos.size) {
            if (!kotlin.coroutines.coroutineContext.isActive) return
            val n = at.write(datos, off, datos.size - off, AudioTrack.WRITE_NON_BLOCKING)
            if (n < 0) return
            off += n
            if (n == 0) delay(15)
        }
    }

    /** Detiene ya: corta la síntesis en curso y vacía el audio pendiente. */
    override fun detener() {
        generacion++
        trabajo?.cancel()
        track?.let { runCatching { it.pause(); it.flush() } }
    }

    override fun volumen(v: Float) { vol = v; track?.setVolume(v) }

    /** Prueba rápida de la voz (texto suelto). */
    suspend fun sintetizarSuelto(texto: String): FloatArray = withContext(sintesis) {
        val p = params(); motor.sintetizar(texto, p.hablante, p.velocidad, p.pasos, p.idioma) { false }
    }

    override fun liberar() {
        detener()
        scope.launch {
            trabajo?.join()
            withContext(sintesis) { motor.liberar() }   // en el mismo hilo: nunca a mitad de una síntesis
            hiloSintesis.shutdown()
        }
    }
}

/** Voz del sistema (Google, Samsung…): la de menor consumo, también sirve sin descargar nada. */
class LocutorSistema(context: Context, private val params: () -> ParamsVoz, private val nombreVoz: () -> String) : Locutor {
    @Volatile private var listo = false
    private var pendiente: (() -> Unit)? = null
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { estado ->
        listo = estado == TextToSpeech.SUCCESS
        pendiente?.invoke(); pendiente = null
    }
    @Volatile private var generacion = 0
    private var frases: List<Enunciado> = emptyList()
    private var siguiente = 0
    private var alEmpezar: (Int) -> Unit = {}
    private var alTerminar: () -> Unit = {}
    private var vol = 1f

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {
                val (g, i) = id.split(':').let { it[0].toInt() to it[1].toInt() }
                if (g == generacion && i >= 0) alEmpezar(i)
            }
            override fun onDone(id: String) {
                val (g, i) = id.split(':').let { it[0].toInt() to it[1].toInt() }
                if (g != generacion || i < 0) return
                if (i >= frases.size - 1) alTerminar() else encolar(g)
            }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String) { onDone(id) }
        })
    }

    fun vocesEspañol(): List<Voice> = runCatching {
        tts.voices.orEmpty().filter { it.locale.language == "es" }
            .sortedWith(compareBy<Voice>({ it.isNetworkConnectionRequired }, { -it.quality }, { it.name }))
    }.getOrDefault(emptyList())

    private fun configurar() {
        val p = params()
        val nombre = nombreVoz()
        val v = if (nombre.isNotEmpty()) runCatching { tts.voices?.firstOrNull { it.name == nombre } }.getOrNull() else null
        if (v != null) tts.voice = v
        else if (tts.voice?.locale?.language != p.idioma.take(2)) tts.setLanguage(Locale.forLanguageTag(p.idioma.ifEmpty { "es" }))
        tts.setSpeechRate(p.velocidad)
        tts.setPitch(p.tono)
    }

    override fun reproducir(frases: List<Enunciado>, desde: Int, alEmpezar: (Int) -> Unit, alTerminar: () -> Unit, alFallar: (String) -> Unit) {
        val arrancar = {
            if (!listo) alFallar("No hay ningún motor de voz del sistema. Instala «Speech Services by Google» o descarga una voz neuronal.")
            else {
                tts.stop()
                val g = ++generacion
                this.frases = frases; this.alEmpezar = alEmpezar; this.alTerminar = alTerminar
                siguiente = desde
                configurar()
                if (desde >= frases.size) alTerminar() else repeat(6) { encolar(g) }
            }
        }
        if (listo) arrancar() else pendiente = arrancar
    }

    @Synchronized
    private fun encolar(g: Int) {
        if (g != generacion || siguiente >= frases.size) return
        val i = siguiente++
        val e = frases[i]
        val b = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, vol) }
        tts.speak(e.texto, TextToSpeech.QUEUE_ADD, b, "$g:$i")
        if (e.pausaMs > 0) tts.playSilentUtterance(e.pausaMs.toLong(), TextToSpeech.QUEUE_ADD, "$g:-1")
    }

    override fun detener() { generacion++; pendiente = null; tts.stop() }
    override fun volumen(v: Float) { vol = v }
    override fun liberar() { detener(); tts.shutdown() }

    fun probar(texto: String) {
        val f: () -> Unit = { configurar(); tts.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "${++generacion}:-1") }
        if (listo) f() else pendiente = f
    }
}
