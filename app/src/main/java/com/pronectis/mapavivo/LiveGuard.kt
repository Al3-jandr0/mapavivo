package com.pronectis.mapavivo

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cuida que el fondo nunca entre en una cadena de caídas. Antes de abrir el mapa en vivo se deja una marca
 * en disco, que se borra cuando ya aguantó unos segundos. Si al volver a abrir la marca sigue ahí y es de otro
 * proceso, y Android confirma que ese proceso se cayó, el mapa en vivo queda apagado hasta que se lo reintente.
 */
object LiveGuard {
    private const val KEY_OPENING = "live_opening_pid"
    private const val KEY_BLOCKED = "live_blocked"
    private const val KEY_ERROR = "live_error"
    private const val HEALTHY_MS = 8_000L
    private val handler = Handler(Looper.getMainLooper())

    fun blocked(context: Context): Boolean {
        val sp = Prefs(context).sp
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val pid = sp.getInt(KEY_OPENING, 0)
        if (pid != 0 && pid != Process.myPid() && crashed(context, pid)) {
            sp.edit().remove(KEY_OPENING).putLong(KEY_BLOCKED, version).commit()
        }
        // Una versión nueva de la app vuelve a intentarlo.
        return sp.getLong(KEY_BLOCKED, 0) == version
    }

    /** commit y no apply: si el proceso se cae enseguida, la marca ya tiene que estar escrita. */
    fun opening(context: Context) {
        val sp = Prefs(context).sp
        sp.edit().putInt(KEY_OPENING, Process.myPid()).commit()
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ sp.edit().remove(KEY_OPENING).apply() }, HEALTHY_MS)
    }

    fun failed(context: Context, error: Throwable) {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        Prefs(context).sp.edit().remove(KEY_OPENING).putLong(KEY_BLOCKED, version)
            .putString(KEY_ERROR, error.stackTraceToString().take(3000)).commit()
    }

    fun retry(context: Context) = Prefs(context).sp.edit().remove(KEY_BLOCKED).remove(KEY_OPENING).remove(KEY_ERROR).apply()

    fun isBlocked(context: Context) = Prefs(context).sp.getLong(KEY_BLOCKED, 0) ==
        context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime

    /** Que el sistema cierre la app para liberar memoria no cuenta como caída. */
    private fun crashed(context: Context, pid: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return true
        val exit = exits(context).firstOrNull { it.pid == pid } ?: return true
        return exit.reason in setOf(ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE)
    }

    private fun exits(context: Context): List<ApplicationExitInfo> =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) emptyList()
        else context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(context.packageName, 0, 5)

    /** Texto para copiar y pasar cuando algo falla. No incluye ubicación ni lugares. */
    fun report(context: Context): String = buildString {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        appendLine("Mapa Vivo ${info.versionName}")
        appendLine("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})")
        appendLine("Mapa en vivo: ${if (isBlocked(context)) "apagado por una falla" else "activo"}")
        appendLine(WallLog.state(context))
        Prefs(context).sp.getString(KEY_ERROR, null)?.let { appendLine(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) exits(context).forEach { exit ->
            val date = SimpleDateFormat("dd/MM HH:mm:ss", Locale.ROOT).format(Date(exit.timestamp))
            appendLine("$date · motivo ${exit.reason} (${exit.status}) · ${exit.description ?: ""}")
            if (exit.reason == ApplicationExitInfo.REASON_ANR) {
                val main = try { exit.traceInputStream?.bufferedReader()?.use { it.readText() } } catch (_: java.io.IOException) { null }
                main?.substringAfter("\"main\"", "")?.take(1500)?.let { appendLine(it) }
            }
        }
        CrashLog.last(context)?.let { appendLine(it) }
        WallLog.lines(context).forEach { appendLine(it) }
    }
}

/** Guarda el último error que cerró la app, para poder verlo en Ajustes > Diagnóstico. */
object CrashLog {
    private const val FILE = "ultimo-error.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try { app.openFileOutput(FILE, Context.MODE_PRIVATE).use { it.write(error.stackTraceToString().take(4000).toByteArray()) } } catch (_: Exception) { }
            before?.uncaughtException(thread, error)
        }
    }

    fun last(context: Context): String? =
        try { context.openFileInput(FILE).bufferedReader().use { it.readText() } } catch (_: java.io.IOException) { null }
}
