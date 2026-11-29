package app.lectorvoz.formatos

import app.lectorvoz.libro.Capitulo
import app.lectorvoz.libro.ErrorDeLibro
import app.lectorvoz.libro.LibroImportado
import app.lectorvoz.libro.Parrafo
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Base64
import java.util.zip.ZipFile

/** FictionBook 2 (.fb2 y .fb2.zip): XML con secciones, títulos y portada en base64. */
object LectorFb2 {
    fun leer(datos: ByteArray, nombre: String): LibroImportado {
        val doc = Jsoup.parse(ByteArrayInputStream(datos), null, "", Parser.xmlParser())
        fun hijos(e: Element, tag: String) = e.children().filter { it.normalName().substringAfter(':') == tag }
        fun primero(e: Element, vararg ruta: String): Element? {
            var act: Element? = e
            for (t in ruta) act = act?.let { hijos(it, t).firstOrNull() }
            return act
        }
        val raiz = doc.children().firstOrNull { it.normalName().substringAfter(':') == "fictionbook" }
            ?: throw ErrorDeLibro("No parece un archivo FB2 válido.")
        val info = primero(raiz, "description", "title-info")
        val titulo = info?.let { primero(it, "book-title")?.text() }.orEmpty()
        val autor = info?.let { i ->
            hijos(i, "author").joinToString(", ") { a ->
                listOf("first-name", "middle-name", "last-name").mapNotNull { primero(a, it)?.text() }.joinToString(" ")
            }
        }.orEmpty()
        val idioma = info?.let { primero(it, "lang")?.text() }.orEmpty()

        val capitulos = ArrayList<Capitulo>()
        fun textoTitulo(s: Element) = primero(s, "title")?.let { t -> t.children().joinToString(". ") { ExtractorHtml.limpiar(it.text()) } }.orEmpty()
        fun parrafosDe(e: Element, salida: MutableList<Parrafo>) {
            for (h in e.children()) {
                when (h.normalName().substringAfter(':')) {
                    "section" -> {}  // las subsecciones se tratan como capítulos aparte
                    "title", "subtitle" -> ExtractorHtml.limpiar(h.text()).takeIf { it.isNotEmpty() }?.let { salida += Parrafo(it, true) }
                    "p", "v", "text-author" -> ExtractorHtml.limpiar(h.text()).takeIf { it.isNotEmpty() }?.let { salida += Parrafo(it) }
                    "image", "empty-line" -> {}
                    else -> parrafosDe(h, salida)   // poem, stanza, cite, epigraph, annotation…
                }
            }
        }
        fun seccion(s: Element, tituloPadre: String) {
            val propios = ArrayList<Parrafo>()
            parrafosDe(s, propios)
            val t = textoTitulo(s).ifEmpty { tituloPadre }
            if (propios.any { !it.titulo }) capitulos += Capitulo(t.ifEmpty { "Sección ${capitulos.size + 1}" }, propios)
            hijos(s, "section").forEach { seccion(it, "") }
        }
        val cuerpos = hijos(raiz, "body")
        val principal = cuerpos.filter { it.attr("name") != "notes" && it.attr("name") != "comments" }.ifEmpty { cuerpos }
        for (b in principal) {
            val secciones = hijos(b, "section")
            if (secciones.isEmpty()) seccion(b, titulo) else secciones.forEach { seccion(it, "") }
        }
        if (capitulos.isEmpty()) throw ErrorDeLibro("El FB2 no contiene texto.")

        val portada = info?.let { primero(it, "coverpage") }?.children()?.firstOrNull()
            ?.let { img -> img.attributes().firstOrNull { it.key.endsWith("href") }?.value?.removePrefix("#") }
            ?.let { id -> raiz.children().firstOrNull { it.normalName().substringAfter(':') == "binary" && it.attr("id") == id } }
            ?.let { runCatching { Base64.getMimeDecoder().decode(it.text()) }.getOrNull() }

        return LibroImportado(titulo.ifEmpty { nombre.substringBefore('.') }, autor, idioma, "FB2", capitulos, portada)
    }

    fun leerZip(archivo: File, nombre: String): LibroImportado = ZipFile(archivo).use { z ->
        val e = z.entries().asSequence().firstOrNull { it.name.endsWith(".fb2", true) }
            ?: throw ErrorDeLibro("El ZIP no contiene ningún .fb2.")
        leer(z.getInputStream(e).use { it.readBytes() }, nombre)
    }
}

/** Texto plano (.txt) y Markdown (.md): detecta la codificación, párrafos y capítulos. */
object LectorTexto {
    private val CAPITULO = Regex(
        """^\s*(cap[ií]tulo|chapter|parte|libro|tomo|pr[oó]logo|ep[ií]logo|introducci[oó]n|prefacio|cap\.)\b.{0,80}$""",
        RegexOption.IGNORE_CASE,
    )

