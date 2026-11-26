package com.traductor.camara.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import kotlin.math.max

/** Datos ópticos de la cámara trasera, para convertir el giro del teléfono en píxeles. */
data class CameraOptics(
    val focalLengthMm: Float,
    val sensorLongSideMm: Float,
) {
    companion object {
        fun readBackCamera(context: Context): CameraOptics? = try {
            val manager = context.getSystemService(CameraManager::class.java)
            manager.cameraIdList.firstNotNullOfOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                if (chars.get(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_BACK) {
                    return@firstNotNullOfOrNull null
                }
                val focal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
                val size = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                if (focal == null || size == null) null
                else CameraOptics(focal, max(size.width, size.height))
            }
        } catch (_: Exception) {
            null
        }
    }
}
