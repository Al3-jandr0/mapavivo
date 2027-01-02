package com.pronectis.mapavivo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import org.json.JSONException
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Dibujos de línea para las apps, uno por función. [tone] es su color en el estilo de colores.
 * [pattern] se busca en el nombre interno de la app; gana el primero que coincide.
 */
enum class AppKind(val title: String, val glyph: Int, val tone: ShopGroup, pattern: String) {
    TELEFONO("Teléfono", R.drawable.l_phone, ShopGroup.ALMACENES, """dialer|incallui|\.phone$"""),
    CHAT("Chat", R.drawable.l_messages_square, ShopGroup.PLATA, """whatsapp|telegram|signal|discord|messenger|orca|\.talk|slack|viber|tencent\.mm$|teams"""),
    MENSAJES("Mensajes", R.drawable.l_chat, ShopGroup.DEPORTE, """messaging|\.mms|\.sms"""),
    WEB("Navegador", R.drawable.l_web, ShopGroup.HOTELES, """chrome(?!cast)|browser|firefox|opera|brave|emmx|duckduckgo"""),
    CAMARA("Cámara", R.drawable.l_cam, ShopGroup.SERVICIOS, """camera|gcam"""),
    FOTOS("Fotos", R.drawable.l_img, ShopGroup.BELLEZA, """gallery|photos|\.photo|snapseed|lightroom|album"""),
    MAPAS("Mapas", R.drawable.l_map, ShopGroup.PASEOS, """apps\.maps|waze|\.maps|moovit|navigation|osmand"""),
    AJUSTES("Ajustes", R.drawable.l_settings, ShopGroup.AUTOS, """\.settings$"""),
    MUSICA("Música", R.drawable.l_music, ShopGroup.BELLEZA, """spotify|music(?!ally)|deezer|soundcloud|tidal|shazam|\.audio"""),
    RADIO("Radio y podcasts", R.drawable.l_radio, ShopGroup.CAFES, """radio|podcast|tunein|\.fm"""),
    VIDEO("Videos", R.drawable.l_play, ShopGroup.SALUD, """youtube|video|vlc|twitch|player|kick\."""),
    PELIS("Series y películas", R.drawable.l_clapperboard, ShopGroup.SALUD, """netflix|disney|avod|\.hbo|wbd\.|paramount|crunchyroll|stremio|\.flow|starplus|mubi"""),
    CORREO("Correo", R.drawable.l_mail, ShopGroup.SALUD, """\.gm$|mail|outlook|\.email"""),
    CALENDARIO("Calendario", R.drawable.l_cal, ShopGroup.COMIDA, """calendar|agenda"""),
    RELOJ("Reloj", R.drawable.l_clock, ShopGroup.KIOSCOS, """deskclock|\.clock|alarm"""),
    CALCULADORA("Calculadora", R.drawable.l_calculator, ShopGroup.AUTOS, """calculator|calc$"""),
    ARCHIVOS("Archivos", R.drawable.l_folder, ShopGroup.KIOSCOS, """files|filemanager|documentsui|fileexplorer|\.explorer"""),
    CONTACTOS("Contactos", R.drawable.l_user, ShopGroup.CAFES, """contacts"""),
    GENTE("Gente", R.drawable.l_users, ShopGroup.SERVICIOS, ""),
    NUBE("Nube", R.drawable.l_cloud, ShopGroup.DEPORTE, """apps\.docs$|drive|dropbox|skydrive|mega\.|cloud"""),
    NOTAS("Notas", R.drawable.l_note, ShopGroup.KIOSCOS, """keep$|notes|notepad|evernote|notion|onenote|todo|tasks"""),
    TIENDA("Tienda de apps", R.drawable.l_store, ShopGroup.PLATA, """vending|fdroid|appstore|\.store$|aurora|uptodown|apkpure"""),
    COMPRAS("Compras", R.drawable.l_cart, ShopGroup.TIENDAS, """mercadolibre|amazon|ebay|aliexpress|shopping|shein|temu|einnovation|\.shop|olx|tiendamia"""),
    BANCO("Banco y pagos", R.drawable.l_wallet, ShopGroup.PLATA, """mercadopago|bank|banco|walletnfcrel|wallet|uala|paypal|naranja|\.modo|binance|lemoncash|galicia|santander|bbva|personalpay|cuentadni|ripio"""),
    COMIDA("Comida", R.drawable.l_utensils, ShopGroup.COMIDA, """pedidosya|rappi|ubercab\.eats|food|mcdonald|burger|mostaza|recipe|cookpad"""),
    JUEGOS("Juegos", R.drawable.l_gamepad_2, ShopGroup.CAFES, """\.game|games|rockstar|minecraft|mojang|roblox|supercell|playstation|scee|xbox|steam|epicgames|activision|riotgames|nintendo|\.ea\.|gameloft"""),
    REDES("Redes", R.drawable.l_users, ShopGroup.TIENDAS, """instagram|facebook|twitter|barcelona|musically|tiktok|snapchat|reddit|pinterest|linkedin|mastodon|bsky|bereal|tumblr"""),
    ENTRENAR("Entrenamiento", R.drawable.l_run, ShopGroup.ALMACENES, """fitness|gym|workout|strava|hevy|nike|runtastic|trainer|strong"""),
    PESAS("Gimnasio", R.drawable.l_dumbbell, ShopGroup.ALMACENES, """"""),
    SALUD("Salud", R.drawable.l_heart_pulse, ShopGroup.SALUD, """health|salud|medic|doctor|osde|farmacity|meditation|headspace|calm\."""),
    VIAJES("Viajes", R.drawable.l_plane, ShopGroup.HOTELES, """airbnb|booking|despegar|airline|aerolineas|flybondi|jetsmart|latam|tripadvisor|flight"""),
    AUTO("Auto y taxi", R.drawable.l_car, ShopGroup.SERVICIOS, """ubercab|cabify|didi|indriver|taxi|gearhead"""),
    COLECTIVO("Colectivo y tren", R.drawable.l_bus, ShopGroup.TRANSPORTE, """\.sube|cuandosubo|transit|subte|trenes|bondi"""),
    CLIMA("Clima", R.drawable.l_cloud_sun, ShopGroup.HOTELES, """weather|clima|windy"""),
    TELE("Tele", R.drawable.l_tv, ShopGroup.TIENDAS, """\.tv|remote|chromecast|smartthings"""),
    ASISTENTE("Asistente", R.drawable.l_bot, ShopGroup.COMIDA, """openai|anthropic|claude|\.bard|gemini|copilot|perplexity|deepseek|assistant|\.grok"""),
    TRABAJO("Trabajo", R.drawable.l_briefcase, ShopGroup.ESTUDIO, """office|zoom|\.meet|tachyon|trello|jira|asana|\.sheets|\.slides|github"""),
    ESTUDIO("Estudio", R.drawable.l_graduation_cap, ShopGroup.ESTUDIO, """duolingo|classroom|moodle|coursera|udemy|school|anki"""),
    LIBROS("Libros y noticias", R.drawable.l_book_open, ShopGroup.ESTUDIO, """kindle|books|reader|news|infobae|clarin|lanacion|magazines|wattpad|wikipedia"""),
    SEGURIDAD("Seguridad", R.drawable.l_shield, ShopGroup.DEPORTE, """authenticator|vpn|security|password|bitwarden|safety|antivirus|miargentina"""),
    GRABADORA("Grabadora", R.drawable.l_mic, ShopGroup.SALUD, """recorder|voicesearch"""),
    BUSCAR("Buscar", R.drawable.l_search, ShopGroup.DEPORTE, """googlequicksearchbox|search|\.lens"""),
    LINTERNA("Linterna", R.drawable.l_flashlight, ShopGroup.KIOSCOS, """flashlight|torch|linterna"""),
    TRADUCTOR("Traductor", R.drawable.l_languages, ShopGroup.DEPORTE, """translate|deepl"""),
    DESCARGAS("Descargas", R.drawable.l_download, ShopGroup.ALMACENES, """download|torrent"""),
    DIBUJO("Dibujo y diseño", R.drawable.l_palette, ShopGroup.CAFES, """canva|figma|paint|sketch|draw|lvoverseas|inshot|picsart|adobe"""),
    CONFIG("Configuración", R.drawable.l_house_cog, ShopGroup.PLATA, """"""),
    WIDGETS("Widgets", R.drawable.l_grid, ShopGroup.CAFES, """kustom|widget"""),
    CHIP("Chip", R.drawable.l_card_sim, ShopGroup.AUTOS, """\.stk|simtoolkit"""),
    HERRAMIENTAS("Herramientas", R.drawable.l_wrench, ShopGroup.AUTOS, """tool|cleaner|support|diagnos"""),
    MASCOTAS("Mascotas", R.drawable.l_paw_print, ShopGroup.PASEOS, """\.pets|mascota"""),
    MISIONES("Misiones", R.drawable.l_flag, ShopGroup.BELLEZA, """"""),
    MAPA_VIVO("Mapa Vivo", R.drawable.l_pin, ShopGroup.BELLEZA, """"""),
    CASA("Casa", R.drawable.l_home, ShopGroup.PASEOS, """"""),
    CORAZON("Corazón", R.drawable.l_heart, ShopGroup.BELLEZA, """"""),
    ESTRELLA("Estrella", R.drawable.l_star, ShopGroup.KIOSCOS, """"""),
    ;

