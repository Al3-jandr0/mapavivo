package com.pronectis.mapavivo

import android.Manifest
import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import java.io.File

/** Si ya se pasó por los primeros pasos. Va en un archivo que no entra en la copia de Android: en un teléfono nuevo se muestran otra vez. */
object Setup {
    private fun mark(context: Context) = File(context.noBackupFilesDir, "primeros_pasos")

    /** A quien ya usa Mapa Vivo como inicio no hace falta mostrárselos. */
    fun needed(context: Context) = !mark(context).exists() && !HomeSetup.isDefault(context)
    fun done(context: Context) { try { mark(context).createNewFile() } catch (_: java.io.IOException) { } }

    /** Al elegir el inicio o el fondo, muchos teléfonos saltan al inicio: desde ahí hay que volver a los pasos. */
    private var left = 0L
    fun leaving() { left = SystemClock.elapsedRealtime() }
    fun stay() { left = 0 }
    /** Verdadero una sola vez, y solo si se salió hace poco. */
    fun goBack(): Boolean = (left != 0L && SystemClock.elapsedRealtime() - left < 5 * 60_000).also { left = 0 }
}

/** Primeros pasos: ubicación, inicio, estilo y fondo. Se ve sola la primera vez y queda en Ajustes. */
class SetupActivity : Activity() {
    private enum class Step(val title: String, val glyph: Int) {
        PLACE("Tu ubicación", R.drawable.l_navigation),
        HOME("Pantalla de inicio", R.drawable.l_home),
        STYLE("Tu estilo", R.drawable.l_palette),
        WALL("Fondo y bloqueo", R.drawable.l_img),
    }

    private lateinit var prefs: Prefs
    private lateinit var scroll: ScrollView
    private lateinit var box: LinearLayout
    /** Los que se dejaron para después o ya se eligieron. */
    private val passed = mutableSetOf<Step>()
    /** Uno tocado a mano para volver a verlo. */
    private var picked: Step? = null
    private var homeTried = false
    private var wallTried = false
    private var placeTried = 0

