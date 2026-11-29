package app.lectorvoz.texto

/**
 * Prepara una frase en español para la voz neuronal: expande abreviaturas, números, ordinales,
 * números romanos de capítulos y símbolos; convierte las rayas de diálogo en pausas y quita
 * comillas y marcas que el modelo leería mal. El texto mostrado en pantalla no se toca.
 */
object NormalizadorES {

    fun normalizar(entrada: String): String {
        var s = entrada
        s = s.replace(URL, " enlace ")
        // Diálogos: «—¿Vienes? —preguntó—. Sí.» → pausas en lugar de rayas
        s = s.replace(Regex("^\\s*[—―–]\\s*"), "")
        s = s.replace(Regex("\\s*[—―]\\s*"), ", ")
        s = s.replace(Regex("\\s+–\\s+"), ", ")
        s = s.replace(Regex("[«»“”„\"]"), "")
        s = s.replace(Regex("[‘’]"), "'")
        s = s.replace(Regex("[*_#~^|\\\\<>{}\\[\\]]"), " ")
        s = s.replace(Regex("[()]"), ", ")
        for ((r, v) in ABREVIATURAS) s = s.replace(r, v)
        s = s.replace(ROMANO_CLAVE) { m -> m.groupValues[1] + " " + (romano(m.groupValues[2])?.let(::cardinal) ?: m.groupValues[2]) }
        if (SOLO_ROMANO.matches(s.trim())) romano(s.trim().trimEnd('.'))?.let { s = cardinal(it) }
        s = s.replace(ORDINAL) { m ->
            val n = m.groupValues[1].toLong()
            ordinal(n, femenino = m.groupValues[2].let { it == "ª" || it == "a" })
        }
        s = s.replace(HORA) { m -> cardinal(m.groupValues[1].toLong()) + " y " + cardinal(m.groupValues[2].toLong()) }
        s = s.replace(PORCENTAJE) { m -> numero(m.groupValues[1]) + " por ciento" }
        s = s.replace(MONEDA_ANTES) { m -> numero(m.groupValues[2]) + " " + MONEDAS.getValue(m.groupValues[1]) }
        s = s.replace(MONEDA_DESPUES) { m -> numero(m.groupValues[1]) + " " + MONEDAS.getValue(m.groupValues[2]) }
        s = s.replace(NUMERO) { m -> numero(m.value) }
        s = s.replace("&", " y ").replace("+", " más ").replace("=", " igual a ").replace("/", " ")
        s = s.replace(Regex("\\s*,(\\s*,)+"), ",").replace(Regex("\\s+([,.;:!?…])"), "$1")
            .replace(Regex(",+\\s*([.;:!?…])"), "$1")
        s = s.replace(Regex("\\s+"), " ").trim().trimStart(',', ' ')
        if (s.isNotEmpty() && s.last().isLetterOrDigit()) s += "."
        return s
    }

