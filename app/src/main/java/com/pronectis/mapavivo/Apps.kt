package com.pronectis.mapavivo

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Process
import android.provider.MediaStore
import android.provider.Settings
import android.provider.Telephony
import org.json.JSONArray
import org.json.JSONException
import java.text.Normalizer

/** Una app del teléfono. */
class App(val component: ComponentName, val label: String, val icon: Drawable, val isSystem: Boolean, val category: Int = ApplicationInfo.CATEGORY_UNDEFINED) {
    val key: String get() = component.flattenToString()
    val search = plain(label)

    companion object {
        /** Sin tildes ni mayúsculas, para buscar. */
        fun plain(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").trim()
    }
}

/** Las miniapps de Mapa Vivo: se ven como apps en la lista y se pueden poner al costado, pero viven adentro. */
enum class MiniApp(val title: String, val glyph: Int, private val screen: String) {
    FICHA("Perfil", R.drawable.l_user, "PlayerActivity"),
    ENTRENAR("Entrenar", R.drawable.l_run, "TrainActivity"),
    MISIONES("Misiones", R.drawable.l_flag, "Misiones"),
    RELOJ("Reloj", R.drawable.l_clock, "ClockActivity"),
    NOTAS("Notas", R.drawable.l_note, "NotesActivity"),
    CONTACTOS("Contactos", R.drawable.l_users, "ContactsActivity"),
    /** Abre la app Mapa Vivo. El nombre es propio para no confundirla con su ícono común, que sigue en la lista. */
    CONFIG("Configuración", R.drawable.l_house_cog, "Configuracion"),
    ;

    fun component(context: Context) = ComponentName(context.packageName, "com.pronectis.mapavivo.$screen")

    fun intent(context: Context): Intent = when (this) {
        FICHA -> Intent(context, PlayerActivity::class.java)
        ENTRENAR -> Intent(context, TrainActivity::class.java)
        MISIONES -> Intent(context, MissionsActivity::class.java)
        RELOJ -> Intent(context, ClockActivity::class.java)
        NOTAS -> Intent(context, NotesActivity::class.java)
        CONTACTOS -> Intent(context, ContactsActivity::class.java)
        // Igual que tocar el ícono de la app: si ya estaba abierta, vuelve a esa y no abre otra encima.
        CONFIG -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(ComponentName(context, SettingsActivity::class.java))
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    companion object {
        fun of(component: ComponentName): MiniApp? =
            if (!component.packageName.endsWith("pronectis.mapavivo")) null else entries.firstOrNull { component.className.endsWith("." + it.screen) }
        fun of(app: App) = of(app.component)
        fun all(context: Context) = entries.map { App(it.component(context), it.title, icon(context, it), isSystem = true) }

        private fun icon(context: Context, mini: MiniApp): Drawable {
            val size = Ui.dp(context, 48)
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(MiniUi.PINK)
            Icons(context).glyph(canvas, IconPack.now.glyph(context, mini.glyph), MiniUi.NAVY, size / 2f, size / 2f, size * 0.6f)
            return BitmapDrawable(context.resources, bitmap)
        }
    }
}

/** Cómo se acomodan en el inicio las apps elegidas. */
enum class AppsLayout(val title: String) { DERECHA("Derecha"), IZQUIERDA("Izquierda"), CENTRO("Centro"), BARRA("Barra"), GRILLA("Grilla"), RUEDA("Rueda") }

/** Las apps instaladas y las que se eligieron para el costado del inicio. */
class Apps(private val context: Context) {
    val service: LauncherApps = context.getSystemService(LauncherApps::class.java)
    private val user = Process.myUserHandle()

    /** Tarda: cargar los íconos va fuera del hilo principal. */
    fun load(): List<App> = (service.getActivityList(null, user).mapNotNull(::read) + MiniApp.all(context)).sortedBy { it.search }

    private fun read(info: LauncherActivityInfo): App? = try {
        App(info.componentName, info.label.toString(), info.getBadgedIcon(0), info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0, info.applicationInfo.category)
    } catch (_: Exception) { null }

    fun open(app: App): Boolean = try { MiniApp.of(app)?.let { context.startActivity(it.intent(context)) } ?: service.startMainActivity(app.component, user, null, null); true } catch (_: Exception) { false }

    fun showInfo(app: App) { try { service.startAppDetailsActivity(app.component, user, null, null) } catch (_: Exception) { } }

    fun uninstall(app: App) {
        try {
            context.startActivity(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.component.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) { showInfo(app) }
    }

    /** Accesos rápidos que ofrece la app. Android solo los da a la pantalla de inicio elegida. */
    fun shortcuts(app: App): List<ShortcutInfo> = try {
        if (!service.hasShortcutHostPermission()) emptyList() else service.getShortcuts(
            LauncherApps.ShortcutQuery().setActivity(app.component)
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC), user,
        ).orEmpty().filter { it.isEnabled }.sortedBy { it.rank }.take(4)
    } catch (_: Exception) { emptyList() }

    fun icon(shortcut: ShortcutInfo): Drawable? = try {
        service.getShortcutIconDrawable(shortcut, context.resources.displayMetrics.densityDpi)
    } catch (_: Exception) { null }

    fun open(shortcut: ShortcutInfo) { try { service.startShortcut(shortcut, null, null) } catch (_: Exception) { } }

    // --- Costado ---

    fun side(all: List<App>): List<App> {
        val keys = saved() ?: return suggested(all)
        return keys.mapNotNull { key -> all.firstOrNull { it.key == key } }
    }

    fun saveSide(apps: List<App>) =
        Prefs(context).sp.edit().putString(Prefs.KEY_SIDE_APPS, JSONArray(apps.map { it.key }).toString()).apply()

    private fun saved(): List<String>? = Prefs(context).sp.getString(Prefs.KEY_SIDE_APPS, null)?.let {
        try { JSONArray(it).let { list -> (0 until list.length()).map { i -> list.getString(i) } } } catch (_: JSONException) { null }
    }

    /** Para empezar: teléfono, mensajes, navegador, cámara, fotos, mapas y música, según lo que haya. */
    private fun suggested(all: List<App>): List<App> {
        val pm = context.packageManager
        fun handler(intent: Intent) = pm.resolveActivity(intent, 0)?.activityInfo?.packageName
        return listOf(
            handler(Intent(Intent.ACTION_DIAL)),
            Telephony.Sms.getDefaultSmsPackage(context),
            handler(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))),
            handler(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)),
            handler(Intent(Intent.ACTION_VIEW).setType("image/*")),
            handler(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"))),
            handler(Intent(Settings.ACTION_SETTINGS)),
        ).distinct().mapNotNull { pack -> all.firstOrNull { it.component.packageName == pack } }.take(MAX_SIDE)
    }

    companion object { const val MAX_SIDE = 8 }
}
