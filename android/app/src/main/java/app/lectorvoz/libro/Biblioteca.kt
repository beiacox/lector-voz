package app.lectorvoz.libro

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Libros importados. Cada libro vive en `files/libros/<id>/`:
 *  - `libro.json`   ficha y posición de lectura
 *  - `c<n>.txt`     un capítulo: un párrafo por línea («#\t» delante = encabezado)
 *  - `portada.img`  portada (opcional)
 * El texto ya viene extraído, así que abrir un libro de 1000 páginas es instantáneo.
 */
class Biblioteca(context: Context) {
    private val raiz = File(context.filesDir, "libros").apply { mkdirs() }
    private val _libros = MutableStateFlow<List<LibroMeta>>(emptyList())
    val libros: StateFlow<List<LibroMeta>> = _libros

    init { recargar() }

    fun recargar() {
        _libros.value = (raiz.listFiles() ?: emptyArray())
            .mapNotNull { dir -> runCatching { leerMeta(File(dir, "libro.json")) }.getOrNull() }
            .sortedByDescending { maxOf(it.ultimaLectura, it.añadido) }
    }

    fun existe(id: String) = File(raiz, "$id/libro.json").exists()

    fun guardar(id: String, libro: LibroImportado): LibroMeta {
        val dir = File(raiz, id)
        dir.deleteRecursively()
        dir.mkdirs()
        libro.capitulos.forEachIndexed { i, c ->
            File(dir, "c$i.txt").bufferedWriter().use { w ->
                for (p in c.parrafos) {
                    if (p.titulo) w.write("#\t")
                    w.write(p.texto.replace('\n', ' '))
                    w.write("\n")
                }
            }
        }
        libro.portada?.let { File(dir, "portada.img").writeBytes(it) }
        val ahora = System.currentTimeMillis()
        val meta = LibroMeta(
            id = id, titulo = libro.titulo, autor = libro.autor, idioma = libro.idioma,
            formato = libro.formato,
            titulosCapitulos = libro.capitulos.map { it.titulo },
            caracteresCapitulos = libro.capitulos.map { it.caracteres },
            tienePortada = libro.portada != null,
            añadido = ahora, ultimaLectura = 0L, posicion = Posicion(),
        )
        escribirMeta(meta)
        recargar()
        return meta
    }

    fun capitulo(id: String, n: Int): Capitulo {
        val meta = meta(id) ?: return Capitulo("", emptyList())
        val f = File(raiz, "$id/c$n.txt")
        val parrafos = if (f.exists()) f.readLines().filter { it.isNotBlank() }.map {
            if (it.startsWith("#\t")) Parrafo(it.substring(2), true) else Parrafo(it)
        } else emptyList()
        return Capitulo(meta.titulosCapitulos.getOrElse(n) { "" }, parrafos)
    }

    fun portada(id: String): File? = File(raiz, "$id/portada.img").takeIf { it.exists() }

    fun meta(id: String): LibroMeta? = _libros.value.firstOrNull { it.id == id }
        ?: runCatching { leerMeta(File(raiz, "$id/libro.json")) }.getOrNull()

    fun guardarPosicion(id: String, p: Posicion) {
        val m = meta(id) ?: return
        val nuevo = m.copy(posicion = p, ultimaLectura = System.currentTimeMillis())
        escribirMeta(nuevo)
        _libros.value = (_libros.value.filter { it.id != id } + nuevo)
            .sortedByDescending { maxOf(it.ultimaLectura, it.añadido) }
    }

    fun eliminar(id: String) {
        File(raiz, id).deleteRecursively()
        recargar()
    }

    private fun escribirMeta(m: LibroMeta) {
        val o = JSONObject()
            .put("id", m.id).put("titulo", m.titulo).put("autor", m.autor)
            .put("idioma", m.idioma).put("formato", m.formato)
            .put("capitulos", JSONArray(m.titulosCapitulos))
            .put("caracteres", JSONArray(m.caracteresCapitulos))
            .put("portada", m.tienePortada)
            .put("añadido", m.añadido).put("ultimaLectura", m.ultimaLectura)
            .put("pos", JSONObject().put("c", m.posicion.capitulo).put("p", m.posicion.parrafo).put("ch", m.posicion.caracter))
        val f = File(raiz, "${m.id}/libro.json")
        val tmp = File(f.parentFile, "libro.json.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(f)
    }

    private fun leerMeta(f: File): LibroMeta {
        val o = JSONObject(f.readText())
        val caps = o.getJSONArray("capitulos")
        val chars = o.getJSONArray("caracteres")
        val pos = o.optJSONObject("pos")
        return LibroMeta(
            id = o.getString("id"), titulo = o.getString("titulo"), autor = o.optString("autor"),
            idioma = o.optString("idioma"), formato = o.optString("formato"),
            titulosCapitulos = List(caps.length()) { caps.getString(it) },
            caracteresCapitulos = List(chars.length()) { chars.getInt(it) },
            tienePortada = o.optBoolean("portada"),
            añadido = o.optLong("añadido"), ultimaLectura = o.optLong("ultimaLectura"),
            posicion = Posicion(pos?.optInt("c") ?: 0, pos?.optInt("p") ?: 0, pos?.optInt("ch") ?: 0),
        )
    }
}
