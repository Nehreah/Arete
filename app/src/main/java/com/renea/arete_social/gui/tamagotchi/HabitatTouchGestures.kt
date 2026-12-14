package com.renea.arete_social.gui.tamagotchi

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope

/** Reconocedor para una superficie del hábitat. El hit-test de Compose decide qué capa
 * recibe el primer dedo; pasar a otra capa no cambia su propietario ni produce un toque.
 */
internal suspend fun PointerInputScope.detectHabitatGesture(
    cancelled: () -> Boolean = { false },
    onStart: (Offset) -> Boolean = { true },
    onTap: (Offset) -> Unit,
    onDrag: (Offset, Long, Boolean) -> Unit = { _, _, _ -> },
    onEnd: () -> Unit = {},
    dragSlopPx: Float? = null
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = true)
        if (cancelled() || !onStart(down.position)) return@awaitEachGesture
        down.consume()
        val slop = HabitatTouchSlop(down.position.x, down.position.y, dragSlopPx ?: viewConfiguration.touchSlop)
        try {
            while (true) {
                val event = awaitPointerEvent()
                // No transferir el control a un segundo dedo ni producir un toque al soltarlo.
                if (cancelled() || event.changes.any { it.id != down.id && (it.pressed || it.previousPressed) }) break
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.isConsumed) break
                val dragged = slop.update(change.position.x, change.position.y)
                if (!change.pressed) {
                    change.consume()
                    if (dragged) onDrag(change.position, change.uptimeMillis, true)
                    else if (change.position.x >= 0f && change.position.y >= 0f &&
                        change.position.x < size.width && change.position.y < size.height) onTap(change.position)
                    break
                }
                if (dragged && change.position != change.previousPosition) {
                    onDrag(change.position, change.uptimeMillis, false)
                }
                change.consume()
            }
        } finally {
            onEnd()
        }
    }
}
