package com.example.sonador
import android.app.*
import android.content.*
import android.graphics.*
import android.media.MediaMetadata
import android.media.session.*
import android.os.*
import android.util.Log

/** App de prueba: hace de reproductor y de app con avisos. */
class A : Activity() { override fun onCreate(s: Bundle?) { super.onCreate(s); setContentView(android.widget.TextView(this).apply { text = "REPRODUCTOR " + intent.getStringExtra("de") }) } }
class S : Service() {
    private lateinit var ms: MediaSession
    private val songs = listOf("Noche de verano en la costanera con amigos" to "Los del Puerto", "Ruta 2" to "Banda de Prueba", "Lluvia" to "")
    private var at = 0
    private var art = true
    private var playing = true
    override fun onBind(i: Intent?) = null
    override fun onCreate() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("m", "Musica", NotificationManager.IMPORTANCE_LOW)); nm.createNotificationChannel(NotificationChannel("a", "Avisos", NotificationManager.IMPORTANCE_DEFAULT))
        ms = MediaSession(this, "prueba")
        ms.setCallback(object : MediaSession.Callback() {
            override fun onPlay() { playing = true; log("play") }
            override fun onPause() { playing = false; log("pausa") }
            override fun onSkipToNext() { at++; log("siguiente") }
            override fun onSkipToPrevious() { at += 2; log("anterior") }
        })
        ms.setSessionActivity(PendingIntent.getActivity(this, 0, Intent(this, A::class.java).putExtra("de", "sesion"), PendingIntent.FLAG_IMMUTABLE)); ms.isActive = true
        startForeground(1, Notification.Builder(this, "m").setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("Sonando").setStyle(Notification.MediaStyle().setMediaSession(ms.sessionToken)).build())
        push()
    }
    private fun log(t: String) { Log.i("Sonador", "orden $t"); push() }
    private fun push() {
        val (t, a) = songs[at % songs.size]
        ms.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, t).putString(MediaMetadata.METADATA_KEY_ARTIST, a).putLong(MediaMetadata.METADATA_KEY_DURATION, 200_000).apply {
            if (art) putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(0xFFE8743B.toInt()); drawCircle(150f, 130f, 80f, Paint().apply { color = 0xFFFFE08A.toInt() }); drawRect(0f, 200f, 300f, 300f, Paint().apply { color = 0xFF27304F.toInt() }) } })
        }.build())
        ms.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS)
            .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, 70_000, 1f).build())
    }
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        when (i?.getStringExtra("que")) {
            "avisos" -> repeat(i.getStringExtra("n")!!.toInt()) { k -> nm.notify(100 + k, Notification.Builder(this, "a").setSmallIcon(android.R.drawable.ic_dialog_email).setContentTitle("Aviso $k").setContentText("texto").build()) }
            "limpiar" -> (100..130).forEach(nm::cancel)
            "sintapa" -> { art = false; push() }
            "fin" -> { ms.release(); stopSelf() }
        }
        return START_NOT_STICKY
    }
}
