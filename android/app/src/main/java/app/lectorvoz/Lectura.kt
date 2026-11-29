package app.lectorvoz

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.core.content.ContextCompat
import app.lectorvoz.libro.Capitulo
import app.lectorvoz.libro.LibroMeta
import app.lectorvoz.libro.Posicion
import app.lectorvoz.texto.NormalizadorES
import app.lectorvoz.texto.Segmentador
import app.lectorvoz.texto.Tramo
import app.lectorvoz.voz.TipoVoz
import app.lectorvoz.voz.CatalogoVoces
import app.lectorvoz.voz.Enunciado
import app.lectorvoz.voz.Locutor
import app.lectorvoz.voz.LocutorNeural
import app.lectorvoz.voz.LocutorSistema
import app.lectorvoz.voz.MotorNeural
import app.lectorvoz.voz.ParamsVoz
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Frase de la pantalla: párrafo, rango de caracteres (para resaltar) y texto preparado para la voz. */
data class Frase(val parrafo: Int, val inicio: Int, val fin: Int, val voz: String)

data class EstadoLectura(
    val libro: LibroMeta? = null,
    val capitulo: Int = 0,
    val datos: Capitulo? = null,
    val frases: List<Frase> = emptyList(),
    val actual: Int = 0,
    val reproduciendo: Boolean = false,
    val preparandoVoz: Boolean = false,
    val aviso: String? = null,
    /** Hora (ms) a la que se detendrá la lectura; 0 = sin temporizador. */
    val finTemporizador: Long = 0L,
    val pararAlFinalDelCapitulo: Boolean = false,
) {
    val fraseActual: Frase? get() = frases.getOrNull(actual)
    /** Progreso del libro contando hasta el final de la frase que se lee. */
    val progresoLibro: Float get() {
        val f = fraseActual ?: return libro?.progreso(Posicion(capitulo), 0) ?: 0f
        val antes = datos?.parrafos?.take(f.parrafo)?.sumOf { it.texto.length } ?: 0
        return libro?.progreso(Posicion(capitulo), antes + f.fin) ?: 0f
    }
}

/**
 * Controlador único de la lectura en voz alta: libro abierto, capítulo, frase actual, voz,
 * foco de audio y temporizador. La interfaz, la notificación y los auriculares lo usan por igual.
 */
class Lectura(private val app: LectorApp) {
    private companion object { const val CORTA = 40 }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _estado = MutableStateFlow(EstadoLectura())
    val estado: StateFlow<EstadoLectura> = _estado
    /** Cuántas veces más rápido que el tiempo real genera la voz neuronal (medido en el teléfono). */
    private val _rendimiento = MutableStateFlow(0f)
    val rendimiento: StateFlow<Float> = _rendimiento

    private var locutor: Locutor? = null
    private var claveLocutor = ""
    private var temporizador: Job? = null
    private var reanudarAlRecuperarFoco = false
    private var ultimaConfig = app.ajustes.config.value
    private var reinicio: Job? = null

    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val peticionFoco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setWillPauseWhenDucked(false)
        .setOnAudioFocusChangeListener { cambio ->
            scope.launch {
                when (cambio) {
                    AudioManager.AUDIOFOCUS_LOSS -> { reanudarAlRecuperarFoco = false; pausar() }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (_estado.value.reproduciendo) { pausar(); reanudarAlRecuperarFoco = true }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> locutor?.volumen(0.3f)
                    AudioManager.AUDIOFOCUS_GAIN -> {
                        locutor?.volumen(1f)
                        if (reanudarAlRecuperarFoco) { reanudarAlRecuperarFoco = false; reproducir() }
                    }
                }
            }
        }.build()

    init {
        scope.launch {
            app.ajustes.config.collect { c ->
                val antes = ultimaConfig
                ultimaConfig = c
                if ((c.motor != antes.motor || c.hilos != antes.hilos) && "${c.motor}|${c.hilos}" != claveLocutor) soltarLocutor()
                if (c.normalizarTexto != antes.normalizarTexto || ((c.motor == "sistema") != (antes.motor == "sistema"))) reconstruirFrases()
                val cambioVoz = c.motor != antes.motor || c.hilos != antes.hilos || c.velocidad != antes.velocidad ||
                    c.tono != antes.tono || c.hablante != antes.hablante ||
                    c.vozSistema != antes.vozSistema || c.pausaFrase != antes.pausaFrase || c.pausaParrafo != antes.pausaParrafo
                if (cambioVoz && _estado.value.reproduciendo) {
                    // Al mover un deslizador llegan muchos cambios seguidos: se reinicia una sola vez.
                    reinicio?.cancel()
                    reinicio = scope.launch { delay(350); if (_estado.value.reproduciendo) arrancar() }
                }
            }
        }
    }

