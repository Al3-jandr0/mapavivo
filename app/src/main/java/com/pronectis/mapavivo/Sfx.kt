package com.pronectis.mapavivo

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.SystemClock
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch

/** Los momentos que suenan. [file] es cómo termina el nombre de su archivo. */
enum class Cue(val title: String, val file: String, val glyph: Int) {
    TAP("Tocar", "toque", R.drawable.l_hand),
    OPEN("Abrir", "abrir", R.drawable.l_grid),
    NEW("Misión", "nueva", R.drawable.l_flag),
    DONE("Cumplida", "cumplida", R.drawable.l_circle_check),
    LEVEL("Nivel", "nivel", R.drawable.l_trophy),
    ZONE("Zona", "zona", R.drawable.l_footprints),
    STAR("Estrella", "estrella", R.drawable.l_star),
}

/** Un juego de sonidos. Son propios y sintetizados: recuerdan a cada juego, sin usar su audio. Cómo se hacen: sonidos/ en los archivos del proyecto. */
enum class SoundSet(val title: String) {
    GTA("GTA 5 y 6"), SAN_ANDREAS("San Andreas"), VICE_CITY("Vice City"), MINECRAFT("Minecraft"), FALLOUT("Fallout"), NEW_VEGAS("New Vegas"), RED_DEAD("Red Dead"),
    ZELDA("Zelda"), SKYRIM("Skyrim"), WITCHER("The Witcher"), CYBERPUNK("Cyberpunk"), CARRERAS("Forza y NFS"), SPIDER("Spider-Man"),
    ;

    fun path(cue: Cue) = "sonidos/${name.lowercase(java.util.Locale.ROOT)}-${cue.file}.ogg"

    companion object {
        /** Los juegos que no tienen uno propio toman el más parecido. */
        fun of(world: World) = when (world) {
            World.SAN_ANDREAS -> SAN_ANDREAS
            World.VICE_COAST -> VICE_CITY
            World.PIXEL -> MINECRAFT
            World.GREEN_TERMINAL -> FALLOUT
            World.MOJAVE -> NEW_VEGAS
            World.OLD_WEST, World.FAR_CRY -> RED_DEAD
            World.HYRULE, World.HORIZON_WILDS -> ZELDA
            World.SKYRIM, World.LANDS_BETWEEN, World.HOGWARTS -> SKYRIM
            World.RIVIA, World.KINGDOM, World.ASSASSIN, World.GHOST -> WITCHER
            World.NIGHT_CITY, World.CTOS, World.STARFIELD, World.BRIDGES -> CYBERPUNK
            World.HEAT, World.HORIZON -> CARRERAS
            World.SPIDER -> SPIDER
            else -> GTA
        }
    }
}

/** Los sonidos de la app. Siguen el volumen multimedia, como un juego: por el de los avisos casi no se escuchaban. Con el teléfono en silencio o en vibrar no suena nada. */
object Sfx {
    private var app: Context? = null
    private var pool: SoundPool? = null
    private var loaded: SoundSet? = null
    private val ids = HashMap<Cue, Int>()
    private val ready = HashSet<Int>()
    /** Se pidió antes de que terminara de cargar. */
    private var waiting = 0
    private var tapped = 0L
    private var told: Pair<String, Long>? = null

    fun set(context: Context) = Prefs(context).let { it.soundSet ?: SoundSet.of(it.world) }

    /** Deja cargados los sonidos que tocan ahora. Solo cuando hay una pantalla abierta: el fondo no suena. */
    fun warm(context: Context) {
        if (context is Activity) app = context.applicationContext
        val app = app ?: return
        if (!Prefs(app).sounds) { pool?.release(); pool = null; loaded = null; ids.clear(); ready.clear(); return }
        val set = set(app)
        if (set == loaded) return
        pool?.release()
        ids.clear()
        ready.clear()
        waiting = 0
        loaded = set
        val fresh = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
        pool = fresh
        fresh.setOnLoadCompleteListener { from, id, status ->
            if (from === pool && status == 0) { ready += id; if (waiting == id) { waiting = 0; start(id) } }
        }
        for (cue in Cue.entries) try { app.assets.openFd(set.path(cue)).use { ids[cue] = fresh.load(it, 1) } } catch (_: java.io.IOException) { }
    }

    fun silent(context: Context) = context.getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL

