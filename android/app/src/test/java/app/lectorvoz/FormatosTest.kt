package app.lectorvoz

import app.lectorvoz.formatos.LectorDocx
import app.lectorvoz.formatos.LectorEpub
import app.lectorvoz.formatos.LectorFb2
import app.lectorvoz.formatos.LectorHtml
import app.lectorvoz.formatos.LectorPdf
import app.lectorvoz.formatos.LectorTexto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FormatosTest {
    private fun zip(entradas: Map<String, String>): File {
        val f = File.createTempFile("prueba", ".zip")
        ZipOutputStream(f.outputStream()).use { z ->
            for ((n, t) in entradas) { z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() }
        }
        f.deleteOnExit()
        return f
    }

    @Test fun epub3ConNav() {
        val f = zip(mapOf(
            "mimetype" to "application/epub+zip",
            "META-INF/container.xml" to """<?xml version="1.0"?><container><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""",
            "OEBPS/content.opf" to """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/">
                <metadata><dc:title>Cien años</dc:title><dc:creator>Gabriel García Márquez</dc:creator><dc:language>es</dc:language></metadata>
                <manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                <item id="c1" href="Text/c%201.xhtml" media-type="application/xhtml+xml"/>
                <item id="c2" href="Text/c2.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/><itemref idref="c2"/></spine></package>""",
            "OEBPS/nav.xhtml" to """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title/></head><body>
                <nav epub:type="toc"><ol><li><a href="Text/c%201.xhtml">Uno</a></li><li><a href="Text/c2.xhtml#x">Dos</a></li></ol></nav></body></html>""",
            "OEBPS/Text/c 1.xhtml" to """<html xmlns="http://www.w3.org/1999/xhtml"><head><title/></head><body><h1>Capítulo I</h1>
                <p>Muchos años después,<sup><a href="#n1">1</a></sup> frente al pelotón&nbsp;de fusilamiento.</p><p>Macondo era<br/>una aldea.</p></body></html>""",
            "OEBPS/Text/c2.xhtml" to """<html xmlns="http://www.w3.org/1999/xhtml"><body><div><p>Segundo capítulo.</p></div></body></html>""",
        ))
        val l = LectorEpub.leer(f, "x.epub")
        assertEquals("Cien años", l.titulo)
        assertEquals("Gabriel García Márquez", l.autor)
        assertEquals("es", l.idioma)
        assertEquals(listOf("Uno", "Dos"), l.capitulos.map { it.titulo })
        val p = l.capitulos[0].parrafos
        assertTrue(p[0].titulo)
        assertEquals("Muchos años después, frente al pelotón de fusilamiento.", p[1].texto)
        assertEquals(listOf("Macondo era", "una aldea."), p.drop(2).map { it.texto })
    }

    @Test fun rutasRelativas() {
        assertEquals("OEBPS/Images/a.jpg", LectorEpub.resolver("OEBPS/Text", "../Images/a.jpg"))
        assertEquals("a b.xhtml", LectorEpub.resolver("", "a%20b.xhtml"))
    }

    @Test fun fb2() {
        val xml = """<?xml version="1.0" encoding="utf-8"?><FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
            <description><title-info><author><first-name>Miguel</first-name><last-name>de Cervantes</last-name></author>
            <book-title>El Quijote</book-title><lang>es</lang></title-info></description>
            <body><section><title><p>Capítulo primero</p></title><p>En un lugar de la Mancha.</p><p>De cuyo nombre…</p></section>
            <section><title><p>Capítulo segundo</p></title><p>Hecho esto.</p></section></body>
            <body name="notes"><section><p>Nota</p></section></body></FictionBook>"""
        val l = LectorFb2.leer(xml.toByteArray(), "q.fb2")
        assertEquals("El Quijote", l.titulo)
        assertEquals("Miguel de Cervantes", l.autor)
        assertEquals(listOf("Capítulo primero", "Capítulo segundo"), l.capitulos.map { it.titulo })
        assertEquals("En un lugar de la Mancha.", l.capitulos[0].parrafos.first { !it.titulo }.texto)
    }

    @Test fun textoWindows1252ConCapitulos() {
        val t = "Capítulo 1\n\nÉrase una vez\nun niño.\n\nFin del uno.\n\nCapítulo 2\n\nOtro texto."
        val l = LectorTexto.leer(t.toByteArray(charset("windows-1252")), "cuento.txt", markdown = false)
        assertEquals(listOf("Capítulo 1", "Capítulo 2"), l.capitulos.map { it.titulo })
        assertEquals("Érase una vez un niño.", l.capitulos[0].parrafos[1].texto)
    }

    @Test fun markdown() {
        val l = LectorTexto.leer("# Uno\nTexto **fuerte** y [enlace](http://x).\n\n# Dos\nMás.".toByteArray(), "n.md", markdown = true)
        assertEquals(listOf("Uno", "Dos"), l.capitulos.map { it.titulo })
        assertEquals("Texto fuerte y enlace.", l.capitulos[0].parrafos[1].texto)
    }

    @Test fun html() {
        val l = LectorHtml.leer("<html lang='es'><head><title>Hola</title><style>p{}</style></head><body><h2>A</h2><p>uno</p><h2>B</h2><p>dos</p></body></html>".toByteArray(), "h.html")
        assertEquals("Hola", l.titulo)
        assertEquals(2, l.capitulos.size)
    }

    @Test fun docx() {
        val f = zip(mapOf("word/document.xml" to """<?xml version="1.0"?><w:document xmlns:w="w"><w:body>
            <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Inicio</w:t></w:r></w:p>
            <w:p><w:r><w:t xml:space="preserve">Hola </w:t></w:r><w:r><w:t>mundo.</w:t></w:r></w:p>
            <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Final</w:t></w:r></w:p><w:p><w:r><w:t>Adiós.</w:t></w:r></w:p></w:body></w:document>"""))
        val l = LectorDocx.leer(f, "d.docx")
        assertEquals(listOf("Inicio", "Final"), l.capitulos.map { it.titulo })
        assertEquals("Hola mundo.", l.capitulos[0].parrafos[1].texto)
    }

    @Test fun parrafosDePdf() {
        val pagina = "Era una noche oscura y tor-\nmentosa cuando el barco llegó\nal puerto de la ciudad vieja.\nNadie lo esperaba.\n\n12\n\nOtro párrafo aquí."
        val p = LectorPdf.parrafos(pagina).map { it.texto }
        assertEquals(listOf(
            "Era una noche oscura y tormentosa cuando el barco llegó al puerto de la ciudad vieja. Nadie lo esperaba.",
            "Otro párrafo aquí.",
        ), p)
    }
}
