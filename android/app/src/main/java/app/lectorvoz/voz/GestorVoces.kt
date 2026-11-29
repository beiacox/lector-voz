package app.lectorvoz.voz

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/** Descarga, descomprime y borra las voces neuronales. Se guardan en `files/voces/<id>/`. */
class GestorVoces(context: Context) {
    private val raiz = File(context.filesDir, "voces").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Progreso de las descargas en curso (0–1). */
    private val _descargas = MutableStateFlow<Map<String, Float>>(emptyMap())
    val descargas: StateFlow<Map<String, Float>> = _descargas
    private val _instaladas = MutableStateFlow(leerInstaladas())
    val instaladas: StateFlow<Set<String>> = _instaladas
    private val _errores = MutableStateFlow<Map<String, String>>(emptyMap())
    val errores: StateFlow<Map<String, String>> = _errores
    private val trabajos = HashMap<String, Job>()

    fun dir(id: String) = File(raiz, id)
    fun instalada(id: String) = File(raiz, "$id/.lista").exists()
    private fun leerInstaladas() = CatalogoVoces.TODAS.map { it.id }.filter(::instalada).toSet()

    fun descargar(voz: VozDescargable) {
        if (trabajos[voz.id]?.isActive == true) return
        _errores.value = _errores.value - voz.id
        _descargas.value = _descargas.value + (voz.id to 0f)
        trabajos[voz.id] = scope.launch {
            val destino = dir(voz.id)
            val temporal = File(raiz, "${voz.id}.parcial")
            try {
                temporal.deleteRecursively(); temporal.mkdirs()
                descargarYExtraer(voz, temporal)
                destino.deleteRecursively()
                if (!temporal.renameTo(destino)) throw IllegalStateException("No se pudo guardar la voz")
                File(destino, ".lista").writeText(voz.archivo)
                _instaladas.value = leerInstaladas()
            } catch (e: Throwable) {
                temporal.deleteRecursively()
                if (e !is kotlinx.coroutines.CancellationException)
                    _errores.value = _errores.value + (voz.id to "No se pudo descargar: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _descargas.value = _descargas.value - voz.id
                trabajos.remove(voz.id)
            }
        }
    }

    fun cancelar(id: String) { trabajos[id]?.cancel() }

    fun eliminar(id: String) {
        dir(id).deleteRecursively()
        _instaladas.value = leerInstaladas()
    }

    private suspend fun descargarYExtraer(voz: VozDescargable, destino: File) {
        var url = URL(voz.url)
        var con: HttpURLConnection
        var saltos = 0
        while (true) {   // GitHub redirige a otro dominio: se sigue a mano
            con = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000; readTimeout = 60_000; instanceFollowRedirects = false
                setRequestProperty("User-Agent", "LectorVoz-Android")
            }
            val code = con.responseCode
            if (code in 300..399 && saltos++ < 6) { url = URL(url, con.getHeaderField("Location")); con.disconnect(); continue }
            if (code != 200) throw IllegalStateException("HTTP $code")
            break
        }
        val total = con.contentLengthLong.takeIf { it > 0 } ?: (voz.megas * 1_000_000L)
        val ctx = coroutineContext
        var leidos = 0L
        var ultimo = 0f
        val contador = object : FilterInputStream(con.inputStream.buffered(1 shl 16)) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                ctx.ensureActive()
                val n = super.read(b, off, len)
                if (n > 0) {
                    leidos += n
                    val p = (leidos.toFloat() / total).coerceAtMost(0.99f)
                    if (p - ultimo > 0.005f) { ultimo = p; _descargas.value = _descargas.value + (voz.id to p) }
                }
                return n
            }
        }
        contador.use { entrada ->
            TarArchiveInputStream(BZip2CompressorInputStream(entrada)).use { tar ->
                while (true) {
                    val e = tar.nextEntry ?: break
                    // Carpeta raíz del archivo fuera; espeak-ng-data y ejemplos de audio no hacen falta.
                    val rel = e.name.substringAfter('/', "")
                    if (e.isDirectory || rel.isEmpty() || rel.startsWith("espeak-ng-data") || rel.startsWith("test_wavs")) continue
                    if (rel.contains("..")) continue
                    val f = File(destino, rel)
                    f.parentFile?.mkdirs()
                    f.outputStream().buffered(1 shl 16).use { copiar(tar, it) }
                }
            }
        }
        con.disconnect()
    }

    private fun copiar(i: InputStream, o: java.io.OutputStream) {
        val b = ByteArray(1 shl 16)
        while (true) { val n = i.read(b); if (n <= 0) break; o.write(b, 0, n) }
    }

    fun espacioUsadoMb(): Int = (raiz.walkTopDown().filter { it.isFile }.sumOf { it.length() } / 1_000_000).toInt()
}
