package com.pronectis.mapavivo

import android.app.Presentation
import android.content.Context
import android.content.SharedPreferences
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Bundle
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.Display
import android.view.Surface
import android.view.SurfaceHolder
import android.view.ViewGroup
import android.view.WindowManager

/**
 * Fondo de pantalla en vivo. Lo dibuja [StillMap]. La excepción es el giro completo, que necesita un mapa
 * interactivo ([LiveMap]): como un fondo no puede tener vistas, se lo muestra en una pantalla virtual que
 * dibuja sobre la superficie del fondo.
 *
 * Android saca el fondo y vuelve al de fábrica si su proceso se cae dos veces seguidas. Por eso, si el mapa
 * interactivo no llega a mantenerse abierto, [LiveGuard] lo descarta y se sigue con [StillMap].
 */
class MapWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = MapEngine()

    inner class MapEngine : Engine() {
        private var display: VirtualDisplay? = null
        private var stage: Stage? = null
        private var still: StillMap? = null
        private var opened: Triple<Surface, Int, Int>? = null
        private var visible = false
        private var page = 0.5f

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(true)
            log("creado")
            Prefs(this@MapWallpaperService).sp.registerOnSharedPreferenceChangeListener(motionChanged)
            if (!isPreview) WallLog.engines++
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            val now = Triple(holder.surface, width, height)
            if (now == opened && (stage != null || still != null)) return
            close()
            opened = now
            log("superficie ${width}x$height válida=${holder.surface.isValid}")
            open(holder, width, height)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            close()
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            log("cerrado")
            Prefs(this@MapWallpaperService).sp.unregisterOnSharedPreferenceChangeListener(motionChanged)
            if (!isPreview) WallLog.engines--
            close()
            super.onDestroy()
        }

        override fun onVisibilityChanged(isVisible: Boolean) {
            if (visible != isVisible) log(if (isVisible) "visible" else "oculto")
            visible = isVisible
            stage?.map?.run { if (isVisible) start() else stop() }
            still?.run { if (isVisible) start() else stop() }
        }

        override fun onOffsetsChanged(xOffset: Float, yOffset: Float, xStep: Float, yStep: Float, xPixels: Int, yPixels: Int) {
            // Con una sola pantalla de inicio no hay nada que correr: el mapa va centrado.
            page = if (xStep > 0f && xStep < 1f) xOffset else 0.5f
            stage?.map?.setPage(page)
            still?.setPage(page)
        }

        private fun wantsLive() = !isPreview && Prefs(this@MapWallpaperService).motion == Motion.BRUJULA

        /** Al elegir o dejar el giro completo se cambia de motor en el momento. */
        private val motionChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            val (_, width, height) = opened ?: return@OnSharedPreferenceChangeListener
            if (key != Prefs.KEY_MOTION || (stage == null && still == null) || wantsLive() == (stage != null)) return@OnSharedPreferenceChangeListener
            close()
            open(surfaceHolder, width, height)
        }

        private fun open(holder: SurfaceHolder, width: Int, height: Int) {
            if (!wantsLive() || LiveGuard.blocked(this@MapWallpaperService)) { openStill(holder, width, height); return }
            LiveGuard.opening(this@MapWallpaperService)
            try {
                val manager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
                val created = manager.createVirtualDisplay(
                    "mapa-vivo", width, height, resources.displayMetrics.densityDpi, holder.surface,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
                )
                display = created
                stage = Stage(this@MapWallpaperService, created.display, isPreview).also {
                    it.show()
                    it.map.setPage(page)
                    if (visible) it.map.start()
                }
                log("mapa en vivo abierto")
            } catch (e: Exception) {
                Log.e("MapaVivo", "No se pudo abrir el mapa en vivo", e)
                log("falló: $e")
                close()
                LiveGuard.failed(this@MapWallpaperService, e)
                openStill(holder, width, height)
            }
        }

        private fun log(step: String) =
            WallLog.add(this@MapWallpaperService, "${if (isPreview) "vista previa" else "fondo"} ${hashCode() and 0xfff}: $step")

        private fun openStill(holder: SurfaceHolder, width: Int, height: Int) {
            still = StillMap(this@MapWallpaperService, holder, width, height, isPreview).also {
                it.setPage(page)
                if (visible) it.start()
            }
            log("mapa abierto")
        }

        private fun close() {
            // Primero se suelta la superficie: si ya no existe, dibujar en ella deja esperando a toda la app.
            display?.surface = null
            stage?.run { map.stop(); dismiss(); map.destroy() }
            stage = null
            still?.destroy()
            still = null
            display?.release()
            display = null
        }
    }

    /** La ventana que se muestra en la pantalla virtual, con el mapa ocupando todo. */
    private class Stage(context: Context, display: Display, preview: Boolean) :
        Presentation(context, display, android.R.style.Theme_Material_NoActionBar_Fullscreen) {
        val map = LiveMap(this.context, preview)

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            window?.addFlags(
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            )
            setContentView(map, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }
}
