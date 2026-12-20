package com.renea.arete_social.gui.mapa

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.renea.arete_social.gui.mapa.osm.TemaMapa
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

// ~30 cuadros por segundo para mantener fluidez sin consumo innecesario de batería.
private const val INTERVALO_MINIMO_DEC_S = 1f / 30f - 0.002f

internal enum class PatronEstallido {
    CRISANTEMO,
    ANILLO,
    DOBLE_DESTELLO
}

internal data class CoheteFuego(
    val xInicio: Float,
    val yInicio: Float,
    val xDestino: Float,
    val yDestino: Float,
    val duracion: Float,
    var transcurrido: Float = 0f,
    val colorPrincipalArgb: Long,
    val colorSecundarioArgb: Long,
    val patron: PatronEstallido
) {
    val progreso: Float get() = (transcurrido / duracion).coerceIn(0f, 1f)

    fun posicionActual(): Pair<Float, Float> {
        val t = progreso
        // Desaceleración cuadrática en el ascenso para un trazo natural.
        val ease = 1f - (1f - t) * (1f - t)
        val x = xInicio + (xDestino - xInicio) * ease
        val y = yInicio + (yDestino - yInicio) * ease
        return x to y
    }
}

internal data class ChispaFuego(
    val centroX: Float,
    val centroY: Float,
    var offsetX: Float,
    var offsetY: Float,
    var prevOffsetX: Float,
    var prevOffsetY: Float,
    var vx: Float,
    var vy: Float,
    var vida: Float = 0f,
    val vidaMaxima: Float,
    val colorArgb: Long,
    val tamanoDp: Float,
    val parpadea: Boolean
)

internal data class CopoDecorativo(
    var x: Float,
    var y: Float,
    val velocidadY: Float,
    val amplitudSway: Float,
    val frecuenciaSway: Float,
    val fase: Float,
    val radioDp: Float,
    val esEstrella: Boolean,
    val alphaBase: Float
)

/**
 * Simulación pura de decoraciones suaves de diciembre y fuegos artificiales ocasionales.
 * Todas las coordenadas están normalizadas respecto al área del mapa para escalar limpiamente
 * a cualquier tamaño de pantalla o modo dividido, y ser probadas sin Android.
 */
