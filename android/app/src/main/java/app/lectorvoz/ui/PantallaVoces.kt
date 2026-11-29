package app.lectorvoz.ui

import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.lectorvoz.Config
import app.lectorvoz.LectorApp
import app.lectorvoz.voz.CatalogoVoces
import app.lectorvoz.voz.TipoVoz
import app.lectorvoz.voz.VozDescargable
import java.util.Locale
import kotlin.math.roundToInt

private const val MUESTRA = "Hola. Soy tu lector de libros. Era una tarde tranquila de domingo, y el sol se escondía despacio detrás de las montañas. ¿Te leo un capítulo?"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaVoces(app: LectorApp, volver: () -> Unit) {
    val c by app.ajustes.config.collectAsState()
    val instaladas by app.voces.instaladas.collectAsState()
    val descargas by app.voces.descargas.collectAsState()
    val errores by app.voces.errores.collectAsState()
    val rendimiento by app.lectura.rendimiento.collectAsState()
    var muestra by rememberSaveable { mutableStateOf(MUESTRA) }
    var aBorrar by remember { mutableStateOf<VozDescargable?>(null) }
    val vozActual = CatalogoVoces.porId(c.motor)?.takeIf { it.id in instaladas }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Voces de lectura", fontWeight = FontWeight.Bold) },
            navigationIcon = { IconButton(onClick = volver, modifier = Modifier.size(56.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
        )
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Voz en uso", style = MaterialTheme.typography.labelLarge)
                        Text(vozActual?.let { "${it.nombre} · ${it.acento}" } ?: "Voz del sistema",
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (vozActual != null && rendimiento > 0f) {
                            val txt = String.format(Locale.forLanguageTag("es"), "%.1f", rendimiento)
                            Text(
                                if (rendimiento >= 1.5f) "Genera la voz $txt veces más rápido de lo que habla: va sobrada."
                                else if (rendimiento >= 1.1f) "Genera la voz $txt veces más rápido de lo que habla: va justa."
                                else "Genera la voz más despacio de lo que habla ($txt×): baja la calidad o usa una voz Piper.",
                                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(muestra, { muestra = it }, label = { Text("Texto de prueba") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { app.lectura.probarVoz(muestra) }, modifier = Modifier.heightIn(min = 52.dp)) {
                            Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text("Escuchar la voz en uso")
                        }
                    }
                }
            }
            if (vozActual != null) item { PruebaVelocidad(app, c) }
            item { AjustesVoz(app, c, vozActual) }
            item {
                Encabezado("Voces naturales (sin conexión)")
                Text("Se descargan una vez y funcionan sin internet. Para el OnePlus 8 se recomienda Supertonic 3 " +
                    "(la más natural) o Claude / Sharvard si se prefiere ahorrar batería.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(CatalogoVoces.TODAS, key = { it.id }) { v ->
                TarjetaVoz(
                    v, instalada = v.id in instaladas, enUso = c.motor == v.id, progreso = descargas[v.id], error = errores[v.id],
                    descargar = { app.voces.descargar(v) }, cancelar = { app.voces.cancelar(v.id) },
                    usar = { app.ajustes.cambiar { it.copy(motor = v.id, hablante = 0) } },
                    probar = {
                        if (c.motor != v.id) app.ajustes.cambiar { it.copy(motor = v.id, hablante = 0) }
                        app.lectura.probarVoz(muestra)
                    },
                    borrar = { aBorrar = v },
                )
            }
            item { VozSistema(app, c, muestra) }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    aBorrar?.let { v ->
        AlertDialog(
            onDismissRequest = { aBorrar = null },
            title = { Text("¿Borrar la voz ${v.nombre}?") },
            text = { Text("Se liberarán unos ${v.megas} MB. Puedes volver a descargarla cuando quieras.") },
            confirmButton = {
                TextButton(onClick = {
                    if (c.motor == v.id) app.ajustes.cambiar { it.copy(motor = "sistema") }
                    app.voces.eliminar(v.id); aBorrar = null
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { aBorrar = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun PruebaVelocidad(app: LectorApp, c: Config) {
    val m by app.lectura.medicion.collectAsState()
    val midiendo by app.lectura.midiendo.collectAsState()
    val es = Locale.forLanguageTag("es")
    Card {
        Column(Modifier.padding(16.dp)) {
            Text("¿Va bien esta voz en mi teléfono?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Genera cinco frases de novela con la voz y la calidad actuales y mide la velocidad. Tarda unos segundos.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { app.lectura.medirRendimiento() }, enabled = !midiendo, modifier = Modifier.heightIn(min = 52.dp)) {
                Text(if (midiendo) "Midiendo…" else "Medir velocidad en este teléfono")
            }
            m?.let { r ->
                val total = String.format(es, "%.1f", r.veces)
                val peor = String.format(es, "%.1f", r.peorFrase)
                val veredicto = when {
                    r.peorFrase >= 1.5f -> "Va sobrada: lectura fluida sin pausas."
                    r.veces >= 1.3f -> "Va bien: la síntesis adelantada cubre las frases cortas más lentas."
                    r.veces >= 1.0f -> "Va justa: puede haber pequeñas pausas." +
                        if (r.pasos != null && r.pasos > 3) " Baja la calidad a ${r.pasos - 1}." else " Prueba una voz Piper."
                    else -> "No da abasto: " + if (r.pasos != null && r.pasos > 2) "baja la calidad o usa una voz Piper." else "usa una voz Piper."
                }
                Text(
                    "${r.voz}${r.pasos?.let { " · calidad $it" } ?: ""} · ${r.hilos} núcleos: genera $total veces más rápido que el habla " +
                        "(la frase más lenta, $peor×). $veredicto",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@Composable
private fun AjustesVoz(app: LectorApp, c: Config, voz: VozDescargable?) {
    Column {
        Encabezado("Ajustes de la voz")
        FilaDeslizador("Velocidad", c.velocidad, 0.5f..2.5f, pasos = 39, formato = ::formatoVeces) { v ->
            app.ajustes.cambiar { it.copy(velocidad = (v * 20).roundToInt() / 20f) }
        }
        if (voz == null) {
            FilaDeslizador("Tono", c.tono, 0.5f..1.5f, pasos = 19, formato = ::formatoVeces) { v ->
                app.ajustes.cambiar { it.copy(tono = (v * 20).roundToInt() / 20f) }
            }
        }
        if (voz != null && voz.hablantes.isNotEmpty()) {
            Text("Hablante", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                voz.hablantes.forEachIndexed { i, nombre ->
                    val sel = c.hablante == i
                    if (sel) Button(onClick = {}, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "$nombre, elegida" }) { Text(nombre) }
                    else OutlinedButton(onClick = { app.ajustes.cambiar { it.copy(hablante = i) } }, modifier = Modifier.heightIn(min = 48.dp)) { Text(nombre) }
                }
            }
        }
        if (voz?.tipo == TipoVoz.SUPERTONIC) {
            FilaDeslizador("Calidad (pasos de síntesis)", c.pasos.toFloat(), 2f..10f, pasos = 7,
                formato = { n -> "${n.roundToInt()}" + when { n < 3.5f -> " · rápida"; n < 6.5f -> " · equilibrada"; else -> " · máxima" } }) { v ->
                app.ajustes.cambiar { it.copy(pasos = v.roundToInt()) }
            }
            Text("Más pasos = voz más pulida pero más trabajo para el procesador. En el OnePlus 8 se recomienda 4.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilaDeslizador("Pausa entre frases", c.pausaFrase.toFloat(), 0f..600f, pasos = 11, formato = { "${it.roundToInt()} ms" }) { v ->
            app.ajustes.cambiar { it.copy(pausaFrase = (v / 50).roundToInt() * 50) }
        }
        FilaDeslizador("Pausa entre párrafos", c.pausaParrafo.toFloat(), 0f..1500f, pasos = 14, formato = { "${it.roundToInt()} ms" }) { v ->
            app.ajustes.cambiar { it.copy(pausaParrafo = (v / 100).roundToInt() * 100) }
        }
        if (voz != null) {
            Text("Núcleos del procesador para la voz", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (h in listOf(2, 3, 4)) {
                    val sel = c.hilos == h
                    val txt = "$h" + if (h == 4) " (recomendado)" else ""
                    if (sel) Button(onClick = {}, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "$h núcleos, elegido" }) { Text(txt) }
                    else OutlinedButton(onClick = { app.ajustes.cambiar { it.copy(hilos = h) } }, modifier = Modifier.heightIn(min = 48.dp)) { Text(txt) }
                }
            }
            Text("El Snapdragon 865 tiene 4 núcleos rápidos: con 4 la voz va más fluida; con 2 gasta menos batería.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TarjetaVoz(
    v: VozDescargable, instalada: Boolean, enUso: Boolean, progreso: Float?, error: String?,
    descargar: () -> Unit, cancelar: () -> Unit, usar: () -> Unit, probar: () -> Unit, borrar: () -> Unit,
) {
    Card(
        colors = if (enUso) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(v.nombre, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(v.acento, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (enUso) Icon(Icons.Filled.CheckCircle, contentDescription = "En uso", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(v.descripcion, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            Text("Naturalidad ${"★".repeat(v.naturalidad)}${"☆".repeat(5 - v.naturalidad)} · Rapidez ${"★".repeat(v.rapidez)}${"☆".repeat(5 - v.rapidez)} · ${v.megas} MB",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.semantics { contentDescription = "Naturalidad ${v.naturalidad} de 5. Rapidez ${v.rapidez} de 5. Tamaño ${v.megas} megas." })
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite })
            Spacer(Modifier.height(10.dp))
            when {
                progreso != null -> Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    Text("Descargando… ${(progreso * 100).roundToInt()} %", style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(progress = { progreso }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                    OutlinedButton(onClick = cancelar, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancelar descarga") }
                }
                !instalada -> Button(onClick = descargar, modifier = Modifier.heightIn(min = 52.dp)) {
                    Icon(Icons.Filled.Download, null); Spacer(Modifier.width(8.dp)); Text("Descargar (${v.megas} MB)")
                }
                else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!enUso) Button(onClick = usar, modifier = Modifier.heightIn(min = 52.dp)) { Text("Usar esta voz") }
                    OutlinedButton(onClick = probar, modifier = Modifier.heightIn(min = 52.dp)) {
                        Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("Probar")
                    }
                    IconButton(onClick = borrar, modifier = Modifier.size(52.dp)) { Icon(Icons.Filled.Delete, contentDescription = "Borrar la voz ${v.nombre}") }
                }
            }
        }
    }
}

@Composable
private fun VozSistema(app: LectorApp, c: Config, muestra: String) {
    val ctx = LocalContext.current
    var voces by remember { mutableStateOf<List<Voice>>(emptyList()) }
    var motorSistema by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) {
        var tts: TextToSpeech? = null
        tts = TextToSpeech(ctx) { ok ->
            if (ok == TextToSpeech.SUCCESS) {
                val t = tts ?: return@TextToSpeech
                motorSistema = t.defaultEngine
                voces = runCatching { t.voices.orEmpty().filter { it.locale.language == "es" && !it.isNetworkConnectionRequired }
                    .sortedWith(compareBy({ it.locale.country }, { -it.quality }, { it.name })) }.getOrDefault(emptyList())
            }
        }
        onDispose { tts?.shutdown() }
    }
    val enUso = c.motor == "sistema"
    Card(colors = if (enUso) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.cardColors()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Voz del sistema", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(motorSistema?.let { "Motor: $it" } ?: "Sin motor de voz instalado", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (enUso) Icon(Icons.Filled.CheckCircle, contentDescription = "En uso", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            }
            Text("No ocupa espacio y gasta poca batería. Con «Speech Services by Google» y la voz española " +
                "descargada suena bien, aunque menos natural que las voces neuronales.", style = MaterialTheme.typography.bodyMedium)
            if (voces.isNotEmpty()) {
                Text("Voces en español instaladas", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val auto = c.vozSistema.isEmpty()
                    if (auto) Button(onClick = {}, modifier = Modifier.heightIn(min = 48.dp)) { Text("Automática") }
                    else OutlinedButton(onClick = { app.ajustes.cambiar { it.copy(vozSistema = "") } }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Automática") }
                    voces.forEachIndexed { i, v ->
                        val nombre = "${v.locale.displayCountry.ifEmpty { "Español" }} ${i + 1}"
                        if (c.vozSistema == v.name) Button(onClick = {}, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "$nombre, elegida" }) { Text(nombre) }
                        else OutlinedButton(onClick = { app.ajustes.cambiar { it.copy(vozSistema = v.name) } }, modifier = Modifier.heightIn(min = 48.dp)) { Text(nombre) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!enUso) Button(onClick = { app.ajustes.cambiar { it.copy(motor = "sistema") } }, modifier = Modifier.heightIn(min = 52.dp)) { Text("Usar esta voz") }
                OutlinedButton(onClick = {
                    if (!enUso) app.ajustes.cambiar { it.copy(motor = "sistema") }
                    app.lectura.probarVoz(muestra)
                }, modifier = Modifier.heightIn(min = 52.dp)) { Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("Probar") }
                OutlinedButton(onClick = {
                    runCatching { ctx.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, modifier = Modifier.heightIn(min = 52.dp)) { Text("Ajustes de voz de Android") }
                OutlinedButton(onClick = {
                    runCatching { ctx.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, modifier = Modifier.heightIn(min = 52.dp)) { Text("Instalar voces") }
            }
        }
    }
}