    private val URL = Regex("""(https?://|www\.)\S+""", RegexOption.IGNORE_CASE)
    private val ROMANO_CLAVE = Regex(
        """\b(cap[ií]tulo|parte|libro|tomo|siglo|acto|escena|volumen|canto|lecci[oó]n|tema)\s+([IVXLCDM]{1,7})\b""",
        RegexOption.IGNORE_CASE,
    )
    private val SOLO_ROMANO = Regex("""[IVXLCDM]{1,7}\.?""")
    private val ORDINAL = Regex("""\b(\d{1,3})\.?([ºª°]|(?<=\d)[oa](?=\s|$))""")
    private val HORA = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""")
    private val PORCENTAJE = Regex("""(\d+(?:[.,]\d+)?)\s?%""")
    private val MONEDAS = mapOf("RD$" to "pesos", "US$" to "dólares", "€" to "euros", "£" to "libras", "$" to "pesos")
    private val MONEDA_ANTES = Regex("""(RD\$|US\$|€|£|\$)\s?(\d[\d.,]*)""")
    private val MONEDA_DESPUES = Regex("""(\d[\d.,]*)\s?(€|£)""")
    private val NUMERO = Regex("""\d+(?:[.,]\d+)*""")

    private val ABREVIATURAS: List<Pair<Regex, String>> = listOf(
        "EE. UU." to "Estados Unidos", "EE.UU." to "Estados Unidos", "Sr." to "señor", "Sra." to "señora",
        "Srta." to "señorita", "Sres." to "señores", "Dr." to "doctor", "Dra." to "doctora", "Ud." to "usted",
        "Uds." to "ustedes", "Vd." to "usted", "Dña." to "doña", "pág." to "página", "págs." to "páginas",
        "etc." to "etcétera", "núm." to "número", "n.º" to "número", "nº" to "número", "art." to "artículo",
        "aprox." to "aproximadamente", "Avda." to "avenida", "Av." to "avenida", "Lic." to "licenciado",
        "Ing." to "ingeniero", "Prof." to "profesor", "Sto." to "santo", "Sta." to "santa", "vs." to "contra",
        "a. C." to "antes de Cristo", "d. C." to "después de Cristo", "a.C." to "antes de Cristo",
        "d.C." to "después de Cristo", "p. ej." to "por ejemplo", "cap." to "capítulo", "vol." to "volumen",
        "km" to "kilómetros", "kg" to "kilos", "cm" to "centímetros", "mm" to "milímetros",
    ).map { (a, v) ->
        val r = Regex.escape(a)
        val antes = if (a.first().isLetter()) "(?<![\\p{L}])" else ""
        val despues = if (a.last().isLetter()) "(?![\\p{L}])" else ""
        Regex(antes + r + despues) to v
    }

    /** «1.250» y «1,250» → mil doscientos cincuenta; «3,5» → tres coma cinco. */
    fun numero(t: String): String {
        if (Regex("""\d{1,3}([.,]\d{3})+""").matches(t)) return cardinal(t.replace(".", "").replace(",", "").toLongOrNull() ?: return t)
        val partes = t.split('.', ',')
        if (partes.size == 2 && partes.all { it.isNotEmpty() }) {
            val ent = partes[0].toLongOrNull() ?: return t
            val dec = partes[1]
            val decTexto = if (dec.startsWith("0")) dec.map { cardinal((it - '0').toLong()) }.joinToString(" ")
            else cardinal(dec.toLongOrNull() ?: return t)
            return cardinal(ent) + " coma " + decTexto
        }
        if (partes.size > 2) return partes.joinToString(" punto ") { p -> p.toLongOrNull()?.let(::cardinal) ?: p }
        if (t.length > 15) return t.map { cardinal((it - '0').toLong()) }.joinToString(" ")
        return cardinal(t.toLongOrNull() ?: return t)
    }

    private val UNIDADES = listOf("cero", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve",
        "diez", "once", "doce", "trece", "catorce", "quince", "dieciséis", "diecisiete", "dieciocho", "diecinueve",
        "veinte", "veintiuno", "veintidós", "veintitrés", "veinticuatro", "veinticinco", "veintiséis", "veintisiete",
        "veintiocho", "veintinueve")
    private val DECENAS = listOf("", "", "", "treinta", "cuarenta", "cincuenta", "sesenta", "setenta", "ochenta", "noventa")
    private val CENTENAS = listOf("", "ciento", "doscientos", "trescientos", "cuatrocientos", "quinientos",
        "seiscientos", "setecientos", "ochocientos", "novecientos")

    fun cardinal(n: Long): String {
        if (n < 0) return "menos " + cardinal(-n)
        if (n < 30) return UNIDADES[n.toInt()]
        if (n < 100) {
            val d = (n / 10).toInt(); val u = (n % 10).toInt()
            return if (u == 0) DECENAS[d] else DECENAS[d] + " y " + UNIDADES[u]
        }
        if (n < 1000) {
            if (n == 100L) return "cien"
            val c = (n / 100).toInt(); val r = n % 100
            return if (r == 0L) CENTENAS[c] else CENTENAS[c] + " " + cardinal(r)
        }
        if (n < 1_000_000) {
            val m = n / 1000; val r = n % 1000
            val miles = if (m == 1L) "mil" else apocopar(cardinal(m)) + " mil"
            return if (r == 0L) miles else "$miles ${cardinal(r)}"
        }
        if (n < 1_000_000_000_000) {
            val m = n / 1_000_000; val r = n % 1_000_000
            val mill = if (m == 1L) "un millón" else apocopar(cardinal(m)) + " millones"
            return if (r == 0L) mill else "$mill ${cardinal(r)}"
        }
        val b = n / 1_000_000_000_000; val r = n % 1_000_000_000_000
        val bill = if (b == 1L) "un billón" else apocopar(cardinal(b)) + " billones"
        return if (r == 0L) bill else "$bill ${cardinal(r)}"
    }

    /** «veintiuno mil» → «veintiún mil», «uno millones» → «un millones». */
    private fun apocopar(s: String) = when {
        s.endsWith("veintiuno") -> s.dropLast(3) + "ún"
        s.endsWith("uno") -> s.dropLast(1)
        else -> s
    }

    private val ORDINALES = listOf("", "primer", "segund", "tercer", "cuart", "quint", "sext", "séptim", "octav", "noven", "décim")
    fun ordinal(n: Long, femenino: Boolean): String =
        if (n in 1..10) ORDINALES[n.toInt()] + if (femenino) "a" else "o" else cardinal(n)

    fun romano(s: String): Long? {
        val v = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100, 'D' to 500, 'M' to 1000)
        val u = s.uppercase()
        if (u.isEmpty() || u.any { it !in v }) return null
        var total = 0
        for (i in u.indices) {
            val a = v.getValue(u[i]); val b = if (i + 1 < u.length) v.getValue(u[i + 1]) else 0
            total += if (a < b) -a else a
        }
        return total.toLong().takeIf { it > 0 && it < 4000 }
    }
}
