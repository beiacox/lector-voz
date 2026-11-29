package app.lectorvoz

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.os.IBinder
import android.os.PowerManager
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Mantiene viva la lectura con la pantalla apagada: servicio en primer plano de tipo «reproducción
 * multimedia», notificación con controles, MediaSession (pantalla de bloqueo, auriculares Bluetooth,
 * reloj) y pausa automática al desconectar los auriculares.
 */
class LecturaService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var sesion: MediaSessionCompat
    private var bloqueo: PowerManager.WakeLock? = null
    private var apagado: Job? = null
    private val lectura get() = (application as LectorApp).lectura

    private val ruido = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) lectura.pausar()
        }
    }

    override fun onCreate() {
        super.onCreate()
        activo = true
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL, "Lectura en voz alta", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Controles de la lectura mientras la app está en segundo plano"
            setShowBadge(false)
        })
        sesion = MediaSessionCompat(this, "LectorVoz").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() = lectura.reproducir()
                override fun onPause() = lectura.pausar()
                override fun onStop() = lectura.pausar()
                override fun onSkipToNext() = lectura.saltarFrases(1)
                override fun onSkipToPrevious() = lectura.saltarFrases(-1)
                override fun onFastForward() = lectura.capituloSiguiente()
                override fun onRewind() = lectura.capituloAnterior()
            })
            isActive = true
        }
        bloqueo = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LectorVoz:lectura")
            .apply { setReferenceCounted(false) }
        ContextCompat.registerReceiver(this, ruido, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        ServiceCompat.startForeground(this, ID_NOTIF, notificacion(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)

        scope.launch {
            lectura.estado.collect { e ->
                if (e.libro == null) { detenerServicio(); return@collect }
                val estado = if (e.reproduciendo) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
                sesion.setPlaybackState(PlaybackStateCompat.Builder()
                    .setActions(PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
                        PlaybackStateCompat.ACTION_SKIP_TO_NEXT or PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackStateCompat.ACTION_FAST_FORWARD or PlaybackStateCompat.ACTION_REWIND or PlaybackStateCompat.ACTION_STOP)
                    .setState(estado, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1f).build())
                val portada = (application as LectorApp).biblioteca.portada(e.libro.id)
                sesion.setMetadata(MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, e.datos?.titulo ?: e.libro.titulo)
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, e.libro.autor)
                    .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, e.libro.titulo)
                    .apply { portada?.let { f -> runCatching { putBitmap(MediaMetadataCompat.METADATA_KEY_ART, miniatura(f.path)) } } }
                    .build())
                getSystemService(NotificationManager::class.java).notify(ID_NOTIF, notificacion())
                if (e.reproduciendo) {
                    apagado?.cancel(); apagado = null
                    bloqueo?.acquire(3 * 60 * 60 * 1000L)
                } else {
                    bloqueo?.takeIf { it.isHeld }?.release()
                    // En pausa mucho rato: se quita la notificación para no ocupar memoria.
                    if (apagado == null) apagado = scope.launch { delay(15 * 60_000L); detenerServicio() }
                }
            }
        }
    }

    private var ultimaPortada: String? = null
    private var bitmapPortada: android.graphics.Bitmap? = null
    private fun miniatura(ruta: String): android.graphics.Bitmap? {
        if (ruta == ultimaPortada) return bitmapPortada
        val op = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(ruta, op)
        op.inSampleSize = maxOf(1, maxOf(op.outWidth, op.outHeight) / 512)
        op.inJustDecodeBounds = false
        bitmapPortada = BitmapFactory.decodeFile(ruta, op); ultimaPortada = ruta
        return bitmapPortada
    }

    private fun accion(a: String, icono: Int, titulo: String) = NotificationCompat.Action(icono, titulo,
        PendingIntent.getService(this, a.hashCode(), Intent(this, LecturaService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE))

    private fun notificacion(): Notification {
        val e = lectura.estado.value
        val abrir = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle(e.libro?.titulo ?: "Lector Voz")
            .setContentText(e.datos?.titulo ?: "")
            .setContentIntent(abrir)
            .setOnlyAlertOnce(true)
            .setOngoing(e.reproduciendo)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .addAction(accion(ACC_ATRAS, R.drawable.ic_anterior, "Frase anterior"))
            .addAction(if (e.reproduciendo) accion(ACC_ALTERNAR, R.drawable.ic_pausa, "Pausar")
                       else accion(ACC_ALTERNAR, R.drawable.ic_reproducir, "Leer"))
            .addAction(accion(ACC_ADELANTE, R.drawable.ic_siguiente, "Frase siguiente"))
            .setStyle(androidx.media.app.NotificationCompat.MediaStyle()
                .setMediaSession(sesion.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACC_ALTERNAR -> lectura.alternar()
            ACC_ATRAS -> lectura.saltarFrases(-1)
            ACC_ADELANTE -> lectura.saltarFrases(1)
        }
        return START_NOT_STICKY
    }

    private fun detenerServicio() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        activo = false
        scope.cancel()
        runCatching { unregisterReceiver(ruido) }
        bloqueo?.takeIf { it.isHeld }?.release()
        sesion.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CANAL = "lectura"
        private const val ID_NOTIF = 1
        private const val ACC_ALTERNAR = "alternar"
        private const val ACC_ATRAS = "atras"
        private const val ACC_ADELANTE = "adelante"
        @Volatile var activo = false; private set
    }
}
