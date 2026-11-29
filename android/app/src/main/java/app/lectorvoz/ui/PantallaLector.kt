package app.lectorvoz.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.lectorvoz.Config
import app.lectorvoz.EstadoLectura
import app.lectorvoz.Fuente
import app.lectorvoz.Tema
import app.lectorvoz.LectorApp
import app.lectorvoz.voz.CatalogoVoces
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class Hoja { NINGUNA, INDICE, ASPECTO, VELOCIDAD, TEMPORIZADOR }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaLector(app: LectorApp, volver: () -> Unit, irAVoces: () -> Unit) {
    val e by app.lectura.estado.collectAsState()
    val c by app.ajustes.config.collectAsState()
    val libro = e.libro ?: return
    var hoja by remember { mutableStateOf(Hoja.NINGUNA) }
    val colores = LocalColoresLectura.current

    // Mantener la pantalla encendida mientras se lee, si el usuario lo quiere.
    val vista = LocalView.current
    DisposableEffect(c.pantallaEncendida, e.reproduciendo) {
        vista.keepScreenOn = c.pantallaEncendida && e.reproduciendo
        onDispose { vista.keepScreenOn = false }
    }

    Scaffold(
        containerColor = colores.fondo,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colores.fondo),
                navigationIcon = {
                    IconButton(onClick = volver, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver a la biblioteca")
                    }
                },
                title = {
                    Column {
                        Text(libro.titulo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text(e.datos?.titulo.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = colores.secundario)
                    }
                },
                actions = {
                    IconButton(onClick = { hoja = Hoja.INDICE }, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Índice de capítulos")
                    }
                    IconButton(onClick = { hoja = Hoja.ASPECTO }, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.Filled.TextFields, contentDescription = "Tamaño de letra y colores")
                    }
                },
            )
        },
        bottomBar = { Controles(app, e, c, { hoja = it }, irAVoces) },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) { Texto(app, e, c) }
    }

    val estadoHoja = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    if (hoja != Hoja.NINGUNA) {
        ModalBottomSheet(onDismissRequest = { hoja = Hoja.NINGUNA }, sheetState = estadoHoja) {
            when (hoja) {
                Hoja.INDICE -> Indice(e) { app.lectura.irACapitulo(it); hoja = Hoja.NINGUNA }
                Hoja.ASPECTO -> Column(Modifier.padding(horizontal = 24.dp).verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
                    OpcionesAspecto(app)
                }
                Hoja.VELOCIDAD -> Velocidad(app, c)
                Hoja.TEMPORIZADOR -> Temporizador(e) { app.lectura.temporizador(it); hoja = Hoja.NINGUNA }
                Hoja.NINGUNA -> {}
            }
        }
    }
}