internal class SimulacionDecoracionDiciembre(
    private val random: Random = Random.Default
) {
    val copos: List<CopoDecorativo> = List(CANTIDAD_PARTICULAS) { idx ->
        CopoDecorativo(
            x = random.nextFloat(),
            y = random.nextFloat(),
            velocidadY = 0.015f + random.nextFloat() * 0.025f,
            amplitudSway = 0.008f + random.nextFloat() * 0.016f,
            frecuenciaSway = 0.8f + random.nextFloat() * 1.1f,
            fase = random.nextFloat() * (2f * PI.toFloat()),
            radioDp = 1.4f + random.nextFloat() * 1.8f,
            esEstrella = idx % 3 == 0,
            alphaBase = 0.28f + random.nextFloat() * 0.30f
        )
    }

    val cohetes: MutableList<CoheteFuego> = mutableListOf()
    val chispas: MutableList<ChispaFuego> = mutableListOf()

    var tiempoAcumulado: Float = 0f
        private set

    // Primer destello breve al abrir el mapa en diciembre; luego cadencia ocasional.
    var tiempoHastaProximoFuego: Float = RETRASO_INICIAL_S
        private set

    private var lanzamientosPendientesSalva: Int = 0

    fun avanzar(dt: Float) {
        if (dt <= 0f) return
        val dtAcotado = dt.coerceAtMost(0.1f)
        tiempoAcumulado += dtAcotado

        actualizarCopos(dtAcotado)
        actualizarFuegos(dtAcotado)
    }

    private fun actualizarCopos(dt: Float) {
        for (copo in copos) {
            copo.y += copo.velocidadY * dt
            if (copo.y > 1.04f) {
                copo.y = -0.04f
                copo.x = random.nextFloat()
            }
        }
    }

    private fun actualizarFuegos(dt: Float) {
        tiempoHastaProximoFuego -= dt
        if (tiempoHastaProximoFuego <= 0f) {
            lanzarCohete()
            if (lanzamientosPendientesSalva > 0) {
                lanzamientosPendientesSalva--
                tiempoHastaProximoFuego = 0.35f + random.nextFloat() * 0.45f
            } else {
                // Ocasionalmente (~28 %) acompaña con un segundo cohete escalonado.
                if (random.nextFloat() < 0.28f) {
                    lanzamientosPendientesSalva = 1
                    tiempoHastaProximoFuego = 0.40f + random.nextFloat() * 0.40f
                } else {
                    tiempoHastaProximoFuego = INTERVALO_MIN_FUEGO_S +
                        random.nextFloat() * (INTERVALO_MAX_FUEGO_S - INTERVALO_MIN_FUEGO_S)
                }
            }
        }

        val itCohetes = cohetes.iterator()
        while (itCohetes.hasNext()) {
            val cohete = itCohetes.next()
            cohete.transcurrido += dt
            if (cohete.transcurrido >= cohete.duracion) {
                generarEstallido(cohete)
                itCohetes.remove()
            }
        }

        val arrastre = exp(-2.1f * dt)
        val itChispas = chispas.iterator()
        while (itChispas.hasNext()) {
            val chispa = itChispas.next()
            chispa.vida += dt
            if (chispa.vida >= chispa.vidaMaxima) {
                itChispas.remove()
                continue
            }
            chispa.prevOffsetX = chispa.offsetX
            chispa.prevOffsetY = chispa.offsetY
            chispa.vx *= arrastre
            chispa.vy = chispa.vy * arrastre + GRAVEDAD_NORM * dt
            chispa.offsetX += chispa.vx * dt
            chispa.offsetY += chispa.vy * dt
        }
    }

    private fun lanzarCohete() {
        val paleta = PALETAS_FESTIVAS[random.nextInt(PALETAS_FESTIVAS.size)]
        val patron = PatronEstallido.entries[random.nextInt(PatronEstallido.entries.size)]
        val xDestino = 0.16f + random.nextFloat() * 0.68f
        val yDestino = 0.16f + random.nextFloat() * 0.30f
        val xInicio = (xDestino + (random.nextFloat() - 0.5f) * 0.16f).coerceIn(0.12f, 0.88f)
        cohetes.add(
            CoheteFuego(
                xInicio = xInicio,
                yInicio = 0.88f,
                xDestino = xDestino,
                yDestino = yDestino,
                duracion = 0.52f + random.nextFloat() * 0.18f,
                colorPrincipalArgb = paleta.first,
                colorSecundarioArgb = paleta.second,
                patron = patron
            )
        )
    }

    private fun generarEstallido(cohete: CoheteFuego) {
        val cantidad = when (cohete.patron) {
            PatronEstallido.CRISANTEMO -> 24
            PatronEstallido.ANILLO -> 22
            PatronEstallido.DOBLE_DESTELLO -> 28
        }
        val pasoAngulo = (2.0 * PI / cantidad).toFloat()
        val velocidadBase = 0.24f + random.nextFloat() * 0.08f

        for (i in 0 until cantidad) {
            val jitterAngulo = (random.nextFloat() - 0.5f) * pasoAngulo * 0.45f
            val angulo = i * pasoAngulo + jitterAngulo
            val factorVel = when (cohete.patron) {
                PatronEstallido.ANILLO -> 0.88f + random.nextFloat() * 0.16f
                PatronEstallido.DOBLE_DESTELLO -> if (i % 2 == 0) 0.95f + random.nextFloat() * 0.18f else 0.52f + random.nextFloat() * 0.14f
                PatronEstallido.CRISANTEMO -> 0.65f + random.nextFloat() * 0.45f
            }
            val vel = velocidadBase * factorVel
            val colorArgb = when (cohete.patron) {
                PatronEstallido.DOBLE_DESTELLO -> if (i % 2 == 0) cohete.colorPrincipalArgb else cohete.colorSecundarioArgb
                else -> if (i % 4 == 0) cohete.colorSecundarioArgb else cohete.colorPrincipalArgb
            }
            chispas.add(
                ChispaFuego(
                    centroX = cohete.xDestino,
                    centroY = cohete.yDestino,
                    offsetX = 0f,
                    offsetY = 0f,
                    prevOffsetX = 0f,
                    prevOffsetY = 0f,
                    vx = cos(angulo) * vel,
                    vy = sin(angulo) * vel,
                    vidaMaxima = 1.40f + random.nextFloat() * 0.48f,
                    colorArgb = colorArgb,
                    tamanoDp = if (cohete.patron == PatronEstallido.ANILLO) 2.2f else 2.0f + random.nextFloat() * 0.8f,
                    parpadea = cohete.patron == PatronEstallido.DOBLE_DESTELLO || i % 3 == 0
                )
            )
        }
    }

    internal companion object {
        const val CANTIDAD_PARTICULAS = 20
        const val RETRASO_INICIAL_S = 1.5f
        const val INTERVALO_MIN_FUEGO_S = 6.5f
        const val INTERVALO_MAX_FUEGO_S = 13.0f
        const val GRAVEDAD_NORM = 0.15f

        val PALETAS_FESTIVAS = listOf(
            0xFFFFD54FL to 0xFFFFF59DL, // Dorado y champán
            0xFFFF5252L to 0xFFFFD740L, // Rubí y dorado
            0xFF69F0AEL to 0xFF40C4FFL, // Esmeralda y hielo
            0xFFE040FBL to 0xFFFF80ABL, // Violeta y rosa festivo
            0xFFFFAB40L to 0xFF80D8FFL  // Ámbar cálido y celeste
        )

        val COLORES_GUIRNALDA = listOf(
            0xFFFFD54FL,
            0xFFFF5252L,
            0xFF69F0AEL,
            0xFF40C4FFL
        )
    }
}

