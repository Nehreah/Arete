package com.renea.arete_social.gui.mapa

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.View
import com.renea.arete_social.gui.mapa.osm.AngulosMapa
import kotlin.math.abs

/** Rumbo magnético de la parte superior de la pantalla, aunque el usuario esté quieto. */
internal class BrujulaDispositivo(private val vista: View) {
    private val gestor = vista.context.getSystemService(SensorManager::class.java)
    private val rotacion = gestor?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        ?: gestor?.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
    private val acelerometro = gestor?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magnetometro = gestor?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    val disponible: Boolean = rotacion != null || (acelerometro != null && magnetometro != null)

    /** Se llama en el hilo principal. Devuelve cómo dejar de escuchar, o null si no pudo iniciarse. */
    fun escuchar(onRumbo: (Float) -> Unit): (() -> Unit)? {
        val gestor = gestor ?: return null
        val oyente = object : SensorEventListener {
            private val matriz = FloatArray(9)
            private val matrizPantalla = FloatArray(9)
            private val orientacion = FloatArray(3)
            private val gravedad = FloatArray(3)
            private val campoMagnetico = FloatArray(3)
            private var hayGravedad = false
            private var hayCampo = false
            private var rumboSuavizado: Float? = null
            private var ultimoRumboEnviado: Float? = null

            override fun onSensorChanged(evento: SensorEvent) {
                when (evento.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR,
                    Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR ->
                        SensorManager.getRotationMatrixFromVector(matriz, evento.values)
                    Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_MAGNETIC_FIELD -> {
                        if (evento.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                            evento.values.copyInto(gravedad, endIndex = 3)
                            hayGravedad = true
                        } else {
                            evento.values.copyInto(campoMagnetico, endIndex = 3)
                            hayCampo = true
                        }
                        if (!hayGravedad || !hayCampo ||
                            !SensorManager.getRotationMatrix(matriz, null, gravedad, campoMagnetico)
                        ) return
                    }
                    else -> return
                }

                val matrizActual = when (vista.display?.rotation) {
                    Surface.ROTATION_90 -> ajustarEjes(SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X)
                    Surface.ROTATION_180 -> ajustarEjes(SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y)
                    Surface.ROTATION_270 -> ajustarEjes(SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X)
                    else -> matriz
                }
                SensorManager.getOrientation(matrizActual, orientacion)
                val rumbo = Math.toDegrees(orientacion[0].toDouble()).toFloat()
                if (!rumbo.isFinite()) return

                // Promedia por el arco corto: de 359° a 1° no se pasa por el sur.
                val suave = AngulosMapa.normalizar360(rumboSuavizado?.let {
                    it + AngulosMapa.diferenciaMasCorta(it, rumbo) * 0.5f
                } ?: rumbo)
                rumboSuavizado = suave
                val ultimo = ultimoRumboEnviado
                if (ultimo == null || abs(AngulosMapa.diferenciaMasCorta(ultimo, suave)) >= 0.5f) {
                    ultimoRumboEnviado = suave
                    onRumbo(suave)
                }
            }

            private fun ajustarEjes(x: Int, y: Int): FloatArray {
                SensorManager.remapCoordinateSystem(matriz, x, y, matrizPantalla)
                return matrizPantalla
            }

            override fun onAccuracyChanged(sensor: Sensor, precision: Int) = Unit
        }

        // 10 Hz basta para una brújula suave y reduce a la mitad el consumo del sensor.
        val periodoUs = 100_000
        if (rotacion != null && gestor.registerListener(oyente, rotacion, periodoUs)) {
            return { gestor.unregisterListener(oyente) }
        }
        if (acelerometro != null && magnetometro != null &&
            gestor.registerListener(oyente, acelerometro, periodoUs) &&
            gestor.registerListener(oyente, magnetometro, periodoUs)
        ) {
            return { gestor.unregisterListener(oyente) }
        }
        gestor.unregisterListener(oyente)
        return null
    }
}
