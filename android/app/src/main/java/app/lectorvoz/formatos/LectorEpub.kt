package app.lectorvoz.formatos

import app.lectorvoz.libro.Capitulo
import app.lectorvoz.libro.ErrorDeLibro
import app.lectorvoz.libro.LibroImportado
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser
import java.io.File
import java.net.URLDecoder
import java.util.zip.ZipFile

/** EPUB 2 y 3: container.xml → OPF (metadatos, manifiesto, orden de lectura) → índice (nav o NCX). */
object LectorEpub {
    private class Item(val id: String, val href: String, val tipo: String, val props: String)

    fun leer(archivo: File, nombre: String, progreso: (Float) -> Unit = {}): LibroImportado = ZipFile(archivo).use { zip ->
        fun texto(ruta: String): String? = zip.getEntry(ruta)?.let { e -> zip.getInputStream(e).use { it.readBytes().toString(Charsets.UTF_8) } }
        fun bytes(ruta: String): ByteArray? = zip.getEntry(ruta)?.let { e -> zip.getInputStream(e).use { it.readBytes() } }

        comprobarDrm(texto("META-INF/encryption.xml"))

        val container = texto("META-INF/container.xml") ?: throw ErrorDeLibro("El EPUB está dañado (falta container.xml).")
        val rutaOpf = Jsoup.parse(container, "", Parser.xmlParser())
            .getElementsByTag("rootfile").firstOrNull()?.attr("full-path")
            ?: throw ErrorDeLibro("El EPUB está dañado (no indica el archivo OPF).")
        val opf = Jsoup.parse(texto(rutaOpf) ?: throw ErrorDeLibro("El EPUB está dañado (falta $rutaOpf)."), "", Parser.xmlParser())
        val dirOpf = rutaOpf.substringBeforeLast('/', "")

        val titulo = opf.etiqueta("dc:title")?.text()?.trim().orEmpty()
        val autor = opf.select("*").filter { it.normalName() == "dc:creator" }.joinToString(", ") { it.text().trim() }
        val idioma = opf.etiqueta("dc:language")?.text()?.trim().orEmpty()

        val items = opf.getElementsByTag("item").associate {
            it.attr("id") to Item(it.attr("id"), resolver(dirOpf, it.attr("href")), it.attr("media-type"), it.attr("properties"))
        }
        val spine = opf.getElementsByTag("itemref").filter { it.attr("linear") != "no" }.mapNotNull { items[it.attr("idref")] }
        if (spine.isEmpty()) throw ErrorDeLibro("El EPUB no tiene contenido legible.")

        // Índice: título de cada documento del orden de lectura.
        val titulos = HashMap<String, String>()
        items.values.firstOrNull { "nav" in it.props.split(' ') }?.let { nav ->
            texto(nav.href)?.let { html ->
                val d = Jsoup.parse(html, "", Parser.xmlParser())
                val navToc = d.select("*").firstOrNull { it.normalName() == "nav" && it.attr("epub:type").contains("toc") }
                    ?: d.select("*").firstOrNull { it.normalName() == "nav" }
                navToc?.getElementsByTag("a")?.forEach { a ->
                    val ruta = resolver(nav.href.substringBeforeLast('/', ""), a.attr("href").substringBefore('#'))
                    val t = ExtractorHtml.limpiar(a.text())
                    if (t.isNotEmpty()) titulos.putIfAbsent(ruta, t)
                }
            }
        }
        if (titulos.isEmpty()) {
            val ncxId = opf.getElementsByTag("spine").firstOrNull()?.attr("toc")
            val ncx = items[ncxId] ?: items.values.firstOrNull { it.tipo == "application/x-dtbncx+xml" }
            ncx?.let { n ->
                texto(n.href)?.let { xml ->
                    val d = Jsoup.parse(xml, "", Parser.xmlParser())
                    d.getElementsByTag("navPoint").forEach { np ->
                        val t = np.getElementsByTag("text").firstOrNull()?.text()?.let(ExtractorHtml::limpiar).orEmpty()
                        val src = np.getElementsByTag("content").firstOrNull()?.attr("src").orEmpty()
                        if (t.isNotEmpty() && src.isNotEmpty())
                            titulos.putIfAbsent(resolver(n.href.substringBeforeLast('/', ""), src.substringBefore('#')), t)
                    }
                }
            }
        }

        val capitulos = ArrayList<Capitulo>()
        spine.forEachIndexed { i, item ->
            progreso(i.toFloat() / spine.size)
            val html = texto(item.href) ?: return@forEachIndexed
            val doc: Document = if (item.href.endsWith(".htm", true) || item.href.endsWith(".html", true))
                Jsoup.parse(html) else Jsoup.parse(html, "", Parser.xmlParser())
            val cuerpo = doc.select("*").firstOrNull { it.normalName().substringAfter(':') == "body" } ?: doc
            val parrafos = ExtractorHtml.extraer(cuerpo)
            if (parrafos.isEmpty()) return@forEachIndexed
            val t = titulos[item.href]
                ?: parrafos.firstOrNull { it.titulo }?.texto?.take(80)
                ?: "Sección ${capitulos.size + 1}"
            capitulos += Capitulo(t, parrafos)
        }
        if (capitulos.isEmpty()) throw ErrorDeLibro("El EPUB no contiene texto (¿solo imágenes?).")

        LibroImportado(
            titulo = titulo.ifEmpty { nombre.substringBeforeLast('.') },
            autor = autor, idioma = idioma, formato = "EPUB",
            capitulos = capitulos, portada = portada(opf, items)?.let { bytes(it.href) },
        )
    }

    private fun portada(opf: Document, items: Map<String, Item>): Item? {
        items.values.firstOrNull { "cover-image" in it.props.split(' ') }?.let { return it }
        opf.getElementsByTag("meta").firstOrNull { it.attr("name") == "cover" }?.attr("content")?.let { id ->
            items[id]?.takeIf { it.tipo.startsWith("image/") }?.let { return it }
        }
        return items.values.firstOrNull { it.tipo.startsWith("image/") && it.id.contains("cover", true) }
    }

    private fun comprobarDrm(xml: String?) {
        if (xml == null) return
        val d = Jsoup.parse(xml, "", Parser.xmlParser())
        val algoritmos = d.select("*").filter { it.normalName().endsWith("encryptionmethod") }.map { it.attr("Algorithm") }
        // La «ofuscación de fuentes» no es DRM: el texto sigue legible.
        val drm = algoritmos.any { it.isNotEmpty() && !it.contains("idpf.org/2008/embedding") && !it.contains("ns.adobe.com/pdf/enc#RC") }
        if (drm) throw ErrorDeLibro("Este EPUB tiene protección DRM y no se puede leer. Usa una copia sin DRM.")
    }

    private fun Document.etiqueta(nombre: String) = select("*").firstOrNull { it.normalName() == nombre }

    /** Resuelve una ruta relativa («../Text/c1.xhtml») dentro del ZIP. */
    fun resolver(dir: String, href: String): String {
        val dec = runCatching { URLDecoder.decode(href.replace("+", "%2B"), "UTF-8") }.getOrDefault(href)
        val partes = ArrayList<String>()
        if (!dec.startsWith("/")) dir.split('/').filter { it.isNotEmpty() }.forEach { partes += it }
        for (p in dec.split('/')) when (p) {
            "", "." -> {}
            ".." -> if (partes.isNotEmpty()) partes.removeAt(partes.size - 1)
            else -> partes += p
        }
        return partes.joinToString("/")
    }
}