    // ───────────────────────── Libro y capítulos ─────────────────────────

    fun abrir(id: String) {
        if (_estado.value.libro?.id == id) return
        pausar()
        val meta = app.biblioteca.meta(id) ?: return
        _estado.value = EstadoLectura(libro = meta)
        scope.launch {
            cargar(meta.posicion.capitulo, meta.posicion.parrafo, meta.posicion.caracter)
            prepararLocutor()
        }
    }

    fun cerrar() {
        pausar()
        _estado.value = EstadoLectura()
    }

    private suspend fun cargar(capitulo: Int, parrafo: Int, caracter: Int) {
        val libro = _estado.value.libro ?: return
        val n = capitulo.coerceIn(0, (libro.titulosCapitulos.size - 1).coerceAtLeast(0))
        val datos = withContext(Dispatchers.IO) { app.biblioteca.capitulo(libro.id, n) }
        val frases = withContext(Dispatchers.Default) { construirFrases(datos, libro.idioma) }
        val actual = frases.indexOfFirst { it.parrafo > parrafo || (it.parrafo == parrafo && it.fin > caracter) }.coerceAtLeast(0)
        _estado.update { it.copy(capitulo = n, datos = datos, frases = frases, actual = actual) }
    }

    private fun construirFrases(c: Capitulo, idioma: String): List<Frase> {
        val normalizar = app.ajustes.config.value.normalizarTexto && (idioma.isEmpty() || idioma.startsWith("es"))
        // Con voz neuronal, las frases muy cortas («Ya es tarde.») se unen a la siguiente: cada llamada al
        // modelo tiene un coste fijo y además la entonación sale mejor con algo más de contexto.
        val unirCortas = app.ajustes.config.value.motor != "sistema"
        val salida = ArrayList<Frase>()
        c.parrafos.forEachIndexed { pi, p ->
            val tramos = Segmentador.dividir(p.texto).let { if (unirCortas) unirTramosCortos(it) else it }
            for (t in tramos) {
                val crudo = p.texto.substring(t.inicio, t.fin)
                val voz = if (normalizar) NormalizadorES.normalizar(crudo) else crudo
                if (voz.any { it.isLetterOrDigit() }) salida += Frase(pi, t.inicio, t.fin, voz)
            }
        }
        return salida
    }

    private fun unirTramosCortos(t: List<Tramo>): List<Tramo> {
        val salida = ArrayList<Tramo>()
        for (x in t) {
            val u = salida.lastOrNull()
            if (u != null && (u.fin - u.inicio < CORTA || x.fin - x.inicio < CORTA) && x.fin - u.inicio <= Segmentador.MAX)
                salida[salida.size - 1] = Tramo(u.inicio, x.fin)
            else salida += x
        }
        return salida
    }

    private fun reconstruirFrases() {
        val e = _estado.value
        val libro = e.libro ?: return
        val datos = e.datos ?: return
        val f = e.fraseActual
        scope.launch {
            val frases = withContext(Dispatchers.Default) { construirFrases(datos, libro.idioma) }
            val actual = if (f == null) 0 else frases.indexOfFirst { it.parrafo > f.parrafo || (it.parrafo == f.parrafo && it.fin > f.inicio) }.coerceAtLeast(0)
            _estado.update { it.copy(frases = frases, actual = actual) }
            if (_estado.value.reproduciendo) arrancar()
        }
    }

    fun irACapitulo(n: Int) {
        val libro = _estado.value.libro ?: return
        if (n !in libro.titulosCapitulos.indices) return
        val seguia = _estado.value.reproduciendo
        locutor?.detener()
        scope.launch {
            cargar(n, 0, 0)
            guardarPosicion()
            if (seguia) arrancar()
        }
    }

    fun capituloSiguiente() = irACapitulo(_estado.value.capitulo + 1)
    fun capituloAnterior() = irACapitulo(_estado.value.capitulo - 1)

