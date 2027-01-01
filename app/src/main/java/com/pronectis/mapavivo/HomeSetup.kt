package com.pronectis.mapavivo

import android.app.Activity
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

/** Mapa Vivo como pantalla de inicio: viene apagado, para que instalar la app no haga que Android pregunte nada. */
object HomeSetup {
    private fun component(context: Context) = ComponentName(context, HomeActivity::class.java)

    private fun set(context: Context, state: Int) =
        context.packageManager.setComponentEnabledSetting(component(context), state, PackageManager.DONT_KILL_APP)

    fun enable(context: Context) = set(context, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)

    fun isDefault(context: Context): Boolean {
        // Con dos inicios y ninguno elegido, a la propia app Android le responde que es ella: por eso se pregunta por el rol.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.getSystemService(RoleManager::class.java)?.takeIf { it.isRoleAvailable(RoleManager.ROLE_HOME) }
                ?.let { return it.isRoleHeld(RoleManager.ROLE_HOME) }
        }
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == context.packageName
    }

    /** Pide ser el inicio; devuelve false si el teléfono no tiene dónde elegirlo. */
    fun request(activity: Activity, code: Int): Boolean {
        val role = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            activity.getSystemService(RoleManager::class.java)?.takeIf { it.isRoleAvailable(RoleManager.ROLE_HOME) }
                ?.createRequestRoleIntent(RoleManager.ROLE_HOME)
        } else null
        @Suppress("DEPRECATION")
        return listOfNotNull(role, Intent(Settings.ACTION_HOME_SETTINGS)).any {
            try { activity.startActivityForResult(it, code); true } catch (_: Exception) { false }
        }
    }

    /** Al apagarlo, Android vuelve solo al otro inicio (o pregunta cuál, si hay más de uno). */
    fun leave(context: Context) {
        set(context, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
        context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/**
 * Modo seguro: si el inicio se cerró dos veces seguidas antes de llegar a andar, arranca sin el mapa,
 * porque un inicio que falla deja el teléfono sin forma de abrir nada.
 */
object HomeGuard {
    private const val FILE = "inicio"
    private const val KEY = "intentos"
    private const val LIMIT = 2
    const val STEADY_MS = 8_000L

    private fun sp(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Se llama al arrancar; devuelve true si hay que arrancar sin mapa. */
    fun starting(context: Context): Boolean {
        val tries = sp(context).getInt(KEY, 0)
        // commit: si se cierra enseguida, tiene que haber quedado escrito.
        sp(context).edit().putInt(KEY, tries + 1).commit()
        return tries >= LIMIT
    }

    fun steady(context: Context) = sp(context).edit().putInt(KEY, 0).apply()
}