    private val regex = pattern.takeIf { it.isNotEmpty() }?.let { Regex(it) }

    companion object {
        fun of(app: App): AppKind? = when (MiniApp.of(app)) {
            MiniApp.FICHA -> CONTACTOS
            MiniApp.ENTRENAR -> ENTRENAR
            MiniApp.MISIONES -> MISIONES
            MiniApp.RELOJ -> RELOJ
            MiniApp.NOTAS -> NOTAS
            MiniApp.CONTACTOS -> GENTE
            MiniApp.CONFIG -> CONFIG
            null -> of(app.component.packageName)
        }

        private fun of(packageName: String): AppKind? = packageName.lowercase().let { name ->
            if (name.endsWith("pronectis.mapavivo")) MAPA_VIVO else entries.firstOrNull { it.regex?.containsMatchIn(name) == true }
        }
    }
}

enum class IconStyle(val title: String) { MAPA("Mapa"), ACENTO("Paleta"), COLORES("Colores"), ORIGINAL("Originales") }

/** Colores para elegir a mano: los de la paleta, que cambian de noche, y tres fijos. */
enum class IconTone(val title: String, private val group: ShopGroup?, private val fixed: Int = 0) {
    BLANCO("blanco", null, Color.WHITE),
    AZUL("azul noche", null, 0xFF1B1E3C.toInt()),
    NEGRO("negro", null, 0xFF0B0C10.toInt()),
    BELLEZA("1", ShopGroup.BELLEZA),
    CAFES("2", ShopGroup.CAFES),
    TIENDAS("3", ShopGroup.TIENDAS),
    DEPORTE("4", ShopGroup.DEPORTE),
    HOTELES("5", ShopGroup.HOTELES),
    PLATA("6", ShopGroup.PLATA),
    ALMACENES("7", ShopGroup.ALMACENES),
    KIOSCOS("8", ShopGroup.KIOSCOS),
    COMIDA("9", ShopGroup.COMIDA),
    SALUD("10", ShopGroup.SALUD),
    SERVICIOS("11", ShopGroup.SERVICIOS),
    AUTOS("12", ShopGroup.AUTOS),
    ;

