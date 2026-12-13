package com.renea.arete_social.feature.ahorcado.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.renea.arete_social.feature.ahorcado.core.Estado
import com.renea.arete_social.feature.ahorcado.core.Fin
import kotlinx.coroutines.delay

@Composable
internal fun recordarExpresionMichi(clave: Any, estado: Estado, jugando: Boolean): String {
    var anterior by remember(clave) { mutableStateOf(estado) }
    var expresion by remember(clave) { mutableStateOf(expresionDePartida(estado, estado)) }
    LaunchedEffect(clave, estado, jugando) {
        expresion = expresionDePartida(anterior, estado)
        anterior = estado
        if (estado.fin == null && jugando) {
            delay(900L)
            expresion = "thinking"
        }
    }
    // Los resultados finales no esperan al siguiente frame del efecto.
    return when (estado.fin) { Fin.RESUELTO -> "victory"; null -> expresion; else -> "defeat" }
}
