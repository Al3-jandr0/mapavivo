package com.pronectis.mapavivo

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

/** Un gusto para mostrar en la ficha. */
enum class Like(val title: String, val glyph: Int) {
    MUSICA("Música", R.drawable.l_music), JUEGOS("Videojuegos", R.drawable.l_gamepad_2), FUTBOL("Fútbol", R.drawable.g_soccer), GIMNASIO("Gimnasio", R.drawable.l_dumbbell),
    CORRER("Correr", R.drawable.l_run), BICI("Bici", R.drawable.l_bike), CINE("Cine y series", R.drawable.l_clapperboard), LECTURA("Lectura", R.drawable.l_book_open),
    TECNOLOGIA("Tecnología", R.drawable.l_bot), COCINA("Cocina", R.drawable.l_utensils), CAFE("Café", R.drawable.g_coffee), VIAJES("Viajes", R.drawable.l_plane),
    AUTOS("Autos", R.drawable.l_car), ARTE("Arte", R.drawable.l_palette), FOTO("Fotografía", R.drawable.l_cam), MASCOTAS("Mascotas", R.drawable.l_paw_print),
    AMIGOS("Amigos", R.drawable.l_users), IDIOMAS("Idiomas", R.drawable.l_languages), NATURALEZA("Naturaleza", R.drawable.g_tree), COMPRAS("Ropa", R.drawable.g_shirt),
}

/** Lo que cada persona cuenta de sí misma en la ficha. Todo es opcional y queda en el teléfono. */
data class Profile(val name: String = "", val job: String = "", val city: String = "", val motto: String = "", val likes: List<Like> = emptyList(), val kg: Float = 0f) {
    fun toJson(): JSONObject = JSONObject().put("nombre", name).put("ocupacion", job).put("lugar", city).put("frase", motto).put("gustos", JSONArray(likes.map { it.name })).put("peso", kg.toDouble())

    companion object {
        const val MAX_LIKES = 6
        fun fromJson(o: JSONObject) = Profile(o.optString("nombre").take(24), o.optString("ocupacion").take(40), o.optString("lugar").take(30), o.optString("frase").take(80),
            o.optJSONArray("gustos")?.let { a -> (0 until a.length()).mapNotNull { i -> Like.entries.firstOrNull { it.name == a.getString(i) } } }.orEmpty().take(MAX_LIKES), o.optDouble("peso", 0.0).toFloat().let { if (it in WEIGHT) it else 0f })
        val WEIGHT = 25f..300f
    }
}

/** La foto de la ficha: un cuadrado guardado dentro de la app. */
object Photo {
    const val SIDE = 512
    private fun file(context: Context) = File(context.filesDir, "ficha.jpg")

    fun load(context: Context): Bitmap? = file(context).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    fun remove(context: Context) { file(context).delete() }
    fun save(context: Context, photo: Bitmap) = write(context, ByteArrayOutputStream().also { photo.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray())

    /** Primero aparte y después en su lugar: si se corta, queda la foto de antes. */
    private fun write(context: Context, bytes: ByteArray): Boolean {
        val fresh = File(context.filesDir, "ficha.tmp")
        return try { fresh.writeBytes(bytes); fresh.renameTo(file(context)) } catch (_: java.io.IOException) { false }
    }

    fun export(context: Context): String? = file(context).takeIf { it.exists() }?.let { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) }

    /** Los bytes de una foto de la copia; falla si no es una imagen. */
    fun check(text: String): ByteArray = Base64.decode(text, Base64.NO_WRAP).also { bytes ->
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        require(size.outWidth in 1..2048 && size.outHeight in 1..2048)
    }
    fun restore(context: Context, text: String?) { if (text == null) remove(context) else write(context, check(text)) }

    /** Lee la imagen elegida, achicada y derecha. Tarda: va fuera del hilo principal. */
    fun read(context: Context, uri: Uri): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val least = minOf(info.size.width, info.size.height)
            if (least > SIDE * 2) decoder.setTargetSampleSize(least / (SIDE * 2))
        } else {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
            val small = BitmapFactory.Options().apply { inSampleSize = Integer.highestOneBit(max(1, minOf(size.outWidth, size.outHeight) / (SIDE * 2))) }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, small) }
        }
    } catch (_: Exception) { null }

    /** Encuadrar la foto antes de guardarla. */
    fun frame(activity: Activity, photo: Bitmap, saved: () -> Unit) = Ui.sheet(activity, "Tu foto", 0.85f, dim = true) { dialog, box ->
        val side = activity.resources.displayMetrics.widthPixels - Ui.dp(activity, 40)
        val crop = Crop(activity, photo)
        box.addView(crop, LinearLayout.LayoutParams(Ui.MATCH, side))
        box.addView(Ui.text(activity, "Movela y acercala con los dedos.", 13f, Ui.MUTED), LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, 10) })
        box.addView(Ui.wideButton(activity, "Guardar", Ui.PINK, Ui.DARK) { if (save(activity, crop.result())) { dialog.dismiss(); saved() } },
            LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.dp(activity, 14) })
    }

    private class Crop(context: Context, private val photo: Bitmap) : View(context) {
        private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
        private val matrix = Matrix()
        private var zoom = 1f
        /** El punto de la foto que queda en el centro. Arranca un poco arriba, donde suele estar la cara. */
        private var midX = photo.width / 2f
        private var midY = photo.height * 0.42f
        private var lastX = 0f
        private var lastY = 0f
        private var fingers = 0

        private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean { zoom = (zoom * d.scaleFactor).coerceIn(1f, 5f); invalidate(); return true }
        })

        private fun place(side: Float): Matrix {
            val scale = side / minOf(photo.width, photo.height) * zoom
            val half = side / 2 / scale
            midX = midX.coerceIn(half, max(half, photo.width - half))
            midY = midY.coerceIn(half, max(half, photo.height - half))
            return matrix.apply { setTranslate(-midX, -midY); postScale(scale, scale); postTranslate(side / 2, side / 2) }
        }

        override fun onDraw(canvas: Canvas) = canvas.drawBitmap(photo, place(width.toFloat()), smooth)

        override fun onTouchEvent(event: MotionEvent): Boolean {
            parent.requestDisallowInterceptTouchEvent(true) // Si no, el panel se desplaza con la foto.
            pinch.onTouchEvent(event)
            val x = (0 until event.pointerCount).sumOf { event.getX(it).toDouble() }.toFloat() / event.pointerCount
            val y = (0 until event.pointerCount).sumOf { event.getY(it).toDouble() }.toFloat() / event.pointerCount
            // Al sumar o sacar un dedo cambia el punto medio: ese salto no mueve la foto.
            if (event.actionMasked == MotionEvent.ACTION_MOVE && event.pointerCount == fingers) {
                val scale = width.toFloat() / minOf(photo.width, photo.height) * zoom
                midX -= (x - lastX) / scale
                midY -= (y - lastY) / scale
                invalidate()
            }
            lastX = x
            lastY = y
            fingers = event.pointerCount
            return true
        }

        fun result(): Bitmap = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(photo, place(SIDE.toFloat()), smooth) }
    }
}
