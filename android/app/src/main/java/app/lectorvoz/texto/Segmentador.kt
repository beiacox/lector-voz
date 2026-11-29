package app.lectorvoz.texto

/** Trozo de un párrafo que se lee de una vez: [inicio, fin) en caracteres. */
data class Tramo(val inicio: Int, val fin: Int)

/**
 * Divide un párrafo en frases para leerlas en voz alta. Respeta las abreviaturas habituales del
 * español («Sr.», «pág.», «EE. UU.»), las iniciales («J. R. R.») y los decimales. Las frases muy
 * largas se parten por «;», «:» o comas para que la voz empiece rápido y no se quede sin entonación.
 */
object Segmentador {
    const val MAX = 260
    private const val MIN_CORTE = 60

    private val ABREVIATURAS = setOf(
        "sr", "sra", "srta", "sres", "dr", "dra", "dres", "ud", "uds", "vd", "vds", "d", "dña", "da",
        "pág", "págs", "pag", "etc", "núm", "num", "art", "arts", "aprox", "avda", "av", "lic", "ing",
        "prof", "profa", "sto", "sta", "vs", "cap", "caps", "fig", "figs", "vol", "vols", "ed", "eds",
        "ej", "p", "pp", "ee", "uu", "cía", "cia", "s", "ss", "op", "cit", "ib", "id", "mr", "mrs", "ms",
        "st", "jr", "no", "tel", "admón", "gral", "excmo", "excma", "ilmo", "ilma", "mons", "fr", "pbro",
    )
    private val CIERRES = "»”’\"')]"
    private val INICIO_FRASE = "¿¡«“\"'(—–-"

    fun dividir(texto: String): List<Tramo> {
        val frases = ArrayList<Tramo>()
        var inicio = saltarEspacios(texto, 0)
        var i = inicio
        while (i < texto.length) {
            val c = texto[i]
            if (c == '.' || c == '!' || c == '?' || c == '…') {
                var fin = i + 1
                while (fin < texto.length && (texto[fin] in ".!?…" || texto[fin] in CIERRES)) fin++
                if (esFinDeFrase(texto, i, fin)) {
                    agregar(texto, inicio, fin, frases)
                    inicio = saltarEspacios(texto, fin)
                    i = inicio
                    continue
                }
                i = fin
                continue
            }
            i++
        }
        if (inicio < texto.length) agregar(texto, inicio, texto.length, frases)
        return frases
    }

    private fun esFinDeFrase(t: String, punto: Int, fin: Int): Boolean {
        if (fin >= t.length) return true
        if (!t[fin].isWhitespace()) return false              // «3.5», «www.algo»
        val sig = saltarEspacios(t, fin)
        if (sig >= t.length) return true
        val s = t[sig]
        // Inciso del narrador tras una pregunta o exclamación: «¿Vienes? —preguntó María».
        if (s in "—–" && sig + 1 < t.length && t[sig + 1].isLowerCase()) return false
        if (t[punto] == '.') {
            val palabra = palabraAntes(t, punto)
            if (palabra.length == 1 && palabra[0].isUpperCase()) return false   // iniciales
            if (palabra.lowercase() in ABREVIATURAS && !s.isUpperCase()) return false
            if (palabra.lowercase() in setOf("sr", "sra", "srta", "dr", "dra", "ud", "uds", "d", "dña", "ee", "uu", "lic", "ing", "prof", "sto", "sta", "mr", "mrs", "st"))
                return false                                   // «Sr. García»: sigue mayúscula pero no acaba
        }
        return s.isUpperCase() || s.isDigit() || s in INICIO_FRASE || !s.isLetter()
    }

    private fun palabraAntes(t: String, i: Int): String {
        var j = i
        while (j > 0 && t[j - 1].isLetter()) j--
        return t.substring(j, i)
    }

    private fun saltarEspacios(t: String, desde: Int): Int {
        var i = desde
        while (i < t.length && t[i].isWhitespace()) i++
        return i
    }

    /** Añade la frase; si es demasiado larga, la parte por la puntuación interna más cercana a MAX. */
    private fun agregar(t: String, ini: Int, fin: Int, salida: MutableList<Tramo>) {
        var a = ini
        var b = fin
        while (b > a && t[b - 1].isWhitespace()) b--
        while (b - a > MAX) {
            val corte = buscarCorte(t, a, a + MAX)
            salida += Tramo(a, corte)
            a = saltarEspacios(t, corte)
        }
        if (b > a) salida += Tramo(a, b)
    }

    private fun buscarCorte(t: String, a: Int, limite: Int): Int {
        for (marcas in listOf(";:", ",—–", " ")) {
            var j = limite
            while (j > a + MIN_CORTE) {
                if (t[j - 1] in marcas && (j >= t.length || t[j].isWhitespace() || marcas == " ")) return j
                j--
            }
        }
        return limite
    }
}