/** Texto del capítulo: un elemento por párrafo, con la frase actual resaltada y subrayada. */
@Composable
private fun Texto(app: LectorApp, e: EstadoLectura, c: Config) {
    val datos = e.datos ?: run {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val colores = LocalColoresLectura.current
    val lista = rememberLazyListState()
    val alcance = rememberCoroutineScope()
    val frase = e.fraseActual
    var siguiendo by remember { mutableStateOf(true) }

    // Si el usuario desplaza el texto con el dedo, se deja de seguir la lectura hasta que lo pida.
    LaunchedEffect(lista) {
        lista.interactionSource.interactions.collect { if (it is DragInteraction.Start) siguiendo = false }
    }
    LaunchedEffect(e.reproduciendo) { if (e.reproduciendo) siguiendo = true }
    LaunchedEffect(e.capitulo) { lista.scrollToItem((frase?.parrafo ?: 0).let { if (it <= 1) 0 else it + 1 }) }
    LaunchedEffect(frase?.parrafo, siguiendo) {
        val p = frase?.parrafo ?: return@LaunchedEffect
        if (!c.seguirLectura || !siguiendo) return@LaunchedEffect
        val idx = p + 1   // el elemento 0 es la cabecera del capítulo
        val info = lista.layoutInfo
        val visible = info.visibleItemsInfo.firstOrNull { it.index == idx }
        val alto = info.viewportEndOffset - info.viewportStartOffset
        if (visible == null) lista.animateScrollToItem(idx, -alto / 4)
        else if (visible.offset + visible.size > alto * 0.8f || visible.offset < 0) lista.animateScrollBy((visible.offset - alto / 4).toFloat())
    }

    val estilo = MaterialTheme.typography.bodyLarge.copy(
        fontFamily = c.fuente.familia(), fontSize = c.tamañoLetra.sp, lineHeight = (c.tamañoLetra * c.interlineado).sp,
        color = colores.texto, letterSpacing = 0.01.em,
    )
    LazyColumn(state = lista, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(bottom = 16.dp)) {
                Text("Capítulo ${e.capitulo + 1} de ${e.libro?.titulosCapitulos?.size ?: 0}", color = colores.secundario,
                    style = MaterialTheme.typography.labelLarge)
                // Si el libro ya abre el capítulo con su propio encabezado, no se repite.
                val repetido = datos.parrafos.firstOrNull()?.let { it.titulo && it.texto.trim().equals(datos.titulo.trim(), true) } == true
                if (!repetido) Text(datos.titulo, style = estilo.copy(fontSize = (c.tamañoLetra * 1.35f).sp, fontWeight = FontWeight.Bold,
                    lineHeight = (c.tamañoLetra * 1.7f).sp), modifier = Modifier.semantics { heading() })
            }
        }
        itemsIndexed(datos.parrafos) { i, p ->
            val leyendo = frase?.parrafo == i
            val texto: AnnotatedString = if (leyendo && frase != null) buildAnnotatedString {
                val ini = frase.inicio.coerceIn(0, p.texto.length); val fin = frase.fin.coerceIn(ini, p.texto.length)
                append(p.texto.substring(0, ini))
                withStyle(SpanStyle(background = colores.resalte, color = colores.textoResalte, textDecoration = TextDecoration.Underline)) {
                    append(p.texto.substring(ini, fin))
                }
                append(p.texto.substring(fin))
            } else AnnotatedString(p.texto)
            Text(
                texto,
                style = if (p.titulo) estilo.copy(fontWeight = FontWeight.Bold, fontSize = (c.tamañoLetra * 1.15f).sp) else estilo,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = "Leer en voz alta desde aquí") { app.lectura.leerDesdeParrafo(i) }
                    .padding(vertical = (c.tamañoLetra * 0.35f).dp)
                    .semantics {
                        if (p.titulo) heading()
                        if (leyendo) stateDescription = "Leyendo"
                    },
            )
        }
        item {
            val total = e.libro?.titulosCapitulos?.size ?: 0
            Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))
                if (e.capitulo + 1 < total) OutlinedButton(onClick = { app.lectura.capituloSiguiente() }, modifier = Modifier.heightIn(min = 56.dp)) {
                    Text("Siguiente capítulo: ${e.libro?.titulosCapitulos?.getOrNull(e.capitulo + 1).orEmpty()}", maxLines = 2)
                } else Text("Fin del libro", style = MaterialTheme.typography.titleMedium, color = colores.secundario)
            }
        }
    }
    if (!siguiendo && frase != null) {
        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.BottomEnd) {
            SmallFloatingActionButton(onClick = { siguiendo = true; alcance.launch { lista.animateScrollToItem(frase.parrafo + 1, -200) } }) {
                Icon(Icons.Filled.MyLocation, contentDescription = "Ir a la frase que se está leyendo")
            }
        }
    }
}

