package com.pronectis.mapavivo

import android.app.Activity
import android.graphics.Color
import android.graphics.RectF
import android.widget.LinearLayout
import android.widget.Toast
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.geojson.Point
import kotlin.math.hypot

/** Negocios que se tocan en un mapa interactivo: lo usan la app y la pantalla de inicio. */
object ShopSheet {
    /** El negocio más cercano al toque, si hay alguno a mano. */
    fun at(activity: Activity, map: MapLibreMap, point: LatLng): Shop? {
        val at = map.projection.toScreenLocation(point)
        val reach = Ui.dp(activity, 20)
        val (feature, spot) = map.queryRenderedFeatures(RectF(at.x - reach, at.y - reach, at.x + reach, at.y + reach), ShopGroup.LAYER)
            .mapNotNull { f -> (f.geometry() as? Point)?.let { f to it } }
            .minByOrNull { (_, p) -> map.projection.toScreenLocation(LatLng(p.latitude(), p.longitude())).let { hypot(it.x - at.x, it.y - at.y) } }
            ?: return null
        fun text(key: String) = if (feature.hasNonNullValueForProperty(key)) feature.getStringProperty(key) else ""
        return Shop(text("name"), text("subclass"), spot.latitude(), spot.longitude())
    }

    /** Ficha del negocio. [saved] corre si se lo guardó como lugar. */
    fun show(activity: Activity, shop: Shop, saved: () -> Unit) = Ui.sheet(activity, shop.title, 0.5f, dim = false) { dialog, box ->
        val far = MissionStore.meters(Prefs(activity).lastFix(), shop.lat to shop.lon)?.let { PinPainter.formatDistance(it) }
        fun toast(text: String) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()
        box.addView(Ui.text(activity, listOfNotNull(shop.type, far).joinToString(" · "), 15f, Ui.MUTED))
        fun option(label: String, color: Int, textColor: Int, action: () -> Unit) =
            box.addView(Ui.wideButton(activity, label, color, textColor) { dialog.dismiss(); action() },
                LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, 12) })
        option("Ver en Google Maps", Ui.PINK, Ui.DARK) {
            if (!shop.openInGoogleMaps(activity)) toast("No se pudo abrir Google Maps.")
        }
        option("Guardar en mis lugares", Ui.FIELD, Color.WHITE) {
            PlaceSheet.show(activity, shop.lat, shop.lon, shop.title) { place ->
                saved()
                toast("Guardado: ${place.name}")
            }
        }
    }
}