    fun muted(context: Context) = context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_MUSIC) == 0

    fun play(cue: Cue) {
        val app = app ?: return
        val prefs = Prefs(app)
        if (!prefs.sounds || (cue == Cue.TAP && !prefs.soundTaps) || silent(app)) return
        if (cue == Cue.TAP) {
            val now = SystemClock.uptimeMillis()
            if (now - tapped < 70) return
            tapped = now
        }
        warm(app)
        val id = ids[cue] ?: return
        if (id in ready) start(id) else if (cue != Cue.TAP) waiting = id
    }

    private fun start(id: Int) {
        // El oído no es parejo: sin la potencia, la primera mitad del deslizador casi no se notaría.
        val volume = Math.pow(Prefs(app ?: return).soundVolume.toDouble(), 1.5).toFloat()
        android.util.Log.d("MapaVivo", "suena ${loaded?.name} ${ids.entries.firstOrNull { it.value == id }?.key}")
        pool?.play(id, volume, volume, 1, 0, 1f)
    }

    /** Se acaba de mostrar un premio: suena distinto si con eso se subió de nivel o de rango. Una sola vez por premio, aunque la pantalla se dibuje de nuevo. */
    fun earned(context: Context, gain: Gain) {
        if (told == gain.id to gain.at) return
        told = gain.id to gain.at
        val player = Player(context)
        val now = player.gains()
        val before = now.filter { it.id != gain.id }
        val up = Rank.of(now.sumOf { it.respect }) != Rank.of(before.sumOf { it.respect }) ||
            player.levels(gains = now).getValue(gain.stat).number > player.levels(gains = before).getValue(gain.stat).number
        play(if (up) Cue.LEVEL else Cue.DONE)
    }

    /** Avisa cuando hay más estrellas que la última vez que se miró. */
    fun stars(context: Context, count: Int = Stars.of(MissionStore.open(context), Player(context).rests())) {
        val sp = Prefs(context).sp
        val before = sp.getInt(SEEN, 0)
        if (count == before) return
        sp.edit().putInt(SEEN, count).apply()
        if (count > before) play(Cue.STAR)
    }
    private const val SEEN = "estrellas_vistas"
}

/** Prender, apagar, volumen, de qué juego y una muestra de cada sonido. */
object SoundSheet {
    fun show(activity: Activity) {
        val prefs = Prefs(activity)
        Ui.sheet(activity, "Sonidos", 0.7f, dim = true) { _, box ->
            fun gap(top: Int) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, top) }
            val more = MiniUi.column(activity)
            fun toggle(parent: LinearLayout, label: String, value: Boolean, change: (Boolean) -> Unit) = parent.addView(Switch(activity).skin().apply {
                text = label
                Ui.lead(this, text)
                textSize = 16f
                setTextColor(Color.WHITE)
                minHeight = Ui.dp(activity, 54)
                isChecked = value
                setOnCheckedChangeListener { _, on -> change(on) }
            }, gap(0))
            if (Sfx.silent(activity)) box.addView(Ui.text(activity, "El teléfono está en silencio o en vibrar: así no suena nada.", 14f, Ui.PINK))
            else if (Sfx.muted(activity)) box.addView(Ui.text(activity, "El volumen multimedia del teléfono está en cero: subilo con los botones del costado.", 14f, Ui.PINK))
            toggle(box, "Sonidos", prefs.sounds) { prefs.sounds = it; more.visibility = if (it) View.VISIBLE else View.GONE; Sfx.warm(activity); if (it) Sfx.play(Cue.OPEN) }
            more.visibility = if (prefs.sounds) View.VISIBLE else View.GONE
            toggle(more, "También al tocar botones", prefs.soundTaps) { prefs.soundTaps = it }
            more.addView(Ui.slider(activity, "Volumen", 0.05f, 1f, prefs.soundVolume) { prefs.soundVolume = it; Sfx.play(Cue.TAP) }, gap(8))
            more.addView(Ui.iconText(activity, "De qué juego", 14f, Ui.MUTED), gap(8))
            more.addView(Ui.chips(activity, listOf("El de la paleta") + SoundSet.entries.map { it.title }, prefs.soundSet?.let { it.ordinal + 1 } ?: 0) {
                prefs.soundSet = SoundSet.entries.getOrNull(it - 1)
                Sfx.warm(activity)
                Sfx.play(Cue.NEW)
            }, gap(8))
            more.addView(Ui.text(activity, "Escuchar", 14f, Ui.MUTED), gap(16))
            (Cue.entries - Cue.TAP).chunked(3).forEach { part ->
                more.addView(Ui.actions(activity, part.map { cue -> Ui.Action(cue.glyph, cue.title, "Escuchar ${cue.title}") { Sfx.play(cue) } }), gap(8))
            }
            box.addView(more)
        }
    }
}