@Composable
private fun Controles(app: LectorApp, e: EstadoLectura, c: Config, abrir: (Hoja) -> Unit, irAVoces: () -> Unit) {
    val l = app.lectura
    val total = e.libro?.titulosCapitulos?.size ?: 0
    val rendimiento by l.rendimiento.collectAsState()
    Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
            // Estado: progreso del libro, voz preparándose, avisos
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) {}) {
                LinearProgressIndicator(progress = { e.progresoLibro }, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Text("${(e.progresoLibro * 100).roundToInt()} %", style = MaterialTheme.typography.labelLarge)
            }
            val aviso = when {
                e.preparandoVoz -> "Preparando la voz…"
                e.aviso != null -> e.aviso
                e.finTemporizador > 0 -> "Se detendrá a las " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(e.finTemporizador))
                e.pararAlFinalDelCapitulo -> "Se detendrá al terminar el capítulo"
                else -> null
            }
            if (aviso != null) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                    if (e.preparandoVoz) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
                    Text(aviso, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    if (e.aviso != null) TextButton(onClick = l::borrarAviso) { Text("Cerrar") }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
            ) {
                val grande = IconButtonDefaults.filledTonalIconButtonColors()
                FilledTonalIconButton(onClick = l::capituloAnterior, enabled = e.capitulo > 0, modifier = Modifier.size(52.dp), colors = grande) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Capítulo anterior")
                }
                FilledTonalIconButton(onClick = { l.saltarFrases(-1) }, modifier = Modifier.size(60.dp)) {
                    Icon(Icons.Filled.FastRewind, contentDescription = "Frase anterior", modifier = Modifier.size(30.dp))
                }
                FilledIconButton(onClick = l::alternar, modifier = Modifier.size(80.dp)) {
                    Icon(if (e.reproduciendo) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (e.reproduciendo) "Pausar la lectura" else "Leer en voz alta",
                        modifier = Modifier.size(44.dp))
                }
                FilledTonalIconButton(onClick = { l.saltarFrases(1) }, modifier = Modifier.size(60.dp)) {
                    Icon(Icons.Filled.FastForward, contentDescription = "Frase siguiente", modifier = Modifier.size(30.dp))
                }
                FilledTonalIconButton(onClick = l::capituloSiguiente, enabled = e.capitulo + 1 < total, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Capítulo siguiente")
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val nombreVoz = CatalogoVoces.porId(c.motor)?.nombre ?: "Sistema"
                val temporizador = e.finTemporizador > 0 || e.pararAlFinalDelCapitulo
                Chip(Icons.Filled.Speed, formatoVeces(c.velocidad), "Velocidad de lectura: ${formatoVeces(c.velocidad)}") { abrir(Hoja.VELOCIDAD) }
                Chip(Icons.Filled.Timer, if (temporizador) "Activo" else "Dormir",
                    if (temporizador) "Temporizador activo" else "Temporizador para dejar de leer") { abrir(Hoja.TEMPORIZADOR) }
                Chip(Icons.Filled.RecordVoiceOver, nombreVoz, "Voz: $nombreVoz. Cambiar de voz", irAVoces)
            }
            if (rendimiento in 0.01f..1.15f && e.reproduciendo && CatalogoVoces.porId(c.motor) != null) {
                Text("La voz va justa en este teléfono: baja la calidad o elige una voz Piper en «Voz».",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Chip(
    icono: androidx.compose.ui.graphics.vector.ImageVector, texto: String, descripcion: String, accion: () -> Unit,
) {
    AssistChip(
        onClick = accion,
        label = { Text(texto, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(icono, null) },
        modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = descripcion },
    )
}

@Composable
private fun Indice(e: EstadoLectura, ir: (Int) -> Unit) {
    val titulos = e.libro?.titulosCapitulos.orEmpty()
    val lista = rememberLazyListState()
    LaunchedEffect(Unit) { lista.scrollToItem((e.capitulo - 2).coerceAtLeast(0)) }
    Column {
        Text("Índice", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() })
        LazyColumn(state = lista, modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
            itemsIndexed(titulos) { i, t ->
                val actual = i == e.capitulo
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .background(if (actual) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
                        .clickable(onClickLabel = "Ir a este capítulo") { ir(i) }
                        .padding(horizontal = 24.dp, vertical = 8.dp)
                        .semantics(mergeDescendants = true) { if (actual) stateDescription = "Capítulo actual" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(40.dp))
                    Text(t, style = MaterialTheme.typography.bodyLarge, fontWeight = if (actual) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun Velocidad(app: LectorApp, c: Config) {
    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        Text("Velocidad de lectura", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        FilaDeslizador("Velocidad", c.velocidad, 0.5f..2.5f, pasos = 39, formato = ::formatoVeces) { v ->
            app.ajustes.cambiar { it.copy(velocidad = (v * 20).roundToInt() / 20f) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (v in listOf(0.8f, 1f, 1.25f, 1.5f, 2f)) {
                OutlinedButton(onClick = { app.ajustes.cambiar { it.copy(velocidad = v) } }, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(4.dp)) { Text(formatoVeces(v)) }
            }
        }
    }
}

@Composable
private fun Temporizador(e: EstadoLectura, elegir: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        Text("Dejar de leer…", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(8.dp))
        for ((min, txt) in listOf(15 to "Dentro de 15 minutos", 30 to "Dentro de 30 minutos", 45 to "Dentro de 45 minutos",
            60 to "Dentro de 1 hora", 90 to "Dentro de 1 hora y media", -1 to "Al terminar este capítulo")) {
            TextButton(onClick = { elegir(min) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(txt, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth())
            }
        }
        if (e.finTemporizador > 0 || e.pararAlFinalDelCapitulo)
            OutlinedButton(onClick = { elegir(0) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Quitar el temporizador") }
    }
}

/** Opciones de aspecto del texto (se usan en el lector y en Ajustes). */
@Composable
fun OpcionesAspecto(app: LectorApp) {
    val c by app.ajustes.config.collectAsState()
    Encabezado("Texto")
    FilaDeslizador("Tamaño de letra", c.tamañoLetra, 14f..40f, pasos = 25, formato = { "${it.roundToInt()} pt" }) { v ->
        app.ajustes.cambiar { it.copy(tamañoLetra = v.roundToInt().toFloat()) }
    }
    FilaDeslizador("Interlineado", c.interlineado, 1.2f..2.2f, pasos = 9, formato = { String.format(java.util.Locale.forLanguageTag("es"), "%.1f", it) }) { v ->
        app.ajustes.cambiar { it.copy(interlineado = (v * 10).roundToInt() / 10f) }
    }
    Encabezado("Tipo de letra")
    GrupoOpciones(Fuente.entries, c.fuente, { it.etiqueta }) { f -> app.ajustes.cambiar { it.copy(fuente = f) } }
    Encabezado("Colores")
    GrupoOpciones(Tema.entries, c.tema, { it.etiqueta }) { t -> app.ajustes.cambiar { it.copy(tema = t) } }
    Encabezado("Durante la lectura")
    FilaInterruptor("Seguir la frase que se lee", "Desplaza el texto solo para que la frase leída siempre se vea", c.seguirLectura) { v ->
        app.ajustes.cambiar { it.copy(seguirLectura = v) }
    }
    FilaInterruptor("Mantener la pantalla encendida", "Mientras se lee en voz alta (gasta más batería)", c.pantallaEncendida) { v ->
        app.ajustes.cambiar { it.copy(pantallaEncendida = v) }
    }
}

@Composable
fun EsperarYHacer(ms: Long, accion: () -> Unit) { LaunchedEffect(Unit) { delay(ms); accion() } }