    /** Mueve la lectura [delta] frases (negativo = atrás). Cambia de capítulo si hace falta. */
    fun saltarFrases(delta: Int) {
        val e = _estado.value
        val destino = e.actual + delta
        when {
            destino < 0 && e.capitulo > 0 -> {
                val seguia = e.reproduciendo
                locutor?.detener()
                scope.launch {
                    cargar(e.capitulo - 1, Int.MAX_VALUE, 0)
                    _estado.update { it.copy(actual = (it.frases.size - 1).coerceAtLeast(0)) }
                    guardarPosicion(); if (seguia) arrancar()
                }
            }
            destino >= e.frases.size -> capituloSiguiente()
            else -> irAFrase(destino.coerceAtLeast(0))
        }
    }

    fun irAFrase(i: Int) {
        val e = _estado.value
        if (i !in e.frases.indices) return
        _estado.update { it.copy(actual = i) }
        guardarPosicion()
        if (e.reproduciendo) arrancar()
    }

    /** Empieza a leer en voz alta desde el párrafo tocado. */
    fun leerDesdeParrafo(p: Int) {
        val i = _estado.value.frases.indexOfFirst { it.parrafo >= p }
        if (i < 0) return
        _estado.update { it.copy(actual = i) }
        guardarPosicion()
        reproducir()
    }

    private fun guardarPosicion() {
        val e = _estado.value
        val libro = e.libro ?: return
        val f = e.fraseActual
        val pos = Posicion(e.capitulo, f?.parrafo ?: 0, f?.inicio ?: 0)
        scope.launch(Dispatchers.IO) { app.biblioteca.guardarPosicion(libro.id, pos) }
    }

    // ───────────────────────── Reproducción ─────────────────────────

    fun alternar() = if (_estado.value.reproduciendo) pausar() else reproducir()

    fun reproducir() {
        if (_estado.value.reproduciendo) return
        if (_estado.value.libro == null) return
        if (_estado.value.frases.isEmpty()) {   // el capítulo aún se está cargando: se empieza en cuanto esté
            scope.launch { delay(300); if (_estado.value.frases.isNotEmpty()) reproducir() }
            return
        }
        if (audio.requestAudioFocus(peticionFoco) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            _estado.update { it.copy(aviso = "Otra aplicación está usando el audio.") }
            return
        }
        _estado.update { it.copy(reproduciendo = true, aviso = null) }
        if (!LecturaService.activo) runCatching { ContextCompat.startForegroundService(app, Intent(app, LecturaService::class.java)) }
        arrancar()
    }

    fun pausar() {
        reinicio?.cancel()
        locutor?.detener()
        if (_estado.value.reproduciendo) {
            _estado.update { it.copy(reproduciendo = false) }
            audio.abandonAudioFocusRequest(peticionFoco)
            guardarPosicion()
        }
    }

    /** (Re)inicia la voz en la frase actual con la configuración vigente. */
    private fun arrancar() {
        scope.launch {
            val loc = prepararLocutor() ?: run { pausar(); return@launch }
            val e = _estado.value
            if (!e.reproduciendo) return@launch
            val c = app.ajustes.config.value
            val enunciados = e.frases.mapIndexed { i, f ->
                val sig = e.frases.getOrNull(i + 1)
                val titulo = e.datos?.parrafos?.getOrNull(f.parrafo)?.titulo == true
                val pausa = when {
                    sig == null -> 900
                    sig.parrafo != f.parrafo -> if (titulo) maxOf(650, c.pausaParrafo) else c.pausaParrafo
                    else -> c.pausaFrase
                }
                Enunciado(f.voz, pausa)
            }
            loc.reproducir(enunciados, e.actual,
                alEmpezar = { i -> scope.launch { if (_estado.value.reproduciendo) { _estado.update { it.copy(actual = i) }; guardarPosicion() } } },
                alTerminar = { scope.launch { finDeCapitulo() } },
                alFallar = { msg -> scope.launch { _estado.update { it.copy(aviso = msg) }; pausar() } },
            )
        }
    }

    private suspend fun finDeCapitulo() {
        val e = _estado.value
        if (!e.reproduciendo) return
        if (e.pararAlFinalDelCapitulo) {
            _estado.update { it.copy(pararAlFinalDelCapitulo = false) }
            pausar(); return
        }
        val libro = e.libro ?: return
        if (e.capitulo + 1 < libro.titulosCapitulos.size) {
            cargar(e.capitulo + 1, 0, 0)
            guardarPosicion()
            arrancar()
        } else {
            pausar()
            _estado.update { it.copy(aviso = "Has llegado al final del libro.") }
        }
    }

