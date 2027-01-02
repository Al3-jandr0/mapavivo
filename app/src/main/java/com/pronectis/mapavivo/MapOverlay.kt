package com.pronectis.mapavivo

import android.content.Context
import android.graphics.Canvas
import android.view.View
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

/** Dibuja tu posición y tus lugares sobre un mapa en movimiento. */
class MapOverlay(context: Context) : View(context) {
    var map: MapLibreMap? = null
    /** Lugares importantes y misiones; acá se les pone la posición en pantalla. */
    var pins: List<Pin> = emptyList()
    var fix: Pair<Double, Double>? = null
    var accent = 0
    /** Cuánto está corrido el mapa hacia la derecha respecto de esta vista. */
    var shift = 0f
    /** Hacia dónde apunta el celular, o null si no se sabe. */
    var heading: Float? = null
    /** Avance de la onda sobre tu posición, de 0 a 1; null si no hay ninguna. */
    var ping: Float? = null
    private val painter = PinPainter(context)
    private val clock = ClockPainter(context)
    private val prefs = Prefs(context)
    /** Muestra el reloj como va a quedar en el inicio, mientras se lo ajusta. */
    var clockLook: Look? = null

    /** La marca que está en ese punto del mapa, o null. */
    fun pinAt(point: LatLng): Pin? = map?.projection?.toScreenLocation(point)?.let { painter.pinAt(it.x + shift, it.y) }

    override fun onDraw(canvas: Canvas) {
        val map = map ?: return
        val center = map.cameraPosition.target ?: return
        val near = Pin.around(pins, center.latitude, center.longitude, map.cameraPosition.zoom, height / resources.displayMetrics.density)
        val placed = near.map { p ->
            val at = map.projection.toScreenLocation(LatLng(p.lat, p.lon))
            p.copy(x = at.x + shift, y = at.y)
        }
        clockLook?.let { if (prefs.clock) clock.draw(canvas, prefs, it, width, height) }
        val here = fix
        painter.drawPins(canvas, placed, 0f, 0f, 1f, width, height)
        if (here != null) {
            val at = map.projection.toScreenLocation(LatLng(here.first, here.second))
            ping?.let { painter.drawPing(canvas, at.x + shift, at.y, accent, it) }
            painter.drawMarker(canvas, at.x + shift, at.y, accent, heading?.let { it - map.cameraPosition.bearing.toFloat() })
        }
    }
}
