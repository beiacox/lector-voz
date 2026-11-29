package app.lectorvoz.formatos

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.lectorvoz.libro.Biblioteca
import app.lectorvoz.libro.ErrorDeLibro
import app.lectorvoz.libro.LibroImportado
import app.lectorvoz.libro.LibroMeta
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/** Copia el archivo elegido, detecta su formato, extrae el texto y lo guarda en la biblioteca. */
class Importador(private val context: Context, private val biblioteca: Biblioteca) {

    /** Formatos admitidos (para el selector de archivos del sistema). */
    val tiposMime = arrayOf(
        "application/epub+zip", "application/pdf", "text/plain", "text/markdown", "text/html",
        "application/xhtml+xml", "application/x-fictionbook+xml", "application/x-fictionbook",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/zip", "application/octet-stream", "text/*",
    )

    fun importar(uri: Uri, progreso: (Float) -> Unit): LibroMeta {
        val nombre = nombreDe(uri)
        val tmp = File(context.cacheDir, "importando.bin")
        context.contentResolver.openInputStream(uri)?.use { i -> tmp.outputStream().use { i.copyTo(it, 1 shl 16) } }
            ?: throw ErrorDeLibro("No se pudo abrir el archivo.")
        try {
            val id = huella(tmp)
            if (biblioteca.existe(id)) return biblioteca.meta(id)!!
            val libro = leer(tmp, nombre, progreso)
            return biblioteca.guardar(id, libro)
        } finally {
            tmp.delete()
        }
    }

    fun leer(f: File, nombre: String, progreso: (Float) -> Unit = {}): LibroImportado {
        val cabecera = f.inputStream().use { s -> ByteArray(512).let { b -> val n = s.read(b); if (n > 0) b.copyOf(n) else ByteArray(0) } }
        val ext = nombre.lowercase()
        val inicio = String(cabecera, Charsets.ISO_8859_1)
        return when {
            inicio.startsWith("%PDF") -> LectorPdf.leer(f, nombre, progreso)
            inicio.startsWith("PK") -> {
                val entradas = ZipFile(f).use { z -> z.entries().asSequence().map { it.name }.toList() }
                when {
                    "META-INF/container.xml" in entradas -> LectorEpub.leer(f, nombre, progreso)
                    "word/document.xml" in entradas -> LectorDocx.leer(f, nombre)
                    entradas.any { it.endsWith(".fb2", true) } -> LectorFb2.leerZip(f, nombre)
                    else -> throw ErrorDeLibro("Este ZIP no es un EPUB, DOCX ni FB2.")
                }
            }
            ext.endsWith(".mobi") || ext.endsWith(".azw") || ext.endsWith(".azw3") || inicio.contains("BOOKMOBI") ->
                throw ErrorDeLibro("Los libros de Kindle (MOBI/AZW) no se pueden abrir. Conviértelos a EPUB con Calibre.")
            inicio.contains("<FictionBook") || ext.endsWith(".fb2") -> LectorFb2.leer(f.readBytes(), nombre)
            ext.endsWith(".md") || ext.endsWith(".markdown") -> LectorTexto.leer(f.readBytes(), nombre, markdown = true)
            ext.endsWith(".html") || ext.endsWith(".htm") || ext.endsWith(".xhtml") ||
                inicio.trimStart().lowercase().let { it.startsWith("<!doctype html") || it.startsWith("<html") } ->
                LectorHtml.leer(f.readBytes(), nombre)
            cabecera.any { it == 0.toByte() } && !(cabecera.size > 1 && (cabecera[0] == 0xFF.toByte() || cabecera[0] == 0xFE.toByte())) ->
                throw ErrorDeLibro("Formato no admitido. Usa EPUB, PDF, TXT, FB2, HTML, DOCX o Markdown.")
            else -> LectorTexto.leer(f.readBytes(), nombre, markdown = false)
        }
    }

    private fun nombreDe(uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.let { return it }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "libro"
    }

    /** Identificador estable del archivo: así no se importa dos veces el mismo libro. */
    private fun huella(f: File): String {
        val md = MessageDigest.getInstance("SHA-1")
        f.inputStream().use { s ->
            val b = ByteArray(1 shl 16); var total = 0
            while (total < 4 shl 20) { val n = s.read(b); if (n <= 0) break; md.update(b, 0, n); total += n }
        }
        md.update(f.length().toString().toByteArray())
        return md.digest().joinToString("") { "%02x".format(it) }.take(16)
    }
}
