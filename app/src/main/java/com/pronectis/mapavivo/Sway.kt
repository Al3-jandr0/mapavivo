package com.pronectis.mapavivo

import kotlin.math.abs
import kotlin.math.exp

/**
 * Vaivén suave: compara cómo está el celular ahora con cómo venía estando en los últimos segundos.
 * Al moverlo el mapa se corre un poco, y si lo dejás quieto vuelve solo a su lugar, siempre con el norte arriba.
 */
class Sway {
    private var restHeading = Float.NaN
    private var restRoll = 0f
    private var restPitch = 0f
    private var last = 0L

    /** Grados de giro, y corrimiento lateral y de inclinación entre -1 y 1. */
    var turn = 0f
        private set
    var side = 0f
        private set
    var lean = 0f
        private set

    fun reset() { restHeading = Float.NaN; turn = 0f; side = 0f; lean = 0f }

    /** Avanza un cuadro. Devuelve true si algo cambió lo suficiente como para volver a dibujar. */
    fun step(heading: Float, roll: Float, pitch: Float, nowMs: Long): Boolean {
        if (restHeading.isNaN()) { restHeading = heading; restRoll = roll; restPitch = pitch; last = nowMs; return false }
        val dt = (nowMs - last).coerceIn(0, 200) / 1000f
        last = nowMs
        val forget = 1f - exp(-dt / REST_S)
        restHeading = (restHeading + angle(heading - restHeading) * forget + 360f) % 360f
        restRoll += (roll - restRoll) * forget
        restPitch += (pitch - restPitch) * forget
        val follow = 1f - exp(-dt / FOLLOW_S)
        // La curva se aplana al crecer: por más que des una vuelta entera, nunca pasa de MAX_TURN.
        val dTurn = soft(angle(heading - restHeading) / 45f) * MAX_TURN - turn
        val dSide = soft((roll - restRoll) * 2.5f) - side
        val dLean = soft((pitch - restPitch) * 2.5f) - lean
        if (abs(dTurn) < 0.25f && abs(dSide) < 0.02f && abs(dLean) < 0.02f) return false
        turn += dTurn * follow
        side += dSide * follow
        lean += dLean * follow
        return true
    }

    companion object {
        const val MAX_TURN = 14f
        private const val REST_S = 3f
        private const val FOLLOW_S = 0.18f

        fun angle(a: Float) = ((a % 360f) + 540f) % 360f - 180f
        private fun soft(x: Float) = x / (1f + abs(x))
    }
}