    fun color(world: World): Int = group?.let { Skin.tone(world, it.color, it.nightColor) } ?: if (this == AZUL) Skin.now.base else fixed

    companion object { fun of(name: String?) = entries.firstOrNull { it.name == name } }
}

/** Lo que se eligió a mano para una app; null es automático. Los colores son los de la paleta puesta. [tone] es el color del fondo y [ink] el del dibujo. */
data class IconChoice(val kind: AppKind? = null, val tone: IconTone? = null, val ink: IconTone? = null, val original: Boolean = false, val own: Boolean = false)

/** Íconos de las apps con el estilo del mapa. */
class AppIcons(private val context: Context) {
    private val prefs = Prefs(context)
    private val icons = Icons(context)
    private val size = (SIZE_DP * context.resources.displayMetrics.density).roundToInt()
    private val cache = HashMap<String, Drawable>()
    private val letter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.createFromAsset(context.assets, "fonts/BarlowCondensed-Bold.ttf")
    }
    private var choices = readChoices()
    /** El juego de íconos de la paleta puesta. */
    private val pack get() = prefs.pack(prefs.world)

    /** Cambió la paleta, el estilo de íconos o una elección. */
    fun reset() {
        cache.clear()
        choices = readChoices()
    }

    /** [among]: las apps que se ven juntas. Si dos tienen la misma función, la segunda lleva su propia silueta para distinguirlas. */
    fun of(app: App, among: List<App>): Drawable = cache.getOrPut(app.key) {
        val choice = choices[app.key]
        val kind = AppKind.of(app)
        val twin = choice == null && kind != null &&
            among.firstOrNull { AppKind.of(it) == kind && choices[it.key]?.kind == null }?.key != app.key
        draw(app, choice, twin)
    }

    fun choice(app: App): IconChoice? = choices[app.key]

    /** Colores propios del botón del cajón de apps; sin ellos, sigue a los de todos los íconos. */
    var drawer: IconChoice
        get() = choices[DRAWER] ?: IconChoice()
        set(v) { choose(DRAWER, v); reset() }

    /** Fondo y dibujo del botón del cajón. En automático es rosado, salvo que el dibujo elegido no se vea ahí. */
    fun drawerColors(): Pair<Int, Int> {
        val front = (drawer.ink ?: prefs.iconInk)?.color(prefs.world)
        val back = (drawer.tone ?: prefs.iconBack)?.color(prefs.world) ?: when {
            front == null || contrast(front, Ui.PINK) > 2f -> Ui.PINK
            Color.luminance(front) > 0.2f -> NAVY
            else -> Color.WHITE
        }
        return back to inkOn(back, drawer.ink)
    }

    private fun inkOn(ground: Int, ink: IconTone?): Int = (ink ?: prefs.iconInk)?.color(prefs.world)?.takeIf { !alike(it, ground) }
        ?: if (Color.luminance(ground) > 0.2f) NAVY else Color.WHITE

    fun choose(app: App, choice: IconChoice?) = choose(app.key, choice)

    private fun choose(app: String, choice: IconChoice?) {
        val all = choices.toMutableMap()
        if (choice == null || choice == IconChoice()) all.remove(app) else all[app] = choice
        val world = prefs.world.file
        // Los colores de las otras paletas quedan como estaban.
        val colors = all.keys.plus(saved().keys().asSequence()).associateWith { saved().optJSONObject(it)?.optJSONObject("colores") ?: JSONObject() }
        val json = JSONObject()
        colors.forEach { (key, own) ->
            val c = all[key] ?: IconChoice()
            if (c.tone == null && c.ink == null) own.remove(world) else own.put(world, JSONObject().put("fondo", c.tone?.name).put("tinta", c.ink?.name))
            if (c == IconChoice() && own.length() == 0) return@forEach
            json.put(key, JSONObject().put("dibujo", c.kind?.name).put("original", c.original).put("silueta", c.own).put("colores", own))
        }
        prefs.sp.edit().putString(Prefs.KEY_APP_ICONS, json.toString()).apply()
    }

    /** Cambia el color de todos los íconos en la paleta puesta. Los que tenían un color propio en ella también toman el nuevo; su dibujo queda. */
    fun paintAll(ink: IconTone?, back: IconTone?) {
        val world = prefs.world.file
        val json = saved()
        for (key in json.keys().asSequence().toList()) {
            val app = json.getJSONObject(key)
            val colors = app.optJSONObject("colores") ?: continue
            colors.remove(world)
            if (colors.length() == 0 && !app.has("dibujo") && !app.optBoolean("original") && !app.optBoolean("silueta")) json.remove(key)
        }
        if (prefs.iconStyle == IconStyle.ORIGINAL && (ink != null || back != null)) prefs.iconStyle = IconStyle.MAPA
        prefs.iconInk = ink
        prefs.iconBack = back
        prefs.sp.edit().putString(Prefs.KEY_APP_ICONS, json.toString()).apply()
        reset()
    }

    private fun saved() = try { JSONObject(prefs.sp.getString(Prefs.KEY_APP_ICONS, null) ?: "{}") } catch (_: JSONException) { JSONObject() }

    private fun readChoices(): Map<String, IconChoice> = try {
        val json = saved()
        json.keys().asSequence().associateWith { key ->
            val saved = json.getJSONObject(key)
            val colors = saved.optJSONObject("colores")?.optJSONObject(prefs.world.file)
            IconChoice(
                AppKind.entries.firstOrNull { it.name == saved.optString("dibujo") },
                IconTone.of(colors?.optString("fondo")),
                IconTone.of(colors?.optString("tinta")),
                saved.optBoolean("original"),
                saved.optBoolean("silueta"),
            )
        }
    } catch (_: JSONException) { emptyMap() }

    /** Cómo quedaría [app] con [choice], sin guardarlo. */
    fun draw(app: App, choice: IconChoice?, twin: Boolean = false): Drawable {
        if (choice?.original == true || (prefs.iconStyle == IconStyle.ORIGINAL && (choice == null || choice == IconChoice()))) return app.icon
        val kind = choice?.kind ?: AppKind.of(app)
        // Sin función conocida, cada app tiene siempre el mismo color.
        val tone = kind?.tone ?: SPARE[Math.floorMod(app.component.packageName.hashCode(), SPARE.size)]
        val own = if (kind == null || twin || choice?.own == true) silhouette(app.icon)?.let { if (pack.set == GlyphSet.PIXEL) pixels(it) else it } else null
        return disc(choice?.tone, choice?.ink, tone) { canvas, front, full, room ->
            when {
                own != null -> own.let {
                    val scale = room * 0.96f / maxOf(it.width, it.height)
                    val w = it.width * scale / 2f
                    val h = it.height * scale / 2f
                    val paint = if (pack.set == GlyphSet.PIXEL) Paint() else Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    paint.colorFilter = PorterDuffColorFilter(front, PorterDuff.Mode.SRC_IN)
                    canvas.drawBitmap(it, null, RectF(full / 2f - w, full / 2f - h, full / 2f + w, full / 2f + h), paint)
                }
                kind != null -> icons.glyph(canvas, pack.glyph(context, kind.glyph), front, full / 2f, full / 2f, room)
                else -> {
                    letter.color = front
                    letter.textSize = room * 1.07f
                    val text = app.label.trim().take(1).uppercase()
                    canvas.drawText(text, full / 2f, full / 2f - (letter.ascent() + letter.descent()) / 2f, letter)
                }
            }
        }
    }

    /** El dibujo de un rubro, para elegirlo de la lista. */
    fun sample(kind: AppKind, tone: IconTone?, ink: IconTone?): Drawable =
        disc(tone, ink, kind.tone) { canvas, front, full, room -> icons.glyph(canvas, pack.glyph(context, kind.glyph), front, full / 2f, full / 2f, room) }

    /** Una muestra de otro juego de íconos, con los colores de ahora. */
    fun sample(other: IconPack): Drawable =
        disc(null, null, AppKind.TELEFONO.tone, other) { canvas, front, full, room -> icons.glyph(canvas, other.glyph(context, AppKind.TELEFONO.glyph), front, full / 2f, full / 2f, room) }

    /** La silueta en cuadritos, para los juegos de píxeles. */
    private fun pixels(art: Bitmap): Bitmap {
        val side = maxOf(art.width, art.height)
        val small = Bitmap.createScaledBitmap(art, (16 * art.width / side).coerceAtLeast(1), (16 * art.height / side).coerceAtLeast(1), true)
        val colors = IntArray(small.width * small.height)
        small.getPixels(colors, 0, small.width, 0, 0, small.width, small.height)
        for (i in colors.indices) colors[i] = if (colors[i] ushr 24 > 120) Color.BLACK else 0
        return Bitmap.createBitmap(colors, small.width, small.height, Bitmap.Config.ARGB_8888)
    }

    private fun swatch(tone: ShopGroup): Int = Skin.tone(prefs.world, tone.color, tone.nightColor)

    private fun contrast(a: Int, b: Int): Float {
        val (x, y) = Color.luminance(a) + 0.05f to Color.luminance(b) + 0.05f
        return maxOf(x, y) / minOf(x, y)
    }

    /** Dos colores casi iguales: el dibujo no se vería sobre el fondo. */
    private fun alike(a: Int, b: Int) =
        abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b)) < 60

    /** La placa del juego de íconos. La de GTA 6 es un círculo liso, como en los bocetos: azul con dibujo blanco si el mapa es claro, y al revés si es oscuro. */
    private fun disc(back: IconTone?, ink: IconTone?, usual: ShopGroup, pack: IconPack = this.pack, draw: (Canvas, Int, Float, Float) -> Unit): Drawable {
        val look = Look.of(context, prefs.world)
        val dark = Color.luminance(look.color(Tint.GROUND)) < 0.2f
        val ground = (back ?: prefs.iconBack)?.color(prefs.world) ?: when {
            pack.lit && prefs.iconStyle != IconStyle.ACENTO -> Skin.now.base
            prefs.iconStyle == IconStyle.COLORES -> swatch(usual)
            prefs.iconStyle == IconStyle.ACENTO -> look.color(Tint.ME)
            else -> if (dark) Skin.now.disc else Skin.now.base
        }
        // En los juegos de placa oscura el color lo lleva el dibujo.
        val own = if (!pack.lit || (ink ?: prefs.iconInk) != null) null else if (prefs.iconStyle == IconStyle.COLORES) swatch(usual) else Skin.now.accent
        val front = own?.takeIf { contrast(it, ground) > 3f } ?: inkOn(ground, ink)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val full = size.toFloat()
        draw(canvas, front, full, pack.plate(canvas, full, ground, front))
        return BitmapDrawable(context.resources, bitmap)
    }

    /** La silueta que la app trae para los íconos temáticos de Android, recortada; null si no trae una que sirva. */
    private fun silhouette(icon: Drawable): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val art = (icon as? AdaptiveIconDrawable)?.monochrome?.constantState?.newDrawable(context.resources)?.mutate() ?: return null
        val side = size * 2
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        art.setBounds(0, 0, side, side)
        art.setTint(Color.BLACK)
        art.draw(Canvas(bitmap))
        val pixels = IntArray(side * side)
        bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
        val box = Rect(side, side, -1, -1)
        var solid = 0
        for (i in pixels.indices) if (pixels[i] ushr 24 > 40) {
            val x = i % side
            val y = i / side
            box.set(minOf(box.left, x), minOf(box.top, y), maxOf(box.right, x), maxOf(box.bottom, y))
            solid++
        }
        // Vacía, o un bloque liso que no dibuja nada.
        if (solid < side || solid > side * side * 0.8f) return null
        return Bitmap.createBitmap(bitmap, box.left, box.top, box.width() + 1, box.height() + 1)
    }

    companion object {
        /** Hasta la 0.12 los colores valían para todas las paletas: pasan a la que está puesta. */
        fun migrate(context: Context) {
            val prefs = Prefs(context)
            val world = prefs.world.file
            val edit = prefs.sp.edit()
            for (key in listOf(Prefs.KEY_ICON_BACK, Prefs.KEY_ICON_INK)) prefs.sp.getString(key, null)?.let { edit.putString(key + "_" + world, it).remove(key) }
            try {
                val json = JSONObject(prefs.sp.getString(Prefs.KEY_APP_ICONS, null) ?: "{}")
                var old = false
                json.keys().forEach { key ->
                    val app = json.getJSONObject(key)
                    if (!app.has("color") && !app.has("tinta")) return@forEach
                    old = true
                    app.put("colores", JSONObject().put(world, JSONObject().put("fondo", app.remove("color")).put("tinta", app.remove("tinta"))))
                }
                if (old) edit.putString(Prefs.KEY_APP_ICONS, json.toString())
            } catch (_: JSONException) { }
            edit.apply()
        }

        private const val DRAWER = "cajon"
        private const val SIZE_DP = 48f
        private val NAVY get() = Skin.now.base
        private val SPARE = listOf(ShopGroup.DEPORTE, ShopGroup.BELLEZA, ShopGroup.COMIDA, ShopGroup.HOTELES, ShopGroup.CAFES, ShopGroup.KIOSCOS, ShopGroup.PLATA)
    }
}
