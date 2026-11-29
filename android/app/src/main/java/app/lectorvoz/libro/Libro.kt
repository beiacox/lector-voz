package app.lectorvoz.libro

/** Un párrafo del texto. [titulo] marca los encabezados (se muestran más grandes y se leen con pausa). */
data class Parrafo(val texto: String, val titulo: Boolean = false)

data class Capitulo(val titulo: String, val parrafos: List<Parrafo>) {
    val caracteres: Int get() = parrafos.sumOf { it.texto.length }
}

/** Resultado de leer un archivo, antes de guardarlo en la biblioteca. */
class LibroImportado(
    val titulo: String,
    val autor: String,
    val idioma: String,
    val formato: String,
    val capitulos: List<Capitulo>,
    val portada: ByteArray? = null,
)

/** Punto de lectura: capítulo, párrafo y carácter dentro del párrafo. */
data class Posicion(val capitulo: Int = 0, val parrafo: Int = 0, val caracter: Int = 0)

/** Ficha de un libro ya importado (lo que se guarda en libro.json). */
data class LibroMeta(
    val id: String,
    val titulo: String,
    val autor: String,
    val idioma: String,
    val formato: String,
    val titulosCapitulos: List<String>,
    val caracteresCapitulos: List<Int>,
    val tienePortada: Boolean,
    val añadido: Long,
    val ultimaLectura: Long,
    val posicion: Posicion,
) {
    val totalCaracteres: Int get() = caracteresCapitulos.sum()

    /** Progreso aproximado (0–1) según los caracteres ya leídos. */
    fun progreso(p: Posicion = posicion, caracteresEnCapitulo: Int = -1): Float {
        val total = totalCaracteres
        if (total <= 0) return 0f
        val antes = caracteresCapitulos.take(p.capitulo).sum()
        val dentro = if (caracteresEnCapitulo >= 0) caracteresEnCapitulo else 0
        return ((antes + dentro).toFloat() / total).coerceIn(0f, 1f)
    }
}

class ErrorDeLibro(mensaje: String) : Exception(mensaje)
