package com.renea.arete_social.gui.tamagotchi

import android.os.SystemClock
import android.content.ContextWrapper
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.renea.arete_social.BuildConfig
import com.renea.arete_social.feature.tamagotchi.brain.*
import com.renea.arete_social.feature.tamagotchi.data.MichiIdentifiedExchange
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import com.renea.arete_social.feature.tamagotchi.viewmodel.PetViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One explicit, foreground test session. The release build remains read-only. */
@Composable
internal fun MichiSocialReadinessDialog(pet: PetEntity, vm: PetViewModel, close: () -> Unit) {
    var candidates by remember { mutableStateOf<List<MichiContextFact>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var expired by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<MichiContextFact?>(null) }
    var consent by remember { mutableStateOf<MichiForegroundConsent?>(null) }
    var active by remember { mutableStateOf<MichiIdentifiedExchange?>(null) }
    var initiator by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<MichiExchangeState?>(null) }
    var pending by remember { mutableStateOf<MichiPendingRequest?>(null) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val activityLifecycle = remember(context) {
        generateSequence(context) { (it as? ContextWrapper)?.baseContext?.takeUnless { base -> base === it } }
            .filterIsInstance<LifecycleOwner>().firstOrNull()?.lifecycle
    }
    val latestClose by rememberUpdatedState(close)
    fun revoke() {
        consent?.close() // invalidate authorization before closing the transport
        active?.close()
        active = null; consent = null; pending = null; status = null
        selected = null; busy = false
    }
    fun dismiss() { revoke(); latestClose() }
    DisposableEffect(pet.ownerId, pet.personajeId, pet.birthMillis, vm, activityLifecycle) {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        val observer = object : DefaultLifecycleObserver {
            override fun onPause(owner: LifecycleOwner) { dismiss() }
            override fun onStop(owner: LifecycleOwner) { dismiss() }
        }
        lifecycle.addObserver(observer)
        if (activityLifecycle !== lifecycle) activityLifecycle?.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (activityLifecycle !== lifecycle) activityLifecycle?.removeObserver(observer)
            revoke()
        }
    }
    LaunchedEffect(pet.ownerId, pet.personajeId, pet.birthMillis, refresh) {
        candidates = emptyList(); selected = null; loading = true; failed = false; expired = false
        try { candidates = vm.michiExchangeCandidates(pet) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
        finally { loading = false }
        val now = System.currentTimeMillis()
        val until = candidates.minOfOrNull { it.expiresAt } ?: now + MichiAccessPolicy.VIEW_MS
        delay((until-now).coerceIn(0L, MichiAccessPolicy.VIEW_MS))
        candidates = emptyList(); selected = null; expired = true
    }
    fun operate(session: MichiIdentifiedExchange, action: suspend () -> Boolean) {
        if (busy || active !== session) return
        busy = true
        scope.launch {
            try {
                val ok = withContext(Dispatchers.IO) { action() }
                if (active === session && !ok) {
                    result = if (session.status() == MichiExchangeState.SAVED_LOCAL)
                        "Guardado aquí. No se verificó la entrega del recibo." else "No se pudo completar la operación."
                    revoke()
                }
            } catch (e: CancellationException) { session.close(); throw e }
            catch (_: Exception) {
                if (active === session) { result = "Operación interrumpida; consulta el historial local."; revoke() }
            } finally { if (active === session) busy = false }
        }
    }
    fun start(send: Boolean) {
        if (!BuildConfig.DEBUG || active != null || busy ||
            activityLifecycle?.currentState?.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) != true) return
        val friend = selected ?: return
        if (friend !in candidates || !MichiAccessPolicy.eligible(friend, System.currentTimeMillis())) return
        val permit = MichiForegroundConsent(SystemClock::elapsedRealtime)
        val session = runCatching { vm.openMichiExchange(pet, friend, send, permit) }.getOrNull()
        if (session == null) { permit.close(); result = "No se pudo autorizar la conexión. Actualiza la lista."; return }
        consent = permit; initiator = send; active = session; result = null; status = null
        if (send) operate(session) { session.beginIdentification() }
    }
    LaunchedEffect(pet.ownerId, pet.personajeId, pet.birthMillis) {
        while (true) {
            if (!vm.michiSocialAccess(pet)) { candidates = emptyList(); dismiss(); break }
            delay(250)
        }
    }
    LaunchedEffect(active) {
        val session = active ?: return@LaunchedEffect
        while (active === session) {
            // Read terminal status before liveness: local persistence can succeed even if the link closes.
            status = session.status()
            pending = session.pending().singleOrNull()
            when (status) {
                MichiExchangeState.SAVED_LOCAL -> if (!busy) { result = "Encuentro guardado aquí. La copia remota no está confirmada."; revoke() }
                MichiExchangeState.CONFIRMED -> { result = "Recibo firmado recibido y encuentro guardado aquí."; revoke() }
                MichiExchangeState.CLOSED -> if (!busy) { result = "Sesión cerrada. Consulta el historial local."; revoke() }
                else -> if (!session.live() && !busy) { result = "Sesión caducada o no autorizada."; revoke() }
            }
            delay(250)
        }
    }
    AlertDialog(onDismissRequest = { dismiss() }, title = { Text("Conexión social") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!BuildConfig.DEBUG) Text("Consulta de disponibilidad. El intercambio real permanece deshabilitado en producción.")
            else Text("Prueba local: ambas personas deben elegir la misma amistad. Primero abrir recepción en un dispositivo y luego envío en el otro. Se comparten identificadores de mascota y únicamente saludos o invitaciones firmadas. Sin texto libre ni recompensas.", style = MaterialTheme.typography.bodySmall)
            result?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            val session = active
            if (session == null) {
                when {
                    loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    failed -> Text("No se pudo comprobar la disponibilidad.")
                    expired -> Text("Consulta caducada. Actualiza para volver a comprobar.")
                    candidates.isEmpty() -> Text("No hay amistades verificadas disponibles.")
                    else -> LazyColumn(Modifier.heightIn(max = 120.dp)) {
                        items(candidates, key = { it.sourceId }) { f ->
                            Row {
                                if (BuildConfig.DEBUG) RadioButton(selected = selected == f, onClick = { selected = f })
                                Text(MichiAccessPolicy.text(f.title), Modifier.padding(vertical = 12.dp))
                            }
                        }
                    }
                }
                if (BuildConfig.DEBUG && selected != null) {
                    Text("Autoriza solo esta sesión (hasta 2 minutos).", style = MaterialTheme.typography.labelSmall)
                    Row {
                        TextButton(onClick = { start(false) }) { Text("Autorizar recepción") }
                        TextButton(onClick = { start(true) }) { Text("Autorizar envío") }
                    }
                }
            } else {
                Text(when (status) {
                    null -> if (initiator) "Identificando a la mascota…" else "Recepción autorizada. Esperando al otro dispositivo."
                    MichiExchangeState.READY -> "Identidad verificada."
                    MichiExchangeState.READY_PROPOSAL -> "Elige qué enviar."
                    MichiExchangeState.WAIT_ACCEPT -> "Propuesta recibida. Decide si deseas aceptarla."
                    MichiExchangeState.WAIT_RECEIPT -> "Esperando aceptación y recibo firmado."
                    MichiExchangeState.SAVING -> "Guardando encuentro…"
                    else -> "Intercambio en curso."
                })
                if (initiator && status == MichiExchangeState.READY) {
                    TextButton(enabled = !busy, onClick = { operate(session) { session.beginExchange() } }) { Text("Preparar propuesta") }
                }
                if (initiator && status == MichiExchangeState.READY_PROPOSAL) {
                    Row {
                        TextButton(enabled = !busy, onClick = { operate(session) { session.propose(MichiMessageKind.GREETING) } }) { Text("Enviar saludo") }
                        TextButton(enabled = !busy, onClick = { operate(session) { session.propose(MichiMessageKind.GAME_INVITATION) } }) { Text("Invitar a jugar") }
                    }
                }
                pending?.let { request ->
                    val msg = request.proposal.message
                    Text(if (msg.kind == MichiMessageKind.GREETING) "Saludo de la amistad seleccionada" else "Invitación a jugar de la amistad seleccionada")
                    Row {
                        TextButton(enabled = !busy, onClick = {
                            session.reject(msg.id); result = "Solicitud rechazada."; revoke()
                        }) { Text("Rechazar") }
                        TextButton(enabled = !busy, onClick = { operate(session) { session.accept(msg.id) } }) { Text("Aceptar y guardar") }
                    }
                }
                TextButton(onClick = { result = "Autorización revocada. Las escrituras ya confirmadas se conservan."; revoke() }) { Text("Revocar y cerrar sesión") }
            }
        }
    }, confirmButton = { TextButton(onClick = { dismiss() }) { Text("Cerrar") } }, dismissButton = {
        TextButton(enabled = !loading && active == null, onClick = { candidates = emptyList(); selected = null; refresh++ }) { Text("Actualizar") }
    })
}
