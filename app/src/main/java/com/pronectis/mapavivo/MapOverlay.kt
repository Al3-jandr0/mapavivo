package com.pronectis.mapavivo

import android.content.Context
import android.graphics.Canvas
import android.view.View
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

/** Dibuja tu posición y tus lugares sobre un mapa en movimiento. */
class MapOverlay(context: Context) : View(context) {
    var map: MapLibreMap? = null
    var places: List<Place> = emptyList()
    var fix: Pair<Double, Double>? = null
    var accent = 0
    /** Hacia dónde apunta el celular, o null si no se sabe. */
    var heading: Float? = null
    private val painter = PinPainter(resources.displayMetrics.density)

    override fun onDraw(canvas: Canvas) {
        val map = map ?: return
        val pins = places.map { p ->
            val at = map.projection.toScreenLocation(LatLng(p.lat, p.lon))
            Pin(p.name, p.kind, p.note, p.priority, p.lat, p.lon, at.x, at.y)
        }
        val here = fix
        painter.drawPins(canvas, pins, 0f, 0f, 1f, width, height, here?.let { painter.nearest(pins, it.first, it.second) })
        if (here != null) {
            val at = map.projection.toScreenLocation(LatLng(here.first, here.second))
            painter.drawMarker(canvas, at.x, at.y, accent, heading?.let { it - map.cameraPosition.bearing.toFloat() })
        }
    }
}
