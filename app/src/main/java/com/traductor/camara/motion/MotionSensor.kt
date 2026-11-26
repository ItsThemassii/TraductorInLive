package com.traductor.camara.motion

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import kotlin.math.exp

/**
 * Mide con el giroscopio cuánto se desplaza la imagen de la cámara al girar el teléfono.
 *
 * El OCR tarda cientos de milisegundos por lectura; el giroscopio responde al instante.
 * Con él, la traducción se mueve junto con el letrero en cada cuadro de pantalla,
 * sin esperar a la siguiente lectura del OCR.
 *
 * En vertical: girar a izquierda/derecha (eje Y del teléfono) mueve la imagen en horizontal,
 * e inclinar arriba/abajo (eje X) la mueve en vertical. En horizontal los ejes se intercambian
 * según [displayRotation].
 */
class MotionSensor(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val gyroscope: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    /** Distancia focal en píxeles de la vista: convierte ángulos (radianes) en píxeles. */
    @Volatile
    var focalPx: Float = 0f

    private val times = LongArray(CAPACITY)
    private val anglesX = FloatArray(CAPACITY)
    private val anglesY = FloatArray(CAPACITY)
    private var head = -1
    private var size = 0
    private var angleX = 0f
    private var angleY = 0f
    private var smoothX = 0f
    private var smoothY = 0f
    private var lastTimestamp = 0L

    fun start() {
        gyroscope?.let { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
        synchronized(this) { lastTimestamp = 0L }
    }

    @Synchronized
    override fun onSensorChanged(event: SensorEvent) {
        if (lastTimestamp != 0L) {
            val dt = (event.timestamp - lastTimestamp) / 1_000_000_000f
            if (dt in 0f..0.1f) {
                angleX += event.values[0] * dt
                angleY += event.values[1] * dt
                // Filtro: el estabilizador óptico de la cámara ya compensa el temblor rápido
                // de la mano, así que solo se sigue el movimiento más lento (el real).
                val blend = 1f - exp(-dt / SMOOTHING_SECONDS)
                smoothX += (angleX - smoothX) * blend
                smoothY += (angleY - smoothY) * blend
            }
        } else {
            smoothX = angleX
            smoothY = angleY
        }
        lastTimestamp = event.timestamp
        head = (head + 1) % CAPACITY
        times[head] = event.timestamp
        anglesX[head] = smoothX
        anglesY[head] = smoothY
        if (size < CAPACITY) size++
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /** Giro de la pantalla (Surface.ROTATION_*): cambia qué eje del teléfono es "horizontal". */
    @Volatile
    var displayRotation: Int = Surface.ROTATION_0

    /**
     * Desplazamiento acumulado de la imagen (x, y en píxeles) en el instante [timeNs] (reloj elapsedRealtime).
     * El horizontal sale del giro alrededor del eje "arriba" de la pantalla y el vertical
     * del giro alrededor del eje "derecha", que dependen de cómo se sostiene el teléfono.
     */
    fun offsetAt(timeNs: Long): Pair<Float, Float> {
        val (ax, ay) = anglesAt(timeNs)
        val f = focalPx
        return when (displayRotation) {
            Surface.ROTATION_90 -> (f * ax) to (-f * ay)   // horizontal, girado a la izquierda
            Surface.ROTATION_180 -> (-f * ay) to (-f * ax) // vertical invertido
            Surface.ROTATION_270 -> (-f * ax) to (f * ay)  // horizontal, girado a la derecha
            else -> (f * ay) to (f * ax)                   // vertical normal
        }
    }

    /** Desplazamiento acumulado de la imagen en este momento. */
    fun offsetNow(): Pair<Float, Float> = offsetAt(Long.MAX_VALUE)

    @Synchronized
    private fun anglesAt(timeNs: Long): Pair<Float, Float> {
        if (size == 0) return 0f to 0f
        if (timeNs >= times[head]) return anglesX[head] to anglesY[head]

        var i = head
        repeat(size - 1) {
            val previous = (i - 1 + CAPACITY) % CAPACITY
            if (times[previous] <= timeNs) {
                val span = (times[i] - times[previous]).coerceAtLeast(1L)
                val t = (timeNs - times[previous]).toFloat() / span
                return (anglesX[previous] + (anglesX[i] - anglesX[previous]) * t) to
                    (anglesY[previous] + (anglesY[i] - anglesY[previous]) * t)
            }
            i = previous
        }
        return anglesX[i] to anglesY[i]
    }

    private companion object {
        /** ~2,5 segundos de historial a la frecuencia de juego (~200 Hz). */
        const val CAPACITY = 512

        /** Constante de tiempo del filtro que ignora el temblor de la mano (segundos). */
        const val SMOOTHING_SECONDS = 0.12f
    }
}
