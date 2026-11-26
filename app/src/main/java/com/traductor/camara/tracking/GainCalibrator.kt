package com.traductor.camara.tracking

import kotlin.math.abs
import kotlin.math.sign

/**
 * Aprende cuánto se mueve de verdad el texto en pantalla por cada píxel que predice el giroscopio.
 *
 * Cada vez que un mismo texto se vuelve a leer, compara:
 *   movimiento observado (OCR)  vs.  movimiento predicho (giroscopio)
 * y ajusta una ganancia por eje con mínimos cuadrados (dando más peso a lo reciente).
 *
 * Así se corrigen solos los errores de escala o de dirección del giroscopio
 * en cada modelo de teléfono y en cada orientación, sin calibrar a mano.
 */
class GainCalibrator {

    @Volatile
    var gainX = 1f
        private set

    @Volatile
    var gainY = 1f
        private set

    private var crossX = 0f
    private var energyX = 0f
    private var crossY = 0f
    private var energyY = 0f

    /** Vuelve a empezar (por ejemplo, al girar la pantalla). */
    @Synchronized
    fun reset() {
        gainX = 1f
        gainY = 1f
        crossX = 0f
        energyX = 0f
        crossY = 0f
        energyY = 0f
    }

    /**
     * @param observedX movimiento del texto medido por el OCR entre dos lecturas (px)
     * @param predictedX movimiento predicho por el giroscopio en ese mismo intervalo (px, sin ganancia)
     * @param lineHeight altura del texto, para descartar emparejamientos erróneos
     */
    @Synchronized
    fun add(observedX: Float, predictedX: Float, observedY: Float, predictedY: Float, lineHeight: Float) {
        // Solo movimientos claros (el temblor pequeño lo compensa el estabilizador de la cámara)
        val minMotion = maxOf(MIN_MOTION_PX, lineHeight)
        if (isUsable(observedX, predictedX, minMotion, lineHeight)) {
            crossX = DECAY * crossX + observedX * predictedX
            energyX = DECAY * energyX + predictedX * predictedX
            if (energyX > MIN_EVIDENCE) gainX = bounded(crossX / energyX, gainX)
        }
        if (isUsable(observedY, predictedY, minMotion, lineHeight)) {
            crossY = DECAY * crossY + observedY * predictedY
            energyY = DECAY * energyY + predictedY * predictedY
            if (energyY > MIN_EVIDENCE) gainY = bounded(crossY / energyY, gainY)
        }
    }

    /**
     * Descarta movimientos pequeños y emparejamientos erróneos. El límite de error no depende
     * de la ganancia actual, así una ganancia equivocada no puede reforzarse a sí misma.
     */
    private fun isUsable(observed: Float, predicted: Float, minMotion: Float, lineHeight: Float): Boolean =
        abs(predicted) >= minMotion && abs(abs(observed) - abs(predicted)) < abs(predicted) + lineHeight * 3f

    /** La magnitud se mantiene entre 0,5 y 1,5; el signo lo decide la correlación (corrige ejes invertidos). */
    private fun bounded(estimate: Float, previous: Float): Float {
        val direction = if (estimate != 0f) sign(estimate) else sign(previous)
        return direction * abs(estimate).coerceIn(MIN_GAIN, MAX_GAIN)
    }

    private companion object {
        /** Solo se aprende de movimientos claros, no del temblor mínimo. */
        const val MIN_MOTION_PX = 20f

        /** Evidencia mínima acumulada (px²) antes de cambiar la ganancia inicial de 1. */
        const val MIN_EVIDENCE = 20_000f

        /** Peso de las mediciones anteriores frente a la nueva. */
        const val DECAY = 0.98f

        const val MIN_GAIN = 0.5f
        const val MAX_GAIN = 1.5f
    }
}
