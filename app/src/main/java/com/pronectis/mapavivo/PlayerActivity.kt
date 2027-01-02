package com.pronectis.mapavivo

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.concurrent.thread

/** La ficha de jugador: nivel por edad, rango por respeto, estadísticas y lo último que se ganó. */
class PlayerActivity : Activity() {
    private lateinit var player: Player
    private lateinit var box: LinearLayout
    private var allGains = false
    private var photo: Bitmap? = null

    private fun dp(value: Int) = Ui.dp(this, value)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        player = Player(this)
        photo = Photo.load(this)
        box = MiniUi.column(this)
        val scroll = ScrollView(this).apply { setBackgroundColor(MiniUi.NAVY); addView(box) }
        MiniUi.edges(this, scroll) { top, bottom -> box.setPadding(dp(20), dp(16) + top, dp(20), dp(24) + bottom) }
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        Campaign.sync(this).forEach { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        paint()
    }

    private fun number(value: Int) = "%,d".format(AR, value)

    private fun bar(part: Float, color: Int) = FrameLayout(this).apply {
        setBackgroundColor(MiniUi.FIELD)
        addView(View(context).apply { setBackgroundColor(color); pivotX = 0f; scaleX = part.coerceIn(0f, 1f) }, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
    }

    private fun paint() {
        val today = LocalDate.now()
        val gains = player.gains()
        val respect = gains.sumOf { it.respect }
        val rank = Rank.of(respect)
        box.removeAllViews()
        box.addView(MiniUi.row(this).apply {
            addView(MiniUi.title(context, "PERFIL", 40f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(ImageView(context).apply {
                setImageResource(R.drawable.l_pencil)
                setColorFilter(MiniUi.SUB)
                setPadding(dp(11), dp(11), dp(11), dp(11))
                background = Ui.pressable(MiniUi.NAVY, 0f)
                contentDescription = "Editar mis datos"
                isFocusable = true
                setOnClickListener { editProfile() }
            }, LinearLayout.LayoutParams(dp(46), dp(46)))
        })

        // La credencial: foto, nombre y nivel, que es la edad.
        val profile = player.profile
        val birth = player.birth
        val years = birth?.let { ChronoUnit.YEARS.between(it, today).toInt() }
        box.addView(MiniUi.row(this).apply {
            gravity = Gravity.TOP
            addView(FrameLayout(context).apply {
                background = GradientDrawable().apply { setColor(MiniUi.FIELD); setStroke(dp(4), rank.color) }
                setPadding(dp(4), dp(4), dp(4), dp(4))
                addView(ImageView(context).apply {
                    val photo = photo
                    if (photo != null) { setImageBitmap(photo); scaleType = ImageView.ScaleType.CENTER_CROP }
                    else { setImageResource(R.drawable.l_cam); setColorFilter(MiniUi.SUB); setPadding(dp(34), dp(34), dp(34), dp(34)) }
                }, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
                if (years != null) addView(MiniUi.title(context, "$years", 26f, MiniUi.NAVY).apply { gravity = Gravity.CENTER; setBackgroundColor(rank.color) },
                    FrameLayout.LayoutParams(dp(42), dp(38), Gravity.END or Gravity.BOTTOM))
                contentDescription = if (photo == null) "Poner mi foto" else "Cambiar mi foto"
                setOnClickListener { if (photo == null) pickPhoto() else photoOptions() }
            }, LinearLayout.LayoutParams(dp(124), dp(124)))
            addView(MiniUi.column(context).apply {
                addView(MiniUi.label(context, rank.title, rank.color))
                addView(MiniUi.title(context, profile.name.ifEmpty { "Tu nombre" }.uppercase(), 30f, if (profile.name.isEmpty()) MiniUi.SUB else Color.WHITE).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }, MiniUi.below(context, 2))
                addView(Ui.text(context, profile.job.ifEmpty { "Profesión o carrera" }, 15f, if (profile.job.isEmpty()) MiniUi.SUB else Color.WHITE).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }, MiniUi.below(context, 4))
                if (profile.city.isNotEmpty()) addView(Ui.text(context, profile.city, 14f, MiniUi.SUB).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, MiniUi.below(context, 2))
                contentDescription = "Editar mis datos"
                setOnClickListener { editProfile() }
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { marginStart = dp(16) })
        }, MiniUi.below(this, 16))
        if (profile.motto.isNotEmpty()) box.addView(Ui.text(this, "“${profile.motto}”", 16f).apply { setTypeface(typeface, android.graphics.Typeface.ITALIC) }, MiniUi.below(this, 14))
        profile.likes.chunked(3).forEach { three ->
            box.addView(LinearLayout(this).apply {
                three.forEachIndexed { i, like ->
                    addView(MiniUi.row(context).apply {
                        gravity = Gravity.CENTER
                        setBackgroundColor(MiniUi.FIELD)
                        addView(ImageView(context).apply { setImageResource(like.glyph); setColorFilter(MiniUi.SOFT_PINK) }, LinearLayout.LayoutParams(dp(16), dp(16)))
                        addView(Ui.text(context, like.title, 12f).apply { maxLines = 1; setPadding(dp(6), 0, 0, 0) })
                    }, LinearLayout.LayoutParams(0, dp(34), 1f).apply { if (i > 0) marginStart = dp(6) })
                }
                repeat(3 - three.size) { addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(6) }) }
            }, MiniUi.below(this, 8))
        }
        if (birth != null && years != null) {
            val before = birth.plusYears(years.toLong())
            val next = birth.plusYears(years + 1L)
            val left = ChronoUnit.DAYS.between(today, next)
            box.addView(bar(ChronoUnit.DAYS.between(before, today).toFloat() / ChronoUnit.DAYS.between(before, next), MiniUi.PINK), MiniUi.below(this, 16, dp(8)))
            box.addView(Ui.text(this, "Nivel $years. " + if (left == 1L) "Falta 1 día para el ${years + 1}" else "Faltan $left días para el ${years + 1}", 13f, MiniUi.SUB), MiniUi.below(this, 5))
        }
        if (birth == null) box.addView(MiniUi.button(this, "Poner mi fecha de nacimiento", main = true, ::askBirth), MiniUi.below(this, 14))
        else if (years != null && years > 0 && ChronoUnit.DAYS.between(birth.plusYears(years.toLong()), today) < BIRTHDAY_DAYS) paintYear(birth.plusYears(years.toLong()), years, gains)

        val open = MissionStore.open(this)
        val stars = Stars.of(open, player.rests(), today)
        Sfx.stars(this, stars)
        if (player.resting) {
            box.addView(MiniUi.item(this, R.drawable.l_home, "Estás en el Refugio", "Las estrellas y las estadísticas no se mueven. Tocá para salir.") { player.resting = false; paint() }, MiniUi.below(this, 16))
        } else if (stars > 0) {
            val late = open.count { it.due != null && it.due < today }
            box.addView(MiniUi.column(this).apply {
                background = Ui.pressable(MiniUi.FIELD, 0f)
                setPadding(dp(14), dp(10), dp(14), dp(12))
                addView(Ui.text(context, android.text.SpannableString(Stars.text(Stars.MAX)).apply {
                    // Cada estrella ocupa dos caracteres, por la marca que pide el dibujo de texto.
                    setSpan(android.text.style.ForegroundColorSpan(MiniUi.LILAC), stars * 2, length, 0)
                }, 28f, MiniUi.ORANGE))
                addView(Ui.text(context, if (late == 1) "Tenés 1 misión atrasada. Cumplila o pasala a otro día." else "Tenés $late misiones atrasadas. Cumplilas o pasalas a otro día.", 14f, MiniUi.SUB))
                contentDescription = "$stars de ${Stars.MAX} estrellas"
                setOnClickListener { startActivity(MiniApp.MISIONES.intent(context)) }
            }, MiniUi.below(this, 16))
        }

        // Rango: el respeto.
        box.addView(MiniUi.label(this, "Respeto"), MiniUi.below(this, 28))
        box.addView(MiniUi.title(this, number(respect), 46f), MiniUi.below(this, 2))
        val next = rank.next
        if (next != null) {
            box.addView(bar((respect - rank.respect).toFloat() / (next.respect - rank.respect), rank.color), MiniUi.below(this, 8, dp(12)))
            box.addView(Ui.text(this, "Faltan ${number(next.respect - respect)} para ${next.title}", 14f, MiniUi.SUB), MiniUi.below(this, 8))
        } else box.addView(Ui.text(this, "Llegaste al rango más alto.", 14f, MiniUi.SUB), MiniUi.below(this, 6))

        box.addView(MiniUi.label(this, "Estadísticas"), MiniUi.below(this, 28))
        player.levels(today, gains).forEach { (stat, level) -> box.addView(card(stat, level, today), MiniUi.below(this, 10)) }

        box.addView(MiniUi.label(this, "Exploración"), MiniUi.below(this, 28))
        box.addView(if (Prefs(this).fog) FogSheet.card(this, CARD) { FogSheet.show(this, null, ::paint) }
            else MiniUi.item(this, R.drawable.l_cloud, "Niebla de guerra", "Tapá el mapa y destapalo caminando") { FogSheet.show(this, null, ::paint) }, MiniUi.below(this, 10))

        Body.paint(this, box, ::paint)
        paintNumbers(gains)
        box.addView(MiniUi.label(this, "Lo último que ganaste"), MiniUi.below(this, 28))
        paintGains(gains)
        if (!player.resting) box.addView(MiniUi.item(this, R.drawable.l_home, "Refugio", "Para vacaciones o enfermedad: congela estrellas y estadísticas") { askRest() }, MiniUi.below(this, 28))
    }

    /** Una estadística, como en el teléfono del juego: nombre, nivel, anillo y cuánto falta para que empiece a bajar. */
    private fun card(stat: Stat, level: Level, today: LocalDate) = MiniUi.column(this).apply {
        background = Ui.pressable(CARD, 0f)
        setPadding(dp(16), dp(14), dp(14), dp(14))
        addView(MiniUi.row(context).apply {
            addView(MiniUi.column(context).apply {
                addView(Ui.text(context, player.title(stat), 18f, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
                addView(Ui.text(context, "Nivel ${level.number}/${Level.STEPS.size}", 16f))
                addView(Ui.text(context, level.missing?.let { "Faltan $it puntos para el ${level.number + 1}" } ?: "Nivel máximo", 13f, MiniUi.SUB), MiniUi.below(context, 2))
            }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            addView(LevelRing(context, stat.glyph, level.part, stat.color), LinearLayout.LayoutParams(dp(74), dp(74)))
        })
        val falls = level.fallsFrom
        if (falls != null && level.shown > 0 && !player.resting) {
            val left = level.window(today)
            val falling = falls <= today
            addView(MiniUi.column(context).apply {
                setBackgroundColor(if (falling) FALLING else if (left < 0.34f) SOON else FINE)
                setPadding(dp(12), dp(8), dp(12), dp(11))
                addView(MiniUi.row(context).apply {
                    addView(Ui.text(context, if (!falling) "Ventana de rutina" else if (level.shown <= level.floor) "Sin rutina" else "Está bajando", 14f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                    addView(ImageView(context).apply { setImageResource(R.drawable.l_hourglass); setColorFilter(Color.WHITE) }, LinearLayout.LayoutParams(dp(16), dp(16)))
                })
                addView(FrameLayout(context).apply {
                    setBackgroundColor(0x55000000)
                    addView(View(context).apply { setBackgroundColor(Color.WHITE); pivotX = 0f; scaleX = left }, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
                }, MiniUi.below(context, 6, dp(6)))
            }, MiniUi.below(context, 12))
        }
        contentDescription = "${player.title(stat)}: nivel ${level.number} de ${Level.STEPS.size}"
        isFocusable = true
        setOnClickListener { openStat(stat, level) }
    }

    /** Lo hecho hasta ahora, en seis datos. */
    private fun paintNumbers(gains: List<Gain>) {
        val workouts = Workouts(this)
        val streak = Campaign.streak(this).count
        val days = gains.firstOrNull()?.let { ChronoUnit.DAYS.between(it.day, LocalDate.now()) + 1 } ?: 0
        box.addView(MiniUi.label(this, "En números"), MiniUi.below(this, 28))
        listOf(
            "${gains.count { it.id.startsWith("m") }}" to "misiones", Fmt.km(workouts.runs().sumOf { it.meters }.toDouble()) to "kilómetros", "${workouts.sessions().size}" to "gimnasio",
            "$streak" to "racha", "${gains.maxOfOrNull { it.respect } ?: 0}" to "mayor premio", number(days.toInt()) to if (days == 1L) "día jugado" else "días jugados",
        ).chunked(3).forEach { three ->
            box.addView(LinearLayout(this).apply { three.forEach { (value, name) -> addView(MiniUi.stat(context, value, name, 30f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f)) } }, MiniUi.below(this, 10))
        }
    }

    // --- Datos propios ---

    private fun editProfile() = Ui.sheet(this, "Mis datos", 0.85f, dim = true) { dialog, sheet ->
        val now = player.profile
        fun field(label: String, value: String, max: Int) = Ui.field(this, label).apply {
            filters = arrayOf(android.text.InputFilter.LengthFilter(max))
            setText(value)
            sheet.addView(this, gap(if (sheet.childCount == 0) 0 else 8))
        }
        val name = field("Nombre o apodo", now.name, 24)
        val job = field("Profesión o carrera", now.job, 40)
        val city = field("Barrio o ciudad", now.city, 30)
        val motto = field("Una frase tuya", now.motto, 80)
        val weight = Ui.field(this, "Peso en kg (para las calorías)").apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setRawInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
            if (now.kg > 0) setText(Fmt.kg(now.kg))
            sheet.addView(this, gap(8))
        }
        val birth = birthField().also { sheet.addView(it, gap(8)) }
        sheet.addView(Ui.text(this, "Lo que te gusta (hasta ${Profile.MAX_LIKES})", 13f, Ui.MUTED), gap(16))
        val likes = now.likes.toMutableList()
        Like.entries.chunked(4).forEach { four ->
            sheet.addView(LinearLayout(this).apply {
                four.forEachIndexed { i, like ->
                    addView(MiniUi.column(context).apply {
                        gravity = Gravity.CENTER
                        val icon = ImageView(context).apply { setImageResource(like.glyph) }
                        val text = Ui.text(context, like.title, 11f).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, dp(4), 0, 0) }
                        fun paint() {
                            val on = like in likes
                            background = Ui.pressable(if (on) Ui.LIGHT else Ui.FIELD, dp(14).toFloat())
                            icon.setColorFilter(if (on) Ui.DARK else Color.WHITE)
                            text.setTextColor(if (on) Ui.DARK else Color.WHITE)
                            isSelected = on
                        }
                        addView(icon, LinearLayout.LayoutParams(dp(20), dp(20)))
                        addView(text)
                        paint()
                        contentDescription = like.title
                        isFocusable = true
                        setOnClickListener { if (like in likes) likes -= like else if (likes.size < Profile.MAX_LIKES) likes += like; paint() }
                    }, LinearLayout.LayoutParams(0, dp(58), 1f).apply { if (i > 0) marginStart = dp(6) })
                }
            }, gap(8))
        }
        sheet.addView(Ui.wideButton(this, "Guardar", Ui.PINK, Ui.DARK) {
            val kg = weight.text.toString().trim().replace(',', '.').let { if (it.isEmpty()) 0f else it.toFloatOrNull() }
            if (kg == null || (kg != 0f && kg !in Profile.WEIGHT)) { weight.error = "Entre 25 y 300 kg"; weight.requestFocus(); return@wideButton }
            if (!saveBirth(birth)) return@wideButton
            fun value(field: EditText) = field.text.toString().trim()
            player.profile = Profile(value(name), value(job), value(city), value(motto), likes, kg)
            if (kg != 0f && kg != now.kg) Body(this).put(Size.PESO, kg)
            dialog.dismiss()
            paint()
        }, gap(16))
        sheet.addView(Ui.text(this, "Queda en este teléfono y en tu copia de seguridad.", 12f, Ui.MUTED), gap(10))
    }

    private fun photoOptions() = Ui.sheet(this, "Tu foto", 0.4f, dim = true) { dialog, sheet ->
        sheet.addView(Ui.actions(this, listOf(
            Ui.Action(R.drawable.l_img, "Cambiar", "Elegir otra foto") { dialog.dismiss(); pickPhoto() },
            Ui.Action(R.drawable.l_trash, "Sacar", "Sacar la foto", Ui.PINK) { dialog.dismiss(); Photo.remove(this); photo = null; paint() },
        )))
    }

    private fun pickPhoto() {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_PHOTO)
        } catch (_: android.content.ActivityNotFoundException) { Toast.makeText(this, "No hay una app para elegir fotos.", Toast.LENGTH_LONG).show() }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (requestCode != REQ_PHOTO || resultCode != RESULT_OK) return
        thread {
            val found = Photo.read(this, uri)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (found == null) Toast.makeText(this, "No se pudo leer esa imagen.", Toast.LENGTH_LONG).show()
                else Photo.frame(this, found) { photo = Photo.load(this); paint() }
            }
        }
    }

    private fun askRest() = Ui.sheet(this, "Refugio", 0.5f, dim = true) { dialog, sheet ->
        sheet.addView(Ui.text(this, "Mientras estés en el Refugio no aparecen estrellas y las estadísticas no bajan. Lo que hagas suma igual. Salís cuando quieras desde tu perfil.", 15f, Ui.MUTED))
        sheet.addView(Ui.wideButton(this, "Entrar al Refugio", Ui.PINK, Ui.DARK) { player.resting = true; dialog.dismiss(); paint() }, gap(16))
    }

    private fun paintGains(gains: List<Gain>) {
        if (gains.isEmpty()) {
            box.addView(Ui.text(this, "Cumplí una misión o entrená para empezar a sumar. Entrenar suma desde 15 minutos de gimnasio o 1 km de salida.", 15f, MiniUi.SUB), MiniUi.below(this, 8))
            return
        }
        gains.reversed().take(if (allGains) MAX_GAINS else SHORT).forEach { gain ->
            box.addView(MiniUi.row(this).apply {
                addView(MiniUi.column(context).apply {
                    addView(Ui.text(context, gain.name, 16f).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
                    addView(Ui.text(context, "${day(gain.day)} · ${player.title(gain.stat)}", 13f, MiniUi.SUB))
                }, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                addView(MiniUi.title(context, "+${gain.respect}", 24f, gain.stat.color))
            }, MiniUi.below(this, 12))
        }
        if (!allGains && gains.size > SHORT) box.addView(MiniUi.button(this, "Ver más", main = false) { allGains = true; paint() }, MiniUi.below(this, 14))
    }

    /** Resumen del año que terminó en el cumpleaños [birthday]. */
    private fun paintYear(birthday: LocalDate, level: Int, gains: List<Gain>) {
        val start = birthday.minusYears(1)
        val year = gains.filter { it.day >= start && it.day < birthday }
        val meters = Workouts(this).runs().filter { run -> year.any { it.id == "s${run.id}" } }.sumOf { it.meters }
        val now = player.levels(birthday.minusDays(1), gains)
        val before = player.levels(start.minusDays(1), gains)
        box.addView(MiniUi.column(this).apply {
            setBackgroundColor(MiniUi.FIELD)
            setPadding(dp(14), dp(12), dp(14), dp(14))
            addView(MiniUi.label(context, "Feliz cumpleaños", MiniUi.ORANGE))
            addView(MiniUi.title(context, "SUBISTE AL NIVEL $level", 28f))
            addView(LinearLayout(context).apply {
                addView(MiniUi.stat(context, "${year.count { it.id.startsWith("m") }}", "misiones", 28f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                addView(MiniUi.stat(context, Fmt.km(meters.toDouble()), "kilómetros", 28f), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
                addView(MiniUi.stat(context, number(year.sumOf { it.respect }), "respeto", 28f))
            }, MiniUi.below(context, 10))
            val rises = Stat.entries.map { it to now.getValue(it).number - before.getValue(it).number }.filter { it.second > 0 }
            if (rises.isNotEmpty()) addView(Ui.text(context, rises.joinToString(" · ") { (stat, n) -> "${player.title(stat)} +$n" }, 14f), MiniUi.below(context, 10))
        }, MiniUi.below(this, 16))
    }

    private fun day(date: LocalDate): String = when (date) {
        LocalDate.now() -> "Hoy"
        LocalDate.now().minusDays(1) -> "Ayer"
        else -> date.format(DateTimeFormatter.ofPattern(if (date.year == LocalDate.now().year) "EEE d MMM" else "d MMM yyyy", AR))
    }

    private fun gap(top: Int) = LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { topMargin = dp(top) }

    private fun birthField() = Ui.field(this, "Nacimiento: día/mes/año").apply {
        inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE
        player.birth?.let { setText(it.format(DateTimeFormatter.ofPattern("d/M/yyyy"))) }
    }

    /** Vacía, la borra. Devuelve false si lo escrito no es una fecha. */
    private fun saveBirth(field: EditText): Boolean {
        val text = field.text.toString()
        val date = Player.parseBirth(text)
        if (date == null && text.isNotBlank()) { field.error = "Escribila así: 24/10/1990"; field.requestFocus(); return false }
        player.birth = date
        return true
    }

    private fun askBirth() {
        Ui.sheet(this, "Fecha de nacimiento", 0.6f, dim = true) { dialog, sheet ->
            sheet.addView(Ui.text(this, "Tu nivel es tu edad y sube en cada cumpleaños. La fecha queda en este teléfono y en tu copia de seguridad.", 15f, Ui.MUTED))
            val field = birthField()
            sheet.addView(field, gap(14))
            sheet.addView(Ui.wideButton(this, "Guardar", Ui.PINK, Ui.DARK) {
                if (field.text.isBlank()) { field.error = "Escribila así: 24/10/1990"; return@wideButton }
                if (!saveBirth(field)) return@wideButton
                dialog.dismiss()
                paint()
            }, gap(16))
        }
    }

    private fun openStat(stat: Stat, level: Level) {
        Ui.sheet(this, player.title(stat), 0.7f, dim = true) { dialog, sheet ->
            sheet.addView(Ui.text(this, "Sube con: ${stat.from}.", 15f, Ui.MUTED))
            sheet.addView(Ui.text(this, "Tenés ${number(level.shown)} puntos. " + (level.missing?.let { "Con $it más llegás al nivel ${level.number + 1}." } ?: "Es el nivel máximo."), 15f), gap(10))
            val falls = level.fallsFrom
            if (falls != null && level.shown > 0) sheet.addView(Ui.text(this, when {
                level.shown <= level.floor -> "No baja más que esto: es la mitad de tu mejor marca, ${number(level.best)}."
                falls <= LocalDate.now() -> "Está bajando ${level.loss} puntos por semana, hasta ${number(level.floor)}."
                else -> "La ventana de rutina llega hasta el ${falls.format(DateTimeFormatter.ofPattern("d 'de' MMMM", AR))}: si no hacés nada antes, baja ${level.loss} puntos por semana."
            }, 15f), gap(10))
            sheet.addView(Ui.iconText(this, "Nombre", 13f, Ui.MUTED), gap(16))
            val field = Ui.field(this, stat.title).apply { setText(player.title(stat)) }
            sheet.addView(field, gap(8))
            sheet.addView(Ui.wideButton(this, "Guardar nombre", Ui.PINK, Ui.DARK) {
                player.rename(stat, field.text.toString().trim().take(16))
                dialog.dismiss()
                paint()
            }, gap(14))
        }
    }

    private companion object {
        val AR = Locale("es", "AR")
        const val SHORT = 6
        /** El bordó de las tarjetas del juego y los tres estados de la ventana de rutina. */
        val CARD get() = Skin.now.card
        val FINE get() = Skin.now.fine
        val SOON get() = Skin.now.soon
        val FALLING get() = Skin.now.falling
        const val REQ_PHOTO = 3
        const val MAX_GAINS = 200
        /** El resumen del año se ve en el cumpleaños y los días que siguen. */
        const val BIRTHDAY_DAYS = 7
    }
}