    private fun paramsVoz(): ParamsVoz {
        val c = app.ajustes.config.value
        val idioma = _estado.value.libro?.idioma?.take(2)?.lowercase()?.ifEmpty { null } ?: "es"
        return ParamsVoz(c.velocidad, c.tono, c.hablante, c.pasos, idioma)
    }

    /** Devuelve el locutor de la voz elegida, cargando el modelo si hace falta (1–3 s la primera vez). */
    private val cargaLocutor = Mutex()

    suspend fun prepararLocutor(): Locutor? = cargaLocutor.withLock { prepararLocutorSinBloqueo() }

    private suspend fun prepararLocutorSinBloqueo(): Locutor? {
        val c = app.ajustes.config.value
        val clave = "${c.motor}|${c.hilos}"
        locutor?.let { if (clave == claveLocutor) return it }
        soltarLocutor()
        val voz = CatalogoVoces.porId(c.motor)
        if (voz == null || !app.voces.instalada(voz.id)) {
            if (c.motor != "sistema") app.ajustes.cambiar { it.copy(motor = "sistema") }
            val l = LocutorSistema(app, ::paramsVoz) { app.ajustes.config.value.vozSistema }
            locutor = l; claveLocutor = "sistema|${c.hilos}"
            return l
        }
        _estado.update { it.copy(preparandoVoz = true) }
        return try {
            val motor = withContext(Dispatchers.IO) { MotorNeural(app, voz, app.voces.dir(voz.id), c.hilos) }
            _rendimiento.value = 0f
            // Calentamiento: la primera inferencia de ONNX Runtime siempre es lenta; mejor pagarla ahora.
            withContext(Dispatchers.IO) { runCatching { motor.sintetizar("Hola.", 0, 1f, 2, "es") { false } } }
            medidas = 0
            LocutorNeural(motor, ::paramsVoz, ::alMedir).also { locutor = it; claveLocutor = clave }
        } catch (e: Throwable) {
            _estado.update { it.copy(aviso = "No se pudo cargar la voz ${voz.nombre}: ${e.message}. Se usará la voz del sistema.") }
            app.ajustes.cambiar { it.copy(motor = "sistema") }
            null
        } finally {
            _estado.update { it.copy(preparandoVoz = false) }
        }
    }

    private var medidas = 0

    /** Rendimiento medido frase a frase. Si Supertonic no da abasto, baja la calidad para que no haya silencios. */
    private fun alMedir(x: Float) {
        val r = if (_rendimiento.value == 0f) x else _rendimiento.value * 0.7f + x * 0.3f
        _rendimiento.value = r
        medidas++
        val c = app.ajustes.config.value
        if (medidas >= 4 && r < 1.2f && c.pasos > 3 && CatalogoVoces.porId(c.motor)?.tipo == TipoVoz.SUPERTONIC) {
            medidas = 0
            scope.launch {
                app.ajustes.cambiar { it.copy(pasos = it.pasos - 1) }
                _estado.update { it.copy(aviso = "El teléfono iba justo: calidad de voz bajada a ${c.pasos - 1} pasos para que no haya pausas.") }
            }
        }
    }

    private fun soltarLocutor() {
        locutor?.liberar()
        locutor = null
        claveLocutor = ""
    }

    /** Resultado de la prueba de velocidad: cuántas veces más rápido que el habla genera la voz. */
    data class Medicion(val veces: Float, val peorFrase: Float, val voz: String, val pasos: Int?, val hilos: Int)

    private val _medicion = MutableStateFlow<Medicion?>(null)
    val medicion: StateFlow<Medicion?> = _medicion
    private val _midiendo = MutableStateFlow(false)
    val midiendo: StateFlow<Boolean> = _midiendo

