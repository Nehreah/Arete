package com.renea.arete_social.gui.tamagotchi

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.renea.arete_social.feature.tamagotchi.brain.*
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import com.renea.arete_social.feature.tamagotchi.viewmodel.PetViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner

@Composable
internal fun MichiChatDialog(pet: PetEntity, vm: PetViewModel, routine: String?, onClose: () -> Unit, onNotes: () -> Unit) {
    key(pet.ownerId, pet.personajeId, pet.birthMillis) {
        MichiChatContent(pet, vm, routine, onClose, onNotes)
    }
}

@Composable
private fun MichiChatContent(pet: PetEntity, vm: PetViewModel, routine: String?, onClose: () -> Unit, onNotes: () -> Unit) {
    var state by remember { mutableStateOf<MichiChatHistory?>(null) }
    var turns by remember { mutableStateOf<List<MichiChatTurn>>(emptyList()) }
    var localQuery by remember { mutableStateOf<MichiLocalQuery?>(null) }
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var confirmEncounters by remember { mutableStateOf(false) }
    var socialReadiness by remember { mutableStateOf(false) }
    var useContext by remember { mutableStateOf(false) }
    var contextReply by remember { mutableStateOf<MichiChatTurn?>(null) }
    var contextExpiresAt by remember { mutableLongStateOf(0L) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val latestRoutine by rememberUpdatedState(routine)
    val latestClose by rememberUpdatedState(onClose)
    suspend fun run(command: MichiChatCommand) {
        busy = true; error = false; contextReply = null; localQuery = null
        val result = vm.michiChat(pet, command, latestRoutine)
        if (result == null) { error = true; state = null; turns = emptyList(); text = "" }
        else {
            state = result.history
            localQuery = result.localQuery
            when (command) {
                MichiChatCommand.Read -> turns = result.history.turns
                MichiChatCommand.Clear -> turns = emptyList()
                MichiChatCommand.ClearEncounters -> contextReply = null
                is MichiChatCommand.Save -> turns = result.history.turns
                is MichiChatCommand.Send -> result.reply?.let { turn ->
                    if (turn.topic == MichiChatTopic.SOCIAL) {
                        contextExpiresAt = result.contextExpiresAt ?: 0L
                        if (contextExpiresAt > System.currentTimeMillis() && (!command.useContext || useContext)) contextReply = turn
                    }
                    else turns = (turns + turn).distinctBy { it.id }.takeLast(MichiChatHistory.MAX_TURNS)
                    text = ""
                }
            }
        }
        busy = false
    }
    fun submit(command: MichiChatCommand) {
        if (busy) return
        busy = true
        scope.launch { run(command) }
    }
    LaunchedEffect(pet.ownerId, pet.personajeId, pet.birthMillis) { run(MichiChatCommand.Read) }
    LaunchedEffect(turns.lastOrNull()?.id) { if (turns.isNotEmpty()) list.scrollToItem(turns.lastIndex) }
    DisposableEffect(Unit) {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        val observer = object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                useContext = false; contextReply = null; localQuery = null; turns = emptyList(); text = ""; state = null
                latestClose()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(contextReply?.id) {
        contextReply ?: return@LaunchedEffect
        delay((contextExpiresAt - System.currentTimeMillis()).coerceIn(0L, MichiAccessPolicy.VIEW_MS))
        contextReply = null
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth(.92f).fillMaxHeight(.90f)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Conversar con ${pet.name}", style = MaterialTheme.typography.titleMedium)
                        Text("Mascota virtual · respuestas locales", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = { socialReadiness = true }, enabled = !busy) { Text("Conexión social") }
                    TextButton(onClick = onNotes, enabled = !busy) { Text("Notas") }
                    TextButton(onClick = onClose) { Text("Cerrar") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Guardar chat en este dispositivo", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Switch(checked = state?.save == true, enabled = !busy && state != null, onCheckedChange = { submit(MichiChatCommand.Save(it)) })
                    TextButton(enabled = !busy, onClick = { confirm = true }) { Text("Borrar") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Consultar datos públicos de Areté (solo esta sesión)", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Switch(checked = useContext, enabled = !busy, onCheckedChange = { useContext = it; contextReply = null })
                }
                Text("Simulaciones entre Michis: escenas ficticias, sin mensajes ni recompensas reales.", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(enabled = !busy && state != null, onClick = {
                        submit(MichiChatCommand.Send("Simula una conversación entre Michis", useContext = useContext))
                    }) { Text("Simular conversación") }
                    TextButton(enabled = !busy && state != null, onClick = {
                        submit(MichiChatCommand.Send("¿Qué encuentros con Michis recuerdas?"))
                    }) { Text("Historial social") }
                    TextButton(enabled = !busy && state != null, onClick = { confirmEncounters = true }) { Text("Borrar encuentros") }
                }
                if (state?.save == true) Text("Hasta 60 intercambios durante 30 días. Borrar recuerdos no borra sus copias en el chat.", style = MaterialTheme.typography.labelSmall)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("No se pudo leer o guardar el chat.", Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                    TextButton(enabled = !busy, onClick = { submit(MichiChatCommand.Read) }) { Text("Reintentar") }
                }
                if (turns.isEmpty()) Text("Pregunta por mis necesidades, actividades, partidas o rutina.", style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(turns, key = { it.id }) { turn ->
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.align(Alignment.End).fillMaxWidth(.85f)) {
                                Text("Tú: ${turn.question}", Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall)
                            }
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium, modifier = Modifier.align(Alignment.Start).fillMaxWidth(.9f)) {
                                Text("${pet.name}: ${turn.answer}", Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                contextReply?.let { reply ->
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().heightIn(max = 100.dp)) {
                        Column(Modifier.padding(6.dp)) {
                            Text("Consulta temporal · no guardada", style = MaterialTheme.typography.labelSmall)
                            LazyColumn { item { Text(reply.answer, style = MaterialTheme.typography.bodySmall) } }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = text, onValueChange = { text = it.take(400) }, modifier = Modifier.weight(1f), enabled = !busy && state != null, placeholder = { Text("Escribe un mensaje") }, maxLines = 2)
                    Button(enabled = !busy && state != null && MichiConversation.cleanInput(text).isNotEmpty(), onClick = { submit(MichiChatCommand.Send(text, localQuery?.topic, useContext = useContext, localQuery = localQuery)) }) { Text("Enviar") }
                }
            }
        }
    }
    if (socialReadiness) MichiSocialReadinessDialog(pet, vm) { socialReadiness = false }
    if (confirmEncounters) AlertDialog(onDismissRequest = { confirmEncounters = false }, title = { Text("Borrar encuentros firmados") },
        text = { Text("Se eliminará el historial social de este Michi. Los marcadores temporales contra duplicados se conservan. No afecta al Mundo Social ni al otro dispositivo.") },
        confirmButton = { TextButton(onClick = { confirmEncounters = false; submit(MichiChatCommand.ClearEncounters) }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { confirmEncounters = false }) { Text("Cancelar") } })
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Borrar conversación") },
        text = { Text("Se eliminará el chat local y de esta sesión. Las notas y recuerdos tienen controles separados.") },
        confirmButton = { TextButton(onClick = { confirm = false; submit(MichiChatCommand.Clear) }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } })
}
