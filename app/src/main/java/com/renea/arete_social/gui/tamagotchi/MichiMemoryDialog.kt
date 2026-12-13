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
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import com.renea.arete_social.feature.tamagotchi.viewmodel.PetViewModel
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner

private val roomLabels = mapOf("sanctuary" to "Santuario", "lounge" to "Sala", "arcade" to "Arcade", "laboratory" to "Laboratorio", "studio" to "Estudio")

@Composable
internal fun MichiMemoryDialog(pet: PetEntity, vm: PetViewModel, onClose: () -> Unit) {
    key(pet.ownerId, pet.personajeId, pet.birthMillis) { MichiMemoryContent(pet, vm, onClose) }
}

@Composable
private fun MichiMemoryContent(pet: PetEntity, vm: PetViewModel, onClose: () -> Unit) {
    var state by remember(pet.ownerId, pet.personajeId, pet.birthMillis) { mutableStateOf<MichiMemory?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var clearConfirm by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf("Todos") }
    var favoritesMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val latestClose by rememberUpdatedState(onClose)
    DisposableEffect(Unit) {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        val observer = object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) { state = null; latestClose() }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    suspend fun load(edit: MichiMemoryEdit? = null) {
        loading = true
        error = false
        val next = vm.michiMemory(pet, edit)
        if (next == null) { error = true; state = null } else state = next
        loading = false
    }
    fun change(edit: MichiMemoryEdit? = null) {
        if (loading) return
        loading = true
        scope.launch { load(edit) }
    }
    LaunchedEffect(pet.ownerId, pet.personajeId, pet.birthMillis) { load() }
    AlertDialog(onDismissRequest = onClose, title = { Text("Recuerdos de ${pet.name}") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Solo se guardan actividades virtuales confirmadas. Los recuerdos se conservan hasta 90 días (máximo 300). No incluye chats ni datos de amigos.", style = MaterialTheme.typography.bodySmall)
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error) {
                    Text("No se pudo leer o guardar la memoria.", color = MaterialTheme.colorScheme.error)
                    TextButton(enabled = !loading, onClick = { change() }) { Text("Reintentar") }
                    TextButton(enabled = !loading, onClick = { clearConfirm = true }) { Text("Restablecer memoria local") }
                }
                state?.let { memory ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Recordar actividades nuevas", Modifier.weight(1f))
                        Switch(checked = memory.learning, enabled = !loading, onCheckedChange = { change(MichiMemoryEdit.Learning(it)) })
                    }
                    Text("Dato explícito: actividad favorita", style = MaterialTheme.typography.labelMedium)
                    Box {
                        OutlinedButton(enabled = !loading, onClick = { favoritesMenu = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(memory.favorite?.label ?: "Sin indicar")
                        }
                        DropdownMenu(expanded = favoritesMenu, onDismissRequest = { favoritesMenu = false }) {
                            DropdownMenuItem(text = { Text("Sin indicar") }, onClick = { favoritesMenu = false; change(MichiMemoryEdit.Favorite(null)) })
                            MichiFavorite.entries.forEach { value -> DropdownMenuItem(text = { Text(value.label) }, onClick = { favoritesMenu = false; change(MichiMemoryEdit.Favorite(value)) }) }
                        }
                    }
                    val habits = MichiHabits.summarize(memory, System.currentTimeMillis(), java.time.ZoneId.systemDefault())
                    Text("Hábitos observados · últimos 30 días", style = MaterialTheme.typography.titleSmall)
                    if (!memory.learning) Text("Aprendizaje de hábitos desde los recuerdos desactivado.", style = MaterialTheme.typography.bodySmall)
                    else {
                        Text(habits.room?.let { "Habitación de cuidados habitual: ${MichiHabits.roomLabels[it.value]} (${it.days} días)" } ?: "Habitación habitual: sin evidencia suficiente", style = MaterialTheme.typography.bodySmall)
                        Text(habits.game?.let { "Juego habitual con recompensa: ${it.value.label} (${it.days} días)" } ?: "Juego habitual: sin evidencia suficiente", style = MaterialTheme.typography.bodySmall)
                        Text(habits.activity?.let { "Cuidado habitual: ${it.value.label} (${it.days} días)" } ?: "Cuidado habitual: sin evidencia suficiente", style = MaterialTheme.typography.bodySmall)
                        Text("Son frecuencias observadas, no gustos declarados. Se requieren tres días distintos y un resultado sin empate.", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Experiencias registradas", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("Todos", "Cuidados", "Juegos").forEach { name -> FilterChip(selected = name == filter, onClick = { filter = name; page = 0 }, label = { Text(name) }) }
                    }
                    val entries = memory.recent(System.currentTimeMillis(), limit = MichiMemory.MAX_EPISODES).filter {
                        filter == "Todos" || (filter == "Juegos") == it.kind.isGame
                    }
                    val maxPage = ((entries.size - 1).coerceAtLeast(0)) / 20
                    val shown = page.coerceIn(0, maxPage)
                    if (entries.isEmpty()) Text("Todavía no hay recuerdos de esta categoría.")
                    entries.drop(shown * 20).take(20).forEach { item ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.kind.label, style = MaterialTheme.typography.bodyMedium)
                                val room = item.room?.let { roomLabels[it] }.orEmpty()
                                val xp = item.extraXp?.let { " · +$it XP extra" }.orEmpty()
                                Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(item.observedAt)) +
                                    (if (room.isEmpty()) "" else " · $room") + xp, style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(enabled = !loading, onClick = { change(MichiMemoryEdit.Delete(item.id)) }) { Text("Borrar") }
                        }
                    }
                    if (maxPage > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(enabled = shown > 0, onClick = { page = shown - 1 }) { Text("Anterior") }
                        Text("${shown + 1}/${maxPage + 1}")
                        TextButton(enabled = shown < maxPage, onClick = { page = shown + 1 }) { Text("Siguiente") }
                    }
                    TextButton(enabled = !loading, onClick = { clearConfirm = true }) { Text("Borrar todos los recuerdos de esta sección") }
                    Text("Las notas, preferencias aprendidas, rutinas y recuerdos sociales mantienen sus controles originales.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }, confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } })
    if (clearConfirm) AlertDialog(onDismissRequest = { clearConfirm = false }, title = { Text("Borrar memoria local") },
        text = { Text("Elimina las experiencias y el dato explícito de esta sección. No cambia las estadísticas, el inventario ni los registros originales de cuidados y juegos.") },
        confirmButton = { TextButton(onClick = { clearConfirm = false; change(MichiMemoryEdit.Clear) }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { clearConfirm = false }) { Text("Cancelar") } })
}
