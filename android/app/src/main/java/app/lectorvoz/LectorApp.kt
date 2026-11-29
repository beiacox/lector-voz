package app.lectorvoz

import android.app.Application
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import app.lectorvoz.formatos.Importador
import app.lectorvoz.libro.Biblioteca
import app.lectorvoz.voz.GestorVoces
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class LectorApp : Application() {
    lateinit var ajustes: Ajustes; private set
    lateinit var biblioteca: Biblioteca; private set
    lateinit var voces: GestorVoces; private set
    lateinit var importador: Importador; private set
    lateinit var lectura: Lectura; private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(this)
        ajustes = Ajustes(this)
        biblioteca = Biblioteca(this)
        voces = GestorVoces(this)
        importador = Importador(this, biblioteca)
        lectura = Lectura(this)
    }

    /** Importación en curso (vive en la app para sobrevivir a giros de pantalla). */
    data class Importacion(val progreso: Float = 0f, val error: String? = null, val listo: String? = null)
    private val _importacion = MutableStateFlow<Importacion?>(null)
    val importacion: StateFlow<Importacion?> = _importacion
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun importar(uri: Uri) {
        if (_importacion.value?.let { it.error == null && it.listo == null } == true) return
        _importacion.value = Importacion()
        scope.launch {
            _importacion.value = try {
                val meta = importador.importar(uri) { p -> _importacion.value = Importacion(p) }
                Importacion(1f, listo = meta.id)
            } catch (e: app.lectorvoz.libro.ErrorDeLibro) {
                Importacion(error = e.message)
            } catch (e: OutOfMemoryError) {
                Importacion(error = "El archivo es demasiado grande para la memoria del teléfono.")
            } catch (e: Throwable) {
                android.util.Log.e("Importar", "Error", e)
                Importacion(error = "No se pudo leer el archivo (${e.javaClass.simpleName}: ${e.message}).")
            }
        }
    }

    fun olvidarImportacion() { _importacion.value = null }
}