    /**
     * Prueba de rendimiento reproducible: sintetiza frases fijas (cortas y largas, como en una novela) con la voz,
     * la calidad y los hilos actuales. Sirve para comprobar en el propio teléfono (p. ej. el OnePlus 8) si la
     * voz da abasto. Devuelve el total (audio/tiempo) y la peor frase.
     */
    fun medirRendimiento() {
        if (_midiendo.value) return
        pausar()
        _midiendo.value = true
        scope.launch {
            try {
                val l = prepararLocutor() as? LocutorNeural ?: run { _medicion.value = null; return@launch }
                val frases = listOf(
                    "Muchos años después, frente al pelotón de fusilamiento, el coronel Aureliano Buendía había de recordar aquella tarde remota en que su padre lo llevó a conocer el hielo.",
                    "¿Vienes?, preguntó Úrsula. Ya es tarde.",
                    "Macondo era entonces una aldea de veinte casas de barro y cañabrava construidas a la orilla de un río de aguas diáfanas que se precipitaban por un lecho de piedras pulidas.",
                    "No, dijo él.",
                    "El mundo era tan reciente, que muchas cosas carecían de nombre, y para mencionarlas había que señalarlas con el dedo.",
                )
                var audio = 0f; var tiempo = 0f; var peor = Float.MAX_VALUE
                val sr = l.motor.sampleRate
                for ((n, f) in frases.withIndex()) {
                    val t0 = System.nanoTime()
                    val a = l.sintetizarSuelto(NormalizadorES.normalizar(f))
                    // En la versión de depuración se guarda el audio para revisarlo desde el PC (adb pull).
                    if (BuildConfig.DEBUG) withContext(Dispatchers.IO) {
                        guardarWav(java.io.File(app.cacheDir, "prueba-$n.wav"), a, l.motor.sampleRate)
                    }
                    val t = (System.nanoTime() - t0) / 1e9f
                    val seg = a.size.toFloat() / sr
                    audio += seg; tiempo += t
                    if (t > 0) peor = minOf(peor, seg / t)
                }
                val c = app.ajustes.config.value
                val voz = l.motor.voz
                _medicion.value = Medicion(audio / tiempo, peor, voz.nombre,
                    if (voz.tipo == TipoVoz.SUPERTONIC) c.pasos else null, c.hilos)
                android.util.Log.i("Rendimiento", "${voz.nombre} pasos=${c.pasos} hilos=${c.hilos}: total %.2f×, peor frase %.2f× (${android.os.Build.MODEL})".format(audio / tiempo, peor))
            } finally {
                _midiendo.value = false
            }
        }
    }

    private fun guardarWav(f: java.io.File, a: FloatArray, sr: Int) {
        val b = java.nio.ByteBuffer.allocate(44 + a.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + a.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(sr).putInt(sr * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(a.size * 2)
        for (x in a) b.putShort((x.coerceIn(-1f, 1f) * 32767).toInt().toShort())
        f.writeBytes(b.array())
    }

    /** Lee una frase de muestra con la voz elegida (pantalla de voces). */
    fun probarVoz(texto: String) {
        pausar()
        scope.launch {
            when (val l = prepararLocutor()) {
                is LocutorSistema -> l.probar(texto)
                is LocutorNeural -> {
                    if (audio.requestAudioFocus(peticionFoco) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return@launch
                    l.reproducir(listOf(Enunciado(texto, 0)), 0, {}, { audio.abandonAudioFocusRequest(peticionFoco) },
                        { msg -> _estado.update { it.copy(aviso = msg) } })
                }
                else -> {}
            }
        }
    }

    fun vocesSistema() = (locutor as? LocutorSistema)?.vocesEspañol().orEmpty()

    fun borrarAviso() = _estado.update { it.copy(aviso = null) }

    // ───────────────────────── Temporizador ─────────────────────────

    /** [minutos] > 0: parar tras ese tiempo; 0: quitar; -1: parar al acabar el capítulo. */
    fun temporizador(minutos: Int) {
        temporizador?.cancel()
        when {
            minutos > 0 -> {
                val fin = System.currentTimeMillis() + minutos * 60_000L
                _estado.update { it.copy(finTemporizador = fin, pararAlFinalDelCapitulo = false) }
                temporizador = scope.launch {
                    delay(minutos * 60_000L)
                    _estado.update { it.copy(finTemporizador = 0L) }
                    pausar()
                }
            }
            minutos < 0 -> _estado.update { it.copy(finTemporizador = 0L, pararAlFinalDelCapitulo = true) }
            else -> _estado.update { it.copy(finTemporizador = 0L, pararAlFinalDelCapitulo = false) }
        }
    }
}
