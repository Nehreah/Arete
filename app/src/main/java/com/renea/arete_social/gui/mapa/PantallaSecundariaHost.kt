package com.renea.arete_social.gui.mapa

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.renea.arete_social.ContenedorApp
import com.renea.arete_social.feature.auth.PerfilPublicoViewModel
import com.renea.arete_social.feature.comunidades.ComunidadDetalleViewModel
import com.renea.arete_social.feature.comunidades.CrearComunidadViewModel
import com.renea.arete_social.feature.eventos.CrearEventoViewModel
import com.renea.arete_social.feature.eventos.EventoDetalleViewModel
import com.renea.arete_social.feature.lugares.CrearLugarViewModel
import com.renea.arete_social.feature.lugares.LugarDetalleViewModel
import com.renea.arete_social.feature.mensajeria.ChatViewModel
import com.renea.arete_social.gui.comunidad.ComunidadDetalleScreen
import com.renea.arete_social.gui.comunidad.nueva.CrearComunidadScreen
import com.renea.arete_social.gui.auth.perfil.PerfilPublicoScreen
import com.renea.arete_social.gui.evento.EventoDetalleScreen
import com.renea.arete_social.gui.evento.nuevo.CrearEventoScreen
import com.renea.arete_social.gui.lugar.LugarDetalleScreen
import com.renea.arete_social.gui.lugar.nuevo.CrearLugarScreen
import com.renea.arete_social.gui.mensajeria.ChatScreen
import com.renea.arete_social.gui.mensajeria.DestinoCompartirChat
import com.renea.arete_social.gui.theme.RadarScaffold

