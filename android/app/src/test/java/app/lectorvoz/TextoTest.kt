package app.lectorvoz

import app.lectorvoz.texto.NormalizadorES
import app.lectorvoz.texto.Segmentador
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextoTest {
    private fun frases(t: String) = Segmentador.dividir(t).map { t.substring(it.inicio, it.fin) }

    @Test fun divideFrasesSimples() {
        assertEquals(listOf("Hola.", "¿Cómo estás?", "¡Muy bien!"), frases("Hola. ¿Cómo estás? ¡Muy bien!"))
    }

    @Test fun respetaAbreviaturasEIniciales() {
        assertEquals(1, frases("El Sr. García vino con la Dra. Pérez a las 5.").size)
        assertEquals(1, frases("Lo escribió J. R. R. Tolkien en Inglaterra.").size)
        assertEquals(1, frases("Ver pág. 45 y siguientes.").size)
        assertEquals(1, frases("Costó 3.5 millones en EE. UU. el año pasado.").size)
    }

    @Test fun dialogosConRaya() {
        val f = frases("—¿Vienes? —preguntó María—. Te espero.")
        assertEquals(listOf("—¿Vienes? —preguntó María—.", "Te espero."), f)
    }

    @Test fun partirFrasesLargas() {
        val larga = (1..40).joinToString(", ") { "palabra número $it" } + "."
        val f = Segmentador.dividir(larga)
        assertTrue(f.size > 1)
        assertTrue(f.all { it.fin - it.inicio <= Segmentador.MAX })
        assertEquals(larga.length, f.last().fin)
    }

    @Test fun cardinales() {
        assertEquals("cero", NormalizadorES.cardinal(0))
        assertEquals("veintiuno", NormalizadorES.cardinal(21))
        assertEquals("cien", NormalizadorES.cardinal(100))
        assertEquals("ciento uno", NormalizadorES.cardinal(101))
        assertEquals("mil novecientos noventa y ocho", NormalizadorES.cardinal(1998))
        assertEquals("veintiún mil", NormalizadorES.cardinal(21000))
        assertEquals("un millón doscientos mil", NormalizadorES.cardinal(1_200_000))
        assertEquals("quinientos", NormalizadorES.cardinal(500))
        assertEquals("dos millones", NormalizadorES.cardinal(2_000_000))
    }

    @Test fun normalizaFrases() {
        assertEquals("Capítulo cuatro.", NormalizadorES.normalizar("Capítulo IV"))
        assertEquals("El señor García llegó primero.", NormalizadorES.normalizar("El Sr. García llegó 1.º"))
        assertEquals("Subió un cincuenta por ciento.", NormalizadorES.normalizar("Subió un 50 %"))
        assertEquals("¿Vienes?, preguntó María.", NormalizadorES.normalizar("—¿Vienes? —preguntó María—."))
        assertEquals("Mil doscientos cincuenta pesos.", NormalizadorES.normalizar("RD$1,250").replaceFirstChar { it.uppercase() })
        assertEquals("tres coma cinco", NormalizadorES.numero("3,5"))
        assertEquals("Hola, mundo.", NormalizadorES.normalizar("«Hola», mundo"))
    }
}
