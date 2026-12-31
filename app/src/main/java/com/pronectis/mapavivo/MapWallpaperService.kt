package com.pronectis.mapavivo

import android.app.WallpaperManager
import android.os.Bundle
import android.service.wallpaper.WallpaperService
import android.view.Surface
import android.view.SurfaceHolder

/**
 * Fondo de pantalla en vivo: le pasa a [StillMap] la superficie donde dibujar y le avisa cuándo se ve.
 * Con otra app adelante o la pantalla apagada se apagan brújula, ubicación y dibujo.
 *
 * Ojo con volver a poner acá un MapView (con una pantalla virtual): en Android 16 congelaba la app y al
 * propio sistema, porque el hilo principal queda esperando al hilo que dibuja el mapa.
 */
class MapWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = MapEngine()

    inner class MapEngine : Engine() {
        private var map: StillMap? = null
        private var opened: Triple<Surface, Int, Int>? = null
        private var visible = false
        private var tapped = false
        private var page = 0.5f

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(true)
            log("creado")
            if (!isPreview) WallLog.engines++
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            val now = Triple(holder.surface, width, height)
            if (now == opened && map != null) return
            close()
            opened = now
            log("superficie ${width}x$height válida=${holder.surface.isValid}")
            map = StillMap(this@MapWallpaperService, holder, width, height, isPreview).also {
                it.setPage(page)
                if (visible) it.start()
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            close()
            super.onSurfaceDestroyed(holder)
        }

        override fun onDestroy() {
            log("cerrado")
            if (!isPreview) WallLog.engines--
            close()
            super.onDestroy()
        }

        override fun onVisibilityChanged(isVisible: Boolean) {
            if (visible != isVisible) log(if (isVisible) "visible" else "oculto")
            visible = isVisible
            map?.run { if (isVisible) start() else stop() }
        }

        override fun onOffsetsChanged(xOffset: Float, yOffset: Float, xStep: Float, yStep: Float, xPixels: Int, yPixels: Int) {
            // Con una sola pantalla de inicio no hay nada que correr: el mapa va centrado.
            page = if (xStep > 0f && xStep < 1f) xOffset else 0.5f
            map?.setPage(page)
        }

        override fun onCommand(action: String?, x: Int, y: Int, z: Int, extras: Bundle?, resultRequested: Boolean): Bundle? {
            if (action == WallpaperManager.COMMAND_TAP && !isPreview) {
                if (!tapped) { tapped = true; log("el inicio avisa los toques") }
                map?.tap(x.toFloat(), y.toFloat())
            }
            return super.onCommand(action, x, y, z, extras, resultRequested)
        }

        private fun close() {
            map?.destroy()
            map = null
        }

        private fun log(step: String) =
            WallLog.add(this@MapWallpaperService, "${if (isPreview) "vista previa" else "fondo"} ${hashCode() and 0xfff}: $step")
    }
}
