package app.lectorvoz.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.lectorvoz.BuildConfig
import app.lectorvoz.LectorApp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaAjustes(app: LectorApp, volver: () -> Unit) {
    val c by app.ajustes.config.collectAsState()
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Ajustes", fontWeight = FontWeight.Bold) },
            navigationIcon = { IconButton(onClick = volver, modifier = Modifier.size(56.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
        )
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            OpcionesAspecto(app)
            Encabezado("Pronunciación")
            FilaInterruptor(
                "Leer números y abreviaturas con naturalidad",
                "«Sr.» → señor, «1.º» → primero, «capítulo IV» → capítulo cuatro, rayas de diálogo como pausas",
                c.normalizarTexto,
            ) { v -> app.ajustes.cambiar { it.copy(normalizarTexto = v) } }
            Encabezado("Espacio")
            Text("Voces descargadas: ${app.voces.espacioUsadoMb()} MB · Libros: ${app.biblioteca.libros.value.size}",
                style = MaterialTheme.typography.bodyLarge)
            Encabezado("Acerca de")
            Text(
                "Lector Voz ${BuildConfig.VERSION_NAME}\n\n" +
                    "Todo funciona en el teléfono: los libros y la voz no salen del dispositivo. " +
                    "Solo se usa internet para descargar las voces.\n\n" +
                    "Software libre usado: sherpa-onnx y ONNX Runtime (Apache 2.0), piper-phonemize y espeak-ng (GPL 3), " +
                    "voces Piper (licencias de cada voz: CC0, CC BY, Apache…), Supertonic 3 (OpenRAIL-M), " +
                    "PdfBox-Android (Apache 2.0), jsoup (MIT), Apache Commons Compress (Apache 2.0).",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}
