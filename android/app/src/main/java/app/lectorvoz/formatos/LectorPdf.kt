package app.lectorvoz.formatos

import app.lectorvoz.libro.Capitulo
import app.lectorvoz.libro.ErrorDeLibro
import app.lectorvoz.libro.LibroImportado
import app.lectorvoz.libro.Parrafo
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

/**
 * PDF con texto (no escaneado). Se extrae el texto página a página y se rehacen los párrafos:
 * se unen las líneas cortadas, las palabras partidas con guion y se quitan los números de página.
 * Los capítulos salen de los marcadores del PDF; si no tiene, bloques de 10 páginas.
 */
object LectorPdf {
    private const val PAGINAS_POR_BLOQUE = 10

    fun leer(archivo: File, nombre: String, progreso: (Float) -> Unit = {}): LibroImportado {
        val doc = try {
            PDDocument.load(archivo, MemoryUsageSetting.setupTempFileOnly())
        } catch (e: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) {
            throw ErrorDeLibro("El PDF está protegido con contraseña.")
        }
        doc.use { d ->
            if (d.isEncrypted) d.isAllSecurityToBeRemoved = true
            val n = d.numberOfPages
            if (n == 0) throw ErrorDeLibro("El PDF no tiene páginas.")
            val info = d.documentInformation
            val stripper = PDFTextStripper().apply {
                sortByPosition = true
                lineSeparator = "\n"
                paragraphStart = ""
                paragraphEnd = "\n\n"
                pageStart = ""
                pageEnd = ""
            }

            // Inicio de cada capítulo según los marcadores (primer nivel).
            val marcas = ArrayList<Pair<Int, String>>()
            runCatching {
                var item: PDOutlineItem? = d.documentCatalog.documentOutline?.firstChild
                while (item != null) {
                    val pag = item.findDestinationPage(d)?.let { d.pages.indexOf(it) } ?: -1
                    val t = item.title?.trim().orEmpty()
                    if (pag >= 0 && t.isNotEmpty()) marcas += pag to t
                    item = item.nextSibling
                }
            }
            marcas.sortBy { it.first }
            val usarMarcas = marcas.size >= 2

            val capitulos = ArrayList<Capitulo>()
            var actual = ArrayList<Parrafo>()
            var tituloActual = ""
            var marca = 0
            var caracteres = 0L
            fun cerrar() {
                if (actual.isNotEmpty()) capitulos += Capitulo(tituloActual, actual)
                actual = ArrayList()
            }
            for (p in 0 until n) {
                progreso(p.toFloat() / n)
                if (usarMarcas) {
                    while (marca < marcas.size && marcas[marca].first <= p) {
                        cerrar(); tituloActual = marcas[marca].second; marca++
                    }
                    if (tituloActual.isEmpty()) tituloActual = "Inicio"
                } else if (p % PAGINAS_POR_BLOQUE == 0) {
                    cerrar()
                    tituloActual = "Páginas ${p + 1}–${minOf(p + PAGINAS_POR_BLOQUE, n)}"
                }
                stripper.startPage = p + 1
                stripper.endPage = p + 1
                val texto = runCatching { stripper.getText(d) }.getOrDefault("")
                caracteres += texto.length
                val nuevos = parrafos(texto)
                if (nuevos.isEmpty()) continue
                // Párrafo cortado por el salto de página: se une con el primero de la siguiente.
                val ultimo = actual.lastOrNull()
                if (ultimo != null && !terminaFrase(ultimo.texto) && nuevos[0].texto.firstOrNull()?.isLowerCase() == true) {
                    actual[actual.size - 1] = Parrafo(unir(ultimo.texto, nuevos[0].texto))
                    actual.addAll(nuevos.drop(1))
                } else actual.addAll(nuevos)
            }
            cerrar()
            if (caracteres < 20L * n || capitulos.isEmpty())
                throw ErrorDeLibro("Este PDF parece escaneado (solo imágenes) y no tiene texto que leer.")
            return LibroImportado(
                titulo = info?.title?.takeIf { it.isNotBlank() } ?: nombre.substringBeforeLast('.'),
                autor = info?.author.orEmpty(), idioma = d.documentCatalog.language.orEmpty(),
                formato = "PDF", capitulos = capitulos,
            )
        }
    }

    private val NUM_PAGINA = Regex("""^\s*(p[aá]g(ina)?\.?\s*)?\d{1,4}(\s*(de|/)\s*\d{1,4})?\s*$""", RegexOption.IGNORE_CASE)

    /** Reconstruye párrafos a partir del texto de una página. */
    fun parrafos(texto: String): List<Parrafo> {
        val salida = ArrayList<Parrafo>()
        for (bloque in texto.split(Regex("\n\\s*\n"))) {
            val lineas = bloque.split('\n').map { it.trim() }.filter { it.isNotEmpty() && !NUM_PAGINA.matches(it) }
            if (lineas.isEmpty()) continue
            val largo = lineas.maxOf { it.length }
            val buf = StringBuilder()
            for ((i, l) in lineas.withIndex()) {
                if (buf.isEmpty()) buf.append(l) else {
                    val u = unir(buf.toString(), l); buf.setLength(0); buf.append(u)
                }
                // Línea corta que acaba en punto: fin de párrafo aunque no haya línea en blanco.
                val ultimaDelBloque = i == lineas.size - 1
                if (!ultimaDelBloque && terminaFrase(l) && l.length < largo * 0.7 && largo > 40) {
                    salida += Parrafo(ExtractorHtml.limpiar(buf)); buf.setLength(0)
                }
            }
            if (buf.isNotEmpty()) salida += Parrafo(ExtractorHtml.limpiar(buf))
        }
        return salida.filter { it.texto.isNotEmpty() }
    }

    fun terminaFrase(s: String): Boolean = s.trimEnd().lastOrNull()?.let { it in ".!?…:»\"”)" } ?: false

    /** Une dos líneas: quita el guion de una palabra partida («conti-» + «nuar»). */
    fun unir(a: String, b: String): String {
        val x = a.trimEnd()
        return if (x.length > 1 && (x.endsWith("-") || x.endsWith("\u00AD")) && x[x.length - 2].isLetter() &&
            b.firstOrNull()?.isLowerCase() == true
        ) x.dropLast(1) + b else "$x $b"
    }
}
