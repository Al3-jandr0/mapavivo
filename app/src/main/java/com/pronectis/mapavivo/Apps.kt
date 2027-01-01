package com.pronectis.mapavivo

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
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
class App(val component: ComponentName, val label: String, val icon: Drawable, val isSystem: Boolean) {
    val key: String get() = component.flattenToString()
    val search = plain(label)

    companion object {
        /** Sin tildes ni mayúsculas, para buscar. */
        fun plain(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").trim()
    }
}

/** Las apps instaladas y las que se eligieron para el costado del inicio. */
class Apps(private val context: Context) {
    val service: LauncherApps = context.getSystemService(LauncherApps::class.java)
    private val user = Process.myUserHandle()

    /** Tarda: cargar los íconos va fuera del hilo principal. */
    fun load(): List<App> = service.getActivityList(null, user).mapNotNull(::read).sortedBy { it.search }

    private fun read(info: LauncherActivityInfo): App? = try {
        App(info.componentName, info.label.toString(), info.getBadgedIcon(0), info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0)
    } catch (_: Exception) { null }

    fun open(app: App): Boolean = try { service.startMainActivity(app.component, user, null, null); true } catch (_: Exception) { false }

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
