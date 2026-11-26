package com.traductor.camara.motion

import android.content.Context
import android.view.OrientationEventListener
import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/**
 * Cómo está sostenido el teléfono (0°, 90°, 180° o 270°), aunque la pantalla esté bloqueada en vertical.
 * Sirve para saber si la foto saldrá vertical u horizontal.
 *
 * Con histéresis: solo cambia cuando el giro es claro (a menos de 30° de la nueva posición),
 * y no cambia cuando el teléfono está casi plano (por ejemplo, apuntando a un libro sobre la mesa),
 * que es justo cuando el sensor da valores al azar.
 */
class DeviceOrientation(context: Context) {

    private val _degrees = MutableStateFlow(0)

    /** 0 = normal, 90 = girado a la derecha (lado izquierdo arriba), 180 = de cabeza, 270 = girado a la izquierda. */
    val degrees: StateFlow<Int> = _degrees.asStateFlow()

    private val listener = object : OrientationEventListener(context) {
        override fun onOrientationChanged(orientation: Int) {
            if (orientation == ORIENTATION_UNKNOWN) return // teléfono plano: mantener la última
            val current = _degrees.value
            if (distance(orientation, current) < 60) return
            val nearest = ((orientation + 45) / 90 % 4) * 90
            if (distance(orientation, nearest) <= 30) _degrees.value = nearest
        }
    }

    /** Empieza a medir desde la orientación de la pantalla ([Surface.ROTATION_0]…). */
    fun start(displayRotation: Int) {
        _degrees.value = degreesOf(displayRotation)
        if (listener.canDetectOrientation()) listener.enable()
    }

    fun stop() = listener.disable()

    /** La orientación actual expresada como rotación de pantalla, la que usa la cámara. */
    val surfaceRotation: Int
        get() = when (_degrees.value) {
            90 -> Surface.ROTATION_270
            180 -> Surface.ROTATION_180
            270 -> Surface.ROTATION_90
            else -> Surface.ROTATION_0
        }

    companion object {
        /** Rotación de la pantalla → grados del teléfono (la inversa de [surfaceRotation]). */
        fun degreesOf(displayRotation: Int): Int = when (displayRotation) {
            Surface.ROTATION_90 -> 270
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 90
            else -> 0
        }

        private fun distance(a: Int, b: Int): Int {
            val d = abs(a - b) % 360
            return if (d > 180) 360 - d else d
        }
    }
}
