package com.pronectis.mapavivo

import android.app.Activity
import android.content.Intent
import android.graphics.RectF
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.geojson.Point
import java.time.LocalDateTime
import kotlin.math.hypot
import kotlin.math.roundToInt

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

    /** Ficha del negocio. [saved] corre si se lo guardó como lugar o se le puso una misión. */
    fun show(activity: Activity, shop: Shop, transit: TransitSheet? = null, saved: () -> Unit) = Ui.sheet(activity, shop.title, 0.62f, dim = false, beside = true, head = head(activity, shop)) { dialog, box ->
        fun toast(text: String) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()
        fun open(intent: Intent, sorry: String) = try { activity.startActivity(intent) } catch (_: Exception) { toast(sorry) }
        fun act(icon: Int, label: String, description: String, run: () -> Unit) = Ui.Action(icon, label, description) { dialog.dismiss(); run() }

        box.addView(Ui.actions(activity, listOf(
            act(R.drawable.l_map, "Ver", "Ver en Google Maps") { if (!shop.openInGoogleMaps(activity)) toast("No se pudo abrir Google Maps.") },
            act(R.drawable.l_navigation, "Ir", "Cómo llegar") {
                route(activity, shop.lat, shop.lon)
            },
            act(R.drawable.l_bookmark, "Guardar", "Guardar en mis lugares") {
                PlaceSheet.show(activity, shop.lat, shop.lon, shop.title) { place -> saved(); toast("Guardado: ${place.name}") }
            },
            act(R.drawable.l_flag, "Misión", "Nueva misión acá") {
                MissionSheet.at(activity, "Ir a ${shop.title}", shop.lat to shop.lon) { spot ->
                    if (spot != null) activity.startActivity(Intent(activity, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_SPOT, spot))
                    saved()
                    toast("Misión guardada")
                }
            },
        )))

        if (shop.subclass in STOPS) box.addView(TransitSheet.passing(activity, shop.lat, shop.lon) { line -> transit?.let { dialog.dismiss(); it.choose(line) } })
        val data = MiniUi.column(activity)
        box.addView(data, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, 6) })
        if (!Prefs(activity).shopInfo) return@sheet
        fun row(icon: Int, text: String, color: Int = android.graphics.Color.WHITE, detail: String = "", does: String = "", run: (() -> Unit)? = null) = data.addView(row(activity, icon, text, color, detail).apply {
            if (run != null) {
                background = Ui.pressable(android.graphics.Color.TRANSPARENT, 0f)
                contentDescription = "$does: $text"
                isFocusable = true
                setOnClickListener { run() }
            }
        })
        fun paint(answer: ShopLookup.Answer?) {
            data.removeAllViews()
            when (answer) {
                null -> row(R.drawable.l_info, "Buscando más datos…", Ui.MUTED)
                ShopLookup.Offline -> row(R.drawable.l_rotate_ccw, "No se pudieron buscar más datos", Ui.MUTED, "Tocá para probar de nuevo", "Reintentar") {
                    paint(null)
                    ShopLookup.find(activity, shop, { dialog.isShowing }) { if (dialog.isShowing) paint(it) }
                }
                ShopLookup.Nothing -> row(R.drawable.l_info, "No hay más datos cargados de este lugar", Ui.MUTED)
                is ShopLookup.Found -> {
                    val info = answer.info
                    if (info.hours.isNotEmpty()) {
                        val hours = Hours.parse(info.hours)
                        if (hours == null) row(R.drawable.l_clock, info.hours) else {
                            val (on, status) = hours.status(LocalDateTime.now())
                            row(R.drawable.l_clock, status, if (on) OPEN else SHUT, hours.lines().joinToString("\n"))
                        }
                    }
                    if (info.address.isNotEmpty()) row(R.drawable.l_pin, info.address)
                    if (info.phone.isNotEmpty()) row(R.drawable.l_phone, info.phone, detail = "Tocá para llamar", does = "Llamar") {
                        open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", info.phone, null)), "No hay una app para llamar.")
                    }
                    info.web?.let { (name, url) ->
                        row(R.drawable.l_globe, if (name == "Página") Uri.parse(url).host?.removePrefix("www.") ?: url else name, detail = if (name == "Página") "Abrir la página" else url.substringAfter("://"), does = "Abrir") {
                            open(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "No se pudo abrir la página.")
                        }
                    }
                    if (info.cuisine.isNotEmpty()) row(R.drawable.l_utensils, info.cuisine)
                    if (info.extras.isNotEmpty()) row(R.drawable.l_tag, info.extras.joinToString(" · "))
                    if (info.about.isNotEmpty()) row(R.drawable.l_info, info.about.take(240))
                }
            }
            data.addView(Ui.text(activity, "Datos: © OpenStreetMap, los carga su comunidad", 11f, Ui.MUTED).apply { setPadding(0, Ui.dp(activity, 8), 0, 0) })
        }
        val known = ShopLookup.saved(activity, shop)
        paint(known)
        if (known == null) ShopLookup.find(activity, shop, { !activity.isDestroyed }) { if (dialog.isShowing) paint(it) }
    }

    private fun head(activity: Activity, shop: Shop): View {
        val icon = shop.group?.kinds?.firstOrNull { shop.subclass in it.types }?.let { Icons(activity).shop(it, 46f, Prefs(activity).world) }
        return head(activity, icon, shop.title, shop.type.takeIf { it != shop.title }, shop.lat to shop.lon)
    }

    /** El cuadrado del mapa con el nombre al lado, qué es y a cuánto queda. */
    fun head(activity: Activity, icon: android.graphics.Bitmap?, title: String, type: String?, spot: Pair<Double, Double>): View {
        fun dp(value: Int) = Ui.dp(activity, value)
        val far = MissionStore.meters(Prefs(activity).lastFix(), spot)
        // Las cuadras alargan el camino: un 30 % más que en línea recta, a 80 metros por minuto.
        val walk = far?.takeIf { it < 3_000 }?.let { "${(it * 1.3f / 80).roundToInt().coerceAtLeast(1)} min a pie" }
        return LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            if (icon != null) addView(ImageView(activity).apply { setImageBitmap(icon) }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(14) })
            addView(MiniUi.column(activity).apply {
                addView(Ui.text(activity, title, 20f, bold = true).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
                addView(Ui.text(activity, listOfNotNull(type, far?.let { PinPainter.formatDistance(it) }, walk).joinToString(" · "), 14f, Ui.MUTED))
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        }
    }

    /** Abre el camino hasta ese punto en Google Maps. */
    fun route(activity: Activity, lat: Double, lon: Double) = try {
        activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$lat,$lon")))
    } catch (_: Exception) { Toast.makeText(activity, "No se pudo abrir Google Maps.", Toast.LENGTH_SHORT).show() }

    private fun row(activity: Activity, icon: Int, text: String, color: Int, detail: String) = LinearLayout(activity).apply {
        setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 10))
        addView(ImageView(activity).apply { setImageResource(icon); setColorFilter(Ui.PINK) }, LinearLayout.LayoutParams(Ui.dp(activity, 20), Ui.dp(activity, 20)).apply { topMargin = Ui.dp(activity, 1); marginEnd = Ui.dp(activity, 14) })
        addView(MiniUi.column(activity).apply {
            addView(Ui.text(activity, text, 15f, color))
            if (detail.isNotEmpty()) addView(Ui.text(activity, detail, 13f, Ui.MUTED).apply { maxLines = 7; ellipsize = android.text.TextUtils.TruncateAt.END })
        }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
    }

    /** Donde paran colectivos. */
    private val STOPS = setOf("bus_stop", "bus_station", "station", "halt", "subway")
    private val OPEN = 0xFF8FE39A.toInt()
    private val SHUT = 0xFFFFB0A0.toInt()
}