@Composable
fun PantallaSecundariaHost(
    pantalla: PantallaSecundaria,
    contenedor: ContenedorApp,
    usuarioIdActual: String,
    onAtras: () -> Unit,
    onAbrir: (PantallaSecundaria) -> Unit,
    onReemplazar: (PantallaSecundaria) -> Unit,
    onIrAlMapa: () -> Unit = {},
    personasCercanas: List<com.renea.arete_social.domain.model.Dispositivo> = emptyList(),
    listaAmigos: List<com.renea.arete_social.domain.model.Usuario> = emptyList(),
    salas: List<com.renea.arete_social.domain.model.Sala> = emptyList(),
    regionDestacadaChatId: String? = null,
    visibilidadPorChat: Map<String, com.renea.arete_social.domain.model.VisibilidadMapa> = emptyMap(),
    /** Sesión de invitado: sin cuenta no hay servidor donde guardar cartas. */
    esInvitado: Boolean = false,
    onCentrarEnMapa: (Double, Double) -> Unit = { _, _ -> }
) {
    when (pantalla) {

        is PantallaSecundaria.CrearLugarEn -> {
            val vm: CrearLugarViewModel = viewModel(
                key = pantalla.toString(),
                factory = viewModelFactory {
                    initializer { CrearLugarViewModel(contenedor.modulo.lugares, pantalla.ubicacion) }
                }
            )
            RadarScaffold(titulo = "Nuevo lugar", onAtras = onAtras) {
                CrearLugarScreen(
                    viewModel = vm,
                    onLugarCreado = { lugarId ->
                        onReemplazar(PantallaSecundaria.VerLugar(lugarId))
                    },
                    onCancelar = onAtras
                )
            }
        }

        is PantallaSecundaria.VerLugar -> {
            val vm: LugarDetalleViewModel = viewModel(
                key = pantalla.toString(),
                factory = viewModelFactory {
                    initializer { LugarDetalleViewModel(contenedor.modulo.lugares, pantalla.lugarId) }
                }
            )
            RadarScaffold(titulo = "Lugar", onAtras = onAtras) {
                LugarDetalleScreen(
                    viewModel = vm,
                    onAbrirChat = { chatId -> onAbrir(PantallaSecundaria.AbrirChat(chatId, esSala = true)) },
                    onCrearEventoAqui = { lugarId -> onAbrir(PantallaSecundaria.CrearEventoEn(lugarId)) }
                )
            }
        }

        is PantallaSecundaria.CrearEventoEn -> {
            val vm: CrearEventoViewModel = viewModel(
                key = pantalla.toString(),
                factory = viewModelFactory {
                    initializer {
                        CrearEventoViewModel(contenedor.repositorioEventos, pantalla.lugarId, usuarioIdActual)
                    }
                }
            )
            RadarScaffold(titulo = "Nuevo evento", onAtras = onAtras) {
                CrearEventoScreen(
                    viewModel = vm,
                    onEventoCreado = { eventoId ->
                        onReemplazar(PantallaSecundaria.VerEvento(eventoId))
                    },
                    onCancelar = onAtras
                )
            }
        }

        is PantallaSecundaria.CrearEvento -> {
            val vm: CrearEventoViewModel = viewModel(
                key = pantalla.toString(),
                factory = viewModelFactory {
                    initializer {
                        CrearEventoViewModel(
                            repositorioEventos = contenedor.repositorioEventos,
                            lugarId = pantalla.lugarId,
                            creadorId = usuarioIdActual,
                            comunidadId = pantalla.comunidadId
                        )
                    }
                }
            )
            RadarScaffold(titulo = "Nuevo evento", onAtras = onAtras) {
                CrearEventoScreen(
                    viewModel = vm,
                    onEventoCreado = { eventoId ->
                        onReemplazar(PantallaSecundaria.VerEvento(eventoId))
                    },
                    onCancelar = onAtras,
                    ubicacionInicial = pantalla.ubicacionInicial
                )
            }
        }

        is PantallaSecundaria.VerEvento -> {
            val vm: EventoDetalleViewModel = viewModel(
                key = pantalla.toString(),
                factory = viewModelFactory {
                    initializer {
                        EventoDetalleViewModel(
                            contenedor.repositorioEventos,
                            pantalla.eventoId,
                            usuarioIdActual,
                            contenedor.resolverIdentidad,
                            contenedor.reportesComunidad,
                            contenedor.modulo.moderacion,
                            contenedor.gestorEventosBle::emitirReporteEvento
                        )
                    }
                }
            )
            androidx.compose.runtime.LaunchedEffect(pantalla.eventoId, pantalla.origenChatId, usuarioIdActual) {
                if (pantalla.origenChatId != null && usuarioIdActual.isNotBlank()) {
                    runCatching {
                        contenedor.repositorioEventos.guardarEventoCompartido(
                            usuarioId = usuarioIdActual,
                            eventoId = pantalla.eventoId,
                            origenChatId = pantalla.origenChatId
                        )
                    }
                }
            }
            var eventoParaCompartir by androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableStateOf<com.renea.arete_social.domain.model.Evento?>(null)
            }
            val scopeCompartir = androidx.compose.runtime.rememberCoroutineScope()
            val ctxCompartir = androidx.compose.ui.platform.LocalContext.current
            RadarScaffold(titulo = "Evento", onAtras = onAtras) {
                EventoDetalleScreen(
                    viewModel = vm,
                    onAbrirChat = { chatId ->
                        val nombre = (vm.estado.value as? com.renea.arete_social.feature.eventos.EventoDetalleUiState.Listo)?.evento?.nombre ?: "Evento"
                        onAbrir(PantallaSecundaria.AbrirChat(chatId, "Chat: $nombre", esSala = true))
                    },
                    onVerEnMapa = onCentrarEnMapa,
                    onCompartirEnChat = { eventoParaCompartir = it },
                    onAtras = onAtras
                )
            }
            eventoParaCompartir?.let { ev ->
                com.renea.arete_social.gui.mensajeria.DialogoCompartirEnChat(
                    tituloRecurso = ev.nombre,
                    listaAmigos = listaAmigos,
                    salas = salas,
                    onDescartar = { eventoParaCompartir = null },
                    onSeleccionarDestino = { destino ->
                        eventoParaCompartir = null
                        scopeCompartir.launch {
                            compartirTarjeta(ctxCompartir, contenedor, usuarioIdActual, destino) {
                                com.renea.arete_social.feature.mensajeria.CodecContenidoChat.codificarEvento(
                                    eventoId = ev.id,
                                    titulo = ev.nombre,
                                    fechaMs = ev.fecha,
                                    descripcion = ev.descripcion
                                )
                            }
                        }
                    }
                )
            }
        }

        is PantallaSecundaria.CrearComunidadNueva -> {
            val vm: CrearComunidadViewModel = viewModel(
                key = pantalla.toString(),
                factory = viewModelFactory {
                    initializer { CrearComunidadViewModel(contenedor.repositorioComunidades) }
                }
            )
            RadarScaffold(titulo = "Nueva comunidad", onAtras = onAtras) {
                CrearComunidadScreen(
                    viewModel = vm,
                    onComunidadCreada = { comunidadId ->
                        onReemplazar(PantallaSecundaria.VerComunidad(comunidadId))
                    },
                    onCancelar = onAtras
                )
            }
        }

        is PantallaSecundaria.VerComunidad -> {
            val vm: ComunidadDetalleViewModel = viewModel(
                key = pantalla.toString(),
                factory = viewModelFactory {
                    initializer {
                        ComunidadDetalleViewModel(
                            contenedor.repositorioComunidades,
                            contenedor.repositorioEventos,
                            contenedor.repositorioUsuarios,
                            pantalla.comunidadId,
                            usuarioIdActual,
                            contenedor.sincronizacionComunidades,
                            contenedor.resolverIdentidad,
                            contenedor.reportesComunidad,
                            contenedor.modulo.moderacion,
                            contenedor.silencioDeComunidad
                        )
                    }
                }
            )
            var comunidadParaCompartir by androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableStateOf<com.renea.arete_social.domain.model.Comunidad?>(null)
            }
            val scopeComunidad = androidx.compose.runtime.rememberCoroutineScope()
            val ctxComunidad = androidx.compose.ui.platform.LocalContext.current
            ComunidadDetalleScreen(
                viewModel = vm,
                onAbrirChat = { chatId ->
                    val nombre = (vm.estado.value as? com.renea.arete_social.feature.comunidades.ComunidadDetalleUiState.Listo)?.comunidad?.nombre ?: "Comunidad"
                    onAbrir(PantallaSecundaria.AbrirChat(chatId, "Chat: $nombre", esSala = true))
                },
                onCompartirEnChat = { comunidadParaCompartir = it },
                repositorioMurales = contenedor.repositorioMurales,
                repositorioModeracion = contenedor.modulo.moderacion,


                onAtras = onAtras,
                onVerPerfil = { usuarioId -> onAbrir(PantallaSecundaria.VerPerfil(usuarioId)) },
                onVerEventoEnMapa = { eventoComunidad ->
                    val evId = eventoComunidad.eventoReal?.id ?: eventoComunidad.id
                    onAbrir(PantallaSecundaria.VerEvento(evId))
                },
                onCrearEventoComunitario = {
                    // Primero se elige el lugar en el mapa; el formulario se abre después.
                    onAbrir(PantallaSecundaria.SeleccionarLugarEvento(comunidadId = pantalla.comunidadId))
                }
            )
            comunidadParaCompartir?.let { comunidad ->
                com.renea.arete_social.gui.mensajeria.DialogoCompartirEnChat(
                    tituloRecurso = comunidad.nombre,
                    listaAmigos = listaAmigos,
                    salas = salas,
                    onDescartar = { comunidadParaCompartir = null },
                    onSeleccionarDestino = { destino ->
                        comunidadParaCompartir = null
                        scopeComunidad.launch {
                            compartirTarjeta(ctxComunidad, contenedor, usuarioIdActual, destino) {
                                com.renea.arete_social.feature.mensajeria.CodecContenidoChat.codificarComunidad(
                                    comunidadId = comunidad.id,
                                    nombre = comunidad.nombre,
                                    tipo = comunidad.tipo,
                                    descripcion = comunidad.descripcion
                                )
                            }
                        }
                    }
                )
            }
        }

        is PantallaSecundaria.VerPerfil -> {
            val vm: PerfilPublicoViewModel = viewModel(
                key = pantalla.toString(),
                factory = viewModelFactory {
                    initializer {
                        PerfilPublicoViewModel(
                            contenedor.repositorioUsuarios,
                            contenedor.mensajes,

                            pantalla.usuarioId,
                            usuarioIdActual,
                            contenedor.gestorLlamadas,
                            contenedor.cartas,
                            esInvitado,
                            repositorioAmistades = contenedor.modulo.amistades,
                            repositorioPublicaciones = contenedor.modulo.publicacionesPerfil,
                            repositorioLibreria = contenedor.libreria,
                            consultarPerfilCercano = contenedor.gestorPerfilBle,
                            cachePerfil = contenedor.cachePerfil,
                            cacheUsuariosLocal = contenedor.cacheUsuarios,
                            repositorioModeracion = contenedor.modulo.moderacion,
                            resolverIdentidad = contenedor.resolverIdentidad,
                            observarMiniaturas = contenedor.gestorPerfilMediaBle::observarDescargas,
                            solicitarMiniatura = contenedor.gestorPerfilMediaBle::solicitarMedia
                        )
                    }
                }
            )
            RadarScaffold(titulo = "Perfil", onAtras = onAtras) {
                PerfilPublicoScreen(
                    viewModel = vm,
                    onAbrirChat = { chatId, nombre ->
                        onAbrir(PantallaSecundaria.AbrirChat(chatId, "Chat: $nombre", esSala = false))
                    },
                    onIniciarVideollamada = { contactoId, nombre, foto ->
                        // Antes este botón no hacía nada (lambda vacía): ahora inicia la llamada.
                        contenedor.gestorLlamadas.iniciarLlamadaVideo(
                            com.renea.arete_social.domain.model.ContactoLlamada(contactoId, nombre, foto)
                        )
                        onAbrir(PantallaSecundaria.LlamadaVideo(contactoId, nombre, foto))
                    },
                    onVisitarHabitacion = { usuarioId, nombre ->
                        onAbrir(PantallaSecundaria.Habitacion(usuarioId, nombre))
                    },
                    // Ya no se usa la ubicación del perfil: la posición de la otra persona solo llega
                    // si acepta la invitación (ver GestorEncuentros).
                    onEncontrarnos = { usuarioId, nombre, _ ->
                        com.renea.arete_social.feature.encuentros.GestorEncuentros.solicitarEncuentro(
                            amigoId = usuarioId,
                            amigoNombre = nombre
                        )
                        onIrAlMapa()
                    }
                )
            }
        }

        // Se resuelve a un chat real en MapaScreen.abrirPantalla; aquí nunca llega a apilarse.
        is PantallaSecundaria.AbrirChatConUsuario -> Unit

        // Se resuelve en MapaScreen.abrirPantalla (cambia al mapa y activa la mira); nunca se apila.
        is PantallaSecundaria.SeleccionarLugarEvento -> Unit

        is PantallaSecundaria.AbrirChat -> {
            val vm: ChatViewModel = viewModel(
                key = pantalla.toString(),
                factory = contenedor.fabricaChat.para(
                    pantalla.chatId, usuarioIdActual, usarAliasIdentidad = true, habilitarModeracion = true
                )
            )
            RadarScaffold(titulo = pantalla.titulo, onAtras = onAtras) {
                val comunVM: com.renea.arete_social.feature.comunidades.ComunidadesViewModel = viewModel(
                    key = "comunidades_chat_selector",
                    factory = viewModelFactory {
                        initializer { com.renea.arete_social.feature.comunidades.ComunidadesViewModel(contenedor.repositorioComunidades, contenedor.sincronizacionComunidades) }
                    }
                )
                val comState by comunVM.estado.collectAsStateWithLifecycle()
                val misEventos by androidx.compose.runtime.produceState(
                    initialValue = emptyList<com.renea.arete_social.domain.model.Evento>(),
                    key1 = usuarioIdActual
                ) {
                    value = runCatching {
                        contenedor.repositorioEventos.listarMisEventos(usuarioIdActual)
                    }.getOrDefault(emptyList())
                }

                ChatScreen(
                    viewModel = vm,
                    chatId = pantalla.chatId,
                    audioChat = contenedor.gestorLlamadas,
                    onIniciarVideollamada = {
                        val contactoId = pantalla.chatId.takeIf { it != com.renea.arete_social.domain.repository.ID_CHAT_GENERAL } ?: "peer"
                        val nombre = pantalla.titulo.removePrefix("Chat: ").removePrefix("Chat ")
                        contenedor.gestorLlamadas.iniciarLlamadaVideo(
                            com.renea.arete_social.domain.model.ContactoLlamada(contactoId, nombre, null)
                        )
                        onAbrir(PantallaSecundaria.LlamadaVideo(contactoId, nombre, null))
                    },
                    onVerPerfil = { usuarioId ->
                        onAbrir(PantallaSecundaria.VerPerfil(usuarioId))
                    },
                    onVerComunidad = { comId ->
                        onAbrir(PantallaSecundaria.VerComunidad(comId))
                    },
                    onVerEvento = { evId ->
                        onAbrir(PantallaSecundaria.VerEvento(evId, origenChatId = pantalla.chatId))
                    },
                    listaComunidades = (comState as? com.renea.arete_social.feature.comunidades.ComunidadesUiState.Listo)?.comunidades ?: emptyList(),
                    listaEventos = misEventos,
                    personasCercanas = personasCercanas,
                    listaAmigos = listaAmigos,
                    salas = salas,
                    regionDestacadaChatId = regionDestacadaChatId,
                    visibilidadPorChat = visibilidadPorChat,
                    gestorMediaChat = contenedor.gestorMediaChatLan
                )
            }
        }

        is PantallaSecundaria.LlamadaVideo -> {
            com.renea.arete_social.gui.llamadas.LlamadaVideoScreen(
                gestorLlamadas = contenedor.gestorLlamadas,
                nombreContacto = pantalla.nombre,
                fotoContacto = pantalla.foto,
                onCerrar = onAtras
            )
        }

        is PantallaSecundaria.Habitacion -> {
            val contextoMichi = androidx.compose.runtime.remember(contenedor) {
                object : com.renea.arete_social.feature.tamagotchi.brain.MichiContextProvider {
                    override val interesesParaEventos = contenedor.interesesDelPerfil.intereses
                    override suspend fun read(
                        ownerId: String,
                        kinds: Set<com.renea.arete_social.feature.tamagotchi.brain.MichiContextKind>
                    ): com.renea.arete_social.feature.tamagotchi.brain.MichiContextSnapshot? = null
                }
            }
            com.renea.arete_social.gui.tamagotchi.PetScreen(
                repository = contenedor.petRepository,
                ownerId = pantalla.ownerId,
                ownerNombre = pantalla.ownerNombre ?: "Usuario",
                viewerId = usuarioIdActual,
                detectorProximidad = contenedor.detectorProximidad,
                repositorioEventos = contenedor.repositorioEventos,
                repositorioUsuarios = contenedor.repositorioUsuarios,
                repositorioLibreria = contenedor.libreria,
                michiContextProvider = contextoMichi,
                onEstadoCambiado = { texto, vence ->
                    contenedor.gestorLlamadas.transmitirEstadoMascota()
                    contenedor.detectorProximidad.actualizarEstadoDispositivo(usuarioIdActual, texto, vence)
                },
                onAtras = onAtras
            )
        }

        is PantallaSecundaria.GestionarIdentidad -> {
            val identityVm: com.renea.arete_social.feature.identidad.IdentityViewModel = viewModel(
                factory = viewModelFactory {
                    initializer { com.renea.arete_social.feature.identidad.IdentityViewModel(contenedor.identityManager) }
                }
            )
            com.renea.arete_social.gui.identidad.PantallaIdentidad(
                viewModel = identityVm,
                onAtras = onAtras
            )
        }
    }
}

private suspend fun compartirTarjeta(
    contexto: Context,
    contenedor: ContenedorApp,
    usuarioId: String,
    destino: DestinoCompartirChat,
    codificar: () -> String
) {
    val almacen = ViewModelStore()
    val enviado = try {
        val chatId = when (destino) {
            is DestinoCompartirChat.Amigo ->
                contenedor.mensajes.obtenerOCrearChatDirecto(usuarioId, destino.usuario.id)
            is DestinoCompartirChat.ChatSala -> destino.sala.chatId
        }
        val fabrica = contenedor.fabricaChat.para(
            chatId, usuarioId, usarAliasIdentidad = destino is DestinoCompartirChat.Amigo
        )
        val chat = ViewModelProvider(almacen, fabrica)[ChatViewModel::class.java]
        chat.enviarSinAbrir(codificar(), requiereChatDirecto = destino is DestinoCompartirChat.Amigo)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    } finally {
        almacen.clear()
    }
    val aviso = if (enviado) "Tarjeta compartida en ${destino.titulo}" else "No se pudo compartir la tarjeta."
    Toast.makeText(contexto, aviso, Toast.LENGTH_SHORT).show()
}