    fun decodificar(b: ByteArray): String {
        if (b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16LE)
        if (b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16BE)
        val inicio = if (b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte()) 3 else 0
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(b, inicio, b.size - inicio)).toString()
        } catch (_: CharacterCodingException) {
            String(b, Charset.forName("windows-1252"))   // textos antiguos en español (Windows)
        }
    }

    fun leer(datos: ByteArray, nombre: String, markdown: Boolean): LibroImportado {
        val texto = decodificar(datos).replace("\r\n", "\n").replace('\r', '\n')
        val lineas = texto.split('\n')
        val vacias = lineas.count { it.isBlank() }
        val porBloques = vacias > lineas.size / 20       // párrafos separados por línea en blanco

        val parrafos = ArrayList<Parrafo>()
        val buf = StringBuilder()
        fun volcar() {
            val t = ExtractorHtml.limpiar(buf); buf.setLength(0)
            if (t.isNotEmpty()) parrafos += Parrafo(if (markdown) limpiarMd(t) else t)
        }
        for (l in lineas) {
            val esTitulo = if (markdown) l.trimStart().startsWith("#") else (l.length < 100 && CAPITULO.matches(l))
            when {
                esTitulo -> { volcar(); parrafos += Parrafo(limpiarMd(l.trim().trimStart('#').trim()), true) }
                l.isBlank() -> volcar()
                !porBloques -> { buf.append(l); volcar() }
                else -> {
                    if (buf.endsWith("-") && buf.length > 1 && buf[buf.length - 2].isLetter()) buf.setLength(buf.length - 1)
                    else buf.append(' ')
                    buf.append(l.trim())
                }
            }
        }
        volcar()
        if (parrafos.isEmpty()) throw ErrorDeLibro("El archivo está vacío.")
        return LibroImportado(nombre.substringBeforeLast('.'), "", "", if (markdown) "MD" else "TXT", agrupar(parrafos))
    }

    /** Parte en capítulos por los encabezados; si no hay, en bloques de ~150 párrafos. */
    fun agrupar(parrafos: List<Parrafo>): List<Capitulo> {
        val caps = ArrayList<Capitulo>()
        var actual = ArrayList<Parrafo>()
        var titulo = ""
        val hayTitulos = parrafos.count { it.titulo } >= 2
        fun cerrar() {
            if (actual.any { !it.titulo }) caps += Capitulo(titulo.ifEmpty { "Parte ${caps.size + 1}" }, actual)
            actual = ArrayList()
        }
        for (p in parrafos) {
            if (hayTitulos && p.titulo) { cerrar(); titulo = p.texto.take(80) }
            else if (!hayTitulos && actual.size >= 150) { cerrar(); titulo = "" }
            actual += p
        }
        cerrar()
        return caps.ifEmpty { listOf(Capitulo("Texto", parrafos)) }
    }

    private val MD_IMG = Regex("""!\[([^\]]*)]\([^)]*\)""")
    private val MD_LINK = Regex("""\[([^\]]+)]\([^)]*\)""")
    private val MD_MARCAS = Regex("""(\*\*|__|`|~~|^\s*[-*+]\s+|^\s*>\s?|^\s*\d+\.\s+(?=\S))""")
    fun limpiarMd(s: String) = s.replace(MD_IMG, "$1").replace(MD_LINK, "$1").replace(MD_MARCAS, "")
        .replace(Regex("""(?<!\w)[*_](\S[^*_]*)[*_](?!\w)"""), "$1").trim()
}

/** Página HTML suelta (.html/.htm). Capítulos según h1/h2. */
object LectorHtml {
    fun leer(datos: ByteArray, nombre: String): LibroImportado {
        val doc = Jsoup.parse(ByteArrayInputStream(datos), null, "")
        val parrafos = ExtractorHtml.extraer(doc.body())
        if (parrafos.isEmpty()) throw ErrorDeLibro("La página no contiene texto.")
        val idioma = doc.selectFirst("html")?.attr("lang").orEmpty()
        return LibroImportado(doc.title().ifBlank { nombre.substringBeforeLast('.') }, "", idioma, "HTML", LectorTexto.agrupar(parrafos))
    }
}

/** Documento de Word (.docx): párrafos w:p, encabezados por estilo. */
object LectorDocx {
    fun leer(archivo: File, nombre: String): LibroImportado = ZipFile(archivo).use { z ->
        val xml = z.getEntry("word/document.xml")?.let { e -> z.getInputStream(e).use { it.readBytes() } }
            ?: throw ErrorDeLibro("El DOCX está dañado.")
        val doc = Jsoup.parse(ByteArrayInputStream(xml), "UTF-8", "", Parser.xmlParser())
        val parrafos = ArrayList<Parrafo>()
        for (p in doc.getElementsByTag("w:p")) {
            val sb = StringBuilder()
            for (e in p.getAllElements()) when (e.normalName()) {
                "w:t" -> sb.append(e.wholeText())
                "w:tab", "w:br", "w:cr" -> sb.append(' ')
            }
            val t = ExtractorHtml.limpiar(sb)
            if (t.isEmpty()) continue
            val estilo = p.getElementsByTag("w:pStyle").firstOrNull()?.attr("w:val").orEmpty()
            val titulo = Regex("(?i)heading|t[ií]tulo|title").containsMatchIn(estilo)
            parrafos += Parrafo(t, titulo)
        }
        if (parrafos.isEmpty()) throw ErrorDeLibro("El documento no contiene texto.")
        val core = z.getEntry("docProps/core.xml")?.let { e -> z.getInputStream(e).use { Jsoup.parse(it, "UTF-8", "", Parser.xmlParser()) } }
        val titulo = core?.getElementsByTag("dc:title")?.firstOrNull()?.text().orEmpty()
        val autor = core?.getElementsByTag("dc:creator")?.firstOrNull()?.text().orEmpty()
        LibroImportado(titulo.ifBlank { nombre.substringBeforeLast('.') }, autor, "", "DOCX", LectorTexto.agrupar(parrafos))
    }
}
