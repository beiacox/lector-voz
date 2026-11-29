package app.lectorvoz

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class Tema(val etiqueta: String) { SISTEMA("Como el sistema"), CLARO("Claro"), SEPIA("Sepia"), OSCURO("Oscuro"), CONTRASTE("Alto contraste") }
enum class Fuente(val etiqueta: String) { SERIF("Con remates (serif)"), SANS("Sin remates"), MONO("Monoespaciada") }

data class Config(
    /** "sistema" o el id de una voz descargada (ver CatalogoVoces). */
    val motor: String = "sistema",
    val vozSistema: String = "",
    val hablante: Int = 0,
    val velocidad: Float = 1f,
    val tono: Float = 1f,
    val pasos: Int = 4,
    val hilos: Int = 4,
    val pausaFrase: Int = 120,
    val pausaParrafo: Int = 380,
    val tema: Tema = Tema.SISTEMA,
    val fuente: Fuente = Fuente.SERIF,
    val tamañoLetra: Float = 20f,
    val interlineado: Float = 1.5f,
    val seguirLectura: Boolean = true,
    val pantallaEncendida: Boolean = false,
    val normalizarTexto: Boolean = true,
    val bienvenidaVista: Boolean = false,
)

/** Preferencias guardadas en SharedPreferences y expuestas como StateFlow. */
class Ajustes(context: Context) {
    private val prefs = context.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(leer())
    val config: StateFlow<Config> = _config

    fun cambiar(f: (Config) -> Config) {
        val n = f(_config.value)
        if (n == _config.value) return
        _config.value = n
        guardar(n)
    }

    private fun leer(): Config {
        val d = Config()
        return Config(
            motor = prefs.getString("motor", d.motor) ?: d.motor,
            vozSistema = prefs.getString("vozSistema", d.vozSistema) ?: "",
            hablante = prefs.getInt("hablante", d.hablante),
            velocidad = prefs.getFloat("velocidad", d.velocidad),
            tono = prefs.getFloat("tono", d.tono),
            pasos = prefs.getInt("pasos", d.pasos),
            hilos = prefs.getInt("hilos", d.hilos),
            pausaFrase = prefs.getInt("pausaFrase", d.pausaFrase),
            pausaParrafo = prefs.getInt("pausaParrafo", d.pausaParrafo),
            tema = runCatching { Tema.valueOf(prefs.getString("tema", d.tema.name)!!) }.getOrDefault(d.tema),
            fuente = runCatching { Fuente.valueOf(prefs.getString("fuente", d.fuente.name)!!) }.getOrDefault(d.fuente),
            tamañoLetra = prefs.getFloat("tamañoLetra", d.tamañoLetra),
            interlineado = prefs.getFloat("interlineado", d.interlineado),
            seguirLectura = prefs.getBoolean("seguirLectura", d.seguirLectura),
            pantallaEncendida = prefs.getBoolean("pantallaEncendida", d.pantallaEncendida),
            normalizarTexto = prefs.getBoolean("normalizarTexto", d.normalizarTexto),
            bienvenidaVista = prefs.getBoolean("bienvenidaVista", d.bienvenidaVista),
        )
    }

    private fun guardar(c: Config) {
        prefs.edit()
            .putString("motor", c.motor).putString("vozSistema", c.vozSistema).putInt("hablante", c.hablante)
            .putFloat("velocidad", c.velocidad).putFloat("tono", c.tono).putInt("pasos", c.pasos).putInt("hilos", c.hilos)
            .putInt("pausaFrase", c.pausaFrase).putInt("pausaParrafo", c.pausaParrafo)
            .putString("tema", c.tema.name).putString("fuente", c.fuente.name)
            .putFloat("tamañoLetra", c.tamañoLetra).putFloat("interlineado", c.interlineado)
            .putBoolean("seguirLectura", c.seguirLectura).putBoolean("pantallaEncendida", c.pantallaEncendida)
            .putBoolean("normalizarTexto", c.normalizarTexto).putBoolean("bienvenidaVista", c.bienvenidaVista)
            .apply()
    }
}
