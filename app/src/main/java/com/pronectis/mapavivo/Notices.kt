package com.pronectis.mapavivo

import android.app.ActivityOptions
import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/** Cómo se marca en el inicio una app con avisos. */
enum class NoticeMark(val title: String) { PUNTO("Punto"), NUMERO("Número"), NADA("Sin marca") }

/** Lo único que se guarda de un aviso: de qué app es y si cuenta. Nunca lo que dice. */
class Notice(val app: String, val summary: Boolean, val counts: Boolean)

/** Lo que está sonando. [from] y [at] son la posición y el momento (reloj de encendido) en que se supo. */
class Song(val app: String, val title: String, val artist: String, val art: Bitmap?, val playing: Boolean, val length: Long, private val from: Long, private val at: Long, private val speed: Float, val back: Boolean, val next: Boolean) {
    /** Cuánto va, de 0 a 1; null si la app no lo dice (una radio, por ejemplo). */
    fun progress(now: Long): Float? = if (length <= 0 || from < 0) null else ((from + if (playing) ((now - at) * speed).toLong() else 0L).toFloat() / length).coerceIn(0f, 1f)
}

/** Las cuentas, sin nada de Android. */
object NoticeRules {
    /** Cuántos avisos tiene cada app. El que resume a un grupo no suma, salvo que sea lo único que hay. */
    fun count(all: Collection<Notice>): Map<String, Int> = all.filter { it.counts }.groupBy { it.app }
        .mapValues { (_, list) -> list.count { !it.summary }.takeIf { it > 0 } ?: 1 }

    /** Cuál se muestra de varias: la que suena y, si no hay, una que se pausó hace poco. [all] trae estado y momento, en el orden de Android. */
    fun pick(all: List<Pair<Int, Long>>, now: Long): Int? =
        all.indexOfFirst { it.first in PLAYING }.takeIf { it >= 0 } ?: all.indexOfFirst { it.first == PlaybackState.STATE_PAUSED && now - it.second < KEEP_MS }.takeIf { it >= 0 }

    val PLAYING = setOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS, PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING)
    /** Una pausa más larga que esto ya no ocupa lugar en el inicio. */
    const val KEEP_MS = 10 * 60_000L
}

/** Avisos y música del teléfono, para el inicio. Todo esto pasa en el hilo principal. */
object Notices {
    /** Avisos por app, por nombre de paquete. */
    var counts: Map<String, Int> = emptyMap()
        private set
    var song: Song? = null
        private set
    /** Android ya conectó el servicio. */
    var connected = false
        private set

    private val main = Handler(Looper.getMainLooper())
    private val watchers = LinkedHashSet<() -> Unit>()
    fun watch(run: () -> Unit) { watchers += run }
    fun unwatch(run: () -> Unit) { watchers -= run }
    private fun tell() = watchers.toList().forEach { it() }

    private fun component(context: Context) = ComponentName(context, NoticeService::class.java)

    fun allowed(context: Context): Boolean = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
        .split(':').any { ComponentName.unflattenFromString(it) == component(context) }

    /** Después de actualizar la app, Android a veces no vuelve a conectar el servicio hasta que se lo piden. */
    fun wake(context: Context) {
        if (connected || !allowed(context)) return
        try { NotificationListenerService.requestRebind(component(context)) } catch (_: RuntimeException) { }
    }