/**
 * Capa visual puramente decorativa para el mes de diciembre sobre el mapa:
 * - Guirnalda discreta de lucecitas festivas en el borde superior.
 * - Copos y destellos suaves de temporada.
 * - Fuegos artificiales ocasionales en la zona superior/media.
 *
 * No intercepta toques y se detiene por completo cuando [habilitada] es `false`.
 */
@Composable
fun CapaDecorativaDiciembre(
    habilitada: Boolean,
    temaMapa: TemaMapa,
    modifier: Modifier = Modifier
) {
    if (!habilitada) return

    val simulacion = remember { SimulacionDecoracionDiciembre() }
    var cuadro by remember { mutableLongStateOf(0L) }

    LaunchedEffect(habilitada) {
        var ultimoNanos = 0L
        while (isActive) {
            val ahora = withFrameNanos { it }
            if (ultimoNanos == 0L) {
                ultimoNanos = ahora
                continue
            }
            val dt = (ahora - ultimoNanos) / 1_000_000_000f
            if (dt < INTERVALO_MINIMO_DEC_S) continue
            ultimoNanos = ahora
            simulacion.avanzar(dt)
            cuadro = ahora
        }
    }

    val esMapaOscuro = temaMapa == TemaMapa.OSCURO_DIA || temaMapa == TemaMapa.OSCURO_NOCHE

    Canvas(modifier = modifier.fillMaxSize()) {
        // Lectura del tick de animación únicamente dentro del DrawScope para evitar recomposiciones.
        cuadro

        val ancho = size.width
        val alto = size.height
        if (ancho <= 0f || alto <= 0f) return@Canvas
        val minDim = size.minDimension
        val tiempo = simulacion.tiempoAcumulado

        // 1. Guirnalda sutil de luces festivas en el borde superior
        dibujarGuirnaldaSuperior(
            ancho = ancho,
            tiempo = tiempo,
            esMapaOscuro = esMapaOscuro
        )

        // 2. Copos y destellos suaves
        val colorCopoBase = if (esMapaOscuro) Color(0xFFE3F2FD) else Color(0xFF4FC3F7)
        val colorEstrellaBase = if (esMapaOscuro) Color(0xFFFFE082) else Color(0xFFFFB300)
        for (copo in simulacion.copos) {
            val xPx = ((copo.x + sin(tiempo * copo.frecuenciaSway + copo.fase) * copo.amplitudSway)
                .coerceIn(0f, 1f)) * ancho
            val yPx = copo.y * alto
            val pulso = 0.72f + 0.28f * sin(tiempo * 2.4f + copo.fase)
            val alpha = (copo.alphaBase * pulso).coerceIn(0.12f, 0.70f)
            val radioPx = copo.radioDp.dp.toPx()

            if (copo.esEstrella) {
                val c = colorEstrellaBase.copy(alpha = alpha)
                val brazo = radioPx * 1.45f
                drawLine(c, Offset(xPx - brazo, yPx), Offset(xPx + brazo, yPx), strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
                drawLine(c, Offset(xPx, yPx - brazo), Offset(xPx, yPx + brazo), strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
            } else {
                drawCircle(
                    color = colorCopoBase.copy(alpha = alpha * 0.35f),
                    radius = radioPx * 1.8f,
                    center = Offset(xPx, yPx)
                )
                drawCircle(
                    color = Color.White.copy(alpha = alpha),
                    radius = radioPx * 0.75f,
                    center = Offset(xPx, yPx)
                )
            }
        }

        // 3. Cohetes en ascenso
        for (cohete in simulacion.cohetes) {
            val (rx, ry) = cohete.posicionActual()
            val posActual = Offset(rx * ancho, ry * alto)
            val pCola = (cohete.progreso - 0.14f).coerceAtLeast(0f)
            val easeCola = 1f - (1f - pCola) * (1f - pCola)
            val cola = Offset(
                (cohete.xInicio + (cohete.xDestino - cohete.xInicio) * easeCola) * ancho,
                (cohete.yInicio + (cohete.yDestino - cohete.yInicio) * easeCola) * alto
            )
            val colorCohete = Color(cohete.colorPrincipalArgb)
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, colorCohete.copy(alpha = 0.85f)),
                    start = cola,
                    end = posActual
                ),
                start = cola,
                end = posActual,
                strokeWidth = 2.2.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.9f),
                radius = 2.2.dp.toPx(),
                center = posActual
            )
        }

        // 4. Chispas de los estallidos
        val factorContraste = if (esMapaOscuro) 1f else 0.92f
        for (chispa in simulacion.chispas) {
            val progresoVida = (chispa.vida / chispa.vidaMaxima).coerceIn(0f, 1f)
            var alpha = (1f - progresoVida)
            alpha = (alpha * alpha * 1.15f).coerceIn(0f, 1f) * factorContraste
            if (chispa.parpadea && progresoVida > 0.55f) {
                val destello = 0.45f + 0.55f * sin(tiempo * 28f + chispa.vx * 40f)
                alpha *= destello.coerceIn(0.2f, 1f)
            }
            if (alpha <= 0.02f) continue

            val cxPx = chispa.centroX * ancho
            val cyPx = chispa.centroY * alto
            val pActual = Offset(cxPx + chispa.offsetX * minDim, cyPx + chispa.offsetY * minDim)
            val pPrev = Offset(
                cxPx + (chispa.offsetX - (chispa.offsetX - chispa.prevOffsetX) * 2.4f) * minDim,
                cyPx + (chispa.offsetY - (chispa.offsetY - chispa.prevOffsetY) * 2.4f) * minDim
            )
            val colorChispa = Color(chispa.colorArgb)
            val radioPx = chispa.tamanoDp.dp.toPx()

            if (!esMapaOscuro) {
                // Halo oscuro sutil para preservar contraste sobre teselas claras de día.
                drawCircle(
                    color = Color(0xFF1A1F2C).copy(alpha = alpha * 0.25f),
                    radius = radioPx * 1.9f,
                    center = pActual
                )
            }
            drawLine(
                color = colorChispa.copy(alpha = alpha * 0.72f),
                start = pPrev,
                end = pActual,
                strokeWidth = (radioPx * 0.85f).coerceAtLeast(1.dp.toPx()),
                cap = StrokeCap.Round
            )
            drawCircle(
                color = colorChispa.copy(alpha = alpha * 0.30f),
                radius = radioPx * 2.4f,
                center = pActual
            )
            drawCircle(
                color = colorChispa.copy(alpha = alpha),
                radius = radioPx,
                center = pActual
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.dibujarGuirnaldaSuperior(
    ancho: Float,
    tiempo: Float,
    esMapaOscuro: Boolean
) {
    val arcos = 6
    val anchoArco = ancho / arcos
    val yBorde = 2.dp.toPx()
    val caida = 9.dp.toPx()
    val colorCable = if (esMapaOscuro) {
        Color(0xFF4F7A5A).copy(alpha = 0.55f)
    } else {
        Color(0xFF2D5238).copy(alpha = 0.45f)
    }

    var indiceBombillo = 0
    for (arco in 0 until arcos) {
        val x0 = arco * anchoArco
        val x2 = (arco + 1) * anchoArco
        val xCtrl = (x0 + x2) / 2f
        val yCtrl = yBorde + caida

        // Cable en segmentos cortos para evitar reservar Path cada cuadro.
        val pasosCable = 6
        var prev = Offset(x0, yBorde)
        for (p in 1..pasosCable) {
            val t = p / pasosCable.toFloat()
            val sig = puntoBezierCuadratico(x0, yBorde, xCtrl, yCtrl, x2, yBorde, t)
            drawLine(colorCable, prev, sig, strokeWidth = 1.1.dp.toPx(), cap = StrokeCap.Round)
            prev = sig
        }

        // 3 bombillos distribuidos a lo largo de cada arco.
        val fracciones = floatArrayOf(0.22f, 0.50f, 0.78f)
        for (t in fracciones) {
            val pos = puntoBezierCuadratico(x0, yBorde, xCtrl, yCtrl, x2, yBorde, t)
            val colorBombillo = Color(
                SimulacionDecoracionDiciembre.COLORES_GUIRNALDA[
                    indiceBombillo % SimulacionDecoracionDiciembre.COLORES_GUIRNALDA.size
                ]
            )
            val pulso = 0.55f + 0.45f * sin(tiempo * 2.1f + indiceBombillo * 0.95f)
            val alphaCentro = (0.55f + 0.35f * pulso).coerceIn(0.35f, 0.92f)
            drawCircle(
                color = colorBombillo.copy(alpha = alphaCentro * 0.30f),
                radius = 5.5.dp.toPx(),
                center = pos
            )
            drawCircle(
                color = colorBombillo.copy(alpha = alphaCentro),
                radius = 2.1.dp.toPx(),
                center = pos
            )
            indiceBombillo++
        }
    }
}

private fun puntoBezierCuadratico(
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    t: Float
): Offset {
    val inv = 1f - t
    val x = inv * inv * x0 + 2f * inv * t * x1 + t * t * x2
    val y = inv * inv * y0 + 2f * inv * t * y1 + t * t * y2
    return Offset(x, y)
}
