package app.lectorvoz.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lectorvoz.LectorApp
import app.lectorvoz.libro.LibroMeta
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaBiblioteca(
    app: LectorApp,
    libros: List<LibroMeta>,
    hayVozNatural: Boolean,
    abrir: (id: String, leerYa: Boolean) -> Unit,
    añadir: () -> Unit,
    irAVoces: () -> Unit,
    irAAjustes: () -> Unit,
) {
    var aBorrar by remember { mutableStateOf<LibroMeta?>(null) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Mis libros", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = irAVoces, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.Filled.RecordVoiceOver, contentDescription = "Voces de lectura")
                    }
                    IconButton(onClick = irAAjustes, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.Filled.Settings, contentDescription = "Ajustes")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = añadir,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Añadir libro", style = MaterialTheme.typography.titleMedium) },
            )
        },
    ) { pad ->
        val reciente = libros.filter { it.ultimaLectura > 0 }.maxByOrNull { it.ultimaLectura }
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!hayVozNatural) item { AvisoVoz(irAVoces) }
            if (reciente != null) item { Continuar(app, reciente) { abrir(reciente.id, true) } }
            if (libros.isEmpty()) item { Vacio(añadir) }
            else {
                item { Encabezado("Biblioteca (${libros.size})") }
                items(libros, key = { it.id }) { l -> FilaLibro(app, l, { abrir(l.id, false) }, { aBorrar = l }) }
            }
        }
    }

    aBorrar?.let { l ->
        AlertDialog(
            onDismissRequest = { aBorrar = null },
            title = { Text("¿Quitar «${l.titulo}»?") },
            text = { Text("Se borrará de la biblioteca junto con la posición de lectura. El archivo original no se toca.") },
            confirmButton = { TextButton(onClick = { app.lectura.estado.value.libro?.takeIf { it.id == l.id }?.let { app.lectura.cerrar() }; app.biblioteca.eliminar(l.id); aBorrar = null }) { Text("Quitar") } },
            dismissButton = { TextButton(onClick = { aBorrar = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun AvisoVoz(irAVoces: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp)) {
            Text("Consigue una voz más natural", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("Descarga una voz neuronal en español (funciona sin internet una vez descargada). " +
                "Ahora se usa la voz del sistema.", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            Button(onClick = irAVoces, modifier = Modifier.heightIn(min = 52.dp)) {
                Icon(Icons.Filled.RecordVoiceOver, null); Spacer(Modifier.width(8.dp)); Text("Elegir una voz")
            }
        }
    }
}

@Composable
private fun Continuar(app: LectorApp, l: LibroMeta, seguir: () -> Unit) {
    val e by app.lectura.estado.collectAsState()
    val sonando = e.reproduciendo && e.libro?.id == l.id
    val pct = (l.progreso() * 100).roundToInt()
    val cap = l.titulosCapitulos.getOrNull(l.posicion.capitulo).orEmpty()
    ElevatedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Portada(app.biblioteca.portada(l.id), l.titulo, 72.dp)
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text("Seguir leyendo", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(l.titulo, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (cap.isNotEmpty()) Text(cap, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { l.progreso() }, modifier = Modifier.fillMaxWidth())
                Text("$pct % leído", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (sonando) Button(onClick = { app.lectura.pausar() }, modifier = Modifier.heightIn(min = 52.dp)) {
                        Icon(Icons.Filled.Pause, null); Spacer(Modifier.width(8.dp)); Text("Pausar")
                    } else Button(onClick = seguir, modifier = Modifier.heightIn(min = 52.dp).semantics { contentDescription = "Seguir escuchando ${l.titulo}" }) {
                        Icon(Icons.Filled.Headphones, null); Spacer(Modifier.width(8.dp)); Text("Seguir escuchando")
                    }
                    if (sonando) androidx.compose.material3.OutlinedButton(onClick = seguir, modifier = Modifier.heightIn(min = 52.dp)) { Text("Abrir") }
                }
            }
        }
    }
}

@Composable
private fun Vacio(añadir: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(96.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("Aún no tienes libros", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("Puedes abrir EPUB, PDF, TXT, FB2, DOCX, HTML y Markdown.\nTambién desde el gestor de archivos con «Abrir con… Lector Voz».",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Button(onClick = añadir, modifier = Modifier.heightIn(min = 56.dp)) {
            Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text("Añadir mi primer libro", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun FilaLibro(app: LectorApp, l: LibroMeta, abrir: () -> Unit, borrar: () -> Unit) {
    val pct = (l.progreso() * 100).roundToInt()
    var menu by remember { mutableStateOf(false) }
    val descripcion = buildString {
        append(l.titulo)
        if (l.autor.isNotBlank()) append(", de ").append(l.autor)
        append(". ").append(if (l.ultimaLectura == 0L) "Sin empezar" else "$pct % leído")
        append(". ").append(l.formato).append(", ").append(l.titulosCapitulos.size).append(" capítulos")
    }
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .semantics(mergeDescendants = true) {
                    contentDescription = descripcion
                    customActions = listOf(CustomAccessibilityAction("Quitar de la biblioteca") { borrar(); true })
                }
                .clickable(onClickLabel = "Abrir el libro", onClick = abrir)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Portada(app.biblioteca.portada(l.id), l.titulo, 56.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(l.titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (l.autor.isNotBlank()) Text(l.autor, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { l.progreso() }, modifier = Modifier.fillMaxWidth())
                Text("${l.formato} · ${if (l.ultimaLectura == 0L) "sin empezar" else "$pct %"}", style = MaterialTheme.typography.bodySmall)
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Más opciones de ${l.titulo}")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Quitar de la biblioteca") }, leadingIcon = { Icon(Icons.Filled.Delete, null) },
                        onClick = { menu = false; borrar() })
                }
            }
        }
    }
}

/** Diálogo de importación: progreso o error, anunciado por TalkBack. */
@Composable
fun DialogoImportacion(estado: LectorApp.Importacion, cerrar: () -> Unit) {
    if (estado.listo != null) return
    AlertDialog(
        onDismissRequest = { if (estado.error != null) cerrar() },
        title = { Text(if (estado.error != null) "No se pudo abrir" else "Preparando el libro…") },
        text = {
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                if (estado.error != null) Text(estado.error, style = MaterialTheme.typography.bodyLarge)
                else {
                    Text("Extrayendo el texto (${(estado.progreso * 100).roundToInt()} %)", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(progress = { estado.progreso }, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = { if (estado.error != null) TextButton(onClick = cerrar) { Text("Entendido") } },
    )
}