    /** La pantalla de Android donde se da o se saca el permiso. */
    fun askIntents(context: Context): List<Intent> = listOfNotNull(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component(context).flattenToString()) else null,
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
    )

    internal fun set(next: Map<String, Int>) { if (next != counts) { counts = next; tell() } }

    // --- Música ---

    private var sessions: List<MediaController> = emptyList()
    private var now: MediaController? = null
    private var manager: MediaSessionManager? = null
    private val changed = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }
    private val recheck = Runnable { look() }
    private val each = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = soon()
        override fun onMetadataChanged(metadata: MediaMetadata?) = soon()
        override fun onSessionDestroyed() = soon()
    }

    /** Al cambiar de canción llegan varios cambios juntos: se miran una sola vez. */
    private fun soon(wait: Long = 120) { main.removeCallbacks(recheck); main.postDelayed(recheck, wait) }

    internal fun start(context: Context) {
        connected = true
        try {
            manager = context.getSystemService(MediaSessionManager::class.java)?.also {
                it.removeOnActiveSessionsChangedListener(changed)
                it.addOnActiveSessionsChangedListener(changed, component(context), main)
                follow(it.getActiveSessions(component(context)))
            }
        } catch (e: RuntimeException) { Log.w(TAG, "sin música", e) }
        tell()
    }

    internal fun stop() {
        connected = false
        manager?.removeOnActiveSessionsChangedListener(changed)
        manager = null
        sessions.forEach { it.unregisterCallback(each) }
        sessions = emptyList()
        now = null
        song = null
        counts = emptyMap()
        main.removeCallbacks(recheck)
        tell()
    }

    private fun follow(list: List<MediaController>) {
        sessions.forEach { it.unregisterCallback(each) }
        sessions = list
        list.forEach { it.registerCallback(each, main) }
        look()
    }

    private fun look() {
        val time = SystemClock.elapsedRealtime()
        val states = sessions.map { it.playbackState }
        now = NoticeRules.pick(states.map { (it?.state ?: PlaybackState.STATE_NONE) to (it?.lastPositionUpdateTime ?: 0L) }, time)?.let(sessions::get)
        val before = song
        song = now?.let { read(it) }
        // Pausada, se va sola cuando pasa el rato.
        if (song?.playing == false) soon(NoticeRules.KEEP_MS + 1_000 - (time - (now?.playbackState?.lastPositionUpdateTime ?: time)))
        if (before != null || song != null) tell()
    }

    private fun read(from: MediaController): Song? {
        val data = from.metadata
        val state = from.playbackState ?: return null
        fun text(vararg keys: String) = keys.firstNotNullOfOrNull { key -> data?.getText(key)?.toString()?.trim()?.takeIf { it.isNotEmpty() } }.orEmpty()
        val title = text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        val artist = text(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, MediaMetadata.METADATA_KEY_ALBUM)
        val art = listOf(MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON).firstNotNullOfOrNull { data?.getBitmap(it) }
        fun can(action: Long) = state.actions and action != 0L
        return Song(from.packageName, title, artist, art, state.state in NoticeRules.PLAYING, data?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
            state.position, state.lastPositionUpdateTime, state.playbackSpeed, can(PlaybackState.ACTION_SKIP_TO_PREVIOUS), can(PlaybackState.ACTION_SKIP_TO_NEXT))
    }

    fun toggle() { now?.transportControls?.let { if (song?.playing == true) it.pause() else it.play() } }
    fun back() { now?.transportControls?.skipToPrevious() }
    fun next() { now?.transportControls?.skipToNext() }

    /** Abre el reproductor en la canción; falso si la app no dice cómo. */
    fun openPlayer(context: Context): Boolean {
        val intent = now?.sessionActivity ?: return false
        return try {
            // Desde Android 14 hay que decir que se permite abrir una pantalla de otra app.
            val options: Bundle? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) @Suppress("DEPRECATION")
                ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle() else null
            intent.send(context, 0, null, null, null, null, options)
            true
        } catch (_: Exception) { false }
    }

    private const val TAG = "MapaVivo"
}

/** Android le avisa a este servicio de cada notificación, si la persona le dio el permiso. Solo se cuentan. */
class NoticeService : NotificationListenerService() {
    private val all = HashMap<String, Notice>()

    override fun onListenerConnected() {
        all.clear()
        try { activeNotifications?.forEach { all[it.key] = read(it) } } catch (_: RuntimeException) { }
        Notices.start(this)
        Notices.set(NoticeRules.count(all.values))
    }

    override fun onListenerDisconnected() { all.clear(); Notices.stop() }
    override fun onDestroy() { all.clear(); Notices.stop(); super.onDestroy() }

    override fun onNotificationPosted(notice: StatusBarNotification?) { all[(notice ?: return).key] = read(notice); tell() }
    override fun onNotificationRemoved(notice: StatusBarNotification?) { all.remove((notice ?: return).key); tell() }

    private fun tell() = Notices.set(NoticeRules.count(all.values))

    private fun read(from: StatusBarNotification): Notice {
        val flags = from.notification.flags
        val rank = Ranking()
        val badge = try { currentRanking?.getRanking(from.key, rank) != true || rank.canShowBadge() } catch (_: RuntimeException) { true }
        // Lo que queda fijo (una descarga, la música, una llamada en curso) no es algo por leer.
        val counts = badge && from.isClearable && from.user == Process.myUserHandle() && from.packageName != packageName && from.notification.category != Notification.CATEGORY_TRANSPORT
        return Notice(from.packageName, flags and Notification.FLAG_GROUP_SUMMARY != 0, counts)
    }
}
