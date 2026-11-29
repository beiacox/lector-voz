package app.lectorvoz.voz

enum class TipoVoz { PIPER, SUPERTONIC }

/** Voz neuronal descargable (modelos de sherpa-onnx en GitHub). */
data class VozDescargable(
    val id: String,
    val nombre: String,
    val acento: String,
    val descripcion: String,
    val tipo: TipoVoz,
    val archivo: String,          // nombre del .tar.bz2 en la versión «tts-models»
    val megas: Int,
    val naturalidad: Int,         // 1–5, para orientar al usuario
    val rapidez: Int,             // 1–5 en el OnePlus 8
    val hablantes: List<String> = emptyList(),
    val espeak: String = "es",    // idioma para los fonemas (Piper)
) {
    val url get() = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/$archivo"
}

object CatalogoVoces {
    val SUPERTONIC = VozDescargable(
        id = "supertonic3", nombre = "Supertonic 3", acento = "Español (y 30 idiomas más)",
        descripcion = "La más natural y expresiva. 10 voces (5 femeninas y 5 masculinas). " +
            "Gasta más batería; en el OnePlus 8 va bien con calidad 4–5.",
        tipo = TipoVoz.SUPERTONIC, archivo = "sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2",
        megas = 129, naturalidad = 5, rapidez = 3,
        hablantes = listOf("Femenina 1", "Femenina 2", "Femenina 3", "Femenina 4", "Femenina 5",
            "Masculina 1", "Masculina 2", "Masculina 3", "Masculina 4", "Masculina 5"),
    )

    val TODAS: List<VozDescargable> = listOf(
        SUPERTONIC,
        VozDescargable(
            "piper-es_MX-claude-high", "Claude", "México (latinoamericano)",
            "Voz Piper de alta calidad, clara y pausada. Muy rápida y de bajo consumo.",
            TipoVoz.PIPER, "vits-piper-es_MX-claude-high.tar.bz2", 67, 4, 5, espeak = "es-419",
        ),
        VozDescargable(
            "piper-es_AR-daniela-high", "Daniela", "Argentina (femenina)",
            "Voz femenina de alta calidad con acento rioplatense.",
            TipoVoz.PIPER, "vits-piper-es_AR-daniela-high.tar.bz2", 116, 4, 4, espeak = "es-419",
        ),
        VozDescargable(
            "piper-es_MX-ald-medium", "Ald", "México (latinoamericano)",
            "Voz Piper de calidad media, ligera y muy rápida.",
            TipoVoz.PIPER, "vits-piper-es_MX-ald-medium.tar.bz2", 67, 3, 5, espeak = "es-419",
        ),
        VozDescargable(
            "piper-es_ES-davefx-medium", "Davefx", "España (masculina)",
            "Tono de narrador de documental, buena para audiolibros.",
            TipoVoz.PIPER, "vits-piper-es_ES-davefx-medium.tar.bz2", 67, 4, 5,
        ),
        VozDescargable(
            "piper-es_ES-sharvard-medium", "Sharvard", "España (masculina y femenina)",
            "Dos hablantes en un mismo modelo.",
            TipoVoz.PIPER, "vits-piper-es_ES-sharvard-medium.tar.bz2", 80, 3, 5,
            hablantes = listOf("Masculina", "Femenina"),
        ),
        VozDescargable(
            "piper-es_ES-miro-high", "Miro", "España",
            "Voz Piper de alta calidad.",
            TipoVoz.PIPER, "vits-piper-es_ES-miro-high.tar.bz2", 67, 4, 4,
        ),
    )

    fun porId(id: String) = TODAS.firstOrNull { it.id == id }

    /** Idiomas de Supertonic 3 (código ISO 639-1). Para libros en otros idiomas se usa «es». */
    val IDIOMAS_SUPERTONIC = setOf(
        "ar", "bg", "hr", "cs", "da", "nl", "en", "et", "fi", "fr", "de", "el", "hi", "hu", "id", "it",
        "ja", "ko", "lv", "lt", "pl", "pt", "ro", "ru", "sk", "sl", "es", "sv", "tr", "uk", "vi",
    )
}
