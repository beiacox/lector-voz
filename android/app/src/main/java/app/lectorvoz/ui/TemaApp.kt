package app.lectorvoz.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import app.lectorvoz.Fuente
import app.lectorvoz.Tema

/** Colores del texto del libro: fondo, letra y resaltado de la frase que se está leyendo. */
data class ColoresLectura(val fondo: Color, val texto: Color, val resalte: Color, val textoResalte: Color, val secundario: Color)

val LocalColoresLectura = staticCompositionLocalOf { ColoresLectura(Color.White, Color.Black, Color(0xFFFFE082), Color.Black, Color.DarkGray) }

// Todos los pares texto/fondo superan 7:1 (WCAG AAA) salvo los secundarios (≥ 4,5:1).
private val CLARO = lightColorScheme(
    primary = Color(0xFF1B4F9C), onPrimary = Color.White,
    primaryContainer = Color(0xFFD7E3FF), onPrimaryContainer = Color(0xFF001A40),
    secondaryContainer = Color(0xFFE3E8F4), onSecondaryContainer = Color(0xFF1A1F2B),
    background = Color(0xFFFFFFFF), onBackground = Color(0xFF1A1A1A),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1A1A1A),
    surfaceVariant = Color(0xFFE9ECF2), onSurfaceVariant = Color(0xFF3E4450),
    surfaceContainer = Color(0xFFF1F3F8), surfaceContainerHigh = Color(0xFFE9ECF2),
    error = Color(0xFFB3261E),
)
private val SEPIA = lightColorScheme(
    primary = Color(0xFF7A4A12), onPrimary = Color.White,
    primaryContainer = Color(0xFFF2D9B3), onPrimaryContainer = Color(0xFF2B1700),
    secondaryContainer = Color(0xFFEADFC8), onSecondaryContainer = Color(0xFF2E2416),
    background = Color(0xFFF6EEDC), onBackground = Color(0xFF3A2C1E),
    surface = Color(0xFFF6EEDC), onSurface = Color(0xFF3A2C1E),
    surfaceVariant = Color(0xFFEADFC8), onSurfaceVariant = Color(0xFF55452F),
    surfaceContainer = Color(0xFFEFE4CC), surfaceContainerHigh = Color(0xFFE8DABD),
)
private val OSCURO = darkColorScheme(
    primary = Color(0xFFAAC7FF), onPrimary = Color(0xFF002F66),
    primaryContainer = Color(0xFF0E4588), onPrimaryContainer = Color(0xFFD7E3FF),
    secondaryContainer = Color(0xFF333A48), onSecondaryContainer = Color(0xFFDDE3F2),
    background = Color(0xFF121212), onBackground = Color(0xFFE8E8E8),
    surface = Color(0xFF121212), onSurface = Color(0xFFE8E8E8),
    surfaceVariant = Color(0xFF2B2F36), onSurfaceVariant = Color(0xFFC3C8D2),
    surfaceContainer = Color(0xFF1C1E22), surfaceContainerHigh = Color(0xFF26292E),
)
private val CONTRASTE = darkColorScheme(
    primary = Color(0xFFFFE600), onPrimary = Color.Black,
    primaryContainer = Color(0xFFFFE600), onPrimaryContainer = Color.Black,
    secondaryContainer = Color(0xFF000000), onSecondaryContainer = Color.White,
    background = Color.Black, onBackground = Color.White,
    surface = Color.Black, onSurface = Color.White,
    surfaceVariant = Color(0xFF1A1A1A), onSurfaceVariant = Color.White,
    surfaceContainer = Color(0xFF0D0D0D), surfaceContainerHigh = Color(0xFF1A1A1A),
    outline = Color.White, outlineVariant = Color(0xFFBDBDBD),
)

fun Tema.efectivo(oscuroSistema: Boolean) = if (this == Tema.SISTEMA) (if (oscuroSistema) Tema.OSCURO else Tema.CLARO) else this

fun Tema.esOscuro(oscuroSistema: Boolean) = efectivo(oscuroSistema).let { it == Tema.OSCURO || it == Tema.CONTRASTE }

@Composable
fun TemaApp(tema: Tema, contenido: @Composable () -> Unit) {
    val t = tema.efectivo(isSystemInDarkTheme())
    val (esquema: ColorScheme, lectura) = when (t) {
        Tema.SEPIA -> SEPIA to ColoresLectura(Color(0xFFF6EEDC), Color(0xFF3A2C1E), Color(0xFFE9C46A), Color(0xFF1F1408), Color(0xFF6B5840))
        Tema.OSCURO -> OSCURO to ColoresLectura(Color(0xFF121212), Color(0xFFE8E8E8), Color(0xFF5C4B00), Color(0xFFFFF4C2), Color(0xFFB0B0B0))
        Tema.CONTRASTE -> CONTRASTE to ColoresLectura(Color.Black, Color.White, Color(0xFFFFE600), Color.Black, Color(0xFFE0E0E0))
        else -> CLARO to ColoresLectura(Color.White, Color(0xFF1A1A1A), Color(0xFFFFE082), Color(0xFF1A1A1A), Color(0xFF555555))
    }
    CompositionLocalProvider(LocalColoresLectura provides lectura) {
        MaterialTheme(colorScheme = esquema, content = contenido)
    }
}

fun Fuente.familia() = when (this) {
    Fuente.SERIF -> FontFamily.Serif
    Fuente.SANS -> FontFamily.SansSerif
    Fuente.MONO -> FontFamily.Monospace
}
