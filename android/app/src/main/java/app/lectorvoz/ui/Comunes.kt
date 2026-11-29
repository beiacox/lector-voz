package app.lectorvoz.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.abs

/** Título de sección marcado como encabezado para TalkBack (se puede saltar de uno a otro). */
@Composable
fun Encabezado(texto: String, modifier: Modifier = Modifier) {
    Text(texto, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() })
}

/** Interruptor con toda la fila pulsable (objetivo táctil grande). */
@Composable
fun FilaInterruptor(titulo: String, detalle: String? = null, valor: Boolean, cambiar: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .toggleable(value = valor, role = Role.Switch, onValueChange = cambiar)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.bodyLarge)
            if (detalle != null) Text(detalle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = valor, onCheckedChange = null)
    }
}

@Composable
fun <T> GrupoOpciones(opciones: List<T>, elegida: T, etiqueta: (T) -> String, elegir: (T) -> Unit) {
    Column {
        for (o in opciones) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .selectable(selected = o == elegida, role = Role.RadioButton, onClick = { elegir(o) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = o == elegida, onClick = null)
                Text(etiqueta(o), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}

/** Deslizador con etiqueta y valor legible (TalkBack anuncia el valor formateado, no un porcentaje). */
@Composable
fun FilaDeslizador(
    titulo: String, valor: Float, rango: ClosedFloatingPointRange<Float>, pasos: Int = 0,
    formato: (Float) -> String, cambiar: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(titulo, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(formato(valor), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = valor, onValueChange = cambiar, valueRange = rango, steps = pasos,
            modifier = Modifier.semantics { contentDescription = titulo; stateDescription = formato(valor) },
        )
    }
}

fun formatoVeces(v: Float) = String.format(Locale.forLanguageTag("es"), "%.2f×", v).replace(",00×", "×").replace(Regex("(,\\d)0×"), "$1×")

/** Portada del libro o, si no tiene, un recuadro de color con las iniciales. */
@Composable
fun Portada(archivo: File?, titulo: String, ancho: Dp, modifier: Modifier = Modifier) {
    val alto = ancho * 1.5f
    val imagen = produceState<ImageBitmap?>(null, archivo) {
        value = archivo?.let { f ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val op = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(f.path, op)
                    op.inSampleSize = maxOf(1, op.outWidth / 300)
                    op.inJustDecodeBounds = false
                    BitmapFactory.decodeFile(f.path, op)?.asImageBitmap()
                }.getOrNull()
            }
        }
    }.value
    val forma = RoundedCornerShape(8.dp)
    if (imagen != null) {
        Image(imagen, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = modifier.size(ancho, alto).clip(forma))
    } else {
        val tonos = listOf(0xFF1B4F9C, 0xFF7A4A12, 0xFF2E7D32, 0xFF6A1B9A, 0xFFAD1457, 0xFF00695C)
        val color = Color(tonos[abs(titulo.hashCode()) % tonos.size])
        val iniciales = titulo.split(' ').filter { it.firstOrNull()?.isLetter() == true }.take(2).joinToString("") { it.take(1).uppercase() }
        Box(modifier.size(ancho, alto).clip(forma).background(color).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
            Text(iniciales.ifEmpty { "📖" }, color = Color.White, fontSize = (ancho.value / 2.6f).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
    }
}

val EspacioVertical = Arrangement.spacedBy(12.dp)
