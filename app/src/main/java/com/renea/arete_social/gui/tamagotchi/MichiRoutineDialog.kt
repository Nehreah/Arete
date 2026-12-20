package com.renea.arete_social.gui.tamagotchi

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.renea.arete_social.feature.tamagotchi.brain.*

@Composable
internal fun MichiRoutineDialog(state: MichiRoutineState, time: MichiRoutineTime?, absence: MichiAbsence,
    nocturnal: Boolean, onChange: (MichiRoutineState) -> Unit, onClose: () -> Unit) {
    AlertDialog(onDismissRequest = onClose, title = { Text("Rutinas y hábitos") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Actividades orientativas; las necesidades y el control manual tienen prioridad.", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Rutina diaria", Modifier.weight(1f)); Switch(state.enabled, { onChange(if (it) state.copy(enabled = true) else state.copy(enabled = false, lastSeen = 0L, lastZone = "")) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Aprender horarios de cuidados", Modifier.weight(1f)); Switch(state.learning, { onChange(state.copy(learning = it)) })
                }
                if (state.enabled) {
                    time?.let { Text("Franja actual: ${it.period.label}", style = MaterialTheme.typography.bodySmall) }
                    Text(absence.label, style = MaterialTheme.typography.bodySmall)
                }
                MichiPeriod.entries.forEach { period ->
                    var expanded by remember(period) { mutableStateOf(false) }
                    val manual = state.overrides[period]
                    val learned = time?.let { state.learned(period, it) }
                    val goal = manual ?: learned ?: if (nocturnal && period == MichiPeriod.NIGHT) MichiRoutineGoal.EXPLORE else period.defaultGoal
                    Text(period.label, style = MaterialTheme.typography.labelMedium)
                    Box {
                        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("${goal.label} · ${if (manual != null) "Manual" else if (learned != null) "Aprendido" else "Base"}")
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            DropdownMenuItem(text = { Text("Automático") }, onClick = { expanded = false; onChange(state.copy(overrides = state.overrides - period)) })
                            MichiRoutineGoal.entries.forEach { option ->
                                DropdownMenuItem(text = { Text(option.label) }, onClick = { expanded = false; onChange(state.copy(overrides = state.overrides + (period to option))) })
                            }
                        }
                    }
                }
                TextButton(onClick = { onChange(state.clearLearned()) }) { Text("Borrar hábitos aprendidos") }
                TextButton(onClick = { onChange(state.copy(overrides = emptyMap())) }) { Text("Restaurar horarios automáticos") }
            }
        }, confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } })
}
