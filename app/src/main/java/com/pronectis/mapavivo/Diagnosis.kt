package com.pronectis.mapavivo

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Datos para entender por qué falla el fondo en un teléfono. */
object Diagnosis {
    private fun exits(context: Context): List<ApplicationExitInfo> =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) emptyList()
        else context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(context.packageName, 0, 5)

    /** Texto para copiar y pasar cuando algo falla. No incluye ubicación ni lugares. */
    fun report(context: Context): String = buildString {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        appendLine("Mapa Vivo ${info.versionName}")
        appendLine("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT})")
        appendLine(WallLog.state(context))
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
