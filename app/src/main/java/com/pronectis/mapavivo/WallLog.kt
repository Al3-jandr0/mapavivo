package com.pronectis.mapavivo

import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Registro corto de lo que pasa al fijar el fondo, para el diagnóstico. No guarda ubicación ni lugares. */
object WallLog {
    private const val FILE = "registro_fondo"
    private const val KEY = "pasos"
    private const val MAX = 45

    fun add(context: Context, step: String) {
        val sp = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val time = SimpleDateFormat("HH:mm:ss.S", Locale.ROOT).format(Date())
        sp.edit().putString(KEY, (lines(context) + "$time $step").takeLast(MAX).joinToString("\n")).apply()
    }

    fun lines(context: Context): List<String> =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)?.lines().orEmpty()

    /** Fondos abiertos en este momento, sin contar la vista previa. */
    var engines = 0

    /** Si Mapa Vivo es el fondo en este momento. Android puede tardar unos segundos en informarlo. */
    fun isSet(context: Context): Boolean = engines > 0 ||
        WallpaperManager.getInstance(context).wallpaperInfo?.packageName == context.packageName

    fun state(context: Context): String {
        val manager = WallpaperManager.getInstance(context)
        val home = manager.wallpaperInfo?.packageName
        val lock = if (Build.VERSION.SDK_INT >= 34) manager.getWallpaperInfo(WallpaperManager.FLAG_LOCK)?.packageName else null
        return "Fondos abiertos: $engines · inicio: ${home ?: "imagen fija"} · bloqueo: ${lock ?: "igual o imagen fija"} · " +
            "se puede cambiar: ${manager.isWallpaperSupported && manager.isSetWallpaperAllowed}"
    }
}