    private fun dp(value: Int) = Ui.dp(this, value)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        savedInstanceState?.let { state ->
            state.getStringArrayList("pasados")?.forEach { passed += Step.valueOf(it) }
            homeTried = state.getBoolean("inicio")
            wallTried = state.getBoolean("fondo")
            placeTried = state.getInt("ubicacion")
        }
        build()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList("pasados", ArrayList(passed.map { it.name }))
        outState.putBoolean("inicio", homeTried)
        outState.putBoolean("fondo", wallTried)
        outState.putInt("ubicacion", placeTried)
    }

    override fun onResume() {
        super.onResume()
        paint()
        // El teléfono tarda un momento en registrar el inicio o el fondo nuevo.
        for (wait in listOf(700L, 2_500L)) box.postDelayed({ if (!isDestroyed) paint() }, wait)
    }

    private fun build() {
        box = MiniUi.column(this)
        scroll = ScrollView(this).apply { isFillViewport = true; clipToPadding = false; setBackgroundColor(MiniUi.NAVY); addView(box) }
        MiniUi.edges(this, scroll) { top, bottom -> box.setPadding(dp(20), dp(20) + top, dp(20), dp(24) + bottom) }
        setContentView(scroll)
    }

    private fun has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    private fun always() = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || has(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    private fun ready(step: Step) = when (step) {
        Step.PLACE -> LocationHelper.hasPermission(this)
        Step.HOME -> HomeSetup.isDefault(this)
        Step.STYLE -> false
        // Sin ubicación, pedir la de "todo el tiempo" no tiene sentido.
        Step.WALL -> WallLog.isSet(this) && (always() || !LocationHelper.hasPermission(this))
    }

    private var drawn = ""

    private fun paint(force: Boolean = false) {
        val ok = Step.entries.filter(::ready)
        val now = picked ?: Step.entries.firstOrNull { it !in ok && it !in passed }
        val state = "$ok $now $passed $homeTried $wallTried $placeTried ${WallLog.isSet(this)} ${prefs.world}"
        if (state == drawn && !force) return
        drawn = state
        box.removeAllViews()
        box.addView(MiniUi.title(this, if (now == null) "TODO LISTO" else "PRIMEROS PASOS", 40f))
        box.addView(Ui.text(this, if (now == null) "Falta lo mejor: conocer tu inicio nuevo." else "Un minuto y queda andando. Después podés cambiar todo.", 15f, MiniUi.SUB), MiniUi.below(this, 6))
        Step.entries.forEachIndexed { i, step ->
            box.addView(if (step == now) card(step) else line(step, step in ok, step in passed), MiniUi.below(this, if (i == 0) 20 else 10))
        }
        if (now == null) {
            box.addView(MiniUi.button(this, "Ver cómo se usa", main = true) { finishTo(tour = true) }, MiniUi.below(this, 24))
            box.addView(MiniUi.button(this, "Ir al mapa", main = false) { finishTo(tour = false) }, MiniUi.below(this, 10))
        }
    }

    /** Un paso que no es el de ahora: hecho, para después o por venir. */
    private fun line(step: Step, ok: Boolean, later: Boolean) = MiniUi.row(this).apply {
        background = Ui.pressable(MiniUi.FIELD, 0f)
        setPadding(dp(12), dp(11), dp(14), dp(11))
        addView(MiniUi.square(context, if (ok || step == Step.STYLE && later) R.drawable.l_check else step.glyph, 40, if (ok || step == Step.STYLE && later) MiniUi.PINK else MiniUi.NAVY, if (ok || step == Step.STYLE && later) MiniUi.NAVY else MiniUi.SUB), LinearLayout.LayoutParams(dp(40), dp(40)))
        addView(Ui.text(context, step.title, 16f, if (ok || later) Color.WHITE else MiniUi.SUB, bold = true), LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(12) })
        if (!ok && later && step != Step.STYLE) addView(Ui.text(context, "Después", 13f, MiniUi.SUB))
        contentDescription = step.title + if (ok) ", listo" else ""
        setOnClickListener { if (!ok) { picked = step; paint() } }
    }

    private fun card(step: Step) = MiniUi.column(this).apply {
        setBackgroundColor(MiniUi.FIELD)
        setPadding(dp(16), dp(16), dp(16), dp(16))
        addView(MiniUi.row(context).apply {
            addView(MiniUi.square(context, step.glyph, 48), LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(MiniUi.title(context, step.title, 28f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(14) })
        })
        fun say(text: String) = addView(Ui.text(context, text, 15f), MiniUi.below(context, 14))
        fun button(label: String, main: Boolean, run: () -> Unit) = addView(MiniUi.button(context, label, main, run).apply { if (!main) background = Ui.pressable(MiniUi.NAVY, 0f) }, MiniUi.below(context, if (main) 16 else 10))
        fun next(label: String = "Ahora no") = button(label, false) { pass(step) }
        when (step) {
            Step.PLACE -> {
                // Cerrar el cartel sin contestar se ve igual que tenerlo bloqueado: hace falta que pase dos veces.
                val blocked = placeTried > 1 && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)
                say("El mapa se centra donde estás y te muestra lo que tenés cerca.")
                if (blocked) say("El teléfono ya no lo pregunta. En la pantalla que se abre, entrá a Permisos > Ubicación.")
                button(if (blocked) "Abrir los permisos" else "Permitir ubicación", true) {
                    if (blocked) open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                    else requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), REQ_PLACE)
                }
                next()
            }
            Step.HOME -> {
                if (!homeTried) say("El mapa pasa a ser tu inicio, con tus apps al costado. En el cartel que aparece, elegí Mapa Vivo. Tu inicio de ahora no se borra y podés volver cuando quieras.")
                else {
                    say("Todavía no quedó elegido. Probá de nuevo, o abrí los ajustes de inicio del teléfono y elegí Mapa Vivo.")
                    if (Build.MANUFACTURER.lowercase() in XIAOMI) say("En algunos Xiaomi, Redmi y POCO hay que hacer esto: Ajustes > Apps > Administrar apps > ⋮ > Otros ajustes > Apps predeterminadas > Launcher > Restablecer. Después tocá el botón de inicio y elegí Mapa Vivo.")
                }
                button(if (homeTried) "Probar de nuevo" else "Usarlo como mi inicio", true) {
                    homeTried = true
                    Setup.leaving()
                    HomeSetup.enable(this@SetupActivity)
                    if (!HomeSetup.request(this@SetupActivity, REQ_HOME)) paint()
                }
                if (homeTried) button("Abrir los ajustes de inicio", false) { Setup.leaving(); open(Intent(Settings.ACTION_HOME_SETTINGS)) }
                next()
            }
            Step.STYLE -> {
                say("Elegí los colores del mapa y de toda la app. Hay más en el botón de la paleta.")
                World.entries.filter { it.isGta6 }.chunked(3).forEach { group ->
                    addView(LinearLayout(context).apply {
                        group.forEach { world ->
                            addView(MiniUi.column(context).apply {
                                setPadding(dp(3), 0, dp(3), 0)
                                contentDescription = world.title
                                addView(WorldThumb(context, world).apply { chosen = world == prefs.world }, LinearLayout.LayoutParams(Ui.MATCH, dp(78)))
                                addView(Ui.text(context, world.title.substringAfter(": "), 13f).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) })
                                setOnClickListener { choose(world) }
                            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                        }
                        repeat(3 - group.size) { addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
                    }, MiniUi.below(context, 14))
                }
                button("Me quedo con este", true) { pass(step) }
            }
            Step.WALL -> if (WallLog.isSet(this@SetupActivity)) {
                say("El fondo ya está puesto. Para que se mueva con vos aunque la app esté cerrada, en la pantalla que sigue elegí Permitir todo el tiempo.")
                button("Permitir todo el tiempo", true) { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), REQ_ALWAYS) }
                next()
            } else {
                say("Opcional: el mismo mapa, en vivo, también en la pantalla de bloqueo.")
                if (wallTried) say("No quedó puesto. En Ajustes > Diagnóstico del fondo hay otras formas de ponerlo.")
                button(if (wallTried) "Probar de nuevo" else "Usar como fondo", true) {
                    wallTried = true
                    Setup.leaving()
                    val picker = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                        .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this@SetupActivity, MapWallpaperService::class.java))
                    if (!open(picker)) open(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
                }
                next()
            }
        }
    }

    private fun pass(step: Step) {
        passed += step
        picked = null
        paint()
        scroll.smoothScrollTo(0, 0)
    }

    private fun choose(world: World) {
        DayCycle.picked(this, world)
        prefs.world = world
        Skin.refresh(this)
        val at = scroll.scrollY
        build()
        paint(force = true)
        scroll.post { scroll.scrollTo(0, at) }
    }

    private fun open(intent: Intent): Boolean = try { startActivity(intent); true } catch (_: Exception) { false }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PLACE) { placeTried++; picked = null }
        // Si dijo que no a "todo el tiempo", no se insiste.
        if (requestCode == REQ_ALWAYS) { if (!always()) passed += Step.WALL; picked = null }
        paint(force = true)
    }

    private fun finishTo(tour: Boolean) {
        leave()
        if (tour || HomeSetup.isDefault(this)) HomeActivity.open(this, tour)
        finish()
    }

    private fun leave() { Setup.stay(); Setup.done(this) }

    @Deprecated("La versión nueva exige AndroidX.")
    @Suppress("DEPRECATION")
    override fun onBackPressed() { leave(); super.onBackPressed() }

    private companion object {
        const val REQ_PLACE = 1
        const val REQ_HOME = 2
        const val REQ_ALWAYS = 3
        val XIAOMI = setOf("xiaomi", "redmi", "poco")
    }
}
