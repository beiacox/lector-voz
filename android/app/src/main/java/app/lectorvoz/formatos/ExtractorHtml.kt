package app.lectorvoz.formatos

import app.lectorvoz.libro.Parrafo
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** Convierte HTML/XHTML en párrafos de texto limpio (usado por EPUB, HTML y como base de FB2). */
object ExtractorHtml {
    private val BLOQUES = setOf(
        "p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "li", "blockquote", "section", "article",
        "tr", "pre", "dt", "dd", "figcaption", "header", "footer", "aside", "table", "ul", "ol", "dl",
        "figure", "body", "td", "th", "hr", "center", "address", "main", "nav", "caption",
    )
    private val IGNORAR = setOf("script", "style", "head", "noscript", "template", "rt", "rp", "svg", "math", "title")
    private val TITULOS = setOf("h1", "h2", "h3", "h4", "h5", "h6")

    fun extraer(raiz: Element): List<Parrafo> {
        val salida = ArrayList<Parrafo>()
        val buf = StringBuilder()
        var enTitulo = 0
        fun volcar() {
            val t = limpiar(buf)
            buf.setLength(0)
            if (t.isNotEmpty()) salida += Parrafo(t, enTitulo > 0)
        }
        fun recorrer(n: Node) {
            when (n) {
                is TextNode -> buf.append(n.wholeText)
                is Element -> {
                    val tag = n.normalName().substringAfter(':')
                    if (tag in IGNORAR) return
                    if (esLlamadaNota(n, tag)) return
                    when (tag) {
                        "br" -> { volcar(); return }
                        "img", "image" -> {
                            val alt = n.attr("alt").trim()
                            if (alt.length > 2 && !alt.contains('.') && !alt.equals("cover", true) &&
                                !alt.equals("portada", true) && !alt.equals("image", true)
                            ) buf.append(" [Imagen: ").append(alt).append("] ")
                            return
                        }
                    }
                    val bloque = tag in BLOQUES
                    val titulo = tag in TITULOS
                    if (bloque) volcar()
                    if (titulo) enTitulo++
                    for (h in n.childNodes()) recorrer(h)
                    if (bloque) volcar()
                    if (titulo) enTitulo--
                }
            }
        }
        recorrer(raiz)
        volcar()
        return salida
    }

    /** Las llamadas a notas («¹», «[3]») cortan la lectura en voz alta: se omiten. */
    private fun esLlamadaNota(e: Element, tag: String): Boolean {
        val tipo = e.attr("epub:type") + " " + e.attr("role")
        if (tipo.contains("noteref")) return true
        if (tag == "sup" || (tag == "a" && e.childrenSize() == 1 && e.child(0).normalName() == "sup")) {
            val t = e.text().trim()
            return t.length <= 4 && t.all { it.isDigit() || it in "*†‡[]()" }
        }
        return false
    }

    fun limpiar(s: CharSequence): String {
        val sb = StringBuilder(s.length)
        var espacio = false
        for (c in s) {
            when {
                c == '\u00AD' || c == '\u200B' || c == '\uFEFF' -> {}
                c.isWhitespace() || c == '\u00A0' -> espacio = true
                else -> {
                    if (espacio && sb.isNotEmpty()) sb.append(' ')
                    espacio = false
                    sb.append(c)
                }
            }
        }
        return sb.toString()
    }
}
