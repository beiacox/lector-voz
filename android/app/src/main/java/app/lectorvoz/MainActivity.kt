package app.lectorvoz

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import app.lectorvoz.ui.DialogoImportacion
import app.lectorvoz.ui.PantallaAjustes
import app.lectorvoz.ui.PantallaBiblioteca
import app.lectorvoz.ui.PantallaLector
import app.lectorvoz.ui.PantallaVoces
import app.lectorvoz.ui.TemaApp
import app.lectorvoz.ui.esOscuro

class MainActivity : ComponentActivity() {
    private val app get() = application as LectorApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) recibir(intent)
        setContent {
            val c by app.ajustes.config.collectAsState()
            val oscuro = c.tema.esOscuro(isSystemInDarkTheme())
            LaunchedEffect(oscuro) {
                val barra = if (oscuro) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                            else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = barra, navigationBarStyle = barra)
            }
            TemaApp(c.tema) { Navegacion() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        recibir(intent)
    }

    /** «Abrir con… Lector Voz» desde el gestor de archivos u otra app. */
    private fun recibir(i: Intent?) {
        val uri: Uri = when (i?.action) {
            Intent.ACTION_VIEW -> i.data
            Intent.ACTION_SEND -> @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        } ?: return
        app.importar(uri)
    }

    @androidx.compose.runtime.Composable
    private fun Navegacion() {
        // Pantalla actual: "biblioteca", "voces", "ajustes" o "lector:<id>"
        var pantalla by rememberSaveable { mutableStateOf(if (app.lectura.estado.value.libro != null) "lector" else "biblioteca") }
        var vuelveA by rememberSaveable { mutableStateOf("biblioteca") }
        val libros by app.biblioteca.libros.collectAsState()
        val instaladas by app.voces.instaladas.collectAsState()
        val importacion by app.importacion.collectAsState()
        val c by app.ajustes.config.collectAsState()

        val permisoNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
        fun pedirPermisoNotificaciones() {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) permisoNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        fun abrirLibro(id: String, leerYa: Boolean) {
            app.lectura.abrir(id)
            pantalla = "lector"
            pedirPermisoNotificaciones()
            if (leerYa) app.lectura.reproducir()
        }
        val selector = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(app::importar) }

        LaunchedEffect(importacion?.listo) {
            importacion?.listo?.let { id -> app.olvidarImportacion(); abrirLibro(id, false) }
        }
        LaunchedEffect(c.motor, instaladas) {
            // Primera vez que hay una voz natural descargada: se usa automáticamente.
            if (c.motor == "sistema" && !c.bienvenidaVista && instaladas.isNotEmpty()) {
                app.ajustes.cambiar { it.copy(motor = instaladas.first(), bienvenidaVista = true) }
            }
        }

        BackHandler(enabled = pantalla != "biblioteca") {
            // Volver a la biblioteca no detiene la lectura: se puede seguir escuchando.
            pantalla = if (pantalla == "voces" && vuelveA == "lector") "lector" else "biblioteca"
        }
        when (pantalla) {
            "lector" -> if (app.lectura.estado.collectAsState().value.libro == null) pantalla = "biblioteca"
                else PantallaLector(app, volver = { pantalla = "biblioteca" },
                    irAVoces = { vuelveA = "lector"; pantalla = "voces" })
            "voces" -> PantallaVoces(app) { pantalla = vuelveA }
            "ajustes" -> PantallaAjustes(app) { pantalla = "biblioteca" }
            else -> PantallaBiblioteca(
                app, libros, hayVozNatural = instaladas.isNotEmpty(),
                abrir = ::abrirLibro,
                añadir = { selector.launch(app.importador.tiposMime) },
                irAVoces = { vuelveA = "biblioteca"; pantalla = "voces" },
                irAAjustes = { pantalla = "ajustes" },
            )
        }
        importacion?.let { DialogoImportacion(it) { app.olvidarImportacion() } }
    }
}
